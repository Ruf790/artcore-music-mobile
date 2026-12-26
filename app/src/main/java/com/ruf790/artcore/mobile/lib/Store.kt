package com.ruf790.artcore.mobile.lib

import android.content.Context
import com.ruf790.artcore.mobile.logic.Bookmark
import com.ruf790.artcore.mobile.logic.Codec
import com.ruf790.artcore.mobile.logic.EqSettings

/** Small settings in SharedPreferences: theme, language, the player's modes, the equalizer, bookmarks, positions. */
class Store(context: Context) {
    private val sp = context.getSharedPreferences("mobile", Context.MODE_PRIVATE)

    private fun str(key: String, def: String) = sp.getString(key, def) ?: def
    private fun put(key: String, v: String) = sp.edit().putString(key, v).apply()
    private fun put(key: String, v: Boolean) = sp.edit().putBoolean(key, v).apply()

    /** "light" (default) | "dark". */
    var theme: String
        get() = str("theme", "light")
        set(v) = put("theme", v)

    /** "" — the phone's language, "ru", "en". */
    var language: String
        get() = str("language", "")
        set(v) = put("language", v)

    var coverColors: Boolean
        get() = sp.getBoolean("cover_colors", true)
        set(v) = put("cover_colors", v)

    /** Start where the music was left (the last track and its position) when the app is opened again. */
    var resume: Boolean
        get() = sp.getBoolean("resume", true)
        set(v) = put("resume", v)

    /** Pause when headphones are unplugged / Bluetooth disconnects. */
    var pauseOnUnplug: Boolean
        get() = sp.getBoolean("pause_unplug", true)
        set(v) = put("pause_unplug", v)

    /** ReplayGain: "off" | "track" | "album". */
    var replayGain: String
        get() = str("replay_gain", "off")
        set(v) = put("replay_gain", v)

    /** Both channels mixed into one (one earbud). */
    var mono: Boolean
        get() = sp.getBoolean("mono", false)
        set(v) = put("mono", v)

    /** A short fade on pause / resume / a new track. */
    var fades: Boolean
        get() = sp.getBoolean("fades", true)
        set(v) = put("fades", v)

    /** The seek bar as the track's waveform. */
    var waveform: Boolean
        get() = sp.getBoolean("waveform", true)
        set(v) = put("waveform", v)

    /** How a playlist is grouped ("Group by"), per playlist. */
    fun groupBy(id: Int): com.ruf790.artcore.mobile.logic.GroupBy = try {
        com.ruf790.artcore.mobile.logic.GroupBy.valueOf(str("group_$id", "ALBUM"))
    } catch (e: IllegalArgumentException) {
        com.ruf790.artcore.mobile.logic.GroupBy.ALBUM
    }

    fun setGroupBy(id: Int, g: com.ruf790.artcore.mobile.logic.GroupBy) = put("group_$id", g.name)

    /** Collapsed groups: "playlist id|group key". */
    var collapsed: Set<String>
        get() = sp.getStringSet("collapsed", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("collapsed", v).apply()

    /** AIMP's second line of a track: "FLAC :: 44 kHz :: 934 kbps :: Stereo :: 37,42 MB". */
    var techLine: Boolean
        get() = sp.getBoolean("tech_line", true)
        set(v) = put("tech_line", v)

    /** Crossfade between tracks, seconds (0 — off). */
    var crossfade: Int
        get() = sp.getInt("crossfade", 0)
        set(v) = sp.edit().putInt("crossfade", v).apply()

    var speed: Float
        get() = sp.getFloat("speed", 1f)
        set(v) = sp.edit().putFloat("speed", v).apply()

    var shuffle: Boolean
        get() = sp.getBoolean("shuffle", false)
        set(v) = put("shuffle", v)

    var repeat: String
        get() = str("repeat", "all")
        set(v) = put("repeat", v)

    var tab: Int
        get() = sp.getInt("tab", 0)
        set(v) = sp.edit().putInt("tab", v).apply()

    var askedNotifications: Boolean
        get() = sp.getBoolean("asked_notifications", false)
        set(v) = put("asked_notifications", v)

    /** The last track: playlist, id, seconds. */
    fun saveLast(playlist: Int, id: Long, pos: Double) {
        sp.edit().putInt("last_pl", playlist).putLong("last_id", id).putFloat("last_pos", pos.toFloat()).apply()
    }

    val lastPlaylist: Int get() = sp.getInt("last_pl", -2)
    val lastId: Long get() = sp.getLong("last_id", 0L)
    val lastPos: Double get() = sp.getFloat("last_pos", 0f).toDouble()

    var eq: EqSettings
        get() = EqSettings.decode(sp.getString("eq", null))
        set(v) = put("eq", v.encode())

    var bookmarks: List<Bookmark>
        get() = Codec.bookmarks(str("bookmarks", "[]"))
        set(v) = put("bookmarks", Codec.bookmarks(v))

    // ---- the backup file ---------------------------------------------------------------------------------------

    /** Every setting as it is kept (the backup takes only the ones it knows). */
    fun exportAll(): Map<String, Any> = sp.all.mapNotNull { (k, v) -> v?.let { k to it } }.toMap()

    /** The settings from a backup instead of the present ones. */
    fun importAll(values: Map<String, Any>) {
        val asked = askedNotifications
        val e = sp.edit().clear().putBoolean("asked_notifications", asked)
        for ((k, v) in values) {
            when (v) {
                is String -> e.putString(k, v)
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Long -> e.putLong(k, v)
                is Float -> e.putFloat(k, v)
                is Set<*> -> e.putStringSet(k, v.map { it.toString() }.toSet())
            }
        }
        e.apply()
    }

    /** Where long tracks were left (the 200 most recent). */
    var positions: Map<Long, Double>
        get() = Codec.positions(str("positions", "{}"))
        set(v) = put("positions", Codec.positions(if (v.size > 200) v.entries.toList().takeLast(200).associate { it.key to it.value } else v))
}
