package com.gregmking.refrain.feature.settings

import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Build
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.BuildConfig
import com.gregmking.refrain.R
import com.gregmking.refrain.core.design.ThemeMode
import com.gregmking.refrain.core.design.listItem
import com.gregmking.refrain.core.design.page
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.SegmentGap
import com.gregmking.refrain.core.ui.count
import com.gregmking.refrain.core.ui.formatNumber
import com.gregmking.refrain.core.ui.segmentShape
import com.gregmking.refrain.core.ui.segmentedColors
import com.gregmking.refrain.feature.actions.LocalSnackbars
import com.gregmking.refrain.feature.lyrics.LyricsFolder
import com.gregmking.refrain.library.BackupFile
import com.gregmking.refrain.library.HistoryFile
import com.gregmking.refrain.library.scan.ScanState
import com.gregmking.refrain.playback.Equalizer
import com.gregmking.refrain.settings.MAX_CROSSFADE_SECONDS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

private const val PRIVACY_POLICY_URL = "https://github.com/gregmking/Refrain/blob/main/PRIVACY.md"

/**
 * Space between a row's icon and its title: Material's list item spacing (12 dp), which
 * [SegmentedListItem] uses, so the hand-built Theme and Crossfade rows line up with the others.
 */
private val LeadingGap = 12.dp

/**
 * A new GitHub issue, started with the app version, Android version and phone model, which help
 * with most bug reports. Nothing is sent until the person posts it, and they can edit it first.
 */
private fun feedbackUrl(): String {
    val body = "\n\n---\nRefrain ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}"
    return "https://github.com/gregmking/Refrain/issues/new?body=" + Uri.encode(body)
}

/** Whole hours, rounding to the nearest. */
private fun hours(ms: Long) = ((ms + 1_800_000) / 3_600_000).toInt()

