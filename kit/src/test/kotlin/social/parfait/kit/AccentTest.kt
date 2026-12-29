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

    /** What the web's own code makes of each, light and dark: mark, bubble, paper, raised. */
    @Test
    fun marksAndGroundsAreAsOnTheWebInAnyHue() {
        val theirs = mapOf(
            60.0 to listOf(0xF89039 to 0xF8AA65, 0xFFEEE2 to 0x352A22, 0xFEFBF8 to 0x151310, 0xF7F3EF to 0x211E1B),
            100.0 to listOf(0xCEAB00 to 0xCEC15A, 0xF6F3E0 to 0x2F2C21, 0xFCFCF9 to 0x131311, 0xF4F4F0 to 0x1F1F1B),
            250.0 to listOf(0x67B3FF to 0x89C3FF, 0xE6F2FF to 0x242E39, 0xF8FCFF to 0x111418, 0xEFF4F9 to 0x1C1F23),
            307.0 to listOf(0xC891FB to 0xD3A8FD, 0xF5ECFF to 0x302A37, 0xFCFAFE to 0x151317, 0xF4F2F8 to 0x201E22),
        )
        for ((hue, colours) in theirs) {
            val made = Accent.shades(hue)
            val ours = listOf(
                made.gold.light to made.gold.dark, made.bubble.light to made.bubble.dark,
                Accent.ground(0xFDFCFA, hue) to Accent.ground(0x131311, hue), Accent.ground(0xF5F4F1, hue) to Accent.ground(0x1F1E1C, hue),
            )
            fun List<Pair<Int, Int>>.said() = map { (light, dark) -> "%06X %06X".format(light, dark) }
            assertEquals(colours.said(), ours.said(), "at $hue°")
        }
    }

    private fun contrast(one: Int, other: Int) = Oklch.contrast(Oklch.of(one), Oklch.of(other))

    @Test
    fun wordsStayAsReadableAsTheGoldsInEveryHue() {
        for (hue in (0 until 360 step 5).map { it.toDouble() }) {
            fun paper(light: Boolean) = if (light) 0xFDFCFA else 0x131311
            for (light in listOf(true, false)) {
                val on = paper(light)
                val made = Accent.shades(hue)
                val words = if (light) made.goldInk.light else made.goldInk.dark
                val bubble = if (light) made.bubble.light else made.bubble.dark
                // Links, on the page and in your bubbles.
                assertTrue(contrast(words, Accent.ground(on, hue)) >= 4.5, "links at $hue°, light $light")
                assertTrue(
                    contrast(words, bubble) >= (if (light) contrast(0x8D6B33, 0xFBF3E3) else contrast(0xE5C370, 0x302B22)) - 0.05,
                    "links in bubbles at $hue°, light $light",
                )
                // The ink and greys on the page, then on what's raised off it and what floats over it, which they aren't made for.
                val greys = if (light) listOf(0x151411, 0x5D5A56, 0x77746F) else listOf(0xE6E4E0, 0xA5A39D, 0x8A8883)
                val others = if (light) listOf(0xF5F4F1, 0xFFFFFF) else listOf(0x1F1E1C, 0x2C2B28)
                for (grey in greys) {
                    val turned = Accent.grey(grey, hue, on)
                    assertTrue(contrast(turned, Accent.ground(on, hue)) >= contrast(grey, on) - 0.05, "grey %06X at $hue°".format(grey))
                    for (other in others) assertTrue(
                        contrast(turned, Accent.ground(other, hue, asFaintAs = if (other == 0x2C2B28) on else other)) >= contrast(grey, other) * 0.95, "grey %06X on %06X at $hue°".format(grey, other),
                    )
                }
            }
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
    fun aHueComesThroughThePaperAndGreysMoreThanTheGoldDoes() {
        // At gold, exactly as tuned.
        assertEquals(0x131311, Accent.ground(0x131311, Accent.GOLD))
        assertEquals(0x77746F, Accent.grey(0x77746F, Accent.GOLD, on = 0xFDFCFA))
        // White stays white: it has no lean to turn.
        assertEquals(0xFFFFFF, Accent.ground(0xFFFFFF, 250.0))
        // Coming on with the distance from gold: no step just off it.
        assertTrue(kotlin.math.abs(Oklch.of(Accent.ground(0x131311, 86.0)).c - Oklch.of(0x131311).c) < 0.002)
        val page = Oklch.of(Accent.ground(0x131311, 250.0)).c
        assertTrue(page > 1.5 * Oklch.of(0x131311).c)
        // What floats over a page: lighter than it, but no bluer.
        val floats = Oklch.of(Accent.ground(0x2C2B28, 250.0, asFaintAs = 0x131311))
        assertEquals(page, floats.c, 0.002)
        assertTrue(floats.l > Oklch.of(0x2C2B28).l)
        assertEquals(0x2C2B28, Accent.ground(0x2C2B28, Accent.GOLD, asFaintAs = 0x131311))
    }
}
