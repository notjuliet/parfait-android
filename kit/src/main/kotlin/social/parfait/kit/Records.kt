package social.parfait.kit

import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.Base64
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

/** A record in someone's repository, by its address. */
@Serializable
data class RecordRef(val uri: String, val cid: String) {
    val json: JsonObject get() = json("uri" to uri, "cid" to cid)

    companion object {
        fun read(body: JsonObject) = RecordRef(body.need("uri"), body.need("cid"))
    }
}

/** What a reply answers: the post it's under, and the one its whole thread started from. */
@Serializable
data class ReplyRefs(val root: RecordRef, val parent: RecordRef) {
    val json: JsonObject get() = json("root" to root.json, "parent" to parent.json)

    companion object {
        fun read(body: JsonObject) = ReplyRefs(RecordRef.read(body.needObject("root")), RecordRef.read(body.needObject("parent")))
    }
}

/** The parts of a record's address: `at://<repo>/<collection>/<rkey>`. */
data class RecordAddress(val repo: String, val collection: String, val rkey: String) {
    companion object {
        fun parse(uri: String): RecordAddress? {
            if (!uri.startsWith("at://")) return null
            val parts = uri.removePrefix("at://").split("/")
            if (parts.size != 3 || parts.any { it.isEmpty() }) return null
            return RecordAddress(parts[0], parts[1], parts[2])
        }
    }
}

/**
 * Where a post or a person is on the web, for copying and sharing: on parfait, by DID as the web app writes
 * its own links, so one still leads there after a change of handle.
 */
object WebLink {
    const val SITE = "https://parfait.social"

    /** Bluesky's own app, for people who don't use parfait. */
    const val BSKY = "https://bsky.app"

    fun profile(did: String, onBsky: Boolean = false): String = if (onBsky) "$BSKY/profile/$did" else "$SITE/$did"

    fun post(uri: String, onBsky: Boolean = false): String? {
        val address = RecordAddress.parse(uri)?.takeIf { it.collection == "app.bsky.feed.post" } ?: return null
        return if (onBsky) "$BSKY/profile/${address.repo}/post/${address.rkey}" else "$SITE/${address.repo}/post/${address.rkey}"
    }
}

/**
 * A new record's key: the time it's made, to the microsecond, and a little chance, in the thirty-two letters
 * keys are written in. Each later than the last, as a repository sorts by.
 */
object RecordKey {
    private const val ALPHABET = "234567abcdefghijklmnopqrstuvwxyz"
    private val last = AtomicLong(0)

    fun new(now: Instant = Instant.now()): String {
        val micros = now.epochSecond * 1_000_000 + now.nano / 1000
        val stamp = last.updateAndGet { maxOf(micros, it + 1) }
        return encode((stamp shl 10) or Random.nextLong(1024))
    }

    /** A key made from the time alone, as atproto writes them (a TID). */
    fun tid(at: Instant = Instant.now()): String =
        encode(((at.epochSecond * 1_000_000 + at.nano / 1000) shl 10) or Random.nextLong(1024))

    private fun encode(start: Long): String {
        var value = start
        val chars = CharArray(13)
        for (index in 12 downTo 0) {
            chars[index] = ALPHABET[(value and 31).toInt()]
            value = value ushr 5
        }
        return String(chars)
    }
}

/**
 * A record's version (its CID), as Bluesky works it out once it's stored: its canonical CBOR (DAG-CBOR),
 * hashed. For a thread sent in one write: each reply names the version of the post before it, which isn't
 * made yet, so it's worked out here first, as the web app does (its lib/record-cid.ts), byte for byte.
 */
object RecordCid {
    class NotARecord : Exception("not a record")

    fun of(record: JsonElement): String {
        val out = ByteArrayOutputStream()
        encode(record, out)
        // Version 1, DAG-CBOR, SHA-256 of 32 bytes, then the digest: in base32, lowercased.
        val cid = byteArrayOf(0x01, 0x71, 0x12, 0x20) + sha256(out.toByteArray())
        return "b" + Base32.encode(cid)
    }

