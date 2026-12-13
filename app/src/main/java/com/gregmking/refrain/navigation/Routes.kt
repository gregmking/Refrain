package com.gregmking.refrain.navigation

import androidx.annotation.DrawableRes
import androidx.navigation3.runtime.NavKey
import com.gregmking.refrain.core.ui.AppIcons
import kotlinx.serialization.Serializable

sealed interface Route : NavKey

@Serializable data object ArtistsRoute : Route
@Serializable data object AlbumsRoute : Route
@Serializable data object SongsRoute : Route
@Serializable data object SearchRoute : Route
@Serializable data object SettingsRoute : Route
@Serializable data object FoldersRoute : Route
@Serializable data object LicensesRoute : Route
@Serializable data class ArtistRoute(val id: Long) : Route
@Serializable data class AlbumRoute(val id: Long) : Route

/** The three bottom-nav tabs, in order. Artists is where the app opens. */
enum class Tab(
    val route: Route,
    val label: String,
    @DrawableRes val icon: Int,
    @DrawableRes val selectedIcon: Int,
) {
    Artists(ArtistsRoute, "Artists", AppIcons.Person, AppIcons.PersonFilled),
    Albums(AlbumsRoute, "Albums", AppIcons.Album, AppIcons.AlbumFilled),
    Songs(SongsRoute, "Songs", AppIcons.MusicNote, AppIcons.MusicNoteFilled),
}
