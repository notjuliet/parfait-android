package social.parfait.kit

import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay

/**
 * One entry of a feed as shown: a post, and, for a reply, the posts it answers above it, joined by the thread's
 * line. `skipped` when there are more replies between the first and the next.
 */
data class FeedSlice(val item: FeedViewPost, val above: List<PostView> = emptyList(), val skipped: Boolean = false) {
    val id: String get() = item.id

    /**
     * What the first post above the reply answers, where it's a reply itself and what it answers isn't shown over it: the
     * thread's start shown further up the feed already, or left out by the account's settings. Bluesky's app says "Reply
     * to" whoever wrote it.
     */
    sealed interface TopAnswers {
        /** Someone's post, as the feed says whose. */
        data class Author(val who: ProfileBasic) : TopAnswers

        /** A post the feed doesn't say whose. */
        data object Post : TopAnswers
    }

    /** See [TopAnswers]: nothing where the first post above starts its thread, or none's above. */
    val topAnswers: TopAnswers?
        get() {
            val top = above.firstOrNull() ?: return null
            val answers = top.record.reply?.parent?.uri ?: return null
            val root = item.reply?.root?.post
            if (root != null && root.uri == answers) return TopAnswers.Author(root.author)
            val grandparent = item.reply?.grandparentAuthor
            if (top.uri == item.reply?.parent?.post?.uri && grandparent != null) return TopAnswers.Author(grandparent)
            return TopAnswers.Post
        }

    /** When it came: a repost's, when it was reposted; otherwise the post's. */
    internal val time: Instant
        get() = (item.reason as? FeedViewPost.Reason.Repost)?.at ?: item.post.indexedAt

    /** Whether the post at `index` above the reply is folded away while the chain is. */
    fun folds(index: Int): Boolean = above.size >= FOLD_FROM && index > 0 && index < above.size - 2

    /** How many are folded away. */
    val foldedCount: Int get() = if (above.size >= FOLD_FROM) above.size - 3 else 0

    companion object {
        /** Past this many posts above a reply, the middle of the chain folds away: its start and the last two before the reply stay. */
        const val FOLD_FROM = 5

        /**
         * A profile's posts as a pin changed here says, before Bluesky's copy catches up, as the web lays them: the
         * post pinned here at the top, marked so, and one pinned before back among the rest by when it was posted;
         * nothing pinned, after unpinning.
         */
        fun pinning(slices: List<FeedSlice>, pinned: PostView?): List<FeedSlice> {
            fun isPin(slice: FeedSlice) = slice.item.reason == FeedViewPost.Reason.Pin
            val rest = slices.filter { !isPin(it) && it.item.post.uri != pinned?.uri }.toMutableList()
            for (slice in slices.filter { isPin(it) && it.item.post.uri != pinned?.uri }) {
                if (rest.any { it.item.post.uri == slice.item.post.uri }) continue
                val at = rest.indexOfFirst { it.time < slice.item.post.indexedAt }.takeIf { it >= 0 } ?: rest.size
                rest.add(at, FeedSlice(FeedViewPost(slice.item.post)))
            }
            pinned ?: return rest
            return listOf(FeedSlice(FeedViewPost(pinned, FeedViewPost.Reason.Pin))) + rest
        }
    }
}

object FeedSlices {
    /** The most posts followed up a conversation for one entry of a feed. */
    const val MAX_CHAIN = 20

