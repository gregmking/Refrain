package com.gregmking.refrain.feature.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.CarouselDefaults
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.R
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.CoverArt
import com.gregmking.refrain.core.ui.LocalLikedIds
import com.gregmking.refrain.core.ui.LocalNowPlaying
import com.gregmking.refrain.core.ui.MediaRow
import com.gregmking.refrain.core.ui.PlayShuffleButtons
import com.gregmking.refrain.core.ui.count
import com.gregmking.refrain.core.ui.runningTime
import com.gregmking.refrain.core.ui.trackLength
import com.gregmking.refrain.feature.actions.ActionTarget
import com.gregmking.refrain.feature.actions.LocalMediaActions

/** Artist page: portrait, counts, Play/Shuffle, liked songs, album carousel, songs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistScreen(
    id: Long,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onAlbum: (Long) -> Unit,
    /** Opens all of the artist's liked songs. */
    onLiked: () -> Unit,
    vm: ArtistViewModel = hiltViewModel<ArtistViewModel, ArtistViewModel.Factory>(key = "artist-$id") { it.create(id) },
) {
    val artist by vm.artist.collectAsStateWithLifecycle()
    val albums by vm.albums.collectAsStateWithLifecycle()
    val songs by vm.songs.collectAsStateWithLifecycle()
    val liked by vm.liked.collectAsStateWithLifecycle()
    val albumArt = albums.associate { it.id to it.artKey }
    val albumTitle = albums.associate { it.id to it.title }
    val actions = LocalMediaActions.current
    val now = LocalNowPlaying.current
    val likedIds = LocalLikedIds.current

    DetailScaffold(
        onBack,
        contentPadding,
        onMore = artist?.let { a -> { actions(ActionTarget.Artist(a.id, a.name, vm.smallArt(a.artKey))) } },
    ) {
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
                        stringResource(R.string.two_parts, count(R.plurals.album_count, a.albumCount), count(R.plurals.song_count, a.songCount)) +
                            "\n" + runningTime(songs.sumOf { it.durationMs }),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            PlayShuffleButtons(onPlay = vm::play, onShuffle = vm::shuffle, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp))
        }

        // A short preview of the songs you've liked by this artist; none liked, no section.
        if (liked.isNotEmpty()) {
            val preview = liked.take(LIKED_PREVIEW)
            val seeAll = liked.size > LIKED_PREVIEW
            val rows = preview.size + if (seeAll) 1 else 0
            item(key = "liked-title", contentType = "title") { SectionTitle(stringResource(R.string.liked_songs)) }
            itemsIndexed(preview, key = { _, s -> "liked-${s.id}" }, contentType = { _, _ -> "song" }) { i, s ->
                MediaRow(
                    title = s.title,
                    subtitle = albumTitle[s.albumId] ?: s.album,
                    index = i,
                    count = rows,
                    onClick = { vm.playLiked(s.id) },
                    onLongClick = {
                        actions(ActionTarget.Song(s.id, s.albumId, s.artistId, s.title, albumTitle[s.albumId] ?: s.album, vm.smallArt(albumArt[s.albumId])))
                    },
                    art = vm.smallArt(albumArt[s.albumId]),
                    current = now.isCurrent(s.id),
                    playing = now.playing,
                    // Every song here is liked, so no heart on each row.
                    artSize = 44.dp,
                    trailing = trackLength(s.durationMs),
                    modifier = Modifier.animateItem().padding(horizontal = 12.dp),
                )
            }
            if (seeAll) {
                item(key = "liked-all", contentType = "see-all") {
                    MediaRow(
                        title = count(R.plurals.see_all_liked, liked.size),
                        subtitle = null,
                        index = rows - 1,
                        count = rows,
                        onClick = onLiked,
                        showArt = false,
                        action = {
                            Icon(
                                painterResource(AppIcons.ChevronRight),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        modifier = Modifier.animateItem().padding(horizontal = 12.dp),
                    )
                }
            }
        }

        if (albums.isNotEmpty()) {
            item(contentType = "albums") {
                SectionTitle(stringResource(R.string.albums))
                val state = rememberCarouselState { albums.size }
                HorizontalMultiBrowseCarousel(
                    state = state,
                    preferredItemWidth = 210.dp,
                    itemSpacing = 8.dp,
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    // One album per swipe.
                    flingBehavior = CarouselDefaults.singleAdvanceFlingBehavior(state),
                    modifier = Modifier.fillMaxWidth().height(190.dp),
                ) { i ->
                    val album = albums[i]
                    val info = carouselItemDrawInfo
                    Box(
                        Modifier
                            .fillMaxSize()
                            .maskClip(MaterialTheme.shapes.extraLarge)
                            .combinedClickable(
                                role = Role.Button,
                                onClickLabel = stringResource(R.string.open_album),
                                onLongClickLabel = stringResource(R.string.more_options),
                                onLongClick = {
                                    actions(ActionTarget.Album(album.id, album.artistId, album.title, album.artistName, vm.smallArt(album.artKey)))
                                },
                            ) { onAlbum(album.id) },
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
            item(contentType = "title") { SectionTitle(stringResource(R.string.songs)) }
            itemsIndexed(songs, key = { _, s -> s.id }, contentType = { _, _ -> "song" }) { i, s ->
                MediaRow(
                    title = s.title,
                    subtitle = albumTitle[s.albumId] ?: s.album,
                    index = i,
                    count = songs.size,
                    onClick = { vm.playSong(s.id) },
                    onLongClick = {
                        actions(ActionTarget.Song(s.id, s.albumId, s.artistId, s.title, albumTitle[s.albumId] ?: s.album, vm.smallArt(albumArt[s.albumId])))
                    },
                    art = vm.smallArt(albumArt[s.albumId]),
                    current = now.isCurrent(s.id),
                    playing = now.playing,
                    liked = s.id in likedIds,
                    artSize = 44.dp,
                    trailing = trackLength(s.durationMs),
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
    }
}

/** Liked songs shown on the artist page before "See all". */
private const val LIKED_PREVIEW = 3

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 12.dp).semantics { heading() },
    )
}
