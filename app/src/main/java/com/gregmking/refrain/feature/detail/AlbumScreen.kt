package com.gregmking.refrain.feature.detail

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.R
import com.gregmking.refrain.core.design.AlbumTheme
import com.gregmking.refrain.core.design.page
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.ui.CoverArt
import com.gregmking.refrain.core.ui.LocalLikedIds
import com.gregmking.refrain.core.ui.LocalNowPlaying
import com.gregmking.refrain.core.ui.MediaRow
import com.gregmking.refrain.core.ui.rememberMagneticStacks
import com.gregmking.refrain.core.ui.NowPlayingBars
import com.gregmking.refrain.core.ui.PlayShuffleButtons
import com.gregmking.refrain.core.ui.count
import com.gregmking.refrain.core.ui.runningTime
import com.gregmking.refrain.core.ui.trackLength
import com.gregmking.refrain.feature.actions.ActionTarget
import com.gregmking.refrain.feature.actions.LocalMediaActions
import com.gregmking.refrain.feature.actions.SongSwipeRow

/** Album page: big cover, title, artist link, Play/Shuffle, numbered tracks by disc. */
@Composable
fun AlbumScreen(
    id: Long,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onArtist: (Long) -> Unit,
    vm: AlbumViewModel = hiltViewModel<AlbumViewModel, AlbumViewModel.Factory>(key = "album-$id") { it.create(id) },
) {
    val album by vm.album.collectAsStateWithLifecycle()
    val songs by vm.songs.collectAsStateWithLifecycle()
    // Once per song list: the page also recomposes on every song change, play/pause and like.
    val discs = remember(songs) { songs.groupBy { it.discNo ?: 1 }.toSortedMap() }
    val multiDisc = discs.size > 1
    val actions = LocalMediaActions.current
    val now = LocalNowPlaying.current
    val likedIds = LocalLikedIds.current
    val stacks = rememberMagneticStacks()
    val art = album?.let { vm.smallArt(it.artKey) }

    AlbumTheme(album?.seedColor) {
    Surface(color = MaterialTheme.colorScheme.page) {
    DetailScaffold(
        onBack,
        contentPadding,
        onMore = album?.let { a -> { actions(ActionTarget.Album(a.id, a.artistId, a.title, a.artistName, art)) } },
    ) {
        item(contentType = "header") {
            val a = album ?: return@item
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val shape = RoundedCornerShape(28.dp)
                // The medium image the lists already loaded, so the flying cover is never blank.
                CoverArt(
                    vm.smallArt(a.artKey), shape, 224.dp,
                    Modifier.padding(top = 4.dp).shadow(16.dp, shape, ambientColor = MaterialTheme.colorScheme.primary, spotColor = MaterialTheme.colorScheme.primary),
                )
                Text(
                    a.title,
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 18.dp, bottom = 2.dp).semantics { heading() },
                )
                TextButton(
                    onClick = { onArtist(a.artistId) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                    modifier = Modifier.heightIn(min = 36.dp),
                ) {
                    Text(a.artistName, style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    listOfNotNull(a.year?.toString(), count(R.plurals.song_count, a.songCount), runningTime(a.durationMs)).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PlayShuffleButtons(onPlay = vm::play, onShuffle = vm::shuffle, modifier = Modifier.padding(top = 18.dp, bottom = 16.dp))
            }
        }
        discs.forEach { (disc, tracks) ->
            if (multiDisc) {
                item(key = "disc-$disc", contentType = "disc") {
                    Text(
                        stringResource(R.string.disc_number, disc),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 28.dp, top = 12.dp, bottom = 8.dp),
                    )
                }
            }
            itemsIndexed(tracks, key = { _, s -> s.id }, contentType = { _, _ -> "track" }) { i, s ->
                val target = ActionTarget.Song(s.id, s.albumId, s.artistId, s.title, s.artist, art)
                SongSwipeRow(target, stacks.of(disc), i, tracks.size, Modifier.padding(horizontal = 12.dp)) { shape ->
                    MediaRow(
                        title = s.title,
                        subtitle = if (s.artist != album?.artistName) s.artist else null,
                        index = i,
                        count = tracks.size,
                        onClick = { vm.playSong(s.id) },
                        onLongClick = { actions(target) },
                        showArt = false,
                        current = now.isCurrent(s.id),
                        playing = now.playing,
                        liked = s.id in likedIds,
                        leading = {
                            Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
                                // The current song's number smoothly gives way to the now-playing bars.
                                val fade = Motion.fade<Float>()
                                val pop = Motion.component<Float>()
                                AnimatedContent(
                                    targetState = now.isCurrent(s.id),
                                    contentAlignment = Alignment.Center,
                                    transitionSpec = {
                                        ((fadeIn(fade) + scaleIn(pop, initialScale = 0.7f)) togetherWith fadeOut(fade))
                                            .using(SizeTransform(clip = false))
                                    },
                                    label = "track-indicator",
                                ) { active ->
                                    if (active) {
                                        NowPlayingBars(now.playing, MaterialTheme.colorScheme.primary, size = 16.dp)
                                    } else {
                                        Text(
                                            (s.trackNo ?: (i + 1)).toString(),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        },
                        trailing = trackLength(s.durationMs),
                        shape = shape,
                    )
                }
            }
        }
    }
    }
    }
}
