package com.ruf790.artcore.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ruf790.artcore.mobile.BuildConfig
import com.ruf790.artcore.mobile.R
import com.ruf790.artcore.mobile.logic.Bookmark
import com.ruf790.artcore.mobile.logic.FAVORITES
import com.ruf790.artcore.mobile.logic.MOST_PLAYED
import com.ruf790.artcore.mobile.logic.RECENT
import com.ruf790.artcore.mobile.logic.SortKey
import com.ruf790.artcore.mobile.logic.fmtTime
import java.text.DateFormat
import java.util.Date

/** ☰: the playlists, adding music, the equalizer, the sleep timer, bookmarks, settings, exit. */
@Composable
fun DrawerMenu(
    model: UiModel, tab: Int, onPlaylist: (Int) -> Unit, onNewPlaylist: () -> Unit, onAddFolder: () -> Unit,
    onAddFiles: () -> Unit, onEq: () -> Unit, onSleep: () -> Unit, onBookmarks: () -> Unit, onSettings: () -> Unit,
    onAbout: () -> Unit, onExit: () -> Unit, onQueue: () -> Unit = {}, onBrowse: () -> Unit = {},
) {
    val p = LocalPalette.current
    ModalDrawerSheet(drawerContainerColor = p.bg) {
        Column(Modifier.fillMaxWidth().background(p.red).padding(start = 20.dp, end = 20.dp, top = 36.dp, bottom = 18.dp)) {
            Icon(painterResource(R.drawable.ic_notes), null, tint = Color.White, modifier = Modifier.size(36.dp))
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.app_name), color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            val n = model.playlists.filter { it.id >= 0 }.flatMap { it.tracks }.distinctBy { it.id }.size
            Text(pluralStringResource(R.plurals.tracks_n, n, n), color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
        }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Section(stringResource(R.string.playlists))
            model.playlists.filter { it.id >= 0 }.forEach { pl ->
                MenuRow(R.drawable.ic_queue, pl.name, pl.tracks.size.toString(), selected = pl.id == tab) { onPlaylist(pl.id) }
            }
            MenuRow(R.drawable.ic_playlist_add, stringResource(R.string.new_playlist), "") { onNewPlaylist() }
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = p.line)
            val fav = model.stats.favorites.size
            MenuRow(R.drawable.ic_star, stringResource(R.string.favorites), if (fav > 0) fav.toString() else "",
                selected = tab == FAVORITES) { onPlaylist(FAVORITES) }
            MenuRow(R.drawable.ic_history, stringResource(R.string.recent), "", selected = tab == RECENT) { onPlaylist(RECENT) }
            MenuRow(R.drawable.ic_trending, stringResource(R.string.most_played), "", selected = tab == MOST_PLAYED) { onPlaylist(MOST_PLAYED) }
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = p.line)
            MenuRow(R.drawable.ic_folder, stringResource(R.string.add_folder), "") { onAddFolder() }
            MenuRow(R.drawable.ic_add, stringResource(R.string.add_files), "") { onAddFiles() }
            MenuRow(R.drawable.ic_folder_open, stringResource(R.string.browse_folders), "") { onBrowse() }
            MenuRow(R.drawable.ic_play_next, stringResource(R.string.queue), if (model.queue.isNotEmpty()) model.queue.size.toString() else "") { onQueue() }
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = p.line)
            MenuRow(R.drawable.ic_eq, stringResource(R.string.equalizer), if (model.eq.enabled) stringResource(R.string.on) else "") { onEq() }
            MenuRow(R.drawable.ic_timer, stringResource(R.string.sleep_timer),
                if (model.state.sleepAt > 0 || model.state.sleepEndOfTrack) stringResource(R.string.on) else "") { onSleep() }
            MenuRow(R.drawable.ic_bookmark, stringResource(R.string.bookmarks),
                if (model.bookmarks.isNotEmpty()) model.bookmarks.size.toString() else "") { onBookmarks() }
            MenuRow(R.drawable.ic_tune, stringResource(R.string.settings), "") { onSettings() }
            MenuRow(R.drawable.ic_info, stringResource(R.string.about), "") { onAbout() }
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = p.line)
            MenuRow(R.drawable.ic_close, stringResource(R.string.exit), "") { onExit() }
        }
    }
}

