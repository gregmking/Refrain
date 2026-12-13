@file:OptIn(UnstableApi::class)

package com.gregmking.refrain.playback.loudness

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.gregmking.refrain.playback.PlaybackExtras
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Applies each song's fixed normalization gain as the audio is played. No compression and no
 * limiting: every sample of a song is multiplied by the same number. The work is done in 32-bit
 * float, and float goes on to the system mixer, so nothing is rounded back to 16 bits.
 *
 * The audio sink tells processors which song the audio belongs to whenever a new one starts,
 * including gapless transitions, so the gain changes exactly at the boundary. A song's gain is
 * settled when it starts and never changes partway: a song not yet measured plays as it is.
 * Only turning the setting on or off acts mid-song, gliding rather than jumping.
 */
class NormalizationProcessor(private val store: LoudnessStore) : BaseAudioProcessor() {
    /** The current song's normalizing gain, fixed when it starts. */
    private var songGain = 1f
    private var gain = 1f

    override fun onConfigure(input: AudioFormat): AudioFormat = when (input.encoding) {
        C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT -> AudioFormat(input.sampleRate, input.channelCount, C.ENCODING_PCM_FLOAT)
        else -> AudioFormat.NOT_SET
    }

    override fun onFlush(metadata: StreamMetadata) {
        val item = mediaItemOf(metadata)
        val extras = item?.mediaMetadata?.extras
        songGain = store.gain(
            item?.mediaId,
            extras?.getLong(PlaybackExtras.FILE_SIZE)?.takeIf { it > 0 },
            extras?.getLong(PlaybackExtras.ALBUM_ID)?.takeIf { it != 0L },
        )
        gain = target() // a new song or a seek: no glide
    }

    override fun queueInput(input: ByteBuffer) {
        val channels = inputAudioFormat.channelCount
        val sixteen = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT
        input.order(ByteOrder.nativeOrder())
        val frames = input.remaining() / inputAudioFormat.bytesPerFrame
        if (frames == 0) return
        val output = replaceOutputBuffer(frames * channels * 4).order(ByteOrder.nativeOrder())
        val target = target()
        // Glide toward a changed gain rather than jump, so it can never click.
        val stepPerFrame = (target - gain).let { d -> if (d == 0f) 0f else d / framesFor(d) }
        var g = gain
        repeat(frames) {
            if (stepPerFrame != 0f) {
                g += stepPerFrame
                if ((stepPerFrame > 0 && g > target) || (stepPerFrame < 0 && g < target)) g = target
            }
            repeat(channels) {
                val x = if (sixteen) input.short / 32768f else input.float
                output.putFloat(x * g)
            }
        }
        gain = if (stepPerFrame == 0f) gain else g
        output.flip()
    }

    private fun target() = if (store.enabled) songGain else 1f

    /** Frames to spend on a glide of [delta]: a full 0→1 change takes one second. */
    private fun framesFor(delta: Float): Int =
        (kotlin.math.abs(delta) * inputAudioFormat.sampleRate).toInt().coerceAtLeast(1)

    private fun mediaItemOf(metadata: StreamMetadata): MediaItem? {
        val uid = metadata.periodUid ?: return null
        val timeline = metadata.timeline
        if (timeline.isEmpty) return null
        val period = timeline.getPeriodByUid(uid, Timeline.Period())
        return timeline.getWindow(period.windowIndex, Timeline.Window()).mediaItem
    }

    companion object {
        /** The sink's usual processors, with normalization last so the others still see 16-bit audio. */
        fun chain(normalizer: NormalizationProcessor): AudioProcessorChain {
            val base = DefaultAudioSink.DefaultAudioProcessorChain()
            return object : AudioProcessorChain {
                override fun getAudioProcessors(): Array<AudioProcessor> = base.audioProcessors + normalizer
                override fun applyPlaybackParameters(parameters: PlaybackParameters) = base.applyPlaybackParameters(parameters)
                override fun applySkipSilenceEnabled(enabled: Boolean) = base.applySkipSilenceEnabled(enabled)
                override fun getMediaDuration(playoutDuration: Long) = base.getMediaDuration(playoutDuration)
                override fun getSkippedOutputFrameCount() = base.skippedOutputFrameCount
            }
        }
    }
}
