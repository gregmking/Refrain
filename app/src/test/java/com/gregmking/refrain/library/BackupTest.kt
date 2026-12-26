package com.gregmking.refrain.library

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gregmking.refrain.core.design.ThemeMode
import com.gregmking.refrain.library.db.FolderEntity
import com.gregmking.refrain.library.db.LikedEntity
import com.gregmking.refrain.library.db.PlayEntity
import com.gregmking.refrain.library.db.RefrainDatabase
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.library.db.SongKeyEntity
import com.gregmking.refrain.library.model.SongKeys
import com.gregmking.refrain.library.scan.relinkSongs
import com.gregmking.refrain.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupTest {
    @get:Rule val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val opened = mutableListOf<RefrainDatabase>()

    @After fun tearDown() {
        opened.forEach { it.close() }
        scope.cancel()
    }

    /** One phone: its database, settings and backup. */
    private inner class Phone(name: String) {
        val db = Room.inMemoryDatabaseBuilder(context, RefrainDatabase::class.java).allowMainThreadQueries().build()
            .also(opened::add)
        val settings = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "$name-settings.preferences_pb") },
            PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "$name-device.preferences_pb") },
        )
        val backup = Backup(context, db, ListeningHistory(db), settings)

        /** Adds songs as a scan would: the rows and the keys to find them again. */
        suspend fun scan(vararg songs: SongEntity) {
            db.songs().upsertAll(songs.toList())
            db.userData().upsertKeys(
                songs.map {
                    SongKeyEntity(
                        it.id, SongKeys.path(it.relativePath, it.fileName),
                        SongKeys.tags(it.relativePath, it.title, it.artist, it.album, it.durationMs),
                    )
                },
            )
            relinkSongs(db)
        }
    }

    private fun song(id: Long, file: String, title: String, folder: String = "Music/Paper Lanterns/", durationMs: Long = 200_000) = SongEntity(
        id = id, uri = "content://media/$id", folderKey = "Music", relativePath = folder, fileName = file,
        dateModified = 0, size = 0, mime = null, title = title, sortTitle = title.lowercase(), artist = "Juniper Vale",
        album = "Paper Lanterns", albumArtistTag = null, trackNo = null, discNo = null, year = null, durationMs = durationMs,
    )

    private fun roundTrip(b: BackupContents): BackupContents {
        val out = ByteArrayOutputStream()
        BackupFile.write(out, b)
        return BackupFile.read(ByteArrayInputStream(out.toByteArray()))
    }

    @Test fun aFileReadsBackAsItWasWritten() {
        val song = SongRef("music/a.flac", "Lanternlight", "Juniper Vale", "Paper Lanterns", 200_000)
        val b = BackupContents(
            createdAt = 99,
            settings = mapOf("theme" to "Dark", "crossfade_seconds" to 6L, "normalize_volume" to true),
            folders = listOf(FolderChoice("Music", true), FolderChoice("Podcasts", false)),
            likes = listOf(LikeEntry(5, song), LikeEntry(6, SongRef("music/gone.mp3", null, null, null, null))),
            playlists = listOf(PlaylistBackup("Evening", 1, 2, listOf(song, song)), PlaylistBackup("Empty", 3, 3, emptyList())),
            plays = listOf(HistoryEntry(7, 60_000, "Lanternlight", "Juniper Vale", "Juniper Vale", "Paper Lanterns", 200_000, "music/a.flac")),
        )
        assertEquals(b, roundTrip(b))
    }

    @Test fun anotherJsonFileIsNotABackup() {
        val raw = """{"format":"other","version":1,"plays":[]}""".toByteArray()
        assertTrue(runCatching { BackupFile.read(ByteArrayInputStream(raw)) }.isFailure)
    }

    @Test fun aNewPhoneGetsItAllBack_andSongsCopiedLaterFindTheirPlaces() = runBlocking {
        val old = Phone("old")
        old.scan(song(1, "a.flac", "Lanternlight"), song(2, "b.flac", "Moth"), song(3, "c.flac", "Tidewater"))
        old.db.userData().like(LikedEntity(1, 100))
        old.db.userData().like(LikedEntity(3, 300))
        old.db.userData().insertPlay(PlayEntity(songId = 2, playedAt = 50, msPlayed = 60_000, title = "Moth", artist = "Juniper Vale", album = "Paper Lanterns"))
        val evening = old.db.userData().insertPlaylist(com.gregmking.refrain.library.db.PlaylistEntity(name = "Evening", createdAt = 10, updatedAt = 20))
        old.db.userData().insertPlaylistSongs(listOf(3L, 1L).mapIndexed { i, id -> com.gregmking.refrain.library.db.PlaylistSongEntity(evening, i, id) })
        old.settings.setThemeMode(ThemeMode.Dark)
        old.settings.setCrossfadeSeconds(6)
        val file = roundTrip(old.backup.collect())

        // The new phone has two of the songs so far, under new ids; Tidewater isn't copied yet.
        val new = Phone("new")
        new.scan(song(71, "a.flac", "Lanternlight"), song(72, "b.flac", "Moth"))
        val restored = new.backup.restore(file)
        assertEquals(RestoreResult(likes = 2, playlists = 1, plays = 1, settings = true, folderChanges = emptyList()), restored)
        assertEquals(listOf(71L), new.db.userData().observeLikedSongs().first().map { it.id })
        assertEquals(ThemeMode.Dark, new.settings.themeMode.first())
        assertEquals(6, new.settings.crossfadeSeconds.first())
        assertEquals(listOf(72L), new.db.userData().allPlays().map { it.songId })

        // Once Tidewater is copied over, the next scan moves its like and playlist place to it.
        new.scan(song(73, "c.flac", "Tidewater"))
        assertEquals(listOf(73L, 71L), new.db.userData().observeLikedSongs().first().map { it.id })
        val playlist = new.db.userData().allPlaylists().single()
        assertEquals("Evening", playlist.name)
        assertEquals(listOf(73L, 71L), new.db.userData().playlistSongIds(playlist.id))

        // Restoring the same file again adds nothing.
        assertEquals(RestoreResult(0, 0, 0, settings = true, folderChanges = emptyList()), new.backup.restore(file))
    }

    private fun backupFor(ref: SongRef): BackupContents = roundTrip(BackupContents(
        createdAt = 1, settings = emptyMap(), folders = emptyList(),
        likes = listOf(LikeEntry(100, ref)),
        playlists = listOf(PlaylistBackup("Evening", 10, 20, listOf(ref))),
        plays = listOf(HistoryEntry(50, 60_000, ref.title, ref.artist, ref.artist, ref.album, ref.durationMs, ref.path)),
    ))

    @Test fun restoringMovedEditUsesLengthForLikesPlaylistsAndHistory() = runBlocking {
        val phone = Phone("moved-edit")
        val file = backupFor(SongRef("music/paper lanterns/long.flac", "Moth", "Juniper Vale", "Paper Lanterns", 240_000))
        phone.scan(
            song(71, "short.flac", "Moth", "Moved/"),
            song(72, "long.flac", "Moth", "Moved/", 240_500),
        )
        assertEquals(RestoreResult(1, 1, 1, false, emptyList()), phone.backup.restore(file))
        val dao = phone.db.userData()
        assertEquals(listOf(72L), dao.likedIds())
        assertEquals(listOf(72L), dao.playlistSongIds(dao.allPlaylists().single().id))
        assertEquals(listOf(72L), dao.allPlays().map { it.songId })
        assertEquals(RestoreResult(0, 0, 0, false, emptyList()), phone.backup.restore(file))
    }

    @Test fun ambiguousMovedEditStaysUnresolvedUntilItsExactPathReturns() = runBlocking {
        val phone = Phone("ambiguous-edit")
        val file = backupFor(SongRef("music/paper lanterns/long.flac", "Moth", "Juniper Vale", "Paper Lanterns", 240_000))
        phone.scan(
            song(71, "copy1.flac", "Moth", "Moved/", 240_000),
            song(72, "copy2.flac", "Moth", "Moved/", 240_500),
        )
        assertEquals(RestoreResult(1, 1, 1, false, emptyList()), phone.backup.restore(file))
        val dao = phone.db.userData()
        val playlist = dao.allPlaylists().single()
        val unresolved = dao.likedIds().single()
        assertTrue(unresolved < 0)
        assertEquals(listOf(unresolved), dao.playlistSongIds(playlist.id))
        assertEquals(listOf(unresolved), dao.allPlays().map { it.songId })
        assertEquals(RestoreResult(0, 0, 0, false, emptyList()), phone.backup.restore(file))

        // One moved copy disappears. A mere tag/length match is now unique globally, but
        // the scanner has not reliably identified the missing original in its old folder.
        phone.db.songs().deleteByIds(listOf(72L))
        relinkSongs(phone.db)
        assertEquals(RestoreResult(0, 0, 0, false, emptyList()), phone.backup.restore(file))
        assertEquals(listOf(unresolved), dao.likedIds())
        assertEquals(playlist.id, dao.allPlaylists().single().id)
        assertEquals(listOf(unresolved), dao.playlistSongIds(playlist.id))
        assertEquals(listOf(unresolved), dao.allPlays().map { it.songId })

        // A later exact path match is strong enough to associate these records.
        phone.scan(song(73, "long.flac", "Moth", durationMs = 240_000))
        assertEquals(listOf(73L), dao.likedIds())
        assertEquals(listOf(73L), dao.playlistSongIds(playlist.id))
        assertEquals(listOf(73L), dao.allPlays().map { it.songId })
        assertEquals(RestoreResult(0, 0, 0, false, emptyList()), phone.backup.restore(file))
    }

    @Test fun folderSwitchesThatDifferAreHandedBack() = runBlocking {
        val phone = Phone("phone")
        phone.db.folders().upsertAll(listOf(FolderEntity("Music", true, 10), FolderEntity("Podcasts", true, 4)))
        val file = BackupContents(
            0, emptyMap(),
            listOf(FolderChoice("Music", true), FolderChoice("Podcasts", false), FolderChoice("Elsewhere", false)),
            emptyList(), emptyList(), emptyList(),
        )
        assertEquals(listOf(FolderChoice("Podcasts", false)), phone.backup.restore(file).folderChanges)
        // A folder that isn't on this phone yet keeps its switch for the scan that finds it.
        assertEquals(mapOf("Elsewhere" to false), phone.settings.pendingFolders())
        phone.settings.forgetPendingFolders(setOf("Elsewhere"))
        assertEquals(emptyMap<String, Boolean>(), phone.settings.pendingFolders())
    }

    @Test fun aRepeatModeThePlayerDoesntKnowIsDropped() = runBlocking {
        val phone = Phone("phone")
        phone.settings.setRepeatMode(2)
        phone.backup.restore(BackupContents(0, mapOf("repeat_mode" to 3L, "crossfade_seconds" to 99L), emptyList(), emptyList(), emptyList(), emptyList()))
        assertEquals(0, phone.settings.repeatMode.first())
        assertEquals(12, phone.settings.crossfadeSeconds.first())
        phone.backup.restore(BackupContents(0, mapOf("repeat_mode" to 1L), emptyList(), emptyList(), emptyList(), emptyList()))
        assertEquals(1, phone.settings.repeatMode.first())
    }

    @Test fun restoringOnThePhoneThatMadeIt_addsNothing_evenForSongsThatAreGoneForNow() = runBlocking {
        val phone = Phone("phone")
        phone.scan(song(1, "a.flac", "Lanternlight"), song(2, "b.flac", "Moth"))
        phone.db.userData().like(LikedEntity(2, 200))
        val evening = phone.db.userData().insertPlaylist(com.gregmking.refrain.library.db.PlaylistEntity(name = "Evening", createdAt = 10, updatedAt = 20))
        phone.db.userData().insertPlaylistSongs(listOf(1L, 2L).mapIndexed { i, id -> com.gregmking.refrain.library.db.PlaylistSongEntity(evening, i, id) })
        // Moth's folder is switched off: it leaves the library, but its key stays.
        phone.db.songs().deleteByIds(listOf(2L))
        val file = roundTrip(phone.backup.collect())
        assertEquals(RestoreResult(0, 0, 0, settings = false, folderChanges = emptyList()), phone.backup.restore(file))
        assertEquals(1, phone.db.userData().allPlaylists().size)
    }

    @Test fun restoredPlaysForSongAlreadyInSongKey_relinkWhenFolderReturns() = runBlocking {
        val phone = Phone("relink-plays")
        val moth = song(2, "b.flac", "Moth")
        phone.scan(moth)
        phone.db.userData().like(LikedEntity(2, 200))
        // Folder switched off: song row is gone, but song_key still tracks songId=2.
        phone.db.songs().deleteByIds(listOf(2L))

        val path = SongKeys.path(moth.relativePath, moth.fileName)
        val backup = BackupContents(
            createdAt = 1, settings = emptyMap(), folders = emptyList(), likes = emptyList(), playlists = emptyList(),
            plays = listOf(HistoryEntry(500, 60_000, "Moth", "Juniper Vale", "Juniper Vale", "Paper Lanterns", 200_000, path)),
        )
        assertEquals(1, phone.backup.restore(backup).plays)
        // Must reuse song_key's existing id (2), not an unlinked synthetic negative id.
        assertEquals(listOf(2L), phone.db.userData().allPlays().map { it.songId })

        // When the folder returns and MediaStore assigns a new id (92), relinkSongs moves the play too.
        phone.scan(song(92, "b.flac", "Moth"))
        assertEquals(listOf(92L), phone.db.userData().allPlays().map { it.songId })
    }
}
