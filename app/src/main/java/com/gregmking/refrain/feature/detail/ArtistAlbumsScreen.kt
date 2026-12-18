package com.gregmking.refrain.feature.detail

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.R
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.count
import com.gregmking.refrain.feature.actions.ActionTarget
import com.gregmking.refrain.feature.actions.LocalMediaActions
import com.gregmking.refrain.feature.library.ALBUM_GRID_COLUMNS
import com.gregmking.refrain.feature.library.AlbumTile

/**
 * All of one artist's albums as a grid, like the Albums tab, with a connected Newest / Oldest /
 * A–Z toggle so an early album is one tap away. Opened from "See all" on the artist page.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ArtistAlbumsScreen(
    artistId: Long,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onAlbum: (Long) -> Unit,
    vm: ArtistAlbumsViewModel = hiltViewModel<ArtistAlbumsViewModel, ArtistAlbumsViewModel.Factory>(key = "artist-albums-$artistId") {
        it.create(artistId)
    },
) {
    val artist by vm.artist.collectAsStateWithLifecycle()
    val loaded by vm.albums.collectAsStateWithLifecycle()
    var order by rememberSaveable { mutableStateOf(ArtistAlbumOrder.Newest) }
    val albums = remember(loaded, order) { loaded.orEmpty().ordered(order) }
    val actions = LocalMediaActions.current
    val haptics = rememberHaptics()
    val layoutDirection = LocalLayoutDirection.current

    Column(
        Modifier
            .fillMaxSize()
            .padding(
                start = contentPadding.calculateStartPadding(layoutDirection),
                end = contentPadding.calculateEndPadding(layoutDirection),
            )
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp)) {
            IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                Icon(painterResource(AppIcons.ArrowBack), contentDescription = stringResource(R.string.back))
            }
        }
        LazyVerticalGrid(
            columns = ALBUM_GRID_COLUMNS,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 16.dp)) {
                    Text(stringResource(R.string.albums), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                    Text(
                        listOfNotNull(artist?.name, loaded?.let { count(R.plurals.album_count, it.size) }).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    // A single-select connected button group: M3 Expressive's replacement for segmented buttons.
                    Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                        val options = listOf(
                            ArtistAlbumOrder.Newest to R.string.sort_newest,
                            ArtistAlbumOrder.Oldest to R.string.sort_oldest,
                            ArtistAlbumOrder.Title to R.string.sort_a_z,
                        )
                        options.forEachIndexed { i, (o, label) ->
                            ToggleButton(
                                checked = order == o,
                                onCheckedChange = { if (order != o) { haptics.tick(); order = o } },
                                shapes = when (i) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                },
                                interactionSource = remember { MutableInteractionSource() },
                                modifier = Modifier.heightIn(min = 40.dp),
                            ) {
                                Text(stringResource(label))
                            }
                        }
                    }
                }
            }
            items(albums, key = { it.id }, contentType = { "tile" }) { a ->
                AlbumTile(
                    vm.smallArt(a.artKey),
                    a.title,
                    a.year?.toString().orEmpty(),
                    Modifier.animateItem(),
                    onLongClick = { actions(ActionTarget.Album(a.id, a.artistId, a.title, a.artistName, vm.smallArt(a.artKey))) },
                ) { onAlbum(a.id) }
            }
        }
    }
}
