package com.ruf790.artcore.mobile.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.ruf790.artcore.mobile.lib.Library
import com.ruf790.artcore.mobile.lib.Store
import com.ruf790.artcore.mobile.logic.Bookmark
import com.ruf790.artcore.mobile.logic.EQ_BANDS
import com.ruf790.artcore.mobile.logic.abLoops
import com.ruf790.artcore.mobile.logic.abTap as abNext
import com.ruf790.artcore.mobile.logic.countsAsPlayed
import com.ruf790.artcore.mobile.logic.crossfadeAllowed
import com.ruf790.artcore.mobile.logic.crossfadeStarts
import com.ruf790.artcore.mobile.logic.isPlaylistFile
import com.ruf790.artcore.mobile.logic.streamTrack
import com.ruf790.artcore.mobile.logic.waveSlice
import com.ruf790.artcore.mobile.logic.FADE_SHORT
import com.ruf790.artcore.mobile.logic.EqSettings
import com.ruf790.artcore.mobile.logic.PlayerState
import com.ruf790.artcore.mobile.logic.Queue
import com.ruf790.artcore.mobile.logic.Status
import com.ruf790.artcore.mobile.logic.Track
import com.ruf790.artcore.mobile.logic.formatLine
import com.ruf790.artcore.mobile.logic.nextRepeat
import com.ruf790.artcore.mobile.logic.prevRestarts
import com.ruf790.artcore.mobile.logic.remembersPosition
import com.ruf790.artcore.mobile.logic.sleepFade
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia

/**
 * The player: libVLC plays the file, this keeps the queue (the playlist the track was started from), shuffle /
 * repeat, "play next", the equalizer, the sleep timer, bookmarks, audio focus and where the music was left.
 * Everything runs on the main thread.
 */
/** The bars of the waveform seek bar. */
const val WAVE_BARS = 160

