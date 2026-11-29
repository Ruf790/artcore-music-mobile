package com.ruf790.artcore.mobile

import com.ruf790.artcore.mobile.logic.Codec
import com.ruf790.artcore.mobile.logic.Playlist
import com.ruf790.artcore.mobile.logic.SortKey
import com.ruf790.artcore.mobile.logic.Track
import com.ruf790.artcore.mobile.logic.cueTime
import com.ruf790.artcore.mobile.logic.cueTracks
import com.ruf790.artcore.mobile.logic.decodeText
import com.ruf790.artcore.mobile.logic.exportM3u
import com.ruf790.artcore.mobile.logic.fileNameOf
import com.ruf790.artcore.mobile.logic.matchCueFile
import com.ruf790.artcore.mobile.logic.matchM3u
import com.ruf790.artcore.mobile.logic.moved
import com.ruf790.artcore.mobile.logic.parseCue
import com.ruf790.artcore.mobile.logic.parseM3u
import com.ruf790.artcore.mobile.logic.sortTracks
import com.ruf790.artcore.mobile.logic.trackId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CueM3uTest {

    private val cue = """
        REM GENRE "Hardcore"
        REM DATE 1999
        PERFORMER "Кино"
        TITLE "Альбом образом"
        FILE "Kino - Album.wav" WAVE
          TRACK 01 AUDIO
            TITLE "Группа крови"
            INDEX 01 00:00:00
          TRACK 02 AUDIO
            TITLE "Звезда по имени Солнце"
            PERFORMER "Виктор Цой"
            INDEX 00 04:40:00
            INDEX 01 04:43:37
          TRACK 03 AUDIO
            TITLE "Кукушка"
            INDEX 01 09:18:00
    """.trimIndent()

    private val whole = Track(trackId("content://t/doc/x%2FKino%20-%20Album.flac"), "content://t/doc/x%2FKino%20-%20Album.flac",
        "Kino - Album", "", "", "", 0, 900.0, "Music/Kino", "flac", 300_000_000, "e", "tree", "Kino - Album.flac")

    @Test fun times() {
        assertEquals(283.4933, cueTime("04:43:37")!!, 0.001)
        assertEquals(0.0, cueTime("00:00:00")!!, 0.0)
        assertNull(cueTime("4:43"))
    }

    @Test fun sheet() {
        val s = parseCue(cue)
        assertEquals("Альбом образом", s.title)
        assertEquals("Кино", s.performer)
        assertEquals("1999", s.date)
        assertEquals("Hardcore", s.genre)
        assertEquals(1, s.files.size)
        assertEquals("Kino - Album.wav", s.files[0].name)
        assertEquals(listOf(1, 2, 3), s.files[0].tracks.map { it.number })
        assertEquals(283.4933, s.files[0].tracks[1].start, 0.001)        // INDEX 01, not 00
        assertEquals("Виктор Цой", s.files[0].tracks[1].performer)
    }

    @Test fun tracks() {
        val s = parseCue(cue)
        val t = cueTracks(s, s.files[0], whole)
        assertEquals(3, t.size)
        assertEquals("Группа крови", t[0].title)
        assertEquals("Кино", t[0].artist)
        assertEquals("Виктор Цой", t[1].artist)
        assertEquals("Альбом образом", t[2].album)
        assertEquals("1999", t[2].year)
        assertEquals(283.4933, t[0].duration, 0.001)
        assertEquals(t[1].start, t[0].end, 0.0)
        assertEquals(0.0, t[2].end, 0.0)                                  // to the end of the file
        assertEquals(900.0 - 558.0, t[2].duration, 0.001)
        assertEquals(3, t.map { it.id }.toSet().size)
        assertTrue(t.all { it.uri == whole.uri && it.art == "e" && it.cue })
        assertFalse(whole.cue)
    }

    @Test fun cueFiles() {
        val audio = listOf("Kino - Album.flac", "bonus.mp3")
        assertEquals("Kino - Album.flac", matchCueFile("Kino - Album.wav", audio, false))
        assertEquals("bonus.mp3", matchCueFile("BONUS.MP3", audio, false))
        assertNull(matchCueFile("other.wav", audio, true))
        assertEquals("CDImage.ape", matchCueFile("whatever.wav", listOf("CDImage.ape"), true))
        assertNull(matchCueFile("whatever.wav", listOf("CDImage.ape"), false))
    }

    @Test fun encodings() {
        val text = "TITLE \"Кукушка\""
        assertEquals(text, decodeText(text.toByteArray(Charsets.UTF_8)))
        assertEquals(text, decodeText(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + text.toByteArray(Charsets.UTF_8)))
        assertEquals(text, decodeText(text.toByteArray(charset("windows-1251"))))
    }

    @Test fun names() {
        assertEquals("01 - Mutilate.flac", fileNameOf("content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2FAngerfist%2F01%20-%20Mutilate.flac"))
        assertEquals("a+b.mp3", fileNameOf("content://x/document/primary%3Aa+b.mp3"))
        assertEquals("Кукушка.flac", fileNameOf("content://x/document/primary%3AMusic%2F%D0%9A%D1%83%D0%BA%D1%83%D1%88%D0%BA%D0%B0.flac"))
        assertEquals("01 - Mutilate.flac", whole.copy(name = "", uri = "content://x/document/p%3AMusic%2F01%20-%20Mutilate.flac").fileName)
    }

    private fun t(id: Long, title: String, artist: String, album: String, dur: Double, file: String, n: Int = 0, folder: String = "M") =
        Track(id, "content://x/$id", title, artist, album, number = n, duration = dur, folder = folder, name = file)

    @Test fun sorting() {
        val l = listOf(t(1, "b", "Zed", "B", 30.0, "c.mp3", 2), t(2, "A", "abe", "A", 10.0, "a.mp3", 1),
            t(3, "c", "Zed", "A", 20.0, "b.mp3", 1))
        assertEquals(listOf(2L, 1L, 3L), sortTracks(l, SortKey.TITLE, false).map { it.id })
        assertEquals(listOf(3L, 1L, 2L), sortTracks(l, SortKey.TITLE, true).map { it.id })
        assertEquals(listOf(2L, 3L, 1L), sortTracks(l, SortKey.ARTIST, false).map { it.id })
        assertEquals(listOf(2L, 3L, 1L), sortTracks(l, SortKey.ALBUM, false).map { it.id })
        assertEquals(listOf(2L, 3L, 1L), sortTracks(l, SortKey.DURATION, false).map { it.id })
        assertEquals(listOf(2L, 3L, 1L), sortTracks(l, SortKey.FILE, false).map { it.id })
        assertEquals(listOf(2L, 3L, 1L), sortTracks(l, SortKey.PATH, false).map { it.id })
        assertEquals(listOf("b", "a", "c"), moved(listOf("a", "b", "c"), 0, 1))
        assertEquals(listOf("c", "a", "b"), moved(listOf("a", "b", "c"), 2, 0))
        assertEquals(listOf("a", "b"), moved(listOf("a", "b"), 5, 0))
    }

    @Test fun m3uRoundTrip() {
        val s = parseCue(cue)
        val lib = cueTracks(s, s.files[0], whole) + listOf(
            t(10, "Mutilate", "Angerfist", "Mutilate", 287.0, "01 - Mutilate.flac", folder = "Music/Angerfist/Mutilate"),
            t(11, "Intro", "", "", 64.0, "Intro.opus", folder = "Music/Downloads"),
            t(12, "Intro", "", "", 60.0, "Intro.opus", folder = "Music/Other"),
        )
        val text = exportM3u(lib)
        assertTrue(text.startsWith("#EXTM3U\n"))
        assertEquals(1, text.lines().count { it == "Music/Kino/Kino - Album.flac" })   // the CUE file once
        assertTrue(text.contains("#EXTINF:287,Angerfist - Mutilate\nMusic/Angerfist/Mutilate/01 - Mutilate.flac"))
        val (back, missing) = matchM3u(parseM3u(text), lib)
        assertEquals(lib.map { it.id }, back.map { it.id })
        assertEquals(0, missing)
        // an .m3u from Windows: other root, backslashes; "Intro.opus" alone is ambiguous
        val win = "#EXTM3U\r\nD:\\Music\\Angerfist\\Mutilate\\01 - Mutilate.flac\r\nIntro.opus\r\nnothing.mp3\r\n"
        val (w, wMissing) = matchM3u(parseM3u(win), lib)
        assertEquals(listOf(10L), w.map { it.id })
        assertEquals(2, wMissing)
    }

    @Test fun libraryKeepsCue() {
        val s = parseCue(cue)
        val pl = listOf(Playlist(0, "x", cueTracks(s, s.files[0], whole)))
        assertEquals(pl, Codec.library(Codec.library(pl)))
    }
}
