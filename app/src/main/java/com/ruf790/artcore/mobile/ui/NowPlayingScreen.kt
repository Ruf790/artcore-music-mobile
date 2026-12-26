package com.ruf790.artcore.mobile.ui

import androidx.compose.animation.core.animateFloat
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruf790.artcore.mobile.R
import com.ruf790.artcore.mobile.logic.Status
import com.ruf790.artcore.mobile.logic.fmtTime
import com.ruf790.artcore.mobile.logic.jumpTo
import com.ruf790.artcore.mobile.logic.markAt
import com.ruf790.artcore.mobile.logic.marksOf
import com.ruf790.artcore.mobile.logic.subtitle
import kotlinx.coroutines.delay

/** "Now playing"; with [coverColors] its accent and its background tint follow the album cover. */
@Composable
fun NowPlayingScreen(
    model: UiModel,
    covers: Covers,
    position: () -> Double,
    actions: Actions,
    onMenu: () -> Unit,
    onEq: () -> Unit,
    onSleep: () -> Unit,
    compact: Boolean = false,
    coverColors: Boolean = false,
    onSpeed: () -> Unit = {},
    onRecord: () -> Unit = {},
    onMarks: () -> Unit = {},
    onMark: () -> Unit = {},
) {
    val base = LocalPalette.current
    val track = model.state.track
    val img = track?.let { covers.get(it, 512) }
    val accent = remember(img, coverColors) { if (coverColors) coverAccent(img) else null }
    val red by animateColorAsState(accent ?: base.red, tween(600), label = "accent")
    val k by animateFloatAsState(if (accent != null) 1f else 0f, tween(600), label = "tint")
    val tint = (if (base.dark) 0.16f else 0.07f) * k
    val tinted = base.copy(
        red = red,
        statusBar = lerp(base.statusBar, lerp(red, Color.Black, 0.3f), k),
        bg = lerp(base.bg, red, tint),
        bg2 = lerp(base.bg2, red, tint * 1.4f),
        coverBg = lerp(base.coverBg, red, tint * 1.4f),
    )
    CompositionLocalProvider(LocalPalette provides tinted) {
        NowPlayingBody(model, covers, position, actions, onMenu, onEq, onSleep, compact, onSpeed, onRecord, onMarks, onMark)
    }
}

