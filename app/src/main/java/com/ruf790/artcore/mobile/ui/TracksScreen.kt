package com.ruf790.artcore.mobile.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import com.ruf790.artcore.mobile.logic.GroupBy
import com.ruf790.artcore.mobile.logic.MOST_PLAYED
import com.ruf790.artcore.mobile.logic.RECENT
import com.ruf790.artcore.mobile.logic.Status
import com.ruf790.artcore.mobile.logic.Track
import com.ruf790.artcore.mobile.logic.filterGroups
import com.ruf790.artcore.mobile.logic.fmtTime
import com.ruf790.artcore.mobile.logic.groupKey
import com.ruf790.artcore.mobile.logic.groups
import com.ruf790.artcore.mobile.logic.isVirtual
import com.ruf790.artcore.mobile.logic.summary
import com.ruf790.artcore.mobile.logic.techLine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the playlist screen asks the activity for (pickers, dialogs, sharing …). Defaults do nothing (screenshots). */
class LibraryUi(
    val onMenu: () -> Unit = {},
    val onOpenNow: () -> Unit = {},
    val onAddFolder: () -> Unit = {},
    val onAddFiles: () -> Unit = {},
    val onBrowse: () -> Unit = {},
    val onAddUrl: () -> Unit = {},
    val onImportPlaylist: () -> Unit = {},
    val onPlaylistUrl: () -> Unit = {},
    val onSort: () -> Unit = {},
    val onToggleGroup: (String) -> Unit = {},
    val onTrackInfo: (Track) -> Unit = {},
    val onSendTo: (List<Track>) -> Unit = {},
    val onShare: (List<Track>) -> Unit = {},
    val onRingtone: (Track) -> Unit = {},
    val onDeleteFiles: (List<Track>) -> Unit = {},
    val onQueue: () -> Unit = {},
    val overflow: List<Pair<String, () -> Unit>> = emptyList(),
)

/** A row of the list: a group header or a track. */
private sealed class Line {
    data class Head(val key: String, val group: Group, val collapsed: Boolean) : Line()
    data class Item(val key: String, val track: Track) : Line()
}

