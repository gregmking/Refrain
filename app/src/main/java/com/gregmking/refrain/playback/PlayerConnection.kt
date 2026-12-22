package com.gregmking.refrain.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.gregmking.refrain.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The app's handle on [PlaybackService]: one MediaController for the whole process.
 * Screens ask it to play a context; Now Playing and the mini player read [player].
 */
@Singleton
class PlayerConnection @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val _player = MutableStateFlow<MediaController?>(null)
    val player: StateFlow<Player?> = _player.asStateFlow()
    private var connecting = false // touched on the main thread only

    private val extras = MutableStateFlow(Bundle.EMPTY)
    val sleepTimer: StateFlow<SleepTimer> = extras.map(SessionExtras::sleepTimer)
        .stateIn(scope, SharingStarted.Eagerly, SleepTimer.OFF)

    /** The player's audio session, for an equalizer; 0 until connected. */
    fun audioSession(): Int = SessionExtras.audioSession(extras.value)

    /**
     * Connects once. If nothing is loaded, restores the last session paused, so the mini player
     * shows it. A failed connection is tried again a moment later, and a lost one (the service
     * killed or crashed while the app lives on) is made again, so the app never ends up without
     * a player until it's restarted.
     */
    fun connect() {
        if (connecting) return
        connecting = true
        scope.launch(Dispatchers.Main) {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            var wait = 500L
            while (true) {
                try {
                    val controller = MediaController.Builder(context, token)
                        .setListener(object : MediaController.Listener {
                            override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
                                this@PlayerConnection.extras.value = extras
                            }

                            override fun onDisconnected(controller: MediaController) {
                                if (_player.value !== controller) return
                                Log.w("PlayerConnection", "Lost the connection to playback; reconnecting")
                                _player.value = null
                                extras.value = Bundle.EMPTY
                                controller.release()
                                connecting = false
                                connect()
                            }
                        })
                        .buildAsync().await()
                    if (!controller.isConnected) {
                        controller.release()
                        delay(wait)
                        wait = (wait * 2).coerceAtMost(10_000)
                        continue
                    }
                    extras.value = controller.sessionExtras
                    if (controller.mediaItemCount == 0) {
                        controller.sendCustomCommand(SessionCommand(Commands.RESTORE, Bundle.EMPTY), Bundle.EMPTY)
                    }
                    _player.value = controller
                    return@launch
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("PlayerConnection", "Couldn't connect to playback; trying again", e)
                    delay(wait)
                    wait = (wait * 2).coerceAtMost(10_000)
                }
            }
        }
    }

    /** Adds a song (kind [EnqueueArgs.KIND_SONG]), album or artist after the current song or at the end. */
    fun enqueue(kind: String, id: Long, next: Boolean) =
        send(SessionCommand(Commands.ENQUEUE, Bundle.EMPTY), EnqueueArgs.bundle(kind, id, next))

    /** Minutes, [SleepArgs.END_OF_SONG] or [SleepArgs.OFF]. */
    fun setSleepTimer(minutes: Int) = send(SessionCommand(Commands.SET_SLEEP_TIMER, Bundle.EMPTY), SleepArgs.bundle(minutes))

    /** Removes every song queued after the current one. */
    fun clearUpNext() = send(SessionCommand(Commands.CLEAR_UP_NEXT, Bundle.EMPTY), Bundle.EMPTY)

    private fun send(command: SessionCommand, args: Bundle) = withController { it.sendCustomCommand(command, args) }

    /** Runs [block] on the main thread once playback is connected, connecting first if need be. */
    private fun withController(block: (MediaController) -> Unit) {
        connect()
        scope.launch(Dispatchers.Main) { block(_player.filterNotNull().first()) }
    }

    /**
     * A voice request made on the phone ("play Cloudkicker on Refrain"): handed to the session as
     * a search, the same way Android Auto's arrive (PlaybackService.onSetMediaItems).
     */
    fun playFromSearch(query: String, extras: Bundle) = withController { controller ->
        val request = MediaItem.RequestMetadata.Builder().setSearchQuery(query).setExtras(extras).build()
        controller.setMediaItem(MediaItem.Builder().setRequestMetadata(request).build())
        controller.prepare()
        controller.play()
    }

    /** Plays a file from another app that isn't in the library, on its own. */
    fun playFile(uri: android.net.Uri, title: String) = send(SessionCommand(Commands.PLAY_URI, Bundle.EMPTY), UriArgs.bundle(uri, title))

    fun play(playContext: PlayContext, startSongId: Long? = null, shuffle: Boolean = false) =
        send(SessionCommand(Commands.PLAY_CONTEXT, Bundle.EMPTY), PlayArgs.bundle(playContext, startSongId, shuffle))
}
