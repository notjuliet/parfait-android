package social.parfait.kit

import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Editing a post after it's sent, as the iOS app's EditTests have it. */
class PostEditTest {
    private fun facet(text: String, words: String, feature: Facet.Feature): Facet {
        val start = text.substring(0, text.indexOf(words)).encodeToByteArray().size
        return Facet(Facet.ByteSlice(start, start + words.encodeToByteArray().size), listOf(feature))
    }

    @Test
    fun aPostsWordsAreWrittenAgainWithItsLinksInFull() {
        val text = "see example.com/a/long… and this page and ||jbeqf||"
        val record = PostRecord(
            text = text,
            facets = listOf(
                facet(text, "example.com/a/long…", Facet.Feature.Link("https://example.com/a/long/path")),
                facet(text, "this page", Facet.Feature.Link("https://example.org")),
                facet(text, "||jbeqf||", Facet.Feature.Format(FormatKind.SPOILER)),
            ),
        )
        assertEquals("see https://example.com/a/long/path and [this page](https://example.org) and ||words||", PostEditing.editableText(record))
    }

    @Test
    fun picturesAreDescribedAgainInOrderAndNothingElseChanges() {
        fun image(alt: String) = JsonObject(mapOf("alt" to JsonPrimitive(alt), "image" to JsonPrimitive("blob")))
        fun embed(vararg alts: String) = JsonObject(
            mapOf(
                "\$type" to JsonPrimitive("app.bsky.embed.recordWithMedia"),
                "record" to JsonObject(mapOf("uri" to JsonPrimitive("at://q"))),
                "media" to JsonObject(mapOf("\$type" to JsonPrimitive("app.bsky.embed.images"), "images" to JsonArray(alts.map(::image)))),
            ),
        )
        assertEquals(embed("one", "two"), PostEditing.described(embed("a", "b"), listOf("one", "two")))
        // A link's card has none to describe.
        val card = JsonObject(mapOf("\$type" to JsonPrimitive("app.bsky.embed.external")))
        assertEquals(card, PostEditing.described(card, listOf("x")))
    }

    @Test
    fun theTimeLeftReadsAsAClock() {
        assertEquals("4:05", PostEditing.clock(Duration.ofSeconds(245)))
        assertEquals("0:01", PostEditing.clock(Duration.ofMillis(200)))
        assertEquals("0:00", PostEditing.clock(Duration.ZERO))
        val now = Instant.now()
        assertEquals(1, PostEditing.daysTillEditing(now.minus(Duration.ofMinutes((6.5 * 24 * 60).toLong())), now))
        assertNull(PostEditing.daysTillEditing(now.minus(Duration.ofDays(8)), now))
    }

    @Test
    fun aLinkToAPostsVersionsOpensThem() {
        assertEquals(Links.Target.EditHistory("alice.bsky.social", "3abc"), Links.target("https://bsky.app/profile/alice.bsky.social/post/3abc/edit-history"))
    }
}