    /**
     * Groups replies with what they answer, as a thread reads: the start of the thread, then the replies leading
     * down to the reply. They're followed up as far as the feed already has them, so a conversation whose posts
     * came in as separate entries reads as one, not in pieces. A post already shown that way isn't shown again
     * further down, on its own. A repost stays as it is.
     *
     * @param shown Rows already shown, which keep the shape they had: a page coming in after them could bring a
     *   post further up one's conversation, and the row would grow above what's being read. The posts in them
     *   are as they now are.
     * @param shows Whether a post may be shown above a reply: not one the account's settings leave out, nor one
     *   deleted. It ends the chain; what's above is left to the thread.
     */
    fun group(items: List<FeedViewPost>, shown: List<FeedSlice> = emptyList(), shows: (PostView) -> Boolean = { true }): List<FeedSlice> {
        // Every post the feed has brought, as an entry or as what an entry replies to.
        val known = mutableMapOf<String, PostView>()
        for (item in items) {
            known[item.post.uri] = item.post
            for (post in listOfNotNull(item.reply?.parent?.post, item.reply?.root?.post)) known.putIfAbsent(post.uri, post)
        }
        val before = mutableMapOf<String, FeedSlice>()
        for (slice in shown) before.putIfAbsent(slice.id, slice)
        val seen = mutableSetOf<String>()
        val slices = mutableListOf<FeedSlice>()
        // A feed can bring an entry again further down: the first stays.
        for (item in items.distinctBy { it.id }) {
            val was = before[item.id]
            if (was != null) {
                val above = was.above.map { known[it.uri] ?: it }.filter(shows)
                seen += above.map { it.uri }
                seen += item.post.uri
                slices += FeedSlice(item, above, was.skipped)
                continue
            }
            if (item.post.uri in seen && item.reason == null) continue
            val above = mutableListOf<PostView>()
            var skipped = false
            if (item.reason == null) {
                // Up the conversation, one post at a time, while the feed has the next one up.
                val chain = mutableListOf<PostView>()
                var at = item.reply?.parent?.post
                while (at != null && shows(at) && at.uri !in seen && chain.size < MAX_CHAIN) {
                    chain.add(0, at)
                    at = at.record.reply?.let { known[it.parent.uri] }
                }
                val first = chain.firstOrNull()
                if (first != null) {
                    val root = item.reply?.root?.post
                    if (root != null && root.uri != first.uri && shows(root) && root.uri !in seen) {
                        above += root
                        // The chain stops short of the start: there's more between.
                        skipped = first.record.reply?.parent?.uri != root.uri
                    }
                    above += chain
                }
            }
            seen += above.map { it.uri }
            seen += item.post.uri
            slices += FeedSlice(item, above, skipped)
        }
        return slices
    }
}

/** What an account's Following leaves out, of what it would otherwise show. */
data class HomeView(val hideReplies: Boolean = false, val hideReposts: Boolean = false, val hideQuotePosts: Boolean = false)

/** What a feed leaves out of what it's brought, as Bluesky's app does. */
enum class FeedTuning {
    /** Following, and lists: only the replies you'd follow. */
    FOLLOWING,

    /** A custom feed: everything it brings. */
    CUSTOM,

    /** Not a feed: someone's posts, a search, a post's quotes. Kept as they come. */
    NONE;

    /** Whether it's a feed, which leaves out posts in muted threads and reposts by those whose reposts are hidden. */
    val isFeed: Boolean get() = this != NONE

    /**
     * Whether a feed keeps an entry. A `following` feed keeps a reply only when it's from you or someone you
     * follow, and either stays within its author's own thread or answers someone you follow (or you) just above
     * it, two above, or at the thread's start; and never one whose thread can't be seen.
     */
    fun keeps(item: FeedViewPost, viewer: String?, view: HomeView = HomeView()): Boolean {
        if (this != FOLLOWING) return true
        if (view.hideQuotePosts && item.post.embed?.quote != null) return false
        // A repost is about the post, not the conversation it's in.
        if (item.reason is FeedViewPost.Reason.Repost) return !view.hideReposts
        if (item.post.record.reply == null) return true
        val parent = item.reply?.parent?.post ?: return false
        val root = item.reply.root.post ?: return false

        val author = item.post.author
        val above = listOfNotNull(parent.author, item.reply.grandparentAuthor, root.author)
        val ownThread = above.all { it.did == author.did }
        // With replies turned off, only an author carrying on their own thread.
        if (view.hideReplies) return ownThread
        fun followed(who: ProfileBasic) = who.did == viewer || who.viewer?.following != null
        if (!followed(author)) return false
        return ownThread || above.any { it.did != author.did && followed(it) }
    }
}

// Reading feeds

/** Posts by address, as Bluesky has them now; one it doesn't have yet is left out. */
suspend fun XrpcClient.posts(uris: List<String>): List<PostView> =
    query("app.bsky.feed.getPosts", "uris" to uris) { it.arr("posts").lenient(PostView::read) }

