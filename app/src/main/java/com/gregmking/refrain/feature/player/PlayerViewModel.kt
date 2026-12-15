package com.gregmking.refrain.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.gregmking.refrain.feature.actions.ActionTarget
import com.gregmking.refrain.library.LibraryRepository
import com.gregmking.refrain.library.UserDataRepository
import com.gregmking.refrain.playback.EnqueueArgs
import com.gregmking.refrain.playback.PlayContext
import com.gregmking.refrain.playback.PlayerConnection
import com.gregmking.refrain.playback.SleepTimer
import com.gregmking.refrain.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val connection: PlayerConnection,
    library: LibraryRepository,
    private val userData: UserDataRepository,
    settings: SettingsRepository,
) : ViewModel() {
    val likedIds: StateFlow<Set<Long>> = userData.likedIds.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    fun setLiked(songId: Long, liked: Boolean) = viewModelScope.launch { userData.setLiked(songId, liked) }
    val matchCoverBrightness: StateFlow<Boolean> = settings.matchCoverBrightness.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun saveQueueAsPlaylist(name: String, songIds: List<Long>, onDone: (Boolean) -> Unit) = viewModelScope.launch {
        val clean = name.trim()
        if (clean.isEmpty() || songIds.isEmpty()) {
            onDone(false)
            return@launch
        }
        userData.createPlaylist(clean, songIds)
        onDone(true)
    }

    fun clearUpNext() = connection.clearUpNext()

    val player: StateFlow<Player?> = connection.player

    /** Album seed colors by album id, live, so colors computed after a song was queued still apply. */
    val seeds: StateFlow<Map<Long, Int>> = library.seeds

    fun connect() = connection.connect()

    val sleepTimer: StateFlow<SleepTimer> = connection.sleepTimer
    fun setSleepTimer(minutes: Int) = connection.setSleepTimer(minutes)
    fun audioSession(): Int = connection.audioSession()

    fun enqueue(target: ActionTarget, next: Boolean) = when (target) {
        is ActionTarget.Song -> connection.enqueue(EnqueueArgs.KIND_SONG, target.id, next)
        is ActionTarget.Album -> connection.enqueue(PlayContext.KIND_ALBUM, target.id, next)
        is ActionTarget.Artist -> connection.enqueue(PlayContext.KIND_ARTIST, target.id, next)
    }
}
