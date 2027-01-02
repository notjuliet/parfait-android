package social.parfait.kit

import java.time.Instant
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * An account's own profile record (`app.bsky.actor.profile`, `self`) as stored, and its version: so a save writes back
 * everything it holds (a pinned post, links, labels, what's to come) and never over a change made elsewhere since.
 */
data class StoredProfile(val record: JsonObject, /** None for a profile never set up. */ val cid: String?) {
    val displayName: String get() = record.str("displayName") ?: ""
    val description: String get() = record.str("description") ?: ""
    val pronouns: String get() = record.str("pronouns") ?: ""
}

/** What's changed in a profile: words as typed, each picture new, taken away, or as it was, and its links if they changed. */
data class ProfileEdits(
    val displayName: String,
    val description: String,
    val pronouns: String,
    val avatar: Picture = Picture.Unchanged,
    val banner: Picture = Picture.Unchanged,
    /** The links, when they've changed: as read, and as they are now. */
    val links: Pair<List<LinkRow>, List<LinkRow>>? = null,
)

/** What a profile may hold, as Bluesky counts it and the web app has it. */
object ProfileLimits {
    /** In characters as a reader counts them. */
    const val NAME = 64
    const val BIO = 256
    const val PRONOUNS = 20

    /** Bluesky takes up to 1,000,000 bytes for either picture; a little under, to be safe. */
    const val PICTURE_BYTES = 950_000

    /** Whether each of what's written fits. */
    fun fit(edits: ProfileEdits): Boolean =
        left(edits.displayName, NAME) >= 0 && left(edits.description, BIO) >= 0 && left(edits.pronouns, PRONOUNS) >= 0 &&
            (edits.links?.let { ProfileLinks.fit(it.second) } ?: true)

    /** How many characters are left of `limit`; less than nought when it runs over. */
    fun left(text: String, limit: Int): Int = limit - Text.count(Compose.trimmed(text))
}

/** A part of a picture in whole pixels. */
data class PixelRect(val x: Int, val y: Int, val width: Int, val height: Int)

/**
 * A profile picture or banner made ready: cut to its shape, then a JPEG light enough for Bluesky. The pixels are the
 * app's to draw (see [ImageFitting]); here, where to cut.
 */
object ProfilePicture {
    enum class Kind(
        /** Its width over its height: square, shown round; or three wide to one high. */
        val shape: Double,
        /** The widest it's kept at. */
        val widest: Int,
    ) { AVATAR(1.0, 1000), BANNER(3.0, 3000) }

    /** The largest part of a picture that's `shape` wide to one high, from its middle, as fractions of it. */
    fun middle(width: Double, height: Double, shape: Double): Draft.Crop {
        val across = minOf(width, height * shape)
        val down = across / shape
        return Draft.Crop((width - across) / 2 / width, (height - down) / 2 / height, across / width, down / height)
    }

    /** Fractions of a picture as whole pixels, kept inside it. */
    fun pixels(fraction: Draft.Crop, width: Int, height: Int): PixelRect {
        // Out to whole pixels, as a rectangle's integral is, then kept inside the picture.
        val left = floor(fraction.x * width)
        val top = floor(fraction.y * height)
        val right = ceil((fraction.x + fraction.width) * width)
        val bottom = ceil((fraction.y + fraction.height) * height)
        val x = left.coerceIn(0.0, width.toDouble()).toInt()
        val y = top.coerceIn(0.0, height.toDouble()).toInt()
        return PixelRect(x, y, right.coerceIn(0.0, width.toDouble()).toInt() - x, bottom.coerceIn(0.0, height.toDouble()).toInt() - y)
    }
}

/**
 * How a picture is made light enough to send, at the best quality that fits: the search for that quality, and the next
 * size to try when none does. The encoding itself is the app's, with the platform's own codecs.
 */
object ImageFitting {
    private const val LOWEST_QUALITY = 25
    private const val FIRST_QUALITY = 90
    private const val HIGHEST_QUALITY = 100
    private const val MOST_TRIES = 6

    /** How much of the room a picture should take up, once one is found that fits that close. */
    private const val ENOUGH = 0.9

    /** How much smaller each size is than the last, at least, while none fits. */
    private const val SMALLER = 0.8

    /**
     * The best a picture can be sent at: the highest quality that fits in `budget` and takes up nearly all of it, or,
     * when none does, the smallest it came out. Worked towards in a few tries: start at 90; if that's too big, try the
     * lowest; if it fits with room to spare, try the highest; after that, between the best that fits and the lowest
     * that doesn't, at the quality the two sizes point to (on their logarithms). The web app, and Bluesky's own, search
     * the same way.
     */
    fun best(budget: Int, encode: (Int) -> ByteArray): Pair<Int, ByteArray> {
        var fits: Pair<Int, ByteArray>? = null
        var tooBig: Pair<Int, ByteArray>? = null
        var tries = 0
        fun next(): Int? {
            if (tries >= MOST_TRIES || fits?.first == HIGHEST_QUALITY) return null
            val fit = fits
            if (fit != null && fit.second.size >= budget * ENOUGH) return null
            val big = tooBig ?: return if (fit == null) FIRST_QUALITY else HIGHEST_QUALITY
            // The first try was too big: the floor, before looking between the two.
            fit ?: return if (big.first > LOWEST_QUALITY) LOWEST_QUALITY else null
            if (big.first - fit.first <= 1) return null
            val target = ln(budget * ENOUGH)
            val low = ln(maxOf(fit.second.size, 1).toDouble())
            val high = ln(big.second.size.toDouble())
            val between = if (high > low) ((target - low) / (high - low)).coerceIn(0.0, 1.0) else 0.5
            val quality = (fit.first + between * (big.first - fit.first)).roundToInt()
            return quality.coerceIn(fit.first + 1, big.first - 1)
        }
        while (true) {
            val quality = next() ?: break
            val data = encode(quality)
            tries += 1
            if (data.size <= budget) fits = quality to data else tooBig = quality to data
        }
        // The first try always happens, so one of the two is there.
        return fits ?: tooBig!!
    }

    /** The side to try next when a picture didn't fit at one: as much smaller as its bytes say, at least a step, down to the smallest. */
    fun nextSide(after: Int, weighing: Int, budget: Int = ImageLimits.MAX_BYTES): Int {
        val toFit = sqrt(budget * ENOUGH / weighing)
        return maxOf(ImageLimits.MIN_SIDE, (after * minOf(SMALLER, toFit)).roundToInt())
    }
}

/** A profile changed somewhere else since it was read here: saved over, that would be undone. */
class ProfileChangedElsewhere : Exception("Your profile was updated elsewhere. Close this and open it again, then make your changes.")

/** Bluesky didn't say where a link was saved. */
class LinkNotPlaced : Exception("Couldn't save your profile. Your hosting provider returned an incomplete response while saving your links.")

/** An account's own profile as stored, read from its own server: an empty one if it was never set up. */
suspend fun XrpcClient.storedProfile(did: String): StoredProfile =
    ownRecord("app.bsky.actor.profile", "self", did)?.let { StoredProfile(it.value, it.cid) }
        ?: StoredProfile(json("\$type" to "app.bsky.actor.profile"), null)

/**
 * Saves an account's profile: new pictures sent first, then the record written back with everything else in it as it
 * was. Refused, with [ProfileChangedElsewhere], if it changed since it was read, rather than undoing that.
 */
suspend fun XrpcClient.saveProfile(did: String, stored: StoredProfile, edits: ProfileEdits, http: OkHttpClient = Http.client) = coroutineScope {
    suspend fun upload(picture: Picture) = (picture as? Picture.New)?.let { uploadBlob(it.image.data, it.image.mime) }
    val avatar = async { upload(edits.avatar) }
    val banner = async { upload(edits.banner) }
    var record = stored.record.with("\$type" to JsonPrimitive("app.bsky.actor.profile"))
    fun words(key: String, value: String) {
        val trimmed = Compose.trimmed(value)
        record = record.setting(key, if (trimmed.isEmpty()) null else JsonPrimitive(trimmed))
    }
    words("displayName", edits.displayName)
    words("description", edits.description)
    words("pronouns", edits.pronouns)
    fun picture(key: String, change: Picture, blob: BlobRef?) {
        if (blob != null) record = record.with(key to blob.json) else if (change == Picture.Removed) record = record.setting(key, null)
    }
    picture("avatar", edits.avatar, avatar.await())
    picture("banner", edits.banner, banner.await())
    // Links first, as the profile lists them by where they're saved; the single website from before links is one of them now, so it goes.
    edits.links?.let { (before, now) ->
        // Looked at again before they're saved: refused after, the profile would be left listing links that have changed.
        if (ownRecord("app.bsky.actor.profile", "self", did)?.cid != stored.cid) throw ProfileChangedElsewhere()
        val refs = writeLinks(did, before, now, http)
        record = record.setting("links", if (refs.isEmpty()) null else JsonArray(refs.map { it.json })).setting("website", null)
    }
    if (record["createdAt"] == null) record = record.with("createdAt" to JsonPrimitive(Instant.now().atproto))
    try {
        // Only over the version read: one saved elsewhere since isn't written over.
        putOwnRecord("app.bsky.actor.profile", "self", did, record, stored.cid)
    } catch (error: XrpcError) {
        if (error.error == "InvalidSwap") throw ProfileChangedElsewhere()
        throw error
    }
}

// Links

/** A link's record (`app.bsky.actor.link`) as stored. */
data class SavedLink(val uri: String, val cid: String, val record: JsonObject) {
    val url: String get() = record.str("url") ?: ""
    val title: String get() = record.str("title") ?: ""

    /** The icon it was saved with, as Bluesky serves it. */
    fun icon(did: String): String? = record.obj("icon")?.obj("ref")?.str("\$link")?.let { "https://cdn.bsky.app/img/avatar/plain/$did/$it" }
}

/** One of your profile's links as you edit it: its address and title as typed, and, for one already saved, where it is. */
data class LinkRow(
    val url: String = "",
    val title: String = "",
    val saved: SavedLink? = null,
    /** The title came from the page itself, not from you: a new address may replace it. */
    val autoTitle: Boolean = false,
    /** An icon of your own, or going back to its site's. */
    val icon: LinkIcon = LinkIcon.Unchanged,
    val id: String = UUID.randomUUID().toString(),
) {
    sealed interface LinkIcon {
        data object Unchanged : LinkIcon

        /** Back to its site's own. */
        data object Site : LinkIcon
        data class Own(val image: PreparedImage) : LinkIcon
    }

    /** Something in it: an empty one, added and left, isn't a link. */
    val isFilled: Boolean get() = Compose.trimmed(url).isNotEmpty() || Compose.trimmed(title).isNotEmpty()
}

object ProfileLinks {
    /** The most links a profile lists, and the longest a title can be. */
    const val MOST = 10
    const val TITLE_LIMIT = 40

    /** The most a link's icon may weigh: a little under Bluesky's 100 KB. */
    const val ICON_BYTES = 95_000

    private val scheme = Regex("^[a-zA-Z][a-zA-Z0-9+.\\-]*:")

    /** A link's address as it's saved: https, added if it was typed without a scheme, and written out as a browser would. Nothing if it isn't a web address. */
    fun address(typed: String): String? {
        val trimmed = Compose.trimmed(typed)
        if (trimmed.isEmpty()) return null
        val full = if (scheme.containsMatchIn(trimmed)) trimmed else "https://$trimmed"
        val url = full.toHttpUrlOrNull() ?: return null
        if (url.scheme != "https" || "." !in url.host) return null
        return url.toString()
    }

    /** Whether links fit: each with a web address and a title short enough, ten at most. */
    fun fit(rows: List<LinkRow>): Boolean {
        val filled = rows.filter { it.isFilled }
        return filled.size <= MOST && filled.all { address(it.url) != null && ProfileLimits.left(it.title, TITLE_LIMIT) >= 0 }
    }

    /** Whether links differ from those read: added, changed, taken away or moved. */
    fun changed(before: List<LinkRow>, rows: List<LinkRow>): Boolean {
        val now = rows.filter { it.isFilled }
        if (now.size != before.size) return true
        return now.zip(before).any { (row, was) ->
            row.icon != LinkRow.LinkIcon.Unchanged || row.id != was.id || address(row.url) != address(was.url) ||
                Compose.trimmed(row.title) != Compose.trimmed(was.title)
        }
    }

    private val separator = Regex("\\s+[·|•–—-]\\s+")
    private val lastWord = Regex("\\s+\\S*$")

    /** A page's title, short enough for a link: as it is if it fits; else its first part, before a "·", "|" or dash; else as much as fits, by whole words. */
    fun short(title: String): String {
        if (Text.count(title) <= TITLE_LIMIT) return title
        val first = title.split(separator).firstOrNull()?.trim()
        if (!first.isNullOrEmpty() && Text.count(first) <= TITLE_LIMIT) return first
        val cut = Text.graphemes(title).take(TITLE_LIMIT - 1).joinToString("")
        val word = lastWord.replace(cut, "")
        return word.ifEmpty { cut }.trim() + "…"
    }

    /** A page's title, from Bluesky's link-preview service, short enough for a link; nothing if it has none or can't be read. */
    suspend fun title(url: String, http: OkHttpClient = Http.client): String? {
        val ask = "https://cardyb.bsky.app/v1/extract".toHttpUrlOrNull()!!.newBuilder().addQueryParameter("url", url).build()
        val answer = runCatching { http.send(Request.Builder().url(ask).build()) }.getOrNull()?.takeIf { it.status == 200 } ?: return null
        val found = runCatching { ParfaitJson.parseToJsonElement(answer.text) as? JsonObject }.getOrNull() ?: return null
        if (!found.str("error").isNullOrEmpty()) return null
        val title = found.str("title")?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return short(title)
    }

    /** A site's icon, plain and light enough for Bluesky to keep with a link; nothing otherwise. */
    internal suspend fun icon(url: String, http: OkHttpClient = Http.client): Pair<ByteArray, String>? {
        val ask = SiteLinks.icon(url) ?: return null
        val answer = runCatching { http.send(Request.Builder().url(ask).build()) }.getOrNull() ?: return null
        val mime = answer.header("content-type")?.substringBefore(';')?.trim()
        if (answer.status != 200 || mime !in setOf("image/png", "image/jpeg", "image/webp")) return null
        if (answer.body.isEmpty() || answer.body.size > 100_000) return null
        return answer.body to mime!!
    }
}

/**
 * A profile's links, in order, read from their records. One whose record has gone is left out; one that can't be read just
 * now fails them all, as links saved without it would lose it. A profile from before links has its website as its first.
 */
suspend fun XrpcClient.storedLinks(did: String, profile: StoredProfile): List<LinkRow> = coroutineScope {
    val refs = profile.record.arr("links").lenient { it.need("uri") }
    if (refs.isEmpty()) return@coroutineScope listOfNotNull(profile.record.str("website")?.let { LinkRow(url = it) })
    refs.map { uri ->
        async {
            val address = RecordAddress.parse(uri) ?: return@async null
            val found = try {
                query("com.atproto.repo.getRecord", "repo" to did, "collection" to "app.bsky.actor.link", "rkey" to address.rkey)
            } catch (error: XrpcError) {
                if (error.isGone) return@async null else throw error
            }
            val saved = SavedLink(found.str("uri") ?: uri, found.str("cid") ?: return@async null, found.obj("value") ?: return@async null)
            LinkRow(saved.url, saved.title, saved)
        }
    }.awaitAll().filterNotNull()
}

/**
 * Writes a profile's links in one go: unchanged ones kept as they are, icon and all; changed ones rewritten (the old
 * site's icon dropped if the address moved to another site); new ones made, with their site's icon; ones taken off
 * deleted. Where each now is, in order, for the profile to list.
 */
internal suspend fun XrpcClient.writeLinks(did: String, before: List<LinkRow>, rows: List<LinkRow>, http: OkHttpClient = Http.client): List<RecordRef> {
    val now = rows.filter { it.isFilled }
    val collection = "app.bsky.actor.link"
    val createdAt = Instant.now().atproto
    val writes = mutableListOf<JsonObject>()
    /** For each link in order: kept as it was, or the write that makes it. */
    val plan = mutableListOf<Any>()
    fun rkey(uri: String) = RecordAddress.parse(uri)?.rkey ?: ""
    for (row in now) {
        val url = ProfileLinks.address(row.url) ?: continue
        val title = Compose.trimmed(row.title)
        val saved = row.saved
        if (saved != null && ProfileLinks.address(saved.url) == url && saved.title == title && row.icon == LinkRow.LinkIcon.Unchanged) {
            plan += RecordRef(saved.uri, saved.cid)
            continue
        }
        var value = (saved?.record ?: json("createdAt" to createdAt))
            .with("\$type" to JsonPrimitive(collection), "url" to JsonPrimitive(url))
            .setting("title", title.takeIf { it.isNotEmpty() }?.let(::JsonPrimitive))
        val sameSite = saved?.let { SiteLinks.host(it.url) == SiteLinks.host(url) } ?: false
        when (val icon = row.icon) {
            // One you chose: yours, whatever the address.
            is LinkRow.LinkIcon.Own -> value = value.with("icon" to uploadBlob(icon.image.data, icon.image.mime).json)
            else -> if (!sameSite || icon == LinkRow.LinkIcon.Site) {
                // Another site: its own icon, as the Bluesky app saves one.
                value = value.setting("icon", null)
                ProfileLinks.icon(url, http)?.let { (data, mime) -> value = value.with("icon" to uploadBlob(data, mime).json) }
            }
        }
        plan += writes.size
        writes += if (saved != null) {
            json("\$type" to "com.atproto.repo.applyWrites#update", "collection" to collection, "rkey" to rkey(saved.uri), "value" to value)
        } else {
            json("\$type" to "com.atproto.repo.applyWrites#create", "collection" to collection, "value" to value)
        }
    }
    // Those no longer listed go.
    for (was in before) {
        val saved = was.saved ?: continue
        if (now.any { it.saved?.uri == saved.uri }) continue
        writes += json("\$type" to "com.atproto.repo.applyWrites#delete", "collection" to collection, "rkey" to rkey(saved.uri))
    }
    val results = if (writes.isEmpty()) emptyList() else applyWrites(writes, did)
    return plan.map { step ->
        when (step) {
            is RecordRef -> step
            else -> {
                val at = step as Int
                val result = results.getOrNull(at)
                RecordRef(result?.str("uri") ?: throw LinkNotPlaced(), result.str("cid") ?: throw LinkNotPlaced())
            }
        }
    }
}

// The account's settings that are records of its own

/** Who may do something that reaches the account: start a chat with it, add it to a group chat. Bluesky's default is people it follows. */
enum class Incoming(val rawValue: String) {
    ALL("all"), FOLLOWING("following"), NONE("none");

    companion object {
        fun of(stored: JsonElement?): Incoming = entries.firstOrNull { it.rawValue == stored.stringValue } ?: FOLLOWING
    }
}

/** Who may be told when the account posts. Nothing said means its followers. */
enum class PostNotices(val rawValue: String) {
    FOLLOWERS("followers"), MUTUALS("mutuals"), NONE("none");

    companion object {
        fun of(stored: JsonElement?): PostNotices = entries.firstOrNull { it.rawValue == stored.stringValue } ?: FOLLOWERS
    }
}

/** The account's chat declaration: who may write to it, and who may add it to a group. */
data class ChatDeclaration(val messages: Incoming, val groups: Incoming)

suspend fun XrpcClient.chatDeclaration(did: String): ChatDeclaration {
    val found = ownRecord("chat.bsky.actor.declaration", "self", did)?.value ?: json()
    return ChatDeclaration(Incoming.of(found["allowIncoming"]), Incoming.of(found["allowGroupInvites"]))
}

suspend fun XrpcClient.setChatDeclaration(declaration: ChatDeclaration, did: String) {
    val found = ownRecord("chat.bsky.actor.declaration", "self", did)
    val record = (found?.value ?: json()).with(
        "\$type" to JsonPrimitive("chat.bsky.actor.declaration"),
        "allowIncoming" to JsonPrimitive(declaration.messages.rawValue),
        "allowGroupInvites" to JsonPrimitive(declaration.groups.rawValue),
    )
    putOwnRecord("chat.bsky.actor.declaration", "self", did, record, found?.cid)
}

suspend fun XrpcClient.postNotices(did: String): PostNotices =
    PostNotices.of(ownRecord("app.bsky.notification.declaration", "self", did)?.value?.get("allowSubscriptions"))

suspend fun XrpcClient.setPostNotices(notices: PostNotices, did: String) {
    val found = ownRecord("app.bsky.notification.declaration", "self", did)
    val record = (found?.value ?: json()).with(
        "\$type" to JsonPrimitive("app.bsky.notification.declaration"), "allowSubscriptions" to JsonPrimitive(notices.rawValue),
    )
    putOwnRecord("app.bsky.notification.declaration", "self", did, record, found?.cid)
}

/** A page of the people the account's told about when they post, asked of Bluesky as it. */
suspend fun XrpcClient.postSubscriptions(cursor: String? = null, limit: Int = 50): Pair<List<ProfileBasic>, String?> {
    val page = query("app.bsky.notification.listActivitySubscriptions", "limit" to limit, "cursor" to cursor)
    val people = page.arr("subscriptions").lenient(ProfileBasic::read)
    return people to if (people.isEmpty()) null else page.str("cursor")
}

/** Being told when someone posts, or replies too, or neither. */
suspend fun XrpcClient.setPostSubscription(who: String, posts: Boolean, replies: Boolean) {
    procedure("app.bsky.notification.putActivitySubscription", json("subject" to who, "activitySubscription" to json("post" to posts, "reply" to replies)))
}

/** A page of the moderation lists the account mutes, or blocks, everyone on. */
suspend fun XrpcClient.moderationLists(blocking: Boolean, cursor: String? = null, limit: Int = 50): Pair<List<ListInfo>, String?> {
    val page = query(if (blocking) "app.bsky.graph.getListBlocks" else "app.bsky.graph.getListMutes", "limit" to limit, "cursor" to cursor)
    val lists = page.arr("lists").lenient(ListInfo::read)
    return lists to if (lists.isEmpty()) null else page.str("cursor")
}

/**
 * Which notifications an account gets, kind by kind, as Bluesky keeps them (`app.bsky.notification.defs#preferences`):
 * whether each is in its notifications, for most from everyone or only people it follows, and whether it's pushed.
 */
data class NotificationPreferences(val settings: Map<Kind, Setting>) {
    /** A kind of notification, as Bluesky's settings name them, in the order they're offered. */
    enum class Kind(val rawValue: String) {
        REPLY("reply"), MENTION("mention"), QUOTE("quote"), LIKE("like"), REPOST("repost"), LIKE_VIA_REPOST("likeViaRepost"),
        REPOST_VIA_REPOST("repostViaRepost"), FOLLOW("follow"), STARTERPACK_JOINED("starterpackJoined"),
        SUBSCRIBED_POST("subscribedPost"), VERIFIED("verified"), UNVERIFIED("unverified");

        /** Whether it can be from people the account follows only, or only on or off. */
        val filterable: Boolean get() = this !in setOf(STARTERPACK_JOINED, SUBSCRIBED_POST, VERIFIED, UNVERIFIED)
    }

    /** Who a kind with a choice of who from is from, or off. */
    enum class From { EVERYONE, FOLLOWS, OFF }

    /** One kind's setting. Push is the Bluesky app's, on a phone; it's kept as it is. */
    data class Setting(val include: String? = null, val list: Boolean? = null, val push: Boolean? = null) {
        /** Who it's from, or off. */
        val from: From get() = if (list != true) From.OFF else if (include == "follows") From.FOLLOWS else From.EVERYONE

        fun from(value: From): Setting = copy(
            list = value != From.OFF,
            include = if (value == From.OFF) include else if (value == From.FOLLOWS) "follows" else "all",
        )

        val json: JsonObject get() = json("include" to include, "list" to list, "push" to push)
    }

    /** Whether a kind is in the account's notifications: as most have them until said otherwise. */
    fun lists(kind: Kind): Boolean = settings[kind]?.list != false

    /** Whether a filter of the notifications could ever have anything in it. */
    fun shows(filter: NotificationFilter): Boolean = when (filter) {
        NotificationFilter.ALL -> true
        NotificationFilter.FOLLOWERS -> lists(Kind.FOLLOW)
        NotificationFilter.CONVERSATIONS -> lists(Kind.REPLY) || lists(Kind.MENTION) || lists(Kind.QUOTE)
    }

    companion object {
        fun read(body: JsonObject) = NotificationPreferences(
            Kind.entries.mapNotNull { kind ->
                body.obj(kind.rawValue)?.let { kind to Setting(it.str("include"), it.bool("list"), it.bool("push")) }
            }.toMap()
        )
    }
}

/** The account's notification settings, asked of Bluesky as it. */
suspend fun XrpcClient.notificationPreferences(): NotificationPreferences =
    NotificationPreferences.read(query("app.bsky.notification.getPreferences").needObject("preferences"))

/** Changes one kind's setting, the rest of it (push, above all) sent as it was. */
suspend fun XrpcClient.setNotificationPreference(kind: NotificationPreferences.Kind, setting: NotificationPreferences.Setting) {
    procedure("app.bsky.notification.putPreferencesV2", json(kind.rawValue to setting.json))
}
