package com.gregmking.refrain.navigation

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.window.core.layout.WindowSizeClass
import com.gregmking.refrain.R
import com.gregmking.refrain.core.design.page
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.motion.ThresholdLatch
import com.gregmking.refrain.core.motion.rememberExitFadeNavEntryDecorator
import com.gregmking.refrain.core.motion.rubberBand
import com.gregmking.refrain.core.ui.FitText
import com.gregmking.refrain.core.ui.LocalLikedIds
import com.gregmking.refrain.core.ui.LocalNowPlaying
import com.gregmking.refrain.core.ui.RefrainSnackbarHost
import com.gregmking.refrain.core.ui.formatNumber
import com.gregmking.refrain.feature.actions.ActionTarget
import com.gregmking.refrain.feature.actions.LocalAddToPlaylist
import com.gregmking.refrain.feature.actions.LocalMediaActions
import com.gregmking.refrain.feature.actions.LocalRunMediaAction
import com.gregmking.refrain.feature.actions.LocalSnackbars
import com.gregmking.refrain.feature.actions.MediaAction
import com.gregmking.refrain.feature.actions.MediaActionsSheet
import com.gregmking.refrain.feature.actions.SongInfoSheet
import com.gregmking.refrain.feature.actions.SongToolsViewModel
import com.gregmking.refrain.feature.actions.rememberSongDelete
import com.gregmking.refrain.feature.browse.FolderScreen
import com.gregmking.refrain.feature.browse.GenreScreen
import com.gregmking.refrain.feature.browse.GenresScreen
import com.gregmking.refrain.feature.detail.AlbumScreen
import com.gregmking.refrain.feature.detail.ArtistAlbumsScreen
import com.gregmking.refrain.feature.detail.ArtistLikedScreen
import com.gregmking.refrain.feature.detail.ArtistScreen
import com.gregmking.refrain.feature.library.AlbumsTab
import com.gregmking.refrain.feature.library.ArtistsTab
import com.gregmking.refrain.feature.library.GridScroll
import com.gregmking.refrain.feature.library.LibraryViewModel
import com.gregmking.refrain.feature.library.SongsTab
import com.gregmking.refrain.feature.onboarding.OnboardingFlow
import com.gregmking.refrain.feature.player.MiniPlayer
import com.gregmking.refrain.feature.player.NowPlayingScreen
import com.gregmking.refrain.feature.player.PlayerViewModel
import com.gregmking.refrain.feature.player.rememberNowPlaying
import com.gregmking.refrain.feature.playlists.AddToPlaylistSheet
import com.gregmking.refrain.feature.playlists.PlaylistScreen
import com.gregmking.refrain.feature.playlists.PlaylistsTab
import com.gregmking.refrain.feature.playlists.PlaylistsViewModel
import com.gregmking.refrain.feature.search.LibrarySearch
import com.gregmking.refrain.feature.search.LibrarySearchView
import com.gregmking.refrain.feature.search.LocalLibrarySearch
import com.gregmking.refrain.feature.search.SearchViewModel
import com.gregmking.refrain.feature.settings.FoldersScreen
import com.gregmking.refrain.feature.settings.LicensesScreen
import com.gregmking.refrain.feature.settings.SettingsScreen
import com.gregmking.refrain.feature.stats.RecapScreen
import com.gregmking.refrain.feature.stats.StatsScreen
import com.gregmking.refrain.library.BackupCoordinator
import com.gregmking.refrain.library.BackupOutcome
import com.gregmking.refrain.library.LibraryRepository
import com.gregmking.refrain.library.SmartList
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt

/** What the app frame needs before any screen: whether the library is set up and readable. */
@HiltViewModel
class ShellViewModel @Inject constructor(
    val library: LibraryRepository,
    val backup: BackupCoordinator,
) : ViewModel()

/** In-app destination requested by a launcher shortcut. */
enum class AppShortcutTarget { Liked, Search }

/** Shows onboarding until audio access is granted, then the library. Re-checks on every resume. */
@Composable
fun AppShell(
    openNowPlaying: Int = 0,
    shortcut: Pair<Int, AppShortcutTarget>? = null,
    shell: ShellViewModel = hiltViewModel(),
) {
    val granted by shell.library.hasPermission.collectAsStateWithLifecycle()
    // null until settings load, so a set-up library never flashes the welcome screen.
    val onboarded by shell.library.onboarded.collectAsStateWithLifecycle(initialValue = null)
    val haptics = rememberHaptics()
    val wasOnboarding = remember { booleanArrayOf(false) }
    LaunchedEffect(onboarded) {
        if (wasOnboarding[0] && onboarded == true) haptics.confirm()
        if (onboarded != null) wasOnboarding[0] = onboarded == false
    }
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
            if (ok) LibraryShell(openNowPlaying, shortcut, shell.backup) else OnboardingFlow(granted)
        }
    }
}

