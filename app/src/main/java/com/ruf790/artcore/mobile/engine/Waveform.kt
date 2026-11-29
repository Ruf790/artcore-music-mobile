package com.ruf790.artcore.mobile.engine

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.ruf790.artcore.mobile.logic.bucketOf
import com.ruf790.artcore.mobile.logic.trackId
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

/** The peaks of a whole file (0…1), [duration] seconds. */
class FileWave(val peaks: FloatArray, val duration: Double)

/**
 * Builds the waveform of a file once and keeps it in files/waves: Android's decoder (MP3, FLAC, AAC, Ogg, Opus,
 * WAV …), else VLC writing a small mono WAV (APE, WavPack, DSD, MPC, TAK …).
 */
class Waveform(private val ctx: Context) {
    companion object {
        const val BUCKETS = 2000
    }

    private val dir = File(ctx.filesDir, "waves").apply { mkdirs() }

    private fun file(uri: String) = File(dir, java.lang.Long.toHexString(trackId(uri)) + ".wave")

    fun cached(uri: String): FileWave? = try {
        val f = file(uri)
        if (!f.exists()) null else DataInputStream(f.inputStream().buffered()).use { inp ->
            val d = inp.readDouble()
            val n = inp.readInt()
            FileWave(FloatArray(n) { (inp.readUnsignedByte()) / 255f }, d)
        }
    } catch (e: Exception) {
        null
    }

    private fun save(uri: String, w: FileWave) {
        try {
            // a few hundred waves at most: the oldest go
            val all = dir.listFiles()?.sortedBy { it.lastModified() } ?: emptyList()
            if (all.size > 500) all.take(all.size - 500).forEach { it.delete() }
            DataOutputStream(file(uri).outputStream().buffered()).use { o ->
                o.writeDouble(w.duration)
                o.writeInt(w.peaks.size)
                w.peaks.forEach { o.writeByte((it.coerceIn(0f, 1f) * 255).toInt()) }
            }
        } catch (e: Exception) {
        }
    }

    suspend fun build(uri: String): FileWave? {
        cached(uri)?.let { return it }
        val w = try {
            decodeAndroid(uri)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            null
        } ?: try {
            decodeVlc(uri)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            null
        }
        if (w != null) save(uri, w)
        return w
    }

