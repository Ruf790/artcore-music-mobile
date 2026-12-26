package com.ruf790.artcore.mobile.lib

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import com.ruf790.artcore.mobile.logic.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Album pictures: the one inside the file, else the folder's cover.jpg. Decoded in the background to 128 px (rows)
 * or 512 px (the player); [version] ticks when a new one is ready so the screens redraw.
 */
class CoverLoader(private val ctx: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val limit = Semaphore(3)
    private val cache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val missing = HashSet<String>()
    private val loading = HashSet<String>()
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    /** The tracks of one album share their picture. */
    fun key(t: Track): String = if (t.art == "e") "e|${t.source}|${t.folder}|${t.album.ifEmpty { t.uri }}" else t.art

    fun get(t: Track, size: Int): Bitmap? {
        if (t.art.isEmpty()) return null
        val s = if (size <= 160) 128 else 512
        val k = key(t) + "@" + s
        cache.get(k)?.let { return it }
        synchronized(this) {
            if (k in missing || k in loading) return null
            loading += k
        }
        scope.launch {
            val b = limit.withPermit { decode(t, s) }
            synchronized(this@CoverLoader) {
                loading -= k
                if (b == null) missing += k
            }
            if (b != null) {
                cache.put(k, b)
                _version.value++
            }
        }
        return null
    }

    /** Folders were opened to the app again: the pictures that could not be read may be there now. */
    fun retry() {
        synchronized(this) { missing.clear() }
        _version.value++
    }

    /** Blocking, for the notification and the widgets. */
    fun load(t: Track, size: Int): Bitmap? {
        if (t.art.isEmpty()) return null
        val s = if (size <= 160) 128 else 512
        val k = key(t) + "@" + s
        cache.get(k)?.let { return it }
        return decode(t, s)?.also { cache.put(k, it) }
    }

    private fun decode(t: Track, size: Int): Bitmap? = try {
        val bytes: ByteArray? = if (t.art == "e") {
            val m = MediaMetadataRetriever()
            try {
                m.setDataSource(ctx, Uri.parse(t.uri))
                m.embeddedPicture
            } finally {
                try { m.release() } catch (e: Throwable) { }
            }
        } else {
            ctx.contentResolver.openInputStream(Uri.parse(t.art))?.use { it.readBytes() }
        }
        bytes?.let { scaled(it, size) }
    } catch (e: Throwable) {
        null
    }

    private fun scaled(bytes: ByteArray, size: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        var sample = 1
        while (o.outWidth / (sample * 2) >= size && o.outHeight / (sample * 2) >= size) sample *= 2
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val side = minOf(b.width, b.height)
        if (side <= size) return b
        val k = size.toFloat() / side
        return Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true)
    }
}
