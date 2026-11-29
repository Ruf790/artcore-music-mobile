package com.ruf790.artcore.mobile.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruf790.artcore.mobile.R
import com.ruf790.artcore.mobile.lib.FsEntry
import com.ruf790.artcore.mobile.logic.GroupBy
import com.ruf790.artcore.mobile.logic.PlayStat
import com.ruf790.artcore.mobile.logic.Playlist
import com.ruf790.artcore.mobile.logic.Track
import com.ruf790.artcore.mobile.logic.fmtSize
import com.ruf790.artcore.mobile.logic.fmtTime
import com.ruf790.artcore.mobile.logic.isUrl
import com.ruf790.artcore.mobile.logic.summary
import com.ruf790.artcore.mobile.logic.techLine
import java.text.DateFormat
import java.util.Date
import java.util.Locale

// ───────────── the queue ─────────────

/** "Queue…": what plays before the playlist goes on; a tap plays it now, ✕ removes, ↑ moves up. */
@Composable
fun QueueScreen(queue: List<Track>, covers: Covers, actions: Actions, onBack: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().background(p.bg)) {
        StatusBarStrip()
        RedHeader(stringResource(R.string.queue), onBack, back = true) {
            if (queue.isNotEmpty()) {
                Text(stringResource(R.string.clear), color = Color.White, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { actions.clearQueue() }
                        .padding(horizontal = 14.dp, vertical = 10.dp))
            }
        }
        Text(stringResource(R.string.queue_hint), color = p.text2, fontSize = 13.sp,
            modifier = Modifier.fillMaxWidth().background(p.bg2).padding(horizontal = 16.dp, vertical = 10.dp))
        if (queue.isEmpty()) {
            Text(stringResource(R.string.queue_empty), color = p.text2, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(32.dp))
        }
        LazyColumn(Modifier.weight(1f)) {
            itemsIndexed(queue, key = { i, t -> "$i-${t.id}" }) { i, t ->
                Row(Modifier.fillMaxWidth().clickable { actions.playFromQueue(i) }.padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", color = p.red, fontWeight = FontWeight.Bold, modifier = Modifier.width(30.dp))
                    CoverBox(if (t.stream) null else covers.get(t, 128), Modifier.size(40.dp), stream = t.stream)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(t.title, color = p.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOf(t.artist, if (t.duration > 0) fmtTime(t.duration) else "").filter { it.isNotEmpty() }
                            .joinToString(" · "), color = p.text2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (i > 0) HeaderIcon(R.drawable.ic_up, stringResource(R.string.move_up), tint = p.text2) { actions.moveInQueue(i, i - 1) }
                    HeaderIcon(R.drawable.ic_close, stringResource(R.string.remove), tint = p.text2) { actions.removeFromQueue(i) }
                }
                HorizontalDivider(Modifier.padding(start = 86.dp), thickness = 0.5.dp, color = p.line)
            }
        }
        Spacer(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

// ───────────── the folder browser ─────────────

/**
 * AIMP's file browser over the folders the app may read: the added folders on top (★), inside — sub-folders and
 * audio files with ticks; "Add" puts the ticked ones into the playlist. ＋ in the header grants a new folder.
 */
@Composable
fun FolderBrowser(
    roots: List<Pair<Uri, String>>,
    list: suspend (Uri, String) -> List<FsEntry>,
    onAdd: (Uri, String, List<FsEntry>) -> Unit,
    onGrant: () -> Unit,
    onBack: () -> Unit,
) {
    val p = LocalPalette.current
    // where we are: the tree, then the folder chain (docId, name)
    var tree by remember { mutableStateOf<Uri?>(null) }
    var chain by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    var entries by remember { mutableStateOf<List<FsEntry>?>(null) }
    var picked by remember { mutableStateOf(setOf<String>()) }
    val here = chain.lastOrNull()
    LaunchedEffect(tree, here) {
        val t = tree
        entries = null
        picked = emptySet()
        entries = if (t != null && here != null) list(t, here.first) else emptyList()
    }
    fun up() {
        if (chain.size > 1) chain = chain.dropLast(1) else { tree = null; chain = emptyList() }
    }
    androidx.activity.compose.BackHandler(enabled = tree != null) { up() }
    Column(Modifier.fillMaxSize().background(p.bg)) {
        StatusBarStrip()
        Row(Modifier.fillMaxWidth().height(64.dp).background(p.red).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            HeaderIcon(R.drawable.ic_back, stringResource(R.string.back)) { if (tree != null) up() else onBack() }
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text(here?.second?.substringAfterLast('/') ?: stringResource(R.string.browse_folders), color = Color.White,
                    fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (here != null) here.second else stringResource(R.string.browse_hint), color = Color.White.copy(alpha = 0.85f),
                    fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            HeaderIcon(R.drawable.ic_add, stringResource(R.string.add_folder), onClick = onGrant)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (tree == null) {
                LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(roots, key = { _, r -> r.first.toString() }) { _, (uri, name) ->
                        FsRow(R.drawable.ic_folder, name, stringResource(R.string.added_folder), null, star = true) {
                            tree = uri
                            chain = listOf(android.provider.DocumentsContract.getTreeDocumentId(uri) to name)
                        }
                    }
                }
                if (roots.isEmpty()) {
                    Text(stringResource(R.string.browse_empty), color = p.text2, textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center).padding(32.dp))
                }
            } else {
                val e = entries
                if (e == null) {
                    CircularProgressIndicator(color = p.red, modifier = Modifier.align(Alignment.Center))
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        itemsIndexed(e, key = { _, x -> x.docId }) { _, x ->
                            val on = x.docId in picked
                            FsRow(if (x.dir) R.drawable.ic_folder else R.drawable.ic_note, x.name,
                                if (x.dir) "" else fmtSize(x.size), on,
                                onCheck = { picked = if (on) picked - x.docId else picked + x.docId }) {
                                if (x.dir) chain = chain + (x.docId to "${here?.second}/${x.name}")
                                else picked = if (on) picked - x.docId else picked + x.docId
                            }
                        }
                    }
                    if (e.isEmpty()) {
                        Text(stringResource(R.string.folder_empty), color = p.text2, modifier = Modifier.align(Alignment.Center))
                    }
                }
            }
        }
        if (tree != null) {
            val e = entries ?: emptyList()
            Row(Modifier.fillMaxWidth().height(56.dp).background(p.red).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                HeaderIcon(R.drawable.ic_select_all, stringResource(R.string.select_all)) {
                    picked = if (picked.size == e.size) emptySet() else e.map { it.docId }.toSet()
                }
                Spacer(Modifier.weight(1f))
                val n = picked.size
                Text(if (n > 0) stringResource(R.string.add_n, n) else stringResource(R.string.add_this_folder), color = Color.White,
                    fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                        val t = tree ?: return@clickable
                        val h = here ?: return@clickable
                        val chosen = if (n > 0) e.filter { it.docId in picked } else listOf(FsEntry(h.first, h.second, true, 0))
                        onAdd(t, h.second, chosen)
                    }.padding(horizontal = 14.dp, vertical = 10.dp))
            }
        }
        Spacer(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars).background(if (tree != null) p.red else p.bg))
    }
}

