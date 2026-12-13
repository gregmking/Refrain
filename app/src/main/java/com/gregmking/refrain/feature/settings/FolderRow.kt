package com.gregmking.refrain.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.semantics.Role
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
    // The whole row is the switch, so TalkBack reads it once: "Music, 120 songs, switch, on".
    Surface(
        shape = segmentShape(index, count),
        color = MaterialTheme.colorScheme.listItem,
        modifier = Modifier.fillMaxWidth().padding(bottom = SegmentGap),
    ) {
        Row(
            Modifier
                .toggleable(folder.enabled, role = Role.Switch, onValueChange = toggle)
                .heightIn(min = 68.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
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
                // "/" is music saved straight into the storage root, outside any folder.
                val root = folder.path == "/"
                Text(
                    if (root) stringResource(R.string.storage_root) else folder.path.substringAfterLast('/'),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    stringResource(R.string.folder_summary, count(R.plurals.song_count, folder.audioCount), if (root) "/" else "/${folder.path}"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            CheckSwitch(folder.enabled, null)
        }
    }
}

/**
 * M3 switch with a check in the thumb when on. Pass a null [onCheckedChange] when the whole row
 * toggles, so the switch is drawn but not a second touch and TalkBack target.
 */
@Composable
fun CheckSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        thumbContent = if (checked) {
            { Icon(painterResource(AppIcons.Check), contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
        } else null,
    )
}
