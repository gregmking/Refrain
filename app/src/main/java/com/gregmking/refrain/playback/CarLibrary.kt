@file:OptIn(UnstableApi::class)

package com.gregmking.refrain.playback

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaConstants
import com.gregmking.refrain.R
import com.gregmking.refrain.library.SmartList
import com.gregmking.refrain.library.UserDataRepository
import com.gregmking.refrain.library.db.RefrainDatabase
import com.gregmking.refrain.library.model.TagNormalizer
import com.gregmking.refrain.library.scan.ArtworkStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * The library as Android Auto browses it: four tabs (Artists, Albums, Songs, Playlists), each
 * leading down to songs. A song's id says what to play it from, so tapping one in an album
 * plays that album from that song, as in the app. See [CarIds].
 */
class CarLibrary @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: RefrainDatabase,
    private val userData: UserDataRepository,
    private val queues: QueueBuilder,
    private val artwork: ArtworkStore,
) {
    /**
     * Lists built recently, by parent id: Auto asks for a long list page by page, and building it
     * (every song, with its cover) for each page would redo the whole list every time.
     */
    private val recent = object : LinkedHashMap<String, Pair<Long, List<MediaItem>>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, List<MediaItem>>>) = size > CACHED_LISTS
    }

    /** One page of a node's children. */
    suspend fun children(parentId: String, page: Int, pageSize: Int): List<MediaItem> = withContext(Dispatchers.IO) {
        val now = SystemClock.elapsedRealtime()
        val cached = synchronized(recent) { recent[parentId]?.takeIf { now - it.first < CACHE_MS }?.second }
        val all = cached ?: build(parentId).also { built -> synchronized(recent) { recent[parentId] = now to built } }
        val size = pageSize.coerceAtLeast(1)
        val from = page.coerceAtLeast(0).toLong() * size
        if (from >= all.size) emptyList() else all.subList(from.toInt(), minOf(all.size.toLong(), from + size).toInt()).toList()
    }

    private suspend fun build(parentId: String): List<MediaItem> {
        return when {
            parentId == CarIds.ROOT -> listOf(
                folder(CarIds.TAB_ARTISTS, context.getString(R.string.artists), grid = false),
                folder(CarIds.TAB_ALBUMS, context.getString(R.string.albums), grid = true),
                folder(CarIds.TAB_SONGS, context.getString(R.string.songs), grid = false),
                folder(CarIds.TAB_PLAYLISTS, context.getString(R.string.playlists), grid = false),
            )
            parentId == CarIds.TAB_ARTISTS -> db.artists().observeAll().first().map {
                folder(CarIds.artist(it.id), it.name, grid = true, subtitle = count(R.plurals.album_count, it.albumCount), art = cover(it.artKey))
            }
            parentId == CarIds.TAB_ALBUMS -> db.albums().getAll().sortedBy { it.sortTitle }.map {
                folder(CarIds.album(it.id), it.title, grid = false, subtitle = it.artistName, art = cover(it.artKey))
            }
            parentId == CarIds.TAB_SONGS ->
                listOf(playable(CarIds.SHUFFLE_ALL, context.getString(R.string.shuffle_all), null, null)) +
                    songs(PlayContext.AllSongs)
            parentId == CarIds.TAB_PLAYLISTS -> {
                val smart = listOf(
                    SmartList.Liked to R.string.liked_songs,
                    SmartList.RecentlyAdded to R.string.recently_added,
                    SmartList.RecentlyPlayed to R.string.recently_played,
                ).map { (list, name) -> folder(CarIds.playlist(list.id), context.getString(name), grid = false) }
                smart + userData.playlists.first().map { p ->
                    folder(CarIds.playlist(p.playlist.id), p.playlist.name, grid = false, subtitle = count(R.plurals.song_count, p.songCount))
                }
            }
            else -> when (val node = CarIds.node(parentId)) {
                is PlayContext.Artist -> db.albums().getAll().filter { it.artistId == node.id }
                    .sortedWith(compareBy({ it.year ?: Int.MAX_VALUE }, { it.sortTitle }))
                    .map { folder(CarIds.album(it.id), it.title, grid = false, subtitle = it.year?.toString(), art = cover(it.artKey)) }
                null -> emptyList()
                else -> songs(node)
            }
        }
    }

    /** The item behind a car id, as Auto shows it, keeping its car mediaId intact. */
    suspend fun item(mediaId: String): MediaItem? = withContext(Dispatchers.IO) {
        when (mediaId) {
            CarIds.ROOT -> folder(CarIds.ROOT, context.getString(R.string.app_name), grid = false)
            CarIds.TAB_ARTISTS -> folder(CarIds.TAB_ARTISTS, context.getString(R.string.artists), grid = false)
            CarIds.TAB_ALBUMS -> folder(CarIds.TAB_ALBUMS, context.getString(R.string.albums), grid = true)
            CarIds.TAB_SONGS -> folder(CarIds.TAB_SONGS, context.getString(R.string.songs), grid = false)
            CarIds.TAB_PLAYLISTS -> folder(CarIds.TAB_PLAYLISTS, context.getString(R.string.playlists), grid = false)
            CarIds.SHUFFLE_ALL -> playable(CarIds.SHUFFLE_ALL, context.getString(R.string.shuffle_all), null, null)
            else -> CarIds.song(mediaId)?.let { (songId, _) ->
                queues.songs(listOf(songId)).firstOrNull()?.let { forCar(it).buildUpon().setMediaId(mediaId).build() }
            } ?: when (val node = CarIds.node(mediaId)) {
                is PlayContext.Artist -> db.artists().observe(node.id).first()?.let {
                    folder(CarIds.artist(it.id), it.name, grid = true, subtitle = count(R.plurals.album_count, it.albumCount), art = cover(it.artKey))
                }
                is PlayContext.Album -> db.albums().observe(node.id).first()?.let {
                    folder(CarIds.album(it.id), it.title, grid = false, subtitle = it.artistName, art = cover(it.artKey))
                }
                is PlayContext.Playlist -> when (SmartList.of(node.id)) {
                    SmartList.Liked -> folder(mediaId, context.getString(R.string.liked_songs), grid = false)
                    SmartList.RecentlyAdded -> folder(mediaId, context.getString(R.string.recently_added), grid = false)
                    SmartList.RecentlyPlayed -> folder(mediaId, context.getString(R.string.recently_played), grid = false)
                    null -> userData.playlists.first().firstOrNull { it.playlist.id == node.id }?.let { p ->
                        folder(mediaId, p.playlist.name, grid = false, subtitle = count(R.plurals.song_count, p.songCount))
                    }
                }
                else -> null
            }
        }
    }

    /**
     * A spoken request ("play Archspire"). The Assistant often says what it heard as well:
     * [extras] may name the artist, album or song title (MediaStore.EXTRA_MEDIA_*), which are
     * matched in order (title -> album -> artist) before falling back to raw [query].
     */
    suspend fun search(query: String, extras: Bundle? = null): CarIds.Play? = withContext(Dispatchers.IO) {
        val artist = extras?.getString(MediaStore.EXTRA_MEDIA_ARTIST)?.let(VoiceMatch::key)?.ifEmpty { null }
        val album = extras?.getString(MediaStore.EXTRA_MEDIA_ALBUM)?.let(VoiceMatch::key)?.ifEmpty { null }
        val title = extras?.getString(MediaStore.EXTRA_MEDIA_TITLE)?.let(VoiceMatch::key)?.ifEmpty { null }
        val artists = db.artists().observeAll().first()
        val byArtist = artist?.let { a -> artists.firstOrNull { VoiceMatch.matches(it.name, a) } }
        if (title != null) {
            db.songs().getAll()
                .filter { VoiceMatch.matches(it.title, title) }
                .let { found -> found.firstOrNull { byArtist == null || it.artistId == byArtist.id } ?: found.firstOrNull() }
                ?.let { return@withContext CarIds.Play(PlayContext.Album(it.albumId), it.id, shuffle = false) }
        }
        if (album != null) {
            db.albums().getAll()
                .filter { VoiceMatch.matches(it.title, album) }
                .let { found -> found.firstOrNull { byArtist == null || it.artistId == byArtist.id } ?: found.firstOrNull() }
                ?.let { return@withContext CarIds.Play(PlayContext.Album(it.id), null, shuffle = false) }
        }
        if (byArtist != null) {
            return@withContext CarIds.Play(PlayContext.Artist(byArtist.id), null, shuffle = true)
        }

        val q = VoiceMatch.key(query)
        if (q.isEmpty()) return@withContext null
        artists.firstOrNull { VoiceMatch.matches(it.name, q) }?.let { return@withContext CarIds.Play(PlayContext.Artist(it.id), null, shuffle = true) }
        db.albums().getAll().firstOrNull { VoiceMatch.matches(it.title, q) }?.let { return@withContext CarIds.Play(PlayContext.Album(it.id), null, shuffle = false) }
        val songs = db.songs().getAll()
        (songs.firstOrNull { VoiceMatch.matches(it.title, q) } ?: songs.firstOrNull { VoiceMatch.key(it.title).contains(q) })
            ?.let { CarIds.Play(PlayContext.Album(it.albumId), it.id, shuffle = false) }
    }

    private suspend fun songs(ctx: PlayContext): List<MediaItem> =
        queues.build(ctx).items.map { forCar(it).buildUpon().setMediaId(CarIds.song(it.mediaId.toLong(), ctx)).build() }

    /** A queue item with its cover swapped for one Auto can open. */
    fun forCar(item: MediaItem): MediaItem {
        val art = item.mediaMetadata.artworkUri?.lastPathSegment?.let { ArtProvider.uri(context, it) }
        return item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setArtworkUri(art).build()).build()
    }

    private fun folder(id: String, title: String, grid: Boolean, subtitle: String? = null, art: Uri? = null) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setArtworkUri(art)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setExtras(Bundle().apply {
                    // How Auto lays out what's inside: album covers as a grid, everything else as a list.
                    putInt(
                        MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                        if (grid) MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM else MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
                    )
                    putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
                })
                .build(),
        )
        .build()

    private fun playable(id: String, title: String, subtitle: String?, art: Uri?) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setSubtitle(subtitle).setArtworkUri(art).setIsBrowsable(false).setIsPlayable(true).build())
        .build()

    private fun cover(artKey: String?): Uri? = artKey?.let { artwork.small(it) }?.takeIf { it.exists() }?.let { ArtProvider.uri(context, it.name) }

    private fun count(plural: Int, n: Int) = context.resources.getQuantityString(plural, n, "%,d".format(n))

    companion object {
        private const val CACHED_LISTS = 4

        /** Long enough to page through a list; short enough that library changes show soon. */
        private const val CACHE_MS = 60_000L

        /** Whether Assistant voice extras name a title, album or artist even if the query string is blank. */
        internal fun hasVoiceExtras(extras: Bundle?): Boolean = extras != null && (
            !extras.getString(MediaStore.EXTRA_MEDIA_TITLE).isNullOrBlank() ||
                !extras.getString(MediaStore.EXTRA_MEDIA_ALBUM).isNullOrBlank() ||
                !extras.getString(MediaStore.EXTRA_MEDIA_ARTIST).isNullOrBlank()
            )
    }
}

