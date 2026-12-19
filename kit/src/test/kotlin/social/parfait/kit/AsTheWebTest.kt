package social.parfait.kit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** A fixture from the web app, as the iOS app's tests have it (ParfaitKit/Tests/ParfaitKitTests/web-*.json). */
internal fun fixture(name: String): JsonElement {
    val text = AsTheWebTest::class.java.getResource("/$name.json")!!.readText()
    return ParfaitJson.parseToJsonElement(text)
}

internal val JsonElement.objects: List<JsonObject> get() = (this as JsonArray).map { it as JsonObject }

/**
 * The kit checked against the web app's own code run on the same input, case for case: what a post sends, how
 * posts are moderated, what Following keeps, which links open a page, plain text, and code colouring.
 */
class AsTheWebTest {
    /** A post's words as they're sent (the web's lib/compose.ts richTextOf and splitIntoPosts): byte for byte. */
    @Test
    fun aPostsWordsGoOutAsTheWebSendsThem() = runTest {
        val cases = fixture("web-richtext").objects.filter { it.str("text") != null }
        assertTrue(cases.size > 10)
        for (case in cases) {
            val (sent, facets) = Compose.richText(Compose.tidied(case.need("text"))) { handle ->
                if (handle.endsWith(".invalid")) null else "did:plc:" + handle.replace(Regex("\\W"), "")
            }
            assertEquals(case.str("sent"), sent, case.need("text"))
            assertEquals(case.arr("facets").lenient(Facet::read), facets, case.need("text"))
        }
    }

    @Test
    fun aLongPostIsSplitAsTheWebSplitsIt() {
        val long = fixture("web-richtext").objects.first { it.str("split") != null }
        assertEquals(long.strings("parts"), Compose.splitIntoPosts(long.need("split")))
    }

    /** How posts are moderated (@atcute/bluesky-moderation): what's left out, covered, pointed out, in each place. */
    @Test
    fun aPostIsModeratedAsTheWebModeratesIt() {
        val cases = fixture("web-moderation-cases").objects
        val results = fixture("web-moderation-results").objects
        assertEquals(cases.size, results.size)
        for ((given, expected) in cases.zip(results)) {
            assertEquals(expected.need("name"), given.need("name"))
            val prefs = given.needObject("prefs")
            fun preferences(body: JsonObject?) = body?.mapNotNull { (key, value) -> LabelPreference.of(value.stringValue)?.let { key to it } }?.toMap() ?: emptyMap()
            val options = ModerationOptions(
                viewer = given.str("viewer"),
                preferences = ModerationPreferences(
                    adultContentEnabled = prefs.bool("adult") ?: false,
                    globalLabelPreferences = preferences(prefs.obj("global")),
                    preferencesByLabeler = prefs.obj("byLabeler")?.mapValues { preferences(it.value as? JsonObject) } ?: emptyMap(),
                    keywordFilters = prefs.arr("words").lenient(KeywordFilter.Preference::read).map(::KeywordFilter),
                    hiddenPosts = prefs.strings("hidden") ?: emptyList(),
                ),
                definitions = given.arr("labelers").lenient { labeler ->
                    labeler.need("did") to LabelDefinition.definitions(
                        labeler.strings("values")!!, labeler.arr("definitions").lenient(LabelDefinition.Described::read),
                    )
                }.toMap(),
            )
            val decision = Moderation.decide(PostView.read(given.needObject("post")), options)
            val places = listOf("contentList" to DisplayContext.CONTENT_LIST, "contentView" to DisplayContext.CONTENT_VIEW, "contentMedia" to DisplayContext.CONTENT_MEDIA)
            for ((place, context) in places) {
                val shown = decision.restrictions(context)
                val theirs = expected.needObject("shown").needObject(place)
                fun said(causes: List<ModerationCause>) = causes.map { cause ->
                    when (val kind = cause.kind) {
                        is ModerationCause.Kind.OfLabel -> "label:${kind.cause.label.`val`}"
                        is ModerationCause.Kind.Blocking -> "blocking"
                        ModerationCause.Kind.BlockedBy -> "blockedBy"
                        is ModerationCause.Kind.Muted -> "muted"
                        ModerationCause.Kind.MutedTemporarily -> "mutedTemporarily"
                        ModerationCause.Kind.MutedWord -> "mutedWord"
                        ModerationCause.Kind.Hidden -> "hidden"
                    }
                }
                val ours = listOf(said(shown.filters), said(shown.blurs), said(shown.alerts), said(shown.informs), shown.noOverride)
                val expectedShown = listOf(
                    theirs.strings("filters"), theirs.strings("blurs"), theirs.strings("alerts"), theirs.strings("informs"), theirs.bool("noOverride"),
                )
                assertEquals(expectedShown, ours, "${given.need("name")}, $place")
            }
        }
    }

