package social.parfait.kit

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VideoTurnsTest {
    private val screen = 2400f

    /** Videos down a page, by where each starts and how tall it is, as they're placed so far down it. */
    private fun VideoTurns.scroll(down: Int, videos: Map<String, Pair<Int, Int>>) {
        for ((video, at) in videos) {
            val top = (at.first - down).toFloat().coerceIn(0f, screen)
            val foot = (at.first + at.second - down).toFloat().coerceIn(0f, screen)
            place(video, (foot - top) / at.second, abs((top + foot) / 2 - screen / 2))
        }
    }

    private val feed = mapOf("a" to (900 to 700), "b" to (2000 to 700), "c" to (3100 to 700))

    @Test
    fun onePlaysOnUntilItsMostlyOffTheScreen() {
        val turns = VideoTurns()
        val played = mutableListOf<Any?>()
        for (down in 0..2400 step 10) {
            turns.scroll(down, feed)
            if (played.lastOrNull() != turns.playing) played += turns.playing
            // Others are wholly there from 300 on; three fifths of the first are till 1180.
            if (down <= 1180) assertEquals("a", turns.playing, "$down down")
        }
        // Each in turn, none gone back to.
        assertEquals(listOf<Any?>("a", "b", "c"), played)
    }

    @Test
    fun mostlyOffTheNextTakesOverAndKeepsItOnTheWayBack() {
        val turns = VideoTurns()
        turns.scroll(0, feed)
        turns.scroll(1200, feed)
        assertEquals("b", turns.playing)
        // The first wholly there again: the one playing still is too, and then mostly.
        turns.scroll(850, feed)
        turns.scroll(250, feed)
        assertEquals("b", turns.playing)
        turns.scroll(0, feed)
        assertEquals("a", turns.playing)
    }

    @Test
    fun ofThoseStillThereTheNearestTheMiddleTakesOver() {
        val turns = VideoTurns()
        val small = mapOf("a" to (0 to 600), "b" to (700 to 600), "c" to (1400 to 600))
        turns.scroll(0, small.minus("b").minus("c"))
        turns.scroll(0, small)
        assertEquals("a", turns.playing)
        for (down in 10..300 step 10) turns.scroll(down, small)
        assertEquals("c", turns.playing)
    }

    @Test
    fun oneThatCantPlayLetsAnotherTillItsBeenLeft() {
        val turns = VideoTurns()
        turns.scroll(0, feed)
        turns.scroll(300, feed)
        // Not its turn, it's no matter yet.
        turns.cantPlay("b")
        assertEquals("a", turns.playing)
        turns.cantPlay("a")
        assertEquals("b", turns.playing)
        turns.cantPlay("b")
        turns.scroll(300, feed)
        assertNull(turns.playing)
        // Tapped, or come back to, it's tried again.
        turns.byHand("a")
        turns.scroll(300, feed)
        assertEquals("a", turns.playing)
        turns.leave("b")
        turns.scroll(1300, feed)
        assertEquals("b", turns.playing)
    }

    @Test
    fun playedByHandItTakesOverEvenPartlyThere() {
        val turns = VideoTurns()
        turns.place("a", 1f, 0f)
        turns.place("b", 0.4f, 1000f)
        assertEquals("a", turns.playing)
        turns.byHand("b")
        turns.place("a", 1f, 0f)
        turns.place("b", 0.4f, 1000f)
        assertEquals("b", turns.playing)
        turns.place("b", 0f, 1200f)
        assertEquals("a", turns.playing)
        turns.leave("a")
        assertNull(turns.playing)
    }
}
