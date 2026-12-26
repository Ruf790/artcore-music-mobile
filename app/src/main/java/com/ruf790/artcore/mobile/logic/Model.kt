package com.ruf790.artcore.mobile.logic

import java.util.Locale

/**
 * A track of a playlist: a file the user added (a folder or single files), with the tags read once when it was added.
 * [art]: "" — no picture, "e" — the picture is inside the file, otherwise the uri of the folder's cover image.
 */
data class Track(
    val id: Long,
    val uri: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val year: String = "",
    val number: Int = 0,
    val duration: Double = 0.0,
    val folder: String = "",          // the folder path shown to the user, "Music/Angerfist/2008 - Mutilate"
    val ext: String = "",
    val size: Long = 0,
    val art: String = "",
    val source: String = "",          // the folder (tree uri) the track was added from; "" for single files
    val name: String = "",            // the file name, "01 - Mutilate.flac" (1.1.0; older entries: from the uri)
    val start: Double = 0.0,          // a track of a CUE sheet: where it starts in the file, seconds
    val end: Double = 0.0,            // … and ends (0 — the end of the file)
    val rate: Int = 0,                // Hz (1.3.0; 0 — not known)
    val channels: Int = 0,
    val bitrate: Int = 0,             // kbps
) {
    val cue: Boolean get() = start > 0.0 || end > 0.0
    /** An internet radio station / a stream added by its URL. */
    val stream: Boolean get() = uri.startsWith("http://") || uri.startsWith("https://")
    val fileName: String get() = name.ifEmpty { fileNameOf(uri) }
    /** "Music/Angerfist/2008 - Mutilate/01 - Mutilate.flac" (for .m3u). */
    val path: String get() = if (folder.isEmpty()) fileName else "$folder/$fileName"
}

/** A playlist (a tab), the folders it was filled from (for "Rescan"). */
data class Playlist(
    val id: Int,
    val name: String,
    val tracks: List<Track> = emptyList(),
    val folders: List<String> = emptyList(),
) {
    val duration: Double get() = tracks.sumOf { it.duration }
}

/** A run of tracks of the same album in the same folder ("album"), or the loose files of a folder ("folder"). */
data class Group(
    val kind: String,
    val title: String,
    val artist: String = "",
    val year: String = "",
    val tracks: List<Track> = emptyList(),
)

enum class Status { STOP, PLAY, PAUSE }

/** What the player is doing; [playlist] -1: a file opened from another app. */
data class PlayerState(
    val status: Status = Status.STOP,
    val playlist: Int = 0,
    val track: Track? = null,
    val duration: Double = 0.0,
    val shuffle: Boolean = false,
    val repeat: String = "off",       // off | all | one
    val index: Int = 0,               // 1-based place in the playlist
    val count: Int = 0,
    val next: Track? = null,
    val format: String = "",
    val sleepAt: Long = 0,            // elapsedRealtime of the sleep timer, 0 — off
    val sleepEndOfTrack: Boolean = false,
    val error: String = "",
    val seeked: Long = 0,             // changes on every seek (the lock screen redraws its bar)
    val speed: Float = 1f,
    val onAir: String = "",           // a stream: what it plays now ("Artist - Title" from the station)
    val abA: Double = -1.0,           // A-B repeat: the start / the end in seconds, -1 — not set
    val abB: Double = -1.0,
)

/** A mark in a track; [name] — what is there ("Angerfist – Riot"), may be empty. */
data class Bookmark(val trackId: Long, val uri: String, val title: String, val artist: String, val pos: Double, val at: Long,
                    val name: String = "")

fun fmtTime(seconds: Double): String {
    val s = if (seconds.isNaN() || seconds < 0) 0L else seconds.toLong()
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec)
    else String.format(Locale.ROOT, "%d:%02d", m, sec)
}

/** "Artist · Album · 2008" under the title. */
fun subtitle(t: Track): String = listOf(t.artist, t.album, t.year).filter { it.isNotEmpty() }.joinToString(" · ")

/** A stable id from the uri (64-bit FNV-1a): the same file has the same id in every playlist and after a rescan. */
fun trackId(uri: String): Long {
    var h = -0x340d631b7bdddcdbL
    for (c in uri) {
        h = h xor c.code.toLong()
        h *= 0x100000001b3L
    }
    return h and Long.MAX_VALUE
}

val AUDIO_EXT = setOf(
    "mp3", "mp2", "mpa", "flac", "ape", "wv", "m4a", "m4b", "mp4", "aac", "alac", "ogg", "oga", "opus", "wav", "w64",
    "aif", "aiff", "aifc", "wma", "mpc", "mp+", "tak", "tta", "dsf", "dff", "mka", "ac3", "eac3", "dts", "spx", "caf",
    "amr", "3gp", "mod", "xm", "it", "s3m",
)

