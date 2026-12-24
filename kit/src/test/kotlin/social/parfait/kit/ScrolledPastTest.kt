package social.parfait.kit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScrolledPastTest {
    private val screen = 2400

    /** Posts as Discover had them, whose heights made the way back up come, go and come again. */
    private val posts = listOf(326, 1149, 1390, 1067, 930, 996, 1434, 267, 1099, 383, 442, 585, 585, 2158, 1058, 441, 700, 700, 700, 700)

    /** What's in sight so far down some posts: the first's place, how much of it's gone, and all of them. */
    private fun at(down: Int, heights: List<Int> = posts, key: (Int) -> Any = { it }): Triple<Int, Int, List<ScrolledPast.Seen>> {
        var top = 0
        val seen = mutableListOf<ScrolledPast.Seen>()
        var first = -1
        var offset = 0
        for ((index, height) in heights.withIndex()) {
            if (top + height > down && top < down + screen) {
                if (first < 0) {
                    first = index
                    offset = down - top
                }
                seen += ScrolledPast.Seen(index, key(index), height)
            }
            top += height
        }
        return Triple(first, offset, seen)
    }

    private fun ScrolledPast.isOver(place: Triple<Int, Int, List<ScrolledPast.Seen>>) = isOver(2 * screen, place.first, place.second, place.third)

    @Test
    fun overOnceAndForGoodGoingDown() {
        val past = ScrolledPast()
        for (down in 0..10_000 step 50) assertEquals(down > 2 * screen, past.isOver(at(down)), "$down down")
        for (down in 10_000 downTo 0 step 50) assertEquals(down > 2 * screen, past.isOver(at(down)), "back at $down")
    }

    @Test
    fun steadyFromAPlaceComeBackTo() {
        // Nothing above ever seen: taken as it first looked, whatever's in sight since.
        val past = ScrolledPast()
        val turns = (3_600..10_000 step 50).map { past.isOver(at(it)) }.zipWithNext().count { (was, now) -> was != now }
        assertTrue(turns <= 1)
        assertTrue(past.isOver(at(10_000)))
    }

    @Test
    fun knownStillOnceMoreHasComeAbove() {
        val past = ScrolledPast()
        for (down in 0..4_500 step 50) past.isOver(at(down) { "post $it" })
        assertFalse(past.isOver(at(4_500) { "post $it" }))
        // Two more at the top, the same posts in sight: those two taken to be as tall as what's in sight.
        val more = listOf(300, 300) + posts
        assertTrue(past.isOver(at(4_500 + 600, more) { if (it < 2) "new $it" else "post ${it - 2}" }))
        // Gone again.
        assertFalse(past.isOver(at(4_500) { "post $it" }))
    }

    @Test
    fun notAtTheTopOrWithNothing() {
        assertFalse(ScrolledPast().isOver(100, 0, 0, emptyList()))
        assertFalse(ScrolledPast().isOver(at(0)))
        // One thing taller than that by itself.
        assertTrue(ScrolledPast().isOver(4_800, 0, 5_000, listOf(ScrolledPast.Seen(0, "tall", 9_000))))
    }
}
