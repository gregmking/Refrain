package com.gregmking.refrain.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.navigation3.runtime.NavKey
import com.gregmking.refrain.R
import com.gregmking.refrain.core.ui.AppIcons
import kotlinx.serialization.Serializable

sealed interface Route : NavKey

@Serializable data object ArtistsRoute : Route
@Serializable data object AlbumsRoute : Route
@Serializable data object SongsRoute : Route
@Serializable data object PlaylistsRoute : Route
@Serializable data object SettingsRoute : Route
@Serializable data object FoldersRoute : Route
@Serializable data object LicensesRoute : Route
@Serializable data class ArtistRoute(val id: Long) : Route
@Serializable data class AlbumRoute(val id: Long) : Route
/** An artist's liked songs. */
@Serializable data class ArtistLikedRoute(val artistId: Long) : Route
/** All of an artist's albums, as a grid. */
@Serializable data class ArtistAlbumsRoute(val artistId: Long) : Route
/** A playlist, or with a negative id a smart list. */
@Serializable data class PlaylistRoute(val id: Long) : Route
@Serializable data object GenresRoute : Route
@Serializable data class GenreRoute(val id: Long) : Route
/** A folder by its relative path ("Music/Band/"); "" is the top. */
@Serializable data class FolderRoute(val path: String) : Route
/** Listening stats. */
@Serializable data object StatsRoute : Route
/** A year's recap, full screen. */
@Serializable data class RecapRoute(val year: Int) : Route

/** The bottom-nav tabs, in order. Artists is where the app opens. */
enum class Tab(
    val route: Route,
    @StringRes val label: Int,
    @DrawableRes val icon: Int,
    @DrawableRes val selectedIcon: Int,
) {
    Artists(ArtistsRoute, R.string.artists, AppIcons.Person, AppIcons.PersonFilled),
    Albums(AlbumsRoute, R.string.albums, AppIcons.Album, AppIcons.AlbumFilled),
    Songs(SongsRoute, R.string.songs, AppIcons.MusicNote, AppIcons.MusicNoteFilled),
    Playlists(PlaylistsRoute, R.string.library, AppIcons.Queue, AppIcons.QueueFilled),
}

/**
 * The back stack with [tab] showing. Like Google's own apps: Artists is the start destination, so
 * back from another tab returns to Artists before leaving the app.
 */
internal fun tabStack(tab: Tab): List<NavKey> = if (tab == Tab.Artists) listOf(ArtistsRoute) else listOf(ArtistsRoute, tab.route)
