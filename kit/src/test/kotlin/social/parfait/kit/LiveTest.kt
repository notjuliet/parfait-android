package social.parfait.kit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable

/** Against Bluesky itself, when asked for: `PARFAIT_LIVE=1 ./gradlew :kit:test`. Nothing is written, and no one signs in. */
@EnabledIfEnvironmentVariable(named = "PARFAIT_LIVE", matches = "1")
class LiveTest {
    @Test
    fun discoverIsReadAsAnyone() = runTest {
        val page = XrpcClient.guest.feed(Bluesky.DISCOVER_FEED, limit = 10)
        assertTrue(page.feed.isNotEmpty())
        val slices = FeedSlices.group(page.feed)
        assertTrue(slices.isNotEmpty())
        // Each post's words come apart into pieces and back whole.
        for (item in page.feed) {
            val segments = RichText.segments(item.post.record.text, item.post.record.facets)
            assertEquals(item.post.record.text, segments.joinToString("") { it.text })
        }
    }

    @Test
    fun postsAreFoundAsAnyone() = runTest {
        // The public AppView refuses this without an account; the AppView itself doesn't.
        val page = findPosts(null, "bluesky", SearchSort.LATEST)
        assertTrue(page.feed.isNotEmpty())
    }

    @Test
    fun aThreadIsReadAndShaped() = runTest {
        val post = XrpcClient.guest.feed(Bluesky.DISCOVER_FEED, limit = 5).feed.first().post
        val shape = ThreadShape.of(XrpcClient.guest.thread(post.uri).thread)
        assertEquals(post.uri, shape.focus?.post?.uri)
    }

    @Test
    fun anAccountsServerIsFoundAndSignsInAsAtprotoHasIt() = runTest {
        val identity = IdentityResolver().resolve("bsky.app")
        assertTrue(identity.did.startsWith("did:plc:"))
        val server = OAuthFlow(OAuthClient.published()).authServer(identity.pds.toHttpUrl())
        assertEquals("https://bsky.social", server.issuer)
    }
}
