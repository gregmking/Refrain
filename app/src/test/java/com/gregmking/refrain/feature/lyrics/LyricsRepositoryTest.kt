package com.gregmking.refrain.feature.lyrics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gregmking.refrain.library.model.TagNormalizer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LyricsRepositoryTest {
    @Test fun pickSearchResultSkipsBlankSyncedLyricsForRealSyncedCandidate() {
        val results = JSONArray().apply {
            put(
                JSONObject()
                    .put("duration", 180.0)
                    .put("syncedLyrics", "   ")
                    .put("plainLyrics", "plain only"),
            )
            put(
                JSONObject()
                    .put("duration", 181.0)
                    .put("syncedLyrics", "[00:05.00]real synced")
                    .put("plainLyrics", "real synced"),
            )
        }
        val picked = LyricsRepository.pickSearchResult(results, 180_000L)
        assertEquals("[00:05.00]real synced", picked.synced)
    }

    @Test fun pickSearchResultFallsBackToPlainWhenNoCandidateHasSyncedLyrics() {
        val results = JSONArray().apply {
            put(
                JSONObject()
                    .put("duration", 180.0)
                    .put("syncedLyrics", "")
                    .put("plainLyrics", "just words"),
            )
        }
        val picked = LyricsRepository.pickSearchResult(results, 180_000L)
        assertNull(picked.synced)
        assertEquals("just words", picked.plain)
    }

    @Test fun canLookUpOnlineRejectsMissingOrUnknownArtistAndBlankTitle() {
        assertFalse(
            LyricsRepository.canLookUpOnline(
                LyricsRequest(null, "Voice Memo 001", TagNormalizer.UNKNOWN_ARTIST, null, 60_000L),
            ),
        )
        assertFalse(
            LyricsRepository.canLookUpOnline(
                LyricsRequest(null, "Voice Memo 001", "   ", null, 60_000L),
            ),
        )
        assertFalse(
            LyricsRepository.canLookUpOnline(
                LyricsRequest(null, "   ", "Juniper Vale", null, 60_000L),
            ),
        )
        assertTrue(
            LyricsRepository.canLookUpOnline(
                LyricsRequest(null, "Lanternlight", "Juniper Vale", "Paper Lanterns", 200_000L),
            ),
        )
    }

    @Test fun loadSkipsNetworkAndCacheWhenArtistIsUnknown() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheDir = File(context.filesDir, "lyrics")
        cacheDir.deleteRecursively()
        val repo = LyricsRepository(context)
        val req = LyricsRequest(
            uri = null,
            title = "Private Recording",
            artist = TagNormalizer.UNKNOWN_ARTIST,
            album = null,
            durationMs = 90_000L,
        )
        assertEquals(LyricsResult.Untagged, repo.load(req, lookUpOnline = true))
        assertEquals(LyricsResult.LookupOff, repo.load(req, lookUpOnline = false))
        assertTrue(cacheDir.listFiles().orEmpty().isEmpty())
    }

    @Test fun cancellingALookupFreesTheCallerAndClosesTheSocket() = runBlocking<Unit> {
        // A server that takes the request and never answers.
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            val asked = CompletableDeferred<Unit>()
            val closed = async(Dispatchers.IO) {
                server.accept().use { socket ->
                    val input = socket.getInputStream()
                    input.read()
                    asked.complete(Unit)
                    // Ends, or fails, only once the other side has closed.
                    runCatching { while (input.read() >= 0) Unit }
                }
            }
            val url = URL("http://${server.inetAddress.hostAddress}:${server.localPort}/")
            val lookup = launch {
                (url.openConnection() as HttpURLConnection).request {
                    readTimeout = 60_000
                    responseCode
                }
            }
            withTimeout(10_000) {
                asked.await()
                lookup.cancelAndJoin()
                closed.await()
            }
        }
    }
}
