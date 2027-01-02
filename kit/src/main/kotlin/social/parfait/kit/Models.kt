package social.parfait.kit

import java.net.URI
import java.time.Instant
import kotlinx.serialization.json.JsonObject

/** Someone as they show beside a post: who they are, and their picture. */
data class ProfileBasic(
    val did: String,
    val handle: String,
    val displayName: String? = null,
    val avatar: String? = null,
    /** Labels on the account or its profile. */
    val labels: List<Label> = emptyList(),
    /** How the account looking stands with them: muted, blocked, followed. */
    val viewer: Viewer? = null,
    /** Whom they take messages from, where it's said: "all", "following" or "none". */
    val allowsMessagesFrom: String? = null,
    /** What they've said they're doing just now, as Bluesky sends it along with them. */
    internal val liveStatus: LiveStatus? = null,
) {
    /** Whether they've a handle that works: one that doesn't lead back to them, Bluesky gives as this, the same for all. */
    val hasHandle: Boolean get() = handle != "handle.invalid"

    /** How the account looking stands with someone, as each post says of its author. */
    data class Viewer(
        val muted: Boolean = false,
        /** Only their reposts muted, out of feeds ("Hide reposts in feeds"), not them. */
        val mutedOnlyReposts: Boolean = false,
        /** The list of theirs that mutes them, by name, if one does. */
        val mutedByList: String? = null,
        /** The address of the block, if they're blocked. */
        val blocking: String? = null,
        val blockingByList: String? = null,
        val blockedBy: Boolean = false,
        /** The address of the follow, if they're followed. */
        val following: String? = null,
        /** The address of their follow, if they follow the account looking. */
        val followedBy: String? = null,
    ) {
        companion object {
            fun read(body: JsonObject) = Viewer(
                muted = body.bool("muted") ?: false,
                mutedOnlyReposts = body.bool("mutedOnlyReposts") ?: false,
                mutedByList = body.obj("mutedByList")?.str("name"),
                blocking = body.str("blocking"),
                blockingByList = body.obj("blockingByList")?.str("name"),
                blockedBy = body.bool("blockedBy") ?: false,
                following = body.str("following"),
                followedBy = body.str("followedBy"),
            )
        }
    }

    /**
     * Their name as it's shown, as the web shows it: their display name if it has anything to see in it, else
     * their handle. One that turns the direction of what follows it is shut in on its own.
     */
    val name: String get() = givenName ?: handle

    /** Their display name, if they have one with anything to see in it. */
    val givenName: String? get() = DisplayName.visible(displayName)

    /**
     * Who they are where that stands by itself, as in a list or over a post: their name, or with none their @handle, as
     * the web has it. In a sentence or a title, [name].
     */
    val called: String get() = givenName ?: "@$handle"

    /** Their stream, while they're live, as their status says. */
    val live: LiveStatus.Stream? get() = liveStatus?.stream()

    /** Their stream at a moment: gone once it's past the time it was set to end. */
    fun live(now: Instant): LiveStatus.Stream? = liveStatus?.stream(now)

    /**
     * Whether they take messages from an account: from everyone, or from those they follow (Bluesky's default,
     * when they haven't said), and never across a block.
     */
    fun takesMessages(me: String): Boolean {
        if (did == me || viewer?.blocking != null || viewer?.blockedBy == true) return false
        val allow = allowsMessagesFrom ?: "following"
        return allow == "all" || (allow == "following" && viewer?.followedBy != null)
    }

    companion object {
        fun read(body: JsonObject) = ProfileBasic(
            did = body.need("did"),
            handle = body.need("handle"),
            displayName = body.str("displayName"),
            // A picture's address that isn't one is no picture, not a post that can't be read.
            avatar = body.str("avatar")?.takeIf(::isAddress),
            labels = body.arr("labels").lenient(Label::read),
            viewer = body.obj("viewer")?.let { runCatching { Viewer.read(it) }.getOrNull() },
            allowsMessagesFrom = body.obj("associated")?.obj("chat")?.str("allowIncoming"),
            liveStatus = body.obj("status")?.let { runCatching { LiveStatus.read(it) }.getOrNull() },
        )
    }
}

