package com.ruf790.artcore.mobile

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.ruf790.artcore.mobile.widget.squareViews
import com.ruf790.artcore.mobile.widget.wideViews
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ruf790.artcore.mobile.lib.Scan
import com.ruf790.artcore.mobile.logic.Bookmark
import com.ruf790.artcore.mobile.logic.FAVORITES
import com.ruf790.artcore.mobile.logic.MOST_PLAYED
import com.ruf790.artcore.mobile.logic.PlayStat
import com.ruf790.artcore.mobile.logic.RECENT
import com.ruf790.artcore.mobile.logic.Stats
import com.ruf790.artcore.mobile.logic.virtualTracks
import com.ruf790.artcore.mobile.logic.EqSettings
import com.ruf790.artcore.mobile.logic.PlayerState
import com.ruf790.artcore.mobile.logic.Playlist
import com.ruf790.artcore.mobile.logic.Status
import com.ruf790.artcore.mobile.logic.Track
import com.ruf790.artcore.mobile.ui.Actions
import com.ruf790.artcore.mobile.ui.ArtTheme
import com.ruf790.artcore.mobile.ui.BookmarksScreen
import com.ruf790.artcore.mobile.ui.Covers
import com.ruf790.artcore.mobile.ui.EditorScreen
import com.ruf790.artcore.mobile.ui.SpeedDialog
import com.ruf790.artcore.mobile.ui.EqualizerScreen
import com.ruf790.artcore.mobile.ui.NowPlayingScreen
import com.ruf790.artcore.mobile.ui.TracksScreen
import com.ruf790.artcore.mobile.ui.UiModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale

/**
 * Screenshots of the screens in the light and the dark theme (CI pulls them from the emulator).
 * The data is made up here, in the test; the engine (libVLC) is never touched.
 */