/**
 * Media ids in the car's browse tree. Songs carry what they're played from:
 * "song:123|album:45" plays album 45 from song 123.
 */
object CarIds {
    /** Android Auto on the phone, and the media app in cars that run Android themselves. */
    val CAR_PACKAGES = setOf("com.google.android.projection.gearhead", "com.android.car.media")

    /**
     * Whether a caller really is Android Auto, not just an app using its name. A name alone could
     * be taken by a sideloaded app on a phone without Auto; both real ones are part of the system
     * image (Auto ships built in since Android 10), which no other app can install over. With a
     * [uid], the name must also belong to that caller.
     */
    fun isCar(context: Context, packageName: String?, uid: Int? = null): Boolean {
        if (packageName == null || packageName !in CAR_PACKAGES) return false
        val pm = context.packageManager
        if (uid != null && pm.getPackagesForUid(uid)?.contains(packageName) != true) return false
        val info = try { pm.getApplicationInfo(packageName, 0) } catch (_: PackageManager.NameNotFoundException) { return false }
        return info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
    }

    const val ROOT = "root"
    const val TAB_ARTISTS = "tab:artists"
    const val TAB_ALBUMS = "tab:albums"
    const val TAB_SONGS = "tab:songs"
    const val TAB_PLAYLISTS = "tab:playlists"
    const val SHUFFLE_ALL = "shuffle:all"