internal fun isAddress(text: String): Boolean = runCatching { URI(text).scheme != null }.getOrDefault(false)

/** One of the links a profile lists: where it leads, its title if it has one, and its icon. */
data class ProfileLink(val url: String, val title: String?, val icon: String?) {
    /** What it shows as: its own title; for a bare one, a well-known site's name, or its site's address. */
    val label: String get() = title ?: SiteLinks.knownName(url) ?: SiteLinks.host(url) ?: url

    /** Its icon, or its site's, from Bluesky's link service. */
    val shownIcon: String? get() = icon ?: SiteLinks.icon(url)

    companion object {
        fun read(body: JsonObject) = ProfileLink(
            url = body.need("url"),
            title = body.str("title")?.takeIf { it.isNotBlank() },
            icon = body.str("icon")?.takeIf(::isAddress),
        )
    }
}

/** What a link saved bare shows: some sites' names, known here, and any site's icon from Bluesky's link service. */
object SiteLinks {
    private val known = listOf(
        Triple("github.com", "/sponsors/", "GitHub Sponsors"), Triple("ko-fi.com", null, "Ko-fi"),
        Triple("patreon.com", null, "Patreon"), Triple("buymeacoffee.com", null, "Buy Me a Coffee"),
        Triple("liberapay.com", null, "Liberapay"), Triple("opencollective.com", null, "Open Collective"),
        Triple("paypal.me", null, "PayPal"),
    )

    fun host(url: String): String? = runCatching { URI(url).host }.getOrNull()?.removePrefix("www.")

    fun knownName(url: String): String? {
        val parsed = runCatching { URI(url) }.getOrNull() ?: return null
        val host = host(url) ?: return null
        return known.firstOrNull { (site, path, _) -> site == host && (path == null || (parsed.path ?: "").startsWith(path)) }?.third
    }

    fun icon(url: String): String? {
        val parsed = runCatching { URI(url) }.getOrNull() ?: return null
        val scheme = parsed.scheme ?: return null
        val host = parsed.host ?: return null
        return "https://cardyb.bsky.app/v1/favicon?url=" + "$scheme://$host".formEncoded
    }
}

/** Someone as their profile shows them (`app.bsky.actor.defs#profileViewDetailed`). */
data class ProfileDetailed(
    val basic: ProfileBasic,
    val description: String,
    val pronouns: String,
    val links: List<ProfileLink>,
    val banner: String?,
    val followersCount: Int,
    val followsCount: Int,
    val postsCount: Int,
    val knownFollowers: KnownFollowers?,
    val feedCount: Int,
    val listCount: Int,
    val starterPackCount: Int,
    val isLabeler: Boolean,
    /** What the account looking is told of when they post. */
    val postNotices: PostSubscription,
    /** Who they let be told when they post. */
    val allowsNotices: PostNotices,
) {
    data class KnownFollowers(val count: Int, val followers: List<ProfileBasic>)

    companion object {
        fun read(body: JsonObject): ProfileDetailed {
            val listed = body.arr("links").lenient(ProfileLink::read)
            val website = body.str("website")
            val links = (if (listed.isEmpty()) listOfNotNull(website?.let { ProfileLink(it, null, null) }) else listed)
                .filter { it.url.lowercase().startsWith("https://") || it.url.lowercase().startsWith("http://") }
            val viewer = body.obj("viewer")
            val known = viewer?.obj("knownFollowers")?.let {
                KnownFollowers(it.int("count") ?: 0, it.arr("followers").lenient(ProfileBasic::read))
            }
            val associated = body.obj("associated")
            val subscription = viewer?.obj("activitySubscription")
            return ProfileDetailed(
                basic = ProfileBasic.read(body),
                description = body.str("description") ?: "",
                pronouns = (body.str("pronouns") ?: "").trim(),
                links = links,
                banner = body.str("banner")?.takeIf(::isAddress),
                followersCount = body.int("followersCount") ?: 0,
                followsCount = body.int("followsCount") ?: 0,
                postsCount = body.int("postsCount") ?: 0,
                knownFollowers = known?.takeIf { it.count > 0 },
                feedCount = associated?.int("feedgens") ?: 0,
                listCount = associated?.int("lists") ?: 0,
                starterPackCount = associated?.int("starterPacks") ?: 0,
                isLabeler = associated?.bool("labeler") ?: false,
                postNotices = subscription?.let { PostSubscription(it.bool("post") ?: false, it.bool("reply") ?: false) }
                    ?: PostSubscription.NONE,
                allowsNotices = PostNotices.of(associated?.obj("activitySubscription")?.get("allowSubscriptions")),
            )
        }
    }
}

