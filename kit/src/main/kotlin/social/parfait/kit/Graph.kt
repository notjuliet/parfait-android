package social.parfait.kit

import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl

/** The kinds of someone's posts a profile lists. */
enum class AuthorSection(internal val filter: String) {
    /** What they've posted and reposted, with their own threads. */
    POSTS("posts_and_author_threads"),

    /** Their replies as well. */
    REPLIES("posts_with_replies"),

    /** Only posts with pictures or video. */
    MEDIA("posts_with_media"),

    /** What they've liked: listed on the account's own profile. */
    LIKES(""),
}

/** A section of someone's posts, as their profile lists them. */
suspend fun XrpcClient.authorFeed(actor: String, section: AuthorSection, cursor: String? = null, limit: Int = 30): FeedPage {
    if (section == AuthorSection.LIKES) return likes(actor, cursor, limit)
    // Their pinned post leads their posts alone.
    val page = authorFeed(actor, section.filter, cursor, limit, pins = section == AuthorSection.POSTS && cursor == null)
    // Replies is what they've written: not their reposts, which Bluesky's list for it has too.
    if (section != AuthorSection.REPLIES) return page
    return page.copy(feed = page.feed.filter { it.reason !is FeedViewPost.Reason.Repost })
}

/** What the account itself has liked, as Bluesky lists it to it: for Saved. */
suspend fun XrpcClient.ownLikes(actor: String, cursor: String? = null, limit: Int = 30): FeedPage =
    query("app.bsky.feed.getActorLikes", "actor" to actor, "limit" to limit, "cursor" to cursor, read = FeedPage::read)

/**
 * What someone has liked, newest first. Bluesky only lists an account's likes to itself, but likes are public
 * records: they're read from the account's own server, then the posts are looked up as this client sees them. Posts
 * that are gone, or that it can't see, are left out. The web app's `actorLikes`.
 */
suspend fun XrpcClient.likes(actor: String, cursor: String? = null, limit: Int = 30, resolver: IdentityResolver = IdentityResolver()): FeedPage = coroutineScope {
    val identity = resolver.resolve(actor)
    val own = XrpcClient(PublicTransport(identity.pds.toHttpUrl()))
    val page = own.query("com.atproto.repo.listRecords", "repo" to identity.did, "collection" to "app.bsky.feed.like", "limit" to limit, "cursor" to cursor)
    val records = page.arr("records").lenient { it }
    val uris = records.mapNotNull { it.obj("value")?.obj("subject")?.str("uri") }.filter { "/app.bsky.feed.post/" in it }
    // At most 25 posts per lookup.
    val found = uris.chunked(25).map { chunk -> async { posts(chunk) } }.awaitAll().flatten().associateBy { it.uri }
    FeedPage(
        uris.mapNotNull { found[it]?.let(::FeedViewPost) },
        // An empty page can still have more after it, if every post on it is gone.
        if (records.isEmpty()) null else page.str("cursor"),
    )
}

/** A page of the people around an account, and where the next starts. */
suspend fun XrpcClient.people(kind: PeopleKind, actor: String, cursor: String? = null, limit: Int = 50): Pair<List<ProfileBasic>, String?> {
    if (kind == PeopleKind.MEMBERS) {
        val page = query("app.bsky.graph.getList", "list" to actor, "limit" to limit, "cursor" to cursor)
        return page.arr("items").lenient { ProfileBasic.read(it.needObject("subject")) } to page.str("cursor")
    }
    val method = when (kind) {
        PeopleKind.FOLLOWERS -> "app.bsky.graph.getFollowers"
        PeopleKind.FOLLOWING -> "app.bsky.graph.getFollows"
        PeopleKind.KNOWN -> "app.bsky.graph.getKnownFollowers"
        PeopleKind.MUTED -> "app.bsky.graph.getMutes"
        PeopleKind.BLOCKED -> "app.bsky.graph.getBlocks"
        PeopleKind.MEMBERS -> error("asked above")
    }
    // Mutes and blocks are the asking account's own: nobody's named.
    val own = kind == PeopleKind.MUTED || kind == PeopleKind.BLOCKED
    val page = query(method, "actor" to if (own) null else actor, "limit" to limit, "cursor" to cursor)
    val listed = page.arr("followers") ?: page.arr("follows") ?: page.arr("mutes") ?: page.arr("blocks")
    return listed.lenient(ProfileBasic::read) to page.str("cursor")
}

