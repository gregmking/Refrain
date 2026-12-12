package com.gregmking.tune.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.gregmking.tune.core.ui.AppIcons

/** Settings (mockup: Settings). M0: frame only; groups arrive in M1/M2. */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 12.dp),
    ) {
        IconButton(onClick = onBack) {
            Icon(painterResource(AppIcons.ArrowBack), contentDescription = "Back")
        }
        Text(
            "Settings",
            style = MaterialTheme.typography.headlineLarge,
            modifier = Modifier.padding(start = 12.dp, top = 16.dp, bottom = 8.dp),
        )
    }
}
