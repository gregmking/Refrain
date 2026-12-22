package com.gregmking.refrain.feature.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gregmking.refrain.R
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.FastScroller
import com.gregmking.refrain.feature.search.LibrarySearchBar
import com.gregmking.refrain.core.ui.formatNumber
import com.gregmking.refrain.library.scan.ScanState

/**
 * How far down a tab is scrolled, kept outside its page: beside a detail page (SplitPane) each
 * selection shows a new copy of the tab, which must start where the last one was. A position
 * rather than one shared LazyGridState, as both copies are on screen while the pages change over.
 */
class GridScroll(var index: Int = 0, var offset: Int = 0) {
    fun reset() { index = 0; offset = 0 }

    companion object {
        val Saver: Saver<GridScroll, Any> = listSaver(save = { listOf(it.index, it.offset) }, restore = { GridScroll(it[0], it[1]) })
    }
}

/**
 * Shared frame for the library tabs: pinned search pill, then a scrolling big title (plus
 * Shuffle on Artists / Albums / Songs), then the tab's content. One adaptive lazy grid (at
 * least 2 columns on phones, more on landscape/tablets), so the Albums grid and full-width
 * list rows share state.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LibraryScaffold(
    title: String,
    subtitle: String?,
    isEmpty: Boolean?,
    scan: ScanState,
    emptyMessage: String,
    contentPadding: PaddingValues,
    scroll: GridScroll,
    onSettings: () -> Unit,
    /** Shuffles the whole library. Null hides the button (Playlists, where it would read as shuffling a playlist). */
    onShuffle: (() -> Unit)?,
    /** Controls on a second line beside the count (Albums: tiles/list). Without them the count sits under the title. */
    subtitleActions: (@Composable () -> Unit)? = null,
    /** Fast-scroller letter for a content item (index excludes the header). */
    sectionLabel: ((Int) -> String?)? = null,
    content: LazyGridScope.() -> Unit,
) {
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
        LibrarySearchBar(onSettings = onSettings)

        val fade = Motion.fade<Float>()
        AnimatedContent(
            targetState = isEmpty,
            transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) },
            label = "library-body",
        ) { empty ->
          val haptics = rememberHaptics()
          // Only the tab's content scrolls; the empty and loading pages must not move its position.
          val gridState = if (empty == false) remember(scroll) { LazyGridState(scroll.index, scroll.offset) } else rememberLazyGridState()
          if (empty == false) LaunchedEffect(gridState, scroll) {
              snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }.collect { (index, offset) ->
                  scroll.index = index
                  scroll.offset = offset
              }
          }
          Box(Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = ALBUM_GRID_COLUMNS,
                state = gridState,
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = contentPadding.calculateBottomPadding() + 24.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "title") {
                  Column(Modifier.padding(start = 8.dp, end = 4.dp, top = 20.dp, bottom = 12.dp)) {
                    val countText: @Composable () -> Unit = {
                        Text(
                            subtitle.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(
                        // Same height with or without Shuffle, so the title sits in the same place on every tab.
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
                        }
                        if (onShuffle != null) Button(
                            onClick = { haptics.press(); onShuffle() },
                            shapes = ButtonDefaults.shapes(),
                            enabled = empty == false,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(painterResource(AppIcons.Shuffle), contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.shuffle))
                        }
                    }
                    // The count always gets its own row, actions or not, so the title and Shuffle sit
                    // in the same place on every tab.
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 40.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) { countText() }
                        if (empty == false) subtitleActions?.invoke()
                    }
                  }
                }
                when (empty) {
                    null -> Unit
                    true -> item(span = { GridItemSpan(maxLineSpan) }, contentType = "empty") {
                        EmptyState(scan, emptyMessage)
                    }
                    false -> content()
                }
            }
            if (empty == false && sectionLabel != null) {
                FastScroller(
                    state = gridState,
                    label = { i -> if (i == 0) null else sectionLabel(i - 1) },
                    bottomInset = contentPadding.calculateBottomPadding(),
                    modifier = Modifier.align(Alignment.TopEnd),
                )
            }
          }
        }
    }
}


/** Empty library: either the first scan in progress (wavy progress) or a gentle explanation. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyState(scan: ScanState, message: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 120.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
            when (scan) {
                is ScanState.ReadingTags -> {
                    Text(stringResource(R.string.reading_your_music), style = MaterialTheme.typography.titleLarge)
                    LinearWavyProgressIndicator(
                        progress = { if (scan.total == 0) 0f else scan.done.toFloat() / scan.total },
                        modifier = Modifier.fillMaxWidth(0.7f),
                    )
                    Text(
                        stringResource(R.string.songs_read_progress, formatNumber(scan.done), formatNumber(scan.total)),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> Text(
                    message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * Adaptive grid columns that stay at least [minCount] wide (so narrow phones always keep 2 album
 * columns) and expand to 3–4+ columns on landscape phones, foldables and tablets.
 */
internal data class AdaptiveMinColumns(private val minSize: Dp, private val minCount: Int = 2) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val count = maxOf((availableSize + spacing) / (minSize.roundToPx() + spacing), minCount)
        val total = (availableSize - spacing * (count - 1)).coerceAtLeast(0)
        val base = total / count
        val extra = total % count
        return List(count) { i -> base + if (i < extra) 1 else 0 }
    }
}

internal val ALBUM_GRID_COLUMNS: GridCells = AdaptiveMinColumns(176.dp, minCount = 2)
