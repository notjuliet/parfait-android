package social.parfait.kit

import kotlinx.serialization.json.JsonObject

/**
 * A post in a conversation, as Bluesky hands a thread over: a flat list, each post with how far above (negative)
 * or below the one it's open on (nought) it sits.
 */
data class ThreadItem(
    val uri: String,
    val depth: Int,
    val content: Content,
    /** How many replies it has that didn't come with it. */
    val moreReplies: Int = 0,
    /** Whether there are posts above it that didn't come: the top of what's shown isn't the start. */
    val moreParents: Boolean = false,
    /** Hidden by whoever started the thread. */
    val hiddenByThreadgate: Boolean = false,
    /** Part of the thread its first post's author wrote as one, their own replies to themselves. */
    val opThread: Boolean = false,
    /** Where in that thread it is, from one, and how long the thread is, where Bluesky says. */
    val opThreadIndex: Int? = null,
    val opThreadCount: Int? = null,
) {
    sealed interface Content {
        data class Post(val post: PostView) : Content

        /** Deleted, blocked, or only for people signed in: why, in a word. */
        data class Unavailable(val why: String) : Content
    }

    val id: String get() = uri

    val post: PostView? get() = (content as? Content.Post)?.post

    companion object {
        fun read(body: JsonObject): ThreadItem {
            val value = body.needObject("value")
            return ThreadItem(
                uri = body.need("uri"),
                depth = body.int("depth") ?: throw Malformed("depth"),
                content = when (value.lexiconType) {
                    "app.bsky.unspecced.defs#threadItemPost" -> Content.Post(PostView.read(value.needObject("post")))
                    "app.bsky.unspecced.defs#threadItemBlocked" -> Content.Unavailable("blocked")
                    "app.bsky.unspecced.defs#threadItemNoUnauthenticated" -> Content.Unavailable("only shown to people signed in")
                    else -> Content.Unavailable("deleted")
                },
                moreReplies = value.int("moreReplies") ?: 0,
                moreParents = value.bool("moreParents") ?: false,
                hiddenByThreadgate = value.bool("hiddenByThreadgate") ?: false,
                opThread = value.bool("opThread") ?: false,
                opThreadIndex = value.int("opThreadPostIndex"),
                opThreadCount = value.int("opThreadPostCount"),
            )
        }
    }
}

data class ThreadPage(
    val thread: List<ThreadItem>,
    /** Whether Bluesky has replies it kept apart: ones the author hid, ones from muted accounts, ones ranked too low. */
    val hasOtherReplies: Boolean = false,
) {
    /** How long the author's own thread is, as far as this stretch of it shows. */
    val ownThreadLength: Int get() = thread.mapNotNull { it.opThreadCount }.maxOrNull() ?: thread.count { it.opThread }

    companion object {
        fun read(body: JsonObject) = ThreadPage(
            (body.arr("thread") ?: throw Malformed("thread")).lenient(ThreadItem::read),
            body.bool("hasOtherReplies") ?: false,
        )

        /**
         * The author's own thread among a stretch of a conversation, carried on from what was found already: from
         * its first post, each the next by its author, unbroken. By the places Bluesky gives where it does, else by
         * how far down each sits.
         */
        internal fun ownThread(items: List<ThreadItem>, found: List<PostView>): List<PostView> {
            val own = items.filter { it.opThread && it.post != null }
            if (own.any { it.opThreadIndex != null }) {
                val byIndex = mutableMapOf<Int, PostView>()
                found.forEachIndexed { at, post -> byIndex[at + 1] = post }
                for (item in own) {
                    val index = item.opThreadIndex ?: continue
                    byIndex[index] = item.post!!
                }
                val all = mutableListOf<PostView>()
                var index = 1
                while (true) all += byIndex[index++] ?: break
                return all
            }
            // A chain by depth: where it starts, the next post down each time, none skipped.
            val all = found.toMutableList()
            for (item in own.sortedBy { it.depth }) {
                val post = item.post!!
                if (all.any { it.uri == post.uri }) continue
                // The first post has to be the thread's start; after that, each answers the one before.
                val last = all.lastOrNull()
                if (last != null) {
                    if (post.record.reply?.parent?.uri != last.uri) break
                } else if (post.record.reply != null) break
                all += post
            }
            return all
        }
    }
}

