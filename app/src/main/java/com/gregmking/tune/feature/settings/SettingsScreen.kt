package com.gregmking.tune.feature.settings

import android.text.format.DateUtils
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.tune.core.design.listItem
import com.gregmking.tune.core.haptics.rememberHaptics
import com.gregmking.tune.core.ui.AppIcons
import com.gregmking.tune.core.ui.SegmentGap
import com.gregmking.tune.core.ui.count
import com.gregmking.tune.core.ui.segmentShape
import com.gregmking.tune.library.scan.ScanState

/** Settings (mockup: Settings). M1: the Library group. Appearance and About arrive in M6. */
@Composable
fun SettingsScreen(onBack: () -> Unit, onFolders: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val folders by vm.folders.collectAsStateWithLifecycle()
    val synced by vm.lastSyncedAt.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    val enabled = folders.orEmpty().filter { it.enabled }

    SubScreen("Settings", onBack) {
        group("Library")
        item {
            SettingRow(
                icon = AppIcons.Folder,
                title = "Music folders",
                subtitle = when (enabled.size) {
                    0 -> "No folders included"
                    1 -> enabled.single().path
                    else -> "${enabled.size} folders"
                },
                index = 0, count = 2,
                onClick = onFolders,
                trailing = { Icon(painterResource(AppIcons.ChevronRight), contentDescription = null) },
            )
        }
        item {
            val scanning = scan != ScanState.Idle
            SettingRow(
                icon = AppIcons.Refresh,
                title = "Rescan library",
                subtitle = when (scan) {
                    is ScanState.ReadingTags -> "Reading ${(scan as ScanState.ReadingTags).done} of ${(scan as ScanState.ReadingTags).total}…"
                    is ScanState.Artwork -> "Updating album art…"
                    ScanState.Idle -> synced?.let(::lastSynced) ?: "Not synced yet"
                },
                index = 1, count = 2,
                onClick = { if (!scanning) { haptics.confirm(); vm.rescan() } },
                trailing = { if (scanning) ScanningIndicator() },
            )
        }
    }
}

/** Settings › Music folders (mockup: Folders). Every folder with audio, each with a switch. */
@Composable
fun FoldersScreen(onBack: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val folders by vm.folders.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    SubScreen("Music folders", onBack) {
        item {
            Text(
                "Tune includes music from the folders you turn on. Changes to these folders sync automatically.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 16.dp),
            )
        }
        val list = folders.orEmpty()
        itemsIndexed(list, key = { _, f -> f.path }) { i, f ->
            SettingRow(
                icon = AppIcons.Folder,
                title = f.path,
                subtitle = count(f.audioCount, "audio file"),
                index = i, count = list.size,
                onClick = { haptics.toggle(!f.enabled); vm.setFolderEnabled(f.path, !f.enabled) },
                trailing = {
                    Switch(
                        checked = f.enabled,
                        onCheckedChange = { haptics.toggle(it); vm.setFolderEnabled(f.path, it) },
                    )
                },
            )
        }
    }
}

private fun lastSynced(at: Long): String {
    val now = System.currentTimeMillis()
    if (now - at < DateUtils.MINUTE_IN_MILLIS) return "Last synced just now"
    return "Last synced " + DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS)
        .toString().replaceFirstChar(Char::lowercase)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ScanningIndicator() = LoadingIndicator(Modifier.size(36.dp))

@Composable
private fun SubScreen(title: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.padding(start = 12.dp, top = 4.dp)) {
            Icon(painterResource(AppIcons.ArrowBack), contentDescription = "Back")
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            item {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineLarge,
                    modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 20.dp),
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
        modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingRow(
    icon: Int,
    title: String,
    subtitle: String,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    Surface(
        onClick = onClick,
        shape = segmentShape(index, count),
        color = MaterialTheme.colorScheme.listItem,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = SegmentGap),
    ) {
        Row(
            Modifier
                .heightIn(min = 72.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(painterResource(icon), contentDescription = null, modifier = Modifier.padding(8.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            trailing()
        }
    }
}
