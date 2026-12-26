package com.ruf790.artcore.mobile.lib

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.ruf790.artcore.mobile.R
import com.ruf790.artcore.mobile.logic.Backup
import com.ruf790.artcore.mobile.logic.Codec
import com.ruf790.artcore.mobile.logic.Playlist
import com.ruf790.artcore.mobile.logic.FAVORITES
import com.ruf790.artcore.mobile.logic.MOST_PLAYED
import com.ruf790.artcore.mobile.logic.RECENT
import com.ruf790.artcore.mobile.logic.SortKey
import com.ruf790.artcore.mobile.logic.Stats
import com.ruf790.artcore.mobile.logic.decodeText
import com.ruf790.artcore.mobile.logic.fileNameOf
import com.ruf790.artcore.mobile.logic.isPlaylistFile
import com.ruf790.artcore.mobile.logic.isUrl
import com.ruf790.artcore.mobile.logic.isVirtual
import com.ruf790.artcore.mobile.logic.parseRemotePlaylist
import com.ruf790.artcore.mobile.logic.relink
import com.ruf790.artcore.mobile.logic.streamTrack
import com.ruf790.artcore.mobile.logic.virtualTracks
import com.ruf790.artcore.mobile.logic.Track
import com.ruf790.artcore.mobile.logic.exportM3u
import com.ruf790.artcore.mobile.logic.matchM3u
import com.ruf790.artcore.mobile.logic.parseM3u
import com.ruf790.artcore.mobile.logic.sortTracks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** "Adding a folder": what is being read now and how many files were found. */
data class Scan(val folder: String, val found: Int)

/**
 * The playlists (tabs), like the playlists of ArtCore Music on Windows: filled from folders or single files,
 * grouped by album, kept in files/library.json.
 */
