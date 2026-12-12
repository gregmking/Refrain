package com.gregmking.tune.navigation

import com.gregmking.tune.core.motion.LocalSharedTransitionScope
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.SharedTransitionLayout
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.gregmking.tune.feature.player.MiniPlayer
import com.gregmking.tune.feature.player.NowPlayingScreen
import com.gregmking.tune.feature.player.PlayerViewModel
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.gregmking.tune.core.motion.Motion
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import com.gregmking.tune.core.design.page
import com.gregmking.tune.feature.detail.AlbumScreen
import com.gregmking.tune.feature.detail.ArtistScreen
import com.gregmking.tune.feature.library.AlbumsTab
import com.gregmking.tune.feature.library.ArtistsTab
import com.gregmking.tune.feature.library.LibraryViewModel
import com.gregmking.tune.feature.library.SongsTab
import com.gregmking.tune.feature.onboarding.OnboardingFlow
import com.gregmking.tune.feature.settings.LicensesScreen
import com.gregmking.tune.feature.settings.FoldersScreen
import com.gregmking.tune.library.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.gregmking.tune.feature.search.SearchScreen
import com.gregmking.tune.feature.settings.SettingsScreen

/**
 * App frame: one back stack (Navigation 3), the bottom nav on library screens,
 * and edge-to-edge content. The mini player and Now Playing sheet join this in M3.
 */
@HiltViewModel
class ShellViewModel @Inject constructor(val library: LibraryRepository) : ViewModel()

/** Shows onboarding until audio access is granted, then the library. Re-checks on every resume. */
@Composable
fun AppShell(shell: ShellViewModel = hiltViewModel()) {
    val granted by shell.library.hasPermission.collectAsStateWithLifecycle()
    // null until settings load, so a set-up library never flashes the welcome screen.
    val onboarded by shell.library.onboarded.collectAsStateWithLifecycle(initialValue = null)
    LifecycleResumeEffect(Unit) {
        shell.library.refreshPermission()
        onPauseOrDispose { }
    }
    val fade = Motion.fade<Float>()
    // Surface provides the page color and the matching content color for everything below.
    Surface(color = MaterialTheme.colorScheme.page) {
        val ready = onboarded ?: return@Surface
        AnimatedContent(
            targetState = granted && ready,
            transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) },
            label = "first-run-gate",
        ) { ok ->
            if (ok) LibraryShell() else OnboardingFlow(granted)
        }
    }
}