val COVER_NAMES = listOf("cover", "folder", "front", "albumart", "album", "art", "scan")

fun extOf(name: String): String = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

fun isAudio(name: String): Boolean = extOf(name) in AUDIO_EXT

/** The picture of a folder: cover.jpg / folder.png / front.jpg …, else the first image; null — none. */
fun pickCover(images: List<String>): String? {
    if (images.isEmpty()) return null
    val byBase = images.associateBy { it.substringBeforeLast('.').lowercase(Locale.ROOT) }
    for (n in COVER_NAMES) byBase[n]?.let { return it }
    return images.firstOrNull { n -> COVER_NAMES.any { n.lowercase(Locale.ROOT).startsWith(it) } } ?: images.sorted().first()
}

fun isImage(name: String): Boolean = extOf(name) in setOf("jpg", "jpeg", "png", "webp")

/**
 * Tags from the file name when the file has none: "01 - Artist - Title", "01. Title", "Artist - Title", "03 Title".
 * Returns number (0 — none), artist, title.
 */
fun guessFromName(fileName: String): Triple<Int, String, String> {
    var s = fileName.substringBeforeLast('.').replace('_', ' ').trim()
    var num = 0
    val m = Regex("""^(?:(\d{1,2})[-.](\d{1,3})|(\d{1,3}))\s*(?:[-.)]\s*|\s+)(.+)$""").find(s)
    if (m != null) {
        val n = m.groupValues[2].ifEmpty { m.groupValues[3] }
        num = n.toIntOrNull() ?: 0
        s = m.groupValues[4].trim()
    }
    val parts = s.split(" - ", limit = 2)
    return if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
        Triple(num, parts[0].trim(), parts[1].trim())
    } else {
        Triple(num, "", s.ifEmpty { fileName })
    }
}

/** "3/12" → 3. */
fun parseNumber(s: String?): Int = s?.trim()?.substringBefore('/')?.trim()?.toIntOrNull() ?: 0

/** "2008-05-01" / "2008" → "2008". */
fun parseYear(s: String?): String = s?.let { Regex("""(1[89]|20)\d\d""").find(it)?.value } ?: ""

/** The playlist as albums: a new group when the folder or the album changes. */
fun groups(tracks: List<Track>): List<Group> {
    val out = mutableListOf<Group>()
    var run = mutableListOf<Track>()
    fun flush() {
        if (run.isEmpty()) return
        val f = run.first()
        if (f.album.isNotEmpty()) {
            val artists = run.map { it.artist }.filter { it.isNotEmpty() }.distinct()
            val artist = when {
                artists.size == 1 -> artists[0]
                artists.isEmpty() -> ""
                else -> "VA"
            }
            out += Group("album", f.album, artist, run.map { it.year }.firstOrNull { it.isNotEmpty() } ?: "", run)
        } else {
            out += Group("folder", f.folder.substringAfterLast('/'), "", "", run)
        }
        run = mutableListOf()
    }
    for (t in tracks) {
        val last = run.lastOrNull()
        if (last != null && (last.folder != t.folder || last.album != t.album)) flush()
        run.add(t)
    }
    flush()
    return out
}

/** Every word of the query in the title, the artist, the album or the folder. */
fun matches(t: Track, query: String): Boolean {
    val words = query.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return true
    val hay = "${t.title} ${t.artist} ${t.album} ${t.folder}".lowercase(Locale.ROOT)
    return words.all { hay.contains(it) }
}

fun filterGroups(groups: List<Group>, query: String): List<Group> {
    if (query.isBlank()) return groups
    return groups.mapNotNull { g ->
        val tr = g.tracks.filter { matches(it, query) }
        if (tr.isEmpty()) null else g.copy(tracks = tr)
    }
}

/** The order of a folder's files: by folder, then disc/number, then name. */
fun sortForPlaylist(tracks: List<Track>): List<Track> =
    tracks.sortedWith(compareBy<Track>({ it.folder.lowercase(Locale.ROOT) },
        { if (it.number > 0) it.number else Int.MAX_VALUE }, { it.uri.substringAfterLast("%2F").lowercase(Locale.ROOT) }))

/**
 * "FLAC · 44.1 kHz · 5.1", "MP3 · 320 kbps · 44.1 kHz". Lossless formats show no bitrate; lossy ones the
 * average one (size / duration).
 */
