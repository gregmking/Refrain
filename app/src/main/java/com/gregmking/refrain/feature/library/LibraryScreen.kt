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
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gregmking.refrain.R
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.motion.rememberResponsiveFling
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.FastScroller
import com.gregmking.refrain.core.ui.LibraryTopBar
import com.gregmking.refrain.core.ui.formatNumber
import com.gregmking.refrain.library.scan.ScanState

/**
 * Shared frame for the Artists / Albums / Songs tabs: pinned search pill, then a scrolling
 * big title + Shuffle, then the tab's content. One 2-column lazy grid, so the Albums grid and
 * the full-width list rows share the same scroll and state.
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
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onShuffle: () -> Unit,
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
        LibraryTopBar(onSearch = onSearch, onSettings = onSettings)

        val fade = Motion.fade<Float>()
        AnimatedContent(
            targetState = isEmpty,
            transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) },
            label = "library-body",
        ) { empty ->
          val haptics = rememberHaptics()
    val gridState = rememberLazyGridState()
          Box(Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = gridState,
                flingBehavior = rememberResponsiveFling(),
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
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
                            if (subtitleActions == null) countText()
                        }
                        Button(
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
                    if (subtitleActions != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 40.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.weight(1f)) { countText() }
                            if (empty == false) subtitleActions()
                        }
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