/** A thread as it's read: what its post answers above it, the post, and under it each reply with the conversation it started. */
data class ThreadShape(
    /** The posts being replied to, oldest first: a post, or a gap worth showing where one is blocked or deleted. */
    val above: List<ThreadItem> = emptyList(),
    /** Whether the conversation started further up than what's shown. */
    val startsHigher: Boolean = false,
    val focus: ThreadItem? = null,
    val branches: List<Branch> = emptyList(),
    /** The replies as a tree: each with every reply to it that came, and theirs, as far down as they came. */
    val tree: List<Node> = emptyList(),
) {
    /** A reply, and the replies to it that came, each with theirs. */
    data class Node(
        val post: PostView, val more: Int, val replies: List<Node>,
        /** What it went on with past where the tree stops, straight down from it, once asked for. */
        val onward: Onward? = null,
    ) {
        val id: String get() = post.uri
    }

    /** A reply, and under it the conversation it started: at each step the reply Bluesky ranks first. */
    data class Branch(
        val posts: List<PostView>,
        /** How many more replies its last post has: where it goes on past what came. */
        val more: Int,
        /** Whether it's been followed as far as it goes: those are for its last post's own page. */
        val ended: Boolean = false,
    ) {
        val id: String get() = posts.firstOrNull()?.uri ?: ""

        /** Whether it was only cut short, as far down as was asked for: there's more of it to follow. */
        val goesOn: Boolean get() = posts.size >= DEPTH && more > 0 && !ended
    }

    /** What a conversation cut short goes on with, as it's asked for, a stretch at a time; and how many more replies the last has. */
    data class Onward(val posts: List<PostView> = emptyList(), val more: Int = 0, val ended: Boolean = false)

    /** The thread with what its conversations went on with since it came, each by the address of the post it was cut short at. */
    fun carrying(onward: Map<String, Onward>): ThreadShape {
        if (onward.isEmpty()) return this
        fun nodes(from: List<Node>): List<Node> = from.map { it.copy(replies = nodes(it.replies), onward = onward[it.id]) }
        return copy(
            branches = branches.map { branch ->
                val rest = branch.posts.lastOrNull()?.let { onward[it.uri] } ?: return@map branch
                Branch(branch.posts + rest.posts, rest.more, rest.ended)
            },
            tree = nodes(tree),
        )
    }

    /** Where each reply under the post is, top to bottom, by address: the order it's read in. */
    val replyOrder: List<String> get() = branches.map { it.id } + tree.map { it.id }.filter { id -> branches.none { it.id == id } }

    /**
     * The same thread, its replies in the order they were last seen, so none moves under you because its ranking
     * changed meanwhile; those new since then go after them, in Bluesky's order.
     */
    fun keeping(order: List<String>): ThreadShape {
        if (order.isEmpty()) return this
        val seen = mutableMapOf<String, Int>()
        order.forEachIndexed { index, id -> seen.putIfAbsent(id, index) }
        fun <T> sorted(items: List<T>, id: (T) -> String) =
            items.withIndex().sortedWith(compareBy({ seen[id(it.value)] ?: Int.MAX_VALUE }, { it.index })).map { it.value }
        return copy(branches = sorted(branches) { it.id }, tree = sorted(tree) { it.id })
    }

    /**
     * The thread without the replies the account would have hidden, nor what's under them, as Bluesky's app leaves them out;
     * and those replies, top to bottom as it's shown (`asTree` or not), for when they're asked for. What the post answers
     * stays: it's what it's about.
     */
    fun without(asTree: Boolean, hides: (PostView) -> Boolean): Pair<ThreadShape, List<PostView>> {
        val apart = mutableListOf<PostView>()
        fun kept(post: PostView, noted: Boolean): Boolean {
            val hidden = hides(post)
            if (hidden && noted) apart += post
            return !hidden
        }
        fun nodes(from: List<Node>): List<Node> = from.mapNotNull { node ->
            if (!kept(node.post, asTree)) return@mapNotNull null
            val onward = node.onward?.let { on ->
                val shown = on.posts.takeWhile { kept(it, asTree) }
                if (shown.size == on.posts.size) on else Onward(shown, ended = true)
            }
            node.copy(replies = nodes(node.replies), onward = onward)
        }
        val talk = branches.mapNotNull { branch ->
            val shown = branch.posts.takeWhile { kept(it, !asTree) }
            if (shown.size == branch.posts.size) branch else if (shown.isEmpty()) null else Branch(shown, 0)
        }
        return copy(branches = talk, tree = nodes(tree)) to apart
    }

    companion object {
        /** How many steps down a thread shown as a tree goes, before "Continue thread"; and one that isn't. */
        const val TREE_DEPTH = 6
        const val DEPTH = 3

        /**
         * How a conversation goes on from a post, among the replies to it: at each step the one Bluesky ranks first, as in a
         * branch; or only by `author`, in a thread they wrote as one. And how many more replies the last has.
         */
        internal fun onward(items: List<ThreadItem>, author: String? = null): Onward {
            val posts = mutableListOf<PostView>()
            var more = items.firstOrNull { it.depth == 0 }?.post?.replyCount ?: 0
            // Under a reply that's passed over, its own are too.
            var skipBelow: Int? = null
            for (item in items.filter { it.depth >= 1 }) {
                if (skipBelow?.let { item.depth > it } == true) continue
                skipBelow = null
                val post = item.post?.takeIf { item.depth == posts.size + 1 && !item.hiddenByThreadgate && (author == null || it.author.did == author) }
                if (post == null) {
                    skipBelow = item.depth
                    continue
                }
                posts += post
                more = item.moreReplies
            }
            return Onward(posts, more)
        }

        fun of(items: List<ThreadItem>): ThreadShape {
            val above = items.filter { it.depth < 0 }.sortedBy { it.depth }
            val focus = items.firstOrNull { it.depth == 0 }
            val author = focus?.post?.author?.did

            // They come in reading order: each reply right before the replies to it.
            val all = mutableListOf<Branch>()
            var open = false
            var depth = 0
            // Under a reply that can't be shown, nothing is: its own replies go with it.
            var skipBelow: Int? = null
            for (item in items.filter { it.depth >= 1 }) {
                val skipped = skipBelow
                if (skipped != null && item.depth > skipped) continue
                skipBelow = null
                val post = item.post
                if (post == null || item.hiddenByThreadgate) {
                    skipBelow = item.depth
                    if (item.depth == 1) open = false
                    continue
                }
                if (item.depth == 1) {
                    all += Branch(listOf(post), item.moreReplies)
                    open = true
                    depth = 1
                } else if (open && item.depth == depth + 1) {
                    all[all.size - 1] = Branch(all.last().posts + post, item.moreReplies)
                    depth = item.depth
                }
                // Another reply at a step already taken: left to that post's own page.
            }

            // In reading order, each reply right before the replies to it: a tree, read down.
            val below = items.filter { it.depth >= 1 }
            var at = 0
            fun nodes(depth: Int): List<Node> {
                val made = mutableListOf<Node>()
                while (at < below.size && below[at].depth >= depth) {
                    val item = below[at]
                    at += 1
                    // One deeper than a reply it could hang from: nowhere to put it.
                    if (item.depth > depth) continue
                    val replies = nodes(depth + 1)
                    // One that can't be shown takes its replies with it: replies to nothing.
                    val post = item.post
                    if (post == null || item.hiddenByThreadgate) continue
                    made += Node(post, item.moreReplies, replies)
                }
                return made
            }
            val roots = nodes(1)
            return ThreadShape(
                above = above,
                startsHigher = above.firstOrNull()?.moreParents ?: false,
                focus = focus,
                // The author's replies move ahead; everything else keeps Bluesky's order.
                branches = all.filter { it.posts.firstOrNull()?.author?.did == author } + all.filter { it.posts.firstOrNull()?.author?.did != author },
                tree = roots.filter { it.post.author.did == author } + roots.filter { it.post.author.did != author },
            )
        }
    }
}

