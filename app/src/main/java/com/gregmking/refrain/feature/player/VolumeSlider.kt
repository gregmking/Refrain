package com.gregmking.refrain.feature.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gregmking.refrain.R
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.ui.AppIcons
import kotlin.math.roundToInt

/**
 * The phone's media volume, the same one the volume keys change, and it follows them while
 * shown, muted or not and whichever device is playing. A light tick per volume step while
 * dragging, like the seek bar. [onTouch] reports a finger on it, from landing to
 * lifting, unless the volume is fixed and there's nothing to drag.
 */
@Composable
fun VolumeSlider(modifier: Modifier = Modifier, onTouch: (Boolean) -> Unit = {}) {
    val context = LocalContext.current
    val audio = remember(context) { context.getSystemService(AudioManager::class.java) }
    val min = remember(audio) { audio.getStreamMinVolume(AudioManager.STREAM_MUSIC) }
    val max = remember(audio) { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }
    fun read() = if (audio.isStreamMute(AudioManager.STREAM_MUSIC)) min else audio.getStreamVolume(AudioManager.STREAM_MUSIC)
    var volume by remember(audio) { mutableIntStateOf(read()) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    // While a finger is on the slider it leads: the system's reports of its own earlier steps
    // arrive late, and would pull it back. It catches up when the finger lifts.
    fun sync() { if (dragging == null) volume = read() }
    DisposableEffect(context, audio) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = sync()
        }
        val changes = IntentFilter().apply {
            addAction(VOLUME_CHANGED)
            addAction(MUTE_CHANGED)
            addAction(DEVICES_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, changes, ContextCompat.RECEIVER_NOT_EXPORTED)
        // Each output device keeps its own volume.
        val devices = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = sync()
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = sync()
        }
        audio.registerAudioDeviceCallback(devices, Handler(Looper.getMainLooper()))
        onDispose {
            context.unregisterReceiver(receiver)
            audio.unregisterAudioDeviceCallback(devices)
        }
    }
    LifecycleResumeEffect(audio) {
        sync()
        onPauseOrDispose { }
    }
    if (max <= min) return

    val haptics = rememberHaptics()
    val touch by rememberUpdatedState(onTouch)
    // Some devices play at one fixed volume, which nothing here can change.
    val fixed = remember(audio) { audio.isVolumeFixed }
    // Critically damped so pressing hardware Volume Down to mute never bounces off zero.
    val animatedVolume by animateFloatAsState(volume.toFloat(), Motion.fade(), label = "volume")
    val volumeIcon = when {
        volume <= min -> AppIcons.VolumeOff
        (volume - min).toFloat() / (max - min) >= 0.5f -> AppIcons.VolumeUp
        else -> AppIcons.VolumeDown
    }
    val pop = Motion.component<Float>()
    val fade = Motion.fade<Float>()
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        AnimatedContent(
            targetState = volumeIcon,
            transitionSpec = {
                (fadeIn(fade) + scaleIn(pop, initialScale = 0.7f)) togetherWith (fadeOut(fade) + scaleOut(pop, targetScale = 0.7f))
            },
            label = "volume-icon",
        ) { icon ->
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
        val label = stringResource(R.string.volume)
        // Kept in step with the volume here; the slider reports drags through onValueChange.
        val state = remember(min, max) { SliderState(trackRange = min.toFloat()..max.toFloat()) }
        state.value = (dragging ?: animatedVolume).coerceIn(min.toFloat(), max.toFloat())
        Slider(
            state = state,
            onValueChange = { value ->
                dragging = value
                val step = value.roundToInt()
                if (step != volume) {
                    haptics.scrubTick()
                    volume = step
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0)
                }
            },
            onValueChangeFinished = {
                dragging = null
                // What the system settled on, which can be less than was asked for.
                volume = read()
                haptics.release()
            },
            enabled = !fixed,
            modifier = Modifier.weight(1f).reportTouch { touch(it && !fixed) }.semantics { contentDescription = label },
        )
    }
}

/** The system's (long-standing, unlisted) broadcast for stream volume changes. */
private const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
/** Likewise for muting, and for a stream moving to another output device. */
private const val MUTE_CHANGED = "android.media.STREAM_MUTE_CHANGED_ACTION"
private const val DEVICES_CHANGED = "android.media.STREAM_DEVICES_CHANGED_ACTION"