@Composable
private fun Section(text: String) {
    val p = LocalPalette.current
    Text(text.uppercase(), color = p.red, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 4.dp))
}

@Composable
private fun MenuRow(icon: Int, title: String, sub: String, selected: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().background(if (selected) p.playing else p.bg).clickable(onClick = onClick)
        .padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, tint = if (selected) p.red else p.text2, modifier = Modifier.size(22.dp))
        Text(title, color = if (selected) p.red else p.text, fontSize = 15.sp, modifier = Modifier.padding(start = 18.dp).weight(1f),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (sub.isNotEmpty()) Text(sub, color = p.text2, fontSize = 13.sp, maxLines = 1)
    }
}

/** The marks of the playing track: a tap goes there, ✎ names, 🗑 deletes. */
@Composable
fun MarksDialog(marks: List<Bookmark>, now: Bookmark?, onSeek: (Bookmark) -> Unit, onRename: (Bookmark) -> Unit,
                onDelete: (Bookmark) -> Unit, onAdd: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bg,
        title = { Text(stringResource(R.string.marks), color = p.text) },
        text = {
            LazyColumn {
                items(marks, key = { "${it.trackId}-${it.at}" }) { b ->
                    val on = b == now
                    Row(Modifier.fillMaxWidth().clickable { onSeek(b) }, verticalAlignment = Alignment.CenterVertically) {
                        Text(fmtTime(b.pos), color = p.red, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                            modifier = Modifier.padding(end = 12.dp))
                        Text(b.name.ifEmpty { "—" }, color = if (on) p.red else p.text, fontSize = 15.sp, maxLines = 2,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        HeaderIcon(R.drawable.ic_edit, stringResource(R.string.mark_name), tint = p.text2) { onRename(b) }
                        HeaderIcon(R.drawable.ic_delete, stringResource(R.string.delete), tint = p.text2) { onDelete(b) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), color = p.red) } },
        dismissButton = { TextButton(onClick = onAdd) { Text(stringResource(R.string.mark_add), color = p.red) } },
    )
}

/**
 * The folders Android closed to the app (a restore on another phone, a new install): one by one they are picked again.
 */
@Composable
fun FoldersDialog(folders: List<String>, note: String, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bg,
        title = { Text(stringResource(R.string.folders_title), color = p.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (note.isNotEmpty()) {
                    Text(note, color = p.red, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                }
                Text(stringResource(R.string.folders_hint), color = p.text2, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                folders.forEachIndexed { i, name ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(i) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_folder), null, tint = p.red, modifier = Modifier.size(22.dp))
                        Text(name, color = p.text, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
                        Text(stringResource(R.string.folders_open), color = p.red, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.later), color = p.red) } },
    )
}

/** The bookmarks: a tap plays the track from the mark, ✎ names it, 🗑 deletes it. */
@Composable
fun BookmarksScreen(list: List<Bookmark>, actions: Actions, onRename: (Bookmark) -> Unit = {}, onBack: () -> Unit) {
    val p = LocalPalette.current
    val df = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    Column(Modifier.fillMaxSize().background(p.bg)) {
        StatusBarStrip()
        RedHeader(stringResource(R.string.bookmarks), onBack, back = true)
        if (list.isEmpty()) {
            Text(stringResource(R.string.no_bookmarks), color = p.text2, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(32.dp))
        }
        LazyColumn(Modifier.weight(1f)) {
            items(list, key = { "${it.trackId}-${it.at}" }) { b ->
                Column(Modifier.fillMaxWidth().clickable { actions.playBookmark(b); onBack() }) {
                    Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(fmtTime(b.pos), color = p.red, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                            modifier = Modifier.padding(end = 14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(b.name.ifEmpty { b.title }, color = p.text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOf(if (b.name.isEmpty()) "" else b.title, b.artist, df.format(Date(b.at))).filter { it.isNotEmpty() }.joinToString(" · "),
                                color = p.text2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        HeaderIcon(R.drawable.ic_edit, stringResource(R.string.mark_name), tint = p.text2) { onRename(b) }
                        HeaderIcon(R.drawable.ic_delete, stringResource(R.string.delete), tint = p.text2) { actions.deleteBookmark(b) }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = p.line)
                }
            }
        }
        Spacer(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

/** The sleep timer: 15 … 120 minutes or at the end of the track; the music fades out over the last 20 s. */
@Composable
fun SleepDialog(active: Boolean, onMinutes: (Int) -> Unit, onEndOfTrack: () -> Unit, onCancel: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bg,
        title = { Text(stringResource(R.string.sleep_timer), color = p.text) },
        text = {
            Column {
                listOf(15, 30, 45, 60, 90, 120).forEach { m ->
                    Text(stringResource(R.string.minutes_n, m), color = p.text, fontSize = 16.sp,
                        modifier = Modifier.fillMaxWidth().clickable { onMinutes(m) }.padding(vertical = 10.dp))
                }
                Text(stringResource(R.string.sleep_end_of_track), color = p.text, fontSize = 16.sp,
                    modifier = Modifier.fillMaxWidth().clickable { onEndOfTrack() }.padding(vertical = 10.dp))
                Text(stringResource(R.string.sleep_hint), color = p.text2, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), color = p.red) } },
        dismissButton = {
            if (active) TextButton(onClick = onCancel) { Text(stringResource(R.string.sleep_off), color = p.red) }
        },
    )
}

/** A name for a new playlist / renaming one; for a mark (it [mayBeEmpty]). */
@Composable
fun NameDialog(title: String, initial: String, onOk: (String) -> Unit, onDismiss: () -> Unit,
               hint: String = stringResource(R.string.playlist_name), mayBeEmpty: Boolean = false) {
    val p = LocalPalette.current
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bg,
        title = { Text(title, color = p.text) },
        text = {
            OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true,
                placeholder = { Text(hint) }, modifier = Modifier.fillMaxWidth())
        },
        confirmButton = { TextButton(onClick = { onOk(text) }, enabled = mayBeEmpty || text.isNotBlank()) { Text(stringResource(R.string.ok), color = p.red) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = p.red) } },
    )
}

/** Yes / no. */
@Composable
fun ConfirmDialog(text: String, yes: String, onYes: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bg,
        text = { Text(text, color = p.text) },
        confirmButton = { TextButton(onClick = onYes) { Text(yes, color = p.red) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = p.red) } },
    )
}