@Composable
private fun FsRow(icon: Int, name: String, sub: String, checked: Boolean?, star: Boolean = false, onCheck: () -> Unit = {},
                  onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (checked != null) {
            Icon(painterResource(if (checked) R.drawable.ic_checkbox else R.drawable.ic_checkbox_blank), null,
                tint = if (checked) p.red else p.text2, modifier = Modifier.size(28.dp).clickable(onClick = onCheck))
            Spacer(Modifier.width(12.dp))
        }
        Box(contentAlignment = Alignment.BottomEnd) {
            Icon(painterResource(icon), null, tint = p.red, modifier = Modifier.size(34.dp))
            if (star) Icon(painterResource(R.drawable.ic_star), null, tint = Color.White, modifier = Modifier.size(14.dp).padding(1.dp))
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(name, color = p.text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotEmpty()) Text(sub, color = p.text2, fontSize = 12.sp, maxLines = 1)
        }
    }
}

// ───────────── dialogs ─────────────

/** "Track info": tags, format, file, place in the file (CUE), plays. */
@Composable
fun TrackInfoDialog(t: Track, stat: PlayStat?, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val df = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val rows = listOfNotNull(
        R.string.info_title to t.title,
        R.string.info_artist to t.artist,
        R.string.info_album to t.album,
        R.string.info_year to t.year,
        R.string.info_number to if (t.number > 0) t.number.toString() else "",
        R.string.info_duration to if (t.duration > 0) fmtTime(t.duration) else "",
        R.string.info_format to techLine(t),
        R.string.info_cue to if (t.cue) fmtTime(t.start) + " – " + (if (t.end > 0) fmtTime(t.end) else "…") else "",
        R.string.info_file to if (t.stream) t.uri else t.fileName,
        R.string.info_folder to t.folder,
        R.string.info_size to if (t.size > 0) fmtSize(t.size) else "",
        R.string.info_plays to (stat?.let { "${it.count} · " + df.format(Date(it.last)) } ?: ""),
    ).filter { it.second.isNotEmpty() }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bg,
        title = { Text(stringResource(R.string.track_info), color = p.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                rows.forEach { (label, v) -> InfoRow(stringResource(label), v) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), color = p.red) } },
    )
}

