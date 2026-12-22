@file:OptIn(UnstableApi::class)

package com.gregmking.refrain.playback

import android.content.Context
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import com.google.common.collect.ImmutableList
import com.gregmking.refrain.R
import com.gregmking.refrain.playback.widget.WidgetState

// What PlaybackService's session offers to whom, and how it shows itself outside the app.

/**
 * Refrain itself and the system's trusted controllers (System UI, Bluetooth and car
 * connections, apps the user allowed to control media) get everything. Any other app gets
 * the standard playback controls only: not the app's own commands, and not the library.
 */
internal fun MediaSession.ControllerInfo.isOurs(context: Context) = packageName == context.packageName || isTrusted

/**
 * Android Auto: may browse the library and play from it, plus shuffle and repeat, but gets
 * none of the app's other commands. Checked to really be Auto (see [CarIds.isCar]).
 */
internal fun MediaSession.ControllerInfo.isCar(context: Context) =
    packageName in CarIds.CAR_PACKAGES && (isTrusted || CarIds.isCar(context, packageName, uid))

/** Whether this controller may browse the library and load songs from it: see [isOurs] and [isCar]. */
internal fun MediaSession.ControllerInfo.mayUseLibrary(context: Context) = isOurs(context) || isCar(context)

/** What [controller] may do with the session; see [isOurs] and [isCar]. */
internal fun connectionResult(context: Context, session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
    if (!controller.isOurs(context)) {
        val isCar = controller.isCar(context)
        // Auto shows the like, shuffle and repeat buttons (see mediaButtons) only if it may send them.
        val commands = if (isCar) {
            MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(SessionCommand(Commands.TOGGLE_LIKE, Bundle.EMPTY))
                .add(SessionCommand(Commands.TOGGLE_SHUFFLE, Bundle.EMPTY))
                .add(SessionCommand(Commands.CYCLE_REPEAT, Bundle.EMPTY))
                .build()
        } else {
            MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
        }
        // Standard playback controls only for untrusted apps: no queue replacement, removal or reordering.
        val playerCommands = if (isCar) {
            MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS
        } else {
            untrustedPlayerCommands()
        }
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
            .setAvailablePlayerCommands(playerCommands)
            .setAvailableSessionCommands(commands)
            .build()
    }
    val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
        .add(SessionCommand(Commands.PLAY_CONTEXT, Bundle.EMPTY))
        .add(SessionCommand(Commands.TOGGLE_LIKE, Bundle.EMPTY))
        .add(SessionCommand(Commands.TOGGLE_SHUFFLE, Bundle.EMPTY))
        .add(SessionCommand(Commands.CYCLE_REPEAT, Bundle.EMPTY))
        .add(SessionCommand(Commands.MOVE_IN_QUEUE, Bundle.EMPTY))
        .add(SessionCommand(Commands.CLEAR_UP_NEXT, Bundle.EMPTY))
        .add(SessionCommand(Commands.ENQUEUE, Bundle.EMPTY))
        .add(SessionCommand(Commands.RESTORE, Bundle.EMPTY))
        .add(SessionCommand(Commands.SET_SLEEP_TIMER, Bundle.EMPTY))
        .add(SessionCommand(Commands.PLAY_URI, Bundle.EMPTY))
        .add(SessionCommand(Commands.TOGGLE_PLAY_PAUSE, Bundle.EMPTY))
        .add(SessionCommand(Commands.SKIP_NEXT, Bundle.EMPTY))
        .add(SessionCommand(Commands.SKIP_PREVIOUS, Bundle.EMPTY))
        .build()
    return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
        .setAvailableSessionCommands(commands)
        .build()
}

/** Standard playback controls for untrusted third-party controllers, without queue mutation. */
internal fun untrustedPlayerCommands(): Player.Commands =
    MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
        .remove(Player.COMMAND_SET_MEDIA_ITEM)
        .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS)
        .remove(Player.COMMAND_SET_PLAYLIST_METADATA)
        .build()

/**
 * Like, shuffle and repeat as custom buttons in the system media controls and Android Auto.
 * No like button without a library song playing.
 */
internal fun Player.mediaButtons(context: Context, likedIds: Set<Long>): ImmutableList<CommandButton> {
    val buttons = ImmutableList.builder<CommandButton>()
    val currentId = currentMediaItem?.mediaId?.toLongOrNull()
    if (currentId != null) {
        val liked = currentId in likedIds
        buttons.add(
            CommandButton.Builder(if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
                .setDisplayName(context.getString(if (liked) R.string.unlike else R.string.like))
                .setSessionCommand(SessionCommand(Commands.TOGGLE_LIKE, Bundle.EMPTY))
                .setSlots(CommandButton.SLOT_OVERFLOW)
                .build(),
        )
    }
    val on = shuffleModeEnabled
    val shuffle = CommandButton.Builder(if (on) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
        .setDisplayName(context.getString(if (on) R.string.turn_shuffle_off else R.string.turn_shuffle_on))
        .setSessionCommand(SessionCommand(Commands.TOGGLE_SHUFFLE, Bundle.EMPTY))
        .setSlots(CommandButton.SLOT_OVERFLOW)
        .build()
    // Each button names what a tap does next: off -> all -> one -> off.
    val (icon, label) = when (repeatMode) {
        Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL to R.string.turn_repeat_one
        Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE to R.string.turn_repeat_off
        else -> CommandButton.ICON_REPEAT_OFF to R.string.turn_repeat_all
    }
    val repeat = CommandButton.Builder(icon)
        .setDisplayName(context.getString(label))
        .setSessionCommand(SessionCommand(Commands.CYCLE_REPEAT, Bundle.EMPTY))
        .setSlots(CommandButton.SLOT_OVERFLOW)
        .build()
    buttons.add(shuffle, repeat)
    return buttons.build()
}

/** The current track, play state and liked state, for the home-screen widgets. */
internal fun Player.widgetState(playing: Boolean, likedIds: Set<Long>): WidgetState {
    val item = currentMediaItem
    val meta = item?.mediaMetadata
    val songId = item?.mediaId?.toLongOrNull()
    return WidgetState(
        title = meta?.title?.toString(),
        artist = meta?.artist?.toString(),
        album = meta?.albumTitle?.toString(),
        artPath = meta?.artworkUri?.takeIf { it.scheme == "file" }?.path,
        playing = playing && item != null,
        liked = songId != null && songId in likedIds,
        canLike = songId != null,
        shuffle = shuffleModeEnabled,
        repeatMode = repeatMode,
    )
}

/** Whether an error comes from the song's file (missing, unreadable, corrupt or unsupported). */
internal fun PlaybackException.isTheSong(): Boolean = errorCode in 2000..2999 || // file and I/O
    errorCode in 3000..3999 || // parsing
    errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
    errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
    errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