fun formatLine(ext: String, size: Long, duration: Double, rate: Int, channels: Int): String {
    val lossless = ext in setOf("flac", "ape", "wv", "wav", "w64", "aif", "aiff", "aifc", "alac", "tak", "tta", "dsf", "dff")
    val parts = mutableListOf(ext.uppercase(Locale.ROOT))
    if (!lossless && size > 0 && duration > 1) parts += "${(size * 8 / duration / 1000).toInt()} kbps"
    if (rate > 0) {
        val k = rate / 1000.0
        parts += (if (k == Math.floor(k)) "${k.toInt()}" else String.format(Locale.ROOT, "%.1f", k)) + " kHz"
    }
    when (channels) {
        1 -> parts += "mono"
        6 -> parts += "5.1"
        8 -> parts += "7.1"
        0, 2 -> {}
        else -> parts += "$channels ch"
    }
    return parts.filter { it.isNotEmpty() }.joinToString(" · ")
}

/**
 * The file name from a content uri: ".../document/primary%3AMusic%2FA%2F01.flac" → "01.flac".
 * Percent-decoding by hand ('+' stays '+', unlike URLDecoder).
 */
fun fileNameOf(uri: String): String = percentDecode(uri.substringAfterLast('/')).substringAfterLast('/').substringAfterLast(':')

fun percentDecode(s: String): String {
    val out = java.io.ByteArrayOutputStream()
    var i = 0
    while (i < s.length) {
        val c = s[i]
        val hex = if (c == '%' && i + 2 < s.length) s.substring(i + 1, i + 3).toIntOrNull(16) else null
        if (hex != null) {
            out.write(hex)
            i += 3
        } else {
            val b = c.toString().toByteArray(Charsets.UTF_8)
            out.write(b, 0, b.size)
            i++
        }
    }
    return String(out.toByteArray(), Charsets.UTF_8)
}

/** Sorting a playlist (AIMP's "Sort by"). */
enum class SortKey { TITLE, ARTIST, ALBUM, DURATION, FILE, PATH }

fun sortTracks(tracks: List<Track>, key: SortKey, descending: Boolean): List<Track> {
    val l = Locale.ROOT
    val cmp: Comparator<Track> = when (key) {
        SortKey.TITLE -> compareBy { it.title.lowercase(l) }
        SortKey.ARTIST -> compareBy<Track> { it.artist.lowercase(l) }.thenBy { it.album.lowercase(l) }.thenBy { it.number }
        SortKey.ALBUM -> compareBy<Track> { it.album.lowercase(l) }.thenBy { it.number }.thenBy { it.start }
        SortKey.DURATION -> compareBy { it.duration }
        SortKey.FILE -> compareBy<Track> { it.fileName.lowercase(l) }.thenBy { it.start }
        SortKey.PATH -> compareBy<Track> { it.folder.lowercase(l) }.thenBy { if (it.number > 0) it.number else Int.MAX_VALUE }
            .thenBy { it.fileName.lowercase(l) }.thenBy { it.start }
    }
    val sorted = tracks.sortedWith(cmp)          // stable: equal keys keep their order
    return if (descending) sorted.reversed() else sorted
}

/** Move one track from [from] to [to] (drag and drop in the playlist editor). */
fun <T> moved(list: List<T>, from: Int, to: Int): List<T> {
    if (from !in list.indices || to !in list.indices || from == to) return list
    val m = list.toMutableList()
    m.add(to, m.removeAt(from))
    return m
}

/** How a playlist is grouped ("Group by"). */
enum class GroupBy { ALBUM, FOLDER, ARTIST, NONE }

/**
 * The playlist in groups: by album (a new group when the folder or the album changes), by folder, by artist
 * (runs of the same artist), or one flat group. Streams are gathered in a group of their own at the end.
 */
fun groups(tracks: List<Track>, by: GroupBy): List<Group> {
    if (by == GroupBy.ALBUM) return groupsWithStreams(tracks) { groups(it) }
    if (by == GroupBy.NONE) return if (tracks.isEmpty()) emptyList() else listOf(Group("none", "", tracks = tracks))
    return groupsWithStreams(tracks) { files ->
        val out = mutableListOf<Group>()
        var run = mutableListOf<Track>()
        fun key(t: Track) = if (by == GroupBy.FOLDER) t.folder else t.artist.lowercase(Locale.ROOT)
        fun flush() {
            if (run.isEmpty()) return
            val f = run.first()
            out += if (by == GroupBy.FOLDER) Group("folder", f.folder.substringAfterLast('/'), tracks = run)
            else Group("artist", f.artist, tracks = run)
            run = mutableListOf()
        }
        for (t in files) {
            if (run.isNotEmpty() && key(run.last()) != key(t)) flush()
            run.add(t)
        }
        flush()
        out
    }
}

private fun groupsWithStreams(tracks: List<Track>, files: (List<Track>) -> List<Group>): List<Group> {
    val (streams, rest) = tracks.partition { it.stream }
    return files(rest) + if (streams.isEmpty()) emptyList() else listOf(Group("radio", "", tracks = streams))
}

