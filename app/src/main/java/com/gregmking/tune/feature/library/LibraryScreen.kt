package com.gregmking.tune.feature.library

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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gregmking.tune.core.haptics.rememberHaptics
import com.gregmking.tune.core.motion.Motion
import com.gregmking.tune.core.ui.AppIcons
import com.gregmking.tune.core.ui.LibraryTopBar
import com.gregmking.tune.library.scan.ScanState
import java.text.NumberFormat

/**
 * Shared frame for the Artists / Albums / Songs tabs: pinned search pill, then a scrolling
 * big title + Shuffle, then the tab's content. One 2-column lazy grid, so the Albums grid and
 * the full-width list rows share the same scroll and state.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LibraryScaffold(
    title: String,
    isEmpty: Boolean?,
    scan: ScanState,
    emptyMessage: String,
    contentPadding: PaddingValues,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    titleActions: @Composable () -> Unit = {},
    content: LazyGridScope.() -> Unit,
) {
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
        LibraryTopBar(onSearch = onSearch, onSettings = onSettings)

        val fade = Motion.fade<Float>()
        AnimatedContent(
            targetState = isEmpty,
            transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) },
            label = "library-body",
        ) { empty ->
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = rememberLazyGridState(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = contentPadding.calculateBottomPadding() + 24.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "title") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp, end = 4.dp, top = 20.dp, bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.weight(1f))
                        titleActions()
                        Button(
                            onClick = { haptics.confirm() },
                            shapes = ButtonDefaults.shapes(),
                            enabled = empty == false,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(painterResource(AppIcons.Shuffle), contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Shuffle")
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
        }
    }
}

private val numbers = NumberFormat.getIntegerInstance()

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
                    Text("Reading your music", style = MaterialTheme.typography.titleLarge)
                    LinearWavyProgressIndicator(
                        progress = { if (scan.total == 0) 0f else scan.done.toFloat() / scan.total },
                        modifier = Modifier.fillMaxWidth(0.7f),
                    )
                    Text(
                        "${numbers.format(scan.done)} of ${numbers.format(scan.total)} songs",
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
