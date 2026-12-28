package social.parfait.kit

import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

/** Notifications about one thing, shown as one row, as Bluesky groups them: everyone who liked a post, one person liking several, a reply. */
data class NotificationRow(
    val id: String,
    val reason: Reason,
    /** Who, newest first: those Bluesky sent profiles for. */
    val authors: List<ProfileBasic>,
    /** How many there were in all: people, or posts for one person's several, or for several new ones. */
    val count: Int,
    val indexedAt: Instant,
    val isRead: Boolean,
    /** The post it's about, or is: the account's own that was liked, or the reply itself. */
    val post: PostView? = null,
    /** For a liked feed, its name. */
    val feedName: String? = null,
    /** For one person's reactions to several of the account's posts, or several new posts: each, newest first. */
    val posts: List<PostView> = emptyList(),
    /** The post's first picture, or its video's still, to show small beside the row; nothing where it may not be seen at all. */
    val thumb: String? = null,
    /** For a reply to someone else in the account's thread: who it answers, when they could be found. */
    val answers: ProfileBasic? = null,
    /** Whether that picture is one the account's settings cover: shown blurred, as the web shows it, small as it is. */
    val thumbCovered: Boolean = false,
) {
    /** What happened: as Bluesky names them, and the kinds only grouping has. */
    enum class Reason {
        LIKE, REPOST, LIKE_VIA_REPOST, REPOST_VIA_REPOST, FOLLOW, FEED_LIKE,

        /** One person reacting to several of the account's posts. */
        MANY_LIKE, MANY_REPOST,

        /** Several new posts, from one or more of the accounts it gets alerts for. */
        MANY_POSTS,

        /** Someone saying something: a post of theirs to read. A reply under the account's post but to someone else is told apart. */
        REPLY, THREAD_REPLY, MENTION, QUOTE, SUBSCRIBED_POST,
        FOLLOW_BACK, STARTER_PACK_JOINED, VERIFIED, UNVERIFIED, CONTACT_MATCH;

        /** Whether it's someone talking: shown as their post, words in full, to answer in place. */
        val isConversation: Boolean get() = this in setOf(REPLY, THREAD_REPLY, MENTION, QUOTE, SUBSCRIBED_POST)
    }

    /** How many people besides the first named: nobody for one person's several; for several new posts, all of them here. */
    val others: Int get() = when (reason) {
        Reason.MANY_LIKE, Reason.MANY_REPOST -> 0
        Reason.MANY_POSTS -> authors.size - 1
        else -> maxOf(0, count - 1)
    }

    companion object {
        /**
         * What's shown with a fresh first page laid over it, rather than swapped for it, as the web does: what's new
         * or changed from the page, in its order; what the page no longer has, within its span, gone; and past the
         * page's end, what was loaded before kept as it was. Whether any was kept.
         */
        fun lay(fresh: List<NotificationRow>, before: List<NotificationRow>): Pair<List<NotificationRow>, Boolean> {
            val oldest = fresh.lastOrNull()?.indexedAt ?: return fresh to false
            val ids = fresh.map { it.id }.toSet()
            val further = before.filter { it.indexedAt < oldest && it.id !in ids }
            return (fresh + further) to further.isNotEmpty()
        }
    }
}

/** Someone the account has muted or blocked, or who blocks it: not told of. */
internal val ProfileBasic.isHidden: Boolean
    get() = viewer?.run { muted || mutedByList != null || blocking != null || blockingByList != null || blockedBy } ?: false

/** Which notifications: all of them, the ones talking to you, or new followers. As Bluesky's own tabs, whose names the server takes. */
enum class NotificationFilter(val rawValue: String) { ALL("all"), CONVERSATIONS("conversations"), FOLLOWERS("followers") }

