package social.parfait.kit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReplyingAsTest {
    private val root = "at://did:plc:r/app.bsky.feed.post/1"
    private val reply = "at://did:plc:a/app.bsky.feed.post/2"

    private fun seen(uri: String, handle: String, viewer: String = "", author: String = "", gate: String = "") = post(
        """
        { "uri": "$uri", "cid": "c", "indexedAt": "2026-12-19T12:00:00Z",
          "author": { "did": "did:plc:x", "handle": "$handle" ${if (author.isEmpty()) "" else ", \"viewer\": $author"} },
          "record": { "text": "hi" } ${if (viewer.isEmpty()) "" else ", \"viewer\": $viewer"} ${if (gate.isEmpty()) "" else ", \"threadgate\": $gate"} }
        """,
    )

    @Test
    fun onePostNotSeenCantBeRepliedTo() {
        assertEquals("Work can't see this post.", ReplyingAs.why(reply, root, listOf(seen(root, "r.example")), "Work"))
    }

    @Test
    fun aBlockEitherWayIsSaidByTheirHandle() {
        val blocked = seen(reply, "a.example", author = """{ "blockedBy": true }""")
        assertEquals("Work can't reply to @a.example.", ReplyingAs.why(reply, root, listOf(blocked), "Work"))
    }

    @Test
    fun limitedRepliesAreSaidByTheThreadsRules() {
        val limited = seen(reply, "a.example", viewer = """{ "replyDisabled": true }""")
        val first = seen(root, "r.example", gate = """{ "record": { "allow": [ { "${'$'}type": "app.bsky.feed.threadgate#followerRule" } ] } }""")
        assertEquals("Only @r.example's followers can reply.", ReplyingAs.why(reply, root, listOf(limited, first), "Work"))
        // Its rules not among what's seen: said plainly.
        assertEquals("Replies to this post are limited for Work.", ReplyingAs.why(reply, root, listOf(limited), "Work"))
    }

    @Test
    fun nothingInTheWaySaysNothing() {
        assertNull(ReplyingAs.why(reply, root, listOf(seen(reply, "a.example"), seen(root, "r.example")), "Work"))
    }
}
