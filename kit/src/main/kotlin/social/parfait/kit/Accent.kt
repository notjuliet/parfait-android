package social.parfait.kit

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The accent, as the iOS app has it: one hue, from which its three colours are made, the mark (likes, dots, toggles), the
 * words (links, mentions, tags) and your chat bubbles, each in light and dark. Each keeps the lightness and strength
 * parfait's gold has for it, so any hue sits in the palette as the gold does, and the words stay as readable on paper as
 * the gold's.
 */
object Accent {
    /** Parfait's own gold, where the hue starts: the web's, in OKLCH, as the slider shows it. */
    const val GOLD = 85.0

    /** The paper the words are read on, in light and dark. */
    private const val PAPER_LIGHT = 0xFDFCFA
    private const val PAPER_DARK = 0x131311

    /** A colour in light and in dark, each as 0xRRGGBB. */
    data class Both(val light: Int, val dark: Int)

    /** The three colours of one hue. */
    data class Shades(val gold: Both, val goldInk: Both, val bubble: Both)

    fun shades(hue: Double): Shades = Shades(
        gold = made(hue, 0xE79D00, 0xDFB956),
        goldInk = made(hue, 0x8D6B33, 0xE5C370, readable = true),
        bubble = made(hue, 0xFBF3E3, 0x302B22),
    )

    /**
     * The gold's own colour at gold, exactly as tuned; elsewhere its lightness and strength in the hue (as strong as the
     * screen can show it there). Words are kept at least as far from the paper as the gold's are, darker in light and
     * lighter in dark if need be.
     */
    fun made(hue: Double, light: Int, dark: Int, readable: Boolean = false): Both {
        if (hue == GOLD) return Both(light, dark)
        return Both(shade(hue, light, turned(PAPER_LIGHT, hue), readable), shade(hue, dark, turned(PAPER_DARK, hue), readable))
    }

    /**
     * A grey of the gold's (the paper, the ink, the greys between), its faint lean turned from the gold to the hue by as
     * much as the accent is: as light and as faint, so only its warmth changes, as the iOS app turns them. The gold's own
     * as tuned.
     */
    fun turned(grey: Int, hue: Double): Int {
        if (hue == GOLD) return grey
        val tuned = Oklch.of(grey)
        return Oklch(tuned.l, tuned.c, tuned.h + Oklch.difference(hue, GOLD)).inGamut.hex
    }

    private fun shade(hue: Double, colour: Int, paper: Int, readable: Boolean): Int {
        val tuned = Oklch.of(colour)
        // Each of the gold's colours leans a little warmer or cooler than the slider's gold, honey in light; near gold it
        // keeps its lean, so the hue moves smoothly off it, and further away it's the hue itself, so 307° is 307°.
        val off = Oklch.difference(hue, GOLD)
        val lean = Oklch.difference(tuned.h, GOLD) * max(0.0, 1 - abs(off) / 40)
        var made = Oklch(tuned.l, tuned.c, hue + lean).inGamut
        if (!readable) return made.hex
        val ground = Oklch.of(paper)
        val wanted = Oklch.contrast(tuned, ground)
        val darker = ground.l > tuned.l
        var steps = 0
        while (Oklch.contrast(made, ground) < wanted && steps < 60) {
            made = Oklch(made.l + if (darker) -0.005 else 0.005, tuned.c, made.h).inGamut
            steps++
        }
        return made.hex
    }

    /** The hue a colour has, as the accent takes it: Android's own accent, say. */
    fun hueOf(rgb: Int): Double = Oklch.of(rgb and 0xFFFFFF).h
}

/**
 * A colour as OKLCH has it: lightness 0 to 1, chroma (how strong), and hue in degrees. Its lightness is as the eye sees
 * it, the same at any hue, so a hue can change and the rest stay.
 */
class Oklch(val l: Double, val c: Double, h: Double) {
    val h: Double = ((h % 360) + 360) % 360

    /** Red, green and blue, before the screen's curve: what light is mixed. */
    private val linear: Triple<Double, Double, Double>
        get() {
            val angle = h * Math.PI / 180
            val a = c * cos(angle)
            val b = c * sin(angle)
            val l = (this.l + 0.3963377774 * a + 0.2158037573 * b).pow(3)
            val m = (this.l - 0.1055613458 * a - 0.0638541728 * b).pow(3)
            val s = (this.l - 0.0894841775 * a - 1.2914855480 * b).pow(3)
            return Triple(
                4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
                -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
                -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s,
            )
        }

    private val fits: Boolean
        get() {
            val (r, g, b) = linear
            return listOf(r, g, b).all { it >= -0.0001 && it <= 1.0001 }
        }

    /** As strong as the screen can show it at this lightness and hue, no stronger: past that a colour would clip, and shift in hue as it did. */
    val inGamut: Oklch
        get() {
            if (fits) return this
            var low = 0.0
            var high = c
            repeat(24) {
                val mid = (low + high) / 2
                if (Oklch(l, mid, h).fits) low = mid else high = mid
            }
            return Oklch(l, low, h)
        }

    /** As 0xRRGGBB. */
    val hex: Int
        get() {
            fun channel(value: Double): Int {
                val clamped = min(1.0, max(0.0, value))
                val curved = if (clamped <= 0.0031308) 12.92 * clamped else 1.055 * clamped.pow(1 / 2.4) - 0.055
                return (curved * 255).roundToInt()
            }
            val (r, g, b) = linear
            return (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
        }

    /** How bright it is to the eye, for contrast, as WCAG reckons it. */
    private val luminance: Double
        get() {
            val (r, g, b) = linear
            return 0.2126 * r.coerceIn(0.0, 1.0) + 0.7152 * g.coerceIn(0.0, 1.0) + 0.0722 * b.coerceIn(0.0, 1.0)
        }

    companion object {
        /** A colour as 0xRRGGBB. */
        fun of(hex: Int): Oklch {
            fun linear(shift: Int): Double {
                val value = ((hex shr shift) and 0xFF) / 255.0
                return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
            }
            val r = linear(16)
            val g = linear(8)
            val b = linear(0)
            val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
            val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
            val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
            val a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
            val bb = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
            return Oklch(0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s, sqrt(a * a + bb * bb), atan2(bb, a) * 180 / Math.PI)
        }

        fun contrast(one: Oklch, other: Oklch): Double {
            val a = one.luminance
            val b = other.luminance
            return (max(a, b) + 0.05) / (min(a, b) + 0.05)
        }

        /** From one hue to another the short way round, in degrees, -180 to 180. */
        fun difference(hue: Double, from: Double): Double {
            val turn = (hue - from) % 360
            return if (turn > 180) turn - 360 else if (turn < -180) turn + 360 else turn
        }
    }
}
