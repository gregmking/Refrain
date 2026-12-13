package com.gregmking.refrain.feature.settings

import android.text.format.DateUtils
import androidx.annotation.RawRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.BuildConfig
import com.gregmking.refrain.R
import com.gregmking.refrain.core.design.ThemeMode
import com.gregmking.refrain.core.design.listItem
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.rememberResponsiveFling
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.SegmentGap
import com.gregmking.refrain.core.ui.count
import com.gregmking.refrain.core.ui.segmentShape
import com.gregmking.refrain.library.scan.ScanState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PRIVACY_POLICY_URL = "https://github.com/gregmking/Refrain/blob/main/PRIVACY.md"

/** Settings: Library, Appearance, Playback, About. */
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
    val scan by vm.scan.collectAsStateWithLifecycle()
    val theme by vm.themeMode.collectAsStateWithLifecycle()
    val normalize by vm.normalizeVolume.collectAsStateWithLifecycle()
    val lyricsOnline by vm.lyricsOnline.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    val all = folders.orEmpty()
    val on = all.filter { it.enabled }

    SubScreen("Settings", onBack) {
        group("Library")
        item {
            SettingRow(
                icon = AppIcons.Folder, title = "Music folders",
                subtitle = "${on.size} of ${count(all.size, "folder")} · ${count(on.sumOf { it.audioCount }, "song")}",
                index = 0, count = 2, onClick = onFolders,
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
                icon = AppIcons.Sync, title = "Rescan library",
                subtitle = when (val s = scan) {
                    is ScanState.ReadingTags -> "Reading ${s.done} of ${s.total}…"
                    is ScanState.Artwork -> "Updating album art…"
                    ScanState.Idle -> synced?.let(::lastSynced) ?: "Not synced yet"
                },
                index = 1, count = 2,
                onClick = { if (!scanning) { haptics.press(); vm.rescan() } },
                trailing = { if (scanning) LoadingIndicator(Modifier.size(36.dp)) },
            )
        }

        group("Appearance")
        item {
            Surface(shape = segmentShape(0, 1), color = MaterialTheme.colorScheme.listItem, modifier = Modifier.fillMaxWidth().padding(bottom = SegmentGap)) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Icon(painterResource(AppIcons.Contrast), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Theme", style = MaterialTheme.typography.titleMedium)
                    }
                    // Connected button group: the chosen option morphs to a full pill.
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                        val modes = listOf(ThemeMode.Light to "Light", ThemeMode.Dark to "Dark", ThemeMode.System to "System")
                        modes.forEachIndexed { i, (mode, label) ->
                            ToggleButton(
                                checked = theme == mode,
                                onCheckedChange = { if (theme != mode) { haptics.tick(); vm.setThemeMode(mode) } },
                                shapes = when (i) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                },
                                // Unselected options sit on a tonal track so the group reads as one control.
                                colors = ToggleButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                            ) {
                                // Shrinks just enough to stay on one line at large text sizes.
                                Text(label, maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = LocalTextStyle.current.fontSize))
                            }
                        }
                    }
                }
            }
        }

        group("Playback")
        item {
            val toggle = { on: Boolean -> haptics.toggle(on); vm.setNormalizeVolume(on); Unit }
            SettingRow(
                icon = AppIcons.VolumeUp, title = "Volume normalization",
                subtitle = "Plays every song at a similar loudness. Each song gets one fixed volume adjustment, with no compression.",
                index = 0, count = 2,
                onClick = { toggle(!normalize) },
                trailing = { CheckSwitch(normalize, toggle) },
            )
        }
        item {
            val toggle = { on: Boolean -> haptics.toggle(on); vm.setLyricsOnline(on); Unit }
            SettingRow(
                icon = AppIcons.Lyrics, title = "Look up lyrics online",
                subtitle = "Finds lyrics on LRCLIB (lrclib.net) for songs that don't have them. Only the song's title, artist, album and length are sent.",
                index = 1, count = 2,
                onClick = { toggle(!lyricsOnline) },
                trailing = { CheckSwitch(lyricsOnline, toggle) },
            )
        }

        group("About")
        item { SettingRow(icon = AppIcons.Info, title = "Version", subtitle = BuildConfig.VERSION_NAME, index = 0, count = 3, onClick = null) }
        item {
            val uriHandler = LocalUriHandler.current
            SettingRow(
                icon = AppIcons.Privacy, title = "Privacy policy", subtitle = null,
                index = 1, count = 3, onClick = { uriHandler.openUri(PRIVACY_POLICY_URL) },
                trailing = { Icon(painterResource(AppIcons.OpenInNew), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            )
        }
        item {
            SettingRow(
                icon = AppIcons.Description, title = "Open-source licenses", subtitle = null,
                index = 2, count = 3, onClick = onLicenses,
                trailing = { Icon(painterResource(AppIcons.ChevronRight), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            )
        }
    }
}

/** Settings › Music folders. Every folder with audio, each with a switch. */
@Composable
fun FoldersScreen(onBack: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val folders by vm.folders.collectAsStateWithLifecycle()
    SubScreen("Music folders", onBack) {
        item {
            Text(
                "Refrain includes music from the folders you turn on. New files in them show up on their own.",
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
    "Material Symbols" to "Apache License 2.0",
    "MaterialKolor" to "MIT License; based on Material Color Utilities, Apache License 2.0",
    "Google Sans Flex" to "SIL Open Font License 1.1",
)

/** Settings › Open-source licenses: what's bundled, then each license's full text. */
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    var open by rememberSaveable { mutableStateOf<License?>(null) }
    SubScreen("Open-source licenses", onBack) {
        itemsIndexed(Libraries) { i, (name, license) ->
            SettingRow(icon = null, title = name, subtitle = license, index = i, count = Libraries.size, onClick = null)
        }
        group("License texts")
        License.entries.forEachIndexed { i, license ->
            item(key = license.name) {
                val expanded = open == license
                SettingRow(
                    icon = null, title = license.title, subtitle = null,
                    index = i, count = License.entries.size,
                    onClick = { open = if (expanded) null else license },
                    trailing = {
                        Icon(
                            painterResource(AppIcons.KeyboardArrowDown),
                            contentDescription = if (expanded) "Hide" else "Show",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.rotate(if (expanded) 180f else 0f),
                        )
                    },
                )
                if (expanded) LicenseText(license)
            }
        }
    }
}

@Composable
private fun LicenseText(license: License) {
    val resources = LocalResources.current
    val text by produceState("", license) {
        value = withContext(Dispatchers.IO) { resources.openRawResource(license.text).bufferedReader().use { it.readText() } }
    }
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
    )
}

internal fun lastSynced(at: Long): String {
    val now = System.currentTimeMillis()
    if (now - at < DateUtils.MINUTE_IN_MILLIS) return "Last synced just now"
    return "Last synced " + DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS)
        .toString().replaceFirstChar(Char::lowercase)
}

@Composable
private fun SubScreen(title: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        IconButton(onClick = onBack, modifier = Modifier.padding(start = 12.dp, top = 4.dp)) {
            Icon(painterResource(AppIcons.ArrowBack), contentDescription = "Back")
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
            flingBehavior = rememberResponsiveFling(),
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            item {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineLarge,
                    modifier = Modifier.padding(start = 12.dp, top = 16.dp, bottom = 8.dp).semantics { heading() },
                )
            }
            content()
        }
    }
}

private fun LazyListScope.group(label: String) = item {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp).semantics { heading() },
    )
}

/** Settings row: primary-tinted icon, title, subtitle, optional trailing control. */
@Composable
private fun SettingRow(
    icon: Int?,
    title: String,
    subtitle: String?,
    index: Int,
    count: Int,
    onClick: (() -> Unit)?,
    trailing: @Composable () -> Unit = {},
) {
    val shape = segmentShape(index, count)
    val modifier = Modifier.fillMaxWidth().padding(bottom = SegmentGap)
    val content: @Composable () -> Unit = {
        Row(
            Modifier.heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            trailing()
        }
    }
    if (onClick != null) {
        Surface(onClick = onClick, shape = shape, color = MaterialTheme.colorScheme.listItem, modifier = modifier, content = content)
    } else {
        Surface(shape = shape, color = MaterialTheme.colorScheme.listItem, modifier = modifier, content = content)
    }
}
