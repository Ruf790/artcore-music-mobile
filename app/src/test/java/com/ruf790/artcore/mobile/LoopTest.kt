package com.ruf790.artcore.mobile

import com.ruf790.artcore.mobile.logic.IcySplitter
import com.ruf790.artcore.mobile.logic.Track
import com.ruf790.artcore.mobile.logic.abLoops
import com.ruf790.artcore.mobile.logic.abTap
import com.ruf790.artcore.mobile.logic.crossfadeAllowed
import com.ruf790.artcore.mobile.logic.crossfadeStarts
import com.ruf790.artcore.mobile.logic.extForContentType
import com.ruf790.artcore.mobile.logic.parseIcyTitle
import com.ruf790.artcore.mobile.logic.safeFileName
import com.ruf790.artcore.mobile.logic.streamTrack
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class LoopTest {
    @Test fun ab() {
        assertEquals(30.0 to -1.0, abTap(-1.0, -1.0, 30.0))
        assertEquals(30.0 to 45.0, abTap(30.0, -1.0, 45.0))
        assertEquals(-1.0 to -1.0, abTap(30.0, -1.0, 30.2))       // B right at A: off
        assertEquals(-1.0 to -1.0, abTap(30.0, -1.0, 10.0))       // B before A: off
        assertEquals(-1.0 to -1.0, abTap(30.0, 45.0, 40.0))       // the third tap: off
        assertTrue(abLoops(30.0, 45.0, 45.05))
        assertFalse(abLoops(30.0, 45.0, 44.0))
        assertFalse(abLoops(30.0, -1.0, 100.0))
    }

    private fun t(id: Long, album: String = "", folder: String = "M/$id", dur: Double = 300.0, start: Double = 0.0) =
        Track(id, "content://x/$id", "T$id", album = album, folder = folder, duration = dur, start = start)

    @Test fun crossfade() {
        assertTrue(crossfadeAllowed(t(1), t(2), 5, "all", 300.0))
        assertFalse(crossfadeAllowed(t(1), t(2), 0, "all", 300.0))                       // off
        assertFalse(crossfadeAllowed(t(1), null, 5, "all", 300.0))                        // nothing next
        assertFalse(crossfadeAllowed(t(1), t(2), 5, "one", 300.0))                        // repeat one
        assertFalse(crossfadeAllowed(t(1, "Mix", "M"), t(2, "Mix", "M"), 5, "all", 300.0)) // one album: a mixed CD
        assertTrue(crossfadeAllowed(t(1, "Mix", "M/a"), t(2, "Mix", "M/b"), 5, "all", 300.0))
        assertFalse(crossfadeAllowed(t(1, start = 10.0), t(2), 5, "all", 300.0))           // CUE
        assertFalse(crossfadeAllowed(streamTrack("http://r.example/s"), t(2), 5, "all", 300.0))
        assertFalse(crossfadeAllowed(t(1), t(2), 10, "all", 20.0))                          // too short
        assertFalse(crossfadeAllowed(t(1), t(2, dur = 12.0), 5, "all", 300.0))              // the next one too short
        assertTrue(crossfadeStarts(295.0, 300.0, 5))
        assertFalse(crossfadeStarts(294.0, 300.0, 5))
        assertFalse(crossfadeStarts(10.0, 0.0, 5))
    }

    @Test fun icyTitles() {
        assertEquals("Angerfist - Raise Your Fist", parseIcyTitle("StreamTitle='Angerfist - Raise Your Fist';StreamUrl='';\u0000\u0000"))
        assertEquals("Rock 'n' Roll", parseIcyTitle("StreamTitle='Rock 'n' Roll';"))
        assertNull(parseIcyTitle("StreamUrl='x';"))
    }

    /** A stream of metaint 8: audio, a title, audio, the same title (ignored), audio, another title. */
    @Test fun splitter() {
        fun metaBlock(s: String): ByteArray {
            val b = s.toByteArray()
            val n = (b.size + 15) / 16
            return byteArrayOf(n.toByte()) + b + ByteArray(n * 16 - b.size)
        }
        val stream = ByteArrayOutputStream().apply {
            write(ByteArray(8) { 1 }); write(metaBlock("StreamTitle='A - One';"))
            write(ByteArray(8) { 2 }); write(byteArrayOf(0))
            write(ByteArray(8) { 3 }); write(metaBlock("StreamTitle='A - One';"))
            write(ByteArray(8) { 4 }); write(metaBlock("StreamTitle='B - Two';"))
            write(ByteArray(3) { 5 })
        }.toByteArray()
        val audio = ByteArrayOutputStream()
        val titles = mutableListOf<String>()
        val s = IcySplitter(8, { b, o, n -> audio.write(b, o, n) }, { titles += it })
        // fed in odd pieces, as the network hands it over
        var i = 0
        val sizes = listOf(3, 7, 1, 19, 2, 40, 5, 1000)
        for (n in sizes) {
            if (i >= stream.size) break
            val k = minOf(n, stream.size - i)
            s.feed(stream, i, k)
            i += k
        }
        assertArrayEquals(ByteArray(8) { 1 } + ByteArray(8) { 2 } + ByteArray(8) { 3 } + ByteArray(8) { 4 } + ByteArray(3) { 5 },
            audio.toByteArray())
        assertEquals(listOf("A - One", "B - Two"), titles)
        // no metaint: all of it is audio
        val plain = ByteArrayOutputStream()
        IcySplitter(0, { b, o, n -> plain.write(b, o, n) }, {}).feed(byteArrayOf(1, 2, 3), 0, 3)
        assertArrayEquals(byteArrayOf(1, 2, 3), plain.toByteArray())
    }

    @Test fun names() {
        assertEquals("AC_DC - Back In Black_", safeFileName("AC/DC - Back In Black?"))
        assertEquals("radio", safeFileName("  ...  "))
        assertEquals(120, safeFileName("x".repeat(300)).length)
        assertEquals("aac", extForContentType("audio/aacp"))
        assertEquals("mp3", extForContentType("audio/mpeg"))
        assertEquals("ogg", extForContentType("application/ogg"))
        assertEquals("mp3", extForContentType(null))
    }
}
