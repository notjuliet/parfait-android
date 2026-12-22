package social.parfait.kit

import java.net.SocketTimeoutException
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

/** Messages said once, whatever becomes of the answer; and those that couldn't be, back where they were written. */
class ChatSendingTest {
    private val me = "did:plc:me"

    /** A conversation as the chat service keeps it: what's sent is kept, whether or not the answer gets back. */
    private class Room(private val me: String) {
        val said = mutableListOf<String>()
        var losing = false
        var refusing = false
        var down = false

        private fun view(at: Int) =
            """{"${'$'}type":"chat.bsky.convo.defs#messageView","id":"m$at","rev":"$at","text":${quoted(said[at])},"sender":{"did":"$me"},"sentAt":"${Instant.now()}"}"""

        private fun quoted(text: String) = "\"" + text.replace("\"", "\\\"") + "\""

        val client = XrpcClient(
            XrpcTransport { request ->
                if (down) throw SocketTimeoutException("timeout")
                val body = request.body?.decodeToString()
                val (status, answer) = when {
                    body == null -> 200 to """{"messages":[${said.indices.reversed().joinToString(",") { view(it) }}]}"""
                    refusing -> 400 to """{"error":"InvalidRequest","message":"recipient requires incoming messages to come from someone they follow"}"""
                    else -> {
                        said += ParfaitJson.parseToJsonElement(body).let { it.asObject()!!.needObject("message").need("text") }
                        if (losing) {
                            losing = false
                            throw SocketTimeoutException("timeout")
                        }
                        200 to view(said.lastIndex)
                    }
                }
                HttpAnswer(status, okhttp3.Headers.headersOf(), answer.encodeToByteArray())
            },
        )
    }

    @Test
    fun aMessageWhoseAnswerIsLostIsFoundRatherThanSaidTwice() = runTest {
        val room = Room(me)
        room.losing = true
        val message = OutgoingMessage.of("hello", emptySet())
        assertEquals("m0", room.client.sendOnce(message, "c", me, again = false).id)
        // Sent again as it was: looked for first.
        assertEquals("m0", room.client.sendOnce(message, "c", me, again = true).id)
        assertEquals(listOf("hello"), room.said)
    }

    @Test
    fun theSameWordsSaidBeforeArentTakenForIt() = runTest {
        val room = Room(me)
        room.client.sendOnce(OutgoingMessage.of("ok", emptySet()), "c", me, again = false)
        // One said already, known to be here: a second "ok" is another.
        val second = OutgoingMessage.of("ok", setOf("m0"))
        assertEquals("m1", room.client.sendOnce(second, "c", me, again = true).id)
        assertEquals(listOf("ok", "ok"), room.said)
    }

    @Test
    fun oneRefusedIsSaidToBeAndOneThatCantBeSentFails() = runTest {
        val room = Room(me)
        room.refusing = true
        assertEquals(400, assertFailsWith<XrpcError> { room.client.sendOnce(OutgoingMessage.of("hi", emptySet()), "c", me, again = false) }.status)
        room.down = true
        assertFailsWith<SocketTimeoutException> { room.client.sendOnce(OutgoingMessage.of("hi", emptySet()), "c", me, again = false) }
        assertEquals(emptyList(), room.said)
    }

    @Test
    fun wordsPutBackGoBeforeWhatsBeenTypedSince() {
        val returned = ReturnedWords()
        assertEquals("one", returned.into("", "one"))
        // The next that failed, after the first.
        assertEquals("one\ntwo", returned.into("one", "two"))
        assertEquals("one\ntwo\nthree\nmore", returned.into("one\ntwo\nmore", "three"))
        returned.forget()
        assertEquals("late\nnew words", returned.into("new words", "late"))
    }

    @Test
    fun wordsThatWentAfterAllAreTakenOutAgain() {
        assertEquals("", ReturnedWords.without("one", "one"))
        assertEquals("two", ReturnedWords.without("one\ntwo", "one"))
        // Changed since: left as they are.
        assertNull(ReturnedWords.without("one more", "one"))
    }
}