/** The order a thread's replies come in. */
enum class ReplySort {
    TOP, NEWEST, OLDEST;

    val rawValue: String get() = name.lowercase()

    /** As Bluesky's preferences keep it. */
    val preference: String get() = if (this == TOP) "hotness" else rawValue

    companion object {
        /** As Bluesky's preferences say it: its ranking is "hotness" there; anything else, ranked too. */
        fun of(preference: String?): ReplySort = when (preference) {
            "newest" -> NEWEST
            "oldest" -> OLDEST
            else -> TOP
        }
    }
}

/**
 * A post with the conversation around it: the posts it answers, then its replies, with a few levels of the
 * conversation under each, one branch at each level, as the web app asks. As a tree, more of it.
 */
suspend fun XrpcClient.thread(uri: String, sort: ReplySort = ReplySort.TOP, tree: Boolean = false): ThreadPage =
    query(
        "app.bsky.unspecced.getPostThreadV2",
        "anchor" to uri, "above" to true, "below" to if (tree) ThreadShape.TREE_DEPTH else ThreadShape.DEPTH,
        "branchingFactor" to if (tree) 6 else 1, "sort" to sort.rawValue, read = ThreadPage::read,
    )

/**
 * How a conversation goes on from a post, a stretch at a time: as it's ranked, or only by whoever wrote it (see
 * [ThreadShape.onward]). About ten steps, the most Bluesky gives at once, however many it's asked for.
 */
