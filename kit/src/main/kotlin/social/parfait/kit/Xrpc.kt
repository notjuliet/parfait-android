package social.parfait.kit

import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Duration
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** The one HTTP client everything shares: its connections and threads, kept warm. */
object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
}

/** A server's answer over HTTP: its status, headers and body, read whole. */
class HttpAnswer(val status: Int, private val headers: okhttp3.Headers, val body: ByteArray) {
    fun header(name: String): String? = headers[name]

    val isSuccess: Boolean get() = status in 200 until 300

    val text: String get() = body.decodeToString()
}

/** Sends a request and reads its answer whole, without blocking a thread while it waits. */
suspend fun OkHttpClient.send(request: Request): HttpAnswer = suspendCancellableCoroutine { continuation ->
    val call = newCall(request)
    continuation.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            // The connection can go as the body's read too, and nothing else says so: OkHttp takes a call that's been
            // answered as done with.
            val answer = try {
                response.use { HttpAnswer(it.code, it.headers, it.body.bytes()) }
            } catch (e: IOException) {
                return continuation.resumeWithException(e)
            }
            continuation.resume(answer) { _, _, _ -> }
        }
    })
}

/**
 * Asks for what's only read, which can be asked for twice: with nothing back in a while, it's asked for again. A connection
 * can go quiet with neither end told (the phone's left its Wi-Fi, say), and an answer waited for on it never comes.
 */
internal class Reading(http: OkHttpClient, quiet: Duration = Duration.ofSeconds(10)) {
    private val first = http.newBuilder().connectTimeout(quiet).readTimeout(quiet).build()
    /** Something slow, rather than lost, given longer. */
    private val again = http.newBuilder().readTimeout(quiet.multipliedBy(3)).build()

    /** `request` makes it, each time it's sent. */
    suspend fun send(request: suspend () -> Request): HttpAnswer = try {
        first.send(request())
    } catch (_: SocketTimeoutException) {
        // OkHttp asks the connection whether it's still there, and gives it a second to say so: gone, a new one's made.
        delay(1_200)
        again.send(request())
    }
}

/** Whether a request failed before reaching its server: no address for it, or no way through to it. */
internal val Throwable.neverLeft: Boolean
    get() = this is UnknownHostException || this is ConnectException || this is NoRouteToHostException

/**
 * Asked for every second for a few, while there's no way through to the server: a phone just turned on, or out of a tunnel,
 * has its network a moment after the app's opened.
 */
private suspend fun <T> onceThrough(ask: suspend () -> T): T {
    repeat(5) {
        try {
            return ask()
        } catch (lost: IOException) {
            if (!lost.neverLeft) throw lost
            delay(1_000)
        }
    }
    return ask()
}

/** Its scheme, host and port, as a server is known by ("https://bsky.social"). */
val HttpUrl.origin: String
    get() = if (port == HttpUrl.defaultPort(scheme)) "$scheme://$host" else "$scheme://$host:$port"

/** One call to a server, by its lexicon name: a query (GET) or a procedure (POST). */
class XrpcRequest(
    val method: Method,
    val nsid: String,
    val query: List<Pair<String, String>> = emptyList(),
    val body: ByteArray? = null,
    val headers: Map<String, String> = emptyMap(),
    /**
     * Not to be asked again by itself where it's already got there: whoever sends it looks for what it made instead, as
     * with a message, which would be said twice.
     */
    val once: Boolean = false,
) {
    enum class Method { GET, POST }

    /** The address it's sent to on a server. OkHttp writes "+" in a value as %2B, not a space. */
    fun url(service: HttpUrl): HttpUrl {
        val builder = service.newBuilder().addPathSegments("xrpc/$nsid")
        for ((name, value) in query) builder.addQueryParameter(name, value)
        return builder.build()
    }

    /** The request as sent to a server at `service`. */
    fun request(service: HttpUrl): Request {
        val builder = Request.Builder().url(url(service))
        for ((name, value) in headers) builder.header(name, value)
        when (method) {
            Method.GET -> builder.get()
            Method.POST -> builder.post(
                (body ?: ByteArray(0)).toRequestBody(headers.entries.firstOrNull { it.key.equals("content-type", true) }?.value?.toMediaType())
            )
        }
        return builder.build()
    }
}

