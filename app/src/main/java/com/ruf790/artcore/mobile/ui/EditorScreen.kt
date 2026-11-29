package com.ruf790.artcore.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.ruf790.artcore.mobile.R
import com.ruf790.artcore.mobile.logic.Playlist
import com.ruf790.artcore.mobile.logic.fmtTime
import kotlinx.coroutines.delay

private val ROW = 60.dp

/**
 * The order of a playlist by hand: drag a track by ≡ on the right; near the top or the bottom edge the list scrolls.
 * "Done" saves the order, ← leaves it as it was.
 */
@Composable
fun EditorScreen(pl: Playlist, onDone: (List<Long>) -> Unit, onCancel: () -> Unit) {
    val p = LocalPalette.current
    val items = remember(pl.id) { mutableStateListOf(*pl.tracks.toTypedArray()) }
    var dragId by remember { mutableStateOf<Long?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    var edge by remember { mutableFloatStateOf(0f) }        // −1 near the top, +1 near the bottom, 0 — none
    val rowPx = with(LocalDensity.current) { ROW.toPx() }
    val state = rememberLazyListState()

    /** Moves the dragged track while the finger is past half a row. */
    fun settle() {
        val id = dragId ?: return
        var i = items.indexOfFirst { it.id == id }
        while (offset > rowPx / 2 && i < items.size - 1) {
            items.add(i + 1, items.removeAt(i)); i++; offset -= rowPx
        }
        while (offset < -rowPx / 2 && i > 0) {
            items.add(i - 1, items.removeAt(i)); i--; offset += rowPx
        }
    }

    // the edge auto-scroll while dragging
    LaunchedEffect(dragId != null) {
        while (dragId != null) {
            if (edge != 0f) {
                val by = edge * rowPx / 4
                val used = state.scrollBy(by)
                offset += used
                settle()
            }
            delay(16)
        }
    }

    Column(Modifier.fillMaxSize().background(p.bg)) {
        StatusBarStrip()
        RedHeader(pl.name, onCancel, back = true) {
            Text(stringResource(R.string.done), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onDone(items.map { it.id }) }
                    .padding(horizontal = 14.dp, vertical = 10.dp))
        }
        Text(stringResource(R.string.reorder_hint), color = p.text2, fontSize = 13.sp,
            modifier = Modifier.fillMaxWidth().background(p.bg2).padding(horizontal = 16.dp, vertical = 10.dp))
        var listHeight by remember { mutableFloatStateOf(1f) }
        LazyColumn(state = state, modifier = Modifier.weight(1f).fillMaxWidth()
            .onSizeChanged { listHeight = it.height.toFloat() }) {
            itemsIndexed(items, key = { _, t -> t.id }) { i, t ->
                val dragging = t.id == dragId
                Row(
                    Modifier.fillMaxWidth().height(ROW).zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer { translationY = if (dragging) offset else 0f }
                        .then(if (dragging) Modifier.shadow(8.dp) else Modifier)
                        .background(if (dragging) p.playing else if (i % 2 == 0) p.bg else p.bg2.copy(alpha = 0.5f))
                        .padding(start = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${i + 1}", color = p.text2, fontSize = 13.sp, modifier = Modifier.width(36.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, color = p.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOf(t.artist, fmtTime(t.duration)).filter { it.isNotEmpty() }.joinToString(" · "),
                            color = p.text2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box(
                        Modifier.size(56.dp).pointerInput(t.id) {
                            detectDragGestures(
                                onDragStart = { dragId = t.id; offset = 0f; edge = 0f },
                                onDragEnd = { dragId = null; offset = 0f; edge = 0f },
                                onDragCancel = { dragId = null; offset = 0f; edge = 0f },
                            ) { change, amount ->
                                change.consume()
                                offset += amount.y
                                settle()
                                // where the finger is in the list: the row's top + its place in the row
                                val info = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == t.id }
                                val y = (info?.offset ?: 0) + offset + change.position.y
                                edge = when {
                                    y < rowPx -> -1f
                                    y > listHeight - rowPx -> 1f
                                    else -> 0f
                                }
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(R.drawable.ic_menu), stringResource(R.string.drag), tint = p.text2)
                    }
                }
            }
        }
        Spacer(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}
