package com.ruf790.artcore.mobile.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.ruf790.artcore.mobile.App
import com.ruf790.artcore.mobile.R
import com.ruf790.artcore.mobile.app
import com.ruf790.artcore.mobile.engine.Engine
import com.ruf790.artcore.mobile.lib.Library
import com.ruf790.artcore.mobile.logic.Backup
import com.ruf790.artcore.mobile.logic.BackupCodec
import com.ruf790.artcore.mobile.logic.Bookmark
import com.ruf790.artcore.mobile.logic.EqSettings
import com.ruf790.artcore.mobile.logic.FAVORITES
import com.ruf790.artcore.mobile.logic.MOST_PLAYED
import com.ruf790.artcore.mobile.logic.NewerBackupException
import com.ruf790.artcore.mobile.logic.RECENT
import com.ruf790.artcore.mobile.logic.isVirtual
import com.ruf790.artcore.mobile.logic.markAt
import com.ruf790.artcore.mobile.logic.marksOf
import com.ruf790.artcore.mobile.logic.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private enum class Page { LIBRARY, NOW, EQ, BOOKMARKS, EDIT, QUEUE, BROWSE }

class MainActivity : ComponentActivity() {

    private val a: App get() = app

    private var pendingPlaylist = 0
    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val again = reopening
        reopening = null
        if (uri == null) return@registerForActivityResult
        if (again != null) {
            // a folder of the playlists picked again after a restore
            lifecycleScope.launch {
                val (found, missing) = a.library.reopenFolder(again, uri)
                a.covers.retry()
                rootsVersion.value++
                foldersNote.value = getString(if (found == 0 && missing > 0) R.string.folders_wrong else R.string.folders_found, found, missing)
                if (a.library.closedFolders().isEmpty()) {
                    foldersOpen.value = false
                    info.value = foldersNote.value
                }
            }
        } else if (pendingPlaylist == -100) {
            // the folder browser's ＋: only the permission (read + write), the folder shows up in the browser
            a.library.keepAccess(uri)
            rootsVersion.value++
        } else {
            a.library.addFolder(pendingPlaylist, uri)
            rootsVersion.value++
        }
    }
    private val rootsVersion = mutableStateOf(0)
    /** The closed folder that is being picked again now. */
    private var reopening: String? = null
    private val foldersOpen = mutableStateOf(false)
    private val foldersNote = mutableStateOf("")
    private val pickFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) a.library.addFiles(pendingPlaylist, uris)
    }
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** The result of an .m3u import, shown in a dialog. */
    private val info = mutableStateOf<String?>(null)
    private var exportPlaylist = 0
    private val exportM3u = registerForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri == null) return@registerForActivityResult
        val text = a.library.m3uOf(exportPlaylist)
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val ok = try {
                contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
            } catch (e: Exception) {
                false
            }
            info.value = getString(if (ok) R.string.m3u_saved else R.string.m3u_failed)
        }
    }
    private val saveBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@registerForActivityResult
        val b = a.backup()
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    contentResolver.openOutputStream(uri, "wt")?.use { it.write(BackupCodec.encode(b).toByteArray(Charsets.UTF_8)) } != null
                } catch (e: Exception) {
                    false
                }
            }
            info.value = getString(if (ok) R.string.backup_saved else R.string.backup_save_failed)
        }
    }
    /** A backup that was read and waits for "Restore" in the dialog. */
    private val toRestore = mutableStateOf<Backup?>(null)
    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            var error = R.string.backup_bad
            val b = withContext(Dispatchers.IO) {
                try {
                    contentResolver.openInputStream(uri)?.use { BackupCodec.decode(it.readBytes().toString(Charsets.UTF_8)) }
                } catch (e: NewerBackupException) {
                    error = R.string.backup_newer
                    null
                } catch (e: Exception) {
                    null
                } catch (e: OutOfMemoryError) {        // some huge file that is not a backup
                    null
                }
            }
            if (b == null) info.value = getString(error) else toRestore.value = b
        }
    }

    private fun reopen(folder: String) {
        reopening = folder
        // the picker opens at the old place, if this phone has it
        val at = try {
            val t = Uri.parse(folder)
            DocumentsContract.buildDocumentUriUsingTree(t, DocumentsContract.getTreeDocumentId(t))
        } catch (e: Exception) {
            null
        }
        try { pickFolder.launch(at) } catch (e: Exception) { reopening = null }
    }

    private val importM3u = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val (name, text) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val n = com.ruf790.artcore.mobile.logic.fileNameOf(uri.toString()).ifEmpty { "playlist.m3u" }
                    n to contentResolver.openInputStream(uri)?.use { com.ruf790.artcore.mobile.logic.decodeText(it.readBytes()) }
                } catch (e: Exception) {
                    "" to null
                }
            }
            if (text == null) {
                info.value = getString(R.string.m3u_failed)
                return@launch
            }
            val (id, found, missing) = a.library.importM3u(name, text)
            a.store.tab = id
            pendingTab = id
            info.value = getString(R.string.m3u_imported, found, missing)
        }
    }
    private val pendingTabState = mutableStateOf<Int?>(null)
    private var pendingTab: Int?
        get() = pendingTabState.value
        set(v) { pendingTabState.value = v }

    /** The language from the settings (or the phone's). */
    override fun attachBaseContext(base: Context) {
        val lang = com.ruf790.artcore.mobile.lib.Store(base).language
        if (lang.isEmpty()) {
            super.attachBaseContext(base)
            return
        }
        val conf = Configuration(base.resources.configuration)
        conf.setLocale(Locale.forLanguageTag(lang))
        super.attachBaseContext(base.createConfigurationContext(conf))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = if (a.store.theme == "dark") SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        reopening = savedInstanceState?.getString("reopening")
        foldersOpen.value = savedInstanceState?.getBoolean("folders") ?: false
        a.restored?.let { b ->
            a.restored = null
            val text = getString(R.string.backup_restored, b.playlists.size, b.playlists.sumOf { it.tracks.size })
            if (a.library.closedFolders().isEmpty()) info.value = text else {
                foldersNote.value = text
                foldersOpen.value = true
            }
        }
        handleView(intent)
        setContent {
            var dark by remember { mutableStateOf(a.store.theme == "dark") }
            ArtTheme(dark) {
                Main(onTheme = { d ->
                    a.store.theme = if (d) "dark" else "light"
                    dark = d
                    recreate()
                }, onLanguage = { lang ->
                    a.store.language = lang
                    recreate()
                })
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("reopening", reopening)
        outState.putBoolean("folders", foldersOpen.value)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleView(intent)
    }

    /** A file opened from a file manager ("Open with ArtCore Music"): it plays at once. */
    private fun handleView(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri: Uri = intent.data ?: return
        intent.action = null
        lifecycleScope.launch {
            // a .pls / .m3u opened from a file manager: its stations play
            if (com.ruf790.artcore.mobile.logic.isPlaylistFile(a.library.displayName(uri))) {
                val st = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { a.library.stationsOf(uri) }
                if (st.isNotEmpty()) a.engine.playTracks(st.map { (u, n) -> com.ruf790.artcore.mobile.logic.streamTrack(u, n) }, 0)
                return@launch
            }
            val t = a.library.readFile(uri) ?: return@launch
            a.engine.playTracks(listOf(t), 0)
        }
    }

    private fun maybeAskNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !a.store.askedNotifications &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            a.store.askedNotifications = true
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /** ★ / history are not filled by hand: music goes to the first playlist then. */
    private fun realPlaylist(id: Int): Int =
        if (isVirtual(id)) a.library.playlists.value.firstOrNull()?.id ?: 0 else id

    private fun addFolder(playlist: Int) {
        pendingPlaylist = realPlaylist(playlist)
        try { pickFolder.launch(null) } catch (e: Exception) { }
    }

    private fun grantFolder() {
        pendingPlaylist = -100                 // just the permission (the folder browser), no scan
        try { pickFolder.launch(null) } catch (e: Exception) { }
    }

    /** "Send to…": the files to another app (Telegram, a file manager, Bluetooth …). */
    private fun share(tracks: List<Track>) {
        val uris = ArrayList(tracks.filter { !it.stream }.map { Uri.parse(it.uri) }.distinct())
        if (uris.isEmpty()) return
        val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        i.type = "audio/*"
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try { startActivity(Intent.createChooser(i, getString(R.string.share))) } catch (e: Exception) { }
    }

    /**
     * "Set as ringtone": the file is copied to Ringtones/ (Android rings only from its own media store) and set.
     * Android asks once for "Modify system settings".
     */
    private fun ringtone(t: Track) {
        if (t.ext in setOf("ape", "wv", "dsf", "dff", "mpc", "tak", "tta", "mka", "wma")) {
            info.value = getString(R.string.ringtone_format)
            return
        }
        if (!android.provider.Settings.System.canWrite(this)) {
            info.value = getString(R.string.ringtone_permission)
            try {
                startActivity(Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
            } catch (e: Exception) { }
            return
        }
        lifecycleScope.launch {
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    if (Build.VERSION.SDK_INT < 29) return@withContext false
                    val values = android.content.ContentValues().apply {
                        put(android.provider.MediaStore.Audio.Media.DISPLAY_NAME, t.fileName)
                        put(android.provider.MediaStore.Audio.Media.TITLE, t.title)
                        put(android.provider.MediaStore.Audio.Media.MIME_TYPE, "audio/" + if (t.ext == "mp3") "mpeg" else t.ext)
                        put(android.provider.MediaStore.Audio.Media.RELATIVE_PATH, "Ringtones/")
                        put(android.provider.MediaStore.Audio.Media.IS_RINGTONE, true)
                    }
                    val dst = contentResolver.insert(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                        ?: return@withContext false
                    contentResolver.openInputStream(Uri.parse(t.uri))?.use { inp ->
                        contentResolver.openOutputStream(dst)?.use { out -> inp.copyTo(out) }
                    }
                    android.media.RingtoneManager.setActualDefaultRingtoneUri(this@MainActivity,
                        android.media.RingtoneManager.TYPE_RINGTONE, dst)
                    true
                } catch (e: Exception) {
                    false
                }
            }
            info.value = getString(if (ok) R.string.ringtone_set else R.string.ringtone_failed, t.title)
        }
    }

    private fun addFiles(playlist: Int) {
        pendingPlaylist = realPlaylist(playlist)
        try { pickFiles.launch(arrayOf("audio/*", "application/octet-stream")) } catch (e: Exception) { }
    }

    @Composable
    private fun Main(onTheme: (Boolean) -> Unit, onLanguage: (String) -> Unit) {
        val e = a.engine
        val lib = a.library
        val playlists by lib.playlists.collectAsState()
        val state by e.state.collectAsState()
        val scan by lib.scan.collectAsState()
        val bookmarks by e.bookmarks.collectAsState()
        val eq by e.eq.collectAsState()
        val coverVersion by a.covers.version.collectAsState()
        val stats by lib.stats.collectAsState()
        val wave by e.wave.collectAsState()
        val queue by e.upNextFlow.collectAsState()
        val rec by e.recorder.state.collectAsState()
        val recResult by e.recorder.result.collectAsState()
        var recAsk by remember { mutableStateOf(false) }
        // the real playlists, then ★ / recent / most played made from the stats
        val allLists = remember(playlists, stats) {
            playlists + listOf(FAVORITES, RECENT, MOST_PLAYED).map { lib.virtual(it, stats, playlists) }
        }
        var page by remember { mutableStateOf(Page.LIBRARY) }
        var tab by remember { mutableIntStateOf(a.store.tab) }
        var collapsed by remember { mutableStateOf(a.store.collapsed) }
        var groupByVersion by remember { mutableIntStateOf(0) }
        var techLine by remember { mutableStateOf(a.store.techLine) }
        val groupBy = remember(tab, groupByVersion) { a.store.groupBy(tab) }
        val model = UiModel(allLists, state, scan, bookmarks, eq, stats, wave, queue, groupBy,
            collapsed.filter { it.startsWith("$tab|") }.map { it.substringAfter('|') }.toSet(), techLine, rec)
        var trackInfo by remember { mutableStateOf<Track?>(null) }
        var playlistInfo by remember { mutableStateOf(false) }
        var groupByOpen by remember { mutableStateOf(false) }
        var urlKind by remember { mutableIntStateOf(0) }          // 1 — a station, 2 — a playlist by URL
        var urlBusy by remember { mutableStateOf(false) }
        var urlError by remember { mutableStateOf<String?>(null) }
        var deleteFiles by remember { mutableStateOf<List<Track>?>(null) }
        val roots by remember { derivedStateOf { rootsVersion.value; lib.roots() } }
        var query by remember { mutableStateOf("") }
        var settings by remember { mutableStateOf(false) }
        var about by remember { mutableStateOf(false) }
        var sleep by remember { mutableStateOf(false) }
        var naming by remember { mutableStateOf<Pair<Int?, String>?>(null) }      // (null — new | id to rename, name)
        var deleting by remember { mutableStateOf<Int?>(null) }
        var addTo by remember { mutableStateOf<List<Track>?>(null) }
        var coverColors by remember { mutableStateOf(a.store.coverColors) }
        var sorting by remember { mutableStateOf(false) }
        var speedOpen by remember { mutableStateOf(false) }
        val infoText by info
        var marksOpen by remember { mutableStateOf(false) }
        var newMark by remember { mutableStateOf<Pair<Track, Double>?>(null) }     // 🔖 was tapped: the track and the place
        var renameMark by remember { mutableStateOf<Bookmark?>(null) }
        val restoring by toRestore
        val folders by foldersOpen
        val note by foldersNote
        val closed = remember(playlists, rootsVersion.value, folders, settings) { lib.closedFolders() }
        // the place is taken at the tap: the music goes on while the name is typed
        val mark: () -> Unit = { state.track?.let { if (!it.stream) newMark = it to e.position() } }
        val jump by pendingTabState
        LaunchedEffect(jump, playlists.size) {
            val j = jump
            if (j != null && playlists.any { it.id == j }) {
                tab = j
                page = Page.LIBRARY
                pendingTab = null
            }
        }
        val wide = LocalConfiguration.current.screenWidthDp >= 840
        val pal = LocalPalette.current
        val drawer = rememberDrawerState(DrawerValue.Closed)
        val scope = rememberCoroutineScope()

        LaunchedEffect(playlists.size) {
            if (!isVirtual(tab) && playlists.none { it.id == tab }) tab = playlists.firstOrNull()?.id ?: 0
        }
        LaunchedEffect(tab) { a.store.tab = tab }
        LaunchedEffect(state.status) { if (state.status == com.ruf790.artcore.mobile.logic.Status.PLAY) maybeAskNotifications() }
        BackHandler(enabled = drawer.isOpen || page != Page.LIBRARY) {
            if (drawer.isOpen) scope.launch { drawer.close() }
            else page = if (page == Page.EQ && !wide && state.track != null) Page.NOW else Page.LIBRARY
        }

        val covers = remember(coverVersion) {
            Covers { t, size -> a.covers.get(t, size)?.let { bitmapCache(it) } }
        }
        val actions = remember { EngineActions(e, lib) }
        val openMenu: () -> Unit = { scope.launch { drawer.open() } }
        val close: (() -> Unit) -> Unit = { f -> scope.launch { drawer.close() }; f() }
        val pl = allLists.firstOrNull { it.id == tab }
        val more: List<Pair<String, () -> Unit>> = if (isVirtual(tab)) listOfNotNull(
            if (tab != FAVORITES && stats.plays.isNotEmpty()) stringResource(R.string.clear_history) to { lib.clearHistory() } else null,
            if (pl != null && pl.tracks.isNotEmpty()) stringResource(R.string.m3u_export) to {
                exportPlaylist = tab
                try { exportM3u.launch(pl.name + ".m3u8") } catch (e: Exception) { }
            } else null,
        ) else listOfNotNull(
            stringResource(R.string.group_by) to { groupByOpen = true },
            if (pl != null && pl.folders.isNotEmpty()) stringResource(R.string.rescan) to { lib.rescan(tab) } else null,
            if (pl != null) stringResource(R.string.playlist_info) to { playlistInfo = true } else null,
            if (pl != null && pl.tracks.isNotEmpty()) stringResource(R.string.find_moved) to fun() {
                scope.launch {
                    val (found, missing) = lib.findMoved(tab)
                    info.value = if (found == 0 && missing == 0) getString(R.string.find_moved_none)
                    else getString(R.string.find_moved_result, found, missing)
                }
            } else null,
            if (pl != null && pl.tracks.size > 1) stringResource(R.string.reorder) to { page = Page.EDIT } else null,
            stringResource(R.string.queue) to { page = Page.QUEUE },
            if (pl != null && pl.tracks.isNotEmpty()) stringResource(R.string.m3u_export) to {
                exportPlaylist = tab
                try { exportM3u.launch(pl.name + ".m3u8") } catch (e: Exception) { }
            } else null,
            stringResource(R.string.rename_playlist) to { naming = tab to (pl?.name ?: "") },
            stringResource(R.string.clear_playlist) to { e.dropPlaylist(tab); lib.clear(tab) },
            stringResource(R.string.delete_playlist) to { deleting = tab },
        )

        ModalNavigationDrawer(drawerState = drawer, drawerContent = {
            DrawerMenu(model, tab,
                onPlaylist = { id -> close { tab = id; query = ""; page = Page.LIBRARY } },
                onNewPlaylist = { close { naming = null to "" } },
                onAddFolder = { close { addFolder(tab) } },
                onAddFiles = { close { addFiles(tab) } },
                onEq = { close { page = Page.EQ } },
                onSleep = { close { sleep = true } },
                onBookmarks = { close { page = Page.BOOKMARKS } },
                onQueue = { close { page = Page.QUEUE } },
                onBrowse = { close { page = Page.BROWSE } },
                onSettings = { close { settings = true } },
                onAbout = { close { about = true } },
                onExit = {
                    e.shutdown()
                    finishAndRemoveTask()
                },
            )
        }) {
            val ui = LibraryUi(
                onMenu = openMenu,
                onOpenNow = { page = Page.NOW },
                onAddFolder = { addFolder(tab) },
                onAddFiles = { addFiles(tab) },
                onBrowse = { page = Page.BROWSE },
                onAddUrl = { urlError = null; urlKind = 1 },
                onImportPlaylist = {
                    try {
                        importM3u.launch(arrayOf("audio/x-mpegurl", "audio/mpegurl", "audio/x-scpls", "application/vnd.apple.mpegurl",
                            "application/x-mpegurl", "*/*"))
                    } catch (e: Exception) { }
                },
                onPlaylistUrl = { urlError = null; urlKind = 2 },
                onSort = { sorting = true },
                onToggleGroup = { k ->
                    val key = "$tab|$k"
                    collapsed = if (key in collapsed) collapsed - key else collapsed + key
                    a.store.collapsed = collapsed
                },
                onTrackInfo = { trackInfo = it },
                onSendTo = { addTo = it },
                onShare = { share(it) },
                onRingtone = { ringtone(it) },
                onDeleteFiles = { if (it.isNotEmpty()) deleteFiles = it },
                onQueue = { page = Page.QUEUE },
                overflow = more,
            )
            val library = @Composable { mini: Boolean ->
                TracksScreen(model, covers, e::position, actions, tab, { tab = it; query = "" }, query, { query = it },
                    ui, showMini = mini)
            }
            when {
                page == Page.EQ -> EqualizerScreen(eq, actions) { page = if (!wide && state.track != null) Page.NOW else Page.LIBRARY }
                page == Page.BOOKMARKS -> BookmarksScreen(bookmarks, actions, { renameMark = it }) { page = Page.LIBRARY }
                page == Page.QUEUE -> QueueScreen(queue, covers, actions) { page = Page.LIBRARY }
                page == Page.BROWSE -> FolderBrowser(roots, { t, d -> lib.list(t, d) },
                    onAdd = { t, path, picked -> lib.addPicked(realPlaylist(tab), t, path, picked); page = Page.LIBRARY },
                    onGrant = { grantFolder() }, onBack = { page = Page.LIBRARY })
                page == Page.EDIT && pl != null -> EditorScreen(pl, onDone = { ids -> lib.reorder(pl.id, ids); page = Page.LIBRARY },
                    onCancel = { page = Page.LIBRARY })
                wide -> Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(0.42f).fillMaxHeight()) { library(false) }
                    Spacer(Modifier.width(1.dp).fillMaxHeight().background(pal.line))
                    Box(Modifier.weight(0.58f).fillMaxHeight()) {
                        NowPlayingScreen(model, covers, e::position, actions, openMenu, { page = Page.EQ }, { sleep = true },
                            compact = true, coverColors = coverColors, onSpeed = { speedOpen = true },
                            onRecord = { if (rec != null) e.recordStop() else recAsk = true },
                            onMarks = { marksOpen = true }, onMark = mark)
                    }
                }
                page == Page.NOW -> NowPlayingScreen(model, covers, e::position, actions, { page = Page.LIBRARY },
                    { page = Page.EQ }, { sleep = true }, coverColors = coverColors, onSpeed = { speedOpen = true },
                    onRecord = { if (rec != null) e.recordStop() else recAsk = true },
                    onMarks = { marksOpen = true }, onMark = mark)
                else -> library(true)
            }
        }

        val now = state.track
        val marks = remember(bookmarks, now?.id) { if (now == null) emptyList() else marksOf(bookmarks, now.id) }
        if (marksOpen && marks.isEmpty()) marksOpen = false
        if (marksOpen && newMark == null && renameMark == null) {
            MarksDialog(marks, markAt(marks, e.position()), onSeek = { e.seek(it.pos); marksOpen = false },
                onRename = { renameMark = it }, onDelete = { e.deleteBookmark(it) }, onAdd = mark, onDismiss = { marksOpen = false })
        }
        newMark?.let { (t, pos) ->
            NameDialog(stringResource(R.string.mark_at, com.ruf790.artcore.mobile.logic.fmtTime(pos)), "",
                onOk = { e.addBookmark(t, pos, it); newMark = null }, onDismiss = { newMark = null },
                hint = stringResource(R.string.mark_name), mayBeEmpty = true)
        }
        renameMark?.let { b ->
            NameDialog(stringResource(R.string.mark_at, com.ruf790.artcore.mobile.logic.fmtTime(b.pos)), b.name,
                onOk = { e.renameBookmark(b, it); renameMark = null }, onDismiss = { renameMark = null },
                hint = stringResource(R.string.mark_name), mayBeEmpty = true)
        }
        restoring?.let { b ->
            val date = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
                .format(java.util.Date(b.created))
            ConfirmDialog(stringResource(R.string.backup_restore_q, date, b.playlists.size, b.playlists.sumOf { it.tracks.size }),
                stringResource(R.string.backup_restore_yes), onYes = {
                    toRestore.value = null
                    if (a.restore(b)) recreate() else info.value = getString(R.string.backup_busy)
                }, onDismiss = { toRestore.value = null })
        }
        if (folders && closed.isNotEmpty() && scan == null) {
            FoldersDialog(closed.map { lib.folderName(Uri.parse(it)) }, note, onPick = { reopen(closed[it]) },
                onDismiss = { foldersOpen.value = false })
        }
        if (about) AboutDialog { about = false }
        if (recAsk) {
            RecordDialog(state.track?.title ?: "", onStart = { per -> recAsk = false; e.recordStart(per) }, onDismiss = { recAsk = false })
        }
        recResult?.let { r ->
            val text = when {
                r.error.isNotEmpty() && r.files == 0 -> stringResource(R.string.rec_failed, r.error)
                else -> stringResource(R.string.rec_saved, r.files, r.folder)
            }
            InfoDialog(text) { e.recorder.clearResult() }
        }
        trackInfo?.let { t -> TrackInfoDialog(t, stats.plays[t.id]) { trackInfo = null } }
        if (playlistInfo && pl != null) PlaylistInfoDialog(pl) { playlistInfo = false }
        if (groupByOpen) GroupByDialog(groupBy, onPick = { g -> a.store.setGroupBy(tab, g); groupByVersion++; groupByOpen = false },
            onDismiss = { groupByOpen = false })
        deleteFiles?.let { list ->
            DeleteFilesDialog(list, onYes = {
                deleteFiles = null
                scope.launch {
                    var bad = 0
                    list.distinctBy { it.uri }.forEach { t ->
                        if (state.track?.uri == t.uri) e.stop()
                        if (!lib.deleteFile(t)) bad++
                    }
                    if (bad > 0) info.value = getString(R.string.delete_failed, bad)
                }
            }, onDismiss = { deleteFiles = null })
        }
        if (urlKind != 0) {
            val station = urlKind == 1
            UrlDialog(
                title = stringResource(if (station) R.string.add_url else R.string.playlist_url),
                hint = stringResource(if (station) R.string.url_hint else R.string.playlist_url_hint),
                withName = station, busy = urlBusy, error = urlError,
                onOk = { url, name ->
                    val target = realPlaylist(tab)
                    if (station) {
                        lib.addStreams(target, listOf(url to name))
                        urlKind = 0
                    } else {
                        urlBusy = true
                        scope.launch {
                            val got = lib.downloadPlaylist(url)
                            urlBusy = false
                            when {
                                got == null -> urlError = getString(R.string.url_failed)
                                got.isEmpty() -> urlError = getString(R.string.url_no_stations)
                                else -> {
                                    lib.addStreams(target, got)
                                    urlKind = 0
                                    info.value = getString(R.string.url_added, got.size)
                                }
                            }
                        }
                    }
                },
                onDismiss = { if (!urlBusy) urlKind = 0 },
            )
        }
        infoText?.let { InfoDialog(it) { info.value = null } }
        if (speedOpen) SpeedDialog(state.speed, onSpeed = { e.setSpeed(it) }, onDismiss = { speedOpen = false })
        if (sorting) SortDialog(onSort = { k, d -> lib.sort(tab, k, d); sorting = false }, onDismiss = { sorting = false })
        if (sleep) {
            SleepDialog(active = state.sleepAt > 0 || state.sleepEndOfTrack,
                onMinutes = { e.sleepIn(it); sleep = false }, onEndOfTrack = { e.sleepAtEndOfTrack(); sleep = false },
                onCancel = { e.cancelSleep(); sleep = false }, onDismiss = { sleep = false })
        }
        naming?.let { (id, name) ->
            NameDialog(stringResource(if (id == null) R.string.new_playlist else R.string.rename_playlist), name,
                onOk = { n ->
                    if (id == null) {
                        val nid = lib.create(n)
                        addTo?.let { l -> lib.add(nid, l); addTo = null }
                        tab = nid
                    } else {
                        lib.rename(id, n)
                    }
                    naming = null
                }, onDismiss = { naming = null })
        }
        deleting?.let { id ->
            ConfirmDialog(stringResource(R.string.delete_playlist_q, playlists.firstOrNull { it.id == id }?.name ?: ""),
                stringResource(R.string.delete), onYes = { e.dropPlaylist(id); lib.delete(id); deleting = null }, onDismiss = { deleting = null })
        }
        if (addTo != null && naming == null) {
            PickPlaylistDialog(model, tab, onPick = { id -> lib.add(id, addTo!!); addTo = null },
                onNew = { naming = null to "" }, onDismiss = { addTo = null })
        }
        if (settings) {
            SettingsDialog(
                dark = a.store.theme == "dark", language = a.store.language, coverColors = coverColors,
                resume = a.store.resume, pauseOnUnplug = a.store.pauseOnUnplug,
                onDismiss = { settings = false }, onTheme = { settings = false; onTheme(it) },
                onLanguage = { settings = false; onLanguage(it) },
                onCoverColors = { coverColors = it; a.store.coverColors = it },
                onResume = { a.store.resume = it }, onPauseOnUnplug = { a.store.pauseOnUnplug = it },
                replayGain = a.store.replayGain, onReplayGain = { a.store.replayGain = it; e.audioSettingsChanged() },
                mono = a.store.mono, onMono = { a.store.mono = it; e.audioSettingsChanged() },
                fades = a.store.fades, onFades = { a.store.fades = it },
                waveform = a.store.waveform, onWaveform = { a.store.waveform = it; e.waveSettingChanged() },
                techLine = techLine, onTechLine = { techLine = it; a.store.techLine = it },
                crossfade = a.store.crossfade, onCrossfade = { a.store.crossfade = it },
                onBackup = {
                    settings = false
                    try {
                        saveBackup.launch("ArtCore Music " + java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(java.util.Date()) + ".json")
                    } catch (e: Exception) { }
                },
                onRestore = {
                    settings = false
                    try { openBackup.launch(arrayOf("application/json", "application/octet-stream", "text/*")) } catch (e: Exception) { }
                },
                closedFolders = closed.size,
                onFolders = { settings = false; foldersNote.value = ""; foldersOpen.value = true },
            )
        }
    }

    private val bitmaps = HashMap<Bitmap, ImageBitmap>()

    private fun bitmapCache(b: Bitmap): ImageBitmap {
        if (bitmaps.size > 400) bitmaps.clear()
        return bitmaps.getOrPut(b) { b.asImageBitmap() }
    }
}