/**
 * What carries a call to a server: anyone's (see [PublicTransport]), or a signed-in account's (see
 * [OAuthSession]), which signs it and sends it to the account's own server.
 */
fun interface XrpcTransport {
    suspend fun send(request: XrpcRequest): HttpAnswer

    /** What the sign-in it carries was allowed, as its server put it; none for anyone's. */
    val allowed: String? get() = null
}

/** A server asked as anyone, with no account: Bluesky's public AppView, say. */
class PublicTransport(val service: HttpUrl, private val http: OkHttpClient = Http.client) : XrpcTransport {
    private val reading = Reading(http)

    override suspend fun send(request: XrpcRequest): HttpAnswer {
        val made = request.request(service)
        return if (request.method == XrpcRequest.Method.GET) reading.send { made } else http.send(made)
    }
}

/** A server's refusal, as XRPC words it: `error` its name ("InvalidRequest"), `message` for people. */
class XrpcError(
    val status: Int,
    val error: String?,
    override val message: String?,
    /** The start of what the server sent, when it wasn't an XRPC refusal: for looking into it. */
    val body: String? = null,
) : Exception(message ?: error ?: "The server answered $status.") {
    val description: String get() = message ?: error ?: "The server answered $status."

    /** Whether what was asked for isn't there, rather than couldn't be read just now. */
    val isGone: Boolean
        get() = status == 404 ||
            status == 400 && (error == "RecordNotFound" || error == "NotFound" || message?.contains("not found", ignoreCase = true) == true)
}

/**
 * The moderation services whose labels an account's reads ask for, changed as it subscribes and
 * unsubscribes: shared by every copy of its client, and read as each request goes out.
 */
class AcceptedLabelers(dids: List<String>) {
    private val value = AtomicReference(dids)
    var dids: List<String>
        get() = value.get()
        set(new) = value.set(new)
}

/** Something a query is asked with: text, a number, yes or no, or several of one. Nothing is left out. */
private fun queryValues(value: Any?): List<String> = when (value) {
    null -> emptyList()
    is String -> listOf(value)
    is Int, is Long -> listOf(value.toString())
    is Boolean -> listOf(if (value) "true" else "false")
    is Iterable<*> -> value.flatMap(::queryValues)
    else -> throw IllegalArgumentException("not a query parameter: $value")
}