    private suspend fun decodeAndroid(uri: String): FileWave? {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(ctx, Uri.parse(uri), null)
            val track = (0 until ex.trackCount).firstOrNull {
                ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            ex.selectTrack(track)
            val fmt = ex.getTrackFormat(track)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return null
            val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L
            if (durUs <= 0) return null
            val codec = MediaCodec.createDecoderByType(mime)
            val peaks = FloatArray(BUCKETS)
            val hit = BooleanArray(BUCKETS)
            try {
                codec.configure(fmt, null, null, 0)
                codec.start()
                var encoding = AudioFormat.ENCODING_PCM_16BIT
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                while (true) {
                    coroutineContext.ensureActive()
                    if (!inputDone) {
                        val i = codec.dequeueInputBuffer(5000)
                        if (i >= 0) {
                            val buf = codec.getInputBuffer(i) ?: return null
                            val n = ex.readSampleData(buf, 0)
                            if (n < 0) {
                                codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0)
                                ex.advance()
                            }
                        }
                    }
                    val o = codec.dequeueOutputBuffer(info, 5000)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val of = codec.outputFormat
                        if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) encoding = of.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    } else if (o >= 0) {
                        val out = codec.getOutputBuffer(o)
                        if (out != null && info.size > 0) {
                            out.position(info.offset)
                            out.limit(info.offset + info.size)
                            out.order(ByteOrder.nativeOrder())
                            var m = 0f
                            when (encoding) {
                                AudioFormat.ENCODING_PCM_FLOAT -> {
                                    val fb = out.asFloatBuffer()
                                    while (fb.hasRemaining()) { val v = abs(fb.get()); if (v > m) m = v }
                                }
                                AudioFormat.ENCODING_PCM_32BIT -> {
                                    val ib = out.asIntBuffer()
                                    while (ib.hasRemaining()) { val v = abs(ib.get().toFloat() / Int.MAX_VALUE); if (v > m) m = v }
                                }
                                else -> {
                                    val sb = out.asShortBuffer()
                                    while (sb.hasRemaining()) { val v = abs(sb.get().toFloat() / 32768f); if (v > m) m = v }
                                }
                            }
                            val b = bucketOf(info.presentationTimeUs, durUs, BUCKETS)
                            hit[b] = true
                            if (m > peaks[b]) peaks[b] = m.coerceAtMost(1f)
                        }
                        codec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
            } finally {
                try { codec.stop() } catch (e: Throwable) { }
                codec.release()
            }
            fillGaps(peaks, hit)
            return FileWave(peaks, durUs / 1e6)
        } finally {
            ex.release()
        }
    }

    /**
     * Formats Android cannot decode: VLC converts the file to an 8 kHz mono WAV in the cache (faster than real time),
     * the peaks are read from it and the WAV is deleted.
     */
    private suspend fun decodeVlc(uri: String): FileWave? {
        val out = File(ctx.cacheDir, "wave-${System.nanoTime()}.wav")
        val pfd = ctx.contentResolver.openFileDescriptor(Uri.parse(uri), "r") ?: return null
        val lib = Vlc.get(ctx)
        val mp = MediaPlayer(lib)
        try {
            val m = Media(lib, pfd.fileDescriptor)
            m.addOption(":sout=#transcode{acodec=s16l,channels=1,samplerate=8000}:std{access=file,mux=wav,dst=${out.absolutePath}}")
            m.addOption(":sout-keep")
            m.addOption(":no-sout-video")
            m.addOption(":no-audio-time-stretch")
            mp.setMedia(m)
            m.release()
            // no event listener (its handler wants a looper thread): the end is when VLC stops and the file stops growing
            mp.play()
            var waited = 0
            var lastSize = -1L
            var still = 0
            while (waited < 180_000) {
                delay(250)
                waited += 250
                val size = if (out.exists()) out.length() else 0L
                still = if (size == lastSize) still + 1 else 0
                lastSize = size
                val playing = try { mp.isPlaying } catch (e: Throwable) { false }
                if (!playing && still >= 4 && waited > 1000) break
            }
            try { mp.stop() } catch (e: Throwable) { }
            if (!out.exists() || out.length() < 1000) return null
            return readWav(out)
        } finally {
            try { mp.release() } catch (e: Throwable) { }
            try { pfd.close() } catch (e: Throwable) { }
            out.delete()
        }
    }

    /** A 16-bit mono WAV: the "data" chunk into peaks. */
    private fun readWav(f: File): FileWave? {
        val bytes = f.readBytes()
        if (bytes.size < 44) return null
        val bb = java.nio.ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val rate = bb.getInt(24).takeIf { it > 0 } ?: 8000
        // find "data"
        var p = 12
        var start = -1
        var len = 0
        while (p + 8 <= bytes.size) {
            val id = String(bytes, p, 4, Charsets.US_ASCII)
            val size = bb.getInt(p + 4)
            if (id == "data") {
                start = p + 8
                len = if (size <= 0 || start + size > bytes.size) bytes.size - start else size
                break
            }
            p += 8 + maxOf(size, 0) + (size and 1)
        }
        if (start < 0) return null
        val samples = len / 2
        if (samples <= 0) return null
        val peaks = FloatArray(BUCKETS)
        for (i in 0 until samples) {
            val v = abs(bb.getShort(start + i * 2).toFloat() / 32768f)
            val b = (i.toLong() * BUCKETS / samples).toInt()
            if (v > peaks[b]) peaks[b] = v
        }
        return FileWave(peaks, samples.toDouble() / rate)
    }

    /** Buckets no buffer fell into (long buffers of short files) take the value before them. */
    private fun fillGaps(p: FloatArray, hit: BooleanArray) {
        for (i in 1 until p.size) if (!hit[i]) p[i] = p[i - 1]
    }
}
