package com.gregmking.tune.core.motion

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SharedTransitionScope.OverlayClip
import androidx.compose.animation.SharedTransitionScope.ResizeMode
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.navigation3.ui.LocalNavAnimatedContentScope

/**
 * Shared-element plumbing (02 §3: artwork container-transforms into the detail header, mini
 * player grows into Now Playing, the search pill becomes the search bar). The app frame sets
 * [LocalSharedTransitionScope]; pages inside the nav display use its animated scope by default.
 */
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/** Keys, so both ends of every transition name the same thing. */
object SharedKeys {
    fun albumArt(id: Long) = "album-art-$id"
    fun artistArt(id: Long) = "artist-art-$id"
    const val SEARCH_BAR = "search-bar"
    const val PLAYER = "player-container"
    const val PLAYER_ART = "player-art"
}

private val springBounds: BoundsTransform @Composable get() {
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.geometry.Rect>()
    return BoundsTransform { _, _ -> spec }
}

/** The same image on both pages: it flies between them. [key] null means no transition. */
@Composable
fun Modifier.sharedElement(key: Any?, scope: AnimatedVisibilityScope? = null): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    if (key == null) return this
    val visibility = scope ?: LocalNavAnimatedContentScope.current
    val bounds = springBounds
    return with(shared) {
        this@sharedElement.sharedElement(
            rememberSharedContentState(key),
            visibility,
            boundsTransform = bounds,
        )
    }
}

/** A container that morphs into a different one (contents cross-fade). */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedContainer(
    key: Any,
    shape: Shape,
    scope: AnimatedVisibilityScope? = null,
    scaleContent: Boolean = false,
): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val visibility = scope ?: LocalNavAnimatedContentScope.current
    val bounds = springBounds
    return with(shared) {
        this@sharedContainer.sharedBounds(
            rememberSharedContentState(key),
            visibility,
            boundsTransform = bounds,
            resizeMode = if (scaleContent) {
                ResizeMode.scaleToBounds(androidx.compose.ui.layout.ContentScale.FillWidth, androidx.compose.ui.Alignment.TopCenter)
            } else ResizeMode.RemeasureToBounds,
            clipInOverlayDuringTransition = OverlayClip(shape),
        )
    }
}
