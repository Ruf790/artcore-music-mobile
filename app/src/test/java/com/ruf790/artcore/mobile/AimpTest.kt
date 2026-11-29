package com.ruf790.artcore.mobile

import com.ruf790.artcore.mobile.logic.Codec
import com.ruf790.artcore.mobile.logic.GroupBy
import com.ruf790.artcore.mobile.logic.Playlist
import com.ruf790.artcore.mobile.logic.Track
import com.ruf790.artcore.mobile.logic.fmtSize
import com.ruf790.artcore.mobile.logic.groupKey
import com.ruf790.artcore.mobile.logic.groups
import com.ruf790.artcore.mobile.logic.isUrl
import com.ruf790.artcore.mobile.logic.parseRemotePlaylist
import com.ruf790.artcore.mobile.logic.streamTrack
import com.ruf790.artcore.mobile.logic.summary
import com.ruf790.artcore.mobile.logic.techLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AimpTest {
    private val bg = Locale.forLanguageTag("bg")

    private fun t(id: Long, artist: String, album: String, folder: String, size: Long = 0) =
        Track(id, "content://x/$id", "T$id", artist, album, folder = folder, duration = 300.0, size = size, ext = "flac")

    @Test fun grouping() {
        val l = listOf(t(1, "A", "X", "M/1"), t(2, "A", "Y", "M/1"), t(3, "B", "Y", "M/2"), streamTrack("http://radio.example/s", "R"))
        assertEquals(listOf("album", "album", "album", "radio"), groups(l, GroupBy.ALBUM).map { it.kind })
        assertEquals(listOf("1", "2", ""), groups(l, GroupBy.FOLDER).map { it.title })
        assertEquals(listOf(2, 1, 1), groups(l, GroupBy.FOLDER).map { it.tracks.size })
        assertEquals(listOf("A", "B", ""), groups(l, GroupBy.ARTIST).map { it.title })
        assertEquals(1, groups(l, GroupBy.NONE).size)
        assertEquals(4, groups(l, GroupBy.NONE)[0].tracks.size)
        assertTrue(groups(emptyList(), GroupBy.NONE).isEmpty())
        val k1 = groupKey(groups(l, GroupBy.FOLDER)[0])
        val k2 = groupKey(groups(l + t(9, "Z", "Q", "M/9"), GroupBy.FOLDER)[0])
        assertEquals(k1, k2)                                    // the key survives the playlist changing
    }

    @Test fun sizes() {
        assertEquals("37,42 MB", fmtSize(39_237_877, bg))
        assertEquals("2.36 GB", fmtSize(2_534_030_000, Locale.ROOT))
        assertEquals("512 KB", fmtSize(524_288, Locale.ROOT))
        assertEquals("12 B", fmtSize(12, Locale.ROOT))
    }

    @Test fun techLines() {
        val f = Track(1, "content://x/1", "Tell Me What You Find", "Wasting Program", ext = "flac", duration = 337.0,
            size = 39_237_877, rate = 44100, channels = 2, bitrate = 934)
        assertEquals("FLAC :: 44 kHz :: 934 kbps :: Stereo :: 37,42 MB", techLine(f, bg))
        // no bitrate tag: from the size and the length; no rate / channels known (an older entry)
        assertEquals("MP3 :: 320 kbps :: 11.44 MB", techLine(Track(2, "u", "x", ext = "mp3", duration = 300.0, size = 12_000_000), Locale.ROOT))
        assertEquals("FLAC :: 96 kHz :: 5.1 :: CUE", techLine(Track(3, "u", "x", ext = "flac", rate = 96000, channels = 6, start = 10.0, size = 5)))
        assertEquals("URL :: radio.example:8000", techLine(streamTrack("https://radio.example:8000/live")))
    }

    @Test fun summaries() {
        val l = listOf(t(1, "A", "X", "M", 1_000_000_000), t(2, "A", "X", "M", 1_534_030_000))
        assertEquals("2 / 10:00 / 2,36 GB", summary(l, bg))
        // a CUE file is counted once
        val cue = listOf(t(5, "A", "X", "M", 1L shl 30).copy(uri = "content://x/img", start = 1.0),
            t(6, "A", "X", "M", 1L shl 30).copy(uri = "content://x/img", start = 300.0))
        assertEquals("2 / 10:00 / 1.00 GB", summary(cue, Locale.ROOT))
    }

    @Test fun streams() {
        val s = streamTrack(" https://stream.example.net:8000/hardcore.mp3?x=1 ", "")
        assertTrue(s.stream)
        assertEquals("stream.example.net:8000", s.title)
        assertEquals("mp3", s.ext)
        assertEquals("Gabber FM", streamTrack("http://a.b/c", "Gabber FM").title)
        assertFalse(Track(1, "content://x", "x").stream)
        assertTrue(isUrl("http://radio.example/live"))
        assertFalse(isUrl("radio.example/live"))
        assertFalse(isUrl("http://a b/c"))
    }

    @Test fun pls() {
        val pls = "[playlist]\nNumberOfEntries=2\nFile1=http://one.example:8000/\nTitle1=One FM\nFile2=https://two.example/s.aac\n" +
            "Title2=Two\nFile3=/local/file.mp3\nVersion=2\n"
        assertEquals(listOf("http://one.example:8000/" to "One FM", "https://two.example/s.aac" to "Two"), parseRemotePlaylist(pls))
        val m3u = "#EXTM3U\r\n#EXTINF:-1,Hardcore Radio\r\nhttp://hc.example/live\r\nlocal.mp3\r\nhttps://x.example/y\r\n"
        assertEquals(listOf("http://hc.example/live" to "Hardcore Radio", "https://x.example/y" to ""), parseRemotePlaylist(m3u))
    }

    @Test fun userStations() {
        // the user's three files: with the header, without it, lower case
        val happy = "[playlist]\nNumberOfEntries=3\nFile1=https://www.happyhardcore.com/livestreams/p/u1/\n" +
            "Title1=HappyHardcore.com radio - MP3 128k (Firewall friendly)\nLength1=-1\n\nFile2=https://www.happyhardcore.com/livestreams/p/u6/\n" +
            "Title2=HappyHardcore.com radio - AAC+ 64k (Firewall friendly)\nLength2=-1\n"
        assertEquals(2, parseRemotePlaylist(happy).size)
        assertEquals("HappyHardcore.com radio - MP3 128k (Firewall friendly)", parseRemotePlaylist(happy)[0].second)
        assertEquals(listOf("https://hardcorepower.beheerstream.nl/8012/stream" to ""),
            parseRemotePlaylist("File1=https://hardcorepower.beheerstream.nl/8012/stream\n"))
        assertEquals(listOf("http://5.39.66.128:8003/live" to "LocaFM Hard Radio"),
            parseRemotePlaylist("[playlist]\r\nnumberofentries=1\r\nFile1=http://5.39.66.128:8003/live\r\nTitle1=LocaFM Hard Radio\r\n"))
        assertTrue(com.ruf790.artcore.mobile.logic.isPlaylistFile("hardcorepower.PLS"))
        assertTrue(com.ruf790.artcore.mobile.logic.isPlaylistFile("x.m3u8"))
        assertFalse(com.ruf790.artcore.mobile.logic.isPlaylistFile("x.flac"))
    }

    @Test fun keepsTechInfo() {
        val pl = listOf(Playlist(0, "x", listOf(t(1, "A", "X", "M").copy(rate = 48000, channels = 6, bitrate = 1411),
            streamTrack("http://r.example/s", "R"))))
        assertEquals(pl, Codec.library(Codec.library(pl)))
    }
}