    /** What Following keeps (the web's lib/feed-tuning.ts keptInFeed), with each of its settings. */
    @Test
    fun followingKeepsWhatTheWebKeeps() {
        val given = fixture("web-feed-cases") as JsonObject
        val results = fixture("web-feed-results").objects
        val views = given.arr("views")!!.objects.map {
            HomeView(it.bool("hideReplies") ?: false, it.bool("hideReposts") ?: false, it.bool("hideQuotePosts") ?: false)
        }
        val cases = given.arr("cases")!!.objects
        assertEquals(cases.size, results.size)
        for ((entry, expected) in cases.zip(results)) {
            val item = FeedViewPost.read(entry.needObject("item"))
            val kept = views.map { FeedTuning.FOLLOWING.keeps(item, "did:plc:me", it) }
            assertEquals(expected.arr("kept")!!.map { it.toString().toBoolean() }, kept, entry.need("name"))
        }
    }

    /** Links that open a page here, as the web's own `pathOfLink` and `matchRoute` read them. */
    @Test
    fun sameLinksAsTheWeb() {
        val cases = fixture("web-links").objects
        assertTrue(cases.size > 50)
        fun described(target: Links.Target?): String = when (target) {
            null -> "none"
            is Links.Target.Profile -> "profile ${target.actor}"
            is Links.Target.People -> "people ${target.actor} ${target.section.rawValue}"
            is Links.Target.Thread -> "thread ${target.actor} ${target.rkey} ${target.read}"
            is Links.Target.Feed -> "feedgen ${target.actor} ${target.rkey}"
            is Links.Target.List -> "list ${target.actor} ${target.rkey}"
            is Links.Target.StarterPack -> "starterPack ${target.actor} ${target.rkey}"
            is Links.Target.EditHistory -> "editHistory ${target.actor} ${target.rkey}"
        }
        fun described(match: JsonObject?): String {
            match ?: return "none"
            return when (val kind = match.need("kind")) {
                "profile" -> "profile ${match.need("actor")}"
                "people" -> "people ${match.need("actor")} ${match.need("section")}"
                "thread" -> "thread ${match.need("actor")} ${match.need("rkey")} ${match.bool("read") ?: false}"
                else -> "$kind ${match.need("actor")} ${match.need("rkey")}"
            }
        }
        for (case in cases) {
            val link = case.need("link")
            assertEquals(case.str("path"), Links.path(link), link)
            assertEquals(described(case.obj("match")), described(Links.target(link)), link)
        }
    }

    /** A post's words as plain text, as the web's own `plainOf` has them, for tabs and notifications. */
    @Test
    fun samePlainTextAsTheWeb() {
        val cases = fixture("web-plain").objects
        assertTrue(cases.size > 15)
        for (case in cases) {
            assertEquals(case.need("plain"), RichText.plain(case.need("text"), case.arr("facets").lenient(Facet::read)), case.need("text"))
        }
    }

    /** Code coloured as the web's own highlighter colours it, case for case. */
    @Test
    fun sameTokensAsTheWeb() {
        val cases = fixture("web-highlight").objects
        assertTrue(cases.size > 20)
        for (case in cases) {
            val theirs = case.arr("tokens")!!.objects.map { "${it.str("kind") ?: "-"}:${it.need("text")}" }
            val ours = Highlight.tokens(case.need("code"), case.need("language")).map { "${it.kind?.rawValue ?: "-"}:${it.text}" }
            assertEquals(theirs, ours, "${case.need("language")}: ${case.need("code")}")
        }
    }
}
