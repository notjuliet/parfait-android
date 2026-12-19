package social.parfait.kit

import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.Duration
import java.time.Instant
import kotlin.math.ceil
import kotlin.math.max

/**
 * Editing a post after it's sent, as Bluesky has it (in beta): once, within five minutes of Bluesky first taking it in, by
 * an account at least a week old; its words, its languages and its pictures' descriptions, nothing else. The post keeps
 * its address; its record is written again in its place, on your own server, which takes any change, so Bluesky is asked
 * afterwards whether it took this one: it alone holds to those rules, and leaves out an edit that breaks them. As the web
 * app's (its edits.ts) and the iOS app's.
 */
object PostEditing {
    /** How long after Bluesky takes a post in it can be edited (it allows half a minute more). */
    val WINDOW: Duration = Duration.ofMinutes(5)

    /** How old an account must be to edit its posts. */
    val OLD_ENOUGH: Duration = Duration.ofDays(7)

    /** How long is left to edit a post, counted from when Bluesky took it in, as Bluesky counts. */
    fun timeLeft(post: PostView, now: Instant = Instant.now()): Duration {
        val left = Duration.between(now, post.indexedAt.plus(WINDOW))
        return if (left.isNegative) Duration.ZERO else left
    }

    /** The time left, as a clock does it: "4:05". Rounded up, so 0:00 only once it's over. */
    fun clock(left: Duration): String {
        val seconds = max(0L, ceil(left.toMillis() / 1000.0).toLong())
        return "${seconds / 60}:" + "%02d".format(seconds % 60)
    }

    /** How many days an account made then has before it can edit its posts: none once it can. */
    fun daysTillEditing(made: Instant, now: Instant = Instant.now()): Int? {
        val left = Duration.between(now, made.plus(OLD_ENOUGH))
        if (left.isNegative || left.isZero) return null
        return ceil(left.toMillis() / 86_400_000.0).toInt()
    }

    /**
     * A post's words as they'd be written again: links cut short shown in full, and ones with words of their own as
     * markdown, so they're found again when it's saved; a spoiler's words shifted back. Formatting's markers are in its
     * words already.
     */
    fun editableText(record: PostRecord): String = buildString {
        for (segment in RichText.segments(record.text, record.facets)) {
            val link = segment.features.firstNotNullOfOrNull { (it as? Facet.Feature.Link)?.uri }
            when {
                FormatKind.SPOILER in segment.kinds -> append(RichText.shift(segment.text))
                link != null -> {
                    // The address itself, or cut short: in full. Words of its own: as markdown.
                    val start = segment.text.replace(Regex("(\\.\\.\\.|…)$"), "")
                    val bare = link.replace(Regex("^https?://"), "")
                    val shortened = start == link || (start.isNotEmpty() && bare.startsWith(start))
                    append(if (shortened) link else "[${segment.text}]($link)")
                }
                else -> append(segment.text)
            }
        }
    }

    /** The pictures whose descriptions can be changed, in order, as the post shows them. */
    fun pictures(post: PostView): List<Embed.Image> = (post.embed?.media as? Embed.Images)?.images.orEmpty()

    /** A post's embed as stored, its pictures described again in order, everything else in it exactly as it was; as it was, with none to describe. */
    internal fun described(embed: JsonElement?, alts: List<String>): JsonElement? {
        val object_ = embed as? JsonObject ?: return embed
        if (alts.isEmpty()) return embed
        val type = (object_["\$type"] as? JsonPrimitive)?.contentOrNull
        if (type == "app.bsky.embed.recordWithMedia") return JsonObject(object_ + ("media" to (described(object_["media"], alts) ?: JsonObject(emptyMap()))))
        val key = when (type) {
            "app.bsky.embed.images" -> "images"
            "app.bsky.embed.gallery" -> "items"
            else -> return embed
        }
        val items = object_[key] as? JsonArray ?: return embed
        var index = 0
        val again = items.map { item ->
            val each = item as? JsonObject
            if (each == null || (each["alt"] as? JsonPrimitive)?.isString != true) return@map item
            val at = index++
            if (at >= alts.size) item else JsonObject(each + ("alt" to JsonPrimitive(alts[at])))
        }
        return JsonObject(object_ + (key to JsonArray(again)))
    }
}

