package com.ruf790.artcore.mobile.engine

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.ruf790.artcore.mobile.logic.IcySplitter
import com.ruf790.artcore.mobile.logic.Track
import com.ruf790.artcore.mobile.logic.decodeText
import com.ruf790.artcore.mobile.logic.extForContentType
import com.ruf790.artcore.mobile.logic.mimeForExt
import com.ruf790.artcore.mobile.logic.parseRemotePlaylist
import com.ruf790.artcore.mobile.logic.safeFileName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.coroutineContext

/** A recording in progress: the station, one file or by tracks, the file now, bytes and files so far. */
data class RecState(
    val uri: String,
    val station: String,
    val perTrack: Boolean,
    val file: String = "",
    val bytes: Long = 0,
    val files: Int = 0,
    val startedAt: Long = System.currentTimeMillis(),
)

/** What was saved when a recording ended (for the message), or why it failed. */
data class RecResult(val files: Int, val folder: String, val error: String = "")

/**
 * Records a radio station into Music/ArtCore Radio/<station>/: its own connection to the stream, the bytes saved as
 * they come (MP3 / AAC / Ogg — no re-encoding), the ICY metadata taken out of them; "by tracks" starts a new file
 * on every new title from the station.
 */
class Recorder(private val ctx: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    @Volatile private var conn: HttpURLConnection? = null

    private val _state = MutableStateFlow<RecState?>(null)
    val state: StateFlow<RecState?> = _state
    private val _result = MutableStateFlow<RecResult?>(null)
    val result: StateFlow<RecResult?> = _result

    fun clearResult() {
        _result.value = null
    }

    fun start(t: Track, perTrack: Boolean) {
        if (!t.stream || job?.isActive == true) return
        _state.value = RecState(t.uri, t.title, perTrack)
        job = scope.launch {
            var files = 0
            var error = ""
            val folder = "Music/ArtCore Radio/" + safeFileName(t.title)
            try {
                files = record(t, perTrack, folder)
            } catch (e: kotlinx.coroutines.CancellationException) {
                files = _state.value?.files ?: 0
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
                files = _state.value?.files ?: 0
            } finally {
                _state.value = null
                _result.value = RecResult(files, folder, error)
            }
        }
    }

    fun stop() {
        val j = job ?: return
        j.cancel()
        // the read blocks on the socket: closing the connection ends it
        scope.launch { try { conn?.disconnect() } catch (e: Exception) { } }
    }

    val recording: Boolean get() = job?.isActive == true

    /** Opens the stream (redirects, a .pls / .m3u behind the link), returns the connection with the audio. */
    private fun open(start: String): HttpURLConnection {
        var url = start
        var hops = 0
        while (true) {
            val c = URL(url).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false          // http ↔ https redirects are followed by hand
            c.connectTimeout = 10_000
            c.readTimeout = 30_000
            c.setRequestProperty("Icy-MetaData", "1")
            c.setRequestProperty("User-Agent", "ArtCoreMusicMobile")
            val code = c.responseCode
            if (code in 300..399 && hops < 6) {
                val loc = c.getHeaderField("Location") ?: throw IllegalStateException("HTTP $code")
                url = URL(URL(url), loc).toString()
                c.disconnect()
                hops++
                continue
            }
            if (code !in 200..299) {
                c.disconnect()
                throw IllegalStateException("HTTP $code")
            }
            val type = (c.contentType ?: "").lowercase(Locale.ROOT)
            if (("mpegurl" in type || "scpls" in type || type.startsWith("text/")) && hops < 6) {
                val text = c.inputStream.use { decodeText(it.readBytesLimited(256 * 1024)) }
                c.disconnect()
                url = parseRemotePlaylist(text).firstOrNull()?.first ?: throw IllegalStateException("no stream in the playlist")
                hops++
                continue
            }
            if ("mpegurl" in type && url.endsWith(".m3u8")) throw IllegalStateException("HLS")
            return c
        }
    }

    private suspend fun record(t: Track, perTrack: Boolean, folder: String): Int {
        val c = open(t.uri)
        conn = c
        val ext = extForContentType(c.contentType)
        val metaint = c.getHeaderField("icy-metaint")?.toIntOrNull() ?: 0
        val stamp = SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.ROOT)
        var out: Sink? = null
        var files = 0
        var bytes = 0L
        var lastEmit = 0L

        fun openFile(name: String) {
            out?.close()
            out = Sink.open(ctx, folder, safeFileName(name), ext)
            files++
            _state.value = _state.value?.copy(file = "${safeFileName(name)}.$ext", files = files)
        }

        openFile(t.title + " " + stamp.format(Date()))
        val splitter = IcySplitter(metaint,
            onAudio = { b, o, n ->
                out?.write(b, o, n)
                bytes += n
                if (bytes - lastEmit > 64 * 1024) {
                    lastEmit = bytes
                    _state.value = _state.value?.copy(bytes = bytes)
                }
            },
            onTitle = { title -> if (perTrack) openFile(title) })
        try {
            c.inputStream.use { inp ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    coroutineContext.ensureActive()
                    val n = inp.read(buf)
                    if (n < 0) break
                    splitter.feed(buf, 0, n)
                }
            }
        } finally {
            out?.close()
            c.disconnect()
            conn = null
        }
        return files
    }
}

private fun java.io.InputStream.readBytesLimited(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (out.size() < max) {
        val n = read(buf)
        if (n < 0) break
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}

/** A file being written: in the shared Music folder (Android 10+, no permission needed) or the app's own one. */
private class Sink(private val os: OutputStream, private val done: () -> Unit) {
    private var written = 0L

    fun write(b: ByteArray, o: Int, n: Int) {
        os.write(b, o, n)
        written += n
    }

    fun close() {
        try { os.close() } catch (e: Exception) { }
        done()
    }

    companion object {
        fun open(ctx: Context, folder: String, name: String, ext: String): Sink {
            if (Build.VERSION.SDK_INT >= 29) {
                val cr = ctx.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, "$name.$ext")
                    put(MediaStore.Audio.Media.MIME_TYPE, mimeForExt(ext))
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "$folder/")
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val uri: Uri = cr.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("cannot create $name.$ext")
                val os = cr.openOutputStream(uri) ?: throw IllegalStateException("cannot write $name.$ext")
                lateinit var sink: Sink
                sink = Sink(os) {
                    try {
                        if (sink.written == 0L) {
                            cr.delete(uri, null, null)
                        } else {
                            cr.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
                        }
                    } catch (e: Exception) { }
                }
                return sink
            }
            val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_MUSIC), folder.removePrefix("Music/")).apply { mkdirs() }
            val f = File(dir, "$name.$ext")
            lateinit var sink: Sink
            sink = Sink(FileOutputStream(f)) { if (sink.written == 0L) f.delete() }
            return sink
        }
    }
}
