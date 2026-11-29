package com.ruf790.artcore.mobile.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruf790.artcore.mobile.R
import com.ruf790.artcore.mobile.logic.FAVORITES
import com.ruf790.artcore.mobile.logic.Group
import com.ruf790.artcore.mobile.logic.MOST_PLAYED
import com.ruf790.artcore.mobile.logic.RECENT
import com.ruf790.artcore.mobile.logic.isVirtual
import com.ruf790.artcore.mobile.logic.matches
import com.ruf790.artcore.mobile.logic.Status
import com.ruf790.artcore.mobile.logic.Track
import com.ruf790.artcore.mobile.logic.filterGroups
import com.ruf790.artcore.mobile.logic.fmtTime
import com.ruf790.artcore.mobile.logic.groups
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A row of the list: an album header or a track. */
private sealed class Line {
    data class Head(val key: String, val group: Group) : Line()
    data class Item(val key: String, val track: Track) : Line()
}

private fun lines(model: UiModel, tab: Int, query: String): List<Line> {
    val pl = model.playlists.firstOrNull { it.id == tab } ?: return emptyList()
    val out = mutableListOf<Line>()
    if (isVirtual(tab)) {                           // ★ / history: one flat list, no album headers
        pl.tracks.filter { matches(it, query) }.forEach { out += Line.Item("t${it.id}", it) }
        return out
    }
    filterGroups(groups(pl.tracks), query).forEachIndexed { i, g ->
        out += Line.Head("g$i", g)
        g.tracks.forEach { t -> out += Line.Item("t${t.id}", t) }
    }
    return out
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TracksScreen(
    model: UiModel,
    covers: Covers,
    position: () -> Double,
    actions: Actions,
    tab: Int,
    onTab: (Int) -> Unit,
    query: String,
    onQuery: (String) -> Unit,
    onMenu: () -> Unit,
    onOpenNow: () -> Unit,
    onAddFolder: () -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    overflow: List<Pair<String, () -> Unit>>,
    showMini: Boolean = true,      // false next to the "Now playing" pane on wide screens
) {
    val p = LocalPalette.current
    val st = model.state
    Column(Modifier.fillMaxSize().background(p.bg)) {
        StatusBarStrip()
        val virtualName = if (isVirtual(tab)) model.playlists.firstOrNull { it.id == tab }?.name else null
        RedHeader(virtualName ?: stringResource(R.string.app_name), onMenu) {
            HeaderIcon(R.drawable.ic_add, stringResource(R.string.add_folder), onClick = onAddFolder)
            Overflow(overflow)
        }
        val items = model.playlists.filter { it.id >= 0 }
        if (items.size > 1 && !isVirtual(tab)) {
            val sel = items.indexOfFirst { it.id == tab }.coerceAtLeast(0)
            PrimaryScrollableTabRow(
                selectedTabIndex = sel,
                containerColor = p.red,
                contentColor = Color.White,
                edgePadding = 8.dp,
                divider = {},
                indicator = {
                    TabRowDefaults.PrimaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(sel, matchContentSize = false),
                        width = 64.dp, height = 3.dp, color = Color.White,
                    )
                },
            ) {
                items.forEachIndexed { i, pl ->
                    Tab(selected = i == sel, onClick = { onTab(pl.id) }, selectedContentColor = Color.White,
                        unselectedContentColor = Color.White.copy(alpha = 0.72f),
                        text = { Text(pl.name, fontWeight = if (i == sel) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis) })
                }
            }
        }
        model.scan?.let { ScanBanner(it.folder, it.found) }
        val pl = model.playlists.firstOrNull { it.id == tab }
        if (pl != null && pl.tracks.isNotEmpty()) {
            SearchField(query, onQuery)
            Text(pluralStringResource(R.plurals.tracks_n, pl.tracks.size, pl.tracks.size) + " · " + fmtTime(pl.duration),
                color = p.text2, fontSize = 12.sp, modifier = Modifier.padding(start = 16.dp, bottom = 2.dp))
        }
        val list = remember(model.playlists, tab, query) { lines(model, tab, query) }
        val state = rememberLazyListState()
        val scope = rememberCoroutineScope()
        val playingId = st.track?.id.takeIf { st.status != Status.STOP && st.playlist == tab }
        val playingIdx = remember(list, playingId) {
            if (playingId == null) -1 else list.indexOfFirst { it is Line.Item && it.track.id == playingId }
        }
        val target = { i: Int -> (i - 2).coerceAtLeast(0) }
        LaunchedEffect(tab, query.isEmpty(), playingIdx >= 0) {
            if (query.isEmpty() && playingIdx >= 0) state.scrollToItem(target(playingIdx))
        }
        // the next track starts: follow it, but only if the one before was on the screen
        var lastIdx by remember { mutableIntStateOf(-1) }
        LaunchedEffect(playingIdx) {
            val prev = lastIdx
            lastIdx = playingIdx
            if (playingIdx < 0 || prev < 0 || prev == playingIdx) return@LaunchedEffect
            if (state.layoutInfo.visibleItemsInfo.any { it.index == prev }) state.animateScrollToItem(target(playingIdx))
        }
        val playingHidden by remember(playingIdx) {
            derivedStateOf { playingIdx >= 0 && state.layoutInfo.visibleItemsInfo.none { it.index == playingIdx } }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (list.isEmpty()) {
                if (query.isNotBlank()) {
                    Text(stringResource(R.string.no_results), color = p.text2, modifier = Modifier.align(Alignment.Center))
                } else if (isVirtual(tab)) {
                    Text(stringResource(if (tab == FAVORITES) R.string.no_favorites else R.string.no_history), color = p.text2,
                        textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(32.dp))
                } else if (model.scan == null) {
                    EmptyPlaylist(onAddFolder, Modifier.align(Alignment.Center))
                }
            }
            // 1.0.0: an empty list on top took the taps of the "Add folder" button under it — no list when empty
            if (list.isNotEmpty()) LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
                items(list, key = { when (it) { is Line.Head -> it.key; is Line.Item -> it.key } }) { r ->
                    when (r) {
                        is Line.Head -> GroupHead(r.group)
                        is Line.Item -> {
                            val fav = r.track.id in model.stats.favorites
                            TrackRow(r.track, covers,
                                playing = playingId == r.track.id,
                                paused = st.status == Status.PAUSE,
                                onClick = { actions.play(tab, r.track.id) },
                                trailing = if (tab == MOST_PLAYED) "×" + (model.stats.plays[r.track.id]?.count ?: 0) else null,
                                favorite = fav,
                                menu = listOfNotNull(
                                    stringResource(R.string.play_next) to { actions.playNext(r.track) },
                                    stringResource(if (fav) R.string.unfavorite else R.string.favorite) to { actions.toggleFavorite(r.track) },
                                    stringResource(R.string.add_to_playlist) to { onAddToPlaylist(r.track) },
                                    when (tab) {
                                        FAVORITES -> null
                                        RECENT, MOST_PLAYED -> stringResource(R.string.remove_from_history) to { actions.remove(tab, r.track.id) }
                                        else -> stringResource(R.string.remove_from_playlist) to { actions.remove(tab, r.track.id) }
                                    },
                                ))
                        }
                    }
                }
            }
            if (playingHidden) {
                RoundButton(R.drawable.ic_note, stringResource(R.string.to_playing), 48.dp, p.red, Color.White, 22.dp,
                    Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
                    scope.launch { state.animateScrollToItem(target(playingIdx)) }
                }
            }
        }
        if (showMini) MiniPlayer(model, covers, position, actions, onOpenNow)
        Spacer(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars).background(p.bg))
    }
}