/**
 * A post just made, or a thread's posts in order, once Bluesky has them to show: it takes a moment to get there, so
 * they're asked for again, a little longer apart each time, for about eleven seconds, as the iOS app does. Those that
 * have come by then, up to the first that hasn't.
 */
suspend fun XrpcClient.arrived(uris: List<String>): List<PostView> {
    var come = emptyList<PostView>()
    repeat(8) { attempt ->
        delay(400L + attempt * 300L)
        try {
            val found = uris.chunked(MOST_POSTS).flatMap { posts(it) }.associateBy { it.uri }
            come = uris.map { found[it] }.takeWhile { it != null }.filterNotNull()
            if (come.size == uris.size) return come
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Asked again next time round.
        }
    }
    return come
}

/** How many posts Bluesky gives at a time by their addresses. */
private const val MOST_POSTS = 25

/** The account's Following feed. */
suspend fun XrpcClient.timeline(cursor: String? = null, limit: Int = 30): FeedPage =
    query("app.bsky.feed.getTimeline", "limit" to limit, "cursor" to cursor, read = FeedPage::read)

/**
 * A custom feed, by its address, told the languages its reader reads, as Bluesky's app tells it: Discover shows only posts
 * in them. Without them, nothing's said, and a feed shows posts in any.
 */
suspend fun XrpcClient.feed(uri: String, langs: List<String> = emptyList(), cursor: String? = null, limit: Int = 30): FeedPage =
    query(
        "app.bsky.feed.getFeed",
        listOfNotNull("feed" to uri, "limit" to limit.toString(), cursor?.let { "cursor" to it }),
        if (langs.isEmpty()) emptyMap() else mapOf("accept-language" to langs.joinToString(",")),
        FeedPage::read,
    )

/** A list's posts, by the list's address. */
suspend fun XrpcClient.listFeed(uri: String, cursor: String? = null, limit: Int = 30): FeedPage =
    query("app.bsky.feed.getListFeed", "list" to uri, "limit" to limit, "cursor" to cursor, read = FeedPage::read)

/** Someone's posts of a kind, as their profile shows them; with `pins`, their pinned post first. */
internal suspend fun XrpcClient.authorFeed(actor: String, filter: String, cursor: String?, limit: Int, pins: Boolean): FeedPage =
    query(
        "app.bsky.feed.getAuthorFeed", "actor" to actor, "filter" to filter, "includePins" to pins,
        "limit" to limit, "cursor" to cursor, read = FeedPage::read,
    )

/** Someone, as beside a post, by handle or DID. */
suspend fun XrpcClient.profile(actor: String): ProfileBasic = ProfileBasic.read(query("app.bsky.actor.getProfile", "actor" to actor))

/** Someone, as their profile shows them. */
suspend fun XrpcClient.profileDetailed(actor: String): ProfileDetailed =
    ProfileDetailed.read(query("app.bsky.actor.getProfile", "actor" to actor))

/**
 * Why Bluesky won't show an account, when that's how it is for now and trying again won't help: turned off by its
 * owner, suspended, or not there at all (deleted, or never was). As the web and the iOS app say it.
 */
enum class Unavailable(val title: String) {
    DEACTIVATED("This account is deactivated"),
    SUSPENDED("This account has been suspended"),
    MISSING("This account doesn't exist");

    companion object {
        /** What a refusal of someone's profile says of them, if it's one of these. */
        fun of(error: Throwable): Unavailable? = when ((error as? XrpcError)?.error) {
            "AccountDeactivated" -> DEACTIVATED
            "AccountTakedown" -> SUSPENDED
            "InvalidRequest" -> MISSING
            else -> null
        }
    }
}

/** People whose name or handle starts as typed: for suggesting a mention. */
suspend fun XrpcClient.suggestPeople(typed: String, limit: Int = 5): List<ProfileBasic> =
    query("app.bsky.actor.searchActorsTypeahead", "q" to typed, "limit" to limit).arr("actors").lenient(ProfileBasic::read)
