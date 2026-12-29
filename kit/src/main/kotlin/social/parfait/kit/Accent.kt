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
 * The accent, as the web and the iOS app have it: one hue, from which its three colours are made, the mark (likes, dots, toggles), the
 * words (links, mentions, tags) and your chat bubbles, each in light and dark. Marks and words keep the lightness and
 * strength parfait's gold has for them, so any hue sits in the palette as the gold does, and the words stay as readable as
 * the gold's. The paper, ink and greys turn with it: they lean faintly toward the gold, and toward a hue chosen instead, a
 * little further, so they never look yellow beside it. As little further as on the web: at the iOS app's strength, twice
 * that, it's the page that's blue, say, not the accent.
 */
object Accent {
    /** Parfait's own gold, where the hue starts: the web's, in OKLCH, as the slider shows it. */
    const val GOLD = 85.0

    /** A colour in light and in dark, each as 0xRRGGBB. */
    data class Both(val light: Int, val dark: Int)

    /** The three colours of one hue. */
    data class Shades(val gold: Both, val goldInk: Both, val bubble: Both)

    fun shades(hue: Double): Shades {
        val bubble = Both(bubble(0xFBF3E3, hue), bubble(0x302B22, hue))
        return Shades(
            gold = Both(mark(0xE79D00, hue), mark(0xDFB956, hue)),
            // Read in your bubbles as well as on the page, which is further from it.
            goldInk = Both(words(0x8D6B33, hue, on = 0xFBF3E3, now = bubble.light), words(0xE5C370, hue, on = 0x302B22, now = bubble.dark)),
            bubble = bubble,
        )
    }

    /** A mark: the gold's lightness and strength in the hue, as strong as the screen can show it there. The gold's own at gold, exactly as tuned. */
    fun mark(gold: Int, hue: Double): Int {
        if (away(hue) == 0.0) return gold
        val tuned = Oklch.of(gold)
        return Oklch(tuned.l, tuned.c, turned(tuned, hue)).inGamut.hex
    }

    /**
     * What's under the words: the paper, what's raised off it, a line. Faintly gold at gold, as the web's are; a hue chosen is
     * let through a little more, and more again in dark, where as little of it isn't seen. A shade off white, or off black, for
     * it to show in. It comes on with the distance from gold, so there's no step off it. `asFaintAs`: with no more
     * of the hue than that one has, for what floats over a page, which would stand out from it as bluer, say, not only lighter.
     */
    fun ground(gold: Int, hue: Double, asFaintAs: Int = gold): Int =
        if (Oklch.of(gold).l < 0.5) through(gold, hue, stronger = 2.2, off = 0.0035, asFaintAs) else through(gold, hue, stronger = 2.0, off = -0.003, asFaintAs)

    /**
     * Your own bubbles: stronger as the page under them is, and theirs beside them, so they stand as far apart from both as the
     * gold's do.
     */
    private fun bubble(gold: Int, hue: Double): Int = through(gold, hue, stronger = 1.4, off = if (Oklch.of(gold).l < 0.5) 0.005 else -0.01)

    /** A grey for words on a ground of the gold's (`on`): its lean comes through as its paper's does. */
    fun grey(gold: Int, hue: Double, on: Int): Int = words(gold, hue, on, ground(on, hue), stronger = 2.0)

    /** How far round a hue is from the gold, 0 to 1: all the way from 40° off it. */
    private fun away(hue: Double): Double = min(1.0, abs(Oklch.difference(hue, GOLD)) / 40)

    /**
     * The hue one of the gold's colours has in another. Each leans a little warmer or cooler than the slider's gold, honey in
     * light; near gold it keeps its lean, so the hue moves smoothly off it, and further away it's the hue itself, so 307° is
     * 307°.
     */
    private fun turned(tuned: Oklch, hue: Double): Double = hue + Oklch.difference(tuned.h, GOLD) * (1 - away(hue))

    /**
     * One of the gold's grounds with more of the hue let through: that many times as strong, and that much lighter or darker,
     * once it's all the way off the gold. White has no lean to let through, and stays white.
     */
    private fun through(gold: Int, hue: Double, stronger: Double, off: Double, asFaintAs: Int = gold): Int {
        val away = away(hue)
        val tuned = Oklch.of(gold)
        if (away == 0.0 || tuned.c < 0.0001) return gold
        val strength = tuned.c + (Oklch.of(asFaintAs).c * stronger - tuned.c) * away
        return Oklch(tuned.l + off * away, strength, turned(tuned, hue)).inGamut.hex
    }

    /**
     * Words, on a ground of the gold's, both in the hue (the ground as it is `now`): at least as far from it as the gold's are
     * from theirs, darker in light and lighter in dark if need be.
     */
    private fun words(gold: Int, hue: Double, on: Int, now: Int, stronger: Double = 1.0): Int {
        val away = away(hue)
        if (away == 0.0) return gold
        val tuned = Oklch.of(gold)
        val under = Oklch.of(now)
        val wanted = Oklch.contrast(tuned, Oklch.of(on))
        val strength = tuned.c * (1 + (stronger - 1) * away)
        val step = if (under.l > tuned.l) -0.005 else 0.005
        var made = Oklch(tuned.l, strength, turned(tuned, hue)).inGamut
        var steps = 0
        while (Oklch.contrast(made, under) < wanted && steps < 60) {
            made = Oklch(made.l + step, strength, made.h).inGamut
            steps++
        }
        return made.hex
    }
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
