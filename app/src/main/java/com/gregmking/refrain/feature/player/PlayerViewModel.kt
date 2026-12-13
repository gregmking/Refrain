package com.gregmking.refrain.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.gregmking.refrain.library.LibraryRepository
import com.gregmking.refrain.playback.PlayerConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val connection: PlayerConnection,
    library: LibraryRepository,
) : ViewModel() {
    val player: StateFlow<Player?> = connection.player

    /** Album seed colors by album id, live, so colors computed after a song was queued still apply. */
    val seeds: StateFlow<Map<Long, Int>> = library.albums
        .map { albums -> albums.mapNotNull { a -> a.seedColor?.let { a.id to it } }.toMap() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    fun connect() = connection.connect()
}
