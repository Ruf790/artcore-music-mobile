package com.ruf790.artcore.mobile

import android.app.Application
import android.content.Context
import com.ruf790.artcore.mobile.engine.Engine
import com.ruf790.artcore.mobile.lib.CoverLoader
import com.ruf790.artcore.mobile.lib.Library
import com.ruf790.artcore.mobile.lib.Store
import com.ruf790.artcore.mobile.service.PlaybackService

class App : Application() {
    lateinit var store: Store
        private set
    lateinit var library: Library
        private set
    lateinit var covers: CoverLoader
        private set
    lateinit var engine: Engine
        private set

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        library = Library(this)
        covers = CoverLoader(this)
        engine = Engine(this, store, library)
        engine.onStarted = { PlaybackService.start(this) }
        engine.restore()
    }
}

val Context.app: App get() = applicationContext as App
