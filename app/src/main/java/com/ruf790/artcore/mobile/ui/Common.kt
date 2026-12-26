package com.ruf790.artcore.mobile.ui

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruf790.artcore.mobile.R
import com.ruf790.artcore.mobile.lib.Scan
import com.ruf790.artcore.mobile.logic.Bookmark
import com.ruf790.artcore.mobile.logic.EqSettings
import com.ruf790.artcore.mobile.logic.GroupBy
import com.ruf790.artcore.mobile.logic.PlayerState
import com.ruf790.artcore.mobile.logic.Playlist
import com.ruf790.artcore.mobile.logic.Stats
import com.ruf790.artcore.mobile.logic.Track
import com.ruf790.artcore.mobile.logic.snapToMark

/** What the screens show (from the engine and the library, or made up in the screenshot test). */
data class UiModel(
    val playlists: List<Playlist> = emptyList(),
    val state: PlayerState = PlayerState(),
    val scan: Scan? = null,
    val bookmarks: List<Bookmark> = emptyList(),
    val eq: EqSettings = EqSettings(),
    val stats: Stats = Stats(),
    val wave: Pair<Long, FloatArray>? = null,
    val queue: List<Track> = emptyList(),
    val groupBy: GroupBy = GroupBy.ALBUM,
    val collapsed: Set<String> = emptySet(),          // group keys of the shown playlist
    val techLine: Boolean = true,
    val rec: com.ruf790.artcore.mobile.engine.RecState? = null,      // recording the radio
)

/** The buttons. */
interface Actions {
    fun play(playlist: Int, track: Long) {}
    fun playPause() {}
    fun stop() {}
    fun next() {}
    fun prev() {}
    fun seek(sec: Double) {}
    fun cycleRepeat() {}
    fun toggleShuffle() {}
    fun playNext(t: Track) {}
    fun remove(playlist: Int, track: Long) {}
    fun addTo(playlist: Int, t: Track) {}
    fun prevTrack() {}
    fun addBookmark(t: Track, pos: Double, name: String) {}
    fun renameBookmark(b: Bookmark, name: String) {}
    fun playBookmark(b: Bookmark) {}
    fun deleteBookmark(b: Bookmark) {}
    fun setEq(s: EqSettings) {}
    fun preset(i: Int): EqSettings = EqSettings(true, i)
    fun toggleFavorite(t: Track) {}
    fun playNext(list: List<Track>) {}
    fun enqueue(list: List<Track>) {}
    fun removeMany(playlist: Int, ids: Set<Long>) {}
    fun playList(list: List<Track>) {}
    fun removeFromQueue(index: Int) {}
    fun playFromQueue(index: Int) {}
    fun clearQueue() {}
    fun moveInQueue(from: Int, to: Int) {}
    fun abTap() {}
    fun recordStop() {}
    val presets: List<String> get() = emptyList()
}

/** Album pictures; null while it is not here (yet) or there is none. */
fun interface Covers {
    fun get(t: Track, size: Int): ImageBitmap?
}

/** The strip behind the status bar, dark red (the app draws edge to edge). */
@Composable
fun StatusBarStrip() {
    Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(LocalPalette.current.statusBar))
}

@Composable
fun HeaderIcon(@DrawableRes icon: Int, desc: String, tint: Color = Color.White, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(painterResource(icon), contentDescription = desc, tint = tint)
    }
}

/** The red bar: ☰ (or ←), the title, the actions on the right. */
@Composable
fun RedHeader(title: String, onMenu: (() -> Unit)?, back: Boolean = false, actions: @Composable () -> Unit = {}) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().height(56.dp).background(p.red).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onMenu != null) {
            if (back) HeaderIcon(R.drawable.ic_back, stringResource(R.string.back), onClick = onMenu)
            else HeaderIcon(R.drawable.ic_menu, stringResource(R.string.menu), onClick = onMenu)
        }
        Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f).padding(start = if (onMenu != null) 8.dp else 16.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

/** ⋮ with its items. */
@Composable
fun Overflow(items: List<Pair<String, () -> Unit>>) {
    if (items.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Box {
        HeaderIcon(R.drawable.ic_more, stringResource(R.string.more)) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEach { (label, act) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { open = false; act() })
            }
        }
    }
}

