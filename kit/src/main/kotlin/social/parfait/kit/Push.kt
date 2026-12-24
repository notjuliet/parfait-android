package social.parfait.kit

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** What parfait's push server can be asked to push, as `listNotifications` names each reason. */
enum class PushKind(val rawValue: String) {
    REPLY("reply"), MENTION("mention"), QUOTE("quote"), LIKE("like"), REPOST("repost"), FOLLOW("follow");

    /** Whether it's someone talking to the account, in a post of theirs. */
    val isTalking: Boolean get() = this == REPLY || this == MENTION || this == QUOTE

    companion object {
        /** The kind a reason comes under: a like or repost of a repost, with likes and reposts. */
        fun of(reason: String): PushKind? = entries.firstOrNull { it.rawValue == reason.removeSuffix("-via-repost") }
    }
}

/** What the push server pushes a kind of notification as, if it does. Likes and reposts of reposts come with likes and reposts. */
val NotificationPreferences.Kind.push: PushKind?
    get() = when (this) {
        NotificationPreferences.Kind.REPLY -> PushKind.REPLY
        NotificationPreferences.Kind.MENTION -> PushKind.MENTION
        NotificationPreferences.Kind.QUOTE -> PushKind.QUOTE
        NotificationPreferences.Kind.LIKE -> PushKind.LIKE
        NotificationPreferences.Kind.REPOST -> PushKind.REPOST
        NotificationPreferences.Kind.FOLLOW -> PushKind.FOLLOW
        else -> null
    }

/** Who each pushed reason is wanted from, for the server, which can't read the account's settings: everyone, where it's not said. */
val NotificationPreferences.pushedFrom: Map<String, String>
    get() = settings.mapNotNull { (kind, setting) ->
        val reason = when (kind) {
            NotificationPreferences.Kind.LIKE_VIA_REPOST -> "like-via-repost"
            NotificationPreferences.Kind.REPOST_VIA_REPOST -> "repost-via-repost"
            else -> kind.push?.rawValue ?: return@mapNotNull null
        }
        when {
            setting.list == false -> reason to "off"
            setting.include == "follows" -> reason to "follows"
            else -> null
        }
    }.toMap()

/** Where a phone's pushed to: an address of its push service's, and what each push is encrypted with (Web Push). */
data class PushDevice(val address: String, val key: String, val secret: String)

/**
 * parfait's own push server, which watches Bluesky for an account's notifications and pushes each to its devices,
 * naming only the record: the app reads the rest as the account.
 */
class PushServer(private val url: HttpUrl, private val http: OkHttpClient = Http.client) {
    /**
     * The key it signs its pushes with, which a phone's push service is told, to take them from it alone: in its own
     * DID document. None where it doesn't push to Android.
     */
    suspend fun key(): String? = XrpcClient.decode(http.send(Request.Builder().url(url.resolve("/.well-known/did.json")!!).build()))
        .arr("service")?.firstNotNullOfOrNull { it.asObject()?.str("webPushKey") }

    /**
     * Asks for an account's notifications of some kinds to be pushed to this phone, each time replacing the last. Called
     * with the account's own server (`pds`), which vouches for it.
     *
     * @param from Who each is wanted from (see [pushedFrom]): none if it couldn't be read, and the server goes by what it
     *   was last told.
     */
    suspend fun register(pds: XrpcClient, device: PushDevice, kinds: Set<PushKind>, from: Map<String, String>?) = call(
        pds, REGISTER,
        json(
            "platform" to "android", "appId" to "social.parfait.android", "token" to device.address,
            "keys" to json("p256dh" to device.key, "auth" to device.secret),
            "kinds" to JsonArray(kinds.map { JsonPrimitive(it.rawValue) }),
            "from" to from?.let { JsonObject(it.mapValues { (_, who) -> JsonPrimitive(who) }) },
        ),
    )

    /** Stops an account's notifications coming to an address; others' there stay. */
    suspend fun unregister(pds: XrpcClient, address: String) = call(pds, UNREGISTER, json("platform" to "android", "token" to address))

    private suspend fun call(pds: XrpcClient, method: String, input: JsonObject) {
        val pass = pds.serviceAuth(AUDIENCE, method, minutes = null)
        val request = XrpcRequest(
            XrpcRequest.Method.POST, method, body = input.toString().encodeToByteArray(),
            headers = mapOf("content-type" to "application/json", "authorization" to "Bearer $pass"),
        )
        XrpcClient.decode(PublicTransport(url, http).send(request))
    }