/** "Playlist info": tracks, time, size, formats, folders. */
@Composable
fun PlaylistInfoDialog(pl: Playlist, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val formats = pl.tracks.groupBy { if (it.stream) "URL" else it.ext.uppercase(Locale.ROOT).ifEmpty { "?" } }
        .entries.sortedByDescending { it.value.size }.joinToString(", ") { "${it.key} ${it.value.size}" }
    val folders = pl.tracks.filter { !it.stream }.map { it.folder }.distinct()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bg,
        title = { Text(pl.name, color = p.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                InfoRow(stringResource(R.string.info_summary), summary(pl.tracks))
                InfoRow(stringResource(R.string.info_formats), formats)
                InfoRow(stringResource(R.string.info_albums), pl.tracks.map { it.album }.filter { it.isNotEmpty() }.distinct().size.toString())
                InfoRow(stringResource(R.string.info_artists), pl.tracks.map { it.artist }.filter { it.isNotEmpty() }.distinct().size.toString())
                InfoRow(stringResource(R.string.info_folders), folders.size.toString() + if (folders.size in 1..8) "\n" + folders.joinToString("\n") else "")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), color = p.red) } },
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, color = p.red, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = p.text, fontSize = 15.sp)
    }
}

/** An address: a station / a stream ([withName] — and its name), or a playlist on the internet. */
@Composable
fun UrlDialog(title: String, hint: String, withName: Boolean, busy: Boolean, error: String?, onOk: (String, String) -> Unit,
              onDismiss: () -> Unit) {
    val p = LocalPalette.current
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bg,
        title = { Text(title, color = p.text) },
        text = {
            Column {
                OutlinedTextField(value = url, onValueChange = { url = it }, singleLine = true,
                    placeholder = { Text("https://…") }, isError = url.isNotBlank() && !isUrl(url),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth())
                if (withName) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true,
                        placeholder = { Text(stringResource(R.string.station_name)) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
                Text(hint, color = p.text2, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                if (error != null) Text(error, color = p.red, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                if (busy) CircularProgressIndicator(color = p.red, modifier = Modifier.padding(top = 10.dp).size(28.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = { onOk(url.trim(), name.trim()) }, enabled = isUrl(url) && !busy) {
                Text(stringResource(R.string.add), color = p.red)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = p.red) } },
    )
}

/** "Group by": album, folder, artist, none. */
@Composable
fun GroupByDialog(current: GroupBy, onPick: (GroupBy) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val opts = listOf(GroupBy.ALBUM to R.string.group_album, GroupBy.FOLDER to R.string.group_folder,
        GroupBy.ARTIST to R.string.group_artist, GroupBy.NONE to R.string.group_none)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bg,
        title = { Text(stringResource(R.string.group_by), color = p.text) },
        text = {
            Column {
                opts.forEach { (g, label) ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(g) }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = g == current, onClick = { onPick(g) }, colors = RadioButtonDefaults.colors(selectedColor = p.red))
                        Text(stringResource(label), color = p.text, fontSize = 15.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), color = p.red) } },
    )
}

/** Yes / no about deleting files (they go from the phone, not only from the playlist). */
@Composable
fun DeleteFilesDialog(tracks: List<Track>, onYes: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val files = tracks.distinctBy { it.uri }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bg,
        title = { Text(stringResource(R.string.delete_files_q), color = p.text) },
        text = {
            Column {
                Text(stringResource(R.string.delete_files_text, files.size, fmtSize(files.sumOf { it.size })), color = p.text)
                files.take(5).forEach { Text("• " + it.fileName, color = p.text2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                if (files.size > 5) Text("…", color = p.text2)
            }
        },
        confirmButton = { TextButton(onClick = onYes) { Text(stringResource(R.string.delete), color = p.red, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = p.red) } },
    )
}
