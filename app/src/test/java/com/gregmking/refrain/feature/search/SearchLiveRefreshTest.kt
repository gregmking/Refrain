package com.gregmking.refrain.feature.search

import com.gregmking.refrain.library.SearchResults
import com.gregmking.refrain.library.db.PlaylistEntity
import com.gregmking.refrain.library.db.PlaylistSummary
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.library.model.GenreSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifies live search results refresh when songs, genres or playlists change without retyping. */
class SearchLiveRefreshTest {
    private fun song(id: Long, title: String) = SongEntity(
        id = id, uri = "content://media/$id", folderKey = "Music", relativePath = "Music/", fileName = "$id.flac",
        dateModified = 0, size = 0, mime = null, title = title, sortTitle = title.lowercase(), artist = "Band",
        album = "Album", albumArtistTag = null, trackNo = null, discNo = null, year = null, durationMs = 1000,
    )

    private fun playlist(id: Long, name: String) =
        PlaylistSummary(PlaylistEntity(id, name, createdAt = 1, updatedAt = 1), songCount = 2, firstAlbumId = null)

    @Test
    fun deletingSongOrRenamingPlaylist_refreshesLiveSearchCollector() = runBlocking {
        val queries = MutableStateFlow("road")
        val songA = song(1, "Road Trip")
        val songs = MutableStateFlow(listOf(songA))
        val genres = MutableStateFlow(listOf(GenreSummary(1, "Road Rock", 1, null)))
        val playlists = MutableStateFlow(listOf(playlist(10, "Road Trip")))
        var ftsCalls = 0

        val scope = kotlinx.coroutines.CoroutineScope(coroutineContext + kotlinx.coroutines.SupervisorJob())
        try {
            val state = liveSearchUi(queries, songs, genres, playlists) { q ->
                ftsCalls++
                SearchResults(
                    artists = emptyList(),
                    albums = emptyList(),
                    songs = songs.value.filter { it.title.contains(q, ignoreCase = true) },
                )
            }.stateIn(scope, SharingStarted.Eagerly, SearchUi("", SearchResults.Empty))

            val initial = state.first { it.query == "road" }
            assertEquals(listOf(1L), initial.results.songs.map { it.id })
            assertEquals(listOf("Road Trip"), initial.playlists.map { it.playlist.name })
            assertEquals(1, ftsCalls)

            // Renaming a playlist updates playlist hits immediately without re-running FTS.
            playlists.value = listOf(playlist(10, "Evening Drive"))
            val afterRename = state.first { it.playlists.isEmpty() }
            assertEquals(listOf(1L), afterRename.results.songs.map { it.id })
            assertEquals(1, ftsCalls)

            // Deleting a song emits on songs and refreshes FTS results.
            songs.value = emptyList()
            val afterDelete = state.first { it.results.songs.isEmpty() }
            assertTrue(afterDelete.results.songs.isEmpty())
            assertEquals(2, ftsCalls)

            // Clearing the query returns empty results without invoking FTS.
            queries.value = ""
            val cleared = state.first { it.query.isEmpty() }
            assertTrue(cleared.isEmpty)
            assertEquals(2, ftsCalls)
        } finally {
            scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        }
    }
}
