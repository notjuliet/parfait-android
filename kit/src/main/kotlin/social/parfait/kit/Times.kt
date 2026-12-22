package social.parfait.kit

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.regex.MatchResult
import java.util.regex.Pattern
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Times written with their zone in a post ("3pm ET", "Friday at 15:00 UTC", "9:30pm UTC+2"), marked as it's posted with
 * the moment they mean, in a facet of parfait's own, for parfait to show each reader that moment in their own time. Other
 * apps skip a facet they don't know, and the words still say it. A port of the web app's own (its lib/times.ts), rule
 * for rule, as the iOS app's is.
 *
 * Only with a zone, written in capitals (so French "et" isn't Eastern), and either am/pm, minutes or an h ("21h CET"),
 * so "3 PT" or a score isn't one. Without a day, it's the one nearest the moment it's posted: today's, yesterday's or
 * tomorrow's, in that zone. With one (today, tonight, tomorrow or a weekday) it's that day's, a weekday's the next one
 * from today.
 *
 * A zone that's a region's (ET, PT, CET…) is its time as it is that day, summer or not, as people write EST in July and
 * mean the clocks in New York. CST is America's central time, not China's; IST, India's or Israel's, isn't read at all.
 */
object Times {
    const val LEXICON = "social.parfait.richtext.facet#time"

    /**
     * A time found in some text: where it is, its day too if it's written ("Tomorrow, 10am PT"), where its time starts
     * (for a backslash before it, which keeps it as written), and the moment it means. In UTF-16 units, as the rest of
     * what's written is counted.
     */
    data class Found(val start: Int, val end: Int, val at: Int, val moment: Instant)

    private val regions = mapOf(
        "ET" to "America/New_York", "EST" to "America/New_York", "EDT" to "America/New_York",
        "CT" to "America/Chicago", "CST" to "America/Chicago", "CDT" to "America/Chicago",
        "MT" to "America/Denver", "MST" to "America/Denver", "MDT" to "America/Denver",
        "PT" to "America/Los_Angeles", "PST" to "America/Los_Angeles", "PDT" to "America/Los_Angeles",
        "BST" to "Europe/London",
        "CET" to "Europe/Paris", "CEST" to "Europe/Paris",
        "AEST" to "Australia/Sydney", "AEDT" to "Australia/Sydney",
    )

    /** Zones so far from UTC, in minutes. */
    private val fixed = mapOf("UTC" to 0, "GMT" to 0, "JST" to 540, "KST" to 540)

    private val weekdays = listOf("sun", "mon", "tue", "wed", "thu", "fri", "sat")

    private val time: Pattern = run {
        val names = (regions.keys + fixed.keys).sortedByDescending { it.length }.joinToString("|")
        pattern(
            "(?:(?<![\\p{L}\\p{N}])(today|tonight|tomorrow|(?:mon|tues?|wed(?:nes)?|thu(?:rs?)?|fri|sat(?:ur)?|sun)(?:day)?)\\.?,?\\s+(?:at\\s+)?)?" +
                // A backslash kept with it (see Written.formatting), so a time kept as written is still where it was.
                "\\\\?(?<![\\p{L}\\p{N}:.])(\\d{1,2})(?:([:.h])(\\d{2})?)?\\s?([ap]\\.?m\\.?)?\\s*" +
                "($names)(?:\\s?([+\\-−])(\\d{1,2})(?::?(\\d{2}))?)?(?![\\p{L}\\p{N}])",
            Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE,
        )
    }

    /** A time in a zone as written: its zone, and the minutes into its day, if it reads as one. */
    private fun read(match: MatchResult): Pair<ZoneId, Int>? {
        val hour = match.group(2)?.toIntOrNull() ?: return null
        val name = match.group(6) ?: return null
        val mark = match.group(3)?.lowercase()
        val minute = match.group(4)
        val half = match.group(5)
        // The zone in capitals only; the rest any way it's written.
        if (name != name.uppercase()) return null
        // Minutes after a colon or a dot; after an h ("21h", "21h30", as French writes it), if any, and then on a
        // 24-hour clock.
        if (mark != null && mark != "h" && minute == null) return null
        if (mark == "h" && half != null) return null
        if (half == null && mark == null) return null
        var h = hour
        val m = minute?.toIntOrNull() ?: 0
        if (m > 59) return null
        if (half != null) {
            if (h !in 1..12) return null
            h = h % 12 + if (half.lowercase().startsWith("p")) 12 else 0
        } else if (h > 23) {
            return null
        }
        val sign = match.group(7)
        if (sign != null) {
            // An offset only from UTC or GMT ("UTC+2"), not from a region's or another's.
            val hours = match.group(8)?.toIntOrNull() ?: 0
            val minutes = match.group(9)?.toIntOrNull() ?: 0
            if (fixed[name] != 0 || hours > 14 || minutes > 59) return null
            val off = (hours * 60 + minutes) * if (sign == "+") 1 else -1
            return runCatching { ZoneOffset.ofTotalSeconds(off * 60) }.getOrNull()?.let { it to h * 60 + m }
        }
        val zone = regions[name]?.let(ZoneId::of) ?: fixed[name]?.let { ZoneOffset.ofTotalSeconds(it * 60) }
        return zone?.let { it to h * 60 + m }
    }

    /** The moment a time in a zone means, written on a day or not, from when it's posted. */
    private fun resolve(zone: ZoneId, minutes: Int, day: String?, now: Instant): Instant? {
        val today: LocalDate = now.atZone(zone).toLocalDate()
        fun at(days: Long): Instant = today.plusDays(days).atTime(minutes / 60, minutes % 60).atZone(zone).toInstant()
        val named = day?.lowercase() ?: return listOf(-1L, 0L, 1L).map(::at).minByOrNull { abs(Duration.between(now, it).toMillis()) }
        if (named == "today" || named == "tonight") return at(0)
        if (named == "tomorrow") return at(1)
        val want = weekdays.indexOf(named.take(3)).takeIf { it >= 0 } ?: return null
        val from = today.dayOfWeek.value % 7
        return at(((want - from + 7) % 7).toLong())
    }

    /** The times written with their zone in some text, each with the moment it means from `now`, when it's posted. */
    fun found(text: String, now: Instant = Instant.now()): List<Found> = time.matches(text).mapNotNull { match ->
        val (zone, minutes) = read(match) ?: return@mapNotNull null
        val moment = resolve(zone, minutes, match.group(1), now) ?: return@mapNotNull null
        Found(match.start(), match.end(), match.start(2), moment)
    }.toList()

    // As it's read

    /**
     * A time as it is for whoever's reading: when it is on their clocks, and how far off it is from `now`, the same
     * anywhere. When: "Tomorrow 12:00 AM" (so a time just past midnight reads as tonight's), "Saturday 3:00 AM" within a
     * week, "Dec 24, 10:00 AM" further (its year too if it's not this one).
     */
    fun local(moment: Instant, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): Pair<String, String> {
        val then = moment.atZone(zone)
        val days = ChronoUnit.DAYS.between(now.atZone(zone).toLocalDate(), then.toLocalDate())
        val clock = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(then)
        val `when` = when {
            abs(days) <= 1 -> "${listOf("Yesterday", "Today", "Tomorrow")[(days + 1).toInt()]} $clock"
            abs(days) < 7 -> "${then.dayOfWeek.getDisplayName(TextStyle.FULL, locale)} $clock"
            else -> {
                val sameYear = then.year == now.atZone(zone).year
                DateTimeFormatter.ofPattern(if (sameYear) "MMM d" else "MMM d, yyyy", locale).format(then) + ", $clock"
            }
        }
        return `when` to relative(Duration.between(now, moment).seconds)
    }

    /** How far off a moment is, as said: "in 35 hours", "in 3 days", "2 weeks ago", "now". */
    private fun relative(seconds: Long): String {
        fun said(count: Long, unit: String): String {
            val n = abs(count)
            val words = "$n $unit${if (n == 1L) "" else "s"}"
            return if (count > 0) "in $words" else "$words ago"
        }
        val minutes = (seconds / 60.0).roundToLong()
        if (minutes == 0L) return "now"
        if (abs(minutes) < 60) return said(minutes, "minute")
        val hours = (seconds / 3600.0).roundToLong()
        // In hours up to two days: "1 day" would round 35 hours down to the next day's.
        if (abs(hours) < 48) return said(hours, "hour")
        val days = (seconds / 86_400.0).roundToLong()
        if (abs(days) < 14) return said(days, "day")
        if (abs(days) < 60) return said((days / 7.0).roundToLong(), "week")
        if (abs(days) < 365) return said((days / 30.44).roundToLong(), "month")
        return said((days / 365.25).roundToLong(), "year")
    }

    /** A moment as a facet holds it, as the web writes one: "2026-12-10T15:00:00.000Z". */
    fun stamp(moment: Instant): String = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC).format(moment)

    /** A facet's moment, as anyone may have written it: with fractions of a second or without. */
    fun moment(stamp: String): Instant? = runCatching { Instant.parse(stamp) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(stamp).toInstant() }.getOrNull()
}
