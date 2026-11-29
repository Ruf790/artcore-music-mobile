package com.ruf790.artcore.mobile.engine

import android.content.Context
import org.videolan.libvlc.LibVLC

/** One libVLC for the whole app, made on first use (the screens and the tests never touch the native code). */
object Vlc {
    @Volatile private var lib: LibVLC? = null

    fun get(ctx: Context): LibVLC = lib ?: synchronized(this) {
        lib ?: LibVLC(ctx.applicationContext, arrayListOf(
            "--no-video",
            "--no-sub-autodetect-file",
            "--audio-time-stretch",
            "--audio-resampler=soxr",
            "--file-caching=1500",
            "--no-stats",
            "-v",
        )).also { lib = it }
    }
}