/** Settings: Library, Backup, Listening history, Appearance, Playback, About. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onFolders: () -> Unit,
    onLicenses: () -> Unit,
    vm: SettingsViewModel = hiltViewModel(),
) {
    val folders by vm.folders.collectAsStateWithLifecycle()
    val synced by vm.lastSyncedAt.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val theme by vm.themeMode.collectAsStateWithLifecycle()
    val matchCoverBrightness by vm.matchCoverBrightness.collectAsStateWithLifecycle()
    val normalize by vm.normalizeVolume.collectAsStateWithLifecycle()
    val lyricsOnline by vm.lyricsOnline.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // The equalizer row only shows when there's one to open (MusicFX on Pixels, or an app).
    val hasEqualizer = remember { Equalizer.available(context) }
    val playbackRows = if (hasEqualizer) 5 else 4
    val equalizer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    val haptics = rememberHaptics()
    val all = folders.orEmpty()
    val on = all.filter { it.enabled }
    val snackbars = LocalSnackbars.current
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    // From a scope of its own, so the message outlives the file picker's result.
    fun tell(text: String) = scope.launch {
        snackbars.currentSnackbarData?.dismiss()
        snackbars.showSnackbar(text)
    }
    val exportHistory = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(HistoryFile.MIME)) { uri ->
        if (uri != null) vm.exportHistory(uri) { n ->
            tell(
                when (n) {
                    null -> resources.getString(R.string.export_history_failed)
                    0 -> resources.getString(R.string.export_history_nothing)
                    else -> resources.getQuantityString(R.plurals.exported_history, n, formatNumber(n))
                },
            )
        }
    }
    val importHistory = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importHistory(uri) { n ->
            if (n != null && n > 0) haptics.confirm()
            tell(
                when (n) {
                    null -> resources.getString(R.string.import_history_failed)
                    0 -> resources.getString(R.string.import_history_none)
                    else -> resources.getQuantityString(R.plurals.imported_history, n, formatNumber(n))
                },
            )
        }
    }

    // "120 likes · 4 playlists · 3,402 listens", leaving out what there's none of.
    fun parts(likes: Int, playlists: Int, plays: Int) = listOf(
        R.plurals.backup_likes to likes, R.plurals.backup_playlists to playlists, R.plurals.backup_listens to plays,
    ).filter { it.second > 0 }.joinToString(" · ") { (id, n) -> resources.getQuantityString(id, n, formatNumber(n)) }
    val backUp = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupFile.MIME)) { uri ->
        if (uri != null) vm.backUp(uri) { b ->
            val what = b?.let { parts(it.likes.size, it.playlists.size, it.plays.size) }
            tell(
                when {
                    b == null -> resources.getString(R.string.back_up_failed)
                    what.isNullOrEmpty() -> resources.getString(R.string.backed_up_settings)
                    else -> resources.getString(R.string.backed_up, what)
                },
            )
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.restore(uri) { r ->
            val what = r?.let { parts(it.likes, it.playlists, it.plays) }
            if (r != null && (!what.isNullOrEmpty() || r.settings)) haptics.confirm()
            tell(
                when {
                    r == null -> resources.getString(R.string.restore_failed)
                    !what.isNullOrEmpty() -> resources.getString(R.string.restored, what)
                    r.settings -> resources.getString(R.string.restored_settings_only)
                    else -> resources.getString(R.string.restore_nothing_new)
                },
            )
        }
    }

    SubScreen(stringResource(R.string.settings), onBack) {
        group(R.string.settings_library)
        item {
            val s = stats
            SettingRow(
                icon = AppIcons.LibraryMusic, title = stringResource(R.string.your_library),
                subtitle = s?.let {
                    listOf(
                        count(R.plurals.song_count, it.songs),
                        count(R.plurals.album_count, it.albums),
                        count(R.plurals.artist_count, it.artists),
                        pluralStringResource(R.plurals.hours_of_music, hours(it.durationMs), formatNumber(hours(it.durationMs))),
                    ).joinToString(" · ")
                },
                index = 0, count = 3, onClick = null,
            )
        }
        item {
            SettingRow(
                icon = AppIcons.Folder, title = stringResource(R.string.music_folders),
                subtitle = stringResource(
                    R.string.music_folders_summary,
                    formatNumber(on.size), count(R.plurals.folder_count, all.size), count(R.plurals.song_count, on.sumOf { it.audioCount }),
                ),
                index = 1, count = 3, onClick = onFolders,
                trailing = { Icon(painterResource(AppIcons.ChevronRight), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            )
        }
        item {
            val scanning = scan != ScanState.Idle
            // Confirm when a scan finishes, not when it starts.
            val wasScanning = remember { booleanArrayOf(scanning) }
            LaunchedEffect(scanning) {
                if (wasScanning[0] && !scanning) haptics.confirm()
                wasScanning[0] = scanning
            }
            SettingRow(
                icon = AppIcons.Sync, title = stringResource(R.string.rescan_library),
                subtitle = when (val s = scan) {
                    is ScanState.ReadingTags -> stringResource(R.string.rescan_reading, formatNumber(s.done), formatNumber(s.total))
                    is ScanState.Artwork -> stringResource(R.string.rescan_artwork)
                    ScanState.Idle -> synced?.let { lastSynced(it) } ?: stringResource(R.string.not_synced_yet)
                },
                index = 2, count = 3,
                onClick = { if (!scanning) { haptics.press(); vm.rescan() } },
                trailing = { if (scanning) LoadingIndicator(Modifier.size(36.dp)) },
            )
        }

        group(R.string.backup)
        item {
            SettingRow(
                icon = AppIcons.Save, title = stringResource(R.string.back_up),
                subtitle = stringResource(R.string.back_up_summary),
                index = 0, count = 2,
                onClick = {
                    val name = "refrain-backup-${java.time.LocalDate.now()}.json"
                    try { backUp.launch(name) } catch (_: ActivityNotFoundException) { tell(resources.getString(R.string.back_up_failed)) }
                },
            )
        }
        item {
            SettingRow(
                icon = AppIcons.Restore, title = stringResource(R.string.restore),
                subtitle = stringResource(R.string.restore_summary),
                index = 1, count = 2,
                onClick = {
                    // Picked files rarely carry a reliable type, so any file can be picked.
                    try { restore.launch(arrayOf("*/*")) } catch (_: ActivityNotFoundException) { tell(resources.getString(R.string.restore_failed)) }
                },
            )
        }

        group(R.string.listening_history)
        item {
            SettingRow(
                icon = AppIcons.Download, title = stringResource(R.string.export_history),
                subtitle = stringResource(R.string.export_history_summary),
                index = 0, count = 2,
                onClick = {
                    val name = "refrain-listening-history-${java.time.LocalDate.now()}.json"
                    try { exportHistory.launch(name) } catch (_: ActivityNotFoundException) { tell(resources.getString(R.string.export_history_failed)) }
                },
            )
        }
        item {
            SettingRow(
                icon = AppIcons.FileOpen, title = stringResource(R.string.import_history),
                subtitle = stringResource(R.string.import_history_summary),
                index = 1, count = 2,
                onClick = {
                    // Picked files rarely carry a reliable type, so any file can be picked.
                    try { importHistory.launch(arrayOf("*/*")) } catch (_: ActivityNotFoundException) { tell(resources.getString(R.string.import_history_failed)) }
                },
            )
        }

        group(R.string.settings_appearance)
        item {
            Surface(shape = segmentShape(0, 2), color = MaterialTheme.colorScheme.listItem, modifier = Modifier.fillMaxWidth().padding(bottom = SegmentGap)) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LeadingGap)) {
                        Icon(painterResource(AppIcons.Contrast), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(stringResource(R.string.theme), style = MaterialTheme.typography.titleMedium)
                    }
                    // Connected button group: the chosen option morphs to a full pill and pressed segment widens slightly.
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                        val modes = listOf(ThemeMode.Light to R.string.theme_light, ThemeMode.Dark to R.string.theme_dark, ThemeMode.System to R.string.theme_system)
                        val sources = remember { List(modes.size) { MutableInteractionSource() } }
                        val pressed = sources.map { it.collectIsPressedAsState().value }
                        val anyPressed = pressed.any { it }
                        modes.forEachIndexed { i, (mode, label) ->
                            val weight by animateFloatAsState(
                                1f + when { pressed[i] -> 0.08f; anyPressed -> -0.04f; else -> 0f },
                                Motion.component(),
                                label = "theme-w-$i",
                            )
                            ToggleButton(
                                checked = theme == mode,
                                onCheckedChange = { if (theme != mode) { haptics.tick(); vm.setThemeMode(mode) } },
                                shapes = when (i) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                },
                                interactionSource = sources[i],
                                // Unselected options sit on a tonal track so the group reads as one control.
                                colors = ToggleButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
                                modifier = Modifier.weight(weight).heightIn(min = 44.dp),
                            ) {
                                // Shrinks just enough to stay on one line at large text sizes.
                                Text(stringResource(label), maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = LocalTextStyle.current.fontSize))
                            }
                        }
                    }
                }
            }
        }
        item {
            val toggle = { on: Boolean -> haptics.toggle(on); vm.setMatchCoverBrightness(on); Unit }
            SettingRow(
                icon = AppIcons.Album, title = stringResource(R.string.match_cover_brightness),
                subtitle = stringResource(R.string.match_cover_brightness_summary),
                index = 1, count = 2, onClick = null,
                checked = matchCoverBrightness, onCheckedChange = toggle,
            )
        }

        group(R.string.settings_playback)
        item {
            val toggle = { on: Boolean -> haptics.toggle(on); vm.setNormalizeVolume(on); Unit }
            SettingRow(
                icon = AppIcons.VolumeUp, title = stringResource(R.string.volume_normalization),
                subtitle = stringResource(R.string.volume_normalization_summary),
                index = 0, count = playbackRows, onClick = null,
                checked = normalize, onCheckedChange = toggle,
            )
        }
        item {
            val saved by vm.crossfadeSeconds.collectAsStateWithLifecycle()
            CrossfadeRow(saved, index = 1, count = playbackRows, onChange = vm::setCrossfadeSeconds)
        }
        item {
            val toggle = { on: Boolean -> haptics.toggle(on); vm.setLyricsOnline(on); Unit }
            SettingRow(
                icon = AppIcons.Lyrics, title = stringResource(R.string.lyrics_online),
                subtitle = stringResource(R.string.lyrics_online_summary),
                index = 2, count = playbackRows, onClick = null,
                checked = lyricsOnline, onCheckedChange = toggle,
            )
        }
        item {
            val folder by vm.lyricsFiles.collectAsStateWithLifecycle()
            val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
                if (tree != null) vm.setLyricsFolder(tree)
            }
            SettingRow(
                icon = AppIcons.Folder, title = stringResource(R.string.lyrics_files),
                subtitle = folder?.let { stringResource(R.string.lyrics_files_from, LyricsFolder.name(it).ifEmpty { stringResource(R.string.lyrics_files_storage) }) }
                    ?: stringResource(R.string.lyrics_files_summary),
                index = 3, count = playbackRows,
                onClick = { haptics.press(); try { pick.launch(LyricsFolder.START) } catch (_: ActivityNotFoundException) {} },
                trailing = {
                    if (folder != null) {
                        IconButton(onClick = { haptics.press(); vm.clearLyricsFolder() }) {
                            Icon(painterResource(AppIcons.Close), contentDescription = stringResource(R.string.lyrics_files_stop))
                        }
                    }
                },
            )
        }
        if (hasEqualizer) item {
            SettingRow(
                icon = AppIcons.Equalizer, title = stringResource(R.string.equalizer),
                subtitle = stringResource(R.string.equalizer_summary),
                index = 4, count = playbackRows,
                onClick = { haptics.press(); try { equalizer.launch(Equalizer.intent(context, vm.audioSession())) } catch (_: ActivityNotFoundException) {} },
                trailing = { Icon(painterResource(AppIcons.OpenInNew), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            )
        }

        group(R.string.settings_about)
        item { SettingRow(icon = AppIcons.Info, title = stringResource(R.string.version), subtitle = BuildConfig.VERSION_NAME, index = 0, count = 4, onClick = null) }
        item {
            val uriHandler = LocalUriHandler.current
            SettingRow(
                icon = AppIcons.Feedback, title = stringResource(R.string.send_feedback), subtitle = stringResource(R.string.send_feedback_summary),
                index = 1, count = 4, onClick = { uriHandler.openSafely(feedbackUrl()) },
                trailing = { Icon(painterResource(AppIcons.OpenInNew), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            )
        }
        item {
            val uriHandler = LocalUriHandler.current
            SettingRow(
                icon = AppIcons.Privacy, title = stringResource(R.string.privacy_policy), subtitle = null,
                index = 2, count = 4, onClick = { uriHandler.openSafely(PRIVACY_POLICY_URL) },
                trailing = { Icon(painterResource(AppIcons.OpenInNew), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            )
        }
        item {
            SettingRow(
                icon = AppIcons.Description, title = stringResource(R.string.licenses), subtitle = null,
                index = 3, count = 4, onClick = onLicenses,
                trailing = { Icon(painterResource(AppIcons.ChevronRight), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            )
        }
    }
}

/** Settings › Music folders. Every folder with audio, each with a switch. */
@Composable
fun FoldersScreen(onBack: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val folders by vm.folders.collectAsStateWithLifecycle()
    SubScreen(stringResource(R.string.music_folders), onBack) {
        item {
            Text(
                stringResource(R.string.music_folders_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 16.dp),
            )
        }
        val list = folders.orEmpty()
        itemsIndexed(list, key = { _, f -> f.path }) { i, f ->
            FolderRow(f, i, list.size) { vm.setFolderEnabled(f.path, it) }
        }
    }
}

/** A license whose full text ships with the app. */
private enum class License(val title: String, @param:RawRes val text: Int) {
    Apache("Apache License 2.0", R.raw.license_apache_2_0),
    Mit("MIT License (MaterialKolor)", R.raw.license_mit_materialkolor),
    Ofl("SIL Open Font License 1.1 (Google Sans Flex)", R.raw.license_ofl_google_sans_flex),
}

/** Everything bundled in the app, and its license. */
private val Libraries = listOf(
    "Android Jetpack: Compose, Material 3, Navigation 3, Lifecycle, Room, DataStore, Media3" to "Apache License 2.0",
    "Kotlin, kotlinx.coroutines, kotlinx.serialization" to "Apache License 2.0",
    "Dagger and Hilt" to "Apache License 2.0",
    "Guava" to "Apache License 2.0",
    "Coil" to "Apache License 2.0",
    "Reorderable (Calvin Liang)" to "Apache License 2.0",
    "Material Symbols" to "Apache License 2.0",
    "MaterialKolor" to "MIT License; based on Material Color Utilities, Apache License 2.0",
    "Google Sans Flex" to "SIL Open Font License 1.1",
)

/** Settings › Open-source licenses: what's bundled, then each license's full text. */
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    var open by rememberSaveable { mutableStateOf<License?>(null) }
    SubScreen(stringResource(R.string.licenses), onBack) {
        itemsIndexed(Libraries) { i, (name, license) ->
            SettingRow(icon = null, title = name, subtitle = license, index = i, count = Libraries.size, onClick = null)
        }
        group(R.string.license_texts)
        License.entries.forEachIndexed { i, license ->
            item(key = license.name) {
                val expanded = open == license
                val rotation by animateFloatAsState(if (expanded) 180f else 0f, Motion.component(), label = "license-chevron")
                SettingRow(
                    icon = null, title = license.title, subtitle = null,
                    index = i, count = License.entries.size,
                    onClick = { open = if (expanded) null else license },
                    trailing = {
                        Icon(
                            painterResource(AppIcons.KeyboardArrowDown),
                            contentDescription = stringResource(if (expanded) R.string.hide else R.string.show),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.rotate(rotation),
                        )
                    },
                )
                AnimatedVisibility(
                    visible = expanded,
                    enter = expandVertically(Motion.surface()) + fadeIn(Motion.fade()),
                    exit = shrinkVertically(Motion.surface()) + fadeOut(Motion.fade()),
                ) {
                    LicenseText(license)
                }
            }
        }
    }
}

@Composable
private fun LicenseText(license: License) {
    val resources = LocalResources.current
    val text by produceState("", license) {
        value = withContext(Dispatchers.IO) {
            // The files wrap lines at 80 columns; rewrap each paragraph to the screen instead.
            resources.openRawResource(license.text).bufferedReader().use { it.readText() }
                .split(Regex("\\n\\s*\\n"))
                .joinToString("\n\n") { paragraph -> paragraph.lines().joinToString(" ") { it.trim() }.trim() }
        }
    }
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
    )
}

@Composable
private fun lastSynced(at: Long): String {
    val res = LocalResources.current
    val ago = System.currentTimeMillis() - at
    // Whole sentences per language, rather than the system's relative time spliced into one.
    return when {
        ago < DateUtils.MINUTE_IN_MILLIS -> res.getString(R.string.last_synced_just_now)
        ago < DateUtils.HOUR_IN_MILLIS -> (ago / DateUtils.MINUTE_IN_MILLIS).toInt().let { res.getQuantityString(R.plurals.last_synced_minutes, it, it) }
        ago < DateUtils.DAY_IN_MILLIS -> (ago / DateUtils.HOUR_IN_MILLIS).toInt().let { res.getQuantityString(R.plurals.last_synced_hours, it, it) }
        ago < DateUtils.WEEK_IN_MILLIS -> (ago / DateUtils.DAY_IN_MILLIS).toInt().let { res.getQuantityString(R.plurals.last_synced_days, it, it) }
        else -> res.getString(R.string.last_synced_on, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at)))
    }
}

/**
 * A settings page: a large flexible top app bar whose title collapses into the bar as the list
 * scrolls, the way the system Settings pages do.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SubScreen(title: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val page = MaterialTheme.colorScheme.page
    Box(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.TopCenter,
    ) {
        // Keep rows to a comfortable reading width on landscape phones and tablets.
        Column(Modifier.widthIn(max = 680.dp).fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection)) {
            LargeFlexibleTopAppBar(
                title = { Text(title, modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(painterResource(AppIcons.ArrowBack), contentDescription = stringResource(R.string.back))
                    }
                },
                windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top),
                colors = TopAppBarDefaults.topAppBarColors(containerColor = page, scrolledContainerColor = page),
                scrollBehavior = scrollBehavior,
            )
            LazyColumn(
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
                modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars),
            ) {
                content()
            }
        }
    }
}

private fun LazyListScope.group(@StringRes label: Int) = item {
    Text(
        stringResource(label),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp).semantics { heading() },
    )
}

/** Crossfade length, 0 (off) to [MAX_CROSSFADE_SECONDS], saved when the slider is let go. */
@Composable
private fun CrossfadeRow(saved: Int, index: Int, count: Int, onChange: (Int) -> Unit) {
    var seconds by remember(saved) { mutableIntStateOf(saved) }
    val haptics = rememberHaptics()
    Surface(
        shape = segmentShape(index, count),
        color = MaterialTheme.colorScheme.listItem,
        modifier = Modifier.fillMaxWidth().padding(bottom = SegmentGap),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LeadingGap)) {
                Icon(painterResource(AppIcons.Crossfade), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.crossfade), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(
                            if (seconds == 0) stringResource(R.string.off) else stringResource(R.string.seconds_short, seconds),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        if (seconds == 0) stringResource(R.string.crossfade_off) else pluralStringResource(R.plurals.crossfade_summary, seconds, seconds),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val label = stringResource(R.string.crossfade)
            val value = if (seconds == 0) stringResource(R.string.off) else pluralStringResource(R.plurals.seconds_long, seconds, seconds)
            val state = remember { SliderState(steps = MAX_CROSSFADE_SECONDS - 1, trackRange = 0f..MAX_CROSSFADE_SECONDS.toFloat()) }
            state.value = seconds.toFloat()
            Slider(
                state = state,
                onValueChange = {
                    val step = it.roundToInt()
                    if (step != seconds) {
                        haptics.tick()
                        seconds = step
                    }
                },
                onValueChangeFinished = { haptics.release(); onChange(seconds) },
                // Read as "Crossfade, 6 seconds", not a bare percentage.
                modifier = Modifier.padding(start = 24.dp + LeadingGap).semantics {
                    contentDescription = label
                    stateDescription = value
                },
            )
        }
    }
}

/**
 * Settings row: primary-tinted icon, title, subtitle, optional trailing control. With [checked]
 * the whole row is one switch (TalkBack reads it once, as a switch) and [onCheckedChange] runs.
 */
@Composable
private fun SettingRow(
    icon: Int?,
    title: String,
    subtitle: String?,
    index: Int,
    count: Int,
    onClick: (() -> Unit)?,
    trailing: (@Composable () -> Unit)? = null,
    checked: Boolean? = null,
    onCheckedChange: (Boolean) -> Unit = {},
) {
    val shapes = ListItemDefaults.segmentedShapes(index, count)
    val colors = segmentedColors()
    val modifier = Modifier.fillMaxWidth().padding(bottom = SegmentGap)
    // No tint: the list item's leading slot gives icons Material's default, onSurfaceVariant.
    val leading: (@Composable () -> Unit)? = icon?.let { { Icon(painterResource(it), contentDescription = null) } }
    val supporting: (@Composable () -> Unit)? = subtitle?.let { { Text(it, style = MaterialTheme.typography.bodyMedium) } }
    val headline: @Composable () -> Unit = { Text(title, style = MaterialTheme.typography.titleMedium) }
    when {
        checked != null -> SegmentedListItem(
            onClick = { onCheckedChange(!checked) },
            shapes = shapes,
            colors = colors,
            modifier = modifier.semantics {
                role = Role.Switch
                toggleableState = ToggleableState(checked)
            },
            leadingContent = leading,
            supportingContent = supporting,
            trailingContent = { CheckSwitch(checked, null) },
            content = headline,
        )
        onClick != null -> SegmentedListItem(
            onClick = onClick,
            shapes = shapes,
            colors = colors,
            modifier = modifier,
            leadingContent = leading,
            supportingContent = supporting,
            trailingContent = trailing,
            content = headline,
        )
        else -> SegmentedListItem(
            shapes = shapes,
            colors = colors,
            modifier = modifier,
            leadingContent = leading,
            supportingContent = supporting,
            trailingContent = trailing,
            content = headline,
        )
    }
}

/** Opens a link, or does nothing when no app can (a work profile without a browser). */
private fun UriHandler.openSafely(uri: String) {
    try { openUri(uri) } catch (_: IllegalArgumentException) { } catch (_: ActivityNotFoundException) { }
}