/** What someone's followed for: being told when they post, and when they reply too. */
data class PostSubscription(val post: Boolean, val reply: Boolean) {
    val isOn: Boolean get() = post || reply

    companion object {
        val NONE = PostSubscription(post = false, reply = false)
        val POSTS = PostSubscription(post = true, reply = false)
    }
}

/** A post as its author wrote it (`app.bsky.feed.post`): its words, and what in them is a link, a mention or a tag. */
data class PostRecord(
    val text: String,
    val facets: List<Facet>? = null,
    /** When its author says it was written, if that reads as a date: it's theirs to write. */
    val createdAt: Instant? = null,
    val langs: List<String>? = null,
    /** Tags given apart from the text, which don't show in it. */
    val tags: List<String> = emptyList(),
    /** What it answers, if it's a reply. */
    val reply: ReplyRefs? = null,
    /** The post it quotes, by address, as it was written: there even once its author has taken it out of the quote. */
    val quotes: String? = null,
    /** The version of the post it quotes it points to: another may be shown, edited since. */
    val quotedCid: String? = null,
    /** The app it was posted from, where it says: anyone's own words, so only shown as text. */
    val via: String? = null,
) {
    /** Every tag on it: those given apart, and those in its text. */
    val allTags: List<String>
        get() = tags + (facets ?: emptyList()).flatMap { it.features }.mapNotNull { (it as? Facet.Feature.Tag)?.tag }

    /** Where its thread starts: the post itself, if it starts one. */
    fun root(uri: String): String = reply?.root?.uri ?: uri

    companion object {
        val EMPTY = PostRecord(text = "")

        fun read(body: JsonObject): PostRecord {
            val embed = body.obj("embed")?.obj("record")
            return PostRecord(
                text = body.str("text") ?: "",
                facets = body.arr("facets")?.let { array -> array.lenient(Facet::read) },
                createdAt = body.date("createdAt"),
                langs = body.strings("langs"),
                tags = body.strings("tags") ?: emptyList(),
                reply = body.obj("reply")?.let { runCatching { ReplyRefs.read(it) }.getOrNull() },
                // A quote's address: in the embed's record, or, with media, in that record's record.
                quotes = embed?.let { it.str("uri") ?: it.obj("record")?.str("uri") },
                quotedCid = embed?.let { it.str("cid") ?: it.obj("record")?.str("cid") },
                via = body.str("via")?.trim()?.takeIf { it.isNotEmpty() },
            )
        }
    }
}

