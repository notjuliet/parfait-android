package social.parfait.kit

import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest

class MentionsTest {
    private val found = 200 to """{ "did": "did:plc:them" }"""
    private val busy = 502 to "Bad gateway"
    private val noOnes = 400 to """{ "error": "InvalidRequest", "message": "Unable to resolve handle" }"""

    /** A server that says each of these in turn, then the last of them on. */
    private class Server(private vararg val answers: Pair<Int, String>) {
        var asked = 0
        val client = XrpcClient(Recorder { answers[minOf(asked++, answers.lastIndex)] })
    }

    private suspend fun facets(own: Server, anyone: Server, text: String = "hi @them.test") =
        newPost(ThreadPart(text), null, "2027-01-02T00:00:00Z", own.client, anyone.client)["facets"]?.toString().orEmpty()

    @Test
    fun aMentionOutlivesALookupThatFails() = runTest {
        // Asked of Bluesky where the account's own server can't say, or says it's no one's for not finding out.
        for (own in listOf(busy, noOnes)) {
            val anyone = Server(found)
            assertTrue("did:plc:them" in facets(Server(own), anyone) && anyone.asked == 1)
        }
        // And again, where neither could.
        val own = Server(busy, found)
        assertTrue("did:plc:them" in facets(own, Server(busy)) && own.asked == 2)
    }

    @Test
    fun aPostIsntMadeWithAMentionThatCouldntBeLookedUp() = runTest {
        val own = Server(busy)
        val anyone = Server(busy)
        assertEquals("Couldn't look up @them.test. Try again.", assertFailsWith<MentionNotRead> { facets(own, anyone) }.message)
        assertEquals(2 to 2, own.asked to anyone.asked)
        // No one's, it's plain words, as ever.
        assertEquals("", facets(Server(busy), Server(noOnes)))
    }

    @Test
    fun aServerThatNeverAnswersIsntWaitedForLong() = runTest {
        val silent = XrpcClient(XrpcTransport { delay(600_000); error("never") })
        assertEquals("did:plc:them", silent.mentioned("them.test", Server(found).client, patience = Duration.ofMillis(50)))
    }

    @Test
    fun someoneSuggestedIsMentionedWithoutAsking() = runTest {
        Mentions.learn(listOf(ProfileBasic("did:plc:picked", "Picked.test"), ProfileBasic("did:plc:broken", "handle.invalid")))
        val own = Server(busy)
        assertTrue("did:plc:picked" in facets(own, Server(busy), "hi @picked.test") && own.asked == 0)
        // Everyone whose handle doesn't work has that one: it's no one's.
        assertNull(Mentions.whose("handle.invalid"))
    }
}
