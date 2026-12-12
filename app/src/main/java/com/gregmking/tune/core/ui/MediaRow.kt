package com.gregmking.tune.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.gregmking.tune.core.motion.sharedElement
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gregmking.tune.core.design.listItem
import java.io.File

/**
 * One row of an M3 Expressive segmented list (mockups: Artists, Songs, Albums list, detail pages,
 * Search): artwork, title, optional subtitle and trailing text such as a duration.
 */
@Composable
fun MediaRow(
    title: AnnotatedString,
    subtitle: AnnotatedString?,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    art: File? = null,
    showArt: Boolean = true,
    circleArt: Boolean = false,
    artSize: Dp = 56.dp,
    leading: (@Composable () -> Unit)? = null,
    trailing: String? = null,
    titleColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    /** Shared-element key for the art, so it flies into the page this row opens. */
    artKey: Any? = null,
) {
    Surface(
        onClick = onClick,
        shape = segmentShape(index, count),
        color = MaterialTheme.colorScheme.listItem,
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = SegmentGap),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = if (showArt) artSize + 16.dp else 56.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (showArt) 16.dp else 12.dp),
        ) {
            leading?.invoke()
            if (showArt) {
                CoverArt(art, if (circleArt) CircleShape else RoundedCornerShape(if (artSize < 52.dp) 10.dp else 12.dp), artSize, Modifier.sharedElement(artKey))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = titleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (trailing != null) {
                Text(trailing, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Convenience overload for plain strings. */
@Composable
fun MediaRow(
    title: String,
    subtitle: String?,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    art: File? = null,
    showArt: Boolean = true,
    circleArt: Boolean = false,
    artSize: Dp = 56.dp,
    leading: (@Composable () -> Unit)? = null,
    trailing: String? = null,
    artKey: Any? = null,
) = MediaRow(
    AnnotatedString(title), subtitle?.let(::AnnotatedString), index, count, onClick, modifier,
    art, showArt, circleArt, artSize, leading, trailing, artKey = artKey,
)
