package com.gregmking.refrain.playback

import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.os.Bundle

/** The sleep timer as the service reports it: off, a time to stop at, or the end of the song. */
data class SleepTimer(
    /** Wall-clock time playback stops, or 0. */
    val endsAt: Long = 0,
    val endOfSong: Boolean = false,
) {
    val on: Boolean get() = endsAt > 0 || endOfSong

    /** Next timer state for a [SleepArgs] command at [nowMs]. */
    internal fun next(minutes: Int, nowMs: Long): SleepTimer = when {
        minutes == SleepArgs.EXTEND_FIVE || minutes == SleepArgs.EXTEND_FIFTEEN ->
            SleepTimer(endsAt = maxOf(endsAt, nowMs) - minutes * 60_000L)
        minutes == SleepArgs.END_OF_SONG -> SleepTimer(endOfSong = true)
        minutes > 0 -> SleepTimer(endsAt = nowMs + minutes * 60_000L)
        else -> OFF
    }

    companion object {
        val OFF = SleepTimer()
    }
}

/**
 * What the service shares with the app through its session extras: the sleep timer, and the
 * audio session an equalizer attaches to.
 */
internal object SessionExtras {
    private const val SLEEP_AT = "sleep_at"
    private const val SLEEP_END_OF_SONG = "sleep_end_of_song"
    private const val AUDIO_SESSION = "audio_session"

    fun bundle(timer: SleepTimer, audioSession: Int) = Bundle().apply {
        putLong(SLEEP_AT, timer.endsAt)
        putBoolean(SLEEP_END_OF_SONG, timer.endOfSong)
        putInt(AUDIO_SESSION, audioSession)
    }

    fun sleepTimer(extras: Bundle) = SleepTimer(extras.getLong(SLEEP_AT), extras.getBoolean(SLEEP_END_OF_SONG))
    fun audioSession(extras: Bundle): Int = extras.getInt(AUDIO_SESSION)
}

/** Arguments of [Commands.SET_SLEEP_TIMER]. */
internal object SleepArgs {
    const val OFF = 0
    const val END_OF_SONG = -1
    const val EXTEND_FIVE = -5
    const val EXTEND_FIFTEEN = -15
    private const val MINUTES = "minutes"

    fun bundle(minutes: Int) = Bundle().apply { putInt(MINUTES, minutes) }
    fun minutes(args: Bundle): Int = args.getInt(MINUTES, OFF)
}

/**
 * The system's equalizer panel (MusicFX on Pixels) or an equalizer app, for our audio session.
 * Only shown where one is installed.
 */
object Equalizer {
    fun intent(context: Context, audioSession: Int): Intent =
        Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
            .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSession)
            .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
            .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)

    fun available(context: Context): Boolean =
        Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).resolveActivity(context.packageManager) != null

    /** Tells equalizers our session opened or closed, so their settings apply to it. */
    fun announce(context: Context, audioSession: Int, open: Boolean) {
        val action = if (open) AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION else AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION
        context.sendBroadcast(
            Intent(action)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSession)
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC),
        )
    }
}
