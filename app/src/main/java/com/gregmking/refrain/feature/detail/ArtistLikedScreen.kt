package com.gregmking.refrain.feature.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.R
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.CoverArt
import com.gregmking.refrain.core.ui.LocalNowPlaying
import com.gregmking.refrain.core.ui.MediaRow
import com.gregmking.refrain.core.ui.PlayShuffleButtons
import com.gregmking.refrain.core.ui.count
import com.gregmking.refrain.core.ui.rememberMagneticStackState
import com.gregmking.refrain.core.ui.runningTime
import com.gregmking.refrain.core.ui.trackLength
import com.gregmking.refrain.feature.actions.ActionTarget
import com.gregmking.refrain.feature.actions.LocalMediaActions
import com.gregmking.refrain.feature.actions.SongSwipeRow
import com.gregmking.refrain.feature.playlists.IconTile

/**
 * All of the songs you've liked by one artist, most recently liked first: the artist's portrait
 * with a heart, count and running time, Play/Shuffle, then the songs. Opened from the artist page.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ArtistLikedScreen(
    artistId: Long,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    vm: ArtistLikedViewModel = hiltViewModel<ArtistLikedViewModel, ArtistLikedViewModel.Factory>(key = "artist-liked-$artistId") {
        it.create(artistId)
    },
) {
    val artist by vm.artist.collectAsStateWithLifecycle()
    val loaded by vm.songs.collectAsStateWithLifecycle()
    val covers by vm.covers.collectAsStateWithLifecycle()
    val songs = loaded.orEmpty()
    val actions = LocalMediaActions.current
    val stack = rememberMagneticStackState()
    val now = LocalNowPlaying.current

    DetailScaffold(onBack, contentPadding) {
        item(contentType = "header") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box {
                    CoverArt(vm.smallArt(artist?.artKey), CircleShape, 160.dp)
                    // The Liked songs tile, ringed in the page color so it sits on the portrait's edge.
                    val badge = MaterialShapes.Cookie9Sided.toShape()
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 4.dp, y = 4.dp)
                            .clip(badge)
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(4.dp),
                    ) {
                        IconTile(AppIcons.FavoriteFilled, 52.dp)
                    }
                }
                Text(
                    stringResource(R.string.liked_songs),
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 18.dp).semantics { heading() },
                )
                Text(
                    artist?.name.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
                )
                if (loaded != null) {
                    Text(
                        listOfNotNull(count(R.plurals.song_count, songs.size), songs.takeIf { it.isNotEmpty() }?.let { runningTime(it.sumOf { s -> s.durationMs }) })
                            .joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (songs.isNotEmpty()) {
                    PlayShuffleButtons(onPlay = vm::play, onShuffle = vm::shuffle, modifier = Modifier.padding(top = 18.dp, bottom = 16.dp))
                } else if (loaded != null) {
                    // Every song here was unliked while the page was open.
                    Text(
                        stringResource(R.string.empty_liked),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 32.dp),
                    )
                }
            }
        }
        loadingItem(loaded == null)
        itemsIndexed(songs, key = { _, s -> s.id }, contentType = { _, _ -> "song" }) { i, s ->
            val art = covers[s.albumId]
            val target = ActionTarget.Song(s.id, s.albumId, s.artistId, s.title, s.album, art)
            SongSwipeRow(target, stack, i, songs.size, Modifier.animateItem().padding(horizontal = 12.dp)) { shape ->
                MediaRow(
                    title = s.title,
                    subtitle = s.album,
                    index = i,
                    count = songs.size,
                    onClick = { vm.playSong(s.id) },
                    onLongClick = { actions(target) },
                    art = art,
                    current = now.isCurrent(s.id),
                    playing = now.playing,
                    // Every song here is liked, so no heart on each row.
                    trailing = trackLength(s.durationMs),
                    shape = shape,
                )
            }
        }
    }
}
