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
import com.ruf790.artcore.mobile.logic.Bookmark
import com.ruf790.artcore.mobile.logic.EqSettings
import com.ruf790.artcore.mobile.logic.FAVORITES
import com.ruf790.artcore.mobile.logic.MOST_PLAYED
import com.ruf790.artcore.mobile.logic.RECENT
import com.ruf790.artcore.mobile.logic.isVirtual
import com.ruf790.artcore.mobile.logic.Track
import kotlinx.coroutines.launch
import java.util.Locale

private enum class Page { LIBRARY, NOW, EQ, BOOKMARKS, EDIT }

class MainActivity : ComponentActivity() {

    private val a: App get() = app

    private var pendingPlaylist = 0
    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) a.library.addFolder(pendingPlaylist, uri)
    }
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
        // the real playlists, then ★ / recent / most played made from the stats
        val allLists = remember(playlists, stats) {
            playlists + listOf(FAVORITES, RECENT, MOST_PLAYED).map { lib.virtual(it, stats, playlists) }
        }
        val model = UiModel(allLists, state, scan, bookmarks, eq, stats, wave)

        var page by remember { mutableStateOf(Page.LIBRARY) }
        var tab by remember { mutableIntStateOf(a.store.tab) }
        var query by remember { mutableStateOf("") }
        var settings by remember { mutableStateOf(false) }
        var about by remember { mutableStateOf(false) }
        var sleep by remember { mutableStateOf(false) }
        var naming by remember { mutableStateOf<Pair<Int?, String>?>(null) }      // (null — new | id to rename, name)
        var deleting by remember { mutableStateOf<Int?>(null) }
        var addTo by remember { mutableStateOf<Track?>(null) }
        var coverColors by remember { mutableStateOf(a.store.coverColors) }
        var sorting by remember { mutableStateOf(false) }
        var speedOpen by remember { mutableStateOf(false) }
        val infoText by info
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
        val more = if (isVirtual(tab)) listOfNotNull(
            if (tab != FAVORITES && stats.plays.isNotEmpty()) stringResource(R.string.clear_history) to { lib.clearHistory() } else null,
            if (pl != null && pl.tracks.isNotEmpty()) stringResource(R.string.m3u_export) to {
                exportPlaylist = tab
                try { exportM3u.launch(pl.name + ".m3u8") } catch (e: Exception) { }
            } else null,
        ) else listOfNotNull(
            stringResource(R.string.add_files) to { addFiles(tab) },
            if (pl != null && pl.folders.isNotEmpty()) stringResource(R.string.rescan) to { lib.rescan(tab) } else null,
            if (pl != null && pl.tracks.size > 1) stringResource(R.string.sort) to { sorting = true } else null,
            if (pl != null && pl.tracks.size > 1) stringResource(R.string.reorder) to { page = Page.EDIT } else null,
            stringResource(R.string.m3u_import) to { try { importM3u.launch(arrayOf("audio/x-mpegurl", "audio/mpegurl", "application/vnd.apple.mpegurl", "application/x-mpegurl", "*/*")) } catch (e: Exception) { } },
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
                onSettings = { close { settings = true } },
                onAbout = { close { about = true } },
                onExit = {
                    e.shutdown()
                    finishAndRemoveTask()
                },
            )
        }) {
            val library = @Composable { mini: Boolean ->
                TracksScreen(model, covers, e::position, actions, tab, { tab = it; query = "" }, query, { query = it },
                    openMenu, { page = Page.NOW }, { addFolder(tab) }, { addTo = it }, more, showMini = mini)
            }
            when {
                page == Page.EQ -> EqualizerScreen(eq, actions) { page = if (!wide && state.track != null) Page.NOW else Page.LIBRARY }
                page == Page.BOOKMARKS -> BookmarksScreen(bookmarks, actions) { page = Page.LIBRARY }
                page == Page.EDIT && pl != null -> EditorScreen(pl, onDone = { ids -> lib.reorder(pl.id, ids); page = Page.LIBRARY },
                    onCancel = { page = Page.LIBRARY })
                wide -> Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(0.42f).fillMaxHeight()) { library(false) }
                    Spacer(Modifier.width(1.dp).fillMaxHeight().background(pal.line))
                    Box(Modifier.weight(0.58f).fillMaxHeight()) {
                        NowPlayingScreen(model, covers, e::position, actions, openMenu, { page = Page.EQ }, { sleep = true },
                            compact = true, coverColors = coverColors, onSpeed = { speedOpen = true })
                    }
                }
                page == Page.NOW -> NowPlayingScreen(model, covers, e::position, actions, { page = Page.LIBRARY },
                    { page = Page.EQ }, { sleep = true }, coverColors = coverColors, onSpeed = { speedOpen = true })
                else -> library(true)
            }
        }

        if (about) AboutDialog { about = false }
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
                        addTo?.let { t -> lib.add(nid, listOf(t)); addTo = null }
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
            PickPlaylistDialog(model, tab, onPick = { id -> lib.add(id, listOf(addTo!!)); addTo = null },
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
    override fun addBookmark() = e.addBookmark()
    override fun playBookmark(b: Bookmark) = e.playBookmark(b)
    override fun deleteBookmark(b: Bookmark) = e.deleteBookmark(b)
    override fun setEq(s: EqSettings) = e.setEq(s)
    override fun preset(i: Int): EqSettings = e.preset(i)
    override fun toggleFavorite(t: Track) = lib.toggleFavorite(t.id)
    override val presets: List<String> by lazy { e.presetNames() }
}