class Engine(private val ctx: Context, private val store: Store, private val library: Library) {

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlayerState(shuffle = store.shuffle, repeat = store.repeat, speed = store.speed))
    val state: StateFlow<PlayerState> = _state
    private val _eq = MutableStateFlow(store.eq)
    val eq: StateFlow<EqSettings> = _eq
    private val _bookmarks = MutableStateFlow(store.bookmarks)
    val bookmarks: StateFlow<List<Bookmark>> = _bookmarks

    /** The waveform of the playing track: (track id, bars 0…1); null — none (yet). */
    private val _wave = MutableStateFlow<Pair<Long, FloatArray>?>(null)
    val wave: StateFlow<Pair<Long, FloatArray>?> = _wave
    private val waveform = Waveform(ctx)
    private var waveJob: kotlinx.coroutines.Job? = null
    private var counted = false

    /** The bars of [t] from the file's peaks (built once per file, in the background). */
    private fun loadWave(t: Track) {
        waveJob?.cancel()
        if (_wave.value?.first != t.id) _wave.value = null
        if (!store.waveform || t.stream) {
            _wave.value = null
            return
        }
        waveJob = scope.launch {
            val fw = kotlinx.coroutines.withContext(Dispatchers.IO) { waveform.build(t.uri) } ?: return@launch
            if (_state.value.track?.id == t.id) {
                _wave.value = t.id to waveSlice(fw.peaks, fw.duration, t.start, t.end, WAVE_BARS)
            }
        }
    }

    fun waveSettingChanged() {
        _state.value.track?.let { loadWave(it) } ?: run { _wave.value = null }
    }

    /** Called when something starts playing (the app starts the playback service). */
    var onStarted: (() -> Unit)? = null

    private var mp: MediaPlayer? = null
    private var media: Media? = null
    private var pfd: ParcelFileDescriptor? = null

    private var tracks: List<Track> = emptyList()
    private var queue = Queue(0, false, 0)
    private var cur = -1                      // index in [tracks] of the playlist's current track
    private val upNext = ArrayDeque<Track>()  // the queue: "Play next" / "Add to queue", before the playlist goes on
    private val _queue = MutableStateFlow<List<Track>>(emptyList())
    /** The queue (what plays before the playlist goes on), for the "Queue" screen. */
    val upNextFlow: StateFlow<List<Track>> = _queue

    private fun queueChanged() {
        _queue.value = upNext.toList()
        refreshNext()
    }
    private var pendingStart = 0.0            // restored at startup: the position to start the paused track at
    private var loaded = false                // VLC has the current track
    private var duckedOrLost = false
    private var volumeFactor = 1f

    private var positions: MutableMap<Long, Double> = store.positions.toMutableMap()

    init {
        scope.launch { tick() }
    }

    // ---- what the screens call ------------------------------------------------------------------------------

    fun position(): Double {
        val p = mp
        if (!loaded || p == null) return pendingStart
        val off = _state.value.track?.start ?: 0.0
        return (p.getTime().coerceAtLeast(0L) / 1000.0 - off).coerceAtLeast(0.0)
    }

    /** Play [trackId] of a playlist; [startAt] null — from the start (or where a long track was left). */
    fun play(playlist: Int, trackId: Long, startAt: Double? = null) {
        val pl = library.playlist(playlist) ?: return
        val i = pl.tracks.indexOfFirst { it.id == trackId }
        if (i < 0) return
        startQueue(pl.tracks, i, playlist, startAt)
    }

    /** Files opened from another app: a queue of their own. */
    fun playTracks(list: List<Track>, index: Int) {
        if (list.isEmpty()) return
        startQueue(list, index.coerceIn(0, list.size - 1), -1, null)
    }

    private fun startQueue(list: List<Track>, index: Int, playlist: Int, startAt: Double?) {
        tracks = list
        queue = Queue(list.size, _state.value.shuffle, index)
        upNext.clear()
        _queue.value = emptyList()
        cur = index
        _state.value = _state.value.copy(playlist = playlist)
        load(list[index], startAt)
    }

    fun playPause() {
        val st = _state.value
        when {
            st.track == null -> {
                val pl = library.playlist(store.tab) ?: library.playlists.value.firstOrNull() ?: return
                if (pl.tracks.isNotEmpty()) play(pl.id, pl.tracks.first().id)
            }
            !loaded -> load(st.track!!, pendingStart)
            st.status == Status.PLAY -> pause()
            else -> resume()
        }
    }

    fun pause() {
        val p = mp ?: return
        if (_state.value.status != Status.PLAY) return
        endCrossfade()
        set(Status.PAUSE)
        savePosition()
        if (store.fades) {
            fade(0f, FADE_SHORT) {
                if (_state.value.status == Status.PAUSE) p.pause()
                fadeFactor = 1f
                applyVolume()
            }
        } else {
            p.pause()
        }
    }

    private fun resume() {
        val p = mp ?: return
        if (!requestFocus()) return
        if (store.fades) {
            fadeJob?.cancel()
            fadeFactor = 0f
            applyVolume()
        }
        p.play()
        set(Status.PLAY)
        if (store.fades) fade(1f, FADE_SHORT)
        onStarted?.invoke()
    }

    // ---- speed, fades, audio settings ----------------------------------------------------------------------

    /** 0.5…2.0, the pitch stays (VLC's time stretching). */
    fun setSpeed(v: Float) {
        val f = (Math.round(v.coerceIn(0.5f, 2f) * 20) / 20f)
        store.speed = f
        _state.value = _state.value.copy(speed = f)
        try { mp?.setRate(f) } catch (e: Throwable) { }
    }

    private var fadeFactor = 1f
    private var fadeJob: kotlinx.coroutines.Job? = null

    /** The volume to [target] in [ms], then [done]. */
    private fun fade(target: Float, ms: Long, done: () -> Unit = {}) {
        fadeJob?.cancel()
        val from = fadeFactor
        fadeJob = scope.launch {
            val steps = (ms / 20).coerceAtLeast(1)
            for (i in 1..steps) {
                fadeFactor = from + (target - from) * i / steps
                applyVolume()
                delay(20)
            }
            fadeFactor = target
            applyVolume()
            done()
        }
    }

    private var audioDirty = false

    /** ReplayGain or mono changed: a new libVLC; the track goes on from the same place. */
    fun audioSettingsChanged() {
        if (library.busy) {               // the scanner may be using libVLC: at the next track
            audioDirty = true
            return
        }
        rebuild()
    }

    private fun rebuild() {
        endCrossfade()
        audioDirty = false
        val st = _state.value
        val t = st.track
        val pos = position()
        val wasPlaying = st.status == Status.PLAY && loaded
        val wasLoaded = loaded
        try { mp?.stop() } catch (e: Throwable) { }
        try { mp?.release() } catch (e: Throwable) { }
        mp = null
        media?.release()
        media = null
        loaded = false
        Vlc.reset()
        if (t != null && wasLoaded) {
            if (wasPlaying) {
                load(t, pos)
            } else {
                pendingStart = pos
            }
        }
    }

    fun stop() {
        endCrossfade()
        recorder.stop()
        savePosition()
        mp?.stop()
        loaded = false
        pendingStart = 0.0
        set(Status.STOP)
        abandonFocus()
    }

    /**
     * The playlist the music came from was deleted or cleared: stop and forget the track (the mini player goes away,
     * nothing is restored from it at the next start).
     */
    fun dropPlaylist(playlist: Int) {
        val st = _state.value
        if (st.track == null || st.playlist != playlist) return
        stop()
        tracks = emptyList()
        queue = Queue(0, st.shuffle, 0)
        cur = -1
        upNext.clear()
        _queue.value = emptyList()
        pendingStart = 0.0
        _state.value = _state.value.copy(track = null, next = null, duration = 0.0, index = 0, count = 0, format = "", error = "")
        store.saveLast(-2, 0L, 0.0)
    }

    fun next() = advance(auto = false)

    /** ⏮: from the start of the track, or (in its first seconds, or [always]: a swipe) the track before. */
    fun prev(always: Boolean = false) {
        if (_state.value.track == null) return
        if (!always && prevRestarts(position())) {
            seek(0.0)
            return
        }
        val i = queue.prev(cur, _state.value.repeat) ?: return
        cur = i
        load(tracks[i], 0.0)
    }

    fun seek(sec: Double) {
        val p = mp
        if (!loaded || p == null) {
            pendingStart = sec.coerceAtLeast(0.0)
            emitTime()
            return
        }
        val off = _state.value.track?.start ?: 0.0
        p.setTime(((off + sec.coerceAtLeast(0.0)) * 1000).toLong())
        emitTime()
    }

    fun toggleShuffle() {
        val on = !_state.value.shuffle
        store.shuffle = on
        queue.setShuffle(on, cur.coerceAtLeast(0))
        _state.value = _state.value.copy(shuffle = on)
        refreshNext()
    }

    fun cycleRepeat() {
        val r = nextRepeat(_state.value.repeat)
        store.repeat = r
        _state.value = _state.value.copy(repeat = r)
        refreshNext()
    }

    /** "Insert after the playing one": these play next, in this order. */
    fun playNext(list: List<Track>) {
        list.asReversed().forEach { upNext.addFirst(it) }
        queueChanged()
        if (_state.value.track == null) advance(false)
    }

    fun playNext(t: Track) = playNext(listOf(t))

    /** "Add to the queue": at its end. */
    fun enqueue(list: List<Track>) {
        upNext.addAll(list)
        queueChanged()
        if (_state.value.track == null) advance(false)
    }

    fun removeFromQueue(index: Int) {
        if (index in upNext.indices) upNext.removeAt(index)
        queueChanged()
    }

    fun moveInQueue(from: Int, to: Int) {
        if (from !in upNext.indices || to !in upNext.indices) return
        upNext.add(to, upNext.removeAt(from))
        queueChanged()
    }

    fun clearQueue() {
        upNext.clear()
        queueChanged()
    }

    /** A track of the queue at once (the ones before it stay). */
    fun playFromQueue(index: Int) {
        if (index !in upNext.indices) return
        val t = upNext.removeAt(index)
        queueChanged()
        load(t, 0.0)
    }

    // ---- sleep timer ---------------------------------------------------------------------------------------

    fun sleepIn(minutes: Int) {
        _state.value = _state.value.copy(sleepAt = SystemClock.elapsedRealtime() + minutes * 60_000L, sleepEndOfTrack = false)
    }

    fun sleepAtEndOfTrack() {
        _state.value = _state.value.copy(sleepAt = 0, sleepEndOfTrack = true)
    }

    fun cancelSleep() {
        _state.value = _state.value.copy(sleepAt = 0, sleepEndOfTrack = false)
        volumeFactor = 1f
        applyVolume()
    }

    // ---- equalizer ------------------------------------------------------------------------------------------

    fun presetNames(): List<String> = try {
        (0 until MediaPlayer.Equalizer.getPresetCount()).map { MediaPlayer.Equalizer.getPresetName(it) }
    } catch (e: Throwable) {
        emptyList()
    }

    /** The values of preset [i] (VLC's own presets: Flat, Classical, Club, Dance, Full bass, … Techno). */
    fun preset(i: Int): EqSettings = try {
        val e = MediaPlayer.Equalizer.createFromPreset(i)
        EqSettings(true, i, e.getPreAmp(), (0 until EQ_BANDS).map { e.getAmp(it) })
    } catch (e: Throwable) {
        EqSettings(true, i)
    }

    fun setEq(s: EqSettings) {
        _eq.value = s
        store.eq = s
        applyEq()
    }

    private fun applyEq() {
        val p = mp ?: return
        val s = _eq.value
        try {
            if (!s.enabled) {
                p.setEqualizer(null)
            } else {
                val e = MediaPlayer.Equalizer.create()
                e.setPreAmp(s.preamp)
                s.bands.forEachIndexed { i, v -> e.setAmp(i, v) }
                p.setEqualizer(e)
            }
        } catch (e: Throwable) {
            // an old libVLC without the band: ignored
        }
    }

    // ---- bookmarks ------------------------------------------------------------------------------------------

    /** A mark in [t] (what played when 🔖 was tapped) at [pos]. */
    fun addBookmark(t: Track, pos: Double, name: String) {
        val b = Bookmark(t.id, t.uri, t.title, t.artist, pos, System.currentTimeMillis(), name.trim())
        _bookmarks.value = listOf(b) + _bookmarks.value
        store.bookmarks = _bookmarks.value
    }

    fun renameBookmark(b: Bookmark, name: String) {
        _bookmarks.value = _bookmarks.value.map { if (it == b) it.copy(name = name.trim()) else it }
        store.bookmarks = _bookmarks.value
    }

    fun deleteBookmark(b: Bookmark) {
        _bookmarks.value = _bookmarks.value - b
        store.bookmarks = _bookmarks.value
    }

    fun playBookmark(b: Bookmark) {
        val pl = library.playlists.value.firstOrNull { p -> p.tracks.any { it.id == b.trackId } }
        if (pl != null) {
            play(pl.id, b.trackId, b.pos)
        } else {
            val t = Track(b.trackId, b.uri, b.title, b.artist)
            startQueue(listOf(t), 0, -1, b.pos)
        }
    }

    // ---- startup --------------------------------------------------------------------------------------------

    /** The last track, paused at its position (VLC is not loaded until ⏯). */
    fun restore() {
        if (!store.resume || _state.value.track != null) return
        val pl = library.playlist(store.lastPlaylist) ?: return
        val i = pl.tracks.indexOfFirst { it.id == store.lastId }
        if (i < 0) return
        tracks = pl.tracks
        queue = Queue(tracks.size, _state.value.shuffle, i)
        cur = i
        pendingStart = store.lastPos
        val t = tracks[i]
        _state.value = _state.value.copy(status = Status.PAUSE, playlist = pl.id, track = t, duration = t.duration,
            index = i + 1, count = tracks.size, format = formatLine(t.ext, t.size, t.duration, 0, 0))
        refreshNext()
        loadWave(t)
    }

    /** The settings, the playlists and the bookmarks came from a backup: start anew from them, paused. */
    fun reload() {
        tracks = emptyList()
        queue = Queue(0, store.shuffle, 0)
        cur = -1
        upNext.clear()
        _queue.value = emptyList()
        pendingStart = 0.0
        waveJob?.cancel()
        _wave.value = null
        positions = store.positions.toMutableMap()
        _bookmarks.value = store.bookmarks
        _eq.value = store.eq
        _state.value = PlayerState(shuffle = store.shuffle, repeat = store.repeat, speed = store.speed)
        audioSettingsChanged()
        restore()
    }

    /** Files found in a new place (old track id → the track): the queue, the bookmarks and the positions follow. */
    fun moved(m: Map<Long, Track>) {
        tracks = tracks.map { m[it.id] ?: it }
        if (upNext.any { it.id in m }) {
            val q = upNext.map { m[it.id] ?: it }
            upNext.clear()
            upNext.addAll(q)
            _queue.value = q
        }
        _bookmarks.value = _bookmarks.value.map { b -> m[b.trackId]?.let { b.copy(trackId = it.id, uri = it.uri) } ?: b }
        store.bookmarks = _bookmarks.value
        positions = positions.entries.associateTo(LinkedHashMap()) { (k, v) -> (m[k]?.id ?: k) to v }
        store.positions = positions
        val t = _state.value.track
        if (t != null && !loaded) m[t.id]?.let { n ->
            _state.value = _state.value.copy(track = n)
            store.saveLast(_state.value.playlist, n.id, pendingStart)
            loadWave(n)
        }
        refreshNext()
    }

    // ---- inside ---------------------------------------------------------------------------------------------

    private fun player(): MediaPlayer = mp ?: MediaPlayer(Vlc.get(ctx)).also { p ->
        mp = p
        p.setEventListener(object : MediaPlayer.EventListener {
            // the player that fades out in a crossfade is not the current one: its end is not the track's end
            override fun onEvent(event: MediaPlayer.Event) {
                if (p === mp) onVlc(event)
            }
        })
    }

    // ---- crossfade: the next track starts on a second player while this one fades out -------------------------

    private var crossing = false              // load() is starting the next track of a crossfade
    private var crossMs = 0L
    private var xfOld: MediaPlayer? = null
    private var xfOldMedia: Media? = null
    private var xfOldPfd: ParcelFileDescriptor? = null
    private var xfJob: kotlinx.coroutines.Job? = null

    /** The fading player goes at once (a pause, a stop, another track by hand). */
    private fun endCrossfade() {
        xfJob?.cancel()
        xfJob = null
        val p = xfOld ?: return
        xfOld = null
        try { p.stop() } catch (e: Throwable) { }
        try { p.release() } catch (e: Throwable) { }
        xfOldMedia?.release()
        xfOldMedia = null
        try { xfOldPfd?.close() } catch (e: Exception) { }
        xfOldPfd = null
    }

    private fun startCrossfade(seconds: Int) {
        endCrossfade()
        remember(0.0)
        val old = mp ?: return
        // this player keeps playing the end of the track; the next one gets a player of its own
        xfOld = old
        xfOldMedia = media
        xfOldPfd = pfd
        mp = null
        media = null
        pfd = null
        crossMs = seconds * 1000L
        crossing = true
        try {
            advance(auto = true)
        } finally {
            crossing = false
        }
        val start = (100 * volumeFactor).toInt()
        xfJob = scope.launch {
            val steps = (crossMs / 50).coerceAtLeast(1)
            for (i in 1..steps) {
                try { old.setVolume((start * (1f - i.toFloat() / steps)).toInt().coerceIn(0, 100)) } catch (e: Throwable) { }
                delay(50)
            }
            endCrossfade()
        }
    }

    // ---- A-B repeat -------------------------------------------------------------------------------------------

    /** The A-B button: A here → B here → off. */
    fun abTap() {
        val st = _state.value
        val t = st.track ?: return
        if (t.stream) return
        val (a, b) = abNext(st.abA, st.abB, position())
        _state.value = st.copy(abA = a, abB = b)
    }

    // ---- recording the radio ----------------------------------------------------------------------------------

    val recorder = Recorder(ctx)

    fun recordStart(perTrack: Boolean) {
        val t = _state.value.track ?: return
        if (t.stream) recorder.start(t, perTrack)
    }

    fun recordStop() = recorder.stop()

    private fun load(given: Track, startAt: Double?) {
        // a .pls / .m3u added as a file in 1.3.0: play its first station instead of the text file
        val t = if (!given.stream && (isPlaylistFile(given.fileName) || given.ext in setOf("pls", "m3u", "m3u8"))) {
            library.stationsOf(Uri.parse(given.uri)).firstOrNull()
                ?.let { (url, title) -> streamTrack(url, title.ifEmpty { given.title }).copy(id = given.id) }
                ?: given
        } else given
        if (!requestFocus()) return
        if (!crossing) {
            endCrossfade()
            savePosition()
        }
        // recording another station than this one: it stops
        recorder.state.value?.let { if (it.uri != t.uri) recorder.stop() }
        if (audioDirty && !library.busy) {
            audioDirty = false
            try { mp?.release() } catch (e: Throwable) { }
            mp = null
            media?.release()
            media = null
            Vlc.reset()
        }
        val p = player()
        val m = if (t.stream) {
            // internet radio / a stream: by its address, a bigger buffer
            Media(Vlc.get(ctx), Uri.parse(t.uri)).also {
                it.addOption(":network-caching=3000")
            }
        } else try {
            val fd = ctx.contentResolver.openFileDescriptor(Uri.parse(t.uri), "r")
                ?: throw IllegalStateException("no file")
            val old = pfd
            pfd = fd
            val nm = Media(Vlc.get(ctx), fd.fileDescriptor)
            // a track of a CUE sheet: only its part of the file
            if (t.start > 0) nm.addOption(":start-time=" + String.format(java.util.Locale.ROOT, "%.3f", t.start))
            if (t.end > 0) nm.addOption(":stop-time=" + String.format(java.util.Locale.ROOT, "%.3f", t.end))
            main.postDelayed({ try { old?.close() } catch (e: Exception) { } }, 2000)
            nm
        } catch (e: Exception) {
            onError(t)
            return
        }
        p.setMedia(m)
        media?.release()
        media = m
        applyEq()
        val inMs = if (crossing) crossMs else if (store.fades) FADE_SHORT else 0L
        if (inMs > 0) {
            fadeJob?.cancel()
            fadeFactor = 0f
        }
        applyVolume()
        p.play()
        try { p.setRate(store.speed) } catch (e: Throwable) { }
        if (inMs > 0) fade(1f, inMs)
        loaded = true
        val start = startAt ?: if (remembersPosition(t.duration)) positions[t.id] ?: 0.0 else 0.0
        pendingStart = 0.0
        if (start > 1.0) main.postDelayed({
            if (_state.value.track?.id == t.id) p.setTime(((t.start + start) * 1000).toLong())
        }, 250)
        val idx = tracks.indexOfFirst { it.id == t.id }
        _state.value = _state.value.copy(status = Status.PLAY, track = t, duration = t.duration,
            index = if (idx >= 0) idx + 1 else 0, count = tracks.size, error = "", onAir = "", abA = -1.0, abB = -1.0,
            format = formatLine(t.ext, t.size, t.duration, 0, 0))
        refreshNext()
        applyVolume()
        counted = false
        loadWave(t)
        store.saveLast(_state.value.playlist, t.id, start)
        onStarted?.invoke()
    }

    private fun onError(t: Track) {
        _state.value = _state.value.copy(error = t.title)
        // a file that is gone: the next one, unless every one fails (the end of the queue stops it)
        main.postDelayed({ if (_state.value.track?.id == t.id || _state.value.track == null) advance(auto = true, skipping = true) }, 600)
    }

    private var skipped = 0

    private fun advance(auto: Boolean, skipping: Boolean = false) {
        if (skipping) skipped++ else skipped = 0
        if (skipped > 20) {
            stop()
            return
        }
        if (upNext.isNotEmpty()) {
            val t = upNext.removeFirst()
            queueChanged()
            load(t, 0.0)
            return
        }
        if (tracks.isEmpty()) return
        val i = queue.next(cur.coerceAtLeast(0), _state.value.repeat, auto)
        if (i == null) {
            stop()
            if (cur in tracks.indices) {
                _state.value = _state.value.copy(track = tracks[cur])
            }
            return
        }
        cur = i
        load(tracks[i], 0.0)
    }

    private fun onVlc(e: MediaPlayer.Event) {
        when (e.type) {
            MediaPlayer.Event.EndReached -> main.post {
                remember(0.0)
                if (_state.value.sleepEndOfTrack) {
                    cancelSleep()
                    stop()
                } else {
                    advance(auto = true)
                }
            }
            MediaPlayer.Event.EncounteredError -> main.post { _state.value.track?.let { onError(it) } }
            MediaPlayer.Event.LengthChanged -> {
                val t = _state.value.track
                if (t != null && t.end > 0) return              // a CUE track: its length is known
                val d = e.getLengthChanged() / 1000.0 - (t?.start ?: 0.0)
                if (d > 0 && kotlin.math.abs(d - _state.value.duration) > 0.5) _state.value = _state.value.copy(duration = d)
            }
            MediaPlayer.Event.Playing -> {
                skipped = 0
                readFormat()
            }
            else -> {}
        }
    }

    /** A station's "now playing" (ICY StreamTitle) as VLC hands it over. */
    private fun readOnAir() {
        val m = media ?: return
        val now = try { m.getMeta(IMedia.Meta.NowPlaying, true)?.trim().orEmpty() } catch (e: Throwable) { "" }
        if (now != _state.value.onAir) _state.value = _state.value.copy(onAir = now)
    }

    /** The sample rate and the channels VLC found ("FLAC · 96 kHz · 5.1"). */
    private fun readFormat() {
        val m = media ?: return
        val t = _state.value.track ?: return
        try {
            for (i in 0 until m.getTrackCount()) {
                val tr = m.getTrack(i)
                if (tr is IMedia.AudioTrack) {
                    _state.value = _state.value.copy(format = formatLine(t.ext, t.size, _state.value.duration, tr.rate, tr.channels))
                    return
                }
            }
        } catch (e: Throwable) {
        }
    }

    private fun set(s: Status) {
        _state.value = _state.value.copy(status = s)
    }

    private fun refreshNext() {
        val st = _state.value
        val n = upNext.firstOrNull() ?: queue.peek(cur, st.repeat)?.let { tracks.getOrNull(it) }
        _state.value = st.copy(next = n)
    }

    private fun emitTime() {
        // the position is polled by the screens; the lock screen needs a new state
        savePosition()
        _state.value = _state.value.copy(seeked = SystemClock.elapsedRealtime())
    }

    private fun remember(pos: Double) {
        val t = _state.value.track ?: return
        if (!remembersPosition(_state.value.duration.coerceAtLeast(t.duration))) return
        if (pos < 5.0) positions.remove(t.id) else {
            positions.remove(t.id)
            positions[t.id] = pos                // re-inserted: the newest last
        }
        store.positions = positions
    }

    private fun savePosition() {
        val t = _state.value.track ?: return
        val pos = position()
        store.saveLast(_state.value.playlist, t.id, pos)
        remember(pos)
    }

    /** Twice a second: the sleep timer and its fade; every 10 s the position is saved. */
    private suspend fun tick() {
        var n = 0
        while (true) {
            // idle: wait for playing or a sleep timer instead of waking up twice a second
            if (_state.value.status != Status.PLAY && _state.value.sleepAt <= 0) {
                _state.first { it.status == Status.PLAY || it.sleepAt > 0 }
            }
            val ab = _state.value.abA >= 0 && _state.value.abB > 0
            delay(if (ab) 100 else 500)
            val st = _state.value
            if (st.status == Status.PLAY && loaded) {
                val pos = position()
                if (abLoops(st.abA, st.abB, pos)) {
                    seek(st.abA)
                } else if (!ab && xfOld == null && !st.sleepEndOfTrack && st.track != null) {
                    val sec = store.crossfade
                    if (sec > 0 && crossfadeStarts(pos, st.duration, sec)) {
                        val nx = upNext.firstOrNull() ?: queue.peek(cur, st.repeat)?.let { tracks.getOrNull(it) }
                        if (crossfadeAllowed(st.track, nx, sec, st.repeat, st.duration)) startCrossfade(sec)
                    }
                }
            }
            if (st.sleepAt > 0) {
                val left = st.sleepAt - SystemClock.elapsedRealtime()
                if (left <= 0) {
                    pause()
                    cancelSleep()
                } else {
                    val f = sleepFade(left)
                    if (f != volumeFactor) {
                        volumeFactor = f
                        applyVolume()
                    }
                }
            }
            if (st.status == Status.PLAY && ++n % 20 == 0) savePosition()
            val t = st.track
            if (t != null && t.stream && loaded && n % 6 == 0) readOnAir()
            if (st.status == Status.PLAY && t != null && !counted && countsAsPlayed(position(), st.duration)) {
                counted = true
                library.played(t.id)
            }
        }
    }

    private fun applyVolume() {
        try {
            mp?.setVolume((100 * volumeFactor * fadeFactor).toInt().coerceIn(0, 100))
        } catch (e: Throwable) {
        }
    }

    // ---- audio focus, headphones unplugged -------------------------------------------------------------------

    private val am = ctx.getSystemService(AudioManager::class.java)
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                duckedOrLost = false
                pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (_state.value.status == Status.PLAY) {
                    duckedOrLost = true
                    pause()
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (duckedOrLost && _state.value.status == Status.PAUSE) resume()
                duckedOrLost = false
            }
        }
    }
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
        .setOnAudioFocusChangeListener(focusListener, main)
        .build()
    private var hasFocus = false

    private fun requestFocus(): Boolean {
        if (hasFocus) return true
        hasFocus = am.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (hasFocus) registerNoisy()
        return hasFocus
    }

    private fun abandonFocus() {
        if (!hasFocus) return
        am.abandonAudioFocusRequest(focusRequest)
        hasFocus = false
        unregisterNoisy()
    }

    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && store.pauseOnUnplug) pause()
        }
    }
    private var noisyOn = false

    private fun registerNoisy() {
        if (noisyOn) return
        ContextCompat.registerReceiver(ctx, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        noisyOn = true
    }

    private fun unregisterNoisy() {
        if (!noisyOn) return
        try { ctx.unregisterReceiver(noisy) } catch (e: Exception) { }
        noisyOn = false
    }

    /** Exit from the menu: everything off. */
    fun shutdown() {
        stop()
        cancelSleep()
    }
}
