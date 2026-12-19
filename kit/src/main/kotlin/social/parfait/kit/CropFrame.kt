package social.parfait.kit

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The frame a picture's cropped to, as the web's cropper moves it: as fractions of the picture, over the picture as it
 * was added ([Draft.Crop]'s x, y, width and height). Dragged inside, it moves; by a corner or a side, it's resized, the
 * side across from it staying; with a shape, it keeps it, in the picture's pixels. Never off the picture, nor smaller
 * than a twentieth of its longer side.
 */
object CropFrame {
    /** The whole picture. */
    val WHOLE = Draft.Crop(0.0, 0.0, 1.0, 1.0)

    /** The smallest a frame may be, as a fraction of the picture's longer side. */
    const val LEAST = 0.05

    /** What's held: a corner, moving two sides, or one side alone. */
    enum class Handle {
        TOP, BOTTOM, LEFT, RIGHT, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT;

        val movesLeft: Boolean get() = this == LEFT || this == TOP_LEFT || this == BOTTOM_LEFT
        val movesRight: Boolean get() = this == RIGHT || this == TOP_RIGHT || this == BOTTOM_RIGHT
        val movesTop: Boolean get() = this == TOP || this == TOP_LEFT || this == TOP_RIGHT
        val movesBottom: Boolean get() = this == BOTTOM || this == BOTTOM_LEFT || this == BOTTOM_RIGHT
    }

    /** A frame's width for a height, both fractions, keeping a shape (width over height) in a picture this many pixels. */
    internal fun width(height: Double, ratio: Double, width: Double, tall: Double): Double = height * tall * ratio / width

    /** A frame's height for a width, keeping a shape in pixels. */
    internal fun height(width: Double, ratio: Double, wide: Double, tall: Double): Double = width * wide / ratio / tall

    /** The largest frame of a shape, centred where given (the middle unless said), within a picture this many pixels. */
    fun fitted(ratio: Double, wide: Double, tall: Double, centerX: Double = 0.5, centerY: Double = 0.5): Draft.Crop {
        var w = 1.0
        var h = height(1.0, ratio, wide, tall)
        if (h > 1) {
            h = 1.0
            w = width(1.0, ratio, wide, tall)
        }
        return Draft.Crop(clamp(centerX - w / 2, 0.0, 1 - w), clamp(centerY - h / 2, 0.0, 1 - h), w, h)
    }

    /** The frame dragged by `dx`, `dy` (fractions of the picture), as far as the picture's edges. */
    fun moved(start: Draft.Crop, dx: Double, dy: Double): Draft.Crop =
        Draft.Crop(clamp(start.x + dx, 0.0, 1 - start.width), clamp(start.y + dy, 0.0, 1 - start.height), start.width, start.height)

    /**
     * The frame resized from `handle` dragged by `dx`, `dy`: each side held moving, as far as the picture's edge, the one
     * across from it staying. With a shape, from a corner as tall as the drag allows; from a side, the other way
     * following, centred on where it was.
     */
    fun resized(start: Draft.Crop, handle: Handle, dx: Double, dy: Double, ratio: Double?, wide: Double, tall: Double): Draft.Crop {
        val left = handle.movesLeft
        val right = handle.movesRight
        val top = handle.movesTop
        val bottom = handle.movesBottom
        val longer = max(wide, tall)
        val leastW = LEAST * longer / wide
        val leastH = LEAST * longer / tall
        val maxX = start.x + start.width
        val maxY = start.y + start.height
        val fixedX = if (left) maxX else start.x
        val fixedY = if (top) maxY else start.y
        val roomX = if (left) fixedX else 1 - fixedX
        val roomY = if (top) fixedY else 1 - fixedY
        var w = if (left || right) clamp((if (left) -dx else dx) + start.width, leastW, roomX) else start.width
        var h = if (top || bottom) clamp((if (top) -dy else dy) + start.height, leastH, roomY) else start.height
        if (ratio != null) {
            if ((left || right) && (top || bottom)) {
                // From a corner: the height following the width, then both shrunk to fit.
                h = height(w, ratio, wide, tall)
                if (h > roomY) {
                    h = roomY
                    w = width(h, ratio, wide, tall)
                }
            } else if (left || right) {
                // From a side: the other way follows, within the picture.
                h = min(1.0, height(w, ratio, wide, tall))
                w = width(h, ratio, wide, tall)
            } else {
                w = min(1.0, width(h, ratio, wide, tall))
                h = height(w, ratio, wide, tall)
            }
        }
        val midX = start.x + start.width / 2
        val midY = start.y + start.height / 2
        return Draft.Crop(
            if (left) fixedX - w else if (right) fixedX else clamp(midX - w / 2, 0.0, 1 - w),
            if (top) fixedY - h else if (bottom) fixedY else clamp(midY - h / 2, 0.0, 1 - h),
            w, h,
        )
    }

    /** Whether a frame takes in the whole picture, to within a hair. */
    fun isWhole(frame: Draft.Crop): Boolean =
        abs(frame.x) < 1e-4 && abs(frame.y) < 1e-4 && abs(frame.width - 1) < 1e-4 && abs(frame.height - 1) < 1e-4

    internal fun clamp(value: Double, low: Double, high: Double): Double = min(high, max(low, value))
}
