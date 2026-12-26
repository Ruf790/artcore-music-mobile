package com.ruf790.artcore.mobile

import com.ruf790.artcore.mobile.logic.Backup
import com.ruf790.artcore.mobile.logic.BackupCodec
import com.ruf790.artcore.mobile.logic.Bookmark
import com.ruf790.artcore.mobile.logic.Codec
import com.ruf790.artcore.mobile.logic.NewerBackupException
import com.ruf790.artcore.mobile.logic.PlayStat
import com.ruf790.artcore.mobile.logic.Playlist
import com.ruf790.artcore.mobile.logic.Stats
import com.ruf790.artcore.mobile.logic.Swipe
import com.ruf790.artcore.mobile.logic.Track
import com.ruf790.artcore.mobile.logic.jumpTo
import com.ruf790.artcore.mobile.logic.markAt
import com.ruf790.artcore.mobile.logic.marksOf
import com.ruf790.artcore.mobile.logic.relink
import com.ruf790.artcore.mobile.logic.snapToMark
import com.ruf790.artcore.mobile.logic.swipeOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupTest {
    private val big = -5_406_934_887_283_321_337L          // the ids are 64-bit hashes
    private fun t(id: Long, name: String = "$id.mp3", size: Long = id * 10, n: Int = 0, start: Double = 0.0, end: Double = 0.0) =
        Track(id, "content://x/$id", "T$id", name = name, size = size, number = n, start = start, end = end)

    private val full = Backup(
        listOf(Playlist(0, "Музыка", listOf(t(big), t(2)), listOf("content://tree/a")), Playlist(4, "Радио", listOf(
            Track(3, "http://air:8000/", "Hardcore FM")))),
        Stats(listOf(big), mapOf(2L to PlayStat(7, 1_700_000_000_000))),
        mapOf("theme" to "dark", "mono" to true, "crossfade" to 5, "last_id" to big, "speed" to 1.25f, "last_pos" to 12.5f,
            "collapsed" to setOf("0|x", "4|y"), "group_4" to "FOLDER",
            "bookmarks" to Codec.bookmarks(listOf(Bookmark(big, "content://x/1", "Mix", "DJ", 60.5, 5, "Riot")))),
        1_766_700_000_000, "1.5.0")

    @Test fun thereAndBack() {
        assertEquals(full, BackupCodec.decode(BackupCodec.encode(full)))
    }

    @Test fun strangeFiles() {
        assertNull(BackupCodec.decode(""))
        assertNull(BackupCodec.decode("[1,2]"))
        assertNull(BackupCodec.decode("{\"a\":1}"))
        assertNull(BackupCodec.decode(BackupCodec.encode(full).dropLast(50)))
        assertNull(BackupCodec.decode(BackupCodec.encode(full.copy(playlists = emptyList()))))
        assertThrows(NewerBackupException::class.java) {
            BackupCodec.decode(BackupCodec.encode(full).replace("\"format\":1", "\"format\":2"))
        }
    }

    @Test fun onlyKnownSettingsOfTheRightType() {
        val s = BackupCodec.encode(full.copy(settings = mapOf("theme" to "dark", "evil" to "x", "asked_notifications" to true, "crossfade" to 99)))
            .replace("\"theme\":\"dark\"", "\"theme\":5,\"mono\":\"yes\",\"speed\":77")
        assertEquals(mapOf<String, Any>("crossfade" to 10, "speed" to 2f), BackupCodec.decode(s)!!.settings)
    }

    @Test fun movedFiles() {
        val gone = listOf(t(1, "A.mp3", 100), t(2, "b.mp3", 200), t(3, "set.flac", 300, 1, 0.0, 60.0), t(4, "set.flac", 300, 2, 60.0, 90.0))
        val fresh = listOf(t(11, "a.MP3", 100), t(12, "b.mp3", 999), t(13, "set.flac", 300, 1, 0.0, 60.0), t(14, "set.flac", 300, 2, 60.0, 90.0))
        assertEquals(mapOf(1L to 11L, 3L to 13L, 4L to 14L), relink(gone, fresh).mapValues { it.value.id })
        val s = Stats(listOf(1, 2, 11), mapOf(1L to PlayStat(2, 50), 11L to PlayStat(1, 90), 2L to PlayStat(3, 10)))
            .remap(mapOf(1L to 11L))
        assertEquals(listOf(11L, 2L), s.favorites)
        assertEquals(mapOf(11L to PlayStat(3, 90), 2L to PlayStat(3, 10)), s.plays)
    }

    @Test fun marks() {
        fun m(id: Long, pos: Double, name: String = "") = Bookmark(id, "u", "Mix", "DJ", pos, pos.toLong(), name)
        val all = listOf(m(1, 900.0, "C"), m(2, 5.0), m(1, 60.0, "A"), m(1, 300.0))
        val mine = marksOf(all, 1)
        assertEquals(listOf(60.0, 300.0, 900.0), mine.map { it.pos })
        assertNull(markAt(mine, 10.0))
        assertEquals("A", markAt(mine, 299.0)!!.name)
        assertEquals("C", markAt(mine, 4000.0)!!.name)
        assertEquals(0.5f, snapToMark(0.51f, listOf(0.1f, 0.5f), 0.02f))
        assertEquals(0.6f, snapToMark(0.6f, listOf(0.1f, 0.5f), 0.02f))
        assertEquals(0.6f, snapToMark(0.6f, emptyList(), 0.02f))
        // a bookmark of an older version has no name
        assertEquals("", Codec.bookmarks("""[{"id":1,"uri":"u","title":"t","artist":"a","pos":1.5,"at":2}]""").single().name)
        assertFalse(Codec.bookmarks(listOf(m(1, 1.0))).contains("name"))
    }

    @Test fun gestures() {
        assertEquals(Swipe.NEXT, swipeOf(-200f, 30f, 100f, 150f))
        assertEquals(Swipe.PREV, swipeOf(200f, 30f, 100f, 150f))
        assertEquals(Swipe.CLOSE, swipeOf(20f, 200f, 100f, 150f))
        assertEquals(Swipe.NONE, swipeOf(-60f, 0f, 100f, 150f))
        assertEquals(Swipe.NONE, swipeOf(0f, -300f, 100f, 150f))
        assertEquals(0.0, jumpTo(4.0, 300.0, -10.0), 0.0)
        assertEquals(110.0, jumpTo(100.0, 300.0, 10.0), 0.0)
        assertEquals(299.0, jumpTo(295.0, 300.0, 10.0), 0.0)
    }
}
