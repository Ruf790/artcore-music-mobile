package com.ruf790.artcore.mobile

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.geometry.Offset
import androidx.activity.ComponentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ruf790.artcore.mobile.logic.BackupCodec
import com.ruf790.artcore.mobile.logic.Bookmark
import com.ruf790.artcore.mobile.logic.PlayerState
import com.ruf790.artcore.mobile.logic.Playlist
import com.ruf790.artcore.mobile.logic.Stats
import com.ruf790.artcore.mobile.logic.Status
import com.ruf790.artcore.mobile.logic.Track
import com.ruf790.artcore.mobile.service.PlaybackService
import com.ruf790.artcore.mobile.ui.Actions
import com.ruf790.artcore.mobile.ui.ArtTheme
import com.ruf790.artcore.mobile.ui.Covers
import com.ruf790.artcore.mobile.ui.NowPlayingScreen
import com.ruf790.artcore.mobile.ui.UiModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The gestures of "Now playing", and a backup restored into the real app objects. */
@RunWith(AndroidJUnit4::class)
class BehaviourTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val a = Track(1, "content://t/1", "First song", "A", duration = 300.0)
    private val b = Track(2, "content://t/2", "Second song", "B", duration = 300.0)

    @Test fun gestures() {
        val log = mutableListOf<String>()
        val acts = object : Actions {
            override fun next() { log += "next" }
            override fun prevTrack() { log += "prev" }
            override fun seek(sec: Double) { log += "seek ${sec.toInt()}" }
        }
        rule.setContent {
            ArtTheme(false) {
                NowPlayingScreen(UiModel(listOf(Playlist(0, "P", listOf(a, b))),
                    PlayerState(Status.PLAY, 0, a, 300.0, index = 1, count = 2, next = b)), Covers { _, _ -> null }, { 100.0 }, acts,
                    onMenu = { log += "close" }, onEq = {}, onSleep = {})
            }
        }
        val cover = rule.onNodeWithText("AM")
        cover.assertIsDisplayed()
        cover.performTouchInput { swipeLeft(startX = right, endX = left - 300f) }
        rule.waitForIdle()
        cover.performTouchInput { swipeRight(startX = left, endX = right + 300f) }
        rule.waitForIdle()
        cover.performTouchInput { doubleClick(Offset(right + 60f, centerY)) }
        rule.waitForIdle()
        cover.performTouchInput { doubleClick(Offset(left - 60f, centerY)) }
        rule.waitForIdle()
        cover.performTouchInput { swipeDown(startY = top, endY = bottom + 500f) }
        rule.waitForIdle()
        assertEquals(listOf("next", "prev", "seek 110", "seek 90", "close"), log)
    }

    /** Two minutes of a quiet tone. */
    private fun wav(name: String): Track {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val rate = 8000
        val n = rate * 120
        val f = java.io.File(ctx.filesDir, name)
        val b = java.nio.ByteBuffer.allocate(44 + n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(n * 2)
        for (i in 0 until n) b.putShort((Math.sin(i * 0.3) * 2000).toInt().toShort())
        f.writeBytes(b.array())
        val uri = android.net.Uri.fromFile(f).toString()
        return Track(com.ruf790.artcore.mobile.logic.trackId(uri), uri, name, "Test", duration = 120.0, ext = "wav", size = f.length())
    }

    /** What the buttons of the widgets do: foreground starts of the service, also when nothing runs yet. */
    @Test fun widgetButtons() {
        val ins = InstrumentationRegistry.getInstrumentation()
        val app = ins.targetContext.app
        val e = app.engine
        val before = app.backup()
        val one = wav("one.wav")
        val two = wav("two.wav")
        fun press(action: String) = app.startForegroundService(
            android.content.Intent(app, PlaybackService::class.java).setAction(action))
        fun until(what: String, ok: () -> Boolean) {
            for (i in 0 until 100) {
                var r = false
                ins.runOnMainSync { r = ok() }
                if (r) return
                Thread.sleep(100)
            }
            throw AssertionError("$what: ${e.state.value}, service ${PlaybackService.running}")
        }
        try {
            ins.runOnMainSync {
                app.library.restore(before.copy(playlists = listOf(Playlist(0, "W", listOf(one, two))), stats = Stats()))
                app.store.tab = 0
                app.store.saveLast(0, one.id, 30.0)
                e.stop()
                e.reload()
            }
            assertEquals(Status.PAUSE, e.state.value.status)              // as after the phone was off
            press(PlaybackService.ACTION_TOGGLE)
            until("plays from where it was") { e.state.value.status == Status.PLAY && PlaybackService.running && e.position() > 29.0 }
            press(PlaybackService.ACTION_NEXT)
            until("next") { e.state.value.track?.id == two.id && e.state.value.status == Status.PLAY && e.position() > 0.5 }
            ins.runOnMainSync { e.seek(50.0) }
            until("seek") { e.position() > 49.0 }
            press(PlaybackService.ACTION_TOGGLE)
            until("pause") { e.state.value.status == Status.PAUSE }
            press(PlaybackService.ACTION_PREV)           // paused, past 3 s: the start of the same track, still paused
            Thread.sleep(6000)           // Android ends an app that did not call startForeground by now
            press(PlaybackService.ACTION_TOGGLE)
            until("plays again") { e.state.value.status == Status.PLAY }
            press(PlaybackService.ACTION_STOP)
            until("stopped, the service ended") { e.state.value.status == Status.STOP && !PlaybackService.running }
            press(PlaybackService.ACTION_TOGGLE)
            until("plays after a stop") { e.state.value.status == Status.PLAY && PlaybackService.running }
            // nothing to play at all
            ins.runOnMainSync {
                app.restore(before.copy(playlists = listOf(Playlist(0, "Empty")), settings = emptyMap()))
            }
            until("the service ended") { !PlaybackService.running }
            press(PlaybackService.ACTION_TOGGLE)
            Thread.sleep(6000)
            until("still nothing, no service") { e.state.value.track == null && !PlaybackService.running }
        } finally {
            ins.runOnMainSync {
                app.restore(before)
                app.restored = null
            }
        }
    }

    @Test fun restoreBackup() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.app
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val before = app.backup()
            try {
                app.library.restore(before.copy(playlists = listOf(Playlist(0, "Mixes", listOf(a, b), listOf("content://gone/tree/x"))),
                    stats = Stats().toggleFavorite(2).played(1, 500)))
                app.engine.addBookmark(a, 42.5, " Riot ")
                app.store.crossfade = 5
                app.store.saveLast(0, 2, 77.0)
                val file = BackupCodec.encode(app.backup())

                // everything is changed, then comes back from the file
                app.library.restore(before.copy(playlists = listOf(Playlist(3, "Other")), stats = Stats()))
                app.engine.deleteBookmark(app.engine.bookmarks.value.first())
                app.store.crossfade = 0
                assertTrue(app.restore(BackupCodec.decode(file)!!))

                assertEquals("Mixes", app.library.playlists.value.single().name)
                assertEquals(listOf(1L, 2L), app.library.playlists.value.single().tracks.map { it.id })
                assertEquals(listOf(2L), app.library.stats.value.favorites)
                val m: Bookmark = app.engine.bookmarks.value.first()
                assertEquals("Riot", m.name)
                assertEquals(42.5, m.pos, 0.001)
                assertEquals(5, app.store.crossfade)
                assertEquals(2L, app.engine.state.value.track?.id)          // the last track waits, paused
                assertEquals(Status.PAUSE, app.engine.state.value.status)
                assertEquals(77.0, app.engine.position(), 0.01)
                assertEquals(listOf("content://gone/tree/x"), app.library.closedFolders())
            } finally {
                app.restore(before)
                app.restored = null
            }
        }
    }
}
