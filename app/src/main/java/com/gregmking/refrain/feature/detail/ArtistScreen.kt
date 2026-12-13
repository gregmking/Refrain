package com.gregmking.refrain.feature.detail

import com.gregmking.refrain.core.motion.QuickSettle
import androidx.compose.material3.carousel.CarouselDefaults
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.core.ui.CoverArt
import com.gregmking.refrain.core.ui.MediaRow
import com.gregmking.refrain.core.ui.PlayShuffleButtons
import com.gregmking.refrain.core.ui.count
import com.gregmking.refrain.core.ui.runningTime
import com.gregmking.refrain.core.ui.trackLength

/** Artist page (mockup: ArtistDetail): portrait, counts, Play/Shuffle, album carousel, songs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistScreen(
    id: Long,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onAlbum: (Long) -> Unit,
    vm: ArtistViewModel = hiltViewModel<ArtistViewModel, ArtistViewModel.Factory>(key = "artist-$id") { it.create(id) },
) {
    val artist by vm.artist.collectAsStateWithLifecycle()
    val albums by vm.albums.collectAsStateWithLifecycle()
    val songs by vm.songs.collectAsStateWithLifecycle()
    val albumArt = albums.associate { it.id to it.artKey }
    val albumTitle = albums.associate { it.id to it.title }

    DetailScaffold(onBack, contentPadding) {
        item(contentType = "header") {
            val a = artist ?: return@item
            Row(
                Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                CoverArt(vm.smallArt(a.artKey), CircleShape, 112.dp)
                Column {
                    Text(a.name, style = MaterialTheme.typography.headlineMedium, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                    Text(
                        "${count(a.albumCount, "album")} · ${count(a.songCount, "song")}\n${runningTime(songs.sumOf { it.durationMs })}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            PlayShuffleButtons(onPlay = vm::play, onShuffle = vm::shuffle, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp))
        }

        if (albums.isNotEmpty()) {
            item(contentType = "albums") {
                SectionTitle("Albums")
                val state = rememberCarouselState { albums.size }
                HorizontalMultiBrowseCarousel(
                    state = state,
                    preferredItemWidth = 210.dp,
                    itemSpacing = 8.dp,
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    // One album per swipe, settling quickly: the default snap's slow spring kept
                    // the carousel "moving" long after it looked still, so a tap only stopped it.
                    flingBehavior = CarouselDefaults.singleAdvanceFlingBehavior(state, snapAnimationSpec = QuickSettle),
                    modifier = Modifier.fillMaxWidth().height(190.dp),
                ) { i ->
                    val album = albums[i]
                    val info = carouselItemDrawInfo
                    Box(
                        Modifier
                            .fillMaxSize()
                            .maskClip(MaterialTheme.shapes.extraLarge)
                            .clickable(role = Role.Button, onClickLabel = "Open album") { onAlbum(album.id) },
                    ) {
                        // No shared element here: carousel items resize as the carousel scrolls, so a cover
                        // flying back has no stable target and would snap into place.
                        CoverArt(vm.smallArt(album.artKey), MaterialTheme.shapes.extraLarge, 210.dp, Modifier.fillMaxSize())
                        // Caption only on the large item: it fades in over the last 15% of growth.
                        val shown = ((info.size / info.maxSize - 0.85f) / 0.15f).coerceIn(0f, 1f)
                        Column(
                            Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .graphicsLayer { alpha = shown }
                                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                                .padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 12.dp),
                        ) {
                            Text(album.title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            album.year?.let { Text(it.toString(), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f)) }
                        }
                    }
                }
            }
        }

        if (songs.isNotEmpty()) {
            item(contentType = "title") { SectionTitle("Songs") }
            itemsIndexed(songs, key = { _, s -> s.id }, contentType = { _, _ -> "song" }) { i, s ->
                MediaRow(
                    title = s.title,
                    subtitle = albumTitle[s.albumId] ?: s.album,
                    index = i,
                    count = songs.size,
                    onClick = { vm.playSong(s.id) },
                    art = vm.smallArt(albumArt[s.albumId]),
                    artSize = 44.dp,
                    trailing = trackLength(s.durationMs),
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 12.dp).semantics { heading() },
    )
}
