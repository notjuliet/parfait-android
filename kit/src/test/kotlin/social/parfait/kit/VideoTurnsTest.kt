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
    fun onePlaysOnWhileAllOfItIsOnScreen() {
        val turns = VideoTurns()
        val played = mutableListOf<Any?>()
        for (down in 0..2400 step 10) {
            turns.scroll(down, feed)
            if (played.lastOrNull() != turns.playing) played += turns.playing
            // Others are wholly there from 300 on; the first is till 900.
            if (down <= 900) assertEquals("a", turns.playing, "$down down")
        }
        // Each in turn, none gone back to.
        assertEquals(listOf<Any?>("a", "b", "c"), played)
    }

    @Test
    fun onItsWayOffTheNearestTheMiddleTakesOverAndKeepsIt() {
        val turns = VideoTurns()
        turns.scroll(0, feed)
        turns.scroll(950, feed)
        assertEquals("b", turns.playing)
        // The first wholly there again: the one playing still is too.
        turns.scroll(850, feed)
        assertEquals("b", turns.playing)
        turns.scroll(250, feed)
        assertEquals("a", turns.playing)
    }

    @Test
    fun aBigOneStillNearestTheMiddlePlaysOn() {
        val turns = VideoTurns()
        val big = mapOf("a" to (500 to 1600), "b" to (2200 to 300))
        turns.scroll(0, big)
        // Its top gone, but most of what's looked at, with another wholly there at the foot.
        turns.scroll(550, big)
        assertEquals("a", turns.playing)
    }

    @Test
    fun oneHeardOrPlayedByHandKeepsItsTurnTillItsGone() {
        for (way in listOf<VideoTurns.(Any) -> Unit>({ sound(it, true) }, { byHand(it) })) {
            val turns = VideoTurns()
            turns.scroll(0, feed)
            turns.way("a")
            turns.scroll(1150, feed)
            assertEquals("a", turns.playing)
            turns.scroll(1250, feed)
            assertEquals("b", turns.playing)
            // Come back to, it's one like any other.
            turns.scroll(1150, feed)
            assertEquals("b", turns.playing)
        }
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
