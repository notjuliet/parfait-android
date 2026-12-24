package social.parfait.kit

/**
 * How far down a list is, by how tall each thing scrolled past was as it went by: a list only says what's in sight, and
 * going by that alone, a tall post or a run of short ones would change how far down it seems. What went by unseen (a place
 * come back to) is taken to be as tall as what was in sight at the time, and stays so until it's seen.
 */
class ScrolledPast {
    /** Something in sight: where it is in the list, what it's known by there, and how much it adds to its height. */
    data class Seen(val index: Int, val key: Any, val height: Int)

    private val heights = HashMap<Int, Int>()
    private var before = emptyMap<Any, Int>()

    /** Whether there's more than this above the top of what's in sight, whose first is `first`, `offset` of it gone already. */
    fun isOver(enough: Int, first: Int, offset: Int, seen: List<Seen>): Boolean {
        if (seen.isEmpty()) return false
        note(seen)
        val usual = seen.sumOf { it.height } / seen.size
        var tall = offset
        var at = first
        while (at > 0 && tall <= enough) {
            at--
            tall += heights.getOrPut(at) { usual }
        }
        return tall > enough
    }

    private fun note(seen: List<Seen>) {
        // Put further down, or up, by what's come or gone above: all that's known goes with it.
        val moved = seen.firstNotNullOfOrNull { item -> before[item.key]?.let { item.index - it } } ?: 0
        if (moved != 0) {
            val were = heights.toMap()
            heights.clear()
            for ((index, height) in were) if (index + moved >= 0) heights[index + moved] = height
        }
        for (item in seen) heights[item.index] = item.height
        before = seen.associate { it.key to it.index }
    }
}
