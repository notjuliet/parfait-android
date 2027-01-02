package social.parfait.kit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject

/** A conversation followed on from where it was cut short, on a server that goes ten steps down at most, however many it's asked for. */
class GoingOnTest {
    /**
     * Posts numbered from 1, each answering the one before, and who wrote each; someone else's reply to the last of them, and
     * to any of `interrupted`, ranked before the one that goes on.
     */
    private class Conversation(val authors: List<String>, val interrupted: Set<Int> = emptySet()) {
        var asked = 0
        val client = XrpcClient(Recorder { request ->
            asked += 1
            200 to json("thread" to below(request.query.toMap().getValue("anchor").substringAfterLast('/').toInt())).toString()
        })

        private fun replies(n: Int) = if (n == authors.size) 3 else if (n in interrupted) 2 else 1

        private fun item(name: String, by: String, depth: Int, answering: String?, replies: Int, more: Int): JsonObject {
            fun ref(of: String) = json("uri" to "at://t/p/$of", "cid" to "c")
            return json(
                "uri" to "at://t/p/$name", "depth" to depth,
                "value" to json(
                    "\$type" to "app.bsky.unspecced.defs#threadItemPost", "moreReplies" to more,
                    "post" to json(
                        "uri" to "at://t/p/$name", "cid" to "c", "indexedAt" to "2026-11-27T12:00:00Z", "replyCount" to replies,
                        "author" to json("did" to "did:plc:$by", "handle" to "$by.example"),
                        "record" to json("text" to name, "reply" to answering?.let { json("root" to ref("1"), "parent" to ref(it)) }),
                    ),
                ),
            )
        }

        private fun below(from: Int): List<JsonObject> {
            val items = mutableListOf(item("$from", authors[from - 1], 0, null, replies(from), 0))
            // Every reply to the one asked about; one at each step under that.
            if (from == authors.size || from in interrupted) {
                items += item("x$from", "z", 1, "$from", 1, 0)
                items += item("y$from", "z", 2, "x$from", 0, 0)
            }
            for (n in from + 1..minOf(from + 10, authors.size)) {
                val cut = n == from + 10 || n == authors.size || n in interrupted
                items += item("$n", authors[n - 1], n - from, "${n - 1}", replies(n), if (cut) replies(n) else 0)
                if (n in interrupted) break
            }
            return items
        }

        fun item(n: Int, depth: Int) = ThreadItem.read(item("$n", authors[n - 1], depth, null, replies(n), 0))
        fun post(n: Int): PostView = item(n, 0).post!!
    }

    private val List<PostView>.words get() = map { it.record.text }
    private fun numbers(range: IntRange) = range.map { "$it" }

    @Test
    fun aLongThreadIsFollowedToItsEnd() = runTest {
        val long = Conversation(List(34) { "a" })
        assertEquals(numbers(1..34), long.client.threadFrom(long.post(1)).words)
        // Past someone's reply ranked before its next post, and not on into anyone else's.
        val busy = Conversation(List(25) { "a" } + listOf("b", "b"), interrupted = setOf(4, 17))
        assertEquals(numbers(1..25), busy.client.threadFrom(busy.post(1)).words)
        // On its own, it's asked about once.
        val alone = Conversation(listOf("a"))
        assertTrue(alone.client.threadFrom(alone.post(1)).size == 1 && alone.asked == 1)
    }

    @Test
    fun aConversationGoesOnAStretchAtATimeWithWhatItHasLeft() = runTest {
        val talk = Conversation(List(24) { if (it % 2 == 0) "a" else "b" })
        val first = talk.client.goOn(talk.post(3))
        assertTrue(first.posts.words == numbers(4..13) && first.more == 1)
        val last = talk.client.goOn(talk.post(20))
        assertTrue(last.posts.words == numbers(21..24) && last.more == 3)
        // None of theirs: how many replies there are is still told.
        assertEquals(ThreadShape.Onward(more = 3), talk.client.goOn(talk.post(24), own = true))
    }

    @Test
    fun whatItWentOnWithIsPutUnderItWhereItWasCut() = runTest {
        val long = Conversation(List(8) { "a" })
        val shape = ThreadShape.of((1..4).map { long.item(it, it - 1) })
        val rest = long.client.goOn(long.post(4), own = true)
        val carried = shape.carrying(mapOf("at://t/p/4" to rest))
        assertEquals(numbers(2..8), carried.branches.single().posts.words)
        assertTrue(carried.branches.single().let { it.more == 3 && it.goesOn } && carried.replyOrder == shape.replyOrder)
        assertTrue(!carried.carrying(mapOf("at://t/p/8" to ThreadShape.Onward(more = 3, ended = true))).branches.single().goesOn)
        // As a tree, straight down from the post it stopped at.
        fun last(node: ThreadShape.Node): ThreadShape.Node = node.replies.firstOrNull()?.let(::last) ?: node
        assertEquals(numbers(5..8), last(carried.tree.single()).onward?.posts?.words)
        // Left out from a reply that's hidden on, with no way past it.
        val (kept, apart) = carried.without(asTree = false) { it.record.text == "6" }
        assertTrue(kept.branches.single().let { it.posts.words == numbers(2..5) && !it.goesOn } && apart.words == listOf("6"))
        // Cut somewhere else since, it isn't the same conversation.
        assertEquals(shape.branches, shape.carrying(mapOf("at://t/p/3" to rest)).branches)
    }
}