/** A page of who liked a post, most recent first, and where the next starts. */
suspend fun XrpcClient.likers(uri: String, cursor: String? = null, limit: Int = 50): Pair<List<ProfileBasic>, String?> {
    val page = query("app.bsky.feed.getLikes", "uri" to uri, "limit" to limit, "cursor" to cursor)
    return page.arr("likes").lenient { ProfileBasic.read(it.needObject("actor")) } to page.str("cursor")
}

/** A page of who reposted a post, and where the next starts. */
suspend fun XrpcClient.reposters(uri: String, cursor: String? = null, limit: Int = 50): Pair<List<ProfileBasic>, String?> {
    val page = query("app.bsky.feed.getRepostedBy", "uri" to uri, "limit" to limit, "cursor" to cursor)
    return page.arr("repostedBy").lenient(ProfileBasic::read) to page.str("cursor")
}

/** A page of the posts quoting one, as a feed of them: the newest first, Bluesky's own default, or the most liked. */
suspend fun XrpcClient.quotes(uri: String, top: Boolean = false, cursor: String? = null, limit: Int = 30): FeedPage =
    query("app.bsky.feed.getQuotes", "uri" to uri, "limit" to limit, "cursor" to cursor, "sort" to if (top) "top" else null) { page ->
        FeedPage(page.arr("posts").lenient(PostView::read).map(::FeedViewPost), page.str("cursor"))
    }

/** A page of the feeds someone made. */
suspend fun XrpcClient.feeds(actor: String, cursor: String? = null, limit: Int = 50): Pair<List<FeedInfo>, String?> {
    val page = query("app.bsky.feed.getActorFeeds", "actor" to actor, "limit" to limit, "cursor" to cursor)
    return page.arr("feeds").lenient(FeedInfo::read) to page.str("cursor")
}

/** A page of the lists someone made, to read and to moderate by alike. */
suspend fun XrpcClient.lists(actor: String, cursor: String? = null, limit: Int = 50): Pair<List<ListInfo>, String?> {
    val page = query(
        "app.bsky.graph.getLists", "actor" to actor, "limit" to limit, "cursor" to cursor, "purposes" to listOf("curatelist", "modlist"),
    )
    return page.arr("lists").lenient(ListInfo::read) to page.str("cursor")
}

/** A page of the starter packs someone made. */
suspend fun XrpcClient.starterPacks(actor: String, cursor: String? = null, limit: Int = 50): Pair<List<StarterPackInfo>, String?> {
    val page = query("app.bsky.graph.getActorStarterPacks", "actor" to actor, "limit" to limit, "cursor" to cursor)
    return page.arr("starterPacks").lenient(StarterPackInfo::read) to page.str("cursor")
}

/** A starter pack, whole: what it's called and for, who made it, the list of its people, and the feeds it suggests. */
data class StarterPack(
    val info: StarterPackInfo,
    val feeds: List<FeedInfo>,
    /** How many people it brings, when Bluesky says. */
    val people: Int?,
) {
    companion object {
        fun read(body: JsonObject): StarterPack {
            val info = StarterPackInfo.read(body)
            return StarterPack(info, body.arr("feeds").lenient(FeedInfo::read), body.obj("list")?.int("listItemCount") ?: info.people)
        }
    }
}

/** A starter pack, by its address. */
suspend fun XrpcClient.starterPack(uri: String): StarterPack =
    StarterPack.read(query("app.bsky.graph.getStarterPack", "starterPack" to uri).needObject("starterPack"))

/** Everyone on a list, read in full: a starter pack holds at most 150. */
suspend fun XrpcClient.everyone(list: String): List<ProfileBasic> {
    val found = mutableListOf<ProfileBasic>()
    var cursor: String? = null
    repeat(4) {
        val (people, next) = people(PeopleKind.MEMBERS, list, cursor, 100)
        found += people
        cursor = next ?: return found
    }
    return found
}