/**
 * A cover; without one — the "AM" card (ArtCore Music, light grey letters as AIMP shows its logo) or, for a radio
 * station, the red "ON AIR" card with a round spectrum that moves while it plays ([live]).
 */
@Composable
fun CoverBox(image: ImageBitmap?, modifier: Modifier, corner: Dp = 6.dp, iconSize: Dp = 22.dp, stream: Boolean = false,
             live: Boolean = false) {
    val p = LocalPalette.current
    BoxWithConstraints(modifier.clip(RoundedCornerShape(corner)).background(if (p.dark) Color(0xFF1E2128) else Color(0xFFF1F1F4)),
        contentAlignment = Alignment.Center) {
        val side = if (maxWidth < maxHeight) maxWidth else maxHeight
        when {
            image != null -> Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            stream -> RadioArt(side, live)
            else -> AmArt(side)
        }
    }
}

/** "AM" in big soft letters, a short red line under them on the big card. */
@Composable
private fun AmArt(side: Dp) {
    val p = LocalPalette.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val size = with(density) { (side * 0.40f).toSp() }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("AM", color = if (p.dark) Color(0xFF30353F) else Color(0xFFD9D9E1), fontSize = size, fontWeight = FontWeight.Black,
            letterSpacing = with(density) { (side * 0.01f).toSp() }, maxLines = 1, softWrap = false,
            style = androidx.compose.ui.text.TextStyle(platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)))
        if (side >= 80.dp) {
            Spacer(Modifier.height(side * 0.05f))
            Box(Modifier.width(side * 0.25f).height((side * 0.02f).coerceAtLeast(3.dp)).clip(RoundedCornerShape(50))
                .background(p.red.copy(alpha = if (p.dark) 0.8f else 0.55f)))
        }
    }
}

/** The red radio card: 64 rays around a white "ON AIR" circle (a white dot on small thumbnails). */
@Composable
private fun RadioArt(side: Dp, live: Boolean) {
    val p = LocalPalette.current
    val heights = remember { val r = java.util.Random(7); FloatArray(64) { 0.25f + 0.75f * r.nextFloat() } }
    val phase = if (live) {
        val tr = rememberInfiniteTransition(label = "air")
        tr.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(1600, easing = androidx.compose.animation.core.LinearEasing)),
            label = "phase").value
    } else 0f
    val top = androidx.compose.ui.graphics.lerp(p.red, Color.White, 0.08f)
    val bottom = androidx.compose.ui.graphics.lerp(p.red, Color.Black, 0.35f)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(androidx.compose.ui.graphics.Brush.linearGradient(listOf(top, bottom), Offset.Zero, Offset(size.width, size.height)))
            val c = Offset(size.width / 2, size.height / 2)
            val s = minOf(size.width, size.height)
            val r0 = s * 0.175f
            val stroke = (s * 0.0125f).coerceAtLeast(1.2f)
            for (i in 0 until 64) {
                val a = i / 64f * 2f * Math.PI.toFloat()
                val wob = if (live) 0.65f + 0.35f * kotlin.math.sin(phase + i * 0.9f) else 1f
                val len = s * 0.13f * heights[i] * wob + s * 0.03f
                val dx = kotlin.math.cos(a)
                val dy = kotlin.math.sin(a)
                drawLine(Color.White.copy(alpha = 0.85f), Offset(c.x + dx * r0, c.y + dy * r0),
                    Offset(c.x + dx * (r0 + len), c.y + dy * (r0 + len)), stroke, androidx.compose.ui.graphics.StrokeCap.Round)
            }
            drawCircle(Color.White, s * 0.15f, c)
        }
        if (side >= 120.dp) {
            val density = androidx.compose.ui.platform.LocalDensity.current
            val fs = with(density) { (side * 0.05f).toSp() }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("ON", color = p.red, fontSize = fs, fontWeight = FontWeight.ExtraBold, letterSpacing = with(density) { (side * 0.005f).toSp() })
                Text("AIR", color = p.red, fontSize = fs, fontWeight = FontWeight.ExtraBold, letterSpacing = with(density) { (side * 0.005f).toSp() })
            }
        } else {
            Box(Modifier.size(side * 0.1f).clip(RoundedCornerShape(50)).background(p.red))
        }
    }
}

