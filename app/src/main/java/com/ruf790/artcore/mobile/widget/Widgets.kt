package com.ruf790.artcore.mobile.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.widget.RemoteViews
import com.ruf790.artcore.mobile.App
import com.ruf790.artcore.mobile.R
import com.ruf790.artcore.mobile.app
import com.ruf790.artcore.mobile.logic.PlayerState
import com.ruf790.artcore.mobile.logic.Status
import com.ruf790.artcore.mobile.logic.Track
import com.ruf790.artcore.mobile.service.PlaybackService
import com.ruf790.artcore.mobile.ui.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The home screen widgets: the wide red bar and the small square with the cover. */
abstract class PlayerWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val result = goAsync()
        context.app.widgets.push { result.finish() }
    }
}

class WideWidget : PlayerWidget()
class SquareWidget : PlayerWidget()

/** Keeps the widgets the same as the player: the track, its cover and ⏯. */
class Widgets(private val app: App) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val manager: AppWidgetManager? = AppWidgetManager.getInstance(app)
    private var shown = ""

    fun follow() {
        scope.launch {
            combine(app.engine.state, app.covers.version) { st, _ -> st }.collectLatest { st ->
                val k = key(st)
                if (k == shown) return@collectLatest
                send(st)
                shown = k
            }
        }
    }

    /** A widget was just put on the screen (or the phone started). */
    fun push(done: () -> Unit) {
        scope.launch {
            try {
                send(app.engine.state.value)
            } finally {
                done()
            }
        }
    }

    private fun key(st: PlayerState) = "${st.track?.id}|${st.track?.title}|${st.status == Status.PLAY}|${st.onAir}|${st.track?.let { app.covers.key(it) }}"

    private suspend fun send(st: PlayerState) {
        val m = manager ?: return
        try {
            val wide = m.getAppWidgetIds(ComponentName(app, WideWidget::class.java))
            val square = m.getAppWidgetIds(ComponentName(app, SquareWidget::class.java))
            if (wide.isEmpty() && square.isEmpty()) return
            val cover = st.track?.let { t -> withContext(Dispatchers.IO) { app.covers.load(t, 512) } }
            if (wide.isNotEmpty()) m.updateAppWidget(wide, wideViews(app, st, cover))
            if (square.isNotEmpty()) m.updateAppWidget(square, squareViews(app, st, cover))
        } catch (e: CancellationException) {
            throw e                                   // a newer state is on its way
        } catch (e: RuntimeException) {
            // the launcher is not there (yet): the next change of the player tries again
        }
    }
}

fun wideViews(ctx: Context, st: PlayerState, cover: Bitmap?): RemoteViews =
    RemoteViews(ctx.packageName, R.layout.widget_wide).apply {
        fill(ctx, st)
        val art = if (st.track?.stream == true) null else cover
        if (art != null) setImageViewBitmap(R.id.w_cover, rounded(art, 192, 0.16f))
        setViewVisibility(R.id.w_cover, if (art != null) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.w_note, if (art != null) View.GONE else View.VISIBLE)
        setImageViewResource(R.id.w_note, if (st.track?.stream == true) R.drawable.ic_radio else R.drawable.ic_notes)
    }

fun squareViews(ctx: Context, st: PlayerState, cover: Bitmap?): RemoteViews =
    RemoteViews(ctx.packageName, R.layout.widget_square).apply {
        fill(ctx, st)
        val art = if (st.track?.stream == true) null else cover
        if (art != null) setImageViewBitmap(R.id.w_cover, rounded(art, 400, 0.11f))
        setViewVisibility(R.id.w_cover, if (art != null) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.w_shade, if (art != null) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.w_note, if (art != null) View.GONE else View.VISIBLE)
        setImageViewResource(R.id.w_note, if (st.track?.stream == true) R.drawable.ic_radio else R.drawable.ic_notes)
    }

/** What both have: the title, the second line, the buttons, a tap that opens the app. */
private fun RemoteViews.fill(ctx: Context, st: PlayerState) {
    val t = st.track
    val playing = st.status == Status.PLAY
    setTextViewText(R.id.w_title, when {
        t == null -> ctx.getString(R.string.nothing_playing)
        t.stream && st.onAir.isNotEmpty() -> st.onAir
        else -> t.title
    })
    val second = second(t)
    setTextViewText(R.id.w_artist, second)
    setViewVisibility(R.id.w_artist, if (second.isEmpty()) View.GONE else View.VISIBLE)
    setImageViewResource(R.id.w_play, if (playing) R.drawable.ic_pause else R.drawable.ic_play)
    setContentDescription(R.id.w_play, ctx.getString(if (playing) R.string.pause else R.string.play))
    setOnClickPendingIntent(R.id.w_prev, button(ctx, PlaybackService.ACTION_PREV))
    setOnClickPendingIntent(R.id.w_play, button(ctx, PlaybackService.ACTION_TOGGLE))
    setOnClickPendingIntent(R.id.w_next, button(ctx, PlaybackService.ACTION_NEXT))
    setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(ctx, 1,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
}

private fun second(t: Track?): String = when {
    t == null -> ""
    t.stream -> t.title
    else -> t.artist
}

/** A foreground service start: Android allows it from a tap on a widget even when the app is not running. */
private fun button(ctx: Context, action: String): PendingIntent = PendingIntent.getForegroundService(ctx, action.hashCode(),
    Intent(ctx, PlaybackService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

/** The middle square of [b], [side] px, with round corners ([corner] — a part of the side). */
private fun rounded(b: Bitmap, side: Int, corner: Float): Bitmap {
    val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val k = side.toFloat() / minOf(b.width, b.height)
    val shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
        setLocalMatrix(Matrix().apply {
            setScale(k, k)
            postTranslate((side - b.width * k) / 2, (side - b.height * k) / 2)
        })
    }
    val r = side * corner
    Canvas(out).drawRoundRect(0f, 0f, side.toFloat(), side.toFloat(), r, r,
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader })
    return out
}
