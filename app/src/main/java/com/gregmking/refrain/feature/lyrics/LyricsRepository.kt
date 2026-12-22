@file:OptIn(UnstableApi::class)

package com.gregmking.refrain.feature.lyrics

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import androidx.media3.inspector.MetadataRetriever
import com.gregmking.refrain.library.model.TagNormalizer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.math.abs
import kotlin.math.roundToLong

/** What Now Playing needs to find a song's lyrics. */
data class LyricsRequest(
    val uri: Uri?,
    val title: String,
    val artist: String,
    val album: String?,
    val durationMs: Long,
)

/** The outcome of a lookup. */
sealed interface LyricsResult {
    data class Found(val lyrics: Lyrics) : LyricsResult
    data object NotFound : LyricsResult
    /** Nothing in the file, and too few tags to look it up by, so nothing was sent. */
    data object Untagged : LyricsResult
    /** Nothing in the file, and online lookups are turned off in Settings. */
    data object LookupOff : LyricsResult
    data object Offline : LyricsResult
    data object Failed : LyricsResult
}

/**
 * Lyrics, best first: synced lyrics embedded in the song file; then LRCLIB (lrclib.net, free,
 * no account), whose answers, including "none", are cached on the phone so each song is looked
 * up once; then plain lyrics from the song file. Only artist, title, album and length are ever sent,
 * and nothing at all for a song with no artist or title, or while online lookups are off in Settings.
 */
