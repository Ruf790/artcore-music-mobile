package com.ruf790.artcore.mobile.logic

import org.json.JSONArray
import org.json.JSONObject

/** What a backup file holds. [settings]: the values of the settings by key (String, Boolean, Int, Long, Float, Set). */
data class Backup(
    val playlists: List<Playlist>,
    val stats: Stats,
    val settings: Map<String, Any>,
    val created: Long = 0,
    val version: String = "",
)

/** The file was made by a newer version of the app, in a format this one does not know. */
class NewerBackupException : Exception()

/** The backup file: one JSON with the playlists, ★ and the play counts, the settings (with bookmarks, the equalizer). */
object BackupCodec {
    private const val APP = "ArtCoreMusicMobile"
    private const val FORMAT = 1

    private enum class T { STR, BOOL, INT, LONG, FLOAT, SET }

    /** Only these settings are saved and read back, each with its own type: a broken file cannot spoil the others. */
    private val KEYS = mapOf(
        "theme" to T.STR, "language" to T.STR, "cover_colors" to T.BOOL, "resume" to T.BOOL, "pause_unplug" to T.BOOL,
        "replay_gain" to T.STR, "mono" to T.BOOL, "fades" to T.BOOL, "waveform" to T.BOOL, "collapsed" to T.SET,
        "tech_line" to T.BOOL, "crossfade" to T.INT, "speed" to T.FLOAT, "shuffle" to T.BOOL, "repeat" to T.STR,
        "tab" to T.INT, "last_pl" to T.INT, "last_id" to T.LONG, "last_pos" to T.FLOAT, "eq" to T.STR,
        "bookmarks" to T.STR, "positions" to T.STR,
    )

    /** "group_<playlist id>": how that playlist is grouped. */
    private fun typeOf(key: String): T? = KEYS[key] ?: if (key.startsWith("group_")) T.STR else null

    fun encode(b: Backup): String {
        val s = JSONObject()
        for ((k, v) in b.settings) {
            when (typeOf(k)) {
                null -> {}
                T.SET -> (v as? Set<*>)?.let { set -> s.put(k, JSONArray(set.map { it.toString() })) }
                T.FLOAT -> (v as? Float)?.let { s.put(k, it.toDouble()) }
                else -> s.put(k, v)
            }
        }
        return JSONObject().put("app", APP).put("format", FORMAT).put("version", b.version).put("created", b.created)
            .put("library", JSONObject(Codec.library(b.playlists)))
            .put("stats", JSONObject(b.stats.encode()))
            .put("settings", s)
            .toString()
    }

    /** Null — not a backup of this app (or a damaged one). */
    fun decode(text: String): Backup? {
        val o = try { JSONObject(text) } catch (e: Exception) { return null }
        if (o.optString("app") != APP) return null
        if (o.optInt("format", 1) > FORMAT) throw NewerBackupException()
        return try {
            val lists = Codec.library(o.getJSONObject("library").toString())
                .filter { it.id >= 0 }.distinctBy { it.id }
                .map { p -> p.copy(tracks = p.tracks.distinctBy { it.id }) }
            if (lists.isEmpty()) return null
            val stats = Stats.decode(o.optJSONObject("stats")?.toString())
            Backup(lists, stats, settings(o.optJSONObject("settings") ?: JSONObject()), o.optLong("created"), o.optString("version"))
        } catch (e: Exception) {
            null
        }
    }

    private fun settings(o: JSONObject): Map<String, Any> {
        val out = HashMap<String, Any>()
        for (k in o.keys()) {
            val v = o.get(k)
            val x: Any? = when (typeOf(k)) {
                null -> null
                T.STR -> v as? String
                T.BOOL -> v as? Boolean
                T.INT -> (v as? Number)?.toInt()
                T.LONG -> (v as? Number)?.toLong()
                T.FLOAT -> (v as? Number)?.toFloat()
                T.SET -> (v as? JSONArray)?.let { a -> (0 until a.length()).map { a.get(it).toString() }.toSet() }
            }
            if (x != null) out[k] = x
        }
        (out["speed"] as? Float)?.let { out["speed"] = it.coerceIn(0.5f, 2f) }
        (out["crossfade"] as? Int)?.let { out["crossfade"] = it.coerceIn(0, 10) }
        return out
    }
}

/**
 * Files that moved, or a folder given again on another phone: [gone] tracks are looked for among [fresh] ones by the
 * file name and the size (a track of a CUE sheet also by its number). Old track id → its new track.
 */
fun relink(gone: List<Track>, fresh: List<Track>): Map<Long, Track> {
    val byKey = fresh.groupBy { it.fileName.lowercase() + "|" + it.size }
    val out = HashMap<Long, Track>()
    for (t in gone) {
        val c = byKey[t.fileName.lowercase() + "|" + t.size] ?: continue
        val m = if (t.cue) c.firstOrNull { it.cue && it.number == t.number } else c.firstOrNull { !it.cue }
        if (m != null) out[t.id] = m
    }
    return out
}

/** The marks of a track, by their place in it. */
fun marksOf(list: List<Bookmark>, trackId: Long): List<Bookmark> = list.filter { it.trackId == trackId }.sortedBy { it.pos }

/** The mark the position is in: the last one before it (a mix: "what plays now"); null — before the first. */
fun markAt(marks: List<Bookmark>, pos: Double): Bookmark? = marks.lastOrNull { it.pos <= pos + 0.5 }

/** A tap at [x] (0…1) close to a mark ([reach], 0…1) goes exactly to the mark. */
fun snapToMark(x: Float, marks: List<Float>, reach: Float): Float =
    marks.minByOrNull { kotlin.math.abs(it - x) }?.takeIf { kotlin.math.abs(it - x) <= reach } ?: x