private fun lines(model: UiModel, tab: Int, query: String): List<Line> {
    val pl = model.playlists.firstOrNull { it.id == tab } ?: return emptyList()
    val out = mutableListOf<Line>()
    val by = if (isVirtual(tab)) GroupBy.NONE else model.groupBy
    val seen = HashMap<Long, Int>()
    filterGroups(groups(pl.tracks, by), query).forEachIndexed { i, g ->
        val k = groupKey(g)
        val closed = query.isBlank() && k in model.collapsed
        if (g.kind != "none") out += Line.Head("g$i|$k", g, closed)
        if (!closed) g.tracks.forEach { t ->
            // a key must be unique: a repeated track gets "#2" (the list crashed on it in 1.3.3)
            val n = (seen[t.id] ?: 0) + 1
            seen[t.id] = n
            out += Line.Item(if (n == 1) "t${t.id}" else "t${t.id}#$n", t)
        }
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
    ui: LibraryUi = LibraryUi(),
    showMini: Boolean = true,      // false next to the "Now playing" pane on wide screens
) {
    val p = LocalPalette.current
    val st = model.state
    val pl = model.playlists.firstOrNull { it.id == tab }
    var selected by remember(tab) { mutableStateOf<Set<Long>?>(null) }      // null — not selecting
    var searching by remember { mutableStateOf(false) }
    val sel = selected
    val list = remember(model.playlists, tab, query, model.groupBy, model.collapsed) { lines(model, tab, query) }
    val allTracks = pl?.tracks ?: emptyList()

    Column(Modifier.fillMaxSize().background(p.bg)) {
        StatusBarStrip()
        // the header: ☰, the name and "66 / 6:02:30 / 2,36 GB"; while selecting: ✕ and "Selected: 12"
        Row(Modifier.fillMaxWidth().height(64.dp).background(p.red).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (sel != null) HeaderIcon(R.drawable.ic_close, stringResource(R.string.close)) { selected = null }
            else HeaderIcon(R.drawable.ic_menu, stringResource(R.string.menu), onClick = ui.onMenu)
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                val title = when {
                    sel != null -> stringResource(R.string.selected_n, sel.size)
                    isVirtual(tab) -> pl?.name ?: ""
                    else -> stringResource(R.string.app_name)
                }
                Text(title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                if (pl != null) {
                    val chosen = if (sel != null) allTracks.filter { it.id in sel } else allTracks
                    Text(summary(chosen), color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, maxLines = 1)
                }
            }
        }
        val items = model.playlists.filter { it.id >= 0 }
        if (items.size > 1 && !isVirtual(tab) && sel == null) {
            val selIdx = items.indexOfFirst { it.id == tab }.coerceAtLeast(0)
            PrimaryScrollableTabRow(
                selectedTabIndex = selIdx,
                containerColor = p.red,
                contentColor = Color.White,
                edgePadding = 8.dp,
                divider = {},
                indicator = {
                    TabRowDefaults.PrimaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(selIdx, matchContentSize = false),
                        width = 64.dp, height = 3.dp, color = Color.White,
                    )
                },
            ) {
                items.forEachIndexed { i, x ->
                    Tab(selected = i == selIdx, onClick = { onTab(x.id) }, selectedContentColor = Color.White,
                        unselectedContentColor = Color.White.copy(alpha = 0.72f),
                        text = { Text(x.name, fontWeight = if (i == selIdx) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis) })
                }
            }
        }
        model.scan?.let { ScanBanner(it.folder, it.found) }
        if ((searching || query.isNotEmpty()) && sel == null) SearchField(query, onQuery, focus = searching && query.isEmpty())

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
                    EmptyPlaylist(ui.onAddFolder, Modifier.align(Alignment.Center))
                }
            }
            // an empty list on top would take the taps of the "Add folder" button: no list when empty
            if (list.isNotEmpty()) LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
                items(list, key = { when (it) { is Line.Head -> it.key; is Line.Item -> it.key } }) { r ->
                    when (r) {
                        is Line.Head -> GroupHead(r.group, r.collapsed, sel != null,
                            checked = sel != null && r.group.tracks.all { it.id in sel },
                            onClick = {
                                if (sel != null) {
                                    val ids = r.group.tracks.map { it.id }
                                    selected = if (ids.all { it in sel }) sel - ids.toSet() else sel + ids
                                } else {
                                    ui.onToggleGroup(groupKey(r.group))
                                }
                            },
                            onChevron = { ui.onToggleGroup(groupKey(r.group)) })
                        is Line.Item -> {
                            val t = r.track
                            val fav = t.id in model.stats.favorites
                            TrackRow(t, covers, model.techLine,
                                playing = playingId == t.id,
                                paused = st.status == Status.PAUSE,
                                selecting = sel != null,
                                checked = sel != null && t.id in sel,
                                onClick = {
                                    if (sel != null) selected = if (t.id in sel) sel - t.id else sel + t.id
                                    else actions.play(tab, t.id)
                                },
                                onLongClick = { if (sel == null) selected = setOf(t.id) },
                                trailing = if (tab == MOST_PLAYED) "×" + (model.stats.plays[t.id]?.count ?: 0) else null,
                                favorite = fav,
                                menu = trackMenu(t, tab, fav, actions, ui))
                        }
                    }
                }
            }
            if (playingHidden && sel == null) {
                RoundButton(R.drawable.ic_note, stringResource(R.string.to_playing), 48.dp, p.red, Color.White, 22.dp,
                    Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
                    scope.launch { state.animateScrollToItem(target(playingIdx)) }
                }
            }
        }
        if (showMini) MiniPlayer(model, covers, position, actions, ui.onOpenNow)
        // the bottom bar, AIMP style
        if (sel != null) {
            val chosen = allTracks.filter { it.id in sel }
            BottomBar {
                BarIcon(R.drawable.ic_select_all, stringResource(R.string.select_all)) {
                    selected = if (sel.size == allTracks.size) emptySet() else allTracks.map { it.id }.toSet()
                }
                BarIcon(R.drawable.ic_swap, stringResource(R.string.invert_selection)) {
                    selected = allTracks.map { it.id }.filter { it !in sel }.toSet()
                }
                Spacer(Modifier.weight(1f))
                BarIcon(R.drawable.ic_delete, stringResource(R.string.remove_from_playlist), enabled = sel.isNotEmpty()) {
                    actions.removeMany(tab, sel)
                    selected = null
                }
                BarMenu(R.drawable.ic_more, stringResource(R.string.more), enabled = sel.isNotEmpty(), items = listOf(
                    stringResource(R.string.play) to { actions.playList(chosen); selected = null },
                    stringResource(R.string.add_to_queue) to { actions.enqueue(chosen); selected = null },
                    stringResource(R.string.play_next) to { actions.playNext(chosen); selected = null },
                    stringResource(R.string.favorite) to {
                        chosen.filter { it.id !in model.stats.favorites }.forEach { actions.toggleFavorite(it) }
                        selected = null
                    },
                    stringResource(R.string.send_to_playlist) to { ui.onSendTo(chosen); selected = null },
                    stringResource(R.string.share) to { ui.onShare(chosen.filter { !it.stream }) },
                    stringResource(R.string.delete_files) to { ui.onDeleteFiles(chosen.filter { !it.stream }); selected = null },
                ))
            }
        } else {
            BottomBar {
                BarMenu(R.drawable.ic_add, stringResource(R.string.add), items = listOf(
                    stringResource(R.string.add_folder) to ui.onAddFolder,
                    stringResource(R.string.add_files) to ui.onAddFiles,
                    stringResource(R.string.browse_folders) to ui.onBrowse,
                    stringResource(R.string.add_url) to ui.onAddUrl,
                    stringResource(R.string.m3u_import) to ui.onImportPlaylist,
                    stringResource(R.string.playlist_url) to ui.onPlaylistUrl,
                ))
                BarIcon(R.drawable.ic_checklist, stringResource(R.string.select), enabled = allTracks.isNotEmpty()) {
                    selected = emptySet()
                }
                BarIcon(R.drawable.ic_sort, stringResource(R.string.sort), enabled = allTracks.size > 1 && !isVirtual(tab),
                    onClick = ui.onSort)
                Spacer(Modifier.weight(1f))
                BarIcon(R.drawable.ic_search, stringResource(R.string.search), enabled = allTracks.isNotEmpty()) {
                    if (searching || query.isNotEmpty()) {
                        onQuery("")
                        searching = false
                    } else {
                        searching = true
                    }
                }
                BarMenu(R.drawable.ic_more, stringResource(R.string.more), items = ui.overflow)
            }
        }
        Spacer(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars).background(p.red))
    }
}