@RunWith(AndroidJUnit4::class)
class ScreenshotTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun cover(c0: Int, c1: Int): ImageBitmap {
        val b = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val p = Paint().apply { shader = LinearGradient(0f, 0f, 512f, 512f, c0, c1, Shader.TileMode.CLAMP) }
        Canvas(b).drawRect(0f, 0f, 512f, 512f, p)
        return b.asImageBitmap()
    }

    private val covers: Covers by lazy {
        val red = cover(0xFFB3122E.toInt(), 0xFF1B1B1F.toInt())
        val blue = cover(0xFF0D6EFD.toInt(), 0xFF6F42C1.toInt())
        Covers { t, _ ->
            when (t.album) {
                "Mutilate" -> red
                "Multichannel" -> blue
                else -> null
            }
        }
    }

    private fun tr(id: Long, title: String, artist: String, album: String, year: String, n: Int, dur: Double, ext: String,
                   folder: String) =
        Track(id, "content://test/$id", title, artist, album, year, n, dur, folder, ext, 40_000_000, art = if (album.isEmpty()) "" else "e")

    private val mutilate = listOf(
        tr(11, "Mutilate", "Angerfist", "Mutilate", "2008", 1, 287.0, "flac", "Music/Angerfist/2008 - Mutilate"),
        tr(12, "Raise Your Fist", "Angerfist", "Mutilate", "2008", 2, 301.0, "flac", "Music/Angerfist/2008 - Mutilate"),
        tr(13, "Dead Silence", "Angerfist", "Mutilate", "2008", 3, 276.0, "flac", "Music/Angerfist/2008 - Mutilate"),
        tr(14, "Riot", "Angerfist", "Mutilate", "2008", 4, 312.0, "flac", "Music/Angerfist/2008 - Mutilate"),
    )
    private val surround = listOf(
        tr(21, "FLAC 5.1", "Surround Test", "Multichannel", "", 1, 302.0, "flac", "Music/Test/Multichannel"),
        tr(22, "WavPack", "Surround Test", "Multichannel", "", 2, 247.0, "wv", "Music/Test/Multichannel"),
        tr(23, "Monkey's Audio", "Surround Test", "Multichannel", "", 3, 268.0, "ape", "Music/Test/Multichannel"),
        tr(24, "DSD64", "Surround Test", "Multichannel", "", 4, 199.0, "dsf", "Music/Test/Multichannel"),
    )
    private val loose = listOf(
        tr(31, "Intro", "", "", "", 0, 64.0, "opus", "Music/Downloads"),
        tr(32, "Early Hardcore Mix 1995", "DJ Ruffneck", "", "", 0, 3712.0, "mp3", "Music/Downloads"),
    )

    private val playlists = listOf(
        Playlist(0, "Моя музыка", mutilate + surround + loose, listOf("content://tree/music")),
        Playlist(1, "Hardcore", mutilate),
        Playlist(2, "Пусто"),
    )

    private fun model(track: Track, next: Track?, index: Int, format: String, eq: Boolean = false) = UiModel(
        playlists = playlists,
        state = PlayerState(Status.PLAY, 0, track, track.duration, false, "all", index, 10, next, format,
            sleepAt = SystemClock.elapsedRealtime() + 23 * 60_000L),
        bookmarks = listOf(Bookmark(32, "content://test/32", "Early Hardcore Mix 1995", "DJ Ruffneck", 1834.0, 1764400000000)),
        eq = if (eq) EqSettings(true, -1, 2f, listOf(8f, 6f, 3f, 0f, -2f, -1f, 2f, 5f, 7f, 8f)) else EqSettings(),
        stats = stats,
        wave = track.id to fakeWave(track.id),
    )

    /** A made-up waveform: a kick-heavy pattern with a breakdown in the middle. */
    private fun fakeWave(seed: Long): FloatArray {
        val r = java.util.Random(seed)
        return FloatArray(160) { i ->
            val beat = if (i % 4 == 0) 1f else 0.62f
            val breakdown = if (i in 70..92) 0.35f else 1f
            (beat * breakdown * (0.75f + 0.25f * r.nextFloat())).coerceIn(0f, 1f)
        }
    }

    private val stats = Stats(listOf(12L, 32L, 21L), mapOf(
        11L to PlayStat(14, 1764400000000), 12L to PlayStat(9, 1764410000000), 32L to PlayStat(6, 1764420000000),
        21L to PlayStat(3, 1764390000000), 23L to PlayStat(1, 1764380000000)))

    private fun withVirtual(): List<Playlist> {
        val all = playlists.flatMap { it.tracks }.distinctBy { it.id }
        return playlists + listOf(
            Playlist(FAVORITES, "Избранное", virtualTracks(FAVORITES, stats, all)),
            Playlist(RECENT, "Недавно играло", virtualTracks(RECENT, stats, all)),
            Playlist(MOST_PLAYED, "Чаще всего", virtualTracks(MOST_PLAYED, stats, all)),
        )
    }

    private fun shoot(screen: String, dark: Boolean, ru: Boolean, content: @Composable () -> Unit) {
        val name = screen + (if (dark) "_dark" else "_light") + (if (ru) "_ru" else "_en")
        rule.runOnUiThread {
            rule.activity.enableEdgeToEdge(
                SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            )
        }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val ctx = LocalContext.current
            val conf = Configuration(ctx.resources.configuration).apply { setLocale(Locale.forLanguageTag(if (ru) "ru" else "en")) }
            val local = remember { ctx.createConfigurationContext(conf) }
            CompositionLocalProvider(LocalContext provides local, LocalConfiguration provides conf) {
                ArtTheme(dark) { content() }
            }
        }
        rule.mainClock.advanceTimeBy(1200)
        rule.waitForIdle()
        Thread.sleep(800)
        val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val none = object : Actions {
        override val presets = listOf("Flat", "Classical", "Club", "Dance", "Full bass", "Full bass and treble",
            "Full treble", "Headphones", "Large Hall", "Live", "Party", "Pop", "Reggae", "Rock", "Ska", "Soft",
            "Soft rock", "Techno")
    }

    private fun tracks(dark: Boolean, ru: Boolean) = shoot("tracks", dark, ru) {
        TracksScreen(model(mutilate[1], mutilate[2], 2, "FLAC · 44.1 kHz"), covers, { 114.0 }, none, 0, {}, "", {})
    }

    private fun empty(dark: Boolean, ru: Boolean) = shoot("empty", dark, ru) {
        TracksScreen(UiModel(playlists = listOf(Playlist(0, if (ru) "Моя музыка" else "My music"))), covers, { 0.0 }, none, 0,
            {}, "", {})
    }

    private fun scanning(dark: Boolean, ru: Boolean) = shoot("scanning", dark, ru) {
        TracksScreen(model(mutilate[0], mutilate[1], 1, "").copy(scan = Scan("Music/Test/Multichannel", 37)), covers, { 30.0 },
            none, 0, {}, "", {})
    }

    private fun now(dark: Boolean, ru: Boolean) = shoot("now_playing", dark, ru) {
        NowPlayingScreen(model(surround[0], surround[1], 5, "FLAC · 96 kHz · 5.1", eq = true), covers, { 114.0 }, none,
            {}, {}, {}, coverColors = true)
    }

    private fun eq(dark: Boolean, ru: Boolean) = shoot("equalizer", dark, ru) {
        EqualizerScreen(EqSettings(true, -1, 2f, listOf(8f, 6f, 3f, 0f, -2f, -1f, 2f, 5f, 7f, 8f)), none) {}
    }

    private fun marks(dark: Boolean, ru: Boolean) = shoot("bookmarks", dark, ru) {
        BookmarksScreen(model(loose[1], null, 10, "").bookmarks, none) {}
    }

    private fun editor(dark: Boolean, ru: Boolean) = shoot("editor", dark, ru) {
        EditorScreen(playlists[0], {}, {})
    }

    private fun speed(dark: Boolean, ru: Boolean) = shoot("speed", dark, ru) {
        NowPlayingScreen(model(mutilate[0], mutilate[1], 1, "FLAC · 44.1 kHz").let { it.copy(state = it.state.copy(speed = 1.25f)) },
            covers, { 60.0 }, none, {}, {}, {}, coverColors = true)
        SpeedDialog(1.25f, {}, {})
    }

    private fun mostPlayed(dark: Boolean, ru: Boolean) = shoot("most_played", dark, ru) {
        TracksScreen(model(mutilate[0], mutilate[1], 1, "").copy(playlists = withVirtual()), covers, { 30.0 }, none, MOST_PLAYED,
            {}, "", {})
    }

    private val radio = listOf(
        com.ruf790.artcore.mobile.logic.streamTrack("https://stream.example.net:8000/hardcore", "Hardcore Radio"),
        com.ruf790.artcore.mobile.logic.streamTrack("https://stream.example.net/gabber.mp3", "Gabber FM"),
    )

    private fun techList(dark: Boolean, ru: Boolean) = shoot("tracks_tech", dark, ru) {
        val m = model(mutilate[1], mutilate[2], 2, "")
        val pls = listOf(m.playlists[0].copy(tracks = m.playlists[0].tracks + radio)) + m.playlists.drop(1)
        TracksScreen(m.copy(playlists = pls, techLine = true, groupBy = com.ruf790.artcore.mobile.logic.GroupBy.FOLDER,
            collapsed = setOf("folder|Multichannel|Music/Test/Multichannel")),
            covers, { 114.0 }, none, 0, {}, "", {})
    }

    private fun radioNow(dark: Boolean, ru: Boolean) = shoot("radio", dark, ru) {
        val m = model(radio[0], null, 0, "MP3 · 44.1 kHz")
        NowPlayingScreen(m.copy(state = m.state.copy(duration = 0.0, onAir = "Angerfist - Raise Your Fist"), wave = null),
            covers, { 754.0 }, none, {}, {}, {})
    }

    private fun queueScreen(dark: Boolean, ru: Boolean) = shoot("queue", dark, ru) {
        com.ruf790.artcore.mobile.ui.QueueScreen(listOf(mutilate[3], surround[2], loose[1]), covers, none) {}
    }

    private fun info(dark: Boolean, ru: Boolean) = shoot("track_info", dark, ru) {
        TracksScreen(model(mutilate[1], mutilate[2], 2, ""), covers, { 114.0 }, none, 0, {}, "", {})
        com.ruf790.artcore.mobile.ui.TrackInfoDialog(mutilate[0].copy(rate = 44100, channels = 2, bitrate = 934),
            PlayStat(14, 1764400000000)) {}
    }

    private fun abNow(dark: Boolean, ru: Boolean) = shoot("ab_repeat", dark, ru) {
        val m = model(mutilate[1], mutilate[2], 2, "FLAC · 44.1 kHz")
        NowPlayingScreen(m.copy(state = m.state.copy(abA = 92.0, abB = 151.0)), covers, { 120.0 }, none, {}, {}, {}, coverColors = true)
    }

    private fun recording(dark: Boolean, ru: Boolean) = shoot("radio_rec", dark, ru) {
        val m = model(radio[0], null, 0, "MP3 · 44.1 kHz")
        NowPlayingScreen(m.copy(state = m.state.copy(duration = 0.0, onAir = "Angerfist - Raise Your Fist"), wave = null,
            rec = com.ruf790.artcore.mobile.engine.RecState(radio[0].uri, radio[0].title, true, "Angerfist - Raise Your Fist.mp3",
                9_437_184, 3, System.currentTimeMillis() - 754_000)),
            covers, { 754.0 }, none, {}, {}, {})
    }

    private val mixMarks = listOf(420.0 to "Neophyte – Braincracking", 1180.0 to "Rotterdam Terror Corps – God Is a Gabber",
        1960.0 to "Ruffneck – Everybody", 2870.0 to "").mapIndexed { i, (pos, name) ->
        Bookmark(32, "content://test/32", "Early Hardcore Mix 1995", "DJ Ruffneck", pos, 1000L + i, name)
    }

    private fun mix(dark: Boolean, ru: Boolean) = shoot("mix_marks", dark, ru) {
        val m = model(loose[1], mutilate[0], 10, "MP3 · 44.1 kHz")
        NowPlayingScreen(m.copy(bookmarks = mixMarks, wave = 32L to FloatArray(160) { 0.35f + 0.6f * kotlin.math.abs(kotlin.math.sin(it * 0.37f)) }),
            covers, { 1300.0 }, none, {}, {}, {})
    }

    private fun marksList(dark: Boolean, ru: Boolean) = shoot("mix_marks_list", dark, ru) {
        TracksScreen(model(loose[1], mutilate[0], 10, ""), covers, { 1300.0 }, none, 0, {}, "", {})
        com.ruf790.artcore.mobile.ui.MarksDialog(mixMarks, mixMarks[1], {}, {}, {}, {}, {})
    }

    private fun folders(dark: Boolean, ru: Boolean) = shoot("folders", dark, ru) {
        TracksScreen(model(mutilate[1], mutilate[2], 2, ""), covers, { 114.0 }, none, 0, {}, "", {})
        com.ruf790.artcore.mobile.ui.FoldersDialog(listOf("Music", "Download/Hardcore"), "", {}, {})
    }

    /** The real RemoteViews of the widgets in the sizes of a home screen. */
    private fun widgets(ru: Boolean) = shoot("widgets", false, ru) {
        val ctx = LocalContext.current
        val art = covers.get(mutilate[1], 512)!!.asAndroidBitmap()
        val song = PlayerState(Status.PLAY, 0, mutilate[1])
        val air = PlayerState(Status.PAUSE, 0, radio[0], onAir = "Angerfist - Raise Your Fist")
        val none = PlayerState()
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF6B7A8F))
            .padding(top = 60.dp, start = 16.dp, end = 16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)) {
            listOf(song to art, air to null, none to null).forEach { (st, c) ->
                AndroidView({ wideViews(ctx, st, c).apply(ctx, android.widget.FrameLayout(ctx)) },
                    androidx.compose.ui.Modifier.fillMaxWidth().height(68.dp))
            }
            androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)) {
                listOf(song to art, air to null).forEach { (st, c) ->
                    AndroidView({ squareViews(ctx, st, c).apply(ctx, android.widget.FrameLayout(ctx)) },
                        androidx.compose.ui.Modifier.size(168.dp))
                }
            }
        }
    }

    @Test fun mixLightRu() = mix(false, true)
    @Test fun mixDarkRu() = mix(true, true)
    @Test fun marksListLightRu() = marksList(false, true)
    @Test fun foldersLightRu() = folders(false, true)
    @Test fun widgetsRu() = widgets(true)
    @Test fun abLightRu() = abNow(false, true)
    @Test fun recLightRu() = recording(false, true)
    @Test fun techLightRu() = techList(false, true)
    @Test fun techDarkEn() = techList(true, false)
    @Test fun radioLightRu() = radioNow(false, true)
    @Test fun queueLightRu() = queueScreen(false, true)
    @Test fun trackInfoLightRu() = info(false, true)
    @Test fun mostPlayedLightRu() = mostPlayed(false, true)
    @Test fun editorLightRu() = editor(false, true)
    @Test fun speedLightRu() = speed(false, true)
    @Test fun tracksLightRu() = tracks(false, true)
    @Test fun tracksDarkRu() = tracks(true, true)
    @Test fun tracksLightEn() = tracks(false, false)
    @Test fun emptyLightRu() = empty(false, true)
    @Test fun emptyDarkEn() = empty(true, false)
    @Test fun scanningLightRu() = scanning(false, true)
    @Test fun nowPlayingLightRu() = now(false, true)
    @Test fun nowPlayingDarkRu() = now(true, true)
    @Test fun nowPlayingLightEn() = now(false, false)
    @Test fun equalizerLightRu() = eq(false, true)
    @Test fun equalizerDarkRu() = eq(true, true)
    @Test fun bookmarksLightRu() = marks(false, true)
}
