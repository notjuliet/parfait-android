package social.parfait.kit

import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class TimesTest {
    /** Thursday 10 December 2026, noon UTC. */
    private val now = Instant.ofEpochSecond(1_796_904_000)

    private fun moments(text: String) = Times.found(text, now).map { Times.stamp(it.moment) }

    @Test
    fun timesWithTheirZoneAreTheMomentsTheyMean() {
        // The nearest day's, on that zone's clocks as they are that day.
        assertEquals(listOf("2026-12-10T20:00:00.000Z"), moments("meet at 3pm ET"))
        assertEquals(listOf("2026-12-10T20:00:00.000Z"), moments("21h CET"))
        assertEquals(listOf("2026-12-10T19:30:00.000Z"), moments("9:30pm UTC+2"))
        // A day written: that day's, a weekday's the next one.
        assertEquals(listOf("2026-12-11T15:00:00.000Z"), moments("Friday at 15:00 UTC"))
        assertEquals(listOf("2026-12-11T18:00:00.000Z"), moments("tomorrow, 10am PT"))
        // Where it is, its day too; where its digits start.
        val found = Times.found("so Friday at 15:00 UTC!", now)
        assertEquals(listOf(Triple(3, 22, 13)), found.map { Triple(it.start, it.end, it.at) })
    }

    @Test
    fun onlyWhatPlainlyReadsAsATime() {
        // No am/pm, minutes or h; the zone not in capitals; a zone not read; an offset from a region.
        for (text in listOf("3 PT", "3pm et", "3pm IST", "score 2-1 ET", "3pm ET+2", "13pm UTC", "25:00 UTC")) {
            assertTrue(moments(text).isEmpty(), text)
        }
    }

    @Test
    fun aPostMarksItsTimesUnlessKeptAsWritten() = runTest {
        fun List<Facet>.times() = filter { facet -> facet.features.firstOrNull() is Facet.Feature.Time }
        assertTrue(Compose.richText("call at 3pm ET") { null }.second.times().isNotEmpty())
        val (text, facets) = Compose.richText("call at \\3pm ET") { null }
        assertEquals("call at 3pm ET", text)
        assertTrue(facets.isEmpty())
        // Nor in code, nor in a chat message, which isn't read for formatting.
        assertTrue(Compose.richText("`3pm ET`") { null }.second.times().isEmpty())
        assertTrue(Compose.richText("call at 3pm ET", formatting = false) { null }.second.isEmpty())
    }

    @Test
    fun theCaretInATimeOffersToKeepItAsWritten() {
        // In it, at either end too; kept, with a backslash before its digits.
        assertEquals(Compose.WrittenTime(3, 9, 3, kept = false), Compose.time("at 3pm ET!", 5))
        assertEquals(false, Compose.time("at 3pm ET!", 9)?.kept)
        assertEquals(Compose.WrittenTime(3, 10, 4, kept = true), Compose.time("at \\3pm ET", 6))
        // Not beside it, nor in code.
        assertNull(Compose.time("at 3pm ET! ok", 12))
        assertNull(Compose.time("`3pm ET`", 3))
        // Kept, it's not underlined as one to be shown in each reader's own time.
        assertFalse(Compose.marks("at \\3pm ET").any { it.second == Compose.Mark.TIME })
        assertTrue(Compose.marks("at 3pm ET").any { it.second == Compose.Mark.TIME })
    }

    @Test
    fun theFacetIsWrittenAndReadAsTheWebsIs() {
        val facet = Facet(Facet.ByteSlice(0, 6), listOf(Facet.Feature.Time(Instant.ofEpochSecond(1_796_932_800))))
        val json = facet.json
        val feature = json.arr("features")!!.objects.first()
        assertEquals("social.parfait.richtext.facet#time", feature.str("\$type"))
        assertEquals("2026-12-10T20:00:00.000Z", feature.str("datetime"))
        assertEquals(facet, Facet.read(json))
        // One that doesn't say a moment is only words.
        val unsaid = Facet.read(json("index" to json("byteStart" to 0, "byteEnd" to 1), "features" to listOf(json("\$type" to Times.LEXICON))))
        assertEquals(Facet.Feature.Unknown(Times.LEXICON), unsaid.features.single())
    }

    @Test
    fun aTimeIsSaidInTheReadersOwn() {
        // Midnight just past, for a reader in Paris at four in the afternoon: tonight's.
        val (`when`, relative) = Times.local(
            Instant.ofEpochSecond(1_796_943_600), now = Instant.ofEpochSecond(1_796_914_800), zone = ZoneId.of("Europe/Paris"), locale = Locale.US,
        )
        assertTrue(`when`.startsWith("Tomorrow"), `when`)
        assertTrue("12:00" in `when`, `when`)
        assertEquals("in 8 hours", relative)
    }
}