/** A post as the AppView hands it over (`app.bsky.feed.defs#postView`): the record, its author, what's attached, and its counts. */
data class PostView(
    val uri: String,
    val cid: String,
    val author: ProfileBasic,
    val record: PostRecord,
    val embed: Embed? = null,
    val replyCount: Int = 0,
    val repostCount: Int = 0,
    val likeCount: Int = 0,
    val quoteCount: Int = 0,
    val indexedAt: Instant,
    val viewer: Viewer? = null,
    /** Labels on the post itself, its author's own among them. */
    val labels: List<Label> = emptyList(),
    /** Who its author lets reply, where they've limited it: on a thread's first post. */
    val threadgate: Threadgate? = null,
    /** When the version shown was made by an edit: none for a post never edited. */
    val editedAt: Instant? = null,
) {
    /** The post as another version of it shows it: its words, what it shows and when it was edited; its counts and the account's part in it as they are here. */
    fun showing(version: PostView): PostView = copy(cid = version.cid, record = version.record, embed = version.embed, editedAt = version.editedAt)

    /** What the account looking has done with it: the address of its like or repost, if any. */
    data class Viewer(
        val like: String? = null,
        val repost: String? = null,
        val bookmarked: Boolean? = null,
        val replyDisabled: Boolean? = null,
        val embeddingDisabled: Boolean? = null,
        val pinned: Boolean? = null,
        val threadMuted: Boolean? = null,
    ) {
        companion object {
            fun read(body: JsonObject) = Viewer(
                body.str("like"), body.str("repost"), body.bool("bookmarked"), body.bool("replyDisabled"),
                body.bool("embeddingDisabled"), body.bool("pinned"), body.bool("threadMuted"),
            )
        }
    }

    /** The post's key in its author's repository: the last part of its address. */
    val rkey: String get() = uri.split("/").last()

    /** How much it's been taken up with, all told: the copy with more is the later one. */
    internal val taken: Int get() = replyCount + repostCount + likeCount + quoteCount

    companion object {
        fun read(body: JsonObject) = PostView(
            uri = body.need("uri"),
            cid = body.need("cid"),
            author = ProfileBasic.read(body.needObject("author")),
            record = body.obj("record")?.let { runCatching { PostRecord.read(it) }.getOrNull() } ?: PostRecord.EMPTY,
            embed = body.obj("embed")?.let { runCatching { Embed.read(it) }.getOrNull() }?.seen,
            replyCount = body.int("replyCount") ?: 0,
            repostCount = body.int("repostCount") ?: 0,
            likeCount = body.int("likeCount") ?: 0,
            quoteCount = body.int("quoteCount") ?: 0,
            indexedAt = body.date("indexedAt") ?: throw Malformed("no indexedAt"),
            viewer = body.obj("viewer")?.let(Viewer::read),
            labels = body.arr("labels").lenient(Label::read),
            threadgate = body.obj("threadgate")?.let { runCatching { Threadgate.read(it) }.getOrNull() },
            editedAt = body.date("editedAt"),
        )
    }
}