@Composable
private fun EmptyPlaylist(onAddFolder: () -> Unit, modifier: Modifier) {
    val p = LocalPalette.current
    Column(modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CoverBox(null, Modifier.size(96.dp), corner = 48.dp, iconSize = 44.dp)
        Spacer(Modifier.height(18.dp))
        Text(stringResource(R.string.empty_title), color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center)
        Text(stringResource(R.string.empty_text), color = p.text2, fontSize = 14.sp, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(20.dp))
        Row(Modifier.clip(RoundedCornerShape(24.dp)).background(p.red).clickable(onClick = onAddFolder)
            .padding(horizontal = 22.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_folder), null, tint = Color.White, modifier = Modifier.size(20.dp))
            Text("  " + stringResource(R.string.add_folder), color = Color.White, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ScanBanner(folder: String, found: Int) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().background(p.bg2)) {
        LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = p.red, trackColor = p.line)
        Text(stringResource(R.string.scanning, found) + if (folder.isNotEmpty()) " · $folder" else "",
            color = p.text2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    val p = LocalPalette.current
    val fr = remember { FocusRequester() }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).clip(RoundedCornerShape(10.dp))
            .background(p.bg2).padding(horizontal = 12.dp).height(42.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_search), null, tint = p.text2, modifier = Modifier.size(20.dp))
        Box(Modifier.weight(1f).padding(start = 10.dp)) {
            if (query.isEmpty()) Text(stringResource(R.string.search_hint), color = p.text2, fontSize = 15.sp, maxLines = 1)
            BasicTextField(query, onQuery, singleLine = true, modifier = Modifier.fillMaxWidth().focusRequester(fr),
                textStyle = TextStyle(color = p.text, fontSize = 15.sp), cursorBrush = SolidColor(p.red),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search))
        }
        if (query.isNotEmpty()) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close), tint = p.text2,
                modifier = Modifier.size(20.dp).clickable { onQuery("") })
        }
    }
}