class Library(private val ctx: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val file = File(ctx.filesDir, "library.json")
    private val scanner = Scanner(ctx)
    private var scanJob: Job? = null

    private val _playlists = MutableStateFlow(load())
    val playlists: StateFlow<List<Playlist>> = _playlists
    private val statsFile = File(ctx.filesDir, "stats.json")
    private val _stats = MutableStateFlow(try { Stats.decode(if (statsFile.exists()) statsFile.readText() else null) } catch (e: Exception) { Stats() })
    /** ★ Favourites and the play counts. */
    val stats: StateFlow<Stats> = _stats

    private fun setStats(st: Stats) {
        _stats.value = st
        val json = st.encode()
        scope.launch(Dispatchers.IO) {
            synchronized(statsFile) {
                val tmp = File(statsFile.path + ".tmp")
                tmp.writeText(json)
                tmp.renameTo(statsFile)
            }
        }
    }

    fun toggleFavorite(id: Long) = setStats(_stats.value.toggleFavorite(id))
    fun played(id: Long) = setStats(_stats.value.played(id, System.currentTimeMillis()))
    fun clearHistory() = setStats(_stats.value.clearHistory())

    /** The ★ / recent / most played lists, made from the stats and every playlist. */
    fun virtual(id: Int, stats: Stats = _stats.value, lists: List<Playlist> = _playlists.value): Playlist {
        val name = ctx.getString(when (id) {
            FAVORITES -> R.string.favorites
            RECENT -> R.string.recent
            else -> R.string.most_played
        })
        return Playlist(id, name, virtualTracks(id, stats, lists.flatMap { it.tracks }.distinctBy { it.id }))
    }

    private val _scan = MutableStateFlow<Scan?>(null)
    val scan: StateFlow<Scan?> = _scan

    private fun load(): List<Playlist> {
        val list = try {
            if (file.exists()) Codec.library(file.readText()) else emptyList()
        } catch (e: Exception) {
            emptyList()
        }
        // 1.3.4: a track twice in a playlist (the same station in a .pls and an .m3u of a folder) crashed the list
        return list.map { it.copy(tracks = it.tracks.distinctBy { t -> t.id }) }
            .ifEmpty { listOf(Playlist(0, ctx.getString(R.string.default_playlist))) }
    }

    private fun save() {
        val json = Codec.library(_playlists.value)
        scope.launch(Dispatchers.IO) {
            synchronized(file) {
                val tmp = File(file.path + ".tmp")
                tmp.writeText(json)
                tmp.renameTo(file)
            }
        }
    }

    private fun update(f: (List<Playlist>) -> List<Playlist>) {
        _playlists.value = f(_playlists.value)
        save()
    }

    fun playlist(id: Int): Playlist? = if (isVirtual(id)) virtual(id) else _playlists.value.firstOrNull { it.id == id }

    fun create(name: String): Int {
        val id = (_playlists.value.maxOfOrNull { it.id } ?: -1) + 1
        update { it + Playlist(id, name.trim().ifEmpty { ctx.getString(R.string.new_playlist) }) }
        return id
    }

    fun rename(id: Int, name: String) = update { l -> l.map { if (it.id == id && name.isNotBlank()) it.copy(name = name.trim()) else it } }

    fun delete(id: Int) = update { l ->
        val rest = l.filter { it.id != id }
        rest.ifEmpty { listOf(Playlist(0, ctx.getString(R.string.default_playlist))) }
    }

    fun clear(id: Int) = update { l -> l.map { if (it.id == id) it.copy(tracks = emptyList(), folders = emptyList()) else it } }

    fun remove(id: Int, trackId: Long) {
        when (id) {
            FAVORITES -> if (trackId in _stats.value.favorites) toggleFavorite(trackId)
            RECENT, MOST_PLAYED -> setStats(_stats.value.forget(trackId))
            else -> removeFromPlaylist(id, trackId)
        }
    }

    private fun removeFromPlaylist(id: Int, trackId: Long) = update { l ->
        l.map { if (it.id == id) it.copy(tracks = it.tracks.filter { t -> t.id != trackId }) else it }
    }

    fun add(id: Int, tracks: List<Track>) = update { l ->
        l.map { p ->
            if (p.id != id) p else {
                val have = p.tracks.map { it.id }.toHashSet()
                p.copy(tracks = p.tracks + tracks.distinctBy { it.id }.filter { it.id !in have })
            }
        }
    }

    fun sort(id: Int, key: SortKey, descending: Boolean) = update { l ->
        l.map { if (it.id == id) it.copy(tracks = sortTracks(it.tracks, key, descending)) else it }
    }

    /** The order from the playlist editor (drag and drop): [ids] in the new order. */
    fun reorder(id: Int, ids: List<Long>) = update { l ->
        l.map { p ->
            if (p.id != id) p else {
                val byId = p.tracks.associateBy { it.id }
                val ordered = ids.mapNotNull { byId[it] }
                val set = ids.toHashSet()
                val rest = p.tracks.filter { it.id !in set }      // added while editing
                p.copy(tracks = ordered + rest)
            }
        }
    }

    fun m3uOf(id: Int): String = exportM3u(playlist(id)?.tracks ?: emptyList())

    /**
     * An .m3u becomes a new playlist with the tracks of the library it names (the files must be in an added folder:
     * Android gives no access to the paths of the list by themselves). Returns (playlist id, found, not found).
     */
    fun importM3u(name: String, text: String): Triple<Int, Int, Int> {
        val all = _playlists.value.flatMap { it.tracks }.distinctBy { it.id }
        // stations (URLs, a .pls) become radio; the rest are matched to the files of the added folders
        val stations = parseRemotePlaylist(text).map { (u, t) -> streamTrack(u, t) }
        val isPls = text.lines().any { it.trim().equals("[playlist]", true) || Regex("""^File\d+=""", RegexOption.IGNORE_CASE).containsMatchIn(it.trim()) }
        val (found, missing) = if (isPls) emptyList<Track>() to 0
        else matchM3u(parseM3u(text).filter { !isUrl(it) }, all)
        val id = create(name.substringBeforeLast('.').ifBlank { ctx.getString(R.string.new_playlist) })
        add(id, found + stations)
        return Triple(id, found.size + stations.size, missing)
    }

    /** Keep the permission for a picked folder for good; read and write: write is for "Delete the file from the device". */
    fun keepAccess(tree: Uri) {
        try {
            ctx.contentResolver.takePersistableUriPermission(tree,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } catch (e: SecurityException) {
            try {
                ctx.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e2: SecurityException) {
                // still readable for this session
            }
        }
    }

    /** A folder from the system picker: keep the permission for good, read it in the background, add its files. */
    fun addFolder(id: Int, tree: Uri) {
        keepAccess(tree)
        runScan {
            val found = scanner.scanTree(tree, { n, folder -> _scan.value = Scan(folder, n) })
            withContext(Dispatchers.Main) {
                add(id, found)
                update { l ->
                    l.map { p -> if (p.id == id && tree.toString() !in p.folders) p.copy(folders = p.folders + tree.toString()) else p }
                }
            }
        }
    }

    /** Single files (picked or opened from another app). */
    fun addFiles(id: Int, uris: List<Uri>) {
        uris.forEach {
            try {
                ctx.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: SecurityException) { }
        }
        runScan {
            val found = uris.flatMapIndexed { i, u ->
                _scan.value = Scan("", i)
                // a .pls / .m3u picked as a file: its stations (1.3.1 — 1.3.0 added the text file as a "track")
                val dn = displayName(u)
                if (isPlaylistFile(dn)) {
                    val st = stationsOf(u)
                    val base = dn.substringBeforeLast('.')
                    st.mapIndexed { n, (url, title) -> streamTrack(url, title.ifEmpty { if (st.size == 1) base else "$base ${n + 1}" }) }
                }
                else listOfNotNull(scanner.scanFile(u))
            }
            withContext(Dispatchers.Main) { add(id, found) }
        }
    }

    /** The name of a picked file ("hardcorepower.pls"): a content uri often has only a number in it. */
    fun displayName(uri: Uri): String {
        val n: String? = try {
            ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (e: Exception) {
            null
        }
        return n ?: fileNameOf(uri.toString())
    }

    /** The stations of a local .pls / .m3u (empty — none, or it could not be read). */
    fun stationsOf(uri: Uri): List<Pair<String, String>> = try {
        ctx.contentResolver.openInputStream(uri)?.use { inp ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (out.size() < 512 * 1024) {
                val n = inp.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
            }
            parseRemotePlaylist(decodeText(out.toByteArray()))
        } ?: emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    suspend fun readFile(uri: Uri): Track? = withContext(Dispatchers.IO) { scanner.scanFile(uri) }

    // ───────────── 1.3.0 ─────────────

    /** Several tracks into another playlist ("Send to playlist"). */
    fun addTracks(id: Int, tracks: List<Track>) = add(id, tracks)

    fun removeMany(id: Int, ids: Set<Long>) {
        if (isVirtual(id)) {
            ids.forEach { remove(id, it) }
            return
        }
        update { l -> l.map { if (it.id == id) it.copy(tracks = it.tracks.filter { t -> t.id !in ids }) else it } }
    }

    /** Stations / streams by their address. */
    fun addStreams(id: Int, list: List<Pair<String, String>>) = add(id, list.map { (u, t) -> streamTrack(u, t) })

    /** A .pls / .m3u from the internet: its stations. Null — could not load it. */
    suspend fun downloadPlaylist(url: String): List<Pair<String, String>>? = withContext(Dispatchers.IO) {
        try {
            val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "ArtCoreMusicMobile")
            try {
                val type = c.contentType ?: ""
                if (type.startsWith("audio/") && !type.contains("mpegurl") && !type.contains("scpls")) {
                    listOf(url to "")                  // the link is a stream itself
                } else {
                    // at most 512 KB (readNBytes is Android 13+)
                    val bytes = c.inputStream.use { inp ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        while (out.size() < 512 * 1024) {
                            val n = inp.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                    parseRemotePlaylist(decodeText(bytes))
                }
            } finally {
                c.disconnect()
            }
        } catch (e: Exception) {
            null
        }
    }

    /** The folders the app may read (the ones added), for the folder browser. */
    fun roots(): List<Pair<Uri, String>> = ctx.contentResolver.persistedUriPermissions
        .filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
        .map { p -> p.uri to folderName(p.uri) }
        .sortedBy { it.second.lowercase() }

    /** "Music/Hardcore" of a picked folder. */
    fun folderName(tree: Uri): String = try {
        val id = DocumentsContract.getTreeDocumentId(tree)
        id.substringAfter(':', id).ifEmpty { id }.ifEmpty { tree.toString() }
    } catch (e: IllegalArgumentException) {
        tree.toString()
    }

    suspend fun list(tree: Uri, docId: String): List<FsEntry> = withContext(Dispatchers.IO) { scanner.list(tree, docId) }

    /** The ticked folders and files of the folder browser into a playlist. */
    fun addPicked(id: Int, tree: Uri, path: String, picked: List<FsEntry>) {
        runScan {
            val out = mutableListOf<Track>()
            for (e in picked) {
                if (e.dir) out += scanner.scanFrom(tree, e.docId, { n, folder -> _scan.value = Scan(folder, out.size + n) })
                else out += scanner.scanDoc(tree, e, path)
            }
            withContext(Dispatchers.Main) { add(id, out) }
        }
    }

    /**
     * "Delete the file from the device": the file goes, and with it every track of it in every playlist.
     * False — Android did not allow it (a folder added before 1.3.0 is readable only: add it again).
     */
    suspend fun deleteFile(t: Track): Boolean {
        if (t.stream) return false
        val ok = withContext(Dispatchers.IO) {
            try {
                DocumentsContract.deleteDocument(ctx.contentResolver, Uri.parse(t.uri))
            } catch (e: Exception) {
                false
            }
        }
        if (ok) {
            update { l -> l.map { p -> p.copy(tracks = p.tracks.filter { it.uri != t.uri }) } }
            setStats(_stats.value.let { st -> st.copy(favorites = st.favorites - t.id, plays = st.plays - t.id) })
        }
        return ok
    }

    /**
     * "Find moved files": the tracks whose file is gone are looked for by name and size in every added folder;
     * found ones get the new place (and keep their place in the playlist). Returns (found, still missing).
     */
    suspend fun findMoved(id: Int): Pair<Int, Int> {
        val p = playlist(id) ?: return 0 to 0
        val gone = withContext(Dispatchers.IO) {
            p.tracks.filter { t ->
                !t.stream && try {
                    ctx.contentResolver.openFileDescriptor(Uri.parse(t.uri), "r")?.close() == null
                } catch (e: Exception) {
                    true
                }
            }
        }
        if (gone.isEmpty()) return 0 to 0
        _scan.value = Scan("", 0)
        val fresh = withContext(Dispatchers.IO) {
            roots().flatMap { (tree, _) -> scanner.scanTree(tree, { n, f -> _scan.value = Scan(f, n) }) }
        }
        _scan.value = null
        val repl = relink(gone, fresh)
        replace(repl)
        return repl.size to gone.size - repl.size
    }

    /** The engine follows the moved tracks too (bookmarks, positions, the queue). */
    var onMoved: ((Map<Long, Track>) -> Unit)? = null

    /** Old track id → its new track: in every playlist, in ★ and the play counts. */
    private fun replace(repl: Map<Long, Track>) {
        if (repl.isEmpty()) return
        update { l -> l.map { pl -> pl.copy(tracks = pl.tracks.map { repl[it.id] ?: it }.distinctBy { it.id }) } }
        setStats(_stats.value.remap(repl.mapValues { it.value.id }))
        onMoved?.invoke(repl)
    }

    // ───────────── 1.5.0: the backup ─────────────

    /** Everything of a backup instead of the present playlists and stats. */
    fun restore(b: Backup) {
        update { b.playlists }
        setStats(b.stats)
    }

    /**
     * The folders of the playlists the app may not read: after a restore on another phone or a new install Android
     * wants them picked again.
     */
    fun closedFolders(): List<String> {
        val open = ctx.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri.toString() }.toHashSet()
        return _playlists.value.flatMap { it.folders }.distinct().filter { it !in open }
    }

    /**
     * [folder] of the playlists was picked again as [tree]. The same place — its tracks simply play again; another
     * one (a new phone, another card) — the files are looked for in it by name and size. Returns (found, not found).
     */
    suspend fun reopenFolder(folder: String, tree: Uri): Pair<Int, Int> {
        keepAccess(tree)
        scanJob?.join()
        val mine = _playlists.value.flatMap { it.tracks }.filter { it.source == folder }.distinctBy { it.id }
        if (tree.toString() == folder) return mine.size to 0
        _scan.value = Scan("", 0)
        val fresh = try {
            withContext(Dispatchers.IO) { scanner.scanTree(tree, { n, f -> _scan.value = Scan(f, n) }) }
        } finally {
            _scan.value = null
        }
        val repl = relink(mine, fresh)
        replace(repl)
        // nothing of it is there: a wrong folder, the old one stays on the list
        if (repl.isEmpty() && mine.isNotEmpty()) return 0 to mine.size
        update { l -> l.map { p -> p.copy(folders = p.folders.map { if (it == folder) tree.toString() else it }.distinct()) } }
        return repl.size to mine.size - repl.size
    }

    /** Read the playlist's folders again: new files are added, removed ones go, the order of the rest is kept. */
    fun rescan(id: Int) {
        val p = playlist(id) ?: return
        if (p.folders.isEmpty()) return
        runScan {
            val fresh = p.folders.flatMap { f -> scanner.scanTree(Uri.parse(f), { n, folder -> _scan.value = Scan(folder, n) }) }
            withContext(Dispatchers.Main) {
                update { l ->
                    l.map { pl ->
                        if (pl.id != id) pl else {
                            val byId = fresh.associateBy { it.id }
                            val kept = pl.tracks.mapNotNull { t -> if (t.source.isEmpty()) t else byId[t.id] }
                            val keptIds = kept.map { it.id }.toHashSet()
                            pl.copy(tracks = (kept + fresh.filter { it.id !in keptIds }).distinctBy { it.id })
                        }
                    }
                }
            }
        }
    }

    private fun runScan(work: suspend () -> Unit) {
        if (scanJob?.isActive == true) return
        _scan.value = Scan("", 0)
        scanJob = scope.launch(Dispatchers.IO) {
            try {
                work()
            } finally {
                _scan.value = null
            }
        }
    }

    val busy: Boolean get() = scanJob?.isActive == true
}