/** Follows several people as an account, in a few writes rather than one each: where each follow is, by who it's of. */
suspend fun XrpcClient.followAll(people: List<String>, did: String): Map<String, String> {
    val createdAt = Instant.now().atproto
    val made = mutableMapOf<String, String>()
    var failure: Exception? = null
    for (batch in people.chunked(50)) {
        val writes = batch.map { who ->
            json(
                "\$type" to "com.atproto.repo.applyWrites#create", "collection" to "app.bsky.graph.follow",
                "value" to json("\$type" to "app.bsky.graph.follow", "subject" to who, "createdAt" to createdAt),
            )
        }
        try {
            val results = applyWrites(writes, did)
            batch.zip(results).forEach { (who, result) -> result.str("uri")?.let { made[who] = it } }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure = error
        }
    }
    // Not one followed: say why.
    if (made.isEmpty()) failure?.let { throw it }
    return made
}

/** A page of the account's bookmarked posts, newest first, as a feed of them. One since deleted, or behind a block, is left out. */
suspend fun XrpcClient.bookmarks(cursor: String? = null, limit: Int = 30): FeedPage {
    val page = query("app.bsky.bookmark.getBookmarks", "limit" to limit, "cursor" to cursor)
    return FeedPage(page.arr("bookmarks").lenient { FeedViewPost(PostView.read(it.needObject("item"))) }, page.str("cursor"))
}

/** Reporting through an account's own server to a moderation service: Bluesky's unless said. */
fun XrpcClient.Companion.reporting(session: OAuthSession, labeler: String = Bluesky.LABELER): XrpcClient =
    XrpcClient(session, "$labeler#atproto_labeler")

/** Sends a report, for a reason as the service it goes to takes it; throws if it isn't taken. */
suspend fun XrpcClient.report(subject: Reporting.Subject, reasonType: String, note: String) {
    val reported = when (subject) {
        is Reporting.Subject.Post -> json("\$type" to "com.atproto.repo.strongRef", "uri" to subject.uri, "cid" to subject.cid)
        is Reporting.Subject.Account -> json("\$type" to "com.atproto.admin.defs#repoRef", "did" to subject.did)
    }
    val trimmed = Compose.trimmed(note)
    procedure(
        "com.atproto.moderation.createReport",
        json("reasonType" to reasonType, "subject" to reported, "reason" to trimmed.takeIf { it.isNotEmpty() }?.take(Reporting.MAX_NOTE)),
    )
}

// Telling a custom feed what's done with its posts

/**
 * What's done with a custom feed's posts, told to whoever runs it when the feed asks to be (its
 * `acceptsInteractions`): which posts were seen, opened, liked, reposted, answered or quoted, and when asked, to
 * show more or fewer like one.
 */
enum class FeedEvent(val rawValue: String) {
    SEEN("interactionSeen"), CLICKTHROUGH("clickthroughItem"), LIKE("interactionLike"), REPOST("interactionRepost"),
    REPLY("interactionReply"), QUOTE("interactionQuote"), MORE("requestMore"), LESS("requestLess"),
}

/** One thing done with one post, as a feed is told it. */
data class FeedInteraction(val item: String, val event: String, val feedContext: String?, val reqId: String?) {
    constructor(item: String, event: FeedEvent, feedContext: String?, reqId: String?) :
        this(item, "app.bsky.feed.defs#${event.rawValue}", feedContext, reqId)

    val json: JsonObject get() = json("item" to item, "event" to event, "feedContext" to feedContext, "reqId" to reqId)
}

/** Whether a sign-in may tell feeds: one made with full access, or that asked for it by name. */
fun mayTellFeeds(scope: String): Boolean =
    scope.split(" ").any { it == "transition:generic" || it.startsWith("rpc:app.bsky.feed.sendInteractions") }

/** Asking a feed's own service, through the account's server, as the account. */
fun XrpcClient.Companion.feedService(service: String, session: OAuthSession): XrpcClient = XrpcClient(session, "$service#bsky_fg")

/** Tells a feed's service what was done with its posts. */
suspend fun XrpcClient.sendInteractions(interactions: List<FeedInteraction>) {
    procedure("app.bsky.feed.sendInteractions", json("interactions" to interactions.map { it.json }))
}

/** A custom feed as Bluesky describes it, by its address. */
suspend fun XrpcClient.feedInfo(uri: String): FeedInfo = FeedInfo.read(query("app.bsky.feed.getFeedGenerator", "feed" to uri).needObject("view"))
