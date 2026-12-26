package com.ruf790.artcore.mobile.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import com.ruf790.artcore.mobile.R
import com.ruf790.artcore.mobile.app
import com.ruf790.artcore.mobile.logic.PlayerState
import com.ruf790.artcore.mobile.logic.Status
import com.ruf790.artcore.mobile.logic.Track
import com.ruf790.artcore.mobile.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Plays with the screen off: the media notification and the lock-screen / headset / Bluetooth / car controls
 * with ⏮ ⏯ ⏹ ⏭, the cover and the seek bar. Foreground while playing; paused — the notification stays and can be
 * swiped away; stopped — the service ends.
 */
class PlaybackService : Service() {

    companion object {
        private const val CHANNEL = "playback"
        private const val NOTE_ID = 1
        const val ACTION_PREV = "com.ruf790.artcore.mobile.PREV"
        const val ACTION_TOGGLE = "com.ruf790.artcore.mobile.TOGGLE"
        const val ACTION_STOP = "com.ruf790.artcore.mobile.STOP"
        const val ACTION_NEXT = "com.ruf790.artcore.mobile.NEXT"

        @Volatile var running = false
            private set

        fun start(ctx: Context) {
            if (running) return
            try {
                ctx.startForegroundService(Intent(ctx, PlaybackService::class.java))
            } catch (e: Exception) {
                // not allowed from the background on this Android: the music still plays while the app is open
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var session: MediaSession
    private var foreground = false
    private var lastStart = 0                 // the id of the last start that came to onStartCommand
    private var shownKey = ""
    private var art: Bitmap? = null
    private var artKey = ""
    /** Radio over Wi-Fi with the screen off: Wi-Fi must not doze (only while a stream plays). */
    private var wifi: android.net.wifi.WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.channel_playback),
            NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val e = app.engine
        session = MediaSession(this, "ArtCoreMusicMobile").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { if (e.state.value.status != Status.PLAY) e.playPause() }
                override fun onPause() = e.pause()
                override fun onSkipToNext() = e.next()
                override fun onSkipToPrevious() = e.prev()
                override fun onStop() = e.stop()
                override fun onSeekTo(pos: Long) = e.seek(pos / 1000.0)
                override fun onCustomAction(action: String, extras: Bundle?) {
                    if (action == ACTION_STOP) e.stop()
                }
            })
            setSessionActivity(openApp())
            isActive = true
        }
        wifi = try {
            @Suppress("DEPRECATION")
            (applicationContext.getSystemService(android.content.Context.WIFI_SERVICE) as android.net.wifi.WifiManager)
                .createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "ArtCoreMusic:radio")
                .apply { setReferenceCounted(false) }
        } catch (e: Exception) {
            null
        }
        // foreground at once: Android requires it soon after startForegroundService
        goForeground(build(e.state.value))
        scope.launch {
            combine(e.state, app.covers.version) { st, _ -> st }.collect { st -> update(st) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        running = true
        val e = app.engine
        // a widget's button starts it as a foreground service: Android wants startForeground after every such start
        if (intent?.action != null) goForeground(build(e.state.value, art))
        when (intent?.action) {
            ACTION_PREV -> e.prev()
            ACTION_TOGGLE -> e.playPause()
            ACTION_STOP -> e.stop()
            ACTION_NEXT -> e.next()
        }
        settle(e.state.value)
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // swiped away from the recent apps while paused: nothing left to keep
        if (app.engine.state.value.status != Status.PLAY) {
            app.engine.stop()
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        releaseWifi()
        session.isActive = false
        session.release()
        super.onDestroy()
    }

    /** Nothing plays: no longer in the foreground; stopped or no track — the service ends. */
    private fun settle(st: PlayerState) {
        if (st.track == null || st.status == Status.STOP) {
            releaseWifi()
            if (foreground) stopForeground(STOP_FOREGROUND_REMOVE)
            foreground = false
            getSystemService(NotificationManager::class.java).cancel(NOTE_ID)
            // only if no newer start (a button of a widget) is on its way
            if (lastStart != 0 && stopSelfResult(lastStart)) running = false
            return
        }
        if (st.status != Status.PLAY && foreground) {
            stopForeground(STOP_FOREGROUND_DETACH)
            foreground = false
        }
    }

    private fun releaseWifi() {
        try { if (wifi?.isHeld == true) wifi?.release() } catch (e: Exception) { }
    }

    private fun goForeground(n: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTE_ID, n)
            }
            foreground = true
        } catch (e: Exception) {
            // Android 12+ may refuse from the background (a Bluetooth button while paused long ago)
            getSystemService(NotificationManager::class.java).notify(NOTE_ID, n)
        }
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun action(name: String, icon: Int, label: Int): Notification.Action {
        val pi = PendingIntent.getService(this, name.hashCode(), Intent(this, PlaybackService::class.java).setAction(name),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Action.Builder(Icon.createWithResource(this, icon), getString(label), pi).build()
    }

    private suspend fun cover(t: Track): Bitmap? {
        val k = app.covers.key(t)
        if (k == artKey) return art
        val b = withContext(Dispatchers.IO) { app.covers.load(t, 512) }
        art = b
        artKey = k
        return b
    }

    private suspend fun update(st: PlayerState) {
        val t = st.track
        if (t == null || st.status == Status.STOP) {
            settle(st)
            return
        }
        val img = cover(t)
        val playing = st.status == Status.PLAY
        val title = if (t.stream && st.onAir.isNotEmpty()) st.onAir else t.title
        val artist = if (t.stream) t.title else t.artist
        session.setMetadata(MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, t.album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, (st.duration * 1000).toLong())
            .apply { if (img != null) putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, img) }
            .build())
        session.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_STOP or
                (if (t.stream) 0L else PlaybackState.ACTION_SEEK_TO))
            .addCustomAction(PlaybackState.CustomAction.Builder(ACTION_STOP, getString(R.string.stop), R.drawable.ic_stop).build())
            .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                (app.engine.position() * 1000).toLong(), if (playing) 1f else 0f, SystemClock.elapsedRealtime())
            .build())
        if (playing && t.stream) {
            try { if (wifi?.isHeld == false) wifi?.acquire() } catch (e: Exception) { }
        } else {
            releaseWifi()
        }
        val key = "${t.id}|${st.status}|${img != null}|${st.duration.toLong()}|${st.onAir}"
        if (key == shownKey) return
        shownKey = key
        val n = build(st, img)
        if (playing && !foreground) {
            goForeground(n)
        } else {
            settle(st)
            getSystemService(NotificationManager::class.java).notify(NOTE_ID, n)
        }
    }

    private fun build(st: PlayerState, img: Bitmap? = null): Notification {
        val t = st.track
        val playing = st.status == Status.PLAY
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_note)
            .setContentTitle(if (t != null && t.stream && st.onAir.isNotEmpty()) st.onAir else t?.title ?: getString(R.string.app_name))
            .setContentText(if (t != null && t.stream) t.title else t?.artist ?: "")
            .setSubText(t?.album ?: "")
            .setLargeIcon(img)
            .setContentIntent(openApp())
            .setDeleteIntent(PendingIntent.getService(this, 99, Intent(this, PlaybackService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(playing)
            .setColor(0xFFD7263D.toInt())
            .addAction(action(ACTION_PREV, R.drawable.ic_prev, R.string.prev))
            .addAction(action(ACTION_TOGGLE, if (playing) R.drawable.ic_pause else R.drawable.ic_play,
                if (playing) R.string.pause else R.string.play))
            .addAction(action(ACTION_STOP, R.drawable.ic_stop, R.string.stop))
            .addAction(action(ACTION_NEXT, R.drawable.ic_next, R.string.next))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 3))
            .build()
    }
}
