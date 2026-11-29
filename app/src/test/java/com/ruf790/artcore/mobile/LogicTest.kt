package com.ruf790.artcore.mobile

import com.ruf790.artcore.mobile.logic.Bookmark
import com.ruf790.artcore.mobile.logic.Codec
import com.ruf790.artcore.mobile.logic.EqSettings
import com.ruf790.artcore.mobile.logic.Playlist
import com.ruf790.artcore.mobile.logic.Queue
import com.ruf790.artcore.mobile.logic.Track
import com.ruf790.artcore.mobile.logic.filterGroups
import com.ruf790.artcore.mobile.logic.fmtTime
import com.ruf790.artcore.mobile.logic.formatLine
import com.ruf790.artcore.mobile.logic.groups
import com.ruf790.artcore.mobile.logic.guessFromName
import com.ruf790.artcore.mobile.logic.isAudio
import com.ruf790.artcore.mobile.logic.nextRepeat
import com.ruf790.artcore.mobile.logic.parseNumber
import com.ruf790.artcore.mobile.logic.parseYear
import com.ruf790.artcore.mobile.logic.pickCover
import com.ruf790.artcore.mobile.logic.prevRestarts
import com.ruf790.artcore.mobile.logic.remembersPosition
import com.ruf790.artcore.mobile.logic.sleepFade
import com.ruf790.artcore.mobile.logic.sortForPlaylist
import com.ruf790.artcore.mobile.logic.trackId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class LogicTest {

    private fun t(n: Int, album: String = "A", folder: String = "Music/A", artist: String = "X") =
        Track(n.toLong(), "content://x/$n", "T$n", artist, album, number = n, duration = 60.0 * n, folder = folder)

    @Test fun time() {
        assertEquals("0:00", fmtTime(0.0))
        assertEquals("3:41", fmtTime(221.4))
        assertEquals("1:02:05", fmtTime(3725.0))
        assertEquals("0:00", fmtTime(Double.NaN))
    }

    @Test fun ids() {
        assertEquals(trackId("content://a/1"), trackId("content://a/1"))
        assertNotEquals(trackId("content://a/1"), trackId("content://a/2"))
        assertTrue(trackId("anything") >= 0)
    }

    @Test fun formats() {
        listOf("x.flac", "x.APE", "x.wv", "x.dsf", "x.dff", "x.opus", "x.m4a", "x.mpc", "x.tak").forEach { assertTrue(it, isAudio(it)) }
        listOf("cover.jpg", "x.cue", "x.log", "x.txt", "noext").forEach { assertFalse(it, isAudio(it)) }
    }

    @Test fun covers() {
        assertEquals("Cover.JPG", pickCover(listOf("back.jpg", "Cover.JPG", "cd.png")))
        assertEquals("folder.png", pickCover(listOf("scan1.jpg", "folder.png")))
        assertEquals("front_big.jpg", pickCover(listOf("zz.jpg", "front_big.jpg")))
        assertEquals("a.jpg", pickCover(listOf("b.jpg", "a.jpg")))
        assertNull(pickCover(emptyList()))
    }

    @Test fun names() {
        assertEquals(Triple(1, "Angerfist", "Mutilate"), guessFromName("01 - Angerfist - Mutilate.flac"))
        assertEquals(Triple(7, "", "Pennywise"), guessFromName("07. Pennywise.mp3"))
        assertEquals(Triple(0, "Neophyte", "Army of Hardcore"), guessFromName("Neophyte - Army of Hardcore.ape"))
        assertEquals(Triple(3, "", "Track"), guessFromName("1-03 Track.wv"))
        assertEquals(Triple(0, "", "Intro"), guessFromName("Intro.ogg"))
        assertEquals(Triple(12, "", "Outro mix"), guessFromName("12_Outro_mix.dsf"))
    }

    @Test fun tags() {
        assertEquals(3, parseNumber("3/12"))
        assertEquals(0, parseNumber(null))
        assertEquals("2008", parseYear("2008-05-01"))
        assertEquals("1999", parseYear("1999"))
        assertEquals("", parseYear("unknown"))
    }

    @Test fun albums() {
        val list = listOf(t(1), t(2), t(3, "B", "Music/B"), t(4, "", "Music/loose"), t(5, "", "Music/loose"))
        val g = groups(list)
        assertEquals(3, g.size)
        assertEquals("album", g[0].kind)
        assertEquals(2, g[0].tracks.size)
        assertEquals("X", g[0].artist)
        assertEquals("folder", g[2].kind)
        assertEquals("loose", g[2].title)
        val va = groups(listOf(t(1, artist = "P"), t(2, artist = "Q")))
        assertEquals("VA", va[0].artist)
    }

    @Test fun search() {
        val g = groups(listOf(t(1), t(2), t(3, "Beta", "Music/B", "Neophyte")))
        assertEquals(1, filterGroups(g, "neophyte").size)
        assertEquals(1, filterGroups(g, "T2 x").sumOf { it.tracks.size })
        assertEquals(0, filterGroups(g, "nothing").size)
        assertEquals(g, filterGroups(g, "  "))
    }

    @Test fun sorting() {
        val a = Track(1, "content://t/doc/Music%2FA%2F02.flac", "b", folder = "Music/A", number = 2)
        val b = Track(2, "content://t/doc/Music%2FA%2F01.flac", "a", folder = "Music/A", number = 1)
        val c = Track(3, "content://t/doc/Music%2FB%2Fx.flac", "c", folder = "Music/B")
        assertEquals(listOf(2L, 1L, 3L), sortForPlaylist(listOf(c, a, b)).map { it.id })
    }

    @Test fun formatLines() {
        assertEquals("FLAC · 96 kHz · 5.1", formatLine("flac", 100_000_000, 300.0, 96000, 6))
        assertEquals("MP3 · 320 kbps · 44.1 kHz", formatLine("mp3", 12_000_000, 300.0, 44100, 2))
        assertEquals("APE", formatLine("ape", 0, 0.0, 0, 0))
        assertEquals("OPUS · 128 kbps · 48 kHz · mono", formatLine("opus", 4_800_000, 300.0, 48000, 1))
    }

    @Test fun queueInOrder() {
        val q = Queue(4, false, 0)
        assertEquals(1, q.next(0, "off", false))
        assertNull(q.next(3, "off", true))
        assertEquals(0, q.next(3, "all", true))
        assertEquals(2, q.next(2, "one", true))         // repeat one: the same track when it ends by itself
        assertEquals(3, q.next(2, "one", false))        // ⏭ still goes on
        assertEquals(1, q.prev(2, "off"))
        assertEquals(0, q.prev(0, "off"))
        assertEquals(3, q.prev(0, "all"))
        assertEquals(1, q.peek(0, "off"))
        assertNull(q.peek(3, "off"))
        assertEquals(0, q.peek(3, "all"))
    }

    @Test fun queueShuffled() {
        val q = Queue(50, true, 7, Random(1))
        val seen = mutableListOf(7)
        var cur = 7
        repeat(49) {
            cur = q.next(cur, "off", true)!!
            seen += cur
        }
        assertEquals(50, seen.toSet().size)               // each track once
        assertNull(q.next(cur, "off", true))
        assertNotEquals((0 until 50).toList(), seen)      // not in order
        val again = q.next(cur, "all", true)!!            // a new round, not the same track twice in a row
        assertNotEquals(cur, again)
        q.setShuffle(false, 10)
        assertEquals(11, q.next(10, "off", false))
    }

    @Test fun modes() {
        assertEquals("all", nextRepeat("off"))
        assertEquals("one", nextRepeat("all"))
        assertEquals("off", nextRepeat("one"))
        assertTrue(prevRestarts(3.5))
        assertFalse(prevRestarts(1.0))
        assertTrue(remembersPosition(3600.0))
        assertFalse(remembersPosition(300.0))
    }

    @Test fun sleep() {
        assertEquals(1f, sleepFade(60_000), 0f)
        assertEquals(0.5f, sleepFade(10_000), 0.001f)
        assertEquals(0f, sleepFade(0), 0f)
    }

    @Test fun libraryJson() {
        val pl = listOf(Playlist(0, "Моя музыка", listOf(t(1), t(2).copy(art = "e", ext = "ape", size = 123)), listOf("content://tree/1")),
            Playlist(3, "Hardcore"))
        val back = Codec.library(Codec.library(pl))
        assertEquals(pl, back)
    }

    @Test fun bookmarksJson() {
        val b = listOf(Bookmark(5, "content://x/5", "Mix", "DJ", 1234.5, 1700000000000))
        assertEquals(b, Codec.bookmarks(Codec.bookmarks(b)))
        assertEquals(emptyList<Bookmark>(), Codec.bookmarks("garbage"))
        val m = mapOf(1L to 10.0, 2L to 3600.5)
        assertEquals(m, Codec.positions(Codec.positions(m)))
    }

    @Test fun eqSettings() {
        val e = EqSettings(true, 3, -2.5f, listOf(1f, 2f, 3f, 4f, 5f, -1f, -2f, -3f, 0f, 12f))
        assertEquals(e, EqSettings.decode(e.encode()))
        assertEquals(EqSettings(), EqSettings.decode(null))
        assertEquals(EqSettings(), EqSettings.decode("1;2"))
        assertEquals(20f, EqSettings.decode("1;-1;99;0;0;0;0;0;0;0;0;0;0").preamp, 0f)
    }
}