/** Your post changed elsewhere since it was loaded here: an edit would overwrite that. */
class PostChangedElsewhere : Exception("This post changed elsewhere. Open it again to edit it.")

/** Your server took the edit, but Bluesky didn't show it in time: it may have refused it, or may still take it; it can be some time. */
class EditNotTaken(
    /** The version your server now has. */
    val cid: String,
) : Exception("Bluesky hasn't shown your edit yet. It may still.")

/**
 * Edits a post of the account's: its words written again (or left as they were, with `null`), its languages (the same with
 * `null`) and its pictures' descriptions changed. Written over the post as the account's own server has it, only if that's
 * the version shown here, then waited on, for up to about half a minute, until Bluesky (`reader`) shows it: it can take a
 * while. What a mentioned handle is is asked of `resolver`. The post as Bluesky shows it now, edited.
 */
suspend fun XrpcClient.edit(
    post: PostView, text: String?, alts: List<String>, langs: List<String>?, did: String,
    resolver: XrpcClient = XrpcClient.guest, reader: XrpcClient,
): PostView {
    val collection = "app.bsky.feed.post"
    val found = ownRecord(collection, post.rkey, did)
    if (found == null || found.cid != post.cid) throw PostChangedElsewhere()
    var record = found.value
    if (text != null) {
        val (words, facets) = Compose.richText(Compose.tidied(text)) { handle ->
            runCatching { resolver.query("com.atproto.identity.resolveHandle", "handle" to handle).str("did") }.getOrNull()
        }
        record = JsonObject(record - "facets" + ("text" to JsonPrimitive(words)) + (if (facets.isEmpty()) emptyMap() else mapOf("facets" to JsonArray(facets.map { it.json }))))
    }
    if (langs != null) record = JsonObject(record - "langs" + (if (langs.isEmpty()) emptyMap() else mapOf("langs" to JsonArray(langs.map(::JsonPrimitive)))))
    record["embed"]?.let { embed -> PostEditing.described(embed, alts)?.let { record = JsonObject(record + ("embed" to it)) } }
    val cid = try {
        procedure(
            "com.atproto.repo.putRecord",
            json("repo" to did, "collection" to collection, "rkey" to post.rkey, "record" to record, "swapRecord" to post.cid),
        ).str("cid") ?: throw Malformed("no cid")
    } catch (refused: XrpcError) {
        // Changed since it was read, a moment ago.
        if (refused.error == "InvalidSwap") throw PostChangedElsewhere() else throw refused
    }
    return reader.shown(post.uri, cid, seconds = 30) ?: throw EditNotTaken(cid)
}

/** A post as Bluesky shows it, once it shows this version of it, asked each second for some seconds; nothing if it never does. */
suspend fun XrpcClient.shown(uri: String, cid: String, seconds: Int): PostView? {
    repeat(seconds) {
        delay(1_000)
        val seen = runCatching { posts(listOf(uri)).firstOrNull() }.getOrNull()
        if (seen?.cid == cid) return seen
    }
    return null
}

/** A post's versions, newest first, the one it is now among them: only edits Bluesky took. Anyone's to see. */
suspend fun XrpcClient.postVersions(uri: String): List<PostView> =
    query("app.bsky.feed.getPostVersions", "uri" to uri).arr("versions").lenient(PostView::read)

/** When an account was made, as its profile says. */
suspend fun XrpcClient.accountMade(did: String): Instant? = query("app.bsky.actor.getProfile", "actor" to did).date("createdAt")
