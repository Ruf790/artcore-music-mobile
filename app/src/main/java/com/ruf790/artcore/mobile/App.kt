package com.ruf790.artcore.mobile

import android.app.Application
import android.content.Context
import com.ruf790.artcore.mobile.engine.Engine
import com.ruf790.artcore.mobile.lib.CoverLoader
import com.ruf790.artcore.mobile.lib.Library
import com.ruf790.artcore.mobile.lib.Store
import com.ruf790.artcore.mobile.logic.Backup
import com.ruf790.artcore.mobile.service.PlaybackService
import com.ruf790.artcore.mobile.widget.Widgets

class App : Application() {
    lateinit var store: Store
        private set
    lateinit var library: Library
        private set
    lateinit var covers: CoverLoader
        private set
    lateinit var engine: Engine
        private set

    lateinit var widgets: Widgets
        private set

    /** A backup was just restored: the new screen says so and asks for the folders. */
    var restored: Backup? = null

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        library = Library(this)
        covers = CoverLoader(this)
        engine = Engine(this, store, library)
        engine.onStarted = { PlaybackService.start(this) }
        library.onMoved = { engine.moved(it) }
        engine.restore()
        widgets = Widgets(this)
        widgets.follow()
    }

    /** Everything as it is now, for the backup file. */
    fun backup(): Backup = Backup(library.playlists.value, library.stats.value, store.exportAll(), System.currentTimeMillis(),
        BuildConfig.VERSION_NAME)

    /** Everything from the backup instead of what is here. False — a folder is being read now. */
    fun restore(b: Backup): Boolean {
        if (library.busy || library.scan.value != null) return false
        engine.stop()
        store.importAll(b.settings)
        library.restore(b)
        engine.reload()
        covers.retry()
        restored = b
        return true
    }
}

val Context.app: App get() = applicationContext as App
