package com.ruf790.artcore.mobile.logic

import kotlin.random.Random

/**
 * The order the tracks of the playing playlist go in: as listed, or shuffled (the track that is playing first,
 * then the rest in a random order, each once). Indices are 0-based positions in the playlist.
 */
class Queue(val count: Int, shuffle: Boolean, start: Int, private val random: Random = Random.Default) {
    var shuffle: Boolean = shuffle
        private set
    private var order: IntArray = makeOrder(start)

    private fun makeOrder(first: Int): IntArray {
        if (count <= 0) return IntArray(0)
        if (!shuffle) return IntArray(count) { it }
        val rest = (0 until count).filter { it != first }.shuffled(random)
        return (listOf(first.coerceIn(0, count - 1)) + rest).toIntArray()
    }

    fun setShuffle(on: Boolean, current: Int) {
        if (on == shuffle) return
        shuffle = on
        order = makeOrder(current)
    }

    /**
     * The track after [current]: [auto] — the track ended by itself (repeat one plays it again);
     * null — nothing more to play (the end with repeat off).
     */
    fun next(current: Int, repeat: String, auto: Boolean): Int? {
        if (count <= 0) return null
        if (auto && repeat == "one") return current
        val pos = order.indexOf(current)
        if (pos in 0 until count - 1) return order[pos + 1]
        if (pos < 0) return order.firstOrNull()
        if (repeat == "off") return null
        if (shuffle) {                       // a new round, not starting with the track that just played
            order = makeOrder((0 until count).filter { it != current || count == 1 }.random(random))
        }
        return order[0]
    }

    fun prev(current: Int, repeat: String): Int? {
        if (count <= 0) return null
        val pos = order.indexOf(current)
        if (pos > 0) return order[pos - 1]
        if (pos < 0) return order.firstOrNull()
        return if (repeat == "all") order[count - 1] else current
    }

    /** What plays after [current] (for "Up next"), without changing anything. */
    fun peek(current: Int, repeat: String): Int? {
        if (count <= 0) return null
        if (repeat == "one") return current
        val pos = order.indexOf(current)
        if (pos in 0 until count - 1) return order[pos + 1]
        return if (repeat == "all" && !shuffle) order[0] else null
    }
}

fun nextRepeat(r: String): String = when (r) {
    "off" -> "all"
    "all" -> "one"
    else -> "off"
}

/** The sleep timer fades the music out over its last 20 seconds: the volume factor for the time left. */
fun sleepFade(leftMs: Long): Float = when {
    leftMs <= 0 -> 0f
    leftMs >= FADE_MS -> 1f
    else -> leftMs.toFloat() / FADE_MS
}

const val FADE_MS = 20_000L

/** The short fade of pause / resume / a new track. */
const val FADE_SHORT = 300L

/** "Prev": within the first 3 seconds the previous track, later the start of this one. */
fun prevRestarts(positionSec: Double): Boolean = positionSec > 3.0

/** Long tracks (mixes, live sets, audiobooks) start where they were left. */
fun remembersPosition(durationSec: Double): Boolean = durationSec >= 20 * 60

/** What a swipe over the cover means. */
enum class Swipe { NONE, NEXT, PREV, CLOSE }

/** [dx], [dy] — how far the finger went, px; [side] and [down] — how far it must go. The longer way counts. */
fun swipeOf(dx: Float, dy: Float, side: Float, down: Float): Swipe = when {
    kotlin.math.abs(dx) >= kotlin.math.abs(dy) -> if (dx <= -side) Swipe.NEXT else if (dx >= side) Swipe.PREV else Swipe.NONE
    dy >= down -> Swipe.CLOSE
    else -> Swipe.NONE
}

/** The place after a jump of [by] seconds: not before the start, not past the last second. */
fun jumpTo(position: Double, duration: Double, by: Double): Double {
    val to = (position + by).coerceAtLeast(0.0)
    return if (duration > 1.0) to.coerceAtMost(duration - 1.0) else to
}