/** A key that stays the same for a group while the playlist changes a little (collapsed groups are kept by it). */
fun groupKey(g: Group): String = g.kind + "|" + g.title + "|" + (g.tracks.firstOrNull()?.folder ?: "")

/** "37,42 MB", "2,36 GB", "512 KB". */
fun fmtSize(bytes: Long, locale: Locale = Locale.getDefault()): String = when {
    bytes >= 1L shl 30 -> String.format(locale, "%.2f GB", bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> String.format(locale, "%.2f MB", bytes / (1L shl 20).toDouble())
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

/** AIMP's second line: "FLAC :: 44 kHz :: 934 kbps :: Stereo :: 37,42 MB" (what is known of it). */
fun techLine(t: Track, locale: Locale = Locale.getDefault()): String {
    if (t.stream) return listOf("URL", t.uri.substringAfter("://").substringBefore('/')).joinToString(" :: ")
    val parts = mutableListOf<String>()
    if (t.ext.isNotEmpty()) parts += t.ext.uppercase(Locale.ROOT)
    if (t.rate > 0) parts += "${t.rate / 1000} kHz"
    val kbps = if (t.bitrate > 0) t.bitrate else if (t.size > 0 && t.duration > 1 && !t.cue) (t.size * 8 / t.duration / 1000).toInt() else 0
    if (kbps > 0) parts += "$kbps kbps"
    when (t.channels) {
        0 -> {}
        1 -> parts += "Mono"
        2 -> parts += "Stereo"
        6 -> parts += "5.1"
        8 -> parts += "7.1"
        else -> parts += "${t.channels} ch"
    }
    if (t.size > 0 && !t.cue) parts += fmtSize(t.size, locale)
    if (t.cue) parts += "CUE"
    return parts.joinToString(" :: ")
}

/** "66 / 6:02:30 / 2,36 GB": tracks, time, size (a CUE file is counted once). */
fun summary(tracks: List<Track>, locale: Locale = Locale.getDefault()): String {
    val size = tracks.filter { !it.stream }.distinctBy { it.uri }.sumOf { it.size }
    return listOf(tracks.size.toString(), fmtTime(tracks.sumOf { it.duration }), fmtSize(size, locale)).joinToString(" / ")
}

// ───────────── radio / URLs ─────────────

/** A station / a stream by its address; the title is the name given, else the host. */
fun streamTrack(url: String, title: String = ""): Track {
    val u = url.trim()
    val host = u.substringAfter("://").substringBefore('/').substringBefore('?')
    val ext = u.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "").lowercase(Locale.ROOT)
        .takeIf { it.length in 2..4 && it.all(Char::isLetterOrDigit) } ?: ""
    return Track(trackId(u), u, title.trim().ifEmpty { host }, folder = host, ext = ext)
}

fun isUrl(s: String): Boolean = s.trim().let { (it.startsWith("http://") || it.startsWith("https://")) && it.length > 10 && ' ' !in it }

/** The stations of a .pls or an .m3u (with #EXTINF names). Entries that are not URLs are left out. */
fun parseRemotePlaylist(text: String): List<Pair<String, String>> {
    val lines = text.lines().map { it.trim() }
    // a .pls: the [playlist] header, or (some stations leave it out) just "File1=…" lines
    val fileLine = Regex("""^File\d+=""", RegexOption.IGNORE_CASE)
    if (lines.any { it.equals("[playlist]", ignoreCase = true) || fileLine.containsMatchIn(it) }) {
        val files = sortedMapOf<Int, String>()
        val titles = HashMap<Int, String>()
        for (l in lines) {
            val m = Regex("""^(File|Title)(\d+)=(.*)$""", RegexOption.IGNORE_CASE).find(l) ?: continue
            val n = m.groupValues[2].toInt()
            if (m.groupValues[1].equals("File", true)) files[n] = m.groupValues[3].trim() else titles[n] = m.groupValues[3].trim()
        }
        return files.entries.filter { isUrl(it.value) }.map { it.value to (titles[it.key] ?: "") }
    }
    val out = mutableListOf<Pair<String, String>>()
    var title = ""
    for (l in lines) {
        when {
            l.startsWith("#EXTINF", ignoreCase = true) -> title = l.substringAfter(',', "").trim()
            l.startsWith("#") || l.isEmpty() -> {}
            else -> {
                if (isUrl(l)) out += l to title
                title = ""
            }
        }
    }
    return out
}

/** A playlist file (.pls / .m3u / .m3u8): its stations are added, not the file itself. */
fun isPlaylistFile(name: String): Boolean = extOf(name) in setOf("pls", "m3u", "m3u8")
