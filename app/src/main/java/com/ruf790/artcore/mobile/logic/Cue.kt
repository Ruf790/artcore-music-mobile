package com.ruf790.artcore.mobile.logic

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale

/** A CUE sheet: "album as one file" (FLAC / APE / WAV + .cue). */
data class CueSheet(val title: String, val performer: String, val date: String, val genre: String, val files: List<CueFile>)

data class CueFile(val name: String, val tracks: List<CueTrack>)

data class CueTrack(val number: Int, val title: String, val performer: String, val start: Double)

/**
 * The text of a .cue: UTF-8 (with or without a BOM), else Windows-1251 — the Russian rips of the 2000s are in it.
 */
fun decodeText(bytes: ByteArray): String {
    var b = bytes
    if (b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte()) b = b.copyOfRange(3, b.size)
    return try {
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString()
    } catch (e: CharacterCodingException) {
        String(b, Charset.forName("windows-1251"))
    }
}

private fun unquote(s: String): String {
    val t = s.trim()
    return if (t.length >= 2 && t.startsWith('"') && t.endsWith('"')) t.substring(1, t.length - 1) else t
}

/** "mm:ss:ff" (75 frames a second) → seconds. */
fun cueTime(s: String): Double? {
    val p = s.trim().split(':')
    if (p.size != 3) return null
    val m = p[0].toIntOrNull() ?: return null
    val sec = p[1].toIntOrNull() ?: return null
    val f = p[2].toIntOrNull() ?: return null
    return m * 60.0 + sec + f / 75.0
}

fun parseCue(text: String): CueSheet {
    var title = ""
    var performer = ""
    var date = ""
    var genre = ""
    val files = mutableListOf<CueFile>()
    var fileName: String? = null
    var tracks = mutableListOf<CueTrack>()
    var tNum = 0
    var tTitle = ""
    var tPerf = ""
    var tStart: Double? = null
    var inTrack = false

    fun closeTrack() {
        if (inTrack && tStart != null) tracks += CueTrack(tNum, tTitle, tPerf, tStart!!)
        inTrack = false
        tTitle = ""
        tPerf = ""
        tStart = null
    }

    fun closeFile() {
        closeTrack()
        fileName?.let { files += CueFile(it, tracks) }
        tracks = mutableListOf()
    }

    for (raw in text.lines()) {
        val line = raw.trim()
        if (line.isEmpty()) continue
        val cmd = line.substringBefore(' ').uppercase(Locale.ROOT)
        val rest = line.substringAfter(' ', "").trim()
        when (cmd) {
            "FILE" -> {
                closeFile()
                // FILE "name.flac" WAVE — the name may hold spaces and quotes
                fileName = if (rest.startsWith('"')) rest.substring(1).substringBeforeLast('"') else rest.substringBeforeLast(' ')
            }
            "TRACK" -> {
                closeTrack()
                inTrack = true
                tNum = rest.substringBefore(' ').toIntOrNull() ?: (tracks.size + 1)
            }
            "TITLE" -> if (inTrack) tTitle = unquote(rest) else title = unquote(rest)
            "PERFORMER" -> if (inTrack) tPerf = unquote(rest) else performer = unquote(rest)
            "INDEX" -> {
                val n = rest.substringBefore(' ')
                val t = cueTime(rest.substringAfter(' ', ""))
                if (inTrack && t != null && n == "01") tStart = t
            }
            "REM" -> {
                val k = rest.substringBefore(' ').uppercase(Locale.ROOT)
                val v = unquote(rest.substringAfter(' ', ""))
                if (k == "DATE") date = parseYear(v)
                if (k == "GENRE") genre = v
            }
        }
    }
    closeFile()
    return CueSheet(title, performer, date, genre, files)
}

/**
 * The audio file a FILE line means: the same name, else the same name with another extension (the .cue says
 * "album.wav", the folder has "album.flac"), else — one FILE and one audio file in the folder — that one.
 */
fun matchCueFile(cueName: String, audio: List<String>, onlyFile: Boolean): String? {
    val n = cueName.replace('\\', '/').substringAfterLast('/')
    audio.firstOrNull { it.equals(n, ignoreCase = true) }?.let { return it }
    val base = n.substringBeforeLast('.').lowercase(Locale.ROOT)
    audio.firstOrNull { it.substringBeforeLast('.').lowercase(Locale.ROOT) == base }?.let { return it }
    return if (onlyFile && audio.size == 1) audio[0] else null
}

/**
 * The tracks of one FILE of a sheet, made from the whole-file [file] track (its uri, tags, cover, duration).
 * Each ends where the next one starts; the last one at the end of the file.
 */
fun cueTracks(sheet: CueSheet, cf: CueFile, file: Track): List<Track> {
    val list = cf.tracks.sortedBy { it.start }
    return list.mapIndexed { i, ct ->
        val end = list.getOrNull(i + 1)?.start ?: 0.0
        val dur = if (end > 0) end - ct.start else (file.duration - ct.start).coerceAtLeast(0.0)
        file.copy(
            id = trackId(file.uri + "#" + ct.number),
            title = ct.title.ifEmpty { "Track %02d".format(Locale.ROOT, ct.number) },
            artist = ct.performer.ifEmpty { sheet.performer.ifEmpty { file.artist } },
            album = sheet.title.ifEmpty { file.album },
            year = sheet.date.ifEmpty { file.year },
            number = ct.number,
            duration = dur,
            start = ct.start,
            end = end,
        )
    }
}

// ───────────── .m3u ─────────────

/** A playlist as .m3u8 (UTF-8): #EXTINF and the path under the music folder; a CUE file is written once. */
fun exportM3u(tracks: List<Track>): String {
    val sb = StringBuilder("#EXTM3U\n")
    var lastUri = ""
    for (t in tracks) {
        if (t.cue && t.uri == lastUri) continue
        lastUri = t.uri
        val name = listOf(t.artist, t.title).filter { it.isNotEmpty() }.joinToString(" - ")
        sb.append("#EXTINF:").append(if (t.cue) -1 else t.duration.toLong()).append(',').append(name).append('\n')
        sb.append(t.path).append('\n')
    }
    return sb.toString()
}

/** The file entries of an .m3u / .m3u8 (paths, with '\' made '/'; URLs too). */
fun parseM3u(text: String): List<String> = text.lines().map { it.trim() }
    .filter { it.isNotEmpty() && !it.startsWith("#") }
    .map { it.replace('\\', '/') }

/**
 * Finds the library's tracks for the entries of an .m3u: by the last two parts of the path ("album/file.flac"),
 * else by the file name when only one file has it. A CUE file brings all its tracks. Returns the tracks and how many
 * entries were not found.
 */
fun matchM3u(entries: List<String>, library: List<Track>): Pair<List<Track>, Int> {
    fun tail(p: String, n: Int) = p.lowercase(Locale.ROOT).trimEnd('/').split('/').takeLast(n).joinToString("/")
    val byTail2 = library.groupBy { tail(it.path, 2) }
    val byName = library.groupBy { it.fileName.lowercase(Locale.ROOT) }
    val out = mutableListOf<Track>()
    val seen = HashSet<Long>()
    var missing = 0
    for (e in entries) {
        val hits = byTail2[tail(e, 2)] ?: byName[tail(e, 1)]?.takeIf { g -> g.map { it.uri }.distinct().size == 1 }
        if (hits.isNullOrEmpty()) {
            missing++
            continue
        }
        val uri = hits.first().uri
        hits.filter { it.uri == uri }.sortedBy { it.start }.forEach { if (seen.add(it.id)) out += it }
    }
    return out to missing
}