    companion object {
        /** The service it's known by, as an account's server is asked for a pass to it. */
        private const val AUDIENCE = "did:web:push.parfait.social#parfait_push"
        private const val REGISTER = "social.parfait.push.register"
        private const val UNREGISTER = "social.parfait.push.unregister"

        /** What a sign-in asks for to be able to register: calls to it, by name. */
        internal val scopes = listOf(REGISTER, UNREGISTER).map { "rpc:$it?aud=${AUDIENCE.replace("#", "%23")}" }

        /** Whether a sign-in was granted that: one from before parfait asked for it wasn't. */
        fun mayRegister(scope: String): Boolean = REGISTER in scope
    }
}

/**
 * A notification as the push server names it: whose, why, the record that notifies (the like, the follow, the reply) and
 * who made it. Nothing more: the rest is read as the account.
 */
data class PushedNotification(val recipient: String, val reason: String, val uri: String, val actor: String) {
    val kind: PushKind? get() = PushKind.of(reason)

    /** Said where the rest can't be read just now. */
    val plainly: String
        get() = when (kind) {
            PushKind.REPLY -> "New reply"
            PushKind.MENTION -> "New mention"
            PushKind.QUOTE -> "New quote"
            PushKind.LIKE -> "New like"
            PushKind.REPOST -> "New repost"
            PushKind.FOLLOW -> "New follower"
            null -> "New notification"
        }

    /** As the server sends it, to be read again by [read]. */
    val json: String get() = json("recipient" to recipient, "reason" to reason, "uri" to uri, "actor" to actor).toString()

    companion object {
        /** From a push's own bytes; none if it isn't one of the server's. */
        fun read(push: ByteArray): PushedNotification? = quietly {
            val body = ParfaitJson.parseToJsonElement(push.decodeToString()) as JsonObject
            PushedNotification(body.need("recipient"), body.need("reason"), body.need("uri"), body.need("actor"))
        }
    }
}

/** What a pushed notification is about, as Bluesky has it for the account: who did it, what, and the post it's about or is. */
data class PushStory(
    val author: ProfileBasic,
    val reason: String,
    /** For a like or repost, the account's post; for a reply, mention or quote, the post itself. */
    val post: PostView?,
    /** Whether its author's picture is one the account's settings cover. */
    val hidesPicture: Boolean = false,
) {
    /**
     * Who did what. Someone talking, `to` whom, by handle, where there's more than one account here to tell apart: shown as
     * a message, it's said nowhere else.
     */
    fun title(to: String? = null): String = when (reason) {
        "like" -> "${author.name} liked your post"
        "repost" -> "${author.name} reposted your post"
        "like-via-repost" -> "${author.name} liked your repost"
        "repost-via-repost" -> "${author.name} reposted your repost"
        "follow" -> "${author.name} followed you"
        "reply" -> if (to != null) "${author.name} replied to @$to" else "${author.name} replied"
        "mention" -> "${author.name} mentioned ${to?.let { "@$it" } ?: "you"}"
        "quote" -> "${author.name} quoted ${to?.let { "@$it" } ?: "you"}"
        else -> author.name
    }

    /** The post's words; for one with none, or a follow, who it was. */
    val words: String
        get() = post?.let { RichText.plain(it.record.text, it.record.facets) }?.trim()?.takeIf { it.isNotEmpty() } ?: "@${author.handle}"
}

/**
 * The story of a pushed notification, read as the account: none if it's not to be shown, as when Bluesky doesn't list it,
 * its author being muted, or the account's settings hide it (a muted word, say).
 *
 * A push can come before Bluesky has the notification listed, so it's looked for again a moment later, `waits` seconds
 * apart: some take several. Among as many as Bluesky gives at once, as many can come together to a busy post.
 *
 * @param moderation The account's settings, asked for meanwhile.
 */
suspend fun XrpcClient.story(
    of: PushedNotification, waits: List<Int> = listOf(1, 2, 3, 4, 5, 10), moderation: suspend () -> ModerationOptions,
): PushStory? = coroutineScope {
    val settings = async { moderation() }
    suspend fun look() = query("app.bsky.notification.listNotifications", "reasons" to of.reason, "limit" to 100)
        .arr("notifications")?.mapNotNull { it.asObject() }?.firstOrNull { it.str("uri") == of.uri }

    var listed = look()
    for (wait in waits) {
        if (listed != null) break
        delay(wait * 1000L)
        listed = look()
    }
    val author = listed?.let { ProfileBasic.read(it.needObject("author")) }
    if (listed == null || author == null || author.isHidden) {
        settings.cancel()
        return@coroutineScope null
    }
    // The post: the reply, mention or quote itself, or the account's own that was liked.
    val about = if (of.kind?.isTalking == true) of.uri else listed.str("reasonSubject")
    val post = about?.takeIf { "/app.bsky.feed.post/" in it }?.let { quietly { posts(listOf(it)).firstOrNull() } }
    val options = settings.await()
    if (post != null && PostModeration.of(post, options).isFiltered) return@coroutineScope null
    PushStory(author, of.reason, post, Moderation.hidesPicture(author, options))
}
