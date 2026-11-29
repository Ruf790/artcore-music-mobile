package com.ruf790.artcore.mobile.lib

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.ruf790.artcore.mobile.engine.Vlc
import com.ruf790.artcore.mobile.logic.Track
import com.ruf790.artcore.mobile.logic.cueTracks
import com.ruf790.artcore.mobile.logic.decodeText
import com.ruf790.artcore.mobile.logic.matchCueFile
import com.ruf790.artcore.mobile.logic.isPlaylistFile
import com.ruf790.artcore.mobile.logic.parseCue
import com.ruf790.artcore.mobile.logic.parseRemotePlaylist
import com.ruf790.artcore.mobile.logic.streamTrack
import com.ruf790.artcore.mobile.logic.extOf
import com.ruf790.artcore.mobile.logic.guessFromName
import com.ruf790.artcore.mobile.logic.isAudio
import com.ruf790.artcore.mobile.logic.isImage
import com.ruf790.artcore.mobile.logic.parseNumber
import com.ruf790.artcore.mobile.logic.parseYear
import com.ruf790.artcore.mobile.logic.pickCover
import com.ruf790.artcore.mobile.logic.sortForPlaylist
import com.ruf790.artcore.mobile.logic.trackId
import org.videolan.libvlc.Media
import org.videolan.libvlc.interfaces.IMedia

/**
 * Walks a folder chosen in the system picker (a document tree) and reads the tags of its audio files:
 * Android's MediaMetadataRetriever first (fast), VLC for what it cannot read (APE, WavPack, DSD, MPC, TAK …),
 * the file name when there are no tags at all.
 */
/** An entry of the folder browser. */
data class FsEntry(val docId: String, val name: String, val dir: Boolean, val size: Long)

class Scanner(private val ctx: Context) {

    private data class Entry(val docId: String, val name: String, val mime: String, val size: Long)

