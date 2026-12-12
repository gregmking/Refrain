package com.gregmking.tune.feature.player

import androidx.lifecycle.ViewModel
import androidx.media3.common.Player
import com.gregmking.tune.playback.PlayerConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(private val connection: PlayerConnection) : ViewModel() {
    val player: StateFlow<Player?> = connection.player
    fun connect() = connection.connect()
}
