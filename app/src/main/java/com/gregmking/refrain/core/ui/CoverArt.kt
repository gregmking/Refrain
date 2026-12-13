package com.gregmking.refrain.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import java.io.File

/** Album or artist artwork from the local art cache, with a tonal placeholder when there's none. */
@Composable
fun CoverArt(
    file: File?,
    shape: Shape,
    size: Dp,
    modifier: Modifier = Modifier,
    /** Behind the image while it loads. Now Playing passes none: when the page is scaled the cover's
     *  edge falls between pixels, and a light backdrop would show along it as a hairline. */
    backdrop: Color = MaterialTheme.colorScheme.secondaryContainer,
) {
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(if (file == null) MaterialTheme.colorScheme.secondaryContainer else backdrop),
        contentAlignment = Alignment.Center,
    ) {
        if (file == null) {
            Icon(
                painterResource(AppIcons.MusicNote),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(size * 0.4f),
            )
        } else {
            AsyncImage(
                model = file,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
