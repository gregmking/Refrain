package com.gregmking.refrain.feature.onboarding

import com.gregmking.refrain.core.motion.rememberResponsiveFling
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.feature.settings.FolderRow
import com.gregmking.refrain.library.scan.ScanState
import java.text.NumberFormat

private enum class Step { Welcome, Folders, Scanning }

/**
 * First run (mockups: Onboarding → Folders → Scanning). Ends when the chosen folders have been
 * indexed; artwork keeps loading in the background after that.
 */
@Composable
fun OnboardingFlow(granted: Boolean, vm: OnboardingViewModel = hiltViewModel()) {
    val setupStarted by vm.setupStarted.collectAsStateWithLifecycle()
    val step = when {
        !granted -> Step.Welcome
        !setupStarted -> Step.Folders
        else -> Step.Scanning
    }
    val spec = Motion.surface<androidx.compose.ui.unit.IntOffset>()
    val fade = Motion.fade<Float>()
    AnimatedContent(
        targetState = step,
        transitionSpec = {
            (slideInHorizontally(spec) { it / 3 } + fadeIn(fade)) togetherWith (slideOutHorizontally(spec) { -it / 3 } + fadeOut(fade))
        },
        label = "onboarding",
    ) { s ->
        when (s) {
            Step.Welcome -> WelcomeStep(onPermissionResult = vm::permissionChanged)
            Step.Folders -> FoldersStep(vm)
            Step.Scanning -> ScanningStep(vm)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WelcomeStep(onPermissionResult: () -> Unit) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    var denied by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) haptics.confirm() else denied = true
        onPermissionResult()
    }
    // After two refusals Android stops showing the dialog; then the button opens app settings.
    val blocked = denied && (context as? Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.READ_MEDIA_AUDIO) == false

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 28.dp)) {
        WelcomeArt(Modifier.fillMaxWidth().weight(1f))
        Text(
            "Your music,\nright here.",
            style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp),
        )
        Text(
            if (blocked) "To find your songs, Refrain needs access to music and audio. Turn it on in Refrain's app settings."
            else "Plays the songs already on your phone. No accounts, no streaming, no ads.",
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 26.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 16.dp, bottom = 40.dp),
        )
        Button(
            onClick = {
                haptics.press()
                if (blocked) {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                } else {
                    launcher.launch(Manifest.permission.READ_MEDIA_AUDIO)
                }
            },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) { Text(if (blocked) "Open settings" else "Get started", style = MaterialTheme.typography.titleMedium) }
        Text(
            "Next, Android will ask to let Refrain read music and audio.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 16.dp),
        )
    }
}

/** Expressive shapes around a slowly turning cookie with a music note (mockup: Onboarding). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WelcomeArt(modifier: Modifier) {
    val spin by rememberInfiniteTransition(label = "spin").animateFloat(
        0f, 360f, infiniteRepeatable(tween(40_000, easing = LinearEasing), RepeatMode.Restart), label = "spin",
    )
    val c = MaterialTheme.colorScheme
    Box(modifier) {
        Box(Modifier.align(Alignment.Center).offset(y = 20.dp).size(260.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxSize().rotate(spin).background(c.primaryContainer, MaterialShapes.Cookie12Sided.toShape()))
            Icon(painterResource(AppIcons.MusicNoteFilled), contentDescription = null, tint = c.onPrimaryContainer, modifier = Modifier.size(96.dp))
        }
        Box(Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = 40.dp).size(92.dp).background(c.tertiaryContainer, MaterialShapes.Flower.toShape()))
        Box(Modifier.align(Alignment.BottomStart).offset(x = (-6).dp, y = (-8).dp).rotate(-24f).size(104.dp, 52.dp).background(c.secondaryContainer, CircleShape))
        Box(Modifier.align(Alignment.TopStart).offset(x = 12.dp, y = 64.dp).rotate(18f).size(40.dp).background(c.primary, RoundedCornerShape(12.dp)))
    }
}

private val numbers = NumberFormat.getIntegerInstance()

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FoldersStep(vm: OnboardingViewModel) {
    val folders by vm.folders.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    val list = folders.orEmpty()
    val selected = list.filter { it.enabled }.sumOf { it.audioCount }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        LazyColumn(Modifier.weight(1f), flingBehavior = rememberResponsiveFling(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 24.dp, bottom = 16.dp)) {
            item {
                Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 16.dp)) {
                    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(56.dp)) {
                        Box(contentAlignment = Alignment.Center) { Icon(painterResource(AppIcons.FolderOpen), contentDescription = null, modifier = Modifier.size(30.dp)) }
                    }
                    Text("Choose your music folders", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 16.dp))
                    Text(
                        when {
                            folders == null -> "Looking for music on this phone…"
                            list.isEmpty() -> "There's no music on this phone yet. Copy some into the Music folder and it will show up here."
                            else -> "We found audio in ${list.size} ${if (list.size == 1) "folder" else "folders"}. Turn on the ones to include. New files in them show up on their own."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }
            if (folders == null) item { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { LoadingIndicator() } }
            itemsIndexed(list, key = { _, f -> f.path }) { i, f -> FolderRow(f, i, list.size) { vm.setFolderEnabled(f.path, it) } }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)) { append(numbers.format(selected)) }
                    append(if (selected == 1) " song selected" else " songs selected")
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = { haptics.press(); vm.continueWithFolders() },
                enabled = selected > 0,
                shapes = ButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 28.dp),
                modifier = Modifier.heightIn(min = 56.dp),
            ) { Text("Continue", style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ScanningStep(vm: OnboardingViewModel) {
    val scan by vm.scan.collectAsStateWithLifecycle()
    val reading = scan as? ScanState.ReadingTags
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(136.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            LoadingIndicator(Modifier.size(96.dp), color = MaterialTheme.colorScheme.primary)
        }
        Text("Building your library", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 40.dp))
        Text(
            if (reading != null) "${numbers.format(reading.done)} of ${numbers.format(reading.total)} songs" else "Finding your songs…",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
        val progress = if (reading != null && reading.total > 0) reading.done.toFloat() / reading.total else 0f
        LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.padding(top = 28.dp).fillMaxWidth(0.8f))
        Spacer(Modifier.weight(1.4f))
        Text(
            "Your library opens as soon as your songs are read. Album art keeps loading in the background.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 24.dp),
        )
    }
}
