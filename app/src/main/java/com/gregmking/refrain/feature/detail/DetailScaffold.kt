package com.gregmking.refrain.feature.detail

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gregmking.refrain.R
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.GroupedMenu
import com.gregmking.refrain.core.ui.MenuAction
import kotlinx.coroutines.delay

/**
 * Back button (and an optional ⋮ opposite) over a scrolling page; bottom padding clears the nav
 * bar (and the mini player).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DetailScaffold(
    onBack: () -> Unit,
    contentPadding: PaddingValues,
    onMore: (() -> Unit)? = null,
    /** A menu under the ⋮ instead of [onMore]: groups of items, as [GroupedMenu] takes. */
    moreMenu: List<List<MenuAction>>? = null,
    /** Optional action icons placed before ⋮ in the top bar. */
    topActions: (@Composable RowScope.() -> Unit)? = null,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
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
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp)) {
            IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                Icon(painterResource(AppIcons.ArrowBack), contentDescription = stringResource(R.string.back))
            }
            Spacer(Modifier.weight(1f))
            topActions?.invoke(this)
            val nonEmptyMenu = moreMenu?.takeIf { groups -> groups.any { it.isNotEmpty() } }
            if (nonEmptyMenu != null) {
                Box {
                    var open by remember { mutableStateOf(false) }
                    IconButton(onClick = { open = true }, shapes = IconButtonDefaults.shapes()) {
                        Icon(painterResource(AppIcons.MoreVert), contentDescription = stringResource(R.string.more_options))
                    }
                    GroupedMenu(expanded = open, onDismissRequest = { open = false }, groups = nonEmptyMenu)
                }
            } else if (onMore != null) {
                IconButton(onClick = onMore, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(AppIcons.MoreVert), contentDescription = stringResource(R.string.more_options))
                }
            }
        }
        LazyColumn(
            state = state,
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 24.dp),
            modifier = Modifier.fillMaxSize(),
            content = content,
        )
    }
}

/**
 * While a page's rows are still loading: an indicator under the header in their place. It shows
 * only once the wait is long enough to notice, so a quick load never flashes it.
 */
fun LazyListScope.loadingItem(loading: Boolean) {
    if (loading) item(key = "loading", contentType = "loading") { DelayedLoadingIndicator() }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DelayedLoadingIndicator() {
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LOADING_SHOWS_AFTER_MS)
        waited = true
    }
    val alpha by animateFloatAsState(if (waited) 1f else 0f, Motion.fade(), label = "loading")
    Box(Modifier.fillMaxWidth().padding(top = 32.dp).graphicsLayer { this.alpha = alpha }, contentAlignment = Alignment.Center) {
        LoadingIndicator()
    }
}

private const val LOADING_SHOWS_AFTER_MS = 200L
