package com.gregmking.refrain.playback.loudness

import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.tan

/**
 * Integrated loudness (LUFS) and sample peak of a whole song, measured the way ITU-R BS.1770-4
 * and EBU R 128 define it: K-weighting, 400 ms blocks with 75% overlap, an absolute gate at
 * -70 LUFS and a relative gate 10 LU below. Feed it interleaved float samples in [-1, 1].
 */
class LoudnessMeter(sampleRate: Int, private val channels: Int) {
    private val weights = channelWeights(channels)
    private val shelf = Array(channels) { Biquad.highShelf(sampleRate) }
    private val highPass = Array(channels) { Biquad.highPass(sampleRate) }

    /** Samples per 100 ms step; a gating block is four steps. */
    private val step = sampleRate / 10
    private val stepEnergy = DoubleArray(channels)
    private var inStep = 0
    private val recent = DoubleArray(4)
    private var steps = 0
    private val blocks = ArrayList<Double>()

    var peak = 0f
        private set

    fun add(samples: FloatArray, count: Int = samples.size) {
        var i = 0
        var top = peak
        while (i + channels <= count) {
            for (c in 0 until channels) {
                val x = samples[i + c]
                if (x > top) top = x else if (-x > top) top = -x
                val y = highPass[c].process(shelf[c].process(x.toDouble()))
                stepEnergy[c] += y * y
            }
            i += channels
            if (++inStep == step) endStep()
        }
        peak = top
    }

    private fun endStep() {
        var energy = 0.0
        for (c in 0 until channels) {
            energy += weights[c] * stepEnergy[c] / step
            stepEnergy[c] = 0.0
        }
        inStep = 0
        recent[steps % 4] = energy
        steps++
        if (steps >= 4) blocks += recent.average()
    }

    /** Integrated loudness in LUFS, or null for silence or a song shorter than 400 ms. */
    fun integrated(): Double? {
        val loud = blocks.filter { it > ABSOLUTE_GATE }
        if (loud.isEmpty()) return null
        val relativeGate = loud.average() * RELATIVE_GATE
        val gated = loud.filter { it > relativeGate }
        return lufs(gated.average())
    }

    private class Biquad(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double) {
        private var z1 = 0.0
        private var z2 = 0.0

        fun process(x: Double): Double {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }

        companion object {
            // The standard's 48 kHz filters, re-derived for any sample rate (as libebur128 does).
            fun highShelf(rate: Int): Biquad {
                val k = tan(PI * 1681.974450955533 / rate)
                val q = 0.7071752369554196
                val vh = 10.0.pow(3.999843853973347 / 20)
                val vb = vh.pow(0.4996667741545416)
                val a0 = 1 + k / q + k * k
                return Biquad(
                    b0 = (vh + vb * k / q + k * k) / a0,
                    b1 = 2 * (k * k - vh) / a0,
                    b2 = (vh - vb * k / q + k * k) / a0,
                    a1 = 2 * (k * k - 1) / a0,
                    a2 = (1 - k / q + k * k) / a0,
                )
            }

            fun highPass(rate: Int): Biquad {
                val k = tan(PI * 38.13547087602444 / rate)
                val q = 0.5003270373238773
                val a0 = 1 + k / q + k * k
                return Biquad(1.0, -2.0, 1.0, 2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0)
            }
        }
    }

    companion object {
        private val ABSOLUTE_GATE = energy(-70.0)
        private val RELATIVE_GATE = 10.0.pow(-10.0 / 10)

        fun lufs(energy: Double) = -0.691 + 10 * log10(energy)
        private fun energy(lufs: Double) = 10.0.pow((lufs + 0.691) / 10)

        private const val SURROUND = 1.41

        /**
         * BS.1770 weights, in the order Android's decoders give channels: the left and right
         * surrounds (back or side) count 1.41x and the LFE channel not at all, as in ffmpeg's
         * ebur128 filter. Front channels and a back centre count 1x.
         */
        internal fun channelWeights(channels: Int): DoubleArray = when (channels) {
            4 -> doubleArrayOf(1.0, 1.0, SURROUND, SURROUND) // quad: FL FR BL BR
            5 -> doubleArrayOf(1.0, 1.0, 1.0, SURROUND, SURROUND) // 5.0: FL FR FC BL BR
            6 -> doubleArrayOf(1.0, 1.0, 1.0, 0.0, SURROUND, SURROUND) // 5.1: FL FR FC LFE BL BR
            7 -> doubleArrayOf(1.0, 1.0, 1.0, 0.0, SURROUND, SURROUND, 1.0) // 6.1: 5.1 + BC
            8 -> doubleArrayOf(1.0, 1.0, 1.0, 0.0, SURROUND, SURROUND, SURROUND, SURROUND) // 7.1: 5.1 + SL SR
            else -> DoubleArray(channels) { 1.0 }
        }

        /** dBFS of a linear peak. */
        fun decibels(linear: Float): Double = 20 * log10(max(linear, 1e-9f).toDouble())
    }
}
