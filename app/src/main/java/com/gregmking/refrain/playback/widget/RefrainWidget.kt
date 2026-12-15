package com.gregmking.refrain.playback.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.edit
import androidx.core.graphics.createBitmap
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
import java.io.File

/** Snapshot rendered by [RefrainWidget], kept in SharedPreferences so reboots still show the last song. */
data class WidgetState(
    val title: String?,
    val artist: String?,
    val artPath: String?,
    val playing: Boolean,
    val liked: Boolean,
    val canLike: Boolean,
)

/**
 * Single Material You home-screen widget with compact (4×1) and standard (4×2) responsive layouts.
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
                val state = readState(appContext)
                val views = buildViews(appContext, state)
                for (id in ids) manager.updateAppWidget(id, views)
            } catch (e: Exception) {
                Log.w(TAG, "Widget update failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action !in CONTROL_ACTIONS) return
        val pending = goAsync()
        widgetScope.launch {
            try {
                dispatchToSession(context.applicationContext, action)
            } catch (e: Exception) {
                Log.w(TAG, "Widget action $action failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun dispatchToSession(context: Context, action: String) = withContext(Dispatchers.Main) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val controller = MediaController.Builder(context, token).buildAsync().await()
        try {
            if (controller.mediaItemCount == 0) {
                controller.sendCustomCommand(SessionCommand(Commands.RESTORE, Bundle.EMPTY), Bundle.EMPTY).await()
            }
            when (action) {
                ACTION_PLAY_PAUSE -> if (controller.isPlaying) controller.pause() else controller.play()
                ACTION_NEXT -> controller.seekToNext()
                ACTION_PREVIOUS -> controller.seekToPrevious()
                ACTION_TOGGLE_LIKE -> controller.sendCustomCommand(SessionCommand(Commands.TOGGLE_LIKE, Bundle.EMPTY), Bundle.EMPTY).await()
            }
        } finally {
            controller.release()
        }
    }

    companion object {
        private const val TAG = "RefrainWidget"
        private const val PREFS = "refrain_widget"
        private const val KEY_TITLE = "title"
        private const val KEY_ARTIST = "artist"
        private const val KEY_ART_PATH = "art_path"
        private const val KEY_LIKED = "liked"
        private const val KEY_CAN_LIKE = "can_like"

        private const val ACTION_PLAY_PAUSE = "com.gregmking.refrain.widget.PLAY_PAUSE"
        private const val ACTION_NEXT = "com.gregmking.refrain.widget.NEXT"
        private const val ACTION_PREVIOUS = "com.gregmking.refrain.widget.PREVIOUS"
        private const val ACTION_TOGGLE_LIKE = "com.gregmking.refrain.widget.TOGGLE_LIKE"
        private val CONTROL_ACTIONS = setOf(ACTION_PLAY_PAUSE, ACTION_NEXT, ACTION_PREVIOUS, ACTION_TOGGLE_LIKE)

        private const val ART_PX = 160
        private const val ART_CORNER_PX = 28f

        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Saves [state] and refreshes any pinned widgets; does minimal work when none are pinned. */
        fun updateAll(context: Context, state: WidgetState) {
            saveState(context, state)
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, RefrainWidget::class.java))
            if (ids.isEmpty()) return
            val views = buildViews(context, state)
            for (id in ids) manager.updateAppWidget(id, views)
        }

        private fun saveState(context: Context, state: WidgetState) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
                putString(KEY_TITLE, state.title)
                putString(KEY_ARTIST, state.artist)
                putString(KEY_ART_PATH, state.artPath)
                putBoolean(KEY_LIKED, state.liked)
                putBoolean(KEY_CAN_LIKE, state.canLike)
            }
        }

        private fun readState(context: Context): WidgetState {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return WidgetState(
                title = prefs.getString(KEY_TITLE, null),
                artist = prefs.getString(KEY_ARTIST, null),
                artPath = prefs.getString(KEY_ART_PATH, null),
                playing = false,
                liked = prefs.getBoolean(KEY_LIKED, false),
                canLike = prefs.getBoolean(KEY_CAN_LIKE, false),
            )
        }

        private fun buildViews(context: Context, state: WidgetState): RemoteViews {
            val art = state.artPath?.let(::loadRoundedArt)
            val compact = bindLayout(context, R.layout.widget_compact, state, art, standard = false)
            val standard = bindLayout(context, R.layout.widget_standard, state, art, standard = true)
            return RemoteViews(
                mapOf(
                    SizeF(180f, 56f) to compact,
                    SizeF(250f, 110f) to standard,
                ),
            )
        }

        private fun bindLayout(
            context: Context,
            layoutId: Int,
            state: WidgetState,
            art: Bitmap?,
            standard: Boolean,
        ): RemoteViews = RemoteViews(context.packageName, layoutId).apply {
            val title = state.title?.takeIf { it.isNotBlank() } ?: context.getString(R.string.widget_empty_title)
            val subtitle = state.artist?.takeIf { it.isNotBlank() } ?: context.getString(R.string.widget_empty_subtitle)
            setTextViewText(R.id.widget_title, title)
            setTextViewText(R.id.widget_subtitle, subtitle)

            if (art != null) {
                setImageViewBitmap(R.id.widget_art, art)
                setViewVisibility(R.id.widget_art, View.VISIBLE)
                setViewVisibility(R.id.widget_art_placeholder, View.GONE)
            } else {
                setViewVisibility(R.id.widget_art, View.GONE)
                setViewVisibility(R.id.widget_art_placeholder, View.VISIBLE)
            }

            setImageViewResource(
                R.id.widget_play_pause,
                if (state.playing) R.drawable.ic_pause_fill else R.drawable.ic_play_arrow_fill,
            )
            setContentDescription(
                R.id.widget_play_pause,
                context.getString(if (state.playing) R.string.pause else R.string.play),
            )

            val openIntent = openAppIntent(context, openNowPlaying = state.title != null)
            setOnClickPendingIntent(R.id.widget_open_area, openIntent)
            setOnClickPendingIntent(R.id.widget_text_area, openIntent)
            setOnClickPendingIntent(R.id.widget_play_pause, broadcastIntent(context, ACTION_PLAY_PAUSE, 1))
            setOnClickPendingIntent(R.id.widget_next, broadcastIntent(context, ACTION_NEXT, 2))

            if (standard) {
                setOnClickPendingIntent(R.id.widget_previous, broadcastIntent(context, ACTION_PREVIOUS, 3))
                if (state.canLike) {
                    setViewVisibility(R.id.widget_like, View.VISIBLE)
                    setImageViewResource(
                        R.id.widget_like,
                        if (state.liked) R.drawable.ic_favorite_filled else R.drawable.ic_favorite,
                    )
                    setColorStateList(
                        R.id.widget_like,
                        "setImageTintList",
                        if (state.liked) R.color.widget_liked else R.color.widget_icon,
                    )
                    setContentDescription(
                        R.id.widget_like,
                        context.getString(if (state.liked) R.string.unlike else R.string.like),
                    )
                    setOnClickPendingIntent(R.id.widget_like, broadcastIntent(context, ACTION_TOGGLE_LIKE, 4))
                } else {
                    setViewVisibility(R.id.widget_like, View.GONE)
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
            val intent = Intent(context, RefrainWidget::class.java).setAction(action)
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }

        /** Decodes a small rounded cover bitmap for Binder IPC; returns null if missing or unreadable. */
        private fun loadRoundedArt(path: String): Bitmap? = try {
            val file = File(path)
            if (!file.exists()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            if (longest <= 0) return null
            var sample = 1
            while (longest / (sample * 2) >= ART_PX) sample *= 2
            val decoded = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return null
            val out = createBitmap(ART_PX, ART_PX)
            try {
                val canvas = Canvas(out)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                val rect = RectF(0f, 0f, ART_PX.toFloat(), ART_PX.toFloat())
                canvas.drawRoundRect(rect, ART_CORNER_PX, ART_CORNER_PX, paint)
                paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
                val side = minOf(decoded.width, decoded.height)
                val left = (decoded.width - side) / 2
                val top = (decoded.height - side) / 2
                canvas.drawBitmap(decoded, Rect(left, top, left + side, top + side), rect, paint)
                out
            } finally {
                decoded.recycle()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't decode widget art", e)
            null
        }
    }
}
