package com.gregmking.refrain.feature.player

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.R
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.SegmentGap
import com.gregmking.refrain.core.ui.segmentShape
import com.gregmking.refrain.feature.actions.ActionTarget
import com.gregmking.refrain.feature.actions.LocalAddToPlaylist
import com.gregmking.refrain.feature.actions.SongInfoSheet
import com.gregmking.refrain.feature.actions.SongToolsViewModel
import com.gregmking.refrain.playback.Equalizer
import com.gregmking.refrain.playback.SleepArgs
import com.gregmking.refrain.playback.SleepTimer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Now Playing's ⋮: the current song's album and artist, its info and sharing, the sleep timer
 * and, where one is installed, the equalizer. A dot shows while the timer runs.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NowPlayingMenu(
    song: ActionTarget.Song?,
    colors: IconButtonColors,
    onAlbum: (Long) -> Unit,
    onArtist: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val songId = song?.id
    val addToPlaylist = LocalAddToPlaylist.current
    val vm: PlayerViewModel = hiltViewModel()
    val songTools: SongToolsViewModel = hiltViewModel()
    var showInfo by rememberSaveable { mutableStateOf(false) }
    val timer by vm.sleepTimer.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val hasEqualizer = remember { Equalizer.available(context) }
    val equalizer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    var open by remember { mutableStateOf(false) }
    var showSleep by rememberSaveable { mutableStateOf(false) }
    val haptics = rememberHaptics()

    Box(modifier) {
        FilledIconButton(onClick = { open = true }, shapes = IconButtonDefaults.shapes(), colors = colors) {
            // The dot takes the icon's color: over a cover or blurred card backdrop, the theme's
            // primary can blend into the background and all but vanish.
            BadgedBox(badge = { if (timer.on) Badge(containerColor = colors.contentColor) }) {
                Icon(painterResource(AppIcons.MoreVert), contentDescription = stringResource(R.string.more_options))
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (song != null) {
                if (song.albumId != 0L) DropdownMenuItem(
                    text = { Text(stringResource(R.string.go_to_album)) },
                    leadingIcon = { Icon(painterResource(AppIcons.Album), contentDescription = null) },
                    onClick = { open = false; onAlbum(song.albumId) },
                )
                if (song.artistId != 0L) DropdownMenuItem(
                    text = { Text(stringResource(R.string.go_to_artist)) },
                    leadingIcon = { Icon(painterResource(AppIcons.Person), contentDescription = null) },
                    onClick = { open = false; onArtist(song.artistId) },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.song_info)) },
                    leadingIcon = { Icon(painterResource(AppIcons.Info), contentDescription = null) },
                    onClick = { open = false; showInfo = true },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.share)) },
                    leadingIcon = { Icon(painterResource(AppIcons.Share), contentDescription = null) },
                    onClick = { open = false; songTools.share(context, song.id) },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.add_to_playlist)) },
                    leadingIcon = { Icon(painterResource(AppIcons.AddToPlaylist), contentDescription = null) },
                    onClick = { open = false; addToPlaylist(song) },
                )
                HorizontalDivider()
            }
            DropdownMenuItem(
                text = {
                    Column {
                        Text(stringResource(R.string.sleep_timer))
                        sleepStatus(timer)?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.primary)
                        }
                    }
                },
                leadingIcon = { Icon(painterResource(AppIcons.Bedtime), contentDescription = null) },
                onClick = { open = false; showSleep = true },
            )
            if (hasEqualizer) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.equalizer)) },
                    leadingIcon = { Icon(painterResource(AppIcons.Equalizer), contentDescription = null) },
                    onClick = {
                        open = false
                        haptics.tick()
                        runCatching { equalizer.launch(Equalizer.intent(context, vm.audioSession())) }
                    },
                )
            }
        }
    }
    if (showInfo && songId != null) SongInfoSheet(songId, onDismiss = { showInfo = false })
    if (showSleep) SleepTimerSheet(timer, onSet = vm::setSleepTimer, onDismiss = { showSleep = false })
}

/** "Stops in 23:41" or "Stops after this song"; null while off. Ticks each second. */
@Composable
internal fun sleepStatus(timer: SleepTimer): String? {
    if (!timer.on) return null
    if (timer.endOfSong) return stringResource(R.string.sleep_after_this_song)
    val now by produceState(System.currentTimeMillis(), timer.endsAt) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val seconds = ((timer.endsAt - now).coerceAtLeast(0) + 999) / 1000
    return stringResource(R.string.sleep_stops_in, "%d:%02d".format(seconds / 60, seconds % 60))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SleepTimerSheet(timer: SleepTimer, onSet: (Int) -> Unit, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    fun pick(minutes: Int) {
        haptics.tick()
        onSet(minutes)
        scope.launch { state.hide() }.invokeOnCompletion { onDismiss() }
    }
    val options = listOf(
        15 to pluralStringResource(R.plurals.minutes, 15, 15),
        30 to pluralStringResource(R.plurals.minutes, 30, 30),
        45 to pluralStringResource(R.plurals.minutes, 45, 45),
        60 to stringResource(R.string.one_hour),
        SleepArgs.END_OF_SONG to stringResource(R.string.end_of_song),
    )
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            Text(
                stringResource(R.string.sleep_timer),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Text(
                sleepStatus(timer) ?: stringResource(R.string.sleep_timer_summary),
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = if (timer.on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 16.dp),
            )
            options.forEachIndexed { i, (minutes, label) ->
                val isSelected = minutes == SleepArgs.END_OF_SONG && timer.endOfSong
                SheetRow(
                    label = label,
                    index = i,
                    count = options.size,
                    selected = isSelected,
                ) { pick(minutes) }
            }
            if (timer.on) {
                Spacer(Modifier.height(10.dp))
                SheetRow(
                    label = stringResource(R.string.turn_off_timer),
                    index = 0,
                    count = 1,
                    icon = AppIcons.TimerOff,
                ) { pick(SleepArgs.OFF) }
            }
        }
    }
}

@Composable
private fun SheetRow(
    label: String,
    index: Int,
    count: Int,
    @DrawableRes icon: Int? = null,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val shape = if (selected) RoundedCornerShape(24.dp) else segmentShape(index, count, outer = 20.dp)
    Surface(
        shape = shape,
        color = if (selected) c.primaryContainer else c.surfaceContainerHigh,
        contentColor = if (selected) c.onPrimaryContainer else c.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = if (index < count - 1) SegmentGap else 0.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .then(if (selected) Modifier.semantics { this.selected = true } else Modifier)
                .heightIn(min = 54.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = c.onSurfaceVariant)
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            if (selected) Icon(painterResource(AppIcons.Check), contentDescription = null, tint = c.onPrimaryContainer)
        }
    }
}