/** Three bouncing bars next to the playing track (still when paused). */
@Composable
fun Equalizer(playing: Boolean, color: Color, modifier: Modifier = Modifier) {
    val tr = rememberInfiniteTransition(label = "eq")
    val bars = listOf(420, 300, 520).mapIndexed { i, ms ->
        if (playing) {
            tr.animateFloat(0.25f, 1f, infiniteRepeatable(tween(ms), RepeatMode.Reverse), label = "bar$i").value
        } else {
            listOf(0.45f, 0.8f, 0.6f)[i]
        }
    }
    Row(modifier.size(16.dp, 14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        bars.forEach { h ->
            Box(Modifier.width(4.dp).fillMaxHeight(h).clip(RoundedCornerShape(1.dp)).background(color))
        }
    }
}

/**
 * The seek bar: a thin track, red up to the position, a red knob. Dragging moves only the knob ([onDrag]);
 * the player seeks when the finger is lifted ([onSeek]). A tap seeks at once.
 */
@Composable
fun SeekBar(fraction: Float, enabled: Boolean, onDrag: (Float) -> Unit, onSeek: (Float) -> Unit, modifier: Modifier = Modifier,
            abA: Float = -1f, abB: Float = -1f, marks: List<Float> = emptyList()) {
    val p = LocalPalette.current
    val marked by rememberUpdatedState(marks)
    var width by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableFloatStateOf(-1f) }
    val drag by rememberUpdatedState(onDrag)
    val seek by rememberUpdatedState(onSeek)
    val f = (if (dragging >= 0f) dragging else fraction).coerceIn(0f, 1f)
    Canvas(
        modifier.fillMaxWidth().height(28.dp)
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { o -> seek(snapToMark((o.x / width).coerceIn(0f, 1f), marked, 10.dp.toPx() / width)) }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { o -> dragging = (o.x / width).coerceIn(0f, 1f); drag(dragging) },
                    onDragEnd = { seek(dragging); dragging = -1f },
                    onDragCancel = { dragging = -1f },
                ) { change, _ ->
                    dragging = (change.position.x / width).coerceIn(0f, 1f)
                    drag(dragging)
                }
            },
    ) {
        val r = 7.dp.toPx()
        val y = size.height / 2
        val h = 4.dp.toPx()
        val x0 = r
        val x1 = size.width - r
        val x = x0 + (x1 - x0) * f
        drawRoundRect(p.line, Offset(x0, y - h / 2), Size(x1 - x0, h), CornerRadius(h / 2))
        drawAb(abA, abB, x0, x1, p.red)
        drawMarks(marks, x0, x1, p.text, p.bg)
        if (enabled || f > 0f) {
            drawRoundRect(p.red, Offset(x0, y - h / 2), Size(x - x0, h), CornerRadius(h / 2))
            drawCircle(p.red, if (dragging >= 0f) r * 1.25f else r, Offset(x, y))
        }
    }
}

/**
 * The seek bar as the track's waveform (SoundCloud style): bars up to the position in the accent colour, the rest grey.
 * Dragging and tapping work like [SeekBar].
 */