/**
 * App frame: one back stack (Navigation 3), the bottom nav on library screens,
 * the mini player, Now Playing over everything, and edge-to-edge content.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LibraryShell(openNowPlaying: Int, shortcut: Pair<Int, AppShortcutTarget>?, backup: BackupCoordinator) {
    val backStack = rememberNavBackStack(ArtistsRoute)
    val current = backStack.lastOrNull()
    // The newest tab root in the stack is the selected tab.
    val currentTab = backStack.asReversed().firstNotNullOfOrNull { key -> Tab.entries.firstOrNull { it.route == key } }
        ?: Tab.Artists
    // The bar stays on library pages and their detail pages; full-screen pages hide it.
    val showNav = current !is SettingsRoute && current !is FoldersRoute && current !is LicensesRoute && current !is RecapRoute
    // One library view model shared by the three tabs.
    val library: LibraryViewModel = hiltViewModel()
    // Search: one bar state and query for every tab (see LibrarySearch).
    val searchVm: SearchViewModel = hiltViewModel()
    val searchState = rememberSearchBarState()
    val search = remember(searchState, searchVm) { LibrarySearch(searchState, searchVm.field) }
    // How deep the back stack was when a page opened from search, so coming back to where search
    // was reopens it, as back from a page opened by any search does. 0 with nothing to reopen.
    var searchDepth by rememberSaveable { mutableIntStateOf(0) }
    // Where each tab is scrolled to, for its page and its copy beside a detail page alike.
    val tabScroll = Tab.entries.associateWith { rememberSaveable(saver = GridScroll.Saver) { GridScroll() } }
    fun searchOpen() = searchState.currentValue == SearchBarValue.Expanded || searchState.targetValue == SearchBarValue.Expanded
    // Going somewhere other than back to search: it doesn't reopen, and the next one starts afresh.
    fun forgetSearch() {
        searchDepth = 0
        if (!searchOpen()) searchVm.field.clearText()
    }
    fun selectTab(tab: Tab) {
        forgetSearch()
        if (backStack.lastOrNull() == tab.route) return
        // A tab opened afresh starts from its top; one still in the stack stays as it was, as
        // Artists, under them all, always does.
        Tab.entries.forEach { if (it != Tab.Artists && (it != tab || it.route !in backStack)) tabScroll.getValue(it).reset() }
        backStack.clear()
        backStack.addAll(tabStack(tab))
    }
    val playerVm: PlayerViewModel = hiltViewModel()
    val player by playerVm.player.collectAsStateWithLifecycle()
    val seeds by playerVm.seeds.collectAsStateWithLifecycle()
    val likedIds by playerVm.likedIds.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { playerVm.connect() }
    var nowPlaying by rememberSaveable { mutableStateOf(false) }
    // Opening the app while music plays goes straight to Now Playing, already open on the first
    // frame. Once per launch: rotating or coming back from the background keeps what you had.
    var launchChecked by rememberSaveable { mutableStateOf(false) }
    // Long-press actions: one sheet for the whole app, opened from any song, album or artist, and
    // the sheets its actions open.
    var actionTarget by remember { mutableStateOf<ActionTarget?>(null) }
    var songInfoId by remember { mutableStateOf<Long?>(null) }
    var addTarget by remember { mutableStateOf<ActionTarget?>(null) }
    // Sheets have windows of their own, which would stay over whatever a shortcut or widget opens.
    fun closeSheets() {
        actionTarget = null
        songInfoId = null
        addTarget = null
    }
    // A file opened from another app, widget tap, or Shuffle all shortcut: show Now Playing.
    LaunchedEffect(openNowPlaying) {
        if (openNowPlaying > 0) {
            launchChecked = true
            nowPlaying = true
            closeSheets()
            // Search has a window of its own too.
            forgetSearch()
            if (searchOpen()) searchState.animateToCollapsed()
        }
    }
    // Launcher shortcuts that open a specific page (must not be covered by auto-open Now Playing).
    LaunchedEffect(shortcut?.first) {
        val target = shortcut?.second ?: return@LaunchedEffect
        launchChecked = true
        nowPlaying = false
        closeSheets()
        when (target) {
            AppShortcutTarget.Liked -> {
                selectTab(Tab.Playlists)
                backStack.add(PlaylistRoute(SmartList.Liked.id))
                if (searchOpen()) searchState.animateToCollapsed()
            }
            AppShortcutTarget.Search -> {
                forgetSearch()
                // Search opens from a tab's search bar: back out to the tab, then expand it.
                while (backStack.size > 1 && Tab.entries.none { it.route == backStack.last() }) backStack.removeAt(backStack.lastIndex)
                searchState.animateToExpanded()
            }
        }
    }
    // While a finger is on the seek bar or the volume slider the sheet is locked in place.
    var scrubbing by remember { mutableStateOf(false) }
    // Now Playing is a sheet over the whole app, moved by one offset: opening, closing
    // and dragging all drive the same value. It follows the finger 1:1 as Android's own sheets
    // do, and on release the finger's speed carries straight into the animation, so a flick
    // keeps going rather than restarting from a standstill. Letting go closes it after a
    // downward flick or past the collapse point (a tick marks it); otherwise it settles back.
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val density = LocalDensity.current
    val screenHeight = LocalWindowInfo.current.containerSize.height.toFloat().coerceAtLeast(1f)
    // Wide windows (landscape, unfolded, tablets) get a navigation rail at the side instead of
    // the bar along the bottom, which would stretch four tabs across the whole width.
    val wide = currentWindowAdaptiveInfoV2().windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
    val sheetOffset = remember { Animatable(if (nowPlaying) 0f else screenHeight) }
    val backProgress = remember { Animatable(0f) }
    val collapseLatch = remember(haptics) { ThresholdLatch { haptics.threshold() } }
    // Critically damped: no bounce at the top edge, and released velocity carries through.
    // Medium stiffness keeps the close short, so the sheet clears the screen (and stops covering
    // what you tap next) quickly; it ends within half a pixel instead of creeping at the bottom.
    val sheetSpec = remember { spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium, visibilityThreshold = 0.5f) }
    var releaseVelocity by remember { mutableFloatStateOf(0f) }
    var sheetShown by remember { mutableStateOf(nowPlaying) }
    LaunchedEffect(player) {
        val p = player ?: return@LaunchedEffect
        if (launchChecked) return@LaunchedEffect
        launchChecked = true
        if (shortcut == null && p.isPlaying && !nowPlaying) {
            sheetOffset.snapTo(0f)
            nowPlaying = true
        }
    }
    // Closed, it waits just below the screen, also after the window changes size (unfolding).
    LaunchedEffect(screenHeight, sheetShown) {
        if (!nowPlaying && !sheetShown) sheetOffset.snapTo(screenHeight)
    }
    LaunchedEffect(nowPlaying) {
        if (nowPlaying) {
            sheetShown = true
            backProgress.snapTo(0f)
            collapseLatch.reset()
            sheetOffset.animateTo(0f, sheetSpec)
        } else if (sheetShown) {
            val velocity = releaseVelocity.coerceAtLeast(0f)
            releaseVelocity = 0f
            sheetOffset.animateTo(screenHeight, sheetSpec, initialVelocity = velocity)
            sheetShown = false
            backProgress.snapTo(0f)
        }
    }
    var rawDrag by remember { mutableFloatStateOf(0f) }
    val sheetDragState = rememberDraggableState { delta ->
        rawDrag += delta
        // Down follows the finger 1:1; up resists, since there's nowhere to go.
        val shown = if (rawDrag >= 0f) rawDrag else rubberBand(rawDrag, screenHeight * 0.04f)
        // Snap now, not on a later frame: a queued snap landing after the finger lifts would
        // cancel the settle animation and leave the sheet stuck where it was let go.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { sheetOffset.snapTo(shown) }
        collapseLatch.update(rawDrag > screenHeight * COLLAPSE_AT)
    }

    // Page transitions: forward pages fade and grow in, back pages shrink away; during
    // a predictive back swipe the page follows the gesture.
    // Effects springs only: a page scaling with overshoot reads as a bounce, not a fade-through.
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val fastEffects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    fun push(route: NavKey) {
        // A page opened from search (a result, or an action on one): search steps aside for it.
        // Not again while it does: a double tap would count the page just opened as where search was.
        if (searchState.targetValue == SearchBarValue.Expanded) {
            searchDepth = backStack.size
            scope.launch { searchState.animateToCollapsed() }
        }
        backStack.add(route)
    }
    // Another item picked in the list beside a detail page takes the page's place.
    fun replace(old: NavKey, new: NavKey) {
        if (backStack.lastOrNull() != old || old == new) return
        forgetSearch()
        backStack[backStack.lastIndex] = new
    }
    // Back where search was after a page opened from it: search again, as it was.
    LaunchedEffect(current, backStack.size) {
        if (searchDepth > 0 && backStack.size <= searchDepth) {
            searchDepth = 0
            searchState.animateToExpanded()
        }
    }
    // Leaving search (rather than opening a page from it) starts the next one afresh. Opening it
    // drops an earlier one still waiting to reopen, which leaving this one mustn't bring back.
    LaunchedEffect(searchState) {
        snapshotFlow { searchState.currentValue }.collect {
            if (it == SearchBarValue.Expanded) searchDepth = 0
            else if (searchDepth == 0) searchVm.field.clearText()
        }
    }
    // Never the last page: a second tap on a back arrow, landing before the first has finished,
    // would otherwise empty the stack, which navigation can't show.
    fun pop() { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }

    val snackbars = remember { SnackbarHostState() }
    val resources by rememberUpdatedState(LocalResources.current)
    LaunchedEffect(backup) {
        // "120 likes · 4 playlists · 3,402 listens", leaving out what there's none of.
        fun parts(likes: Int, playlists: Int, plays: Int) = listOf(
            R.plurals.backup_likes to likes, R.plurals.backup_playlists to playlists, R.plurals.backup_listens to plays,
        ).filter { it.second > 0 }.joinToString(" · ") { (id, n) -> resources.getQuantityString(id, n, formatNumber(n)) }
        backup.outcomes.collect { outcome ->
            val text = when (outcome) {
                is BackupOutcome.BackedUp -> {
                    val b = outcome.contents
                    val what = b?.let { parts(it.likes.size, it.playlists.size, it.plays.size) }
                    when {
                        b == null -> resources.getString(R.string.back_up_failed)
                        what.isNullOrEmpty() -> resources.getString(R.string.backed_up_settings)
                        else -> resources.getString(R.string.backed_up, what)
                    }
                }
                is BackupOutcome.Restored -> {
                    val r = outcome.result
                    val what = r?.let { parts(it.likes, it.playlists, it.plays) }
                    if (r != null && (!what.isNullOrEmpty() || r.settings)) haptics.confirm()
                    when {
                        r == null -> resources.getString(R.string.restore_failed)
                        !what.isNullOrEmpty() -> resources.getString(R.string.restored, what)
                        r.settings -> resources.getString(R.string.restored_settings_only)
                        else -> resources.getString(R.string.restore_nothing_new)
                    }
                }
            }
            scope.launch {
                snackbars.currentSnackbarData?.dismiss()
                snackbars.showSnackbar(text)
            }
        }
    }
    val playingNext = stringResource(R.string.playing_next)
    val addedToQueue = stringResource(R.string.added_to_queue)
    val removedFromLiked = stringResource(R.string.removed_from_liked)
    val songDeleted = stringResource(R.string.song_deleted)
    val removedFromPlaylist = stringResource(R.string.removed_from_playlist)
    val undo = stringResource(R.string.undo)
    val songTools: SongToolsViewModel = hiltViewModel()
    val context = LocalContext.current
    val playlistsVm: PlaylistsViewModel = hiltViewModel()
    val deleteSong = rememberSongDelete(
        onDeleted = { id ->
            songTools.deleted(id)
            scope.launch {
                snackbars.currentSnackbarData?.dismiss()
                snackbars.showSnackbar(songDeleted)
            }
        },
        onFailed = { songTools.refreshLibrary() },
    )
    fun act(target: ActionTarget, action: MediaAction) {
        when (action) {
            MediaAction.ToggleLike -> (target as? ActionTarget.Song)?.let { song ->
                val like = song.id !in likedIds
                haptics.like(like)
                playerVm.setLiked(song.id, like)
                // The heart shows a like, so it needs no message; but unliking on a page of liked
                // songs takes the song off the page, which deserves a way back.
                val page = backStack.lastOrNull()
                val leavesPage = page == PlaylistRoute(SmartList.Liked.id) || page is ArtistLikedRoute || page is ArtistRoute
                if (!like && leavesPage) scope.launch {
                    snackbars.currentSnackbarData?.dismiss()
                    val result = snackbars.showSnackbar(removedFromLiked, actionLabel = undo, duration = SnackbarDuration.Short)
                    if (result == SnackbarResult.ActionPerformed) playerVm.setLiked(song.id, true)
                }
            }
            MediaAction.PlayNext, MediaAction.AddToQueue -> {
                val next = action == MediaAction.PlayNext
                playerVm.enqueue(target, next)
                scope.launch {
                    snackbars.currentSnackbarData?.dismiss()
                    snackbars.showSnackbar(if (next) playingNext else addedToQueue)
                }
            }
            MediaAction.GoToAlbum -> (target as? ActionTarget.Song)?.let { push(AlbumRoute(it.albumId)) }
            MediaAction.GoToArtist -> when (target) {
                is ActionTarget.Song -> push(ArtistRoute(target.artistId))
                is ActionTarget.Album -> push(ArtistRoute(target.artistId))
                is ActionTarget.Artist -> Unit
            }
            MediaAction.AddToPlaylist -> addTarget = target
            MediaAction.RemoveFromPlaylist -> (target as? ActionTarget.Song)?.playlist?.let { slot ->
                playlistsVm.remove(slot) { songId ->
                    scope.launch {
                        snackbars.currentSnackbarData?.dismiss()
                        val result = snackbars.showSnackbar(removedFromPlaylist, actionLabel = undo, duration = SnackbarDuration.Short)
                        if (result == SnackbarResult.ActionPerformed) playlistsVm.undoRemove(slot, songId)
                    }
                }
            }
            MediaAction.SongInfo -> (target as? ActionTarget.Song)?.let { songInfoId = it.id }
            MediaAction.Share -> (target as? ActionTarget.Song)?.let { songTools.share(context, it.id) }
            MediaAction.Delete -> (target as? ActionTarget.Song)?.let { deleteSong(it.id) }
        }
    }

    val nowPlayingSong = rememberNowPlaying(player)
    CompositionLocalProvider(
        LocalMediaActions provides { actionTarget = it },
        LocalRunMediaAction provides ::act,
        LocalAddToPlaylist provides { addTarget = it },
        LocalSnackbars provides snackbars,
        LocalNowPlaying provides nowPlayingSong,
        LocalLikedIds provides likedIds,
        LocalLibrarySearch provides search,
    ) {
    // Mostly on screen: Now Playing's colors, not the page's, sit under the status and nav bars,
    // and the library underneath is hidden from TalkBack, which would otherwise wander into it.
    // Derived, so dragging the sheet doesn't recompose the shell every frame. Until the player
    // connects there's no sheet to see, so the library stays readable.
    val sheetCovers by remember(screenHeight) { derivedStateOf { nowPlaying && player != null && sheetOffset.value < screenHeight / 2 } }
    Box(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxSize().semantics { if (sheetCovers) hideFromAccessibility() }) {
    AnimatedVisibility(
        visible = wide && showNav,
        enter = expandHorizontally(Motion.surface()),
        exit = shrinkHorizontally(Motion.surface()),
    ) {
        WideNavigationRail(
            colors = WideNavigationRailDefaults.colors(containerColor = MaterialTheme.colorScheme.page),
            arrangement = Arrangement.Center,
        ) {
            Tab.entries.forEach { tab ->
                val selected = tab == currentTab
                WideNavigationRailItem(
                    selected = selected,
                    onClick = { selectTab(tab) },
                    icon = { Icon(painterResource(if (selected) tab.selectedIcon else tab.icon), contentDescription = null) },
                    label = { FitText(stringResource(tab.label)) },
                    railExpanded = false,
                )
            }
        }
    }
    // System bars + display cutouts without IME, so dialogs with a keyboard don't push the mini player up.
    val barInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.page,
        // Include display cutouts in horizontal padding so library and detail pages clear the camera in landscape.
        contentWindowInsets = barInsets,
        // The rail already keeps clear of the side the system bars or cutout are on.
        modifier = if (wide && showNav) Modifier.consumeWindowInsets(barInsets.only(WindowInsetsSides.Start)) else Modifier,
        // While Now Playing is open its own host shows them, above the sheet (see below).
        snackbarHost = { if (!nowPlaying || player == null) RefrainSnackbarHost(snackbars) },
        bottomBar = {
            AnimatedVisibility(
                visible = showNav,
                enter = expandVertically(Motion.surface()),
                exit = shrinkVertically(Motion.surface()),
            ) {
              Column {
                player?.let {
                    MiniPlayer(
                        it,
                        seeds,
                        expanded = nowPlaying,
                        onOpen = { nowPlaying = true },
                        // Without the bottom nav bar, the mini player sits on the bottom edge and
                        // must clear the gesture bar (and any trailing cutout in landscape) itself.
                        modifier = if (wide) {
                            Modifier.windowInsetsPadding(barInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                        } else {
                            Modifier
                        },
                    )
                }
                if (!wide) ShortNavigationBar {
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
                            label = { FitText(stringResource(tab.label)) },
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
            transitionSpec = {
                (fadeIn(effects) + scaleIn(effects, initialScale = 0.96f)) togetherWith ExitTransition.None
            },
            popTransitionSpec = {
                fadeIn(effects) togetherWith scaleOut(effects, targetScale = 0.96f)
            },
            // Android's predictive back design guidance for full-screen pages; see Motion.PredictiveBack.
            predictivePopTransitionSpec = { _ ->
                val back = Motion.PredictiveBack
                (fadeIn(back.fadeIn()) + scaleIn(back.scale(), initialScale = back.ENTER_SCALE)) togetherWith
                    scaleOut(back.scale(), targetScale = back.EXIT_SCALE)
            },
            // The leaving page's fade lives here, so it can let touches through once faded.
            entryDecorators = listOf(
                rememberExitFadeNavEntryDecorator(fastEffects, Motion.PredictiveBack.fadeOut()),
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            modifier = Modifier,
            entryProvider = entryProvider {
                entry<ArtistsRoute> { ArtistsTab(library, padding, tabScroll.getValue(Tab.Artists), { push(SettingsRoute) }, { push(ArtistRoute(it)) }) }
                entry<AlbumsRoute> { AlbumsTab(library, padding, tabScroll.getValue(Tab.Albums), { push(SettingsRoute) }, { push(AlbumRoute(it)) }) }
                entry<SongsRoute> { SongsTab(library, padding, tabScroll.getValue(Tab.Songs), { push(SettingsRoute) }) }
                entry<PlaylistsRoute> {
                    PlaylistsTab(
                        library, playlistsVm, padding, tabScroll.getValue(Tab.Playlists), { push(SettingsRoute) }, { push(PlaylistRoute(it)) },
                        onGenres = { push(GenresRoute) },
                        onFolders = { push(FolderRoute("")) },
                        onStats = { push(StatsRoute) },
                    )
                }
                entry<StatsRoute> {
                    StatsScreen(
                        padding,
                        onBack = ::pop,
                        onArtist = { push(ArtistRoute(it)) },
                        onAlbum = { push(AlbumRoute(it)) },
                        onRecap = { push(RecapRoute(it)) },
                    )
                }
                entry<RecapRoute> { key ->
                    RecapScreen(key.year, onClose = ::pop, onArtist = { push(ArtistRoute(it)) }, onAlbum = { push(AlbumRoute(it)) })
                }
                entry<GenresRoute> { GenresScreen(padding, onBack = ::pop, onGenre = { push(GenreRoute(it)) }) }
                entry<GenreRoute> { key -> GenreScreen(key.id, padding, onBack = ::pop) }
                entry<FolderRoute> { key -> FolderScreen(key.path, padding, onBack = ::pop, onFolder = { push(FolderRoute(it)) }) }
                entry<PlaylistRoute> { key ->
                    val fromTab = remember(key) {
                        val idx = backStack.lastIndexOf(key)
                        idx > 0 && backStack[idx - 1] == PlaylistsRoute
                    }
                    SplitPane(
                        enabled = fromTab,
                        padding = padding,
                        list = { listPadding ->
                            PlaylistsTab(
                                library, playlistsVm, listPadding, tabScroll.getValue(Tab.Playlists), { push(SettingsRoute) },
                                onPlaylist = { replace(key, PlaylistRoute(it)) },
                                onGenres = { push(GenresRoute) },
                                onFolders = { push(FolderRoute("")) },
                                onStats = { push(StatsRoute) },
                            )
                        },
                        detail = { detailPadding -> PlaylistScreen(key.id, detailPadding, onBack = ::pop) },
                    )
                }
                entry<SettingsRoute> { SettingsScreen(onBack = ::pop, onFolders = { push(FoldersRoute) }, onLicenses = { push(LicensesRoute) }) }
                entry<LicensesRoute> { LicensesScreen(onBack = ::pop) }
                entry<FoldersRoute> { FoldersScreen(onBack = ::pop) }
                entry<ArtistRoute> { key ->
                    val fromTab = remember(key) {
                        val idx = backStack.lastIndexOf(key)
                        idx > 0 && backStack[idx - 1] == ArtistsRoute
                    }
                    SplitPane(
                        enabled = fromTab,
                        padding = padding,
                        list = { listPadding ->
                            ArtistsTab(library, listPadding, tabScroll.getValue(Tab.Artists), { push(SettingsRoute) }) { replace(key, ArtistRoute(it)) }
                        },
                        detail = { detailPadding ->
                            ArtistScreen(key.id, detailPadding, onBack = ::pop, onAlbum = { push(AlbumRoute(it)) }, onLiked = { push(ArtistLikedRoute(key.id)) }, onAllAlbums = { push(ArtistAlbumsRoute(key.id)) })
                        },
                    )
                }
                entry<ArtistLikedRoute> { key -> ArtistLikedScreen(key.artistId, padding, onBack = ::pop) }
                entry<ArtistAlbumsRoute> { key -> ArtistAlbumsScreen(key.artistId, padding, onBack = ::pop, onAlbum = { push(AlbumRoute(it)) }) }
                entry<AlbumRoute> { key ->
                    val fromTab = remember(key) {
                        val idx = backStack.lastIndexOf(key)
                        idx > 0 && backStack[idx - 1] == AlbumsRoute
                    }
                    SplitPane(
                        enabled = fromTab,
                        padding = padding,
                        list = { listPadding ->
                            AlbumsTab(library, listPadding, tabScroll.getValue(Tab.Albums), { push(SettingsRoute) }) { replace(key, AlbumRoute(it)) }
                        },
                        detail = { detailPadding -> AlbumScreen(key.id, detailPadding, onBack = ::pop, onArtist = { push(ArtistRoute(it)) }) },
                    )
                }
            },
        )
    }
    }

    // Now Playing covers the whole app, nav bar included. It moves by placement (offset), so
    // touches always land on what's visible: as it slides away, the page above takes touches.
    val sheetPlayer = player
    if (sheetShown && sheetPlayer != null) {
        // Registered here, when Now Playing opens, so it outranks the page navigation's own
        // back handler; otherwise the swipe would pop the page hidden underneath instead.
        PredictiveBackHandler(enabled = nowPlaying) { events ->
            try {
                events.collect {
                    // Eased, as Android's predictive back guidance asks, for the look; the
                    // threshold haptic goes by how far the finger actually is.
                    backProgress.snapTo(Motion.PredictiveBack.transform(it.progress))
                    collapseLatch.update(it.progress > COLLAPSE_AT)
                }
                nowPlaying = false
            } catch (e: CancellationException) {
                collapseLatch.reset()
                scope.launch { backProgress.animateTo(0f, sheetSpec) }
                throw e
            }
        }
        val flingSpeed = with(density) { SHEET_FLING_VELOCITY.toPx() }
        NowPlayingScreen(
            sheetPlayer,
            seeds,
            coversSystemBars = sheetCovers,
            modifier = Modifier
                // Before the offset, so drag deltas are measured against the screen, not the
                // moving sheet. Off while closing, so it never catches touches meant for the page.
                .draggable(
                    sheetDragState,
                    Orientation.Vertical,
                    enabled = nowPlaying && !scrubbing,
                    onDragStarted = { sheetOffset.stop(); rawDrag = sheetOffset.value },
                    onDragStopped = { velocity ->
                        val close = velocity > flingSpeed ||
                            (rawDrag > screenHeight * COLLAPSE_AT && velocity > -flingSpeed)
                        if (close) {
                            releaseVelocity = velocity
                            nowPlaying = false
                        } else {
                            collapseLatch.reset()
                            sheetOffset.animateTo(0f, sheetSpec, initialVelocity = velocity)
                        }
                    },
                )
                .offset { IntOffset(0, sheetOffset.value.roundToInt()) }
                .graphicsLayer {
                    // Predictive back: the system's sheet treatment, shrinking a little with the swipe.
                    val back = backProgress.value
                    val s = 1f - 0.1f * back
                    scaleX = s
                    scaleY = s
                    translationY = 48.dp.toPx() * back
                    // Corners round as soon as it moves, so it reads as a card.
                    val p = maxOf(back, sheetOffset.value / screenHeight).coerceIn(0f, 1f)
                    shape = RoundedCornerShape(32.dp * (p * 4f).coerceAtMost(1f))
                    clip = p > 0f
                },
            onCollapse = { nowPlaying = false },
            onScrubbing = { scrubbing = it },
            onAlbum = { id -> nowPlaying = false; if (backStack.lastOrNull() != AlbumRoute(id)) push(AlbumRoute(id)) },
            onArtist = { id -> nowPlaying = false; if (backStack.lastOrNull() != ArtistRoute(id)) push(ArtistRoute(id)) },
            onPlaylist = { id -> nowPlaying = false; if (backStack.lastOrNull() != PlaylistRoute(id)) push(PlaylistRoute(id)) },
            onGenre = { id -> nowPlaying = false; if (backStack.lastOrNull() != GenreRoute(id)) push(GenreRoute(id)) },
            onArtistLiked = { id -> nowPlaying = false; if (backStack.lastOrNull() != ArtistLikedRoute(id)) push(ArtistLikedRoute(id)) },
            onFolder = { path -> nowPlaying = false; if (backStack.lastOrNull() != FolderRoute(path)) push(FolderRoute(path)) },
        )
    }
    // Snackbars raised from Now Playing ("Added to playlist") would otherwise sit under it, unseen.
    if (nowPlaying && player != null) {
        RefrainSnackbarHost(
            snackbars,
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
        )
    }
    }
    // Over the whole app, in its own window; the sheets below open over it.
    LibrarySearchView(
        searchVm,
        snackbars,
        onArtist = { push(ArtistRoute(it)) },
        onAlbum = { push(AlbumRoute(it)) },
        onGenre = { push(GenreRoute(it)) },
        onPlaylist = { push(PlaylistRoute(it)) },
    )
    actionTarget?.let { target ->
        MediaActionsSheet(
            target = target,
            hereAlbumId = (current as? AlbumRoute)?.id,
            hereArtistId = (current as? ArtistRoute)?.id,
            onAction = { act(target, it) },
            onDismiss = { actionTarget = null },
        )
    }
    songInfoId?.let { SongInfoSheet(it, onDismiss = { songInfoId = null }) }
    addTarget?.let { target ->
        AddToPlaylistSheet(
            target,
            onDismiss = { addTarget = null },
            onDone = { message ->
                scope.launch {
                    snackbars.currentSnackbarData?.dismiss()
                    snackbars.showSnackbar(message)
                }
            },
        )
    }
    }
}

/** Shows the parent tab list beside the active detail page on unfolded foldables and tablets. */
@Composable
private fun SplitPane(
    enabled: Boolean,
    padding: PaddingValues,
    list: @Composable (PaddingValues) -> Unit,
    detail: @Composable (PaddingValues) -> Unit,
) {
    val layoutDirection = LocalLayoutDirection.current
    val separating = currentWindowAdaptiveInfoV2().windowPosture.hingeList.any { it.isSeparating }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val split = enabled && showAlongsideLibrary(maxWidth, maxHeight, separating)
        if (split) {
            val listPadding = PaddingValues(
                start = padding.calculateStartPadding(layoutDirection),
                top = padding.calculateTopPadding(),
                end = 0.dp,
                bottom = padding.calculateBottomPadding(),
            )
            val detailPadding = PaddingValues(
                start = 0.dp,
                top = padding.calculateTopPadding(),
                end = padding.calculateEndPadding(layoutDirection),
                bottom = padding.calculateBottomPadding(),
            )
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(360.dp)) { list(listPadding) }
                VerticalDivider()
                Box(Modifier.weight(1f)) { detail(detailPadding) }
            }
        } else {
            detail(padding)
        }
    }
}

/** Available width excludes the navigation rail. Keep the detail pane usable when resized. */
internal fun showAlongsideLibrary(width: Dp, height: Dp, separating: Boolean) =
    width >= 736.dp && height >= 480.dp && !separating

/** From this width a window counts as wide: Material's "medium" window size class and up. */
val WIDE_WINDOW = WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND.dp

/** A release faster than this closes (down) or keeps open (up) Now Playing: Material's sheet value. */
private val SHEET_FLING_VELOCITY = 125.dp

/** How far (fraction of the screen) Now Playing must be pulled down before release closes it. */
private const val COLLAPSE_AT = 0.22f
