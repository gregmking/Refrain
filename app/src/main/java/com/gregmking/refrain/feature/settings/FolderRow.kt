package com.gregmking.refrain.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gregmking.refrain.R
import com.gregmking.refrain.core.design.listItem
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.SegmentGap
import com.gregmking.refrain.core.ui.count
import com.gregmking.refrain.core.ui.segmentShape
import com.gregmking.refrain.library.db.FolderEntity

/** One folder with its include switch. */
@Composable
fun FolderRow(folder: FolderEntity, index: Int, count: Int, onToggle: (Boolean) -> Unit) {
    val haptics = rememberHaptics()
    val toggle = { on: Boolean -> haptics.toggle(on); onToggle(on) }
    Surface(
        onClick = { toggle(!folder.enabled) },
        shape = segmentShape(index, count),
        color = MaterialTheme.colorScheme.listItem,
        modifier = Modifier.fillMaxWidth().padding(bottom = SegmentGap),
    ) {
        Row(
            Modifier.heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(painterResource(AppIcons.Folder), contentDescription = null, modifier = Modifier.size(22.dp))
                }
            }
            Column(Modifier.weight(1f)) {
                Text(folder.path.substringAfterLast('/'), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.folder_summary, count(R.plurals.song_count, folder.audioCount), folder.path),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            CheckSwitch(folder.enabled, toggle)
        }
    }
}

/** M3 switch with a check in the thumb when on. */
@Composable
fun CheckSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        thumbContent = if (checked) {
            { Icon(painterResource(AppIcons.Check), contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
        } else null,
    )
}