@Composable
private fun NowPlayingBody(
    model: UiModel,
    covers: Covers,
    position: () -> Double,
    actions: Actions,
    onMenu: () -> Unit,
    onEq: () -> Unit,
    onSleep: () -> Unit,
    compact: Boolean,
    onSpeed: () -> Unit,
    onRecord: () -> Unit,
    onMarks: () -> Unit,
    onMark: () -> Unit,
) {
    val p = LocalPalette.current
    val st = model.state
    val pull = remember { PlayerPull() }
    val t = st.track
    val pos by produceState(position(), st) {
        while (true) {
            value = position()
            delay(250)
        }
    }
    val marks = remember(model.bookmarks, t?.id) { if (t == null || t.stream) emptyList() else marksOf(model.bookmarks, t.id) }
    Column(Modifier.fillMaxSize().background(p.bg).graphicsLayer { translationY = pull.y.value }) {
        StatusBarStrip()
        RedHeader(stringResource(R.string.now_playing), if (compact) null else onMenu, back = !compact) {
            HeaderIcon(R.drawable.ic_eq, stringResource(R.string.equalizer), onClick = onEq)
            HeaderIcon(R.drawable.ic_timer, stringResource(R.string.sleep_timer), onClick = onSleep)
        }
        Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // the title and the cover take the gestures: a swipe, a double tap
            Column(Modifier.weight(1f).fillMaxWidth().playerGestures(pull,
                onNext = if (t != null && st.next != null) ({ actions.next() }) else null,
                onPrev = if (t != null && st.count > 1) ({ actions.prevTrack() }) else null,
                onJump = if (t != null && !t.stream && st.duration > 0) ({ s -> actions.seek(jumpTo(position(), st.duration, s * 10.0)) }) else null,
                onClose = if (compact) null else onMenu),
                horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(18.dp))
            val title = when {
                t == null -> stringResource(R.string.nothing_playing)
                t.stream && st.onAir.isNotEmpty() -> st.onAir
                else -> t.title
            }
            Text(title, color = p.text, fontSize = 24.sp,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(t?.let { if (it.stream) it.title + " · " + stringResource(R.string.live_short) else subtitle(it) } ?: "", color = p.text2, fontSize = 15.sp, textAlign = TextAlign.Center, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(18.dp))

            // the cover on a light grey card, the format in its corner
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val side = if (maxWidth < maxHeight) maxWidth else maxHeight
                Box(Modifier.size(side).graphicsLayer {
                    translationX = pull.x.value
                    alpha = 1f - 0.6f * (kotlin.math.abs(pull.x.value) / pull.width).coerceIn(0f, 1f)
                }.clip(RoundedCornerShape(18.dp)).background(p.coverBg), contentAlignment = Alignment.Center) {
                    val img = t?.let { if (it.stream) null else covers.get(it, 512) }
                    CoverBox(img, Modifier.fillMaxSize().padding(14.dp), corner = 10.dp, stream = t?.stream == true,
                        live = t?.stream == true && st.status == Status.PLAY)
                    if (st.format.isNotEmpty() && t != null) {
                        Text(st.format, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(22.dp)
                                .clip(RoundedCornerShape(6.dp)).background(Color(0xB3000000))
                                .padding(horizontal = 8.dp, vertical = 3.dp))
                    }
                    if (model.eq.enabled) {
                        Text(stringResource(R.string.eq_badge), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.align(Alignment.BottomStart).padding(22.dp)
                                .clip(RoundedCornerShape(6.dp)).background(p.red.copy(alpha = 0.85f))
                                .clickable(onClick = onEq).padding(horizontal = 8.dp, vertical = 3.dp))
                    }
                    JumpBadge(pull, stringResource(R.string.jump_on), stringResource(R.string.jump_back))
                }
            }
            }
            Spacer(Modifier.height(10.dp))
            // playlist · 2 / 248 · sleep in 23 min · bookmark
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val plName = model.playlists.firstOrNull { it.id == st.playlist }?.name ?: ""
                val where = listOf(plName, if (st.index > 0) "${st.index} / ${st.count}" else "")
                    .filter { it.isNotEmpty() }.joinToString(" · ")
                Text(where, color = p.text2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f))
                SleepChip(st.sleepAt, st.sleepEndOfTrack, onSleep)
                // the speed: "1.25×" (always there: a tap opens it)
                Text(String.format(java.util.Locale.ROOT, "%.2f", st.speed).trimEnd('0').trimEnd('.') + "×",
                    color = if (st.speed != 1f) p.red else p.text2, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onSpeed)
                        .padding(horizontal = 8.dp, vertical = 6.dp))
                if (t != null && t.stream) {
                    RecChip(model.rec, onRecord)
                } else {
                    AbChip(st.abA, st.abB, enabled = t != null && st.duration > 0) { actions.abTap() }
                    RoundButton(R.drawable.ic_bookmark, stringResource(R.string.add_bookmark), 36.dp, Color.Transparent,
                        p.text2, 20.dp) { onMark() }
                }
                if (t != null) {
                    val fav = t.id in model.stats.favorites
                    RoundButton(if (fav) R.drawable.ic_star else R.drawable.ic_star_border,
                        stringResource(if (fav) R.string.unfavorite else R.string.favorite), 36.dp, Color.Transparent,
                        if (fav) p.red else p.text2, 22.dp) { actions.toggleFavorite(t) }
                }
            }
            // the marks of a mix: what plays now by them; a tap — the list
            if (marks.isNotEmpty()) MarkLine(markAt(marks, pos), marks.size, onMarks)
            Spacer(Modifier.height(2.dp))

            var drag by remember { mutableStateOf<Float?>(null) }
            val dur = st.duration
            val shown = drag ?: if (dur > 0) (pos / dur).toFloat().coerceIn(0f, 1f) else 0f
            val markX = if (dur > 0) marks.map { (it.pos / dur).toFloat().coerceIn(0f, 1f) } else emptyList()
            val bars = model.wave?.takeIf { w -> t != null && w.first == t.id }?.second
            if (bars != null) {
                WaveBar(bars, shown, t != null && dur > 0, onDrag = { drag = it }, onSeek = { actions.seek(it * dur); drag = null },
                    abA = if (dur > 0 && st.abA >= 0) (st.abA / dur).toFloat() else -1f,
                    abB = if (dur > 0 && st.abB >= 0) (st.abB / dur).toFloat() else -1f, marks = markX)
            } else {
                SeekBar(
                    fraction = shown,
                    enabled = t != null && dur > 0,
                    onDrag = { drag = it },
                    onSeek = { actions.seek(it * dur); drag = null },
                    abA = if (dur > 0 && st.abA >= 0) (st.abA / dur).toFloat() else -1f,
                    abB = if (dur > 0 && st.abB >= 0) (st.abB / dur).toFloat() else -1f,
                    marks = markX,
                )
            }
            Row(Modifier.fillMaxWidth()) {
                Text(fmtTime(drag?.let { it * dur } ?: pos), color = p.text2, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                Text(when {
                    t?.stream == true -> stringResource(R.string.live_short)
                    dur > 0 -> "-" + fmtTime(dur - (drag?.let { it * dur } ?: pos))
                    else -> fmtTime(dur)
                }, color = p.text2, fontSize = 12.sp)
            }
            Spacer(Modifier.height(10.dp))

            // shuffle, ⏮, ⏹, ⏯, ⏭, repeat
            val playing = st.status == Status.PLAY
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                RoundButton(R.drawable.ic_shuffle, stringResource(R.string.shuffle), 44.dp, Color.Transparent,
                    if (st.shuffle) p.red else p.text2.copy(alpha = 0.6f), 24.dp) { actions.toggleShuffle() }
                RoundButton(R.drawable.ic_prev, stringResource(R.string.prev), 48.dp, Color.Transparent, p.text, 32.dp) {
                    actions.prev()
                }
                RoundButton(R.drawable.ic_stop, stringResource(R.string.stop), 48.dp, Color.Transparent, p.text, 28.dp) {
                    actions.stop()
                }
                RoundButton(if (playing) R.drawable.ic_pause else R.drawable.ic_play,
                    stringResource(if (playing) R.string.pause else R.string.play), 72.dp, p.red, Color.White, 38.dp,
                    modifier = Modifier.shadow(10.dp, RoundedCornerShape(50), ambientColor = p.red, spotColor = p.red)) {
                    actions.playPause()
                }
                RoundButton(R.drawable.ic_next, stringResource(R.string.next), 48.dp, Color.Transparent, p.text, 32.dp) {
                    actions.next()
                }
                RoundButton(if (st.repeat == "one") R.drawable.ic_repeat_one else R.drawable.ic_repeat,
                    stringResource(R.string.repeat), 44.dp, Color.Transparent,
                    if (st.repeat != "off") p.red else p.text2.copy(alpha = 0.6f), 24.dp) { actions.cycleRepeat() }
            }
            Spacer(Modifier.height(16.dp))
        }
        val nx = st.next
        val nextLine = if (t != null && nx != null) stringResource(R.string.up_next,
            listOf(nx.title, nx.artist, if (nx.duration > 0) fmtTime(nx.duration) else "").filter { it.isNotEmpty() }.joinToString(" · "))
        else ""
        Box(Modifier.fillMaxWidth().background(p.bg2).padding(horizontal = 20.dp, vertical = 14.dp)) {
            Text(nextLine.ifEmpty { " " }, color = p.text2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars).background(p.bg2))
    }
}

