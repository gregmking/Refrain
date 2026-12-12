package com.gregmking.tune.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import com.gregmking.tune.feature.library.LibraryScreen
import com.gregmking.tune.feature.search.SearchScreen
import com.gregmking.tune.feature.settings.SettingsScreen

/**
 * App frame: one back stack (Navigation 3), the bottom nav on library screens,
 * and edge-to-edge content. The mini player and Now Playing sheet join this in M3.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppShell() {
    val backStack = rememberNavBackStack(ArtistsRoute)
    val current = backStack.lastOrNull()
    val currentTab = Tab.entries.firstOrNull { tab -> backStack.any { it == tab.route } } ?: Tab.Artists
    val showNav = current !is SearchRoute && current !is SettingsRoute

    fun selectTab(tab: Tab) {
        if (backStack.size == 1 && backStack.first() == tab.route) return
        backStack.clear()
        backStack.add(tab.route)
    }
    fun push(route: NavKey) = backStack.add(route)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        bottomBar = {
            AnimatedVisibility(
                visible = showNav,
                enter = expandVertically(Motion.surface()),
                exit = shrinkVertically(Motion.surface()),
            ) {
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
        },
    ) { padding ->
        NavDisplay(
            backStack = backStack,
            onBack = { backStack.removeLastOrNull() },
            modifier = Modifier,
            entryProvider = entryProvider {
                entry<ArtistsRoute> {
                    LibraryScreen(
                        title = "Artists",
                        emptyMessage = "Your artists will show up here once your music folders are scanned.",
                        contentPadding = padding,
                        onSearch = { push(SearchRoute) },
                        onSettings = { push(SettingsRoute) },
                    )
                }
                entry<AlbumsRoute> {
                    LibraryScreen(
                        title = "Albums",
                        emptyMessage = "Your albums will show up here once your music folders are scanned.",
                        contentPadding = padding,
                        onSearch = { push(SearchRoute) },
                        onSettings = { push(SettingsRoute) },
                    )
                }
                entry<SongsRoute> {
                    LibraryScreen(
                        title = "Songs",
                        emptyMessage = "Your songs will show up here once your music folders are scanned.",
                        contentPadding = padding,
                        onSearch = { push(SearchRoute) },
                        onSettings = { push(SettingsRoute) },
                    )
                }
                entry<SearchRoute> { SearchScreen(onBack = { backStack.removeLastOrNull() }) }
                entry<SettingsRoute> { SettingsScreen(onBack = { backStack.removeLastOrNull() }) }
            },
        )
    }
}
