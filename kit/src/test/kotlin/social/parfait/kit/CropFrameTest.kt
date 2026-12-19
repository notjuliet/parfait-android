package social.parfait.kit

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The crop frame, moved and resized as the web's cropper does it: the iOS app's tests, as they are there. */
class CropFrameTest {
    private val wide = 2000.0
    private val tall = 1000.0

    private fun near(a: Draft.Crop, b: Draft.Crop) =
        abs(a.x - b.x) < 1e-6 && abs(a.y - b.y) < 1e-6 && abs(a.width - b.width) < 1e-6 && abs(a.height - b.height) < 1e-6

    private fun crop(x: Double, y: Double, width: Double, height: Double) = Draft.Crop(x, y, width, height)

    @Test
    fun aShapeFitsAsLargeAsThePictureAllowsInItsMiddle() {
        // A square in a picture twice as wide as it's tall: all its height, half its width.
        assertTrue(near(CropFrame.fitted(1.0, wide, tall), crop(0.25, 0.0, 0.5, 1.0)))
        // Centred where it was, short of the edge.
        assertTrue(near(CropFrame.fitted(1.0, wide, tall, centerX = 0.9), crop(0.5, 0.0, 0.5, 1.0)))
        // 16:9 in it: all its width isn't possible, so all its height.
        val sixteen = CropFrame.fitted(16.0 / 9, wide, tall)
        assertTrue(abs(sixteen.height - 1) < 1e-6 && abs(sixteen.width * wide / (sixteen.height * tall) - 16.0 / 9) < 1e-6)
    }

    @Test
    fun movedItStaysOnThePicture() {
        val frame = crop(0.2, 0.2, 0.5, 0.5)
        assertTrue(near(CropFrame.moved(frame, 0.1, -0.1), crop(0.3, 0.1, 0.5, 0.5)))
        assertTrue(near(CropFrame.moved(frame, 1.0, -1.0), crop(0.5, 0.0, 0.5, 0.5)))
    }

    @Test
    fun freeACornerMovesTwoSidesAndTheOppositeCornerStays() {
        val frame = crop(0.2, 0.2, 0.5, 0.5)
        val grown = CropFrame.resized(frame, CropFrame.Handle.BOTTOM_RIGHT, 0.1, 0.2, null, wide, tall)
        assertTrue(near(grown, crop(0.2, 0.2, 0.6, 0.7)))
        val fromTopLeft = CropFrame.resized(frame, CropFrame.Handle.TOP_LEFT, -0.5, 0.1, null, wide, tall)
        // As far as the picture's edge, and no further.
        assertTrue(near(fromTopLeft, crop(0.0, 0.3, 0.7, 0.4)))
    }

    @Test
    fun freeASideMovesAloneAndNeverPastTheLeast() {
        val frame = crop(0.2, 0.2, 0.5, 0.5)
        val narrowed = CropFrame.resized(frame, CropFrame.Handle.RIGHT, -1.0, 0.0, null, wide, tall)
        // A twentieth of the longer side, 2000 pixels: 100 pixels, a twentieth of the width.
        assertTrue(near(narrowed, crop(0.2, 0.2, 0.05, 0.5)))
    }

    @Test
    fun withAShapeItKeepsItInThePicturesPixels() {
        val square = CropFrame.fitted(1.0, wide, tall)
        val shrunk = CropFrame.resized(square, CropFrame.Handle.BOTTOM_RIGHT, -0.25, 0.0, 1.0, wide, tall)
        assertTrue(abs(shrunk.width * wide - shrunk.height * tall) < 1e-6)
        assertTrue(abs(shrunk.x - 0.25) < 1e-6 && abs(shrunk.y) < 1e-6)
        // From a side, centred along it.
        val side = CropFrame.resized(square, CropFrame.Handle.LEFT, 0.25, 0.0, 1.0, wide, tall)
        assertTrue(abs(side.width * wide - side.height * tall) < 1e-6)
        assertTrue(abs(side.y + side.height / 2 - 0.5) < 1e-6 && abs(side.x + side.width - 0.75) < 1e-6)
    }

    @Test
    fun theWholePictureIsKnown() {
        assertTrue(CropFrame.isWhole(CropFrame.WHOLE))
        assertFalse(CropFrame.isWhole(crop(0.0, 0.0, 0.5, 1.0)))
    }
}