    data class Play(val context: PlayContext, val startSongId: Long?, val shuffle: Boolean)

    fun artist(id: Long) = "${PlayContext.KIND_ARTIST}:$id"
    fun album(id: Long) = "${PlayContext.KIND_ALBUM}:$id"
    fun playlist(id: Long) = "${PlayContext.KIND_PLAYLIST}:$id"
    fun song(songId: Long, context: PlayContext) = "song:$songId|${context.kind}:${context.refId}"

    /** The artist, album or playlist a browsable id stands for. */
    fun node(id: String): PlayContext? {
        val kind = id.substringBefore(':', "")
        val ref = id.substringAfter(':', "").toLongOrNull() ?: return null
        return PlayContext.of(kind, ref)
    }

    /** A song id's song and what it's played from. */
    fun song(id: String): Pair<Long, PlayContext>? {
        if (!id.startsWith("song:")) return null
        val songId = id.removePrefix("song:").substringBefore('|').toLongOrNull() ?: return null
        val ctx = node(id.substringAfter('|', "")) ?: return null
        return songId to ctx
    }

    /** What tapping [id] plays: a song from its list, or Shuffle all. */
    fun play(id: String): Play? = when {
        id == SHUFFLE_ALL -> Play(PlayContext.AllSongs, null, shuffle = true)
        else -> song(id)?.let { (songId, ctx) -> Play(ctx, songId, shuffle = false) }
    }
}

/** How spoken names are compared with the library's. */
internal object VoiceMatch {
    /**
     * Case, accents, punctuation and a leading "the" don't count: "the summer of 69" finds
     * "Summer of '69", and a name starting with a digit is compared like any other.
     */
    fun key(name: String): String = TagNormalizer.identity(name)

    /** The name is [spoken], or starts with it as whole words ("Archspire" finds "Archspire (Live)"). */
    fun matches(name: String, spoken: String): Boolean = key(name).let { it == spoken || it.startsWith("$spoken ") }
}
