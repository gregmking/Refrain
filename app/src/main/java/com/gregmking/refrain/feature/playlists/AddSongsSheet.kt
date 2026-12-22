package com.gregmking.refrain.feature.playlists

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gregmking.refrain.R
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.CoverArt
import com.gregmking.refrain.core.ui.SegmentGap
import com.gregmking.refrain.core.ui.formatNumber
import com.gregmking.refrain.core.ui.segmentedColors
import com.gregmking.refrain.feature.search.highlight
import com.gregmking.refrain.feature.search.queryWords
import com.gregmking.refrain.library.Covers
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.library.model.TagNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Multi-select song picker opened from inside a user playlist: filters library songs not yet in
 * the playlist by title, artist or album, and adds all chosen songs in one pass.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AddSongsSheet(
    songs: List<SongEntity>,
    existingIds: Set<Long>,
    covers: Covers,
    onAdd: (List<Long>) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val queryState = rememberTextFieldState()
    val query = queryState.text.toString()
    // Keeps selection in tap order and survives rotation; guard against double-tapping Add while hiding.
    val selected = rememberSaveable(
        saver = listSaver(
            save = { it.toList() },
            restore = { it.toMutableStateList() },
        ),
    ) { mutableStateListOf<Long>() }
    var adding by remember { mutableStateOf(false) }
    val selectedSet = remember(selected.size) { selected.toHashSet() }
    val available = remember(songs, existingIds) { songs.filterNot { it.id in existingIds } }
    val indexed by produceState<Pair<List<SongEntity>, List<Pair<SongEntity, String>>>?>(null, available) {
        value = available to withContext(Dispatchers.Default) {
            available.map { it to TagNormalizer.searchKey("${it.title} ${it.artist} ${it.album}") }
        }
    }
    val words = remember(query) { queryWords(query) }
    val filteredMatches by produceState(available, available, indexed, words) {
        if (words.isEmpty()) return@produceState
        val table = indexed?.takeIf { it.first === available }?.second
        value = withContext(Dispatchers.Default) {
            if (table != null) {
                table.mapNotNull { (song, key) -> song.takeIf { words.all { w -> w in key } } }
            } else {
                filterSongsForPlaylist(available, words)
            }
        }
    }
    val filtered = if (words.isEmpty()) available else filteredMatches
    val c = MaterialTheme.colorScheme

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Column(Modifier.fillMaxSize().imePadding()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 16.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    stringResource(R.string.add_songs),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                Button(
                    onClick = {
                        if (adding) return@Button
                        adding = true
                        val ids = selected.toList()
                        haptics.confirm()
                        scope.launch { state.hide() }.invokeOnCompletion {
                            onDismiss()
                            onAdd(ids)
                        }
                    },
                    enabled = selected.isNotEmpty() && !adding,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(
                        if (selected.isEmpty()) stringResource(R.string.add)
                        else pluralStringResource(R.plurals.add_n_songs, selected.size, formatNumber(selected.size)),
                    )
                }
            }

            if (available.isNotEmpty()) {
                Surface(
                    shape = CircleShape,
                    color = c.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 12.dp)
                        .heightIn(min = 48.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            painterResource(AppIcons.Search),
                            contentDescription = null,
                            tint = c.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) {
                                Text(
                                    stringResource(R.string.search_hint),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = c.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                state = queryState,
                                lineLimits = TextFieldLineLimits.SingleLine,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.onSurface),
                                cursorBrush = SolidColor(c.primary),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            )
                        }
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { queryState.clearText() }, shapes = IconButtonDefaults.shapes()) {
                                Icon(painterResource(AppIcons.Close), contentDescription = stringResource(R.string.clear))
                            }
                        } else {
                            Spacer(Modifier.size(12.dp))
                        }
                    }
                }
            }

            when {
                available.isEmpty() -> EmptyPickerMessage(stringResource(R.string.all_songs_in_playlist))
                filtered.isEmpty() -> EmptyPickerMessage(stringResource(R.string.search_no_results, query.trim()))
                else -> LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp + navBar),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    itemsIndexed(filtered, key = { _, s -> s.id }, contentType = { _, _ -> "song" }) { i, song ->
                        val checked = song.id in selectedSet
                        val shapes = ListItemDefaults.segmentedShapes(i, filtered.size)
                        val subtitle = stringResource(R.string.two_parts, song.artist, song.album)
                        SegmentedListItem(
                            onClick = {
                                haptics.tick()
                                if (checked) selected.remove(song.id) else selected.add(song.id)
                            },
                            shapes = if (checked) shapes.copy(shape = shapes.selectedShape) else shapes,
                            colors = if (checked) {
                                segmentedColors(c.primaryContainer).copy(
                                    contentColor = c.onPrimaryContainer,
                                    supportingContentColor = c.onPrimaryContainer.copy(alpha = 0.8f),
                                    trailingContentColor = c.onPrimaryContainer,
                                )
                            } else {
                                segmentedColors(c.surfaceContainerHigh)
                            },
                            leadingContent = { CoverArt(covers[song.albumId], RoundedCornerShape(10.dp), 44.dp) },
                            supportingContent = {
                                Text(
                                    highlight(subtitle, words, if (checked) c.onPrimaryContainer else c.onSurface),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            trailingContent = {
                                if (checked) {
                                    Icon(painterResource(AppIcons.Check), contentDescription = null)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = if (i < filtered.lastIndex) SegmentGap else 0.dp)
                                .semantics {
                                    role = Role.Checkbox
                                    toggleableState = ToggleableState(checked)
                                },
                        ) {
                            Text(
                                highlight(song.title, words, if (checked) c.onPrimaryContainer else c.onSurface),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyPickerMessage(text: String) {
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Songs whose title, artist or album contains every folded query word, preserving [songs]' order. */
internal fun filterSongsForPlaylist(songs: List<SongEntity>, words: List<String>): List<SongEntity> {
    if (words.isEmpty()) return songs
    return songs.filter { song ->
        val haystack = TagNormalizer.searchKey("${song.title} ${song.artist} ${song.album}")
        words.all { it in haystack }
    }
}
