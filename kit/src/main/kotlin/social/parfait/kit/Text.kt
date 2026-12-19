package social.parfait.kit

import java.text.BreakIterator
import java.util.regex.Pattern

/** Text as people read it: characters as they see them, not as they're stored. */
object Text {
    /** The characters a reader sees (grapheme clusters): an emoji with its skin tone is one. */
    fun graphemes(text: String): List<String> {
        val breaks = BreakIterator.getCharacterInstance()
        breaks.setText(text)
        val found = mutableListOf<String>()
        var start = breaks.first()
        var end = breaks.next()
        while (end != BreakIterator.DONE) {
            found += text.substring(start, end)
            start = end
            end = breaks.next()
        }
        return found
    }

    /** How many characters a reader counts. */
    fun count(text: String): Int {
        val breaks = BreakIterator.getCharacterInstance()
        breaks.setText(text)
        var count = 0
        while (breaks.next() != BreakIterator.DONE) count++
        return count
    }

    /** Unicode's White_Space. */
    fun isWhitespace(scalar: Int): Boolean = scalar in 0x09..0x0D || scalar == 0x20 || scalar == 0x85 || scalar == 0xA0 ||
        scalar == 0x1680 || scalar in 0x2000..0x200A || scalar == 0x2028 || scalar == 0x2029 || scalar == 0x202F ||
        scalar == 0x205F || scalar == 0x3000

    /** Letters, as a character is one. */
    fun isLetter(scalar: Int): Boolean = Character.isLetter(scalar)

    /** A number of any kind: digits, numerals, fractions. */
    fun isNumber(scalar: Int): Boolean = when (Character.getType(scalar).toByte()) {
        Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER -> true
        else -> false
    }

    /**
     * An emoji's picture, or part of one (Unicode's Emoji and Emoji_Modifier properties, as far as they go
     * past ASCII): the blocks emoji are drawn from, and the older symbols that are emoji too.
     */
    fun isEmoji(scalar: Int): Boolean = scalar > 0x7F && (
        scalar == 0xA9 || scalar == 0xAE || scalar == 0x203C || scalar == 0x2049 || scalar == 0x2122 || scalar == 0x2139 ||
            scalar in 0x2194..0x2199 || scalar in 0x21A9..0x21AA || scalar in 0x231A..0x231B || scalar == 0x2328 ||
            scalar == 0x23CF || scalar in 0x23E9..0x23F3 || scalar in 0x23F8..0x23FA || scalar == 0x24C2 ||
            scalar in 0x25AA..0x25AB || scalar == 0x25B6 || scalar == 0x25C0 || scalar in 0x25FB..0x25FE ||
            scalar in 0x2600..0x2604 || scalar == 0x260E || scalar == 0x2611 || scalar in 0x2614..0x2615 || scalar == 0x2618 ||
            scalar == 0x261D || scalar == 0x2620 || scalar in 0x2622..0x2623 || scalar == 0x2626 || scalar == 0x262A ||
            scalar in 0x262E..0x262F || scalar in 0x2638..0x263A || scalar == 0x2640 || scalar == 0x2642 ||
            scalar in 0x2648..0x2653 || scalar in 0x265F..0x2660 || scalar == 0x2663 || scalar in 0x2665..0x2666 ||
            scalar == 0x2668 || scalar == 0x267B || scalar in 0x267E..0x267F || scalar in 0x2692..0x2697 || scalar == 0x2699 ||
            scalar in 0x269B..0x269C || scalar in 0x26A0..0x26A1 || scalar == 0x26A7 || scalar in 0x26AA..0x26AB ||
            scalar in 0x26B0..0x26B1 || scalar in 0x26BD..0x26BE || scalar in 0x26C4..0x26C5 || scalar == 0x26C8 ||
            scalar in 0x26CE..0x26CF || scalar == 0x26D1 || scalar == 0x26D3 || scalar == 0x26D4 || scalar in 0x26E9..0x26EA ||
            scalar in 0x26F0..0x26F5 || scalar in 0x26F7..0x26FA || scalar == 0x26FD || scalar == 0x2702 || scalar == 0x2705 ||
            scalar in 0x2708..0x270D || scalar == 0x270F || scalar == 0x2712 || scalar == 0x2714 || scalar == 0x2716 ||
            scalar == 0x271D || scalar == 0x2721 || scalar == 0x2728 || scalar in 0x2733..0x2734 || scalar == 0x2744 ||
            scalar == 0x2747 || scalar == 0x274C || scalar == 0x274E || scalar in 0x2753..0x2755 || scalar == 0x2757 ||
            scalar in 0x2763..0x2764 || scalar in 0x2795..0x2797 || scalar == 0x27A1 || scalar == 0x27B0 || scalar == 0x27BF ||
            scalar in 0x2934..0x2935 || scalar in 0x2B05..0x2B07 || scalar in 0x2B1B..0x2B1C || scalar == 0x2B50 ||
            scalar == 0x2B55 || scalar == 0x3030 || scalar == 0x303D || scalar == 0x3297 || scalar == 0x3299 ||
            scalar in 0x1F000..0x1FAFF
        )
}

/**
 * Patterns as ParfaitKit's were read on iOS (by ICU): `\s`, `\w`, `\d` and `\b` by Unicode, not ASCII alone.
 * Android's own regular expressions are ICU's already; on a computer, Java's are asked to read them so.
 */
internal fun pattern(source: String, flags: Int = 0): Pattern = try {
    Pattern.compile(source, flags or Pattern.UNICODE_CHARACTER_CLASS)
} catch (_: IllegalArgumentException) {
    Pattern.compile(source, flags)
}

internal fun Pattern.matches(text: CharSequence): Sequence<java.util.regex.MatchResult> = sequence {
    val matcher = matcher(text)
    while (matcher.find()) yield(matcher.toMatchResult())
}

internal fun Pattern.replaceAll(text: String, with: (java.util.regex.MatchResult) -> String): String {
    val matcher = matcher(text)
    val out = StringBuilder()
    var at = 0
    while (matcher.find()) {
        out.append(text, at, matcher.start())
        out.append(with(matcher.toMatchResult()))
        at = matcher.end()
    }
    out.append(text, at, text.length)
    return out.toString()
}

internal fun Pattern.find(text: CharSequence): java.util.regex.MatchResult? {
    val matcher = matcher(text)
    return if (matcher.find()) matcher.toMatchResult() else null
}
