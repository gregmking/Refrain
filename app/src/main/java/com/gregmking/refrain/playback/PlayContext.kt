package com.gregmking.refrain.playback

import android.os.Bundle

/**
 * What the user asked to play: an album, an artist, a playlist, a smart list or the whole library. The UI never builds
 * queues itself; it sends one of these and the service builds the playlist.
 */
sealed interface PlayContext {
    data object AllSongs : PlayContext
    data class Album(val id: Long) : PlayContext
    data class Artist(val id: Long) : PlayContext
    /** An artist's liked songs, most recently liked first. */
    data class LikedByArtist(val artistId: Long) : PlayContext
    /** A playlist; a negative id is a [com.gregmking.refrain.library.SmartList]. */
    data class Playlist(val id: Long) : PlayContext
    /** A genre, by [com.gregmking.refrain.library.model.Genres.id]. */
    data class Genre(val id: Long) : PlayContext
    /** A folder and everything below it, by [com.gregmking.refrain.library.model.Folders.id]. */
    data class Folder(val id: Long) : PlayContext

    val kind: String get() = when (this) {
        AllSongs -> KIND_SONGS
        is Album -> KIND_ALBUM
        is Artist -> KIND_ARTIST
        is LikedByArtist -> KIND_LIKED_BY_ARTIST
        is Playlist -> KIND_PLAYLIST
        is Genre -> KIND_GENRE
        is Folder -> KIND_FOLDER
    }
    val refId: Long get() = when (this) {
        AllSongs -> 0
        is Album -> id
        is Artist -> id
        is LikedByArtist -> artistId
        is Playlist -> id
        is Genre -> id
        is Folder -> id
    }

    companion object {
        const val KIND_SONGS = "songs"
        const val KIND_ALBUM = "album"
        const val KIND_ARTIST = "artist"
        const val KIND_LIKED_BY_ARTIST = "liked_artist"
        const val KIND_PLAYLIST = "playlist"
        const val KIND_GENRE = "genre"
        const val KIND_FOLDER = "folder"

        fun of(kind: String?, id: Long): PlayContext? = when (kind) {
            KIND_SONGS -> AllSongs
            KIND_ALBUM -> Album(id)
            KIND_ARTIST -> Artist(id)
            KIND_LIKED_BY_ARTIST -> LikedByArtist(id)
            KIND_PLAYLIST -> Playlist(id)
            KIND_GENRE -> Genre(id)
            KIND_FOLDER -> Folder(id)
            else -> null
        }
    }
}

/** Arguments of the "play context" session command. */
internal object PlayArgs {
    private const val KIND = "kind"
    private const val ID = "id"
    private const val START = "start"
    private const val SHUFFLE = "shuffle"

    fun bundle(context: PlayContext, startSongId: Long?, shuffle: Boolean) = Bundle().apply {
        putString(KIND, context.kind)
        putLong(ID, context.refId)
        putLong(START, startSongId ?: -1)
        putBoolean(SHUFFLE, shuffle)
    }

    fun context(b: Bundle) = PlayContext.of(b.getString(KIND), b.getLong(ID))
    fun start(b: Bundle) = b.getLong(START, -1).takeIf { it >= 0 }
    fun shuffle(b: Bundle) = b.getBoolean(SHUFFLE)
}

/** Session commands shared by the service and its controllers. */
internal object Commands {
    const val PLAY_CONTEXT = "com.gregmking.refrain.PLAY_CONTEXT"
    const val TOGGLE_SHUFFLE = "com.gregmking.refrain.TOGGLE_SHUFFLE"
    const val CYCLE_REPEAT = "com.gregmking.refrain.CYCLE_REPEAT"

    /** Moves a song within the queue; [QueueArgs] gives positions in play order, shuffled or not. */
    const val MOVE_IN_QUEUE = "com.gregmking.refrain.MOVE_IN_QUEUE"
    const val RESTORE = "com.gregmking.refrain.RESTORE"

    /** Adds a song, album or artist after the current song or at the end ([EnqueueArgs]). */
    const val ENQUEUE = "com.gregmking.refrain.ENQUEUE"

    /** Starts or stops the sleep timer ([SleepArgs]). */
    const val SET_SLEEP_TIMER = "com.gregmking.refrain.SET_SLEEP_TIMER"

    /** Plays one file that isn't in the library, opened from another app ([UriArgs]). */
    const val PLAY_URI = "com.gregmking.refrain.PLAY_URI"

    /** Toggles the current song in Liked songs, from the system media card, Auto or widget. */
    const val TOGGLE_LIKE = "com.gregmking.refrain.TOGGLE_LIKE"

    /** Drops every song queued after the current one, leaving playback uninterrupted. */
    const val CLEAR_UP_NEXT = "com.gregmking.refrain.CLEAR_UP_NEXT"

    /** Widget transport commands, awaited so cold-start playback promotes before the controller unbinds. */
    const val TOGGLE_PLAY_PAUSE = "com.gregmking.refrain.TOGGLE_PLAY_PAUSE"
    const val SKIP_NEXT = "com.gregmking.refrain.SKIP_NEXT"
    const val SKIP_PREVIOUS = "com.gregmking.refrain.SKIP_PREVIOUS"
}

/** Arguments of [Commands.PLAY_URI]. */
internal object UriArgs {
    private const val URI = "uri"
    private const val TITLE = "title"

    fun bundle(uri: android.net.Uri, title: String) = Bundle().apply {
        putString(URI, uri.toString())
        putString(TITLE, title)
    }

    fun uri(args: Bundle): android.net.Uri? = args.getString(URI)?.let(android.net.Uri::parse)
    fun title(args: Bundle): String = args.getString(TITLE).orEmpty()

    /** Media ids of such files start with this, so nothing mistakes them for a library song. */
    const val ID_PREFIX = "file:"
}

/** Arguments of [Commands.ENQUEUE]. A song, or an album or artist as a [PlayContext] kind. */
internal object EnqueueArgs {
    const val KIND_SONG = "song"
    private const val KIND = "kind"
    private const val ID = "id"
    private const val NEXT = "next"

    fun bundle(kind: String, id: Long, next: Boolean) = Bundle().apply {
        putString(KIND, kind)
        putLong(ID, id)
        putBoolean(NEXT, next)
    }

    fun kind(b: Bundle) = b.getString(KIND)
    fun id(b: Bundle) = b.getLong(ID)
    fun next(b: Bundle) = b.getBoolean(NEXT)
}

/** Extras on each song's MediaMetadata, and on the playlist metadata. */
object PlaybackExtras {
    const val ALBUM_ID = "albumId"
    const val ARTIST_ID = "artistId"
    const val FILE_SIZE = "fileSize"
    const val CONTEXT_KIND = "contextKind"
    const val CONTEXT_ID = "contextId"

    /** A folder's path, on the playlist metadata of a folder's queue. */
    const val CONTEXT_PATH = "contextPath"
}

/** Arguments of [Commands.MOVE_IN_QUEUE]: positions in play order, counted from its start. */
internal object QueueArgs {
    const val FROM = "from"
    const val TO = "to"

    fun bundle(from: Int, to: Int) = Bundle().apply { putInt(FROM, from); putInt(TO, to) }
}