suspend fun XrpcClient.goOn(from: PostView, sort: ReplySort = ReplySort.TOP, own: Boolean = false): ThreadShape.Onward {
    val page = query(
        "app.bsky.unspecced.getPostThreadV2", "anchor" to from.uri, "above" to false, "below" to 20, "branchingFactor" to 1,
        "sort" to sort.rawValue, read = ThreadPage::read,
    )
    return ThreadShape.onward(page.thread, from.author.did.takeIf { own })
}

/**
 * A post of someone's and the rest of their thread after it: each of their own posts answering the one before, as far down as
 * it goes; others' replies left out. Asked on from the last till there's no more: fewer steps than asked for isn't its end.
 */
suspend fun XrpcClient.threadFrom(post: PostView): List<PostView> {
    val thread = mutableListOf(post)
    while (true) {
        val next = goOn(thread.last(), own = true)
        thread += next.posts
        if (next.posts.isEmpty() || next.more == 0) return thread
    }
}

/** A thread its author wrote as one, from its first post: their posts in order, a stretch at a time. */
suspend fun XrpcClient.ownThread(uri: String): List<PostView> {
    var found = listOf<PostView>()
    var anchor = uri
    var alone: PostView? = null
    for (round in 0 until 20) {
        val page = query(
            "app.bsky.unspecced.getPostThreadV2", "anchor" to anchor, "above" to (round == 0), "below" to 20, "branchingFactor" to 1,
            read = ThreadPage::read,
        )
        if (round == 0) alone = page.thread.firstOrNull { it.depth == 0 }?.post
        val before = found.size
        found = ThreadPage.ownThread(page.thread, found)
        // All there, or no further than last time: as far as it goes.
        val last = found.lastOrNull()
        if (found.size <= before || last == null || last.uri == anchor) break
        anchor = last.uri
    }
    if (found.isNotEmpty() && (found.size > 1 || found.first().record.reply == null)) return found
    return listOfNotNull(alone)
}

/** Whether a post is part of a thread its author wrote as one, three posts or more long: worth reading as one. */
suspend fun XrpcClient.isLongOwnThread(uri: String): Boolean {
    val page = ThreadPage.read(query("app.bsky.unspecced.getPostThreadV2", "anchor" to uri, "above" to true, "below" to 0))
    val anchor = page.thread.firstOrNull { it.depth == 0 }?.takeIf { it.opThread } ?: return false
    val seen = page.thread.count { it.depth <= 0 && it.opThread }
    return (anchor.opThreadCount ?: seen) >= 3
}

/** The replies to a post that Bluesky keeps apart from its thread, asked for only when they're wanted. */
suspend fun XrpcClient.otherReplies(uri: String): List<PostView> =
    ThreadPage.read(query("app.bsky.unspecced.getPostThreadOtherV2", "anchor" to uri)).thread.filter { it.depth == 1 }.mapNotNull { it.post }