/** "Add to playlist": the playlists, or a new one. */
@Composable
fun PickPlaylistDialog(model: UiModel, except: Int, onPick: (Int) -> Unit, onNew: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bg,
        title = { Text(stringResource(R.string.add_to_playlist), color = p.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                model.playlists.filter { it.id != except && it.id >= 0 }.forEach { pl ->
                    Text(pl.name, color = p.text, fontSize = 16.sp,
                        modifier = Modifier.fillMaxWidth().clickable { onPick(pl.id) }.padding(vertical = 10.dp))
                }
                Text("+ " + stringResource(R.string.new_playlist), color = p.red, fontSize = 16.sp,
                    modifier = Modifier.fillMaxWidth().clickable { onNew() }.padding(vertical = 10.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = p.red) } },
    )
}

@Composable
fun SettingsDialog(
    dark: Boolean, language: String, coverColors: Boolean, resume: Boolean, pauseOnUnplug: Boolean,
    onDismiss: () -> Unit, onTheme: (Boolean) -> Unit, onLanguage: (String) -> Unit, onCoverColors: (Boolean) -> Unit,
    onResume: (Boolean) -> Unit, onPauseOnUnplug: (Boolean) -> Unit,
    replayGain: String = "off", onReplayGain: (String) -> Unit = {}, mono: Boolean = false, onMono: (Boolean) -> Unit = {},
    fades: Boolean = true, onFades: (Boolean) -> Unit = {},
    waveform: Boolean = true, onWaveform: (Boolean) -> Unit = {},
    techLine: Boolean = true, onTechLine: (Boolean) -> Unit = {},
    crossfade: Int = 0, onCrossfade: (Int) -> Unit = {},
    onBackup: () -> Unit = {}, onRestore: () -> Unit = {}, closedFolders: Int = 0, onFolders: () -> Unit = {},
) {
    var xf by remember { mutableStateOf(crossfade) }
    var rg by remember { mutableStateOf(replayGain) }
    val p = LocalPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bg,
        title = { Text(stringResource(R.string.settings), color = p.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.theme), color = p.red, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Choice(stringResource(R.string.theme_light), !dark) { if (dark) onTheme(false) }
                Choice(stringResource(R.string.theme_dark), dark) { if (!dark) onTheme(true) }
                Toggle(stringResource(R.string.cover_colors), coverColors, onCoverColors)
                Toggle(stringResource(R.string.waveform), waveform, onWaveform)
                Toggle(stringResource(R.string.tech_line), techLine, onTechLine)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.playback), color = p.red, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Toggle(stringResource(R.string.resume), resume, onResume)
                Toggle(stringResource(R.string.pause_unplug), pauseOnUnplug, onPauseOnUnplug)
                Toggle(stringResource(R.string.fades), fades, onFades)
                Text(stringResource(R.string.crossfade), color = p.text, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
                    listOf(0, 1, 2, 3, 5, 7, 10).forEach { s ->
                        val on = s == xf
                        Text(if (s == 0) stringResource(R.string.off) else "$s s", color = if (on) Color.White else p.text,
                            fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.padding(end = 6.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                                .background(if (on) p.red else p.bg2).clickable { xf = s; onCrossfade(s) }
                                .padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                }
                Text(stringResource(R.string.crossfade_hint), color = p.text2, fontSize = 12.sp)
                Toggle(stringResource(R.string.mono), mono, onMono)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.replay_gain), color = p.red, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Choice(stringResource(R.string.rg_off), rg == "off") { rg = "off"; onReplayGain("off") }
                Choice(stringResource(R.string.rg_track), rg == "track") { rg = "track"; onReplayGain("track") }
                Choice(stringResource(R.string.rg_album), rg == "album") { rg = "album"; onReplayGain("album") }
                Text(stringResource(R.string.rg_hint), color = p.text2, fontSize = 12.sp)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.backup), color = p.red, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(stringResource(R.string.backup_hint), color = p.text2, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                Text(stringResource(R.string.backup_save), color = p.text, fontSize = 15.sp,
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onBackup).padding(vertical = 10.dp))
                Text(stringResource(R.string.backup_restore), color = p.text, fontSize = 15.sp,
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onRestore).padding(vertical = 10.dp))
                if (closedFolders > 0) Text(stringResource(R.string.folders_closed_n, closedFolders), color = p.red, fontSize = 15.sp,
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onFolders).padding(vertical = 10.dp))
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.language), color = p.red, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Choice(stringResource(R.string.lang_system), language.isEmpty()) { if (language.isNotEmpty()) onLanguage("") }
                Choice(stringResource(R.string.lang_ru), language == "ru") { if (language != "ru") onLanguage("ru") }
                Choice(stringResource(R.string.lang_en), language == "en") { if (language != "en") onLanguage("en") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), color = p.red) } },
    )
}

