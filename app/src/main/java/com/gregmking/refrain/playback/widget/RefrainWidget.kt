package com.gregmking.refrain.playback.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.edit
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.gregmking.refrain.MainActivity
import com.gregmking.refrain.R
import com.gregmking.refrain.playback.Commands
import com.gregmking.refrain.playback.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Snapshot rendered by [RefrainWidget], kept in SharedPreferences so reboots still show the last song. */
data class WidgetState(
    val title: String?,
    val artist: String?,
    val album: String? = null,
    val artPath: String?,
    val playing: Boolean,
    val liked: Boolean,
    val canLike: Boolean,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
)

/**
 * Responsive Material 3 Expressive home-screen widget with 5 size tiers (2×2 square, 4×1 strip,
 * 4×2 standard card, 5×2 wide card, and 3×3/4×3/4×4 showcase). Adopts Refrain's album-art dynamic
 * palette and ambient blurred backdrop when artwork is available, falling back to Material You
 * wallpaper colors when idle or without art.
 *
 * Playback buttons bind briefly via Media3's [MediaController], so tapping Play after a reboot
 * resumes playback cleanly without background-service start restrictions.
 */
class RefrainWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val pending = goAsync()
        val appContext = context.applicationContext
        val ids = appWidgetIds.copyOf()
        widgetScope.launch {
            try {
                val state = lastState ?: readState(appContext)
                val views = buildViews(appContext, state)
                for (id in ids) manager.updateAppWidget(id, views)
            } catch (e: Exception) {
                Log.w(TAG, "Widget update failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "RefrainWidget"
        private const val PREFS = "refrain_widget"
        private const val KEY_TITLE = "title"
        private const val KEY_ARTIST = "artist"
        private const val KEY_ALBUM = "album"
        private const val KEY_ART_PATH = "art_path"
        private const val KEY_LIKED = "liked"
        private const val KEY_CAN_LIKE = "can_like"
        private const val KEY_SHUFFLE = "shuffle"
        private const val KEY_REPEAT = "repeat"
        private const val KEY_PREVIEW_AT = "preview_at"

        /** Android allows a widget preview only a few times an hour; a recent song is enough. */
        private const val PREVIEW_EVERY_MS = 6 * 60 * 60 * 1000L

        internal const val ACTION_PLAY_PAUSE = "com.gregmking.refrain.widget.PLAY_PAUSE"
        internal const val ACTION_NEXT = "com.gregmking.refrain.widget.NEXT"
        internal const val ACTION_PREVIOUS = "com.gregmking.refrain.widget.PREVIOUS"
        internal const val ACTION_TOGGLE_LIKE = "com.gregmking.refrain.widget.TOGGLE_LIKE"
        internal const val ACTION_TOGGLE_SHUFFLE = "com.gregmking.refrain.widget.TOGGLE_SHUFFLE"
        internal const val ACTION_CYCLE_REPEAT = "com.gregmking.refrain.widget.CYCLE_REPEAT"

        internal fun commandForAction(action: String): String? = when (action) {
            ACTION_PLAY_PAUSE -> Commands.TOGGLE_PLAY_PAUSE
            ACTION_NEXT -> Commands.SKIP_NEXT
            ACTION_PREVIOUS -> Commands.SKIP_PREVIOUS
            ACTION_TOGGLE_LIKE -> Commands.TOGGLE_LIKE
            ACTION_TOGGLE_SHUFFLE -> Commands.TOGGLE_SHUFFLE
            ACTION_CYCLE_REPEAT -> Commands.CYCLE_REPEAT
            else -> null
        }

        internal val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Live state in this process so onUpdate (theme change, new pin) keeps playing = true. */
        @Volatile
        private var lastState: WidgetState? = null

        /** Saves [state], refreshes any pinned widgets, and now and then the widget picker's preview. */
        fun updateAll(context: Context, state: WidgetState) {
            lastState = state
            try {
                saveState(context, state)
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, RefrainWidget::class.java))
                if (ids.isNotEmpty()) {
                    val views = buildViews(context, state)
                    for (id in ids) manager.updateAppWidget(id, views)
                }
                updatePreview(context, state)
            } catch (e: Exception) {
                Log.w(TAG, "Widget update failed", e)
            }
        }

        /** Flips the live widget state to paused without wiping persisted song metadata on idle shutdown. */
        fun markStopped(context: Context) {
            val current = lastState ?: return
            if (!current.playing) return
            updateAll(context, current.copy(playing = false))
        }

        /** Sets the widget picker's preview, off the main thread (at app start). */
        fun refreshPreview(context: Context) {
            val appContext = context.applicationContext
            widgetScope.launch {
                try {
                    updatePreview(appContext, readState(appContext))
                } catch (e: Exception) {
                    Log.w(TAG, "Widget preview failed", e)
                }
            }
        }

        /**
         * Android 15+ shows a generated preview in the widget picker: the real widget, here with the
         * song last played (or its "nothing playing" look), instead of a static layout. At most every
         * [PREVIEW_EVERY_MS], since Android limits how often it may be set.
         */
        private fun updatePreview(context: Context, state: WidgetState) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            if (now - prefs.getLong(KEY_PREVIEW_AT, 0L) in 0 until PREVIEW_EVERY_MS) return
            val look = state.artPath?.let { WidgetLooks.load(it, isNightMode(context)) }
            // The picker shows the widget at its default size (4×2): the standard layout.
            val views = bindLayout(context, WidgetTier.Standard, state.copy(playing = false), look)
            val set = AppWidgetManager.getInstance(context).setWidgetPreview(
                ComponentName(context, RefrainWidget::class.java),
                AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN,
                views,
            )
            if (set) prefs.edit { putLong(KEY_PREVIEW_AT, now) }
        }

        private fun saveState(context: Context, state: WidgetState) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
                putString(KEY_TITLE, state.title)
                putString(KEY_ARTIST, state.artist)
                putString(KEY_ALBUM, state.album)
                putString(KEY_ART_PATH, state.artPath)
                putBoolean(KEY_LIKED, state.liked)
                putBoolean(KEY_CAN_LIKE, state.canLike)
                putBoolean(KEY_SHUFFLE, state.shuffle)
                putInt(KEY_REPEAT, state.repeatMode)
            }
        }

        private fun readState(context: Context): WidgetState {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return WidgetState(
                title = prefs.getString(KEY_TITLE, null),
                artist = prefs.getString(KEY_ARTIST, null),
                album = prefs.getString(KEY_ALBUM, null),
                artPath = prefs.getString(KEY_ART_PATH, null),
                playing = false,
                liked = prefs.getBoolean(KEY_LIKED, false),
                canLike = prefs.getBoolean(KEY_CAN_LIKE, false),
                shuffle = prefs.getBoolean(KEY_SHUFFLE, false),
                repeatMode = prefs.getInt(KEY_REPEAT, Player.REPEAT_MODE_OFF),
            )
        }

        private fun isNightMode(context: Context): Boolean =
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

        private fun buildViews(context: Context, state: WidgetState): RemoteViews {
            val dark = isNightMode(context)
            val look = state.artPath?.let { WidgetLooks.load(it, dark) }
            return RemoteViews(
                mapOf(
                    SizeF(WidgetTier.Compact.minWidthDp, WidgetTier.Compact.minHeightDp) to bindLayout(context, WidgetTier.Compact, state, look),
                    SizeF(WidgetTier.Square.minWidthDp, WidgetTier.Square.minHeightDp) to bindLayout(context, WidgetTier.Square, state, look),
                    SizeF(WidgetTier.Standard.minWidthDp, WidgetTier.Standard.minHeightDp) to bindLayout(context, WidgetTier.Standard, state, look),
                    SizeF(WidgetTier.Wide.minWidthDp, WidgetTier.Wide.minHeightDp) to bindLayout(context, WidgetTier.Wide, state, look),
                    SizeF(WidgetTier.Tall.minWidthDp, WidgetTier.Tall.minHeightDp) to bindLayout(context, WidgetTier.Tall, state, look),
                ),
            )
        }

        private fun bindLayout(
            context: Context,
            tier: WidgetTier,
            state: WidgetState,
            look: WidgetLook?,
        ): RemoteViews {
            val layoutId = when (tier) {
                WidgetTier.Compact -> R.layout.widget_compact
                WidgetTier.Square -> R.layout.widget_square
                WidgetTier.Standard -> R.layout.widget_standard
                WidgetTier.Wide -> R.layout.widget_wide
                WidgetTier.Tall -> R.layout.widget_tall
            }
            return RemoteViews(context.packageName, layoutId).apply {
                val hasSong = !state.title.isNullOrBlank()
                val title = state.title?.takeIf { it.isNotBlank() } ?: context.getString(R.string.widget_empty_title)
                val subtitle = if (hasSong) state.artist?.takeIf { it.isNotBlank() } else context.getString(R.string.widget_empty_subtitle)
                setTextViewText(R.id.widget_title, title)
                if (subtitle != null) {
                    setTextViewText(R.id.widget_subtitle, subtitle)
                    setViewVisibility(R.id.widget_subtitle, View.VISIBLE)
                } else {
                    setViewVisibility(R.id.widget_subtitle, View.GONE)
                }

                val palette = look?.palette
                val isSquare = tier == WidgetTier.Square

                if (look != null) {
                    val art = when (tier) {
                        WidgetTier.Compact -> look.compactArt
                        WidgetTier.Standard, WidgetTier.Wide -> look.mediumArt
                        WidgetTier.Square, WidgetTier.Tall -> look.largeArt
                    }
                    setImageViewBitmap(R.id.widget_art, art)
                    setViewVisibility(R.id.widget_art, View.VISIBLE)
                    setViewVisibility(R.id.widget_art_placeholder, View.GONE)
                    if (isSquare) {
                        setViewVisibility(R.id.widget_scrim, View.VISIBLE)
                    } else {
                        setImageViewBitmap(R.id.widget_backdrop, look.backdrop)
                        setViewVisibility(R.id.widget_backdrop, View.VISIBLE)
                        setViewVisibility(R.id.widget_art_border, View.VISIBLE)
                    }
                } else {
                    setViewVisibility(R.id.widget_art, View.GONE)
                    setViewVisibility(R.id.widget_art_placeholder, View.VISIBLE)
                    if (isSquare) {
                        setViewVisibility(R.id.widget_scrim, View.GONE)
                    } else {
                        setViewVisibility(R.id.widget_backdrop, View.GONE)
                        setViewVisibility(R.id.widget_art_border, View.GONE)
                    }
                }

                // Play/Pause morphs from pill (paused) to rounded square (playing), matching Now Playing.
                setInt(
                    R.id.widget_play_pause,
                    "setBackgroundResource",
                    if (state.playing) R.drawable.widget_play_playing_bg else R.drawable.widget_play_bg,
                )
                setImageViewResource(
                    R.id.widget_play_pause,
                    if (state.playing) R.drawable.ic_pause_fill else R.drawable.ic_play_arrow_fill,
                )
                setContentDescription(
                    R.id.widget_play_pause,
                    context.getString(if (state.playing) R.string.pause else R.string.play),
                )

                // Dynamic album-art tints, or explicit Material You fallback reset (so RemoteViews.reapply
                // never leaves the previous album's colors on an artless track).
                if (palette != null) {
                    if (isSquare) {
                        setTextColor(R.id.widget_title, palette.squareTitle)
                        setTextColor(R.id.widget_subtitle, palette.squareArtist)
                        setColorStateList(R.id.widget_play_pause, "setBackgroundTintList", ColorStateList.valueOf(palette.squarePlayBg))
                        setColorStateList(R.id.widget_play_pause, "setImageTintList", ColorStateList.valueOf(palette.squarePlayFg))
                    } else {
                        setTextColor(R.id.widget_title, palette.title)
                        setTextColor(R.id.widget_subtitle, palette.artist)
                        setColorStateList(R.id.widget_play_pause, "setBackgroundTintList", ColorStateList.valueOf(palette.playBg))
                        setColorStateList(R.id.widget_play_pause, "setImageTintList", ColorStateList.valueOf(palette.playFg))
                        setColorStateList(R.id.widget_next, "setBackgroundTintList", ColorStateList.valueOf(palette.skipBg))
                        setColorStateList(R.id.widget_next, "setImageTintList", ColorStateList.valueOf(palette.skipFg))
                    }
                } else {
                    setTextColor(R.id.widget_title, context.getColor(R.color.widget_title))
                    setTextColor(R.id.widget_subtitle, context.getColor(R.color.widget_subtitle))
                    setColorStateList(R.id.widget_play_pause, "setBackgroundTintList", R.color.widget_play_bg)
                    setColorStateList(R.id.widget_play_pause, "setImageTintList", R.color.widget_play_fg)
                    if (!isSquare) {
                        setColorStateList(R.id.widget_next, "setBackgroundTintList", R.color.widget_skip_bg)
                        setColorStateList(R.id.widget_next, "setImageTintList", R.color.widget_icon)
                    }
                }

                // Tapping any non-button area opens Now Playing (when a song is loaded) or the library.
                val openIntent = openAppIntent(context, openNowPlaying = state.title != null)
                setOnClickPendingIntent(android.R.id.background, openIntent)
                setOnClickPendingIntent(R.id.widget_play_pause, broadcastIntent(context, ACTION_PLAY_PAUSE, 1))
                if (!isSquare) {
                    setOnClickPendingIntent(R.id.widget_next, broadcastIntent(context, ACTION_NEXT, 2))
                }

                // Previous button on Standard, Wide, Tall.
                if (tier == WidgetTier.Standard || tier == WidgetTier.Wide || tier == WidgetTier.Tall) {
                    setOnClickPendingIntent(R.id.widget_previous, broadcastIntent(context, ACTION_PREVIOUS, 3))
                    if (palette != null) {
                        setColorStateList(R.id.widget_previous, "setBackgroundTintList", ColorStateList.valueOf(palette.skipBg))
                        setColorStateList(R.id.widget_previous, "setImageTintList", ColorStateList.valueOf(palette.skipFg))
                    } else {
                        setColorStateList(R.id.widget_previous, "setBackgroundTintList", R.color.widget_skip_bg)
                        setColorStateList(R.id.widget_previous, "setImageTintList", R.color.widget_icon)
                    }
                }

                // Like button on Square, Standard, Wide, Tall.
                if (tier != WidgetTier.Compact) {
                    if (state.canLike) {
                        setViewVisibility(R.id.widget_like, View.VISIBLE)
                        setImageViewResource(
                            R.id.widget_like,
                            if (state.liked) R.drawable.ic_favorite_filled else R.drawable.ic_favorite,
                        )
                        if (palette != null) {
                            if (isSquare) {
                                setColorStateList(R.id.widget_like, "setBackgroundTintList", ColorStateList.valueOf(palette.squareLikeBg))
                                setColorStateList(
                                    R.id.widget_like,
                                    "setImageTintList",
                                    ColorStateList.valueOf(if (state.liked) palette.squareLikedFg else palette.squareUnlikedFg),
                                )
                            } else {
                                setColorStateList(
                                    R.id.widget_like,
                                    "setImageTintList",
                                    ColorStateList.valueOf(if (state.liked) palette.likedFg else palette.unlikedFg),
                                )
                            }
                        } else {
                            if (isSquare) {
                                setColorStateList(R.id.widget_like, "setBackgroundTintList", R.color.widget_skip_bg)
                            }
                            setColorStateList(
                                R.id.widget_like,
                                "setImageTintList",
                                if (state.liked) R.color.widget_liked else R.color.widget_icon,
                            )
                        }
                        setContentDescription(
                            R.id.widget_like,
                            context.getString(if (state.liked) R.string.unlike else R.string.like),
                        )
                        setOnClickPendingIntent(R.id.widget_like, broadcastIntent(context, ACTION_TOGGLE_LIKE, 4))
                    } else {
                        setViewVisibility(R.id.widget_like, View.GONE)
                    }
                }

                // Album context + Shuffle + Repeat on Wide and Tall.
                if (tier == WidgetTier.Wide || tier == WidgetTier.Tall) {
                    val album = state.album?.takeIf { it.isNotBlank() && it != state.title }
                    if (album != null) {
                        setTextViewText(R.id.widget_album, album)
                        setViewVisibility(R.id.widget_album, View.VISIBLE)
                        setTextColor(R.id.widget_album, palette?.secondary ?: context.getColor(R.color.widget_secondary_text))
                    } else {
                        setViewVisibility(R.id.widget_album, View.GONE)
                    }

                    bindModeButton(
                        viewId = R.id.widget_shuffle,
                        iconRes = R.drawable.ic_shuffle,
                        active = state.shuffle,
                        description = context.getString(if (state.shuffle) R.string.shuffle_on else R.string.shuffle_off),
                        palette = palette,
                        intent = broadcastIntent(context, ACTION_TOGGLE_SHUFFLE, 5),
                    )
                    val repeatOn = state.repeatMode != Player.REPEAT_MODE_OFF
                    bindModeButton(
                        viewId = R.id.widget_repeat,
                        iconRes = if (state.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
                        active = repeatOn,
                        description = context.getString(
                            when (state.repeatMode) {
                                Player.REPEAT_MODE_ALL -> R.string.repeat_all
                                Player.REPEAT_MODE_ONE -> R.string.repeat_one
                                else -> R.string.repeat_off
                            },
                        ),
                        palette = palette,
                        intent = broadcastIntent(context, ACTION_CYCLE_REPEAT, 6),
                    )
                }
            }
        }

        private fun RemoteViews.bindModeButton(
            viewId: Int,
            iconRes: Int,
            active: Boolean,
            description: String,
            palette: WidgetPalette?,
            intent: PendingIntent,
        ) {
            setInt(viewId, "setBackgroundResource", if (active) R.drawable.widget_mode_on_bg else R.drawable.widget_mode_off_bg)
            setImageViewResource(viewId, iconRes)
            setContentDescription(viewId, description)
            setOnClickPendingIntent(viewId, intent)
            if (palette != null) {
                setColorStateList(
                    viewId,
                    "setBackgroundTintList",
                    // widget_mode_off_bg uses an @android:id/mask-only ripple: keep mask opaque so tap ripples show.
                    ColorStateList.valueOf(if (active) palette.modeOnBg else Color.WHITE),
                )
                setColorStateList(
                    viewId,
                    "setImageTintList",
                    ColorStateList.valueOf(if (active) palette.modeOnFg else palette.modeOffFg),
                )
            } else {
                if (active) {
                    setColorStateList(viewId, "setBackgroundTintList", R.color.widget_mode_on_bg)
                    setColorStateList(viewId, "setImageTintList", R.color.widget_liked)
                } else {
                    setColorStateList(viewId, "setBackgroundTintList", ColorStateList.valueOf(Color.WHITE))
                    setColorStateList(viewId, "setImageTintList", R.color.widget_secondary_text)
                }
            }
        }

        private fun openAppIntent(context: Context, openNowPlaying: Boolean): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .setAction(if (openNowPlaying) MainActivity.ACTION_OPEN_NOW_PLAYING else Intent.ACTION_MAIN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            return PendingIntent.getActivity(
                context,
                if (openNowPlaying) 10 else 11,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }

        private fun broadcastIntent(context: Context, action: String, requestCode: Int): PendingIntent {
            val intent = Intent(context, RefrainWidgetActionReceiver::class.java).setAction(action)
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}

/**
 * Private receiver for [RefrainWidget] button PendingIntents. Non-exported in AndroidManifest.xml
 * so external apps cannot broadcast privileged playback or like actions.
 */
class RefrainWidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val command = RefrainWidget.commandForAction(action) ?: return
        val pending = goAsync()
        val appContext = context.applicationContext
        RefrainWidget.widgetScope.launch {
            try {
                dispatchToSession(appContext, command)
            } catch (e: Exception) {
                Log.w("RefrainWidget", "Widget action $action failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun dispatchToSession(context: Context, command: String) = withContext(Dispatchers.Main) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val controller = MediaController.Builder(context, token).buildAsync().await()
        try {
            if (controller.mediaItemCount == 0) {
                controller.sendCustomCommand(SessionCommand(Commands.RESTORE, Bundle.EMPTY), Bundle.EMPTY).await()
            }
            controller.sendCustomCommand(SessionCommand(command, Bundle.EMPTY), Bundle.EMPTY).await()
        } finally {
            controller.release()
        }
    }
}
