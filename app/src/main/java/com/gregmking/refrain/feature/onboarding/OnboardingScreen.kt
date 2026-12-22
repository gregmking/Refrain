package com.gregmking.refrain.feature.onboarding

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.R
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.formatNumber
import com.gregmking.refrain.feature.settings.FolderRow
import com.gregmking.refrain.library.scan.ScanState

private enum class Step { Welcome, Folders, Scanning }

/**
 * First run. Ends when the chosen folders have been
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

    // Scrolls when the screen is short (landscape, large text), so Get started is always reachable.
    // At least screen height, so on a normal screen the art still takes up all the spare room
    // (a weighted child in an unbounded column shares out the minimum height).
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val screen = maxHeight
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .heightIn(min = screen)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 28.dp),
    ) {
        // Too short for the art (landscape on a phone): the words and button come first.
        if (screen >= MIN_HEIGHT_FOR_ART) WelcomeArt(Modifier.fillMaxWidth().weight(1f)) else Spacer(Modifier.height(24.dp))
        Text(
            stringResource(R.string.welcome_title),
            style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp),
        )
        Text(
            stringResource(if (blocked) R.string.welcome_blocked else R.string.welcome_body),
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
        ) { Text(stringResource(if (blocked) R.string.open_settings else R.string.get_started), style = MaterialTheme.typography.titleMedium) }
        Text(
            stringResource(R.string.welcome_permission_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 16.dp),
        )
    }
    }
}

/** Expressive shapes around a slowly turning cookie with a music note. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WelcomeArt(modifier: Modifier) {
    // Read while drawing (graphicsLayer), so the turning redraws the cookie without recomposing.
    val spin = rememberInfiniteTransition(label = "spin").animateFloat(
        0f, 360f, infiniteRepeatable(tween(40_000, easing = LinearEasing), RepeatMode.Restart), label = "spin",
    )
    val c = MaterialTheme.colorScheme
    Box(modifier) {
        Box(Modifier.align(Alignment.Center).offset(y = 20.dp).size(260.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = spin.value }.background(c.primaryContainer, MaterialShapes.Cookie12Sided.toShape()))
            Icon(painterResource(AppIcons.MusicNoteFilled), contentDescription = null, tint = c.onPrimaryContainer, modifier = Modifier.size(96.dp))
        }
        Box(Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = 40.dp).size(92.dp).background(c.tertiaryContainer, MaterialShapes.Flower.toShape()))
        Box(Modifier.align(Alignment.BottomStart).offset(x = (-6).dp, y = (-8).dp).rotate(-24f).size(104.dp, 52.dp).background(c.secondaryContainer, CircleShape))
        Box(Modifier.align(Alignment.TopStart).offset(x = 12.dp, y = 64.dp).rotate(18f).size(40.dp).background(c.primary, RoundedCornerShape(12.dp)))
    }
}

/** "1,204 songs selected", with the number in the stronger color. */
@Composable
private fun selectedText(selected: Int): AnnotatedString {
    val number = formatNumber(selected)
    val text = pluralStringResource(R.plurals.songs_selected, selected, number)
    val strong = SpanStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
    return buildAnnotatedString {
        append(text)
        val at = text.indexOf(number)
        if (at >= 0) addStyle(strong, at, at + number.length)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FoldersStep(vm: OnboardingViewModel) {
    val folders by vm.folders.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    val list = folders.orEmpty()
    val selected = list.filter { it.enabled }.sumOf { it.audioCount }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 24.dp, bottom = 16.dp)) {
            item {
                Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 16.dp)) {
                    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(56.dp)) {
                        Box(contentAlignment = Alignment.Center) { Icon(painterResource(AppIcons.FolderOpen), contentDescription = null, modifier = Modifier.size(30.dp)) }
                    }
                    Text(stringResource(R.string.choose_folders), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 16.dp))
                    Text(
                        when {
                            folders == null -> stringResource(R.string.looking_for_music)
                            list.isEmpty() -> stringResource(R.string.no_music_on_phone)
                            else -> pluralStringResource(R.plurals.folders_found, list.size, formatNumber(list.size))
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
                selectedText(selected),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = { haptics.press(); vm.continueWithFolders() },
                enabled = selected > 0,
                shapes = ButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 28.dp),
                modifier = Modifier.heightIn(min = 56.dp),
            ) { Text(stringResource(R.string.continue_), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ScanningStep(vm: OnboardingViewModel) {
    val scan by vm.scan.collectAsStateWithLifecycle()
    val failed by vm.setupFailed.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    val reading = scan as? ScanState.ReadingTags
    val showFailure = failed && scan == ScanState.Idle
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screen = maxHeight
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = screen)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            if (showFailure) {
                Box(Modifier.size(136.dp).background(MaterialTheme.colorScheme.errorContainer, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(
                        painterResource(AppIcons.Sync),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(64.dp),
                    )
                }
                Text(stringResource(R.string.scan_failed_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 32.dp))
                Text(
                    stringResource(R.string.scan_failed_body),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Button(
                    onClick = { haptics.press(); vm.retrySetupScan() },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.padding(top = 24.dp).fillMaxWidth().heightIn(min = 56.dp),
                ) { Text(stringResource(R.string.try_again), style = MaterialTheme.typography.titleMedium) }
                TextButton(
                    onClick = { haptics.press(); vm.backToFolders() },
                    modifier = Modifier.padding(top = 8.dp, bottom = 16.dp).heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.back), style = MaterialTheme.typography.titleMedium) }
                Spacer(Modifier.weight(1.4f))
            } else {
                Box(Modifier.size(136.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                    LoadingIndicator(Modifier.size(96.dp), color = MaterialTheme.colorScheme.primary)
                }
                Text(stringResource(R.string.building_library), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 40.dp))
                Text(
                    if (reading != null) stringResource(R.string.songs_read_progress, formatNumber(reading.done), formatNumber(reading.total)) else stringResource(R.string.finding_songs),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                val progress = if (reading != null && reading.total > 0) reading.done.toFloat() / reading.total else 0f
                LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.padding(top = 28.dp).fillMaxWidth(0.8f))
                Spacer(Modifier.weight(1.4f))
                Text(
                    stringResource(R.string.building_library_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 24.dp),
                )
            }
        }
    }
}

private val MIN_HEIGHT_FOR_ART = 560.dp
