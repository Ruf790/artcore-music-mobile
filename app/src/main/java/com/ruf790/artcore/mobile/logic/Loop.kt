package com.ruf790.artcore.mobile.logic

import java.io.ByteArrayOutputStream
import java.util.Locale

// ───────────── A-B repeat ─────────────

/**
 * The A-B button, like AIMP's: off → A (here) → A-B (here) → off. A B before (or right at) A cancels.
 * -1 — not set.
 */
fun abTap(a: Double, b: Double, pos: Double): Pair<Double, Double> = when {
    a < 0 -> pos.coerceAtLeast(0.0) to -1.0
    b < 0 -> if (pos > a + 0.5) a to pos else -1.0 to -1.0
    else -> -1.0 to -1.0
}

/** Back to A: the part A-B is set and the position reached B. */
fun abLoops(a: Double, b: Double, pos: Double): Boolean = a >= 0 && b > a && pos >= b

// ───────────── crossfade ─────────────

/** Tracks of one album in one folder: a mixed CD, a live set — no crossfade between them. */
fun sameAlbum(x: Track, y: Track): Boolean = x.album.isNotEmpty() && x.album == y.album && x.folder == y.folder

/**
 * Whether the end of [cur] fades into [next] for [seconds]: not for radio, CUE tracks, one album, repeat one,
 * nor tracks too short for it.
 */
fun crossfadeAllowed(cur: Track, next: Track?, seconds: Int, repeat: String, duration: Double): Boolean {
    if (seconds <= 0 || next == null || repeat == "one") return false
    if (cur.stream || next.stream || cur.cue || next.cue) return false
    if (cur.id == next.id || sameAlbum(cur, next)) return false
    if (duration < seconds * 2 + 5) return false
    if (next.duration in 0.1..(seconds * 2.0 + 5)) return false
    return true
}

/** Time to start the crossfade: the last [seconds] of the track. */
fun crossfadeStarts(pos: Double, duration: Double, seconds: Int): Boolean = duration > 0 && pos >= duration - seconds

// ───────────── recording the radio ─────────────

/** StreamTitle='Angerfist - Raise Your Fist';StreamUrl=''; → "Angerfist - Raise Your Fist" (null — none). */
fun parseIcyTitle(meta: String): String? {
    if (!meta.contains("StreamTitle='")) return null
    return meta.substringAfter("StreamTitle='").substringBefore("';").trim().trim('\u0000').trim()
}

/**
 * Takes a SHOUTcast / Icecast stream apart: [metaint] bytes of audio, then a length byte (×16) and that much
 * metadata, again and again. The audio goes to [onAudio] as it is (no re-encoding), a new title to [onTitle].
 */
class IcySplitter(
    private val metaint: Int,
    private val onAudio: (ByteArray, Int, Int) -> Unit,
    private val onTitle: (String) -> Unit,
) {
    private var left = metaint
    private var metaLen = -1
    private val meta = ByteArrayOutputStream()
    private var last: String? = null

    fun feed(buf: ByteArray, off: Int, len: Int) {
        if (metaint <= 0) {
            onAudio(buf, off, len)
            return
        }
        var i = off
        val end = off + len
        while (i < end) {
            when {
                left > 0 -> {
                    val n = minOf(left, end - i)
                    onAudio(buf, i, n)
                    i += n
                    left -= n
                }
                metaLen < 0 -> {
                    metaLen = (buf[i].toInt() and 0xff) * 16
                    i++
                    meta.reset()
                    if (metaLen == 0) {
                        metaLen = -1
                        left = metaint
                    }
                }
                else -> {
                    val n = minOf(metaLen - meta.size(), end - i)
                    meta.write(buf, i, n)
                    i += n
                    if (meta.size() == metaLen) {
                        val title = parseIcyTitle(decodeText(meta.toByteArray()))
                        if (!title.isNullOrEmpty() && title != last) {
                            last = title
                            onTitle(title)
                        }
                        metaLen = -1
                        left = metaint
                    }
                }
            }
        }
    }
}

/** A name that every file system takes: no \ / : * ? " < > |, no trailing dots, at most 120 characters. */
fun safeFileName(s: String): String {
    val c = s.replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), "_").trim().trimEnd('.').take(120).trim()
    return c.ifEmpty { "radio" }
}

/** The file extension of a stream by its Content-Type ("audio/aacp" → aac). */
fun extForContentType(type: String?): String {
    val t = type?.lowercase(Locale.ROOT) ?: return "mp3"
    return when {
        "aac" in t -> "aac"
        "ogg" in t -> "ogg"
        "opus" in t -> "opus"
        "flac" in t -> "flac"
        "wav" in t -> "wav"
        else -> "mp3"
    }
}

fun mimeForExt(ext: String): String = when (ext) {
    "aac" -> "audio/aac"
    "ogg" -> "audio/ogg"
    "opus" -> "audio/opus"
    "flac" -> "audio/flac"
    "wav" -> "audio/wav"
    else -> "audio/mpeg"
}
