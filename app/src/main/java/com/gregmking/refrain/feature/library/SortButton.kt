package com.gregmking.refrain.feature.library

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gregmking.refrain.R
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.ui.AppIcons

/** A tab's sort button: a menu of [options], the current one checked. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T> SortButton(options: List<Pair<T, Int>>, selected: T, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val haptics = rememberHaptics()
    val corner by animateDpAsState(if (open) 12.dp else 18.dp, Motion.component(), label = "sort-corner")
    Box {
        FilledTonalIconButton(
            onClick = { open = true },
            shapes = IconButtonDefaults.shapes(shape = RoundedCornerShape(corner), pressedShape = RoundedCornerShape(12.dp)),
            modifier = Modifier.size(48.dp, 36.dp),
        ) {
            Icon(painterResource(AppIcons.Sort), contentDescription = stringResource(R.string.sort), modifier = Modifier.size(20.dp))
        }
        DropdownMenuPopup(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                MenuDefaults.DropdownMenuGroupLabel {
                    Text(stringResource(R.string.sort_by), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                options.forEachIndexed { i, (value, @StringRes label) ->
                    val isSelected = value == selected
                    SelectableDropdownMenuItem(
                        selected = isSelected,
                        onClick = {
                            open = false
                            if (!isSelected) { haptics.tick(); onSelect(value) }
                        },
                        text = { Text(stringResource(label)) },
                        shapes = MenuDefaults.itemShape(i, options.size),
                        // The secondary container, like the navigation bar's selected tab and this
                        // menu's own button, in place of Material's tertiary default, which stood out.
                        colors = MenuDefaults.selectableItemColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                        // An empty slot the check's size keeps every option's name in line.
                        leadingIcon = { Spacer(Modifier.size(24.dp)) },
                        selectedLeadingIcon = { Icon(painterResource(AppIcons.Check), contentDescription = null) },
                    )
                }
            }
        }
    }
}
