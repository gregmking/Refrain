package com.gregmking.refrain.playback

import android.net.Uri
import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.gregmking.refrain.library.db.AlbumEntity
import com.gregmking.refrain.library.db.RefrainDatabase
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.library.scan.ArtworkStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** A built playlist plus the "Playing from …" label Now Playing shows above the art. */
class Queue(val items: List<MediaItem>, val metadata: MediaMetadata)

@Singleton
class QueueBuilder @Inject constructor(
    private val db: RefrainDatabase,
    private val artwork: ArtworkStore,
) {
    /** Built off the main thread: a whole library is thousands of items. */
    suspend fun build(context: PlayContext): Queue = withContext(Dispatchers.IO) {
        val albums = db.albums().getAll().associateBy { it.id }
        val (songs, label, name) = when (context) {
            PlayContext.AllSongs -> Triple(db.songs().observeAll().first(), "PLAYING FROM", "Songs")
            is PlayContext.Album -> Triple(db.songs().forAlbum(context.id), "PLAYING FROM ALBUM", albums[context.id]?.title ?: "")
            is PlayContext.Artist -> Triple(
                db.songs().observeForArtist(context.id).first(),
                "PLAYING FROM ARTIST",
                db.artists().observe(context.id).first()?.name ?: "",
            )
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(name)
            .setSubtitle(label)
            .setExtras(Bundle().apply {
                putString(PlaybackExtras.CONTEXT_KIND, context.kind)
                putLong(PlaybackExtras.CONTEXT_ID, context.refId)
            })
            .build()
        // Each album's cover is looked up once, not once per song.
        val art = HashMap<Long, Uri?>()
        Queue(songs.map { item(it, albums[it.albumId], art) }, metadata)
    }

    private fun item(song: SongEntity, album: AlbumEntity?, art: HashMap<Long, Uri?>): MediaItem {
        val cover = art.getOrPut(song.albumId) { album?.artKey?.let { artwork.large(it) }?.takeIf { it.exists() }?.toUri() }
        val metadata = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist)
            .setAlbumTitle(song.album)
            .setAlbumArtist(album?.artistName)
            .setTrackNumber(song.trackNo)
            .setDiscNumber(song.discNo)
            .setReleaseYear(song.year)
            .setDurationMs(song.durationMs)
            .setArtworkUri(cover)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setExtras(Bundle().apply {
                putLong(PlaybackExtras.ALBUM_ID, song.albumId)
                putLong(PlaybackExtras.ARTIST_ID, song.artistId)
                putLong(PlaybackExtras.FILE_SIZE, song.size)
            })
            .build()
        return MediaItem.Builder()
            .setMediaId(song.id.toString())
            .setUri(song.uri)
            .setMimeType(song.mime)
            .setMediaMetadata(metadata)
            .build()
    }
}
