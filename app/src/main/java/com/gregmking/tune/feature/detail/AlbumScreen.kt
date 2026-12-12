package com.gregmking.tune.feature.detail

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import com.gregmking.tune.core.motion.sharedElement
import com.gregmking.tune.core.motion.SharedKeys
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.material3.Surface
import com.gregmking.tune.core.design.AlbumTheme
import com.gregmking.tune.core.design.page
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.tune.core.ui.CoverArt
import com.gregmking.tune.core.ui.MediaRow
import com.gregmking.tune.core.ui.PlayShuffleButtons
import com.gregmking.tune.core.ui.count
import com.gregmking.tune.core.ui.runningTime
import com.gregmking.tune.core.ui.trackLength

/** Album page (mockup: AlbumDetail): big cover, title, artist link, Play/Shuffle, numbered tracks by disc. */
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
    val discs = songs.groupBy { it.discNo ?: 1 }.toSortedMap()
    val multiDisc = discs.size > 1

    AlbumTheme(album?.seedColor) {
    Surface(color = MaterialTheme.colorScheme.page) {
    DetailScaffold(onBack, contentPadding) {
        item(contentType = "header") {
            val a = album ?: return@item
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val shape = RoundedCornerShape(28.dp)
                // The medium image the lists already loaded, so the flying cover is never blank.
                CoverArt(
                    vm.smallArt(a.artKey), shape, 224.dp,
                    Modifier.padding(top = 4.dp).sharedElement(SharedKeys.albumArt(a.id)).shadow(16.dp, shape, ambientColor = MaterialTheme.colorScheme.primary, spotColor = MaterialTheme.colorScheme.primary),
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
                    listOfNotNull(a.year?.toString(), count(a.songCount, "song"), runningTime(a.durationMs)).joinToString(" · "),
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
                        "Disc $disc",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 28.dp, top = 12.dp, bottom = 8.dp),
                    )
                }
            }
            itemsIndexed(tracks, key = { _, s -> s.id }, contentType = { _, _ -> "track" }) { i, s ->
                MediaRow(
                    title = s.title,
                    subtitle = if (s.artist != album?.artistName) s.artist else null,
                    index = i,
                    count = tracks.size,
                    onClick = { vm.playSong(s.id) },
                    showArt = false,
                    leading = {
                        Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
                            Text(
                                (s.trackNo ?: (i + 1)).toString(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    trailing = trackLength(s.durationMs),
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
    }
    }
    }
}
