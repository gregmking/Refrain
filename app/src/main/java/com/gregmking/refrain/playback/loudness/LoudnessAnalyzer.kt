package com.gregmking.refrain.playback.loudness

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

/** Decodes a whole song with the phone's own decoders and measures it. Takes about a second. */
@Singleton
class LoudnessAnalyzer @Inject constructor(@ApplicationContext private val context: Context) {

    /** The size of the song's file, which tells a changed file from a measured one. */
    fun fileSize(uri: Uri): Long? = try {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
    } catch (e: Exception) {
        null
    }

    suspend fun measure(uri: Uri): Loudness? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        val thread = HandlerThread("Loudness").apply { start() }
        val handler = Handler(thread.looper)
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)

            // Driven by the decoder's callbacks, which hand over each buffer the moment it's ready:
            // much faster than polling, since a song is thousands of short frames.
            val done = CompletableDeferred<Loudness?>()
            codec.setCallback(object : MediaCodec.Callback() {
                var meter: LoudnessMeter? = null
                var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                var float = false
                var samples = FloatArray(0)
                var shorts = ShortArray(0)
                var inputDone = false

                override fun onInputBufferAvailable(codec: MediaCodec, index: Int) = guard {
                    if (inputDone || done.isCompleted) return@guard
                    val size = extractor.readSampleData(codec.getInputBuffer(index)!!, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }

                override fun onOutputFormatChanged(codec: MediaCodec, out: MediaFormat) = guard {
                    // A key the decoder leaves out keeps the input format's value.
                    channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT, channels)
                    val encoding = out.getInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    // Read below as 16-bit or float only: other sample sizes would measure as noise.
                    check(encoding == AudioFormat.ENCODING_PCM_16BIT || encoding == AudioFormat.ENCODING_PCM_FLOAT) {
                        "Unsupported PCM encoding $encoding"
                    }
                    float = encoding == AudioFormat.ENCODING_PCM_FLOAT
                    meter = LoudnessMeter(out.getInteger(MediaFormat.KEY_SAMPLE_RATE, format.getInteger(MediaFormat.KEY_SAMPLE_RATE)), channels)
                }

                override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) = guard {
                    if (done.isCompleted) return@guard
                    // Some decoders never announce a format; their input format then holds.
                    val meter = meter ?: LoudnessMeter(format.getInteger(MediaFormat.KEY_SAMPLE_RATE), channels).also { meter = it }
                    if (info.size > 0) {
                        val buffer = codec.getOutputBuffer(index)!!.order(ByteOrder.nativeOrder())
                        buffer.limit(info.offset + info.size).position(info.offset)
                        val count = if (float) info.size / 4 else info.size / 2
                        if (samples.size < count) samples = FloatArray(count)
                        if (float) {
                            buffer.asFloatBuffer().get(samples, 0, count)
                        } else {
                            if (shorts.size < count) shorts = ShortArray(count)
                            buffer.asShortBuffer().get(shorts, 0, count)
                            for (s in 0 until count) samples[s] = shorts[s] * (1f / 32768f)
                        }
                        meter.add(samples, count - count % channels)
                    }
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        done.complete(meter.integrated()?.let { Loudness(it, LoudnessMeter.decibels(meter.peak)) })
                    }
                }

                override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) {
                    done.completeExceptionally(e)
                }

                /** A failure ends this measurement, never the app. */
                inline fun guard(block: () -> Unit) {
                    try { block() } catch (e: Exception) { done.completeExceptionally(e) }
                }
            }, handler)
            codec.configure(format, null, null, 0)
            codec.start()
            // A decoder that stops calling back mustn't hold up every song after this one.
            val durationMs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) / 1000 else 0L
            val result = withTimeoutOrNull(MIN_TIMEOUT_MS + durationMs / 10) { done.await() }
            if (result == null && !done.isCompleted) Log.w(TAG, "Gave up measuring a song: the decoder stalled")
            return result
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Couldn't measure a song", e)
            return null
        } finally {
            // Stopped on the callback thread itself, so a callback can never run mid-stop (a
            // measurement is cancelled whenever the queue changes).
            withContext(NonCancellable + handler.asCoroutineDispatcher()) {
                try { codec?.stop() } catch (_: Exception) {}
                codec?.release()
            }
            thread.quitSafely()
            thread.join(1_000)
            extractor.release()
        }
    }

    private companion object {
        const val TAG = "Loudness"

        /** How long a measurement may take, plus a tenth of the song's length: decoding runs far faster than that. */
        const val MIN_TIMEOUT_MS = 30_000L
    }
}
