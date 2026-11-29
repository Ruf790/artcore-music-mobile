package com.ruf790.artcore.mobile

import com.ruf790.artcore.mobile.logic.FAVORITES
import com.ruf790.artcore.mobile.logic.MOST_PLAYED
import com.ruf790.artcore.mobile.logic.RECENT
import com.ruf790.artcore.mobile.logic.Stats
import com.ruf790.artcore.mobile.logic.Track
import com.ruf790.artcore.mobile.logic.bucketOf
import com.ruf790.artcore.mobile.logic.countsAsPlayed
import com.ruf790.artcore.mobile.logic.isVirtual
import com.ruf790.artcore.mobile.logic.virtualTracks
import com.ruf790.artcore.mobile.logic.waveSlice
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsTest {
    private fun t(id: Long) = Track(id, "content://x/$id", "T$id")

    @Test fun favorites() {
        var s = Stats()
        s = s.toggleFavorite(1).toggleFavorite(2)
        assertEquals(listOf(2L, 1L), s.favorites)            // newest first
        s = s.toggleFavorite(1)
        assertEquals(listOf(2L), s.favorites)
    }

    @Test fun plays() {
        val s = Stats().played(1, 100).played(2, 200).played(1, 300).played(3, 250).played(3, 260)
        assertEquals(2, s.plays[1]!!.count)
        assertEquals(300L, s.plays[1]!!.last)
        val all = listOf(t(1), t(2), t(3))
        assertEquals(listOf(1L, 3L, 2L), virtualTracks(RECENT, s, all).map { it.id })
        // 1 and 3 twice each: the one played last first
        assertEquals(listOf(1L, 3L, 2L), virtualTracks(MOST_PLAYED, s, all).map { it.id })
        assertEquals(listOf(1L, 2L), virtualTracks(RECENT, s.forget(3), all).map { it.id })
        assertTrue(s.clearHistory().plays.isEmpty())
        // a track no longer in any playlist is left out
        assertEquals(listOf(1L, 2L), virtualTracks(MOST_PLAYED, s, listOf(t(1), t(2))).map { it.id })
        assertEquals(listOf(2L), virtualTracks(FAVORITES, Stats(listOf(9, 2)), all).map { it.id })
        assertTrue(isVirtual(FAVORITES) && isVirtual(RECENT) && isVirtual(MOST_PLAYED) && !isVirtual(0))
    }

    @Test fun json() {
        val s = Stats(listOf(5, 3), mapOf(5L to com.ruf790.artcore.mobile.logic.PlayStat(4, 1700000000000)))
        assertEquals(s, Stats.decode(s.encode()))
        assertEquals(Stats(), Stats.decode("garbage"))
        assertEquals(Stats(), Stats.decode(null))
    }

    @Test fun counting() {
        assertFalse(countsAsPlayed(5.0, 8.0))                // under 10 s never
        assertTrue(countsAsPlayed(150.0, 300.0))             // half
        assertFalse(countsAsPlayed(149.0, 300.0))
        assertTrue(countsAsPlayed(240.0, 3600.0))            // 4 minutes of a long mix
        assertFalse(countsAsPlayed(20.0, 0.0))
        assertTrue(countsAsPlayed(30.0, 0.0))
    }

    @Test fun slices() {
        val peaks = FloatArray(100) { it / 100f }
        val whole = waveSlice(peaks, 100.0, 0.0, 0.0, 10)
        assertEquals(10, whole.size)
        assertEquals(1f, whole.last(), 0f)                    // scaled to the loudest
        assertTrue(whole.toList() == whole.sorted())          // rising stays rising
        val part = waveSlice(peaks, 100.0, 20.0, 40.0, 4)     // a CUE track, 20…40 s
        assertArrayEquals(floatArrayOf(24f / 39, 29f / 39, 34f / 39, 1f), part, 0.001f)
        assertEquals(0, waveSlice(FloatArray(0), 1.0, 0.0, 0.0, 5).size)
        assertEquals(0, bucketOf(0, 1_000_000, 100))
        assertEquals(50, bucketOf(500_000, 1_000_000, 100))
        assertEquals(99, bucketOf(2_000_000, 1_000_000, 100))
    }
}
