package com.gregmking.refrain.feature.detail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gregmking.refrain.R
import com.gregmking.refrain.core.motion.rememberResponsiveFling
import com.gregmking.refrain.core.ui.AppIcons

/** Back button over a scrolling page; bottom padding clears the nav bar (and the mini player). */
@Composable
fun DetailScaffold(onBack: () -> Unit, contentPadding: PaddingValues, content: LazyListScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.padding(start = 12.dp, top = 4.dp)) {
            Icon(painterResource(AppIcons.ArrowBack), contentDescription = stringResource(R.string.back))
        }
        LazyColumn(
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 24.dp),
            flingBehavior = rememberResponsiveFling(),
            modifier = Modifier.fillMaxSize(),
            content = content,
        )
    }
}
