package com.gregmking.refrain.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gregmking.refrain.R
import com.gregmking.refrain.core.design.listItem
import java.io.File

/**
 * One row of an M3 Expressive segmented list: artwork, title, optional subtitle and trailing text such as a duration.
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
    /** After the trailing text, such as a drag handle. */
    action: (@Composable () -> Unit)? = null,
    /** A long press: the actions sheet, where the row has one. */
    onLongClick: (() -> Unit)? = null,
    /** The song in the player: accent title and, over the artwork, the now-playing bars. */
    current: Boolean = false,
    /** With [current]: the bars move while it plays and rest while paused. */
    playing: Boolean = false,
    /** Liked songs show a small filled heart beside the trailing slot. */
    liked: Boolean = false,
    /** Overrides the default segmented corner shape (e.g. morphing a dragged row into a full card). */
    shape: Shape = segmentShape(index, count),
) {
    val nowPlayingLabel = stringResource(if (playing) R.string.now_playing else R.string.now_playing_paused)
    val likedLabel = stringResource(R.string.liked)
    val rowState = listOfNotNull(
        nowPlayingLabel.takeIf { current },
        likedLabel.takeIf { liked },
    ).joinToString(", ")
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.listItem,
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = SegmentGap),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                    onLongClickLabel = onLongClick?.let { stringResource(R.string.more_options) },
                )
                // On the clickable node, which is the one TalkBack lands on and reads.
                .then(if (rowState.isNotEmpty()) Modifier.semantics { stateDescription = rowState } else Modifier)
                .heightIn(min = if (showArt) artSize + 16.dp else 56.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (showArt) 16.dp else 12.dp),
        ) {
            leading?.invoke()
            if (showArt) {
                val shape = if (circleArt) CircleShape else RoundedCornerShape(if (artSize < 52.dp) 10.dp else 12.dp)
                Box(contentAlignment = Alignment.Center) {
                    CoverArt(art, shape, artSize)
                    if (current) {
                        Box(Modifier.size(artSize).clip(shape).background(Color.Black.copy(alpha = 0.45f)))
                        NowPlayingBars(playing, Color.White, size = artSize * 0.4f)
                    }
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (current) MaterialTheme.colorScheme.primary else titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
            if (liked) {
                Icon(
                    painterResource(AppIcons.FavoriteFilled),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
            }
            if (trailing != null) {
                Text(trailing, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            action?.invoke()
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
    onLongClick: (() -> Unit)? = null,
    current: Boolean = false,
    playing: Boolean = false,
    liked: Boolean = false,
) = MediaRow(
    AnnotatedString(title), subtitle?.let(::AnnotatedString), index, count, onClick, modifier,
    art, showArt, circleArt, artSize, leading, trailing, onLongClick = onLongClick, current = current, playing = playing, liked = liked,
)
