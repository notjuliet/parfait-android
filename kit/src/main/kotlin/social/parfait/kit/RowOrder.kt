package social.parfait.kit

import kotlin.math.abs

/** A row of things each as wide as it is, one of them held and slid along it. */
object RowOrder {
    /**
     * Where among the `others`, by their widths, the one held goes, `held` wide and its middle at `middle`: the place whose own
     * middle is nearest. The same wherever the others stand just now, so it never goes back and forth between two.
     */
    fun place(others: List<Float>, held: Float, gap: Float, middle: Float): Int {
        var start = 0f
        val starts = listOf(0f) + others.map { width -> start += width + gap; start }
        return starts.indices.minBy { abs(starts[it] + held / 2 - middle) }
    }
}
