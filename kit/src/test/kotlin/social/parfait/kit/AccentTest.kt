package social.parfait.kit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AccentTest {
    @Test
    fun goldIsExactlyAsTuned() {
        val gold = Accent.shades(Accent.GOLD)
        assertEquals(Accent.Both(0xE79D00, 0xDFB956), gold.gold)
        assertEquals(Accent.Both(0x8D6B33, 0xE5C370), gold.goldInk)
        assertEquals(Accent.Both(0xFBF3E3, 0x302B22), gold.bubble)
    }

    @Test
    fun aColourComesBackAsItWent() {
        for (hex in listOf(0xE79D00, 0x8D6B33, 0xFDFCFA, 0x131311, 0x4158BD, 0x000000, 0xFFFFFF)) {
            assertEquals(hex, Oklch.of(hex).hex, "0x%06X".format(hex))
        }
    }

    @Test
    fun wordsStayAsReadableAsTheGoldsInEveryHue() {
        val light = Oklch.contrast(Oklch.of(0x8D6B33), Oklch.of(0xFDFCFA))
        val dark = Oklch.contrast(Oklch.of(0xE5C370), Oklch.of(0x131311))
        for (hue in 0 until 360 step 10) {
            val ink = Accent.shades(hue.toDouble()).goldInk
            assertTrue(Oklch.contrast(Oklch.of(ink.light), Oklch.of(0xFDFCFA)) >= light - 0.05, "light at $hue°")
            assertTrue(Oklch.contrast(Oklch.of(ink.dark), Oklch.of(0x131311)) >= dark - 0.05, "dark at $hue°")
        }
    }

    @Test
    fun aHueAwayFromGoldIsThatHue() {
        val made = Oklch.of(Accent.shades(250.0).gold.light)
        assertEquals(250.0, made.h, 1.0)
    }

    @Test
    fun huesDifferTheShortWayRound() {
        assertEquals(-20.0, Oklch.difference(350.0, 10.0), 1e-9)
        assertEquals(20.0, Oklch.difference(10.0, 350.0), 1e-9)
        assertEquals(0.0, Oklch.difference(85.0, 85.0), 1e-9)
    }

    @Test
    fun aColoursHueIsReadOffItWhateverItsAlpha() {
        // The light gold leans warmer than the slider's gold, honey; the dark one a little cooler.
        assertEquals(75.2, Accent.hueOf(0xFFE79D00.toInt()), 0.1)
        assertEquals(88.3, Accent.hueOf(0xDFB956), 0.1)
    }

    @Test
    fun greysLeanTowardTheHueAsTheyDoTowardTheGold() {
        // At gold, exactly as tuned.
        assertEquals(0x131311, Accent.turned(0x131311, Accent.GOLD))
        // Elsewhere as light and as faint, only their warmth turned.
        for (grey in listOf(0xFDFCFA, 0x131311, 0x77746F, 0xE4E3DF)) {
            val tuned = Oklch.of(grey)
            val turned = Oklch.of(Accent.turned(grey, 250.0))
            assertTrue(kotlin.math.abs(tuned.l - turned.l) < 0.01, "lightness of ${grey.toString(16)}")
            assertTrue(kotlin.math.abs(tuned.c - turned.c) < 0.01, "chroma of ${grey.toString(16)}")
        }
        assertTrue(Accent.turned(0x77746F, 250.0) != 0x77746F)
    }
}