private class EngineActions(private val e: Engine, private val lib: Library) : Actions {
    override fun play(playlist: Int, track: Long) = e.play(playlist, track)
    override fun playPause() = e.playPause()
    override fun stop() = e.stop()
    override fun next() = e.next()
    override fun prev() = e.prev()
    override fun seek(sec: Double) = e.seek(sec)
    override fun cycleRepeat() = e.cycleRepeat()
    override fun toggleShuffle() = e.toggleShuffle()
    override fun playNext(t: Track) = e.playNext(t)
    override fun remove(playlist: Int, track: Long) = lib.remove(playlist, track)
    override fun addTo(playlist: Int, t: Track) = lib.add(playlist, listOf(t))
    override fun prevTrack() = e.prev(always = true)
    override fun addBookmark(t: Track, pos: Double, name: String) = e.addBookmark(t, pos, name)
    override fun renameBookmark(b: Bookmark, name: String) = e.renameBookmark(b, name)
    override fun playBookmark(b: Bookmark) = e.playBookmark(b)
    override fun deleteBookmark(b: Bookmark) = e.deleteBookmark(b)
    override fun setEq(s: EqSettings) = e.setEq(s)
    override fun preset(i: Int): EqSettings = e.preset(i)
    override fun toggleFavorite(t: Track) = lib.toggleFavorite(t.id)
    override fun playNext(list: List<Track>) = e.playNext(list)
    override fun enqueue(list: List<Track>) = e.enqueue(list)
    override fun removeMany(playlist: Int, ids: Set<Long>) = lib.removeMany(playlist, ids)
    override fun playList(list: List<Track>) = e.playTracks(list, 0)
    override fun removeFromQueue(index: Int) = e.removeFromQueue(index)
    override fun playFromQueue(index: Int) = e.playFromQueue(index)
    override fun clearQueue() = e.clearQueue()
    override fun moveInQueue(from: Int, to: Int) = e.moveInQueue(from, to)
    override fun abTap() = e.abTap()
    override fun recordStop() = e.recordStop()
    override val presets: List<String> by lazy { e.presetNames() }
}