/** "🔖 12:40 Angerfist – Riot  3 ›": the mark the position is in, how many there are. */
@Composable
private fun MarkLine(now: com.ruf790.artcore.mobile.logic.Bookmark?, count: Int, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp).clip(RoundedCornerShape(10.dp)).background(p.red.copy(alpha = 0.10f))
        .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_bookmark), null, tint = p.red, modifier = Modifier.size(16.dp))
        Text(when {
            now == null -> stringResource(R.string.marks)
            now.name.isEmpty() -> fmtTime(now.pos)
            else -> fmtTime(now.pos) + "  " + now.name
        }, color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
        Text("$count ›", color = p.text2, fontSize = 13.sp)
    }
}

/** "⏲ 23 min" / "⏲ end of track" while the sleep timer runs; a tap opens it. */
@Composable
private fun SleepChip(at: Long, endOfTrack: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    if (at <= 0 && !endOfTrack) return
    val left by produceState(at - SystemClock.elapsedRealtime(), at) {
        while (true) {
            value = at - SystemClock.elapsedRealtime()
            delay(1000)
        }
    }
    val text = if (endOfTrack) stringResource(R.string.sleep_end_short)
    else stringResource(R.string.sleep_left, fmtTime(left.coerceAtLeast(0L) / 1000.0))
    Row(Modifier.clip(RoundedCornerShape(12.dp)).background(p.red.copy(alpha = 0.14f)).clickable(onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_timer), null, tint = p.red, modifier = Modifier.size(14.dp))
        Text(" $text", color = p.red, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** "A-B": grey — off, "A" in red — A is set, "A-B" on red — the part plays round and round. */
@Composable
private fun AbChip(a: Double, b: Double, enabled: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val full = a >= 0 && b > a
    val text = if (a >= 0 && !full) "A–" else "A-B"
    Text(text, color = when {
        full -> Color.White
        a >= 0 -> p.red
        enabled -> p.text2
        else -> p.text2.copy(alpha = 0.4f)
    }, fontSize = 13.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(10.dp))
            .background(if (full) p.red else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp))
}

/** ⏺ for a station: "⏺ REC" — a tap starts a recording; while it records — red, its time and size, a tap stops. */
@Composable
private fun RecChip(rec: com.ruf790.artcore.mobile.engine.RecState?, onClick: () -> Unit) {
    val p = LocalPalette.current
    val time by produceState(0L, rec?.startedAt) {
        while (rec != null) {
            value = (System.currentTimeMillis() - rec.startedAt) / 1000
            delay(1000)
        }
    }
    val on = rec != null
    val tr = androidx.compose.animation.core.rememberInfiniteTransition(label = "rec")
    val pulse by tr.animateFloat(1f, 0.25f, androidx.compose.animation.core.infiniteRepeatable(
        androidx.compose.animation.core.tween<Float>(700), androidx.compose.animation.core.RepeatMode.Reverse), label = "dot")
    val blink = if (on) pulse else 1f
    Row(Modifier.padding(start = 6.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.red else p.bg2)
        .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background((if (on) Color.White else p.red).copy(alpha = blink)))
        val label = if (rec == null) stringResource(R.string.rec)
        else fmtTime(time.toDouble()) + " · " + com.ruf790.artcore.mobile.logic.fmtSize(rec.bytes)
        Text("  $label", color = if (on) Color.White else p.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}