@Composable
private fun Toggle(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    var v by remember(on) { mutableStateOf(on) }
    Row(Modifier.fillMaxWidth().clickable { v = !v; onChange(v) }, verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = p.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Switch(checked = v, onCheckedChange = { v = it; onChange(it) })
    }
}

@Composable
private fun Choice(text: String, on: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = on, onClick = onClick, colors = RadioButtonDefaults.colors(selectedColor = p.red))
        Text(text, color = p.text, fontSize = 15.sp)
    }
}

@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val uri = LocalUriHandler.current
    val repo = "https://github.com/Ruf790/artcore-music-mobile"
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bg,
        title = { Text(stringResource(R.string.about), color = p.text) },
        text = {
            Column {
                Text(stringResource(R.string.app_name), color = p.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.version_n, BuildConfig.VERSION_NAME), color = p.text2, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.about_text), color = p.text, fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.about_license), color = p.text2, fontSize = 13.sp)
                TextButton(onClick = { uri.openUri(repo) }, modifier = Modifier.padding(top = 4.dp)) {
                    Text(stringResource(R.string.about_source), color = p.red)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), color = p.red) } },
    )
}

/** The speed: 0.5×…2×, the pitch stays. */
@Composable
fun SpeedDialog(speed: Float, onSpeed: (Float) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    var v by remember { mutableStateOf(speed) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bg,
        title = { Text(stringResource(R.string.speed), color = p.text) },
        text = {
            Column {
                Text(String.format(java.util.Locale.ROOT, "%.2f×", v), color = p.red, fontSize = 28.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                Slider(value = v, onValueChange = { v = Math.round(it * 20) / 20f; onSpeed(v) }, valueRange = 0.5f..2f,
                    colors = SliderDefaults.colors(thumbColor = p.red, activeTrackColor = p.red, inactiveTrackColor = p.line))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf(0.75f, 1f, 1.25f, 1.5f).forEach { s ->
                        TextButton(onClick = { v = s; onSpeed(s) }) {
                            Text(String.format(java.util.Locale.ROOT, "%.2f", s).trimEnd('0').trimEnd('.') + "×",
                                color = if (v == s) p.red else p.text)
                        }
                    }
                }
                Text(stringResource(R.string.speed_hint), color = p.text2, fontSize = 12.sp)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), color = p.red) } },
    )
}