/** Calls by lexicon name over a transport, their answers read. */
class XrpcClient(
    val transport: XrpcTransport,
    /**
     * The service an account's server forwards its reads to, as `atproto-proxy` names it: an AppView
     * (`did:web:api.bsky.app#bsky_appview`), or chat.
     */
    proxy: String? = null,
    /** The labelers asked for, as they are when each request goes out. */
    val acceptedLabelers: AcceptedLabelers? = null,
) {
    constructor(transport: XrpcTransport, proxy: String? = null, labelers: List<String>) :
        this(transport, proxy, if (labelers.isEmpty()) null else AcceptedLabelers(labelers))

    private val fixed: Map<String, String> = proxy?.let { mapOf("atproto-proxy" to it) } ?: emptyMap()

    val headers: Map<String, String>
        get() {
            val dids = acceptedLabelers?.dids
            if (dids.isNullOrEmpty()) return fixed
            return fixed + ("atproto-accept-labelers" to dids.joinToString(", "))
        }

    /** A query, its answer as it came. Parameters with no value are left out. */
    suspend fun query(nsid: String, vararg parameters: Pair<String, Any?>): JsonObject =
        query(nsid, parameters.flatMap { (name, value) -> queryValues(value).map { name to it } })

    /** A query asked with its parameters already spelled out, and any headers of its own beside every request's. */
    suspend fun query(nsid: String, items: List<Pair<String, String>>, extra: Map<String, String> = emptyMap()): JsonObject =
        query(nsid, items, extra) { it }

    /** A query, its answer read by `read`: off the thread it's asked from, as a page of posts is a lot to read. */
    suspend fun <T> query(nsid: String, vararg parameters: Pair<String, Any?>, read: (JsonObject) -> T): T =
        query(nsid, parameters.flatMap { (name, value) -> queryValues(value).map { name to it } }, read = read)

    suspend fun <T> query(nsid: String, items: List<Pair<String, String>>, extra: Map<String, String> = emptyMap(), read: (JsonObject) -> T): T {
        val answer = onceThrough { transport.send(XrpcRequest(XrpcRequest.Method.GET, nsid, items, headers = headers + extra)) }
        return withContext(Dispatchers.Default) { read(decode(answer)) }
    }

    suspend fun procedure(nsid: String, input: JsonElement, once: Boolean = false): JsonObject {
        val request = XrpcRequest(
            XrpcRequest.Method.POST, nsid, body = input.toString().encodeToByteArray(),
            headers = headers + ("content-type" to "application/json"), once = once,
        )
        val answer = transport.send(request)
        // A procedure that answers with nothing but that it's done: muting someone, say.
        if (answer.isSuccess && answer.body.isEmpty()) return JsonObject(emptyMap())
        return withContext(Dispatchers.Default) { decode(answer) }
    }

    /** Sends bytes as they are: a picture, a video, a file of captions. */
    suspend fun upload(nsid: String, data: ByteArray, mime: String): JsonObject =
        decode(transport.send(XrpcRequest(XrpcRequest.Method.POST, nsid, body = data, headers = headers + ("content-type" to mime))))

    companion object {
        fun decode(answer: HttpAnswer): JsonObject {
            if (!answer.isSuccess) throw refusal(answer)
            if (answer.body.isEmpty()) return JsonObject(emptyMap())
            return ParfaitJson.parseToJsonElement(answer.text) as? JsonObject ?: throw Malformed("not an object")
        }

        fun refusal(answer: HttpAnswer): XrpcError {
            val body = runCatching { ParfaitJson.parseToJsonElement(answer.text) as? JsonObject }.getOrNull()
            val error = body?.str("error")
            val message = body?.str("message")
            return XrpcError(
                answer.status, error, message,
                body = if (body == null) answer.body.take(300).toByteArray().decodeToString() else null,
            )
        }

        /** Reading Bluesky as anyone, from its public AppView. */
        val guest: XrpcClient by lazy {
            XrpcClient(PublicTransport(Bluesky.publicAppView.toHttpUrl()), labelers = Bluesky.labelers())
        }

        /** Searching posts as anyone, at Bluesky's AppView itself: its public copy refuses that without an account. */
        val anyone: XrpcClient by lazy {
            XrpcClient(PublicTransport(Bluesky.appView.toHttpUrl()), labelers = Bluesky.labelers())
        }

        /**
         * Reading Bluesky as an account: through its own server to Bluesky's AppView, with the labels of the
         * moderation services it subscribes to.
         */
        fun bluesky(session: OAuthSession, labelers: List<String> = emptyList()): XrpcClient =
            XrpcClient(session, Bluesky.APP_VIEW_PROXY, AcceptedLabelers(Bluesky.labelers(labelers)))

        /** An account's own server, asked directly: for what it keeps itself, like preferences. */
        fun pds(session: OAuthSession): XrpcClient = XrpcClient(session)
    }
}

/** Bluesky's own services, by name. */
object Bluesky {
    /** Its AppView, as an account's server is asked to forward reads to it. */
    const val APP_VIEW_PROXY = "did:web:api.bsky.app#bsky_appview"

    /** Its AppView's public, cached copy: what anyone reads without an account. */
    const val publicAppView = "https://public.api.bsky.app"

    /** Its AppView itself, asked as anyone: for what its public copy won't do without an account, a search of posts. */
    const val appView = "https://api.bsky.app"

    /** Its moderation service. */
    const val LABELER = "did:plc:ar7c4by46qjdydhdevvrndac"

    /** Discover, the feed shown to someone not signed in. */
    const val DISCOVER_FEED = "at://did:plc:z72i7hdynmk6r22z27h6tvur/app.bsky.feed.generator/whats-hot"

    /**
     * The moderation services whose labels are asked for with each read: Bluesky's own, with what it hides
     * taken out by the AppView itself, then those an account subscribes to.
     */
    fun labelers(subscribed: List<String> = emptyList()): List<String> =
        listOf("$LABELER;redact") + subscribed.filter { it != LABELER }
}
