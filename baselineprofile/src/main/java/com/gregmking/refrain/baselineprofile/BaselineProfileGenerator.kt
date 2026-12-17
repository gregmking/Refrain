package com.gregmking.refrain.baselineprofile

import android.os.ParcelFileDescriptor
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Records the code Refrain runs on its common paths (start-up, the library tabs, an album,
 * playing a song, search and Settings) as its baseline and startup profiles.
 *
 * Run with ./gradlew :app:generateReleaseBaselineProfile; the profiles land in
 * app/src/release/generated/baselineProfiles.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect(packageName = PACKAGE, includeInStartupProfile = true) {
        prepareDevice()
        pressHome()
        startActivityAndWait()
        finishFirstRun()
        browseLibrary()
        search()
        openSettings()
    }

    /** Music access, and a few short songs in three albums for the library to show. */
    private fun MacrobenchmarkScope.prepareDevice() {
        device.executeShellCommand("pm grant $PACKAGE android.permission.READ_MEDIA_AUDIO")
        device.executeShellCommand("pm grant $PACKAGE android.permission.POST_NOTIFICATIONS")
        if (device.executeShellCommand("ls $SAMPLES").contains("Album1")) return
        val song = silentWav(seconds = 5)
        for (album in 1..3) {
            device.executeShellCommand("mkdir -p $SAMPLES/Album$album")
            for (track in 1..4) writeFile("$SAMPLES/Album$album/Track$album$track.wav", song)
        }
        // Files written through /sdcard are indexed as they close; give the indexer a moment.
        Thread.sleep(3_000)
    }

    /** First run: allow music access (already granted), include every folder, continue. */
    private fun MacrobenchmarkScope.finishFirstRun() {
        device.wait(Until.hasObject(By.text("Get started")), 5_000)
        device.findObject(By.text("Get started"))?.click() ?: return
        device.wait(Until.hasObject(By.text("Continue")), 15_000)
        device.findObjects(By.checkable(true).checked(false)).forEach { it.click() }
        device.wait(Until.findObject(By.text("Continue").enabled(true)), 10_000)?.click()
        device.wait(Until.hasObject(By.text("Artists")), 30_000)
    }

    private fun MacrobenchmarkScope.browseLibrary() {
        // Opening while music plays shows Now Playing over the library: close it first.
        if (!device.wait(Until.hasObject(By.text("Artists")), 10_000)) device.pressBack()
        for (tab in listOf("Albums", "Songs", "Playlists", "Artists")) {
            device.findObject(By.text(tab))?.click()
            device.waitForIdle()
            flingList()
        }
        device.findObject(By.text("Albums"))?.click()
        device.wait(Until.findObject(By.text("Album1")), 5_000)?.let { album ->
            album.click()
            device.wait(Until.findObject(By.text("Track11")), 5_000)?.click()
            device.waitForIdle()
            flingList()
            device.pressBack()
        }
        device.wait(Until.hasObject(By.text("Artists")), 5_000)
    }

    private fun MacrobenchmarkScope.search() {
        device.findObject(By.text("Search your music"))?.click() ?: return
        device.wait(Until.findObject(By.focused(true)), 5_000)?.text = "Track"
        device.wait(Until.hasObject(By.text("Track11")), 5_000)
        device.waitForIdle()
        device.pressBack() // the keyboard
        device.pressBack() // search
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.openSettings() {
        device.findObject(By.desc("Settings"))?.click() ?: return
        device.wait(Until.hasObject(By.text("Library")), 5_000)
        flingList()
        device.pressBack()
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.flingList() {
        val list = device.findObject(By.scrollable(true)) ?: return
        list.setGestureMargin(device.displayWidth / 5)
        list.fling(Direction.DOWN)
        device.waitForIdle()
        list.fling(Direction.UP)
        device.waitForIdle()
    }

    /** Writes [bytes] to [path] as the shell user, so the file goes through the media indexer. */
    private fun writeFile(path: String, bytes: ByteArray) {
        val (output, input) = InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommandRw("sh -c cat>$path")
        ParcelFileDescriptor.AutoCloseOutputStream(input).use { it.write(bytes) }
        // Wait for the command to finish.
        ParcelFileDescriptor.AutoCloseInputStream(output).use { stream -> while (stream.read() != -1) Unit }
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
        const val SAMPLES = "/sdcard/Music/RefrainSamples"
    }
}