/** Sort the playlist by … (and the reverse order). */
@Composable
fun SortDialog(onSort: (SortKey, Boolean) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    var desc by remember { mutableStateOf(false) }
    val keys = listOf(
        SortKey.PATH to R.string.sort_path, SortKey.TITLE to R.string.sort_title, SortKey.ARTIST to R.string.sort_artist,
        SortKey.ALBUM to R.string.sort_album, SortKey.DURATION to R.string.sort_duration, SortKey.FILE to R.string.sort_file,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bg,
        title = { Text(stringResource(R.string.sort), color = p.text) },
        text = {
            Column {
                keys.forEach { (k, label) ->
                    Text(stringResource(label), color = p.text, fontSize = 16.sp,
                        modifier = Modifier.fillMaxWidth().clickable { onSort(k, desc) }.padding(vertical = 10.dp))
                }
                Row(Modifier.fillMaxWidth().clickable { desc = !desc }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = desc, onCheckedChange = { desc = it }, colors = CheckboxDefaults.colors(checkedColor = p.red))
                    Text(stringResource(R.string.sort_reverse), color = p.text, fontSize = 15.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = p.red) } },
    )
}

/** A short message with OK (the result of an .m3u import). */
@Composable
fun InfoDialog(text: String, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bg,
        text = { Text(text, color = p.text) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok), color = p.red) } },
    )
}

/** ⏺: one file, or a file for every track (by the titles the station sends). */
@Composable
fun RecordDialog(station: String, onStart: (Boolean) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.bg,
        title = { Text(stringResource(R.string.rec_title), color = p.text) },
        text = {
            Column {
                Text(station, color = p.red, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.rec_single), color = p.text, fontSize = 16.sp,
                    modifier = Modifier.fillMaxWidth().clickable { onStart(false) }.padding(vertical = 10.dp))
                Text(stringResource(R.string.rec_tracks), color = p.text, fontSize = 16.sp,
                    modifier = Modifier.fillMaxWidth().clickable { onStart(true) }.padding(vertical = 10.dp))
                Text(stringResource(R.string.rec_hint), color = p.text2, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = p.red) } },
    )
}