/**
 * App frame: one back stack (Navigation 3), the bottom nav on library screens,
 * the mini player, Now Playing over everything, and edge-to-edge content.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LibraryShell() {
    val backStack = rememberNavBackStack(ArtistsRoute)
    val current = backStack.lastOrNull()
    // The newest tab root in the stack is the selected tab.
    val currentTab = backStack.asReversed().firstNotNullOfOrNull { key -> Tab.entries.firstOrNull { it.route == key } }
        ?: Tab.Artists
    // The bar stays on library pages and their detail pages; full-screen pages hide it.
    val showNav = current !is SearchRoute && current !is SettingsRoute && current !is FoldersRoute && current !is LicensesRoute
    // One library view model shared by the three tabs.
    val library: LibraryViewModel = hiltViewModel()
    val playerVm: PlayerViewModel = hiltViewModel()
    val player by playerVm.player.collectAsStateWithLifecycle()
    val seeds by playerVm.seeds.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { playerVm.connect() }
    var nowPlaying by rememberSaveable { mutableStateOf(false) }
    // Predictive back on Now Playing: the sheet shrinks and rounds as the back swipe progresses,
    // then collapses into the mini player on release.
    var backProgress by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(enabled = nowPlaying) { events ->
        try {
            events.collect { backProgress = it.progress }
            nowPlaying = false
        } finally {
            backProgress = 0f
        }
    }

    // Page transitions (02 §3): forward pages fade and grow in, back pages shrink away; during
    // a predictive back swipe the page follows the gesture.
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val fastEffects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    // Like Google's own apps: Artists is the start destination, so back from another
    // tab returns to Artists before leaving the app.
    fun selectTab(tab: Tab) {
        if (backStack.lastOrNull() == tab.route) return
        backStack.clear()
        backStack.add(ArtistsRoute)
        if (tab != Tab.Artists) backStack.add(tab.route)
    }
    fun push(route: NavKey) = backStack.add(route)
    fun pop() { backStack.removeLastOrNull() }

    SharedTransitionLayout {
    CompositionLocalProvider(LocalSharedTransitionScope provides this) {
    Box(Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.page,
        bottomBar = {
            AnimatedVisibility(
                visible = showNav,
                enter = expandVertically(Motion.surface()),
                exit = shrinkVertically(Motion.surface()),
            ) {
              Column {
                player?.let { MiniPlayer(it, seeds, expanded = nowPlaying, onOpen = { nowPlaying = true }) }
                ShortNavigationBar {
                    Tab.entries.forEach { tab ->
                        val selected = tab == currentTab
                        ShortNavigationBarItem(
                            selected = selected,
                            onClick = { selectTab(tab) },
                            icon = {
                                Icon(
                                    painterResource(if (selected) tab.selectedIcon else tab.icon),
                                    contentDescription = null,
                                )
                            },
                            label = { Text(tab.label) },
                        )
                    }
                }
              }
            }
        },
    ) { padding ->
        NavDisplay(
            backStack = backStack,
            onBack = { pop() },
            sharedTransitionScope = this@SharedTransitionLayout,
            transitionSpec = {
                (fadeIn(effects) + scaleIn(spatial, initialScale = 0.94f)) togetherWith fadeOut(fastEffects)
            },
            popTransitionSpec = {
                fadeIn(effects) togetherWith (fadeOut(fastEffects) + scaleOut(spatial, targetScale = 0.94f))
            },
            predictivePopTransitionSpec = { _ ->
                fadeIn(tween(PREDICTIVE_MS)) togetherWith
                    (scaleOut(tween(PREDICTIVE_MS), targetScale = 0.9f) + fadeOut(tween(PREDICTIVE_MS)))
            },
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            modifier = Modifier,
            entryProvider = entryProvider {
                entry<ArtistsRoute> { ArtistsTab(library, padding, { push(SearchRoute) }, { push(SettingsRoute) }, { push(ArtistRoute(it)) }) }
                entry<AlbumsRoute> { AlbumsTab(library, padding, { push(SearchRoute) }, { push(SettingsRoute) }, { push(AlbumRoute(it)) }) }
                entry<SongsRoute> { SongsTab(library, padding, { push(SearchRoute) }, { push(SettingsRoute) }) }
                entry<SearchRoute> { SearchScreen(onBack = ::pop, onArtist = { push(ArtistRoute(it)) }, onAlbum = { push(AlbumRoute(it)) }) }
                entry<SettingsRoute> { SettingsScreen(onBack = ::pop, onFolders = { push(FoldersRoute) }, onLicenses = { push(LicensesRoute) }) }
                entry<LicensesRoute> { LicensesScreen(onBack = ::pop) }
                entry<FoldersRoute> { FoldersScreen(onBack = ::pop) }
                entry<ArtistRoute> { key -> ArtistScreen(key.id, padding, onBack = ::pop, onAlbum = { push(AlbumRoute(it)) }) }
                entry<AlbumRoute> { key -> AlbumScreen(key.id, padding, onBack = ::pop, onArtist = { push(ArtistRoute(it)) }) }
            },
        )
    }

    // Now Playing covers the whole app, nav bar included. M4 replaces this slide with a
    // shared-element expansion from the mini player.
    val current = player
    AnimatedVisibility(
        visible = nowPlaying && current != null,
        enter = fadeIn(effects),
        exit = fadeOut(effects),
    ) {
        current?.let {
            val p = backProgress
            NowPlayingScreen(
                it,
                seeds,
                visibility = this,
                modifier = Modifier.graphicsLayer {
                    scaleX = 1f - 0.1f * p
                    scaleY = 1f - 0.1f * p
                    translationY = 48.dp.toPx() * p
                    shape = RoundedCornerShape(32.dp * p)
                    clip = p > 0f
                },
                onCollapse = { nowPlaying = false },
                onAlbum = { id -> nowPlaying = false; if (backStack.lastOrNull() != AlbumRoute(id)) push(AlbumRoute(id)) },
                onArtist = { id -> nowPlaying = false; if (backStack.lastOrNull() != ArtistRoute(id)) push(ArtistRoute(id)) },
            )
        }
    }
    }
    }
    }
}

private const val PREDICTIVE_MS = 300
