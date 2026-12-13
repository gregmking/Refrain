package com.gregmking.refrain.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.gregmking.refrain.core.ui.NowPlaying
import com.gregmking.refrain.playback.PlaybackExtras
import java.io.File

/** Which song is loaded and whether it's playing, for marking it in lists. */
@Composable
fun rememberNowPlaying(player: Player?): NowPlaying {
    fun read(p: Player?) = NowPlaying(
        songId = p?.currentMediaItem?.mediaId?.toLongOrNull(),
        // Not isPlaying: that blinks off while the next song buffers.
        playing = p != null && p.playWhenReady &&
            (p.playbackState == Player.STATE_READY || p.playbackState == Player.STATE_BUFFERING),
    )
    var now by remember(player) { mutableStateOf(read(player)) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) { now = read(player) }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    return now
}

/** "Playing from album Glasshouse": the label the service attached to the playlist. */
@Composable
fun rememberPlaylistMetadata(player: Player): MediaMetadata {
    var metadata by remember(player) { mutableStateOf(player.playlistMetadata) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaylistMetadataChanged(mediaMetadata: MediaMetadata) { metadata = mediaMetadata }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    return metadata
}

val MediaMetadata.albumId: Long? get() = extras?.getLong(PlaybackExtras.ALBUM_ID)?.takeIf { it != 0L }
val MediaMetadata.artistId: Long? get() = extras?.getLong(PlaybackExtras.ARTIST_ID)?.takeIf { it != 0L }

/** The cover file behind the item's artwork URI (always a local file in the art cache). */
val MediaMetadata.artFile: File? get() = artworkUri?.path?.let(::File)
