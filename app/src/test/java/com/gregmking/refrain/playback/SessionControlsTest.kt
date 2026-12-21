package com.gregmking.refrain.playback

import androidx.media3.common.Player
import com.gregmking.refrain.playback.widget.RefrainWidget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SessionControlsTest {

    @Test
    fun untrustedPlayerCommands_forbidsQueueMutationWhileKeepingTransportControls() {
        val commands = untrustedPlayerCommands()
        assertFalse(commands.contains(Player.COMMAND_SET_MEDIA_ITEM))
        assertFalse(commands.contains(Player.COMMAND_CHANGE_MEDIA_ITEMS))
        assertFalse(commands.contains(Player.COMMAND_SET_PLAYLIST_METADATA))

        assertTrue(commands.contains(Player.COMMAND_PLAY_PAUSE))
        assertTrue(commands.contains(Player.COMMAND_SEEK_TO_NEXT))
        assertTrue(commands.contains(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertTrue(commands.contains(Player.COMMAND_GET_CURRENT_MEDIA_ITEM))
        assertTrue(commands.contains(Player.COMMAND_GET_METADATA))
    }

    @Test
    fun widgetActions_mapToAwaitedSessionCommands() {
        assertEquals(Commands.TOGGLE_PLAY_PAUSE, RefrainWidget.commandForAction(RefrainWidget.ACTION_PLAY_PAUSE))
        assertEquals(Commands.SKIP_NEXT, RefrainWidget.commandForAction(RefrainWidget.ACTION_NEXT))
        assertEquals(Commands.SKIP_PREVIOUS, RefrainWidget.commandForAction(RefrainWidget.ACTION_PREVIOUS))
        assertEquals(Commands.TOGGLE_LIKE, RefrainWidget.commandForAction(RefrainWidget.ACTION_TOGGLE_LIKE))
        assertEquals(Commands.TOGGLE_SHUFFLE, RefrainWidget.commandForAction(RefrainWidget.ACTION_TOGGLE_SHUFFLE))
        assertEquals(Commands.CYCLE_REPEAT, RefrainWidget.commandForAction(RefrainWidget.ACTION_CYCLE_REPEAT))
        assertNull(RefrainWidget.commandForAction("com.example.UNKNOWN"))
    }
}
