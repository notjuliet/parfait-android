package social.parfait.kit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive

class DeletePostTest {
    @Test
    fun aPostGoesWithItsRulesForWhoMayReplyAndQuote() = runTest {
        val recorder = Recorder { 200 to "{}" }
        XrpcClient(recorder).deletePost("at://did:plc:me/app.bsky.feed.post/3abc")
        assertEquals(List(3) { "com.atproto.repo.deleteRecord" }, recorder.sent.map { it.nsid })
        val gone = recorder.sent.indices.map { recorder.body(it) }.map { it["collection"]!!.jsonPrimitive.content to it["rkey"]!!.jsonPrimitive.content }
        assertEquals(
            listOf("app.bsky.feed.post" to "3abc", "app.bsky.feed.threadgate" to "3abc", "app.bsky.feed.postgate" to "3abc"),
            gone,
        )
    }

    @Test
    fun rulesThatCantBeTakenOutDontKeepThePost() = runTest {
        // The post goes; then each set of rules is refused, which is said nowhere.
        var count = 0
        val recorder = Recorder { if (count++ == 0) 200 to "{}" else 400 to """{"error":"InvalidRequest"}""" }
        XrpcClient(recorder).deletePost("at://did:plc:me/app.bsky.feed.post/3abc")
        assertEquals(3, recorder.sent.size)
    }
}
