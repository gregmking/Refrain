package com.gregmking.refrain.playback.loudness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/** Reference cases from EBU Tech 3341 (a stereo 1 kHz sine reads as its dBFS level). */
class LoudnessMeterTest {

    private fun sine(meter: LoudnessMeter, rate: Int, dbfs: Double, seconds: Double, channels: Int = 2) {
        val amplitude = 10.0.pow(dbfs / 20)
        val frames = (rate * seconds).toInt()
        val buffer = FloatArray(4096 * channels)
        var n = 0
        while (n < frames) {
            val chunk = minOf(4096, frames - n)
            for (f in 0 until chunk) {
                val x = (amplitude * sin(2 * PI * 1000 * (n + f) / rate)).toFloat()
                for (c in 0 until channels) buffer[f * channels + c] = x
            }
            meter.add(buffer, chunk * channels)
            n += chunk
        }
    }

    private fun silence(meter: LoudnessMeter, rate: Int, seconds: Double) {
        val frames = FloatArray((rate * seconds).toInt() * 2)
        meter.add(frames)
    }

    @Test fun `stereo sine at -23 dBFS is -23 LUFS at 48 kHz`() {
        val meter = LoudnessMeter(48_000, 2)
        sine(meter, 48_000, -23.0, 20.0)
        assertEquals(-23.0, meter.integrated()!!, 0.1)
    }

    @Test fun `stereo sine at -33 dBFS is -33 LUFS at 44_1 kHz`() {
        val meter = LoudnessMeter(44_100, 2)
        sine(meter, 44_100, -33.0, 20.0)
        assertEquals(-33.0, meter.integrated()!!, 0.1)
    }

    @Test fun `silence is gated out`() {
        val meter = LoudnessMeter(48_000, 2)
        silence(meter, 48_000, 10.0)
        sine(meter, 48_000, -23.0, 10.0)
        silence(meter, 48_000, 10.0)
        // The few blocks straddling an edge are part tone and pass both gates, as the standard
        // intends, pulling the result a little under -23.
        assertEquals(-23.0, meter.integrated()!!, 0.2)
    }

    @Test fun `quiet passages under the relative gate don't pull the result down`() {
        // EBU Tech 3341 case 3: -36, -23, -36 dBFS for 10, 60, 10 s reads -23 LUFS.
        val meter = LoudnessMeter(48_000, 2)
        sine(meter, 48_000, -36.0, 10.0)
        sine(meter, 48_000, -23.0, 60.0)
        sine(meter, 48_000, -36.0, 10.0)
        assertEquals(-23.0, meter.integrated()!!, 0.1)
    }

    @Test fun `all silence has no loudness`() {
        val meter = LoudnessMeter(48_000, 2)
        silence(meter, 48_000, 5.0)
        assertNull(meter.integrated())
    }

    /** A -23 dBFS 1 kHz sine in channel [lit] of [channels], silence in the rest. */
    private fun oneChannel(channels: Int, lit: Int): Double? {
        val meter = LoudnessMeter(48_000, channels)
        val amplitude = 10.0.pow(-23.0 / 20)
        val frames = 48_000 * 5
        val buffer = FloatArray(frames * channels)
        for (f in 0 until frames) buffer[f * channels + lit] = (amplitude * sin(2 * PI * 1000 * f / 48_000)).toFloat()
        meter.add(buffer)
        return meter.integrated()
    }

    @Test fun `surround channels count 1_41x and the LFE not at all`() {
        // One channel of a stereo pair reads 3 dB under the pair; a surround 1.5 dB over that.
        assertEquals(-26.0, oneChannel(6, lit = 0)!!, 0.1) // 5.1 front left
        assertEquals(-24.5, oneChannel(6, lit = 4)!!, 0.1) // 5.1 back left
        assertEquals(-24.5, oneChannel(8, lit = 7)!!, 0.1) // 7.1 side right
        assertEquals(-24.5, oneChannel(4, lit = 2)!!, 0.1) // quad back left
        assertEquals(-24.5, oneChannel(7, lit = 6)!!, 0.1) // 6.1 back centre
        assertNull(oneChannel(6, lit = 3)) // 5.1 LFE
        assertNull(oneChannel(8, lit = 3)) // 7.1 LFE
    }

    @Test fun `peak is the largest sample`() {
        val meter = LoudnessMeter(48_000, 2)
        sine(meter, 48_000, -6.0, 1.0)
        assertEquals(-6.0, LoudnessMeter.decibels(meter.peak), 0.05)
    }

    @Test fun `gain reaches the target when the peak allows it`() {
        assertEquals(-4.0, Loudness(lufs = -12.0, peakDb = -0.5).gainDb, 0.001)
        assertEquals(5.0, Loudness(lufs = -21.0, peakDb = -8.0).gainDb, 0.001)
    }

    @Test fun `gain never pushes the peak past -1 dBFS`() {
        // Wants +6 dB, but the peak at -3 dBFS leaves room for only +2.
        assertEquals(2.0, Loudness(lufs = -22.0, peakDb = -3.0).gainDb, 0.001)
    }
}
