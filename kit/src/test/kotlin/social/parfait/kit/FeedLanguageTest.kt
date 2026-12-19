package social.parfait.kit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

class FeedLanguageTest {
    @Test
    fun aFeedIsToldTheLanguagesItsReaderReads() = runTest {
        val asked = mutableListOf<Map<String, String>>()
        val client = XrpcClient({ request ->
            asked += request.headers
            HttpAnswer(200, okhttp3.Headers.headersOf(), """{ "feed": [] }""".encodeToByteArray())
        }, proxy = "did:web:api.bsky.app#bsky_appview")
        client.feed("at://did:plc:a/app.bsky.feed.generator/whats-hot", langs = listOf("fr", "en"))
        client.feed("at://did:plc:a/app.bsky.feed.generator/whats-hot")
        assertEquals("fr,en", asked[0]["accept-language"])
        // Alongside what every request carries, not in its place.
        assertEquals("did:web:api.bsky.app#bsky_appview", asked[0]["atproto-proxy"])
        assertNull(asked[1]["accept-language"])
    }
}