/** A page of notifications, grouped, and where the next one starts, if there's more. */
data class NotificationPage(
    val rows: List<NotificationRow>,
    val cursor: String?,
    /** How many of the page's are new and shown: what the bell's dot stands for. */
    val unread: Int,
    /** When the newest one listed happened, shown or not: seen up to there, and no further. */
    val newest: Instant?,
    /** People thread replies answer whose profiles didn't come with the page, by DID. */
    internal val unanswered: List<String> = emptyList(),
) {
    companion object {
        private const val PREFIX = "app.bsky.notification.getGroupedNotifications#"

        /** Groups of people about one subject. */
        private val people = mapOf(
            "likeGroup" to NotificationRow.Reason.LIKE, "repostGroup" to NotificationRow.Reason.REPOST,
            "likeViaRepostGroup" to NotificationRow.Reason.LIKE_VIA_REPOST, "repostViaRepostGroup" to NotificationRow.Reason.REPOST_VIA_REPOST,
            "followGroup" to NotificationRow.Reason.FOLLOW, "generatorLikeGroup" to NotificationRow.Reason.FEED_LIKE,
        )

        /** One person reacting to several of the account's posts. */
        private val many = mapOf(
            "multiPostLikeGroup" to NotificationRow.Reason.MANY_LIKE, "multiPostRepostGroup" to NotificationRow.Reason.MANY_REPOST,
            "multiPostLikeViaRepostGroup" to NotificationRow.Reason.MANY_LIKE, "multiPostRepostViaRepostGroup" to NotificationRow.Reason.MANY_REPOST,
        )

        /** New posts from the accounts it gets alerts for. */
        private const val ALERTS = "subscribedPostGroup"
        private val said = mapOf(
            "replyNotification" to NotificationRow.Reason.REPLY, "mentionNotification" to NotificationRow.Reason.MENTION,
            "quoteNotification" to NotificationRow.Reason.QUOTE,
        )

        /** One person, about their own account or the reader's. */
        private val one = mapOf(
            "followBackNotification" to NotificationRow.Reason.FOLLOW_BACK, "starterPackJoinedNotification" to NotificationRow.Reason.STARTER_PACK_JOINED,
            "verifiedNotification" to NotificationRow.Reason.VERIFIED, "unverifiedNotification" to NotificationRow.Reason.UNVERIFIED,
            "contactMatchNotification" to NotificationRow.Reason.CONTACT_MATCH,
        )

        /** The posts a page's groups of several name that didn't come with it, as Bluesky doesn't always send every one. */
        internal fun leftOut(body: JsonObject): List<String> {
            val came = body.arr("relatedViews").lenient { it }.mapNotNullTo(mutableSetOf()) { it.str("uri") }
            return body.arr("groups").lenient { it.needObject("kind") }
                .filter { kind -> kind.lexiconType?.removePrefix(PREFIX).let { it in many || it == ALERTS } }
                .flatMap { kind -> kind.arr("items").lenient { it.need("post") } }
                .distinct().filter { it !in came }
        }

        /**
         * A page as rows (`app.bsky.notification.getGroupedNotifications`). A group is left out if what it's about is
         * gone, if the account's settings hide it, or if it's a kind added since: left out rather than shown wrong.
         * `found`: posts it names that didn't come with it (see [leftOut]).
         */
        fun read(body: JsonObject, viewer: String, moderation: ModerationOptions, found: List<PostView> = emptyList()): NotificationPage {
            val profiles = mutableMapOf<String, ProfileBasic>()
            val posts = found.associateByTo(mutableMapOf()) { it.uri }
            val feeds = mutableMapOf<String, String>()
            for (view in body.arr("relatedViews").lenient { it }) {
                quietly {
                    when (view.lexiconType) {
                        "app.bsky.actor.defs#profileViewBasic" -> ProfileBasic.read(view).let { profiles[it.did] = it }
                        "app.bsky.feed.defs#postView" -> PostView.read(view).let { posts[it.uri] = it }
                        "app.bsky.feed.defs#generatorView" -> feeds[view.need("uri")] = view.need("displayName")
                    }
                }
            }
            fun visible(dids: List<String?>) = dids.mapNotNull { it?.let(profiles::get) }.filter { !it.isHidden }
            val groups = (body.arr("groups") ?: throw Malformed("groups")).lenient { group ->
                Triple(group, group.date("indexedAt") ?: throw Malformed("indexedAt"), group.needObject("kind"))
            }
            val rows = groups.mapNotNull { (group, indexedAt, kind) ->
                val type = kind.lexiconType ?: return@mapNotNull null
                if (!type.startsWith(PREFIX)) return@mapNotNull null
                val name = type.removePrefix(PREFIX)
                val items = kind.arr("items").lenient { it }
                fun row(
                    reason: NotificationRow.Reason, authors: List<ProfileBasic>, post: PostView? = null, feed: String? = null,
                    all: List<PostView> = emptyList(), count: Int = group.int("count") ?: 1,
                ): NotificationRow {
                    // A picture the account's settings cover is shown small, blurred, as on the web; one they won't let be
                    // seen at all, not at all.
                    val cover = post?.let { PostModeration.of(it, moderation).media }
                    val tile = if (cover?.canUncover == false) null else post?.let(MediaTile::of)
                    // Who a reply under the account's post answers, when it isn't the account.
                    val answered = if (reason == NotificationRow.Reason.THREAD_REPLY) {
                        post?.record?.reply?.let { RecordAddress.parse(it.parent.uri) }?.let { profiles[it.repo] }
                    } else null
                    return NotificationRow(
                        id = group.need("id"), reason = reason, authors = authors, count = count,
                        indexedAt = indexedAt, isRead = group.bool("isRead") ?: false, post = post, feedName = feed,
                        posts = all, thumb = tile?.thumb, answers = answered?.takeIf { !it.isHidden },
                        thumbCovered = tile != null && cover != null,
                    )
                }
                people[name]?.let { reason ->
                    val authors = visible(items.map { it.str("actor") })
                    if (authors.isEmpty()) return@mapNotNull null
                    if (reason == NotificationRow.Reason.FEED_LIKE) return@mapNotNull row(reason, authors, feed = kind.str("generator")?.let(feeds::get))
                    return@mapNotNull row(reason, authors, post = kind.str("post")?.let(posts::get))
                }
                many[name]?.let { reason ->
                    val author = visible(listOf(kind.str("actor"))).firstOrNull() ?: return@mapNotNull null
                    // The newest stands for them; unfolded, every one.
                    val all = items.mapNotNull { item -> item.str("post")?.let(posts::get) }
                    return@mapNotNull row(reason, listOf(author), post = all.firstOrNull(), all = all)
                }
                if (name in said || name == ALERTS) {
                    // New posts from accounts with alerts on come several at once, not all from one of them. Counted as those there
                    // are to read: not one deleted since, or hidden here.
                    val all = (if (name in said) listOf(kind.str("post")) else items.map { it.str("post") }).distinct()
                        .mapNotNull { it?.let(posts::get) }
                        .filter { !it.author.isHidden && !PostModeration.of(it, moderation).isFiltered }
                    val post = all.firstOrNull() ?: return@mapNotNull null
                    if (all.size > 1) {
                        return@mapNotNull row(NotificationRow.Reason.MANY_POSTS, all.map { it.author }.distinctBy { it.did }, post, all = all, count = all.size)
                    }
                    var reason = said[name] ?: NotificationRow.Reason.SUBSCRIBED_POST
                    // Bluesky tells you of a reply to someone else under your post, as the thread is yours.
                    val parent = post.record.reply?.parent?.uri
                    if (reason == NotificationRow.Reason.REPLY && parent != null && !parent.startsWith("at://$viewer/")) {
                        reason = NotificationRow.Reason.THREAD_REPLY
                    }
                    return@mapNotNull row(reason, listOf(post.author), post = post, count = 1)
                }
                one[name]?.let { reason ->
                    val author = visible(listOf(kind.str("actor"))).firstOrNull() ?: return@mapNotNull null
                    return@mapNotNull row(reason, listOf(author))
                }
                null
            }
            // Whoever a thread reply answers that didn't come with the page: asked for after.
            val unanswered = rows.filter { it.reason == NotificationRow.Reason.THREAD_REPLY && it.answers == null }
                .mapNotNull { row -> row.post?.record?.reply?.let { RecordAddress.parse(it.parent.uri)?.repo } }.distinct()
            return NotificationPage(
                rows = rows,
                cursor = body.str("cursor"),
                unread = rows.filter { !it.isRead }.sumOf { it.count },
                newest = groups.maxOfOrNull { it.second },
                unanswered = unanswered,
            )
        }
    }
}