/** The ⋮ menu of a track (AIMP's): play, info, queue, ★, share, send to a playlist, ringtone, remove, delete. */
@Composable
private fun trackMenu(t: Track, tab: Int, fav: Boolean, actions: Actions, ui: LibraryUi): List<Pair<String, () -> Unit>> {
    val removeLabel = when (tab) {
        FAVORITES -> null
        RECENT, MOST_PLAYED -> stringResource(R.string.remove_from_history)
        else -> stringResource(R.string.remove_from_playlist)
    }
    return listOfNotNull(
        stringResource(R.string.play) to { actions.play(tab, t.id) },
        stringResource(R.string.track_info) to { ui.onTrackInfo(t) },
        stringResource(R.string.add_to_queue) to { actions.enqueue(listOf(t)) },
        stringResource(R.string.play_next) to { actions.playNext(t) },
        stringResource(R.string.queue) to ui.onQueue,
        stringResource(if (fav) R.string.unfavorite else R.string.favorite) to { actions.toggleFavorite(t) },
        if (!t.stream) stringResource(R.string.share) to { ui.onShare(listOf(t)) } else null,
        stringResource(R.string.send_to_playlist) to { ui.onSendTo(listOf(t)) },
        if (!t.stream && !t.cue) stringResource(R.string.ringtone) to { ui.onRingtone(t) } else null,
        removeLabel?.let { it to { actions.remove(tab, t.id) } },
        if (!t.stream) stringResource(R.string.delete_file) to { ui.onDeleteFiles(listOf(t)) } else null,
    )
}

