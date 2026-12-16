package com.gregmking.refrain.feature.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.R
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.ui.AppIcons

/** The heart beside Now Playing's title: likes the song, which puts it in Liked songs. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LikeButton(songId: Long?, tint: Color, modifier: Modifier = Modifier) {
    val vm: PlayerViewModel = hiltViewModel()
    val likedIds by vm.likedIds.collectAsStateWithLifecycle()
    val liked = songId != null && songId in likedIds
    val haptics = rememberHaptics()
    val stateText = stringResource(if (liked) R.string.liked else R.string.not_liked)
    val iconColor by animateColorAsState(
        if (liked) MaterialTheme.colorScheme.primary else tint,
        Motion.fade(),
        label = "like-tint",
    )
    val pop = Motion.component<Float>()
    val fade = Motion.fade<Float>()
    IconButton(
        onClick = {
            if (songId != null) {
                val nowLiked = !liked
                if (nowLiked) haptics.like() else haptics.toggle(false)
                vm.setLiked(songId, nowLiked)
            }
        },
        enabled = songId != null,
        shapes = IconButtonDefaults.shapes(),
        modifier = modifier.semantics {
            toggleableState = ToggleableState(liked)
            stateDescription = stateText
        },
    ) {
        // A quick pop when it fills; no flourish when it empties.
        AnimatedContent(
            targetState = liked,
            transitionSpec = {
                if (targetState) scaleIn(pop, initialScale = 0.6f) togetherWith fadeOut(fade)
                else fadeIn(fade) togetherWith fadeOut(fade)
            },
            label = "like",
        ) { on ->
            Icon(
                painterResource(if (on) AppIcons.FavoriteFilled else AppIcons.Favorite),
                contentDescription = stringResource(R.string.like),
                tint = iconColor,
            )
        }
    }
}