/** Profiles by DID, asked for together, 25 at a time; without those that fail. */
internal suspend fun XrpcClient.profilesByDid(dids: List<String>): Map<String, ProfileBasic> {
    val found = mutableMapOf<String, ProfileBasic>()
    for (some in dids.distinct().chunked(25)) {
        runCatching { query("app.bsky.actor.getProfiles", "actors" to some).arr("profiles").lenient(ProfileBasic::read) }
            .getOrNull()?.forEach { found.putIfAbsent(it.did, it) }
    }
    return found
}

/** The account's notifications as Bluesky groups them, newest first: the latest, or the page after `cursor`. */
suspend fun XrpcClient.notifications(
    filter: NotificationFilter = NotificationFilter.ALL,
    cursor: String? = null,
    viewer: String,
    moderation: ModerationOptions,
): NotificationPage {
    val body = query("app.bsky.notification.getGroupedNotifications", "feed" to filter.rawValue, "limit" to 30, "cursor" to cursor)
    // Asked for together, once for the page, as many as can be. Any still missing is gone.
    val leftOut = NotificationPage.leftOut(body).take(25)
    val found = if (leftOut.isEmpty()) emptyList() else quietly { posts(leftOut) }.orEmpty()
    val page = withContext(Dispatchers.Default) { NotificationPage.read(body, viewer, moderation, found) }
    // Who thread replies answer, where the page didn't bring them: asked for together, once for the page.
    if (page.unanswered.isEmpty()) return page
    val byDid = profilesByDid(page.unanswered.take(25))
    return page.copy(
        rows = page.rows.map { row ->
            if (row.reason != NotificationRow.Reason.THREAD_REPLY || row.answers != null) return@map row
            val did = row.post?.record?.reply?.let { RecordAddress.parse(it.parent.uri)?.repo }
            row.copy(answers = did?.let(byDid::get))
        }
    )
}

/** How many notifications are new, by Bluesky's count: ones this app wouldn't show included. */
suspend fun XrpcClient.unreadNotifications(): Int = query("app.bsky.notification.getUnreadCount").int("count") ?: 0

/** Marks the account's notifications seen up to a time. */
suspend fun XrpcClient.markNotificationsSeen(upTo: Instant) {
    procedure("app.bsky.notification.updateSeen", json("seenAt" to upTo.atproto))
}
