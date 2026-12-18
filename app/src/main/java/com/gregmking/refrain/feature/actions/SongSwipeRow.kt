package com.gregmking.refrain.feature.actions

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import com.gregmking.refrain.R
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.LocalLikedIds
import com.gregmking.refrain.core.ui.MagneticStackState
import com.gregmking.refrain.core.ui.MagneticSwipeRow
import com.gregmking.refrain.core.ui.SwipeAction
import com.gregmking.refrain.core.ui.rememberStackRowShape

/** Carries out an action on a song, album or artist, as the actions sheet does. Provided by the app shell. */
val LocalRunMediaAction = staticCompositionLocalOf<(ActionTarget, MediaAction) -> Unit> { { _, _ -> } }

/**
 * A song row in a list, with the swipes every song list shares: toward the end (right) likes or
 * unlikes it, toward the start (left) adds it to the queue. Both spring back once done, with the
 * queue's magnetic feel; TalkBack gets them as actions. [content] draws the row in the shape it
 * should take, which rounds while it's pulled free of its neighbours.
 */
@Composable
fun SongSwipeRow(
    song: ActionTarget.Song,
    stack: MagneticStackState,
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    content: @Composable (shape: Shape) -> Unit,
) {
    val run = LocalRunMediaAction.current
    val liked = song.id in LocalLikedIds.current
    val shape = rememberStackRowShape(stack, index, count)
    val colors = MaterialTheme.colorScheme
    val like = SwipeAction(
        // What it will become: filling the heart, or emptying it.
        icon = if (liked) AppIcons.Favorite else AppIcons.FavoriteFilled,
        containerColor = colors.tertiaryContainer,
        contentColor = colors.onTertiaryContainer,
        removes = false,
        onSwipe = { run(song, MediaAction.ToggleLike) },
    )
    val queue = SwipeAction(
        icon = AppIcons.AddToQueue,
        containerColor = colors.secondaryContainer,
        contentColor = colors.onSecondaryContainer,
        removes = false,
        onSwipe = { run(song, MediaAction.AddToQueue) },
    )
    val likeLabel = stringResource(if (liked) R.string.unlike else R.string.like)
    val queueLabel = stringResource(R.string.add_to_queue)
    MagneticSwipeRow(
        stack = stack,
        index = index,
        shape = shape,
        startAction = like,
        endAction = queue,
        modifier = modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction(likeLabel) { like.onSwipe(); true },
                CustomAccessibilityAction(queueLabel) { queue.onSwipe(); true },
            )
        },
    ) {
        content(shape)
    }
}