/** A post in a feed (`app.bsky.feed.defs#feedViewPost`): the post, why it's there if not for itself, and what it answers. */
data class FeedViewPost(
    val post: PostView,
    val reason: Reason? = null,
    /** For a reply, what the feed brought of the conversation it's in. */
    val reply: ReplyContext? = null,
    /** What a custom feed said about the post, to be given back when it's told what's done with it. */
    val feedContext: String? = null,
    /** The request the page it came in was answered for, when the feed said: given back too. */
    val reqId: String? = null,
    /** Who it answers, looked up by the address it replies to, where nothing came with it to say. */
    val answers: ProfileBasic? = null,
) {
    /** What a feed brings with a reply: the post it answers, the one its thread started from, and who wrote the one above. */
    data class ReplyContext(val root: Node, val parent: Node, val grandparentAuthor: ProfileBasic? = null)

    /** A post of a conversation as a feed brings it: there, or a note that it's blocked or gone. */
    sealed interface Node {
        data class Post(val view: PostView) : Node
        data object Blocked : Node
        data object NotFound : Node

        val post: PostView? get() = (this as? Post)?.view

        companion object {
            fun read(body: JsonObject): Node = when (body.lexiconType) {
                "app.bsky.feed.defs#blockedPost" -> Blocked
                "app.bsky.feed.defs#notFoundPost" -> NotFound
                else -> Post(PostView.read(body))
            }
        }
    }

    sealed interface Reason {
        data class Repost(val by: ProfileBasic, val at: Instant?) : Reason
        data object Pin : Reason
        data class Other(val type: String) : Reason
    }

    /** Whether it goes on its author's own thread: a reply to their own post, in a thread they started. */
    val continuesOwnThread: Boolean
        get() {
            val reply = post.record.reply ?: return false
            val me = post.author.did
            return RecordAddress.parse(reply.root.uri)?.repo == me && RecordAddress.parse(reply.parent.uri)?.repo == me
        }

    /** The author of the post this one answers, when the feed says. */
    val replyingTo: ProfileBasic? get() = reply?.parent?.post?.author

    /** The same post can be in a feed twice, once for itself and once reposted. */
    val id: String
        get() = when (val reason = reason) {
            is Reason.Repost -> "${post.uri}|${reason.by.did}|${reason.at?.let { it.epochSecond.toDouble() + it.nano / 1e9 } ?: 0}"
            else -> post.uri
        }

    companion object {
        fun read(body: JsonObject, reqId: String? = null): FeedViewPost {
            val reason = body.obj("reason")?.let { nested ->
                when (val type = nested.lexiconType) {
                    "app.bsky.feed.defs#reasonRepost" ->
                        Reason.Repost(ProfileBasic.read(nested.needObject("by")), nested.date("indexedAt"))
                    "app.bsky.feed.defs#reasonPin" -> Reason.Pin
                    else -> Reason.Other(type ?: "")
                }
            }
            // Left out whole if either can't be read: a conversation half known says nothing sure.
            val reply = body.obj("reply")?.let { fields ->
                runCatching {
                    ReplyContext(
                        Node.read(fields.needObject("root")), Node.read(fields.needObject("parent")),
                        fields.obj("grandparentAuthor")?.let { runCatching { ProfileBasic.read(it) }.getOrNull() },
                    )
                }.getOrNull()
            }
            return FeedViewPost(
                post = PostView.read(body.needObject("post")),
                reason = reason,
                reply = reply,
                feedContext = body.str("feedContext"),
                reqId = reqId,
            )
        }

        /** A thread's posts, in order, as a feed brings them: newest first, each with what it answers. */
        fun ofThread(posts: List<PostView>): List<FeedViewPost> = posts.mapIndexed { index, post ->
            val reply = if (index == 0) null else ReplyContext(Node.Post(posts[0]), Node.Post(posts[index - 1]), posts.getOrNull(index - 2)?.author)
            FeedViewPost(post, reply = reply)
        }.reversed()

        /**
         * The feed with each post counted alike wherever it shows in it. Bluesky hands a post over once for each
         * place (reposted, say, and again above a reply to it), and one copy can lag behind another: each count
         * is the most any copy has, and what the account's done with it is as the copy most taken up with has it.
         */
        fun countedAlike(items: List<FeedViewPost>): List<FeedViewPost> {
            val best = mutableMapOf<String, PostView>()
            fun see(post: PostView?) {
                post ?: return
                val known = best[post.uri] ?: run { best[post.uri] = post; return }
                best[post.uri] = known.copy(
                    viewer = if (post.taken > known.taken) post.viewer else known.viewer,
                    replyCount = maxOf(known.replyCount, post.replyCount),
                    repostCount = maxOf(known.repostCount, post.repostCount),
                    likeCount = maxOf(known.likeCount, post.likeCount),
                    quoteCount = maxOf(known.quoteCount, post.quoteCount),
                )
            }
            for (item in items) {
                see(item.post)
                see(item.reply?.parent?.post)
                see(item.reply?.root?.post)
            }
            fun alike(post: PostView): PostView {
                val known = best[post.uri] ?: return post
                return post.copy(
                    replyCount = known.replyCount, repostCount = known.repostCount, likeCount = known.likeCount,
                    quoteCount = known.quoteCount, viewer = known.viewer,
                )
            }
            fun alike(node: Node): Node = if (node is Node.Post) Node.Post(alike(node.view)) else node
            return items.map { item ->
                item.copy(
                    post = alike(item.post),
                    reply = item.reply?.let { ReplyContext(alike(it.root), alike(it.parent), it.grandparentAuthor) },
                )
            }
        }
    }
}

/** A page of a feed, and where the next one starts. */
data class FeedPage(val feed: List<FeedViewPost>, val cursor: String?) {
    companion object {
        fun read(body: JsonObject): FeedPage {
            val reqId = body.str("reqId")
            return FeedPage(body.arr("feed").lenient { FeedViewPost.read(it, reqId) }, body.str("cursor"))
        }
    }
}

/** Display names as they're shown. */
object DisplayName {
    /** Characters that show nothing, though they aren't space: fillers some use for a blank name. */
    private val blanks = setOf(0x115F, 0x1160, 0x3164, 0xFFA0, 0x2800)