    private fun children(tree: Uri, docId: String): List<Entry> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        val out = mutableListOf<Entry>()
        val cols = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE)
        try {
            ctx.contentResolver.query(uri, cols, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    if (id != null) {
                        out += Entry(id, c.getString(1) ?: "", c.getString(2) ?: "", if (c.isNull(3)) 0L else c.getLong(3))
                    }
                }
            }
        } catch (e: Exception) {
            // a folder that went away or cannot be read: skipped
        }
        return out
    }

    /** All audio files under the tree, [progress] gets the number found so far and the folder being read. */
    fun scanTree(tree: Uri, progress: (Int, String) -> Unit, cancelled: () -> Boolean = { false }): List<Track> {
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        return scanFrom(tree, rootId, progress, cancelled)
    }

    /** The audio under one folder ([docId]) of a granted tree (the folder browser adds sub-folders this way). */
    fun scanFrom(tree: Uri, docId: String, progress: (Int, String) -> Unit, cancelled: () -> Boolean = { false }): List<Track> {
        val rootId = docId
        val rootName = rootId.substringAfter(':', rootId).ifEmpty { rootId }
        val out = mutableListOf<Track>()
        fun walk(docId: String, path: String, depth: Int) {
            if (depth > 24 || cancelled()) return
            val items = children(tree, docId)
            val images = items.filter { it.mime.startsWith("image/") || isImage(it.name) }
            val cover = pickCover(images.map { it.name })?.let { n ->
                DocumentsContract.buildDocumentUriUsingTree(tree, images.first { it.name == n }.docId).toString()
            } ?: ""
            val audio = items.filter { it.mime != DocumentsContract.Document.MIME_TYPE_DIR && isAudio(it.name) }
            if (audio.isNotEmpty()) progress(out.size, path)
            // CUE sheets first: the album file becomes its tracks and is not added once more as a whole
            val cues = items.filter { extOf(it.name) == "cue" && it.size in 1..512 * 1024 }
            val used = HashSet<String>()
            for (c in cues) {
                if (cancelled()) return
                val sheet = try {
                    ctx.contentResolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, c.docId))
                        ?.use { parseCue(decodeText(it.readBytes())) }
                } catch (e: Exception) {
                    null
                } ?: continue
                for (cf in sheet.files) {
                    val free = audio.map { it.name }.filter { it !in used }
                    val match = matchCueFile(cf.name, free, sheet.files.size == 1 && cues.size == 1) ?: continue
                    if (cf.tracks.isEmpty()) continue
                    val a = audio.first { it.name == match }
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, a.docId)
                    val whole = read(uri, a.name, a.size, path, cover, tree.toString())
                    out += cueTracks(sheet, cf, whole)
                    used += match
                }
            }
            // radio: the stations of the .pls / .m3u / .m3u8 of the folder (only their URLs: local lists are not tracks)
            for (pl in items.filter { isPlaylistFile(it.name) && it.size in 1..512 * 1024 }) {
                if (cancelled()) return
                val text = try {
                    ctx.contentResolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, pl.docId))
                        ?.use { decodeText(it.readBytes()) }
                } catch (e: Exception) {
                    null
                } ?: continue
                val name = pl.name.substringBeforeLast('.')
                val stations = parseRemotePlaylist(text)
                stations.forEachIndexed { i, (url, title) ->
                    // a file of one station without a title is named after the file ("hardcorepower")
                    val t = title.ifEmpty { if (stations.size == 1) name else "$name ${i + 1}" }
                    out += streamTrack(url, t).copy(source = tree.toString())
                }
            }
            for (a in audio) {
                if (cancelled()) return
                if (a.name in used) continue
                val uri = DocumentsContract.buildDocumentUriUsingTree(tree, a.docId)
                out += read(uri, a.name, a.size, path, cover, tree.toString())
                if (out.size % 10 == 0) progress(out.size, path)
            }
            items.filter { it.mime == DocumentsContract.Document.MIME_TYPE_DIR }
                .sortedBy { it.name.lowercase() }
                .forEach { walk(it.docId, "$path/${it.name}", depth + 1) }
        }
        walk(rootId, rootName, 0)
        return sortForPlaylist(out)
    }

    /** A folder of a granted tree for the folder browser: (docId, name, isDir, size), folders first. */
    fun list(tree: Uri, docId: String): List<FsEntry> = children(tree, docId)
        .filter { it.mime == DocumentsContract.Document.MIME_TYPE_DIR || isAudio(it.name) }
        .map { FsEntry(it.docId, it.name, it.mime == DocumentsContract.Document.MIME_TYPE_DIR, it.size) }
        .sortedWith(compareBy<FsEntry>({ !it.dir }, { it.name.lowercase() }))

    /** One audio file of a tree (picked in the folder browser). */
    fun scanDoc(tree: Uri, e: FsEntry, path: String): Track {
        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, e.docId)
        return read(uri, e.name, e.size, path, "", tree.toString())
    }

    /** One file (opened from another app or picked as a file). */
    fun scanFile(uri: Uri): Track? {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "audio"
        var size = 0L
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        c.getString(0)?.let { name = it }
                        if (!c.isNull(1)) size = c.getLong(1)
                    }
                }
        } catch (e: Exception) {
            // file:// or a provider without the columns
        }
        return read(uri, name, size, "", "", "")
    }

    private fun read(uri: Uri, name: String, size: Long, folder: String, cover: String, source: String): Track {
        val (gNum, gArtist, gTitle) = guessFromName(name)
        var title = ""
        var artist = ""
        var album = ""
        var year = ""
        var number = 0
        var duration = 0.0
        var embedded = false
        var bitrate = 0
        var rate = 0
        var channels = 0
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(ctx, uri)
            title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().trim()
            artist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty().trim()
                .ifEmpty { mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST).orEmpty().trim() }
            album = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty().trim()
            year = parseYear(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR))
                .ifEmpty { parseYear(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)) }
            number = parseNumber(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER))
            duration = (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000.0
            embedded = mmr.embeddedPicture != null
            bitrate = ((mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L) / 1000).toInt()
        } catch (e: Throwable) {
            // not a format Android knows: VLC below
        } finally {
            try { mmr.release() } catch (e: Throwable) { }
        }
        // the sample rate and the channels (AIMP's "44 kHz :: Stereo")
        try {
            val ex = android.media.MediaExtractor()
            try {
                ex.setDataSource(ctx, uri, null)
                for (i in 0 until ex.trackCount) {
                    val f = ex.getTrackFormat(i)
                    if (f.getString(android.media.MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                        if (f.containsKey(android.media.MediaFormat.KEY_SAMPLE_RATE)) rate = f.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE)
                        if (f.containsKey(android.media.MediaFormat.KEY_CHANNEL_COUNT)) channels = f.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT)
                        break
                    }
                }
            } finally {
                ex.release()
            }
        } catch (e: Throwable) {
        }
        if (title.isEmpty() || duration <= 0) {
            readWithVlc(uri)?.let { v ->
                if (title.isEmpty()) title = v.title
                if (artist.isEmpty()) artist = v.artist
                if (album.isEmpty()) album = v.album
                if (year.isEmpty()) year = v.year
                if (number == 0) number = v.number
                if (duration <= 0) duration = v.duration
            }
        }
        if (title.isEmpty()) {
            title = gTitle
            if (artist.isEmpty()) artist = gArtist
        }
        if (number == 0) number = gNum
        val u = uri.toString()
        return Track(
            id = trackId(u), uri = u, title = title, artist = artist, album = album, year = year, number = number,
            duration = duration, folder = folder, ext = extOf(name), size = size,
            art = if (embedded) "e" else cover, source = source, name = name,
            rate = rate, channels = channels, bitrate = bitrate,
        )
    }

    private fun readWithVlc(uri: Uri): Track? {
        return try {
            ctx.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val m = Media(Vlc.get(ctx), pfd.fileDescriptor)
                try {
                    m.parse(IMedia.Parse.ParseLocal)
                    fun meta(k: Int) = m.getMeta(k)?.trim().orEmpty()
                    var title = meta(IMedia.Meta.Title)
                    // VLC puts the file name ("fd://12") into the title when there is no tag
                    if (title.startsWith("fd://") || title.startsWith("content:")) title = ""
                    Track(0, "", title, meta(IMedia.Meta.Artist), meta(IMedia.Meta.Album), parseYear(meta(IMedia.Meta.Date)),
                        parseNumber(meta(IMedia.Meta.TrackNumber)), m.duration.coerceAtLeast(0L) / 1000.0)
                } finally {
                    m.release()
                }
            }
        } catch (e: Throwable) {
            null
        }
    }
}
