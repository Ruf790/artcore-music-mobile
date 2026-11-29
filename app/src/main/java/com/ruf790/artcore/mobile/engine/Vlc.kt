package com.ruf790.artcore.mobile.engine

import android.content.Context
import com.ruf790.artcore.mobile.lib.Store
import org.videolan.libvlc.LibVLC

/**
 * One libVLC for the whole app, made on first use (the screens and the tests never touch the native code).
 * ReplayGain and mono are libVLC options: changing them makes a new one ([reset]).
 */
object Vlc {
    @Volatile private var lib: LibVLC? = null

    fun options(store: Store): ArrayList<String> = arrayListOf(
        "--no-video",
        "--no-sub-autodetect-file",
        "--audio-time-stretch",            // the speed changes, the pitch stays
        "--audio-resampler=soxr",
        "--file-caching=1500",
        "--no-stats",
        "--audio-replay-gain-mode=" + when (store.replayGain) {
            "track" -> "track"
            "album" -> "album"
            else -> "none"
        },
        "--audio-replay-gain-preamp=0",
        "--stereo-mode=" + if (store.mono) "7" else "0",
        "-v",
    )

    fun get(ctx: Context): LibVLC = lib ?: synchronized(this) {
        lib ?: LibVLC(ctx.applicationContext, options(Store(ctx.applicationContext))).also { lib = it }
    }

    /** The next [get] makes a new libVLC with the current settings (the old one is released). */
    fun reset() {
        synchronized(this) {
            val old = lib
            lib = null
            try { old?.release() } catch (e: Throwable) { }
        }
    }
}