    internal fun encode(value: JsonElement, out: ByteArrayOutputStream) {
        when (value) {
            is JsonNull -> out.write(0xF6)
            is JsonPrimitive -> when {
                value.isString -> {
                    val utf8 = value.content.encodeToByteArray()
                    head(3, utf8.size.toLong(), out)
                    out.write(utf8)
                }
                value.booleanOrNull != null -> out.write(if (value.booleanOrNull == true) 0xF5 else 0xF4)
                value.longOrNull != null -> {
                    val number = value.longOrNull!!
                    if (number < 0) head(1, -(number + 1), out) else head(0, number, out)
                }
                else -> {
                    // Never in a post (records take no fractions), but encoded as the web would.
                    val number = value.content.toDoubleOrNull()?.takeIf { it.isFinite() } ?: throw NotARecord()
                    out.write(0xFB)
                    val bits = number.toRawBits()
                    for (shift in 56 downTo 0 step 8) out.write(((bits ushr shift) and 0xFF).toInt())
                }
            }
            is JsonArray -> {
                head(4, value.size.toLong(), out)
                for (each in value) encode(each, out)
            }
            is JsonObject -> {
                // A link to another record or blob (`$link`), or bytes (`$bytes`), alone in it.
                val link = value["\$link"].stringValue
                if (value.size == 1 && link != null) {
                    if (!link.startsWith("b")) throw NotARecord()
                    val decoded = Base32.decode(link.drop(1)) ?: throw NotARecord()
                    head(6, 42, out)
                    head(2, decoded.size + 1L, out)
                    out.write(0)
                    out.write(decoded)
                    return
                }
                val bytes = value["\$bytes"].stringValue
                if (value.size == 1 && bytes != null) {
                    val data = try {
                        Base64.getDecoder().decode(bytes.padEnd(bytes.length + (4 - bytes.length % 4) % 4, '='))
                    } catch (_: IllegalArgumentException) {
                        throw NotARecord()
                    }
                    head(2, data.size.toLong(), out)
                    out.write(data)
                    return
                }
                // Keys by how long they are in UTF-8, then byte by byte.
                val keys = value.keys.map { it to it.encodeToByteArray() }.sortedWith { one, two ->
                    if (one.second.size != two.second.size) one.second.size - two.second.size
                    else compareBytes(one.second, two.second)
                }
                head(5, keys.size.toLong(), out)
                for ((key, utf8) in keys) {
                    head(3, utf8.size.toLong(), out)
                    out.write(utf8)
                    encode(value.getValue(key), out)
                }
            }
        }
    }

    private fun compareBytes(one: ByteArray, two: ByteArray): Int {
        for (index in 0 until minOf(one.size, two.size)) {
            val difference = (one[index].toInt() and 0xFF) - (two[index].toInt() and 0xFF)
            if (difference != 0) return difference
        }
        return one.size - two.size
    }

    /** A major type and its argument, in as few bytes as it fits. */
    private fun head(major: Int, argument: Long, out: ByteArrayOutputStream) {
        val type = major shl 5
        fun bytes(count: Int) {
            for (shift in (count - 1) * 8 downTo 0 step 8) out.write(((argument ushr shift) and 0xFF).toInt())
        }
        when {
            argument < 24 -> out.write(type or argument.toInt())
            argument < 0x100 -> { out.write(type or 24); bytes(1) }
            argument < 0x10000 -> { out.write(type or 25); bytes(2) }
            argument < 0x1_0000_0000 -> { out.write(type or 26); bytes(4) }
            else -> { out.write(type or 27); bytes(8) }
        }
    }
}

/** Base32 as CIDs are written (RFC 4648, lowercase, no padding). */
internal object Base32 {
    private const val ALPHABET = "abcdefghijklmnopqrstuvwxyz234567"

    fun encode(bytes: ByteArray): String {
        val out = StringBuilder()
        var buffer = 0L
        var bits = 0
        for (byte in bytes) {
            buffer = (buffer shl 8) or (byte.toLong() and 0xFF)
            bits += 8
            while (bits >= 5) {
                out.append(ALPHABET[((buffer shr (bits - 5)) and 31).toInt()])
                bits -= 5
            }
        }
        if (bits > 0) out.append(ALPHABET[((buffer shl (5 - bits)) and 31).toInt()])
        return out.toString()
    }

