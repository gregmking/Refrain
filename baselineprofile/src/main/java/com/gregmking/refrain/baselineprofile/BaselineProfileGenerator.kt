package com.gregmking.refrain.baselineprofile

import android.content.ContentValues
import android.net.Uri
import android.provider.MediaStore
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.regex.Pattern

/**
 * Records the code Refrain runs on its common paths (start-up, the library tabs, an album,
 * playing a song, Now Playing, listening stats, search and Settings) as its baseline and startup
 * profiles.
 *
 * Run with ./gradlew :app:generateReleaseBaselineProfile; the profiles land in
 * app/src/release/generated/baselineProfiles.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    /** Opening the app into the library: the startup profile, and part of the baseline profile. */
    @Test
    fun startup() = rule.collect(packageName = PACKAGE, includeInStartupProfile = true) {
        openLibrary()
    }

    /** Everyday use after start-up: the baseline profile only. */
    @Test
    fun journeys() = rule.collect(packageName = PACKAGE, includeInStartupProfile = false) {
        openLibrary()
        browseLibrary()
        nowPlaying()
        listeningStats()
        search()
        openSettings()
    }

    /** Starts the app and makes sure it ends up in the library, finishing first-run setup once. */
    private fun MacrobenchmarkScope.openLibrary() {
        prepareDevice()
        pressHome()
        startActivityAndWait()
        finishFirstRun()
        // Opening while music plays shows Now Playing over the library: close it first.
        if (!device.wait(Until.hasObject(By.text("Artists")), 5_000)) device.pressBack()
        expect(device.wait(Until.hasObject(By.text("Artists")), 10_000)) { "The library didn't open" }
    }

    /** Music access, and a few short songs in three albums for the library to show. */
    private fun MacrobenchmarkScope.prepareDevice() {
        device.executeShellCommand("pm grant $PACKAGE android.permission.READ_MEDIA_AUDIO")
        device.executeShellCommand("pm grant $PACKAGE android.permission.POST_NOTIFICATIONS")
        if (sampleCount() >= 12) return
        // Added through MediaStore, which indexes each song as it's published; files copied in
        // through the shell aren't indexed reliably on an emulator.
        val resolver = InstrumentationRegistry.getInstrumentation().context.contentResolver
        val song = silentWav(seconds = 5)
        for (album in 1..3) for (track in 1..4) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.RELATIVE_PATH, "$SAMPLES/Album$album")
                put(MediaStore.Audio.Media.DISPLAY_NAME, "Track$album$track.wav")
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/x-wav")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MUSIC, values) ?: fail("Couldn't add a sample song")
            resolver.openOutputStream(uri)!!.use { it.write(song) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        }
        expect(sampleCount() >= 12) { "The sample songs weren't indexed" }
    }

    /** How many sample songs MediaStore has. */
    private fun sampleCount(): Int {
        val resolver = InstrumentationRegistry.getInstrumentation().context.contentResolver
        return resolver.query(
            MUSIC, arrayOf(MediaStore.Audio.Media._ID),
            "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?", arrayOf("$SAMPLES/%"), null,
        )?.use { it.count } ?: 0
    }

    /**
     * First run. With music access already granted it starts at the folder step; include every
     * folder and continue, then wait for the library to be built.
     */
    private fun MacrobenchmarkScope.finishFirstRun() {
        device.wait(Until.hasObject(By.text(Pattern.compile("Get started|Continue|Artists"))), 10_000)
        if (!device.hasObject(By.text(Pattern.compile("Get started|Continue")))) return
        if (tap(By.text("Get started"), timeout = 0)) {
            expect(device.wait(Until.hasObject(By.text("Continue")), 15_000)) { "The folder step didn't open" }
        }
        expect(device.wait(Until.hasObject(By.checkable(true)), 15_000)) { "No music folders were found" }
        // Include every folder (a bounded number of taps, in case a row doesn't toggle).
        repeat(20) { if (tap(By.checkable(true).checked(false), timeout = 0)) device.waitForIdle() }
        expect(tap(By.text("Continue").enabled(true), timeout = 10_000)) { "Continue stayed disabled" }
        expect(device.wait(Until.hasObject(By.text("Artists")), 60_000)) { "The library wasn't built" }
    }

    /** Fails the run with what's on screen, so a stuck step shows in the test report. */
    private fun MacrobenchmarkScope.expect(ok: Boolean, what: () -> String) {
        if (!ok) fail(what())
    }

    private fun MacrobenchmarkScope.fail(what: String): Nothing {
        val screen = ByteArrayOutputStream().also { device.dumpWindowHierarchy(it) }.toString()
        throw AssertionError("$what. On screen:\n${screen.take(20_000)}")
    }

    private fun MacrobenchmarkScope.browseLibrary() {
        for (tab in listOf("Albums", "Songs", "Playlists", "Artists")) {
            tap(By.text(tab))
            device.waitForIdle()
            flingList()
        }
        tap(By.text("Albums"))
        if (tap(By.text("Album1"))) {
            tap(By.textStartsWith("Track11"))
            device.waitForIdle()
            flingList()
            device.pressBack()
        }
        device.wait(Until.hasObject(By.text("Artists")), 5_000)
    }

    /** Opens Now Playing from the mini player (the song playing since [browseLibrary]), and its queue. */
    private fun MacrobenchmarkScope.nowPlaying() {
        // Back in the library, the only Track11 on screen is the mini player's.
        if (!tap(By.textStartsWith("Track11"))) return
        if (!device.wait(Until.hasObject(By.desc("Queue")), 5_000)) return
        Thread.sleep(1_500) // a few seek bar and time updates
        tap(By.desc("Queue"))
        device.waitForIdle()
        device.pressBack() // the queue
        device.waitForIdle()
        device.pressBack() // Now Playing
        device.wait(Until.hasObject(By.text("Artists")), 5_000)
    }

    /** Playlists › Your listening, through each time range. The few seconds played may not count yet. */
    private fun MacrobenchmarkScope.listeningStats() {
        tap(By.text("Playlists"))
        device.waitForIdle()
        // The row sits under the smart lists and the Browse heading, so a short screen can push it
        // down behind the mini player. Scroll until Folders, two rows further, shows: the row is
        // then clear of the mini player, and a tap can't open Now Playing instead.
        try {
            device.findObject(By.scrollable(true))
                ?.scrollUntil(Direction.DOWN, Until.findObject(By.text("Folders")))
        } catch (_: StaleObjectException) {
            // Redrawn while scrolling: the tap below still finds the row if it's on screen.
        }
        if (!tap(By.text("Your listening"))) return
        // Past this point the app has left the library: fail rather than leave the rest of the
        // journey to run on the wrong screen and quietly record nothing.
        expect(device.wait(Until.hasObject(By.text("Week")), 10_000)) { "Your listening didn't open" }
        for (range in listOf("Month", "Year", "All time", "Week")) {
            tap(By.text(range))
            device.waitForIdle()
        }
        flingList()
        device.pressBack()
        expect(device.wait(Until.hasObject(By.text("Artists")), 5_000)) { "Back didn't return to the library" }
    }

    private fun MacrobenchmarkScope.search() {
        if (!tap(By.text("Search your music"))) return
        device.wait(Until.findObject(By.focused(true)), 5_000)?.text = "Track"
        device.wait(Until.hasObject(By.textStartsWith("Track11")), 5_000)
        device.waitForIdle()
        device.pressBack() // the keyboard
        device.pressBack() // search
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.openSettings() {
        if (!tap(By.desc("Settings"))) return
        device.wait(Until.hasObject(By.text("Library")), 5_000)
        flingList()
        device.pressBack()
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.flingList() {
        for (direction in listOf(Direction.DOWN, Direction.UP)) {
            try {
                val list = device.findObject(By.scrollable(true)) ?: return
                list.setGestureMargin(device.displayWidth / 5)
                list.fling(direction)
            } catch (_: StaleObjectException) {
                // The list was redrawn while being found; carry on with the next fling.
            }
            device.waitForIdle()
        }
    }

    /**
     * Taps what [selector] finds within [timeout] ms. The screen keeps redrawing while music plays
     * (the progress bar), which can replace a found element before it's tapped: find it again.
     */
    private fun MacrobenchmarkScope.tap(selector: BySelector, timeout: Long = 5_000): Boolean {
        repeat(3) {
            val found = device.wait(Until.findObject(selector), timeout) ?: return false
            try {
                found.click()
                return true
            } catch (_: StaleObjectException) {
                // Redrawn between finding and tapping: try again.
            }
        }
        return false
    }

    /** A silent mono WAV file: 8 kHz, 8-bit. */
    private fun silentWav(seconds: Int): ByteArray {
        val rate = 8_000
        val samples = rate * seconds
        return ByteBuffer.allocate(44 + samples).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + samples); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(rate); putInt(rate); putShort(1); putShort(8)
            put("data".toByteArray()); putInt(samples)
            repeat(samples) { put(0x80.toByte()) } // 8-bit audio is unsigned: 128 is silence
        }.array()
    }

    private companion object {
        const val PACKAGE = "com.gregmking.refrain"
        const val SAMPLES = "Music/RefrainSamples"
        val MUSIC: Uri = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    }
}