@Composable
fun WaveBar(bars: FloatArray, fraction: Float, enabled: Boolean, onDrag: (Float) -> Unit, onSeek: (Float) -> Unit,
            modifier: Modifier = Modifier, abA: Float = -1f, abB: Float = -1f, marks: List<Float> = emptyList()) {
    val p = LocalPalette.current
    val marked by rememberUpdatedState(marks)
    var width by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableFloatStateOf(-1f) }
    val drag by rememberUpdatedState(onDrag)
    val seek by rememberUpdatedState(onSeek)
    val f = (if (dragging >= 0f) dragging else fraction).coerceIn(0f, 1f)
    val rest = p.text2.copy(alpha = if (p.dark) 0.35f else 0.28f)
    Canvas(
        modifier.fillMaxWidth().height(56.dp)
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { o -> seek(snapToMark((o.x / width).coerceIn(0f, 1f), marked, 10.dp.toPx() / width)) }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { o -> dragging = (o.x / width).coerceIn(0f, 1f); drag(dragging) },
                    onDragEnd = { seek(dragging); dragging = -1f },
                    onDragCancel = { dragging = -1f },
                ) { change, _ ->
                    dragging = (change.position.x / width).coerceIn(0f, 1f)
                    drag(dragging)
                }
            },
    ) {
        val n = bars.size
        if (n == 0) return@Canvas
        val step = size.width / n
        val bw = (step * 0.62f).coerceAtLeast(1f)
        val mid = size.height / 2
        val playedX = size.width * f
        for (i in 0 until n) {
            val x = i * step + (step - bw) / 2
            val h = (0.08f + 0.92f * bars[i].coerceIn(0f, 1f)) * size.height
            drawRoundRect(if (x + bw / 2 <= playedX) p.red else rest, Offset(x, mid - h / 2), Size(bw, h), CornerRadius(bw / 2))
        }
        // the place: a thin line while dragging
        if (dragging >= 0f) drawRect(p.red, Offset(playedX - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
        drawAb(abA, abB, 0f, size.width, p.red)
        drawMarks(marks, 0f, size.width, p.text, p.bg)
    }
}

/** The marks on a bar: a thin line with a small flag on top. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMarks(marks: List<Float>, x0: Float, x1: Float, color: Color, bg: Color) {
    val w = 2.dp.toPx()
    val f = 7.dp.toPx()
    for (m in marks) {
        val x = x0 + (x1 - x0) * m.coerceIn(0f, 1f)
        val dir = if (x + f > size.width) -1f else 1f        // the last ones: the flag to the left
        drawRect(bg, Offset(x - w, 0f), Size(w * 2, size.height))
        drawRect(color, Offset(x - w / 2, 0f), Size(w, size.height))
        drawPath(androidx.compose.ui.graphics.Path().apply {
            moveTo(x, 0f)
            lineTo(x + dir * f, f * 0.55f)
            lineTo(x, f * 1.1f)
            close()
        }, color)
    }
}

/** A-B on a bar: the part between them shaded, A and B as thin lines with a dot on top. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAb(a: Float, b: Float, x0: Float, x1: Float, red: Color) {
    if (a < 0f) return
    val xa = x0 + (x1 - x0) * a.coerceIn(0f, 1f)
    val w = 2.dp.toPx()
    if (b > a) {
        val xb = x0 + (x1 - x0) * b.coerceIn(0f, 1f)
        drawRect(red.copy(alpha = 0.14f), Offset(xa, 0f), Size(xb - xa, size.height))
        drawRect(red, Offset(xb - w / 2, 0f), Size(w, size.height))
        drawCircle(red, 3.dp.toPx(), Offset(xb, 3.dp.toPx()))
    }
    drawRect(red, Offset(xa - w / 2, 0f), Size(w, size.height))
    drawCircle(red, 3.dp.toPx(), Offset(xa, 3.dp.toPx()))
}

/**
 * A vertical slider for an equalizer band: [value] in −20…+20 dB, the zero line in the middle, red from zero to the
 * knob. A double tap puts it back to 0.
 */
@Composable
fun BandSlider(value: Float, enabled: Boolean, onChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    var height by remember { mutableFloatStateOf(1f) }
    val color = if (enabled) p.red else p.text2.copy(alpha = 0.5f)
    val change by rememberUpdatedState(onChange)
    fun toValue(y: Float, pad: Float): Float {
        val k = ((y - pad) / (height - 2 * pad)).coerceIn(0f, 1f)
        return (20f - 40f * k).let { Math.round(it * 2) / 2f }       // 0.5 dB steps
    }
    Canvas(
        modifier.width(36.dp).fillMaxHeight()
            .onSizeChanged { height = it.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                val pad = 10.dp.toPx()
                detectTapGestures(onDoubleTap = { change(0f) }, onTap = { o -> change(toValue(o.y, pad)) })
            }
            .pointerInput(Unit) {
                val pad = 10.dp.toPx()
                detectVerticalDragGestures { c, _ -> change(toValue(c.position.y, pad)) }
            },
    ) {
        val pad = 10.dp.toPx()
        val w = 4.dp.toPx()
        val cx = size.width / 2
        val top = pad
        val bottom = size.height - pad
        val zero = (top + bottom) / 2
        val y = top + (bottom - top) * ((20f - value.coerceIn(-20f, 20f)) / 40f)
        drawRoundRect(p.line, Offset(cx - w / 2, top), Size(w, bottom - top), CornerRadius(w / 2))
        drawLine(p.text2.copy(alpha = 0.4f), Offset(cx - 9.dp.toPx(), zero), Offset(cx + 9.dp.toPx(), zero), 1.dp.toPx())
        drawRect(color, Offset(cx - w / 2, minOf(y, zero)), Size(w, kotlin.math.abs(zero - y)))
        drawCircle(color, 8.dp.toPx(), Offset(cx, y))
    }
}

/** A round button: the big red ⏯, or a plain one. */
@Composable
fun RoundButton(@DrawableRes icon: Int, desc: String, size: Dp, bg: Color, tint: Color, iconSize: Dp,
                modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.size(size).clip(RoundedCornerShape(50)).background(bg).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), contentDescription = desc, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** The accent colour of a cover (the strongest saturated hue), dark enough for white text; null — grey / none. */
fun coverAccent(img: ImageBitmap?): Color? =
    try {
        if (img == null) null else computeAccent(img)
    } catch (e: Exception) {
        null
    }

private fun computeAccent(img: ImageBitmap): Color? {
    val n = 24
    val small = Bitmap.createScaledBitmap(img.asAndroidBitmap(), n, n, true)
    val px = IntArray(n * n)
    small.getPixels(px, 0, n, 0, 0, n, n)
    val w = FloatArray(12)
    val r = FloatArray(12)
    val g = FloatArray(12)
    val b = FloatArray(12)
    val hsv = FloatArray(3)
    for (c in px) {
        AndroidColor.colorToHSV(c, hsv)
        if (hsv[1] < 0.25f || hsv[2] < 0.2f) continue
        val k = (hsv[0] / 30f).toInt().coerceIn(0, 11)
        val wt = hsv[1] * hsv[2]
        w[k] += wt
        r[k] += AndroidColor.red(c) * wt
        g[k] += AndroidColor.green(c) * wt
        b[k] += AndroidColor.blue(c) * wt
    }
    var best = 0
    for (i in 1 until 12) if (w[i] > w[best]) best = i
    if (w[best] < n * n * 0.04f) return null
    val rgb = AndroidColor.rgb((r[best] / w[best]).toInt(), (g[best] / w[best]).toInt(), (b[best] / w[best]).toInt())
    AndroidColor.colorToHSV(rgb, hsv)
    hsv[1] = hsv[1].coerceAtLeast(0.55f)
    hsv[2] = hsv[2].coerceIn(0.5f, 0.85f)
    var out = Color(AndroidColor.HSVToColor(hsv))
    var guard = 0
    while (out.luminance() > 0.35f && guard < 8) {      // yellow and light green: darker, for the white text
        hsv[2] *= 0.88f
        out = Color(AndroidColor.HSVToColor(hsv))
        guard++
    }
    return out
}