    /**
     * What's never part of a name, but does something to how it's drawn: characters that turn its direction (overrides,
     * embeddings, isolates), and control codes. Taken out, as Bluesky's own app does: a name made of them reads backwards.
     */
    private val unwanted = Regex("[\\x00-\\x1F\\x7F-\\x9F\\u202A-\\u202E\\u2066-\\u2069]")
    private val breaks = Regex("[\\t-\\r\\x85\\u2028\\u2029]")

    /** Space after space, which would push the rest of the name along. */
    private val spaces = Regex("[\\s\\p{Z}][\\s\\p{Z}\\u200B]+")
    private val marks = setOf(Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK)

    /** A name with something to see in it, on one line, without what would break the line it's on. */
    fun visible(name: String?): String? {
        val flat = name?.replace(breaks, " ")?.replace(unwanted, "")?.replace(spaces, " ")?.trim() ?: return null
        // An accent, say, with no letter before it to go on: drawn on a dotted circle.
        var start = 0
        while (start < flat.length && Character.getType(flat.codePointAt(start)).toByte() in marks) start += Character.charCount(flat.codePointAt(start))
        val trimmed = flat.substring(start).trim().takeIf { it.isNotEmpty() } ?: return null
        val seen = Text.graphemes(trimmed).any { character ->
            val first = character.codePointAt(0)
            first !in blanks && !Text.isWhitespace(first) && character.codePoints().anyMatch { scalar ->
                Character.getType(scalar).toByte() !in setOf(Character.FORMAT, Character.NON_SPACING_MARK, Character.ENCLOSING_MARK)
            }
        }
        return trimmed.takeIf { seen }
    }
}

/** Who a thread's author lets reply (`app.bsky.feed.defs#threadgateView`), as Bluesky gives it with the thread's first post. */
data class Threadgate(
    /** The rules: none for anyone, empty for nobody. */
    val allow: List<Rule>?,
    /** The lists the rules name, with their names. */
    val lists: List<ListName> = emptyList(),
) {
    data class Rule(val type: String, val list: String? = null)
    data class ListName(val uri: String, val name: String)

    /** Who can reply, said shortly. The web's `repliesLabel`. */
    val label: String
        get() {
            val allow = allow ?: return "Anyone can reply"
            if (allow.isEmpty()) return "No one can reply"
            if (allow.size > 1) return "Some people can reply"
            return when (allow[0].type) {
                MENTION -> "People mentioned can reply"
                FOLLOWING -> "Followed people can reply"
                FOLLOWER -> "Followers can reply"
                else -> "People on a list can reply"
            }
        }

    /** Why you may not be able to reply, in a sentence. The web's `whyNoReply`. */
    fun why(handle: String): String? {
        val allow = allow ?: return null
        if (allow.isEmpty()) return "Replies are off."
        val who = "@$handle"
        fun has(type: String) = allow.any { it.type == type }
        val phrases = mutableListOf<String>()
        if (has(MENTION)) phrases += "mentioned people"
        when {
            has(FOLLOWING) && has(FOLLOWER) -> phrases += "$who's follows and followers"
            has(FOLLOWING) -> phrases += "people $who follows"
            has(FOLLOWER) -> phrases += "$who's followers"
        }
        for (rule in allow.filter { it.type == LIST }) {
            val name = lists.firstOrNull { it.uri == rule.list }?.name
            phrases += if (name != null) "people on $name" else "people on a list"
        }
        val last = phrases.lastOrNull() ?: return null
        val joined = if (phrases.size < 3) phrases.joinToString(" or ") else phrases.dropLast(1).joinToString(", ") + ", or " + last
        return "Only $joined can reply."
    }

    companion object {
        const val MENTION = "app.bsky.feed.threadgate#mentionRule"
        const val FOLLOWING = "app.bsky.feed.threadgate#followingRule"
        const val FOLLOWER = "app.bsky.feed.threadgate#followerRule"
        const val LIST = "app.bsky.feed.threadgate#listRule"

        fun read(body: JsonObject) = Threadgate(
            allow = body.obj("record")?.arr("allow")?.map { element ->
                val rule = element.asObject() ?: throw Malformed("rule")
                Rule(rule.need("\$type"), rule.str("list"))
            },
            lists = body.arr("lists").lenient { ListName(it.need("uri"), it.need("name")) },
        )
    }
}