@Composable
private fun GroupHead(g: Group) {
    val p = LocalPalette.current
    val title = g.title.ifEmpty { stringResource(R.string.group_files) }
    val sub = if (g.kind == "album") listOf(g.artist, g.year).filter { it.isNotEmpty() }.joinToString(" · ") else ""
    Row(Modifier.fillMaxWidth().background(p.bg).padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Bottom) {
        Text(title.uppercase(), color = p.red, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (sub.isNotEmpty()) {
            Text("  ·  $sub", color = p.text2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackRow(t: Track, covers: Covers, playing: Boolean, paused: Boolean, onClick: () -> Unit,
                     menu: List<Pair<String, () -> Unit>>, trailing: String? = null, favorite: Boolean = false) {
    val p = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    Box {
        Column(Modifier.fillMaxWidth().background(if (playing) p.playing else p.bg)
            .combinedClickable(onClick = onClick, onLongClick = { open = true })) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CoverBox(covers.get(t, 128), Modifier.size(44.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(t.title, color = if (playing) p.red else p.text, fontSize = 16.sp,
                        fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                    val sub = listOf(t.artist, t.ext.uppercase() + if (t.cue) " · CUE" else "").filter { it.isNotEmpty() }.joinToString(" · ")
                    if (sub.isNotEmpty()) {
                        Text(sub, color = p.text2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (favorite) {
                    Icon(painterResource(R.drawable.ic_star), stringResource(R.string.favorite), tint = p.red,
                        modifier = Modifier.padding(end = 8.dp).size(16.dp))
                }
                if (playing) {
                    Equalizer(!paused, p.red)
                } else if (trailing != null) {
                    Text(trailing, color = p.red, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                } else if (t.duration > 0) {
                    Text(fmtTime(t.duration), color = p.text2, fontSize = 13.sp)
                }
            }
            HorizontalDivider(Modifier.padding(start = 72.dp), thickness = 0.5.dp, color = p.line)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(t.title, color = p.text2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            menu.forEach { (label, act) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { open = false; act() })
            }
        }
    }
}

/** The panel at the bottom: cover, title, "artist · 1:54 / 5:02", ⏹ and the red ⏯; a thin red progress line on top. */
@Composable
fun MiniPlayer(model: UiModel, covers: Covers, position: () -> Double, actions: Actions, onOpen: () -> Unit) {
    val p = LocalPalette.current
    val st = model.state
    val t = st.track ?: return
    val pos by produceState(position(), st) {
        while (true) {
            value = position()
            delay(250)
        }
    }
    val playing = st.status == Status.PLAY
    Column(Modifier.fillMaxWidth().background(p.bg).clickable(onClick = onOpen)) {
        HorizontalDivider(thickness = 0.5.dp, color = p.line)
        Box(Modifier.fillMaxWidth().height(2.dp).background(p.line)) {
            val frac = if (st.duration <= 0) 0f else (pos / st.duration).toFloat().coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth(frac).height(2.dp).background(p.red))
        }
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CoverBox(covers.get(t, 128), Modifier.size(46.dp))
            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                Text(t.title, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                val line = listOf(t.artist, "${fmtTime(pos)} / ${fmtTime(st.duration)}").filter { it.isNotEmpty() }
                    .joinToString(" · ")
                Text(line, color = p.text2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            RoundButton(R.drawable.ic_stop, stringResource(R.string.stop), 40.dp, Color.Transparent, p.text, 24.dp) {
                actions.stop()
            }
            RoundButton(if (playing) R.drawable.ic_pause else R.drawable.ic_play,
                stringResource(if (playing) R.string.pause else R.string.play), 48.dp, p.red, Color.White, 28.dp) {
                actions.playPause()
            }
        }
    }
}
