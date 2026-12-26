package com.ruf790.artcore.mobile.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruf790.artcore.mobile.logic.Swipe
import com.ruf790.artcore.mobile.logic.swipeOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How far the cover (sideways) and the whole screen (down) are pulled now, px; the "±10 s" badge. */
@Stable
class PlayerPull {
    val x = Animatable(0f)
    val y = Animatable(0f)
    /** +1 / −1: the side of the last double tap; [jumps] counts them (the badge shows again). */
    var side by mutableIntStateOf(0)
    var jumps by mutableIntStateOf(0)
    var width by mutableFloatStateOf(1f)
}

/**
 * The gestures of "Now playing" on the cover and the title: a swipe to the side — the next / the previous track,
 * down — [onClose] (null — this screen cannot be closed), a double tap on the right / left half — 10 s on / back.
 */
fun Modifier.playerGestures(pull: PlayerPull, onNext: (() -> Unit)?, onPrev: (() -> Unit)?, onJump: ((Int) -> Unit)?,
                            onClose: (() -> Unit)?): Modifier = composed {
    val scope = rememberCoroutineScope()
    val next by rememberUpdatedState(onNext)
    val prev by rememberUpdatedState(onPrev)
    val jump by rememberUpdatedState(onJump)
    val close by rememberUpdatedState(onClose)
    onSizeChanged { pull.width = it.width.toFloat().coerceAtLeast(1f) }
        .pointerInput(Unit) {
            detectTapGestures(onDoubleTap = { o ->
                val j = jump ?: return@detectTapGestures
                pull.side = if (o.x >= pull.width / 2) 1 else -1
                pull.jumps++
                j(pull.side)
            })
        }
        .pointerInput(Unit) {
            var dx = 0f
            var dy = 0f
            var sideways: Boolean? = null
            fun back() {
                scope.launch { pull.x.animateTo(0f, tween(180)) }
                scope.launch { pull.y.animateTo(0f, tween(180)) }
            }
            detectDragGestures(
                onDragStart = { dx = 0f; dy = 0f; sideways = null },
                onDragCancel = { back() },
                onDragEnd = {
                    val s = if (sideways == true) swipeOf(dx, 0f, 72.dp.toPx(), 110.dp.toPx())
                    else swipeOf(0f, dy, 72.dp.toPx(), 110.dp.toPx())
                    val act = when (s) {
                        Swipe.NEXT -> next
                        Swipe.PREV -> prev
                        else -> null
                    }
                    when {
                        s == Swipe.CLOSE && close != null -> close?.invoke()
                        act != null -> scope.launch {
                            // the cover goes out on one side, the new one comes in on the other
                            val out = if (s == Swipe.NEXT) -pull.width else pull.width
                            pull.x.animateTo(out, tween(120))
                            act()
                            pull.x.snapTo(-out)
                            pull.x.animateTo(0f, tween(180))
                        }
                        else -> back()
                    }
                },
            ) { change, d ->
                change.consume()
                dx += d.x
                dy += d.y
                // the first movement chooses: sideways or down
                val side = sideways ?: (kotlin.math.abs(dx) > kotlin.math.abs(dy)).also { sideways = it }
                if (side) {
                    // nowhere to go: it moves a little and comes back
                    val k = if ((dx < 0 && next == null) || (dx > 0 && prev == null)) 0.2f else 1f
                    scope.launch { pull.x.snapTo(dx * k) }
                } else if (close != null) {
                    scope.launch { pull.y.snapTo(dy.coerceAtLeast(0f)) }
                }
            }
        }
}

/** "+10 s" / "−10 s" for a moment on the side of the double tap. */
@Composable
fun BoxScope.JumpBadge(pull: PlayerPull, plus: String, minus: String) {
    var on by remember { mutableStateOf(false) }
    LaunchedEffect(pull.jumps) {
        if (pull.jumps == 0) return@LaunchedEffect
        on = true
        delay(650)
        on = false
    }
    if (!on) return
    Box(Modifier.align(if (pull.side > 0) Alignment.CenterEnd else Alignment.CenterStart).padding(28.dp)) {
        Text(if (pull.side > 0) plus else minus, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xB3000000)).padding(horizontal = 16.dp, vertical = 10.dp))
    }
}