/** The red bar at the bottom. */
@Composable
private fun BottomBar(content: @Composable RowScope.() -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().height(56.dp).background(p.red).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically) { content() }
}

@Composable
private fun BarIcon(icon: Int, desc: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), desc, tint = Color.White.copy(alpha = if (enabled) 1f else 0.4f), modifier = Modifier.size(26.dp))
    }
}

@Composable
private fun BarMenu(icon: Int, desc: String, items: List<Pair<String, () -> Unit>>, enabled: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    Box {
        BarIcon(icon, desc, enabled = enabled && items.isNotEmpty()) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEach { (label, act) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { open = false; act() })
            }
        }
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
private fun SearchField(query: String, onQuery: (String) -> Unit, focus: Boolean) {
    val p = LocalPalette.current
    val fr = remember { FocusRequester() }
    LaunchedEffect(focus) { if (focus) runCatching { fr.requestFocus() } }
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

/** A group: its name in red, the details, the number of tracks and ⌄⌃ (a tap folds it). */
@Composable
private fun GroupHead(g: Group, collapsed: Boolean, selecting: Boolean, checked: Boolean, onClick: () -> Unit, onChevron: () -> Unit) {
    val p = LocalPalette.current
    val title = when (g.kind) {
        "radio" -> stringResource(R.string.group_radio)
        else -> g.title.ifEmpty { stringResource(if (g.kind == "artist") R.string.unknown_artist else R.string.group_files) }
    }
    val sub = when (g.kind) {
        "album" -> listOf(g.artist, g.year).filter { it.isNotEmpty() }.joinToString(" · ")
        "artist", "folder" -> fmtTime(g.tracks.sumOf { it.duration })
        else -> ""
    }
    Row(Modifier.fillMaxWidth().background(p.bg).clickable(onClick = onClick)
        .padding(start = if (selecting) 8.dp else 16.dp, end = 4.dp, top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (selecting) CheckIcon(checked, Modifier.padding(end = 8.dp))
        Column(Modifier.weight(1f)) {
            Text(title.uppercase(), color = p.red, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (sub.isNotEmpty()) Text(sub, color = p.text2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("${g.tracks.size}", color = p.red, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp))
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onChevron), contentAlignment = Alignment.Center) {
            Icon(painterResource(if (collapsed) R.drawable.ic_expand_more else R.drawable.ic_expand_less),
                stringResource(if (collapsed) R.string.expand else R.string.collapse), tint = p.red, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
private fun CheckIcon(checked: Boolean, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Icon(painterResource(if (checked) R.drawable.ic_checkbox else R.drawable.ic_checkbox_blank), null,
        tint = if (checked) p.red else p.text2, modifier = modifier.size(26.dp))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackRow(t: Track, covers: Covers, tech: Boolean, playing: Boolean, paused: Boolean, selecting: Boolean, checked: Boolean,
                     onClick: () -> Unit, onLongClick: () -> Unit, menu: List<Pair<String, () -> Unit>>,
                     trailing: String? = null, favorite: Boolean = false) {
    val p = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(if (playing) p.playing else if (checked) p.bg2 else p.bg)
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Row(Modifier.fillMaxWidth().padding(start = if (selecting) 8.dp else 16.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (selecting) CheckIcon(checked, Modifier.padding(end = 8.dp))
            CoverBox(if (t.stream) null else covers.get(t, 128), Modifier.size(44.dp), stream = t.stream)
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 6.dp)) {
                val head = if (tech) {
                    (if (t.number > 0) "${t.number}. " else "") +
                        (if (t.artist.isNotEmpty() && !t.stream) "${t.artist} - " else "") + t.title
                } else t.title
                Text(head, color = if (playing) p.red else p.text, fontSize = 15.sp,
                    fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                val sub = if (tech) techLine(t)
                else listOf(t.artist, t.ext.uppercase() + if (t.cue) " · CUE" else "").filter { it.isNotEmpty() }.joinToString(" · ")
                if (sub.isNotEmpty()) {
                    Text(sub, color = p.text2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (favorite) {
                Icon(painterResource(R.drawable.ic_star), stringResource(R.string.favorite), tint = p.red,
                    modifier = Modifier.padding(end = 6.dp).size(15.dp))
            }
            when {
                playing -> Equalizer(!paused, p.red)
                trailing != null -> Text(trailing, color = p.red, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                t.stream -> Text(stringResource(R.string.live_short), color = p.red, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                t.duration > 0 -> Text(fmtTime(t.duration), color = p.text2, fontSize = 13.sp)
            }
            if (!selecting) {
                Box {
                    Box(Modifier.size(width = 40.dp, height = 44.dp).clickable { open = true }, contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_more), stringResource(R.string.more), tint = p.text2,
                            modifier = Modifier.size(22.dp))
                    }
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        Text(t.title, color = p.text2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).width(220.dp))
                        menu.forEach { (label, act) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = { open = false; act() })
                        }
                    }
                }
            } else {
                Spacer(Modifier.width(12.dp))
            }
        }
        HorizontalDivider(Modifier.padding(start = 72.dp), thickness = 0.5.dp, color = p.line)
    }
}

/**
 * The player at the bottom (AIMP style, in the ArtCore red): cover, title, "artist · album", ⏮ ⏯ ⏭; a thin white
 * progress line on top. A tap opens "Now playing".
 */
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
    val dark = androidx.compose.ui.graphics.lerp(p.red, Color.Black, 0.18f)
    Column(Modifier.fillMaxWidth().background(p.red).clickable(onClick = onOpen)) {
        Box(Modifier.fillMaxWidth().height(3.dp).background(dark)) {
            val frac = if (st.duration <= 0) (if (t.stream) 1f else 0f) else (pos / st.duration).toFloat().coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth(frac).height(3.dp).background(Color.White.copy(alpha = 0.9f)))
        }
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            CoverBox(if (t.stream) null else covers.get(t, 128), Modifier.size(48.dp), stream = t.stream, live = t.stream && playing)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                val title = if (t.stream && st.onAir.isNotEmpty()) st.onAir else t.title
                Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                val l2 = if (t.stream) t.title else t.artist
                if (l2.isNotEmpty() && l2 != title) {
                    Text(l2, color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val l3 = if (t.stream) stringResource(R.string.live_short)
                else listOf(t.album, "${fmtTime(pos)} / ${fmtTime(st.duration)}").filter { it.isNotEmpty() }.joinToString(" · ")
                Text(l3, color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            RoundButton(R.drawable.ic_prev, stringResource(R.string.prev), 42.dp, Color.Transparent, Color.White, 26.dp) {
                actions.prev()
            }
            RoundButton(if (playing) R.drawable.ic_pause else R.drawable.ic_play,
                stringResource(if (playing) R.string.pause else R.string.play), 50.dp, Color.White, p.red, 30.dp) {
                actions.playPause()
            }
            RoundButton(R.drawable.ic_next, stringResource(R.string.next), 42.dp, Color.Transparent, Color.White, 26.dp) {
                actions.next()
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = dark)
    }
}