@Singleton
class LyricsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val dir = File(context.filesDir, "lyrics")
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val userAgent = "Refrain/${context.packageManager.getPackageInfo(context.packageName, 0).versionName} (Android)"

    /** Whether there's a working internet connection right now. */
    fun isOnline(): Boolean {
        val caps = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** Emits whenever the connection comes or goes. */
    val online: Flow<Boolean> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { trySend(isOnline()) }
            override fun onLost(network: Network) { trySend(isOnline()) }
        }
        trySend(isOnline())
        val request = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
        connectivity.registerNetworkCallback(request, callback)
        awaitClose { connectivity.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()

    suspend fun load(song: LyricsRequest, lookUpOnline: Boolean): LyricsResult = withContext(Dispatchers.IO) {
        val embedded = song.uri?.let { embedded(it) }
        if (embedded is Lyrics.Synced) return@withContext LyricsResult.Found(embedded)
        if (!canLookUpOnline(song)) {
            return@withContext embedded?.let { LyricsResult.Found(it) }
                ?: if (lookUpOnline) LyricsResult.Untagged else LyricsResult.LookupOff
        }

        val cacheFile = File(dir, "${key(song)}.json")
        val cached = readCache(cacheFile)
        val remote: Entry = when {
            cached != null -> cached
            !lookUpOnline -> return@withContext embedded?.let { LyricsResult.Found(it) } ?: LyricsResult.LookupOff
            !isOnline() -> return@withContext embedded?.let { LyricsResult.Found(it) } ?: LyricsResult.Offline
            else -> try {
                fetch(song).also { writeCache(cacheFile, it); trimCacheOnce() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) { // I/O, or an answer that isn't the JSON expected
                Log.w(TAG, "LRCLIB lookup failed", e)
                return@withContext embedded?.let { LyricsResult.Found(it) }
                    ?: if (isOnline()) LyricsResult.Failed else LyricsResult.Offline
            }
        }
        val best = remote.synced?.let(Lrc::parse)?.let { Lyrics.Synced(it) }
            ?: embedded
            ?: if (remote.instrumental) Lyrics.Instrumental else remote.plain?.let(Lrc::lyricsOf)
        // An answer saved while lookups were on says nothing once they're off: then "none" means
        // "not looked up", not "LRCLIB doesn't have them".
        best?.let { LyricsResult.Found(it) } ?: if (lookUpOnline) LyricsResult.NotFound else LyricsResult.LookupOff
    }

    // --- Embedded lyrics: ID3 USLT (MP3), ©lyr (M4A), LYRICS comments (FLAC, Ogg) ---

    private fun embedded(uri: Uri): Lyrics? = try {
        MetadataRetriever.Builder(context, MediaItem.fromUri(uri)).build().use { retriever ->
            val groups = retriever.retrieveTrackGroups().get(5, TimeUnit.SECONDS)
            var text: String? = null
            for (g in 0 until groups.length) {
                val group = groups[g]
                for (t in 0 until group.length) {
                    val metadata = group.getFormat(t).metadata ?: continue
                    for (i in 0 until metadata.length()) {
                        val found = when (val entry = metadata[i]) {
                            is BinaryFrame -> if (entry.id == "USLT") uslt(entry.data) else null
                            is TextInformationFrame -> when {
                                entry.id == "USLT" -> entry.values.firstOrNull()
                                entry.id == "TXXX" && entry.description?.uppercase(java.util.Locale.ROOT) in LYRIC_KEYS -> entry.values.firstOrNull()
                                else -> null
                            }
                            is VorbisComment -> if (entry.key.uppercase(java.util.Locale.ROOT) in LYRIC_KEYS) entry.value else null
                            else -> null
                        }
                        // Prefer text with timestamps if a file carries both kinds.
                        if (!found.isNullOrBlank() && (text == null || Lrc.parse(found) != null)) text = found
                    }
                }
            }
            text?.let(Lrc::lyricsOf)
        }
    } catch (e: Exception) {
        Log.w(TAG, "Couldn't read embedded lyrics", e)
        null
    }

    /** An ID3 USLT frame: encoding, language, a terminated description, then the lyrics. */
    private fun uslt(data: ByteArray): String? {
        if (data.size < 5) return null
        val wide = data[0].toInt() == 1 || data[0].toInt() == 2
        val charset = when (data[0].toInt()) {
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.ISO_8859_1
        }
        var i = 4
        if (wide) {
            while (i + 1 < data.size && !(data[i].toInt() == 0 && data[i + 1].toInt() == 0)) i += 2
            i += 2
        } else {
            while (i < data.size && data[i].toInt() != 0) i++
            i += 1
        }
        if (i >= data.size) return null
        return String(data, i, data.size - i, charset).trimEnd('\u0000')
    }

    // --- LRCLIB ---

    internal data class Entry(val synced: String?, val plain: String?, val instrumental: Boolean)

    private suspend fun fetch(song: LyricsRequest): Entry {
        val seconds = (song.durationMs / 1000.0).roundToLong()
        // Never send untagged files (missing/unknown artist or blank title) to LRCLIB.
        val artist = cleanArtist(song.artist) ?: return Entry(null, null, false)
        if (song.title.isBlank()) return Entry(null, null, false)
        val album = song.album?.takeIf { it.isNotBlank() && it != TagNormalizer.UNKNOWN_ALBUM }
        val exact = get(
            "/api/get?track_name=${enc(song.title)}&artist_name=${enc(artist)}" +
                (album?.let { "&album_name=${enc(it)}" } ?: "") + "&duration=$seconds",
        )
        if (exact != null) return entry(JSONObject(exact))
        // No exact match (often a different album name): search, and accept only a song of the
        // same length, preferring synced lyrics.
        val search = get("/api/search?track_name=${enc(song.title)}&artist_name=${enc(artist)}")
            ?: return Entry(null, null, false)
        return pickSearchResult(JSONArray(search), song.durationMs)
    }

    /** The body of a 200 response, null for 404; anything else is an [IOException]. */
    private suspend fun get(path: String): String? {
        val connection = URL("https://lrclib.net$path").openConnection() as HttpURLConnection
        return connection.request {
            connectTimeout = 8_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Accept", "application/json")
            when (val code = responseCode) {
                HttpURLConnection.HTTP_OK -> inputStream.use { body ->
                    // Lyrics are a few KB; anything past the cap isn't a real answer.
                    val bytes = body.readNBytes(MAX_RESPONSE_BYTES + 1)
                    if (bytes.size > MAX_RESPONSE_BYTES) throw IOException("LRCLIB answer too large")
                    String(bytes, Charsets.UTF_8)
                }
                HttpURLConnection.HTTP_NOT_FOUND -> null
                else -> throw IOException("LRCLIB answered $code")
            }
        }
    }

    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")

    // --- Cache: one small JSON file per song; "nothing found" is retried after a week ---

    private fun key(song: LyricsRequest): String {
        val id = listOf(song.artist, song.title, song.album.orEmpty(), (song.durationMs / 1000).toString())
            .joinToString("\u0001") { it.trim().lowercase(java.util.Locale.ROOT) }
        return MessageDigest.getInstance("SHA-1").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun readCache(file: File): Entry? = try {
        if (!file.exists()) null else {
            val json = JSONObject(file.readText())
            val entry = Entry(
                synced = json.optString("synced").takeIf { it.isNotEmpty() },
                plain = json.optString("plain").takeIf { it.isNotEmpty() },
                instrumental = json.optBoolean("instrumental"),
            )
            val empty = entry.synced == null && entry.plain == null && !entry.instrumental
            val stale = System.currentTimeMillis() - json.optLong("at") > RETRY_NOT_FOUND_MS
            if (empty && stale) null else entry
        }
    } catch (e: Exception) {
        null
    }

    private fun writeCache(file: File, entry: Entry) {
        dir.mkdirs()
        val json = JSONObject()
            .put("synced", entry.synced.orEmpty())
            .put("plain", entry.plain.orEmpty())
            .put("instrumental", entry.instrumental)
            .put("at", System.currentTimeMillis())
        val temp = File.createTempFile(file.name, ".tmp", dir)
        try {
            temp.writeText(json.toString())
            temp.renameTo(file)
        } finally {
            temp.delete()
        }
    }

    private val trimmed = AtomicBoolean(false)

    /** Keeps the cache to a few MB, dropping the songs looked up longest ago. Once per launch. */
    private fun trimCacheOnce() {
        if (!trimmed.compareAndSet(false, true)) return
        val files = dir.listFiles().orEmpty()
        val staleBefore = System.currentTimeMillis() - STALE_TMP_MS
        files.filter { it.name.endsWith(".tmp") && it.lastModified() < staleBefore }.forEach { it.delete() }
        val entries = files.filter { it.name.endsWith(".json") }
        if (entries.size <= MAX_CACHED_SONGS) return
        entries.sortedBy { it.lastModified() }.take(entries.size - MAX_CACHED_SONGS).forEach { it.delete() }
    }

    internal companion object {
        const val TAG = "Lyrics"
        val LYRIC_KEYS = setOf("LYRICS", "UNSYNCEDLYRICS", "SYNCEDLYRICS", "UNSYNCED LYRICS")
        val RETRY_NOT_FOUND_MS = TimeUnit.DAYS.toMillis(7)
        val STALE_TMP_MS = TimeUnit.MINUTES.toMillis(5)
        const val MAX_RESPONSE_BYTES = 1 shl 20
        const val MAX_CACHED_SONGS = 5_000

        fun cleanArtist(artist: String): String? =
            artist.takeIf { it.isNotBlank() && it != TagNormalizer.UNKNOWN_ARTIST }

        fun canLookUpOnline(song: LyricsRequest): Boolean =
            song.title.isNotBlank() && cleanArtist(song.artist) != null

        fun entry(json: JSONObject) = Entry(
            synced = json.optString("syncedLyrics").takeIf { !json.isNull("syncedLyrics") && it.isNotBlank() },
            plain = json.optString("plainLyrics").takeIf { !json.isNull("plainLyrics") && it.isNotBlank() },
            instrumental = json.optBoolean("instrumental", false),
        )

        fun pickSearchResult(results: JSONArray, durationMs: Long): Entry {
            val candidates = (0 until results.length()).map { results.getJSONObject(it) }
                .filter { abs(it.optDouble("duration", -1000.0) - durationMs / 1000.0) <= 3 }
            val pick = candidates.firstOrNull { !it.isNull("syncedLyrics") && it.optString("syncedLyrics").isNotBlank() }
                ?: candidates.firstOrNull()
            return pick?.let(::entry) ?: Entry(null, null, false)
        }
    }
}

/**
 * Runs the blocking [exchange] on an I/O thread and disconnects after it. Cancelling frees the
 * caller at once and closes the socket, instead of waiting for the server or a timeout: a job's
 * completion handler can't do that, as the job isn't complete until the blocked read returns.
 */
internal suspend fun <T> HttpURLConnection.request(exchange: HttpURLConnection.() -> T): T {
    val connection = this
    return suspendCancellableCoroutine { waiting ->
        // Off the cancelling thread, usually Main, where networking isn't allowed.
        waiting.invokeOnCancellation {
            Dispatchers.IO.dispatch(EmptyCoroutineContext) { runCatching { connection.disconnect() } }
        }
        Dispatchers.IO.dispatch(EmptyCoroutineContext) {
            if (waiting.isActive) {
                waiting.resumeWith(runCatching { try { connection.exchange() } finally { connection.disconnect() } })
            }
        }
    }
}