    fun decode(text: String): ByteArray? {
        val out = ByteArrayOutputStream()
        var buffer = 0L
        var bits = 0
        for (character in text.lowercase()) {
            val value = ALPHABET.indexOf(character)
            if (value < 0) return null
            buffer = (buffer shl 5) or value.toLong()
            bits += 5
            if (bits >= 8) {
                out.write(((buffer shr (bits - 8)) and 0xFF).toInt())
                bits -= 8
            }
        }
        return out.toByteArray()
    }
}

// Writing records

/**
 * Writes a record to an account's own repository, under a key chosen for it (`rkey`) or one the server gives it. Asked of
 * its own server, as itself.
 */
suspend fun XrpcClient.createRecord(repo: String, collection: String, record: JsonObject, rkey: String? = null): RecordRef =
    RecordRef.read(procedure("com.atproto.repo.createRecord", json("repo" to repo, "collection" to collection, "rkey" to rkey, "record" to record)))

/** Takes a record back out of its repository, by its address. */
suspend fun XrpcClient.deleteRecord(uri: String) {
    val address = RecordAddress.parse(uri) ?: throw IllegalArgumentException("not a record's address: $uri")
    procedure(
        "com.atproto.repo.deleteRecord",
        json("repo" to address.repo, "collection" to address.collection, "rkey" to address.rkey),
    )
}

/**
 * Takes one of the account's posts away, its rules for who may reply to it and quote it with it, as the web and the iOS
 * app do: those are records of their own under the post's key, left behind otherwise. Taking out rules that were never
 * there does nothing; one that can't be taken out doesn't keep the post.
 */
suspend fun XrpcClient.deletePost(uri: String) {
    deleteRecord(uri)
    val address = RecordAddress.parse(uri) ?: return
    for (rules in listOf("app.bsky.feed.threadgate", "app.bsky.feed.postgate")) {
        quietly { deleteRecord("at://${address.repo}/$rules/${address.rkey}") }
    }
}

private suspend fun XrpcClient.writeAbout(collection: String, subject: Any, did: String): RecordRef =
    createRecord(
        did, collection,
        json("\$type" to collection, "subject" to subject, "createdAt" to Instant.now().atproto),
    )

/** Likes a post as an account: the address of the like, for taking it back. */
suspend fun XrpcClient.like(post: PostView, did: String): RecordRef =
    writeAbout("app.bsky.feed.like", RecordRef(post.uri, post.cid).json, did)

/** Reposts a post as an account. */
suspend fun XrpcClient.repost(post: PostView, did: String): RecordRef =
    writeAbout("app.bsky.feed.repost", RecordRef(post.uri, post.cid).json, did)

/** Follows someone as an account. */
suspend fun XrpcClient.follow(who: String, did: String): RecordRef = writeAbout("app.bsky.graph.follow", who, did)

/** Blocks someone as an account: the address of the block, for taking it back. */
suspend fun XrpcClient.block(who: String, did: String): RecordRef = writeAbout("app.bsky.graph.block", who, did)

/**
 * Mutes someone, or stops muting them. Unlike a block, a mute isn't a record anyone can read: it's kept
 * privately by Bluesky, so it's asked of the AppView, as the account.
 */
suspend fun XrpcClient.setMute(muted: Boolean, who: String, onlyReposts: Boolean = false) {
    procedure(
        if (muted) "app.bsky.graph.muteActor" else "app.bsky.graph.unmuteActor",
        json("actor" to who, "onlyReposts" to if (muted && onlyReposts) true else null),
    )
}

/** Saves a post for later, or lets it go. */
suspend fun XrpcClient.setBookmark(on: Boolean, post: PostView) {
    if (on) procedure("app.bsky.bookmark.createBookmark", json("uri" to post.uri, "cid" to post.cid))
    else procedure("app.bsky.bookmark.deleteBookmark", json("uri" to post.uri))
}

/** Mutes a thread, by its first post, or unmutes it: no more notifications from it. */
suspend fun XrpcClient.muteThread(root: String, muted: Boolean) {
    procedure(if (muted) "app.bsky.graph.muteThread" else "app.bsky.graph.unmuteThread", json("root" to root))
}
