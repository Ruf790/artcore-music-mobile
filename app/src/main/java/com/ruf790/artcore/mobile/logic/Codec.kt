package com.ruf790.artcore.mobile.logic

import org.json.JSONArray
import org.json.JSONObject

/** The playlists on disk (files/library.json) and the bookmarks / equalizer in the settings, as JSON. */
object Codec {
    fun track(t: Track): JSONObject = JSONObject()
        .put("id", t.id).put("uri", t.uri).put("title", t.title).put("artist", t.artist).put("album", t.album)
        .put("year", t.year).put("n", t.number).put("dur", t.duration).put("folder", t.folder).put("ext", t.ext)
        .put("size", t.size).put("art", t.art).put("src", t.source)
        .apply {
            if (t.name.isNotEmpty()) put("name", t.name)
            if (t.start > 0) put("start", t.start)
            if (t.end > 0) put("end", t.end)
            if (t.rate > 0) put("rate", t.rate)
            if (t.channels > 0) put("ch", t.channels)
            if (t.bitrate > 0) put("kbps", t.bitrate)
        }

    fun track(o: JSONObject): Track {
        val uri = o.getString("uri")
        return Track(
            id = o.optLong("id", trackId(uri)), uri = uri, title = o.optString("title"), artist = o.optString("artist"),
            album = o.optString("album"), year = o.optString("year"), number = o.optInt("n"),
            duration = o.optDouble("dur", 0.0).let { if (it.isNaN()) 0.0 else it }, folder = o.optString("folder"),
            ext = o.optString("ext"), size = o.optLong("size"), art = o.optString("art"), source = o.optString("src"),
            name = o.optString("name"), start = o.optDouble("start", 0.0), end = o.optDouble("end", 0.0),
            rate = o.optInt("rate"), channels = o.optInt("ch"), bitrate = o.optInt("kbps"),
        )
    }

    fun library(playlists: List<Playlist>): String {
        val arr = JSONArray()
        for (p in playlists) {
            arr.put(JSONObject().put("id", p.id).put("name", p.name)
                .put("folders", JSONArray(p.folders))
                .put("tracks", JSONArray().apply { p.tracks.forEach { put(track(it)) } }))
        }
        return JSONObject().put("version", 1).put("playlists", arr).toString()
    }

    fun library(json: String): List<Playlist> {
        val arr = JSONObject(json).optJSONArray("playlists") ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val tr = o.optJSONArray("tracks") ?: JSONArray()
            val fo = o.optJSONArray("folders") ?: JSONArray()
            Playlist(o.getInt("id"), o.optString("name"),
                (0 until tr.length()).map { track(tr.getJSONObject(it)) },
                (0 until fo.length()).map { fo.getString(it) })
        }
    }

    fun bookmarks(list: List<Bookmark>): String = JSONArray().apply {
        list.forEach {
            put(JSONObject().put("id", it.trackId).put("uri", it.uri).put("title", it.title).put("artist", it.artist)
                .put("pos", it.pos).put("at", it.at).apply { if (it.name.isNotEmpty()) put("name", it.name) })
        }
    }.toString()

    fun bookmarks(json: String): List<Bookmark> = try {
        val a = JSONArray(json)
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Bookmark(o.getLong("id"), o.getString("uri"), o.optString("title"), o.optString("artist"),
                o.optDouble("pos", 0.0), o.optLong("at"), o.optString("name"))
        }
    } catch (e: Exception) {
        emptyList()
    }

    /** Positions of long tracks: id → seconds. */
    fun positions(m: Map<Long, Double>): String = JSONObject().apply { m.forEach { (k, v) -> put(k.toString(), v) } }.toString()

    fun positions(json: String): Map<Long, Double> = try {
        val o = JSONObject(json)
        o.keys().asSequence().mapNotNull { k -> k.toLongOrNull()?.let { it to o.getDouble(k) } }.toMap()
    } catch (e: Exception) {
        emptyMap()
    }
}

/** The equalizer: on/off, the preset it came from (-1 — own), the preamp and the 10 bands in dB (−20…+20). */
data class EqSettings(
    val enabled: Boolean = false,
    val preset: Int = -1,
    val preamp: Float = 0f,
    val bands: List<Float> = List(EQ_BANDS) { 0f },
) {
    fun encode(): String = (listOf(if (enabled) "1" else "0", preset.toString(), preamp.toString()) +
        bands.map { it.toString() }).joinToString(";")

    companion object {
        fun decode(s: String?): EqSettings {
            val p = s?.split(';') ?: return EqSettings()
            if (p.size < 3 + EQ_BANDS) return EqSettings()
            return try {
                EqSettings(p[0] == "1", p[1].toInt(), p[2].toFloat().coerceIn(-20f, 20f),
                    p.drop(3).take(EQ_BANDS).map { it.toFloat().coerceIn(-20f, 20f) })
            } catch (e: NumberFormatException) {
                EqSettings()
            }
        }
    }
}

const val EQ_BANDS = 10

/** The bands of VLC's equalizer (Hz), for the labels. */
val EQ_FREQS = listOf(31, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

fun freqLabel(hz: Int): String = if (hz >= 1000) "${hz / 1000}k" else "$hz"
