package com.ruf790.artcore.mobile.logic

import org.json.JSONArray
import org.json.JSONObject

/** How often a track was played and when last. */
data class PlayStat(val count: Int, val last: Long)

/** The favourites (newest first) and the play counts, kept in files/stats.json. */
data class Stats(val favorites: List<Long> = emptyList(), val plays: Map<Long, PlayStat> = emptyMap()) {

    fun toggleFavorite(id: Long): Stats =
        if (id in favorites) copy(favorites = favorites - id) else copy(favorites = listOf(id) + favorites)

    fun played(id: Long, now: Long): Stats {
        val old = plays[id]
        return copy(plays = plays + (id to PlayStat((old?.count ?: 0) + 1, now)))
    }

    /** Moved files: the ★ and the plays go over to the new ids. */
    fun remap(ids: Map<Long, Long>): Stats {
        if (ids.isEmpty()) return this
        val p = HashMap<Long, PlayStat>()
        for ((k, v) in plays) {
            val n = ids[k] ?: k
            val old = p[n]
            p[n] = if (old == null) v else PlayStat(old.count + v.count, maxOf(old.last, v.last))
        }
        return Stats(favorites.map { ids[it] ?: it }.distinct(), p)
    }

    fun forget(id: Long): Stats = copy(plays = plays - id)

    fun clearHistory(): Stats = copy(plays = emptyMap())

    fun encode(): String = JSONObject()
        .put("favorites", JSONArray(favorites))
        .put("plays", JSONObject().apply { plays.forEach { (k, v) -> put(k.toString(), JSONArray().put(v.count).put(v.last)) } })
        .toString()

    companion object {
        fun decode(s: String?): Stats = try {
            val o = JSONObject(s ?: "{}")
            val f = o.optJSONArray("favorites") ?: JSONArray()
            val p = o.optJSONObject("plays") ?: JSONObject()
            Stats(
                (0 until f.length()).map { f.getLong(it) },
                p.keys().asSequence().mapNotNull { k ->
                    val a = p.optJSONArray(k) ?: return@mapNotNull null
                    k.toLongOrNull()?.let { it to PlayStat(a.optInt(0), a.optLong(1)) }
                }.toMap(),
            )
        } catch (e: Exception) {
            Stats()
        }
    }
}

/** The ids of the lists that are made from the stats, not kept (shown in the menu, not as tabs). */
const val FAVORITES = -10
const val RECENT = -11
const val MOST_PLAYED = -12
const val VIRTUAL_LIMIT = 200

fun isVirtual(id: Int) = id == FAVORITES || id == RECENT || id == MOST_PLAYED

/** The tracks of a virtual list, from every playlist (a track that is no longer in any is left out). */
fun virtualTracks(id: Int, stats: Stats, all: List<Track>): List<Track> {
    val byId = all.associateBy { it.id }
    val ids = when (id) {
        FAVORITES -> stats.favorites
        RECENT -> stats.plays.entries.sortedByDescending { it.value.last }.map { it.key }
        MOST_PLAYED -> stats.plays.entries.sortedWith(compareByDescending<Map.Entry<Long, PlayStat>> { it.value.count }
            .thenByDescending { it.value.last }).map { it.key }
        else -> emptyList()
    }
    return ids.mapNotNull { byId[it] }.take(VIRTUAL_LIMIT)
}

/** A play counts after half the track or 4 minutes (as Last.fm counts), and at least 10 seconds. */
fun countsAsPlayed(position: Double, duration: Double): Boolean {
    if (position < 10.0) return false
    if (duration <= 0) return position >= 30.0
    return position >= minOf(duration / 2, 240.0)
}

/**
 * The waveform of a part of a file: [peaks] cover the whole file ([fileDuration] s); a CUE track takes
 * [start]…[end] (end 0 — the end of the file) and gets [n] bars, 0…1.
 */
fun waveSlice(peaks: FloatArray, fileDuration: Double, start: Double, end: Double, n: Int): FloatArray {
    if (peaks.isEmpty() || n <= 0) return FloatArray(0)
    val total = peaks.size
    val d = if (fileDuration > 0) fileDuration else 1.0
    val a = ((start / d) * total).toInt().coerceIn(0, total - 1)
    val b = (if (end > 0) ((end / d) * total).toInt() else total).coerceIn(a + 1, total)
    val out = FloatArray(n)
    for (i in 0 until n) {
        val from = a + (b - a) * i / n
        val to = maxOf(from + 1, a + (b - a) * (i + 1) / n)
        var m = 0f
        for (j in from until minOf(to, total)) if (peaks[j] > m) m = peaks[j]
        out[i] = m
    }
    // loud masters: scale so the loudest bar fills the height
    val max = out.maxOrNull() ?: 0f
    if (max > 0f) for (i in out.indices) out[i] = out[i] / max
    return out
}

/** Peaks of PCM samples into [buckets] by time: [timeUs] of the buffer, [durationUs] of the file. */
fun bucketOf(timeUs: Long, durationUs: Long, buckets: Int): Int =
    if (durationUs <= 0) 0 else ((timeUs.toDouble() / durationUs) * buckets).toInt().coerceIn(0, buckets - 1)