/** Someone's status, as Bluesky sends it along with them (`app.bsky.actor.defs#statusView`). For now, streaming live. */
data class LiveStatus(
    val kind: String,
    val isActive: Boolean?,
    val isDisabled: Boolean?,
    val expiresAt: Instant?,
    val link: Embed.External?,
) {
    /** Someone streaming now: where to watch, what it's called, and a frame of it. */
    data class Stream(val url: String?, val title: String?, val host: String?, val thumb: String?)

    /** Their stream, only while it's on: not ended, not past when it was set to end, and not switched off. */
    fun stream(now: Instant = Instant.now()): Stream? {
        if (kind != "app.bsky.actor.status#live" || isDisabled == true || isActive == false) return null
        if (expiresAt != null && expiresAt < now) return null
        val title = link?.title?.trim()
        return Stream(link?.uri, title?.takeIf { it.isNotEmpty() }, link?.host, link?.thumb)
    }

    companion object {
        fun read(body: JsonObject) = LiveStatus(
            kind = body.need("status"),
            isActive = body.bool("isActive"),
            isDisabled = body.bool("isDisabled"),
            expiresAt = body.date("expiresAt"),
            link = body.obj("embed")?.obj("external")?.let { runCatching { Embed.External.read(it) }.getOrNull() },
        )
    }
}

/** A feed someone made, as a list of them shows it. */
data class FeedInfo(
    val uri: String,
    val displayName: String,
    val description: String?,
    val avatar: String?,
    val creator: ProfileBasic,
    val likeCount: Int?,
    /** The service that makes it, by DID: who's told what's done with its posts. */
    val did: String?,
    val acceptsInteractions: Boolean?,
    val descriptionFacets: List<Facet>?,
) {
    companion object {
        fun read(body: JsonObject) = FeedInfo(
            body.need("uri"), body.need("displayName"), body.str("description"), body.str("avatar"),
            ProfileBasic.read(body.needObject("creator")), body.int("likeCount"), body.str("did"),
            body.bool("acceptsInteractions"), body.arr("descriptionFacets")?.lenient(Facet::read),
        )
    }
}

/** A list someone made: one of people whose posts it gathers, or one to mute or block them by. */
data class ListInfo(
    val uri: String,
    val name: String,
    val description: String?,
    val avatar: String?,
    val creator: ProfileBasic,
    /** For moderation, not reading: it has no posts of its own to show. */
    val isModeration: Boolean,
    val descriptionFacets: List<Facet>?,
    val muted: Boolean,
    /** The account's block of everyone on it, by the block's address. */
    val blocked: String?,
) {
    companion object {
        fun read(body: JsonObject): ListInfo {
            val viewer = body.obj("viewer")
            return ListInfo(
                body.need("uri"), body.need("name"), body.str("description"), body.str("avatar")?.takeIf(::isAddress),
                ProfileBasic.read(body.needObject("creator")), body.str("purpose") == "app.bsky.graph.defs#modlist",
                body.arr("descriptionFacets")?.lenient(Facet::read), viewer?.bool("muted") ?: false, viewer?.str("blocked"),
            )
        }
    }
}

/** A starter pack someone made: people, and feeds, to start with. */
data class StarterPackInfo(
    val uri: String,
    val name: String,
    val description: String?,
    val creator: ProfileBasic,
    /** The list of who's in it. */
    val list: String?,
    /** How many people, when Bluesky says. */
    val people: Int?,
) {
    companion object {
        fun read(body: JsonObject): StarterPackInfo {
            val record = body.obj("record")
            return StarterPackInfo(
                body.need("uri"), record?.str("name")?.takeIf { it.isNotEmpty() } ?: "Starter pack", record?.str("description"),
                ProfileBasic.read(body.needObject("creator")), record?.str("list"), body.int("listItemCount"),
            )
        }
    }
}
