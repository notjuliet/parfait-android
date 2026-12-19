package social.parfait.kit

import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

// An author's say over their posts: pinning one, hiding replies, taking a post out of someone's quote, and who
// may reply and quote, after it's posted. Each a record of the account's own, read fresh and written back over
// the version read, everything else in it kept as it was.

/** A record of an account's own, as stored, and its version. */
data class OwnRecord(val value: JsonObject, val cid: String?)

/** A record of an account's own, read fresh, as stored, with its version; none if there's no such record. */
suspend fun XrpcClient.ownRecord(collection: String, rkey: String, did: String): OwnRecord? = try {
    val found = query("com.atproto.repo.getRecord", "repo" to did, "collection" to collection, "rkey" to rkey)
    OwnRecord(found.needObject("value"), found.str("cid"))
} catch (error: XrpcError) {
    if (error.error == "RecordNotFound") null else throw error
}

/** Writes one of an account's own records over the version read, or deletes it with `null`: refused if it changed meanwhile. */
suspend fun XrpcClient.putOwnRecord(collection: String, rkey: String, did: String, value: JsonObject?, over: String?) {
    if (value != null) {
        procedure(
            "com.atproto.repo.putRecord",
            json("repo" to did, "collection" to collection, "rkey" to rkey, "record" to value, "swapRecord" to over),
        )
    } else {
        procedure("com.atproto.repo.deleteRecord", json("repo" to did, "collection" to collection, "rkey" to rkey, "swapRecord" to over))
    }
}

private fun strings(value: JsonElement?): List<String> = (value as? JsonArray)?.mapNotNull { it.stringValue } ?: emptyList()

private fun JsonObject.without(key: String) = JsonObject(this - key)

private fun JsonObject.setting(key: String, value: JsonElement?) = if (value == null) without(key) else JsonObject(this + (key to value))

/** Pins one of the account's posts to the top of its profile, in place of any other, or unpins: only that changed. */
suspend fun XrpcClient.pin(post: RecordRef?, did: String) {
    val found = ownRecord("app.bsky.actor.profile", "self", did)
    val value = (found?.value ?: json("\$type" to "app.bsky.actor.profile")).setting("pinnedPost", post?.json)
    putOwnRecord("app.bsky.actor.profile", "self", did, value, found?.cid)
}

/** Hides a reply from a thread the account started, for everyone, or shows it again: who may reply stays as it was. */
suspend fun XrpcClient.hideReply(reply: String, root: String, hidden: Boolean, did: String) {
    val rkey = RecordAddress.parse(root)?.rkey ?: throw IllegalArgumentException("not a record's address: $root")
    val found = ownRecord("app.bsky.feed.threadgate", rkey, did)
    var value = found?.value ?: json("\$type" to "app.bsky.feed.threadgate", "post" to root, "createdAt" to Instant.now().atproto)
    val replies = strings(value["hiddenReplies"]).filter { it != reply } + if (hidden) listOf(reply) else emptyList()
    value = value.setting("hiddenReplies", toJson(replies))
    // Nothing left to say, no rules and none hidden: it goes.
    val empty = replies.isEmpty() && value["allow"] == null
    if (empty && found == null) return
    putOwnRecord("app.bsky.feed.threadgate", rkey, did, if (empty) null else value, found?.cid)
}

/** Takes the account's post out of someone's quote of it, or puts it back: whether it may be quoted stays. */
suspend fun XrpcClient.detach(quote: String, quoted: String, detached: Boolean, did: String) {
    val rkey = RecordAddress.parse(quoted)?.rkey ?: throw IllegalArgumentException("not a record's address: $quoted")
    val found = ownRecord("app.bsky.feed.postgate", rkey, did)
    var value = found?.value ?: json("\$type" to "app.bsky.feed.postgate", "post" to quoted, "createdAt" to Instant.now().atproto)
    val out = strings(value["detachedEmbeddingUris"]).filter { it != quote } + if (detached) listOf(quote) else emptyList()
    value = value.setting("detachedEmbeddingUris", toJson(out))
    val rules = value["embeddingRules"] as? JsonArray ?: JsonArray(emptyList())
    val empty = out.isEmpty() && rules.isEmpty()
    if (empty && found == null) return
    putOwnRecord("app.bsky.feed.postgate", rkey, did, if (empty) null else value, found?.cid)
}

/** Who may reply to and quote one of the account's posts, as its gates say now. */
suspend fun XrpcClient.interaction(post: String, did: String): PostInteraction {
    val rkey = RecordAddress.parse(post)?.rkey ?: throw IllegalArgumentException("not a record's address: $post")
    val threadgate = ownRecord("app.bsky.feed.threadgate", rkey, did)
    val postgate = ownRecord("app.bsky.feed.postgate", rkey, did)
    val allow = (threadgate?.value?.get("allow") as? JsonArray)?.let { PostInteraction.ReplyRule.read(it) }
    val rules = postgate?.value?.get("embeddingRules") as? JsonArray
    val quotes = rules?.none { (it as? JsonObject)?.lexiconType == PostInteraction.DISABLE_QUOTES } ?: true
    return PostInteraction(allow, quotes)
}

/** Changes who may reply to and quote one of the account's posts, after it's posted: hidden replies and detached quotes kept. */
suspend fun XrpcClient.setInteraction(interaction: PostInteraction, post: String, did: String) {
    val rkey = RecordAddress.parse(post)?.rkey ?: throw IllegalArgumentException("not a record's address: $post")
    val thread = ownRecord("app.bsky.feed.threadgate", rkey, did)
    val gate = (thread?.value ?: json("\$type" to "app.bsky.feed.threadgate", "post" to post, "createdAt" to Instant.now().atproto))
        .setting("allow", interaction.allow?.let { allow -> JsonArray(allow.map { it.record }) })
    val threadEmpty = gate["allow"] == null && strings(gate["hiddenReplies"]).isEmpty()
    if (!(threadEmpty && thread == null)) {
        putOwnRecord("app.bsky.feed.threadgate", rkey, did, if (threadEmpty) null else gate, thread?.cid)
    }
    val embed = ownRecord("app.bsky.feed.postgate", rkey, did)
    val postgate = (embed?.value ?: json("\$type" to "app.bsky.feed.postgate", "post" to post, "createdAt" to Instant.now().atproto))
        .setting("embeddingRules", if (interaction.quotes) null else JsonArray(listOf(json("\$type" to PostInteraction.DISABLE_QUOTES))))
    val embedEmpty = interaction.quotes && strings(postgate["detachedEmbeddingUris"]).isEmpty()
    if (!(embedEmpty && embed == null)) {
        putOwnRecord("app.bsky.feed.postgate", rkey, did, if (embedEmpty) null else postgate, embed?.cid)
    }
}

/** Several writes to the account's repository, all or none: what each made, in order. */
suspend fun XrpcClient.applyWrites(writes: List<JsonObject>, did: String): List<JsonObject> =
    procedure("com.atproto.repo.applyWrites", json("repo" to did, "writes" to writes)).arr("results").lenient { it }
