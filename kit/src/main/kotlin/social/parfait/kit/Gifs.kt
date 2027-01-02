package social.parfait.kit

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * GIFs for posts, from Klipy, through Bluesky's own GIF service: the one its app's picker uses, which asks for no key.
 * Results come in Tenor's shape. A GIF goes into a post as Bluesky's app puts it: a link to the GIF, with its size and
 * the names of its lighter video versions in the address, so every app can show it.
 */
object Gifs {
    internal const val SERVICE = "https://gifs.bsky.app/klipy/v2"

    /** One GIF as the service describes it: only what's used here. */
    data class Result(val id: String, val title: String, val contentDescription: String?, internal val formats: Map<String, Format>) {
        data class Format(val url: String, val dims: List<Int>)

        internal val gif: Format? get() = formats["gif"]

        /** Its width over its height. */
        val ratio: Double
            get() {
                val dims = gif?.dims ?: return 1.0
                return if (dims.size == 2 && dims[1] > 0) dims[0].toDouble() / dims[1] else 1.0
            }

        /** A small one that moves, to show in the picker; smaller still if it's to be `light`, on mobile data. */
        fun moving(light: Boolean): String? = (if (light) formats["nanogif"] ?: formats["tinygif"] else formats["tinygif"] ?: formats["nanogif"])?.url

        /** A still of it, for while that loads. */
        val still: String? get() = (formats["tinygifpreview"] ?: formats["preview"])?.url

        companion object {
            fun read(body: JsonObject) = Result(
                body.need("id"), body.need("title"), body.str("content_description"),
                (body.obj("media_formats") ?: throw Malformed("media_formats")).mapNotNull { (name, value) ->
                    val format = value.asObject() ?: return@mapNotNull null
                    val url = format.str("url") ?: return@mapNotNull null
                    name to Format(url, format.arr("dims")?.mapNotNull { (it as? JsonPrimitive)?.content?.toIntOrNull() } ?: emptyList())
                }.toMap(),
            )
        }
    }

    data class Page(val results: List<Result>, /** Where the next page starts, if there's one. */ val next: String?)

    /** Trending GIFs, or those matching what's typed, a page at a time. */
    suspend fun find(query: String, after: String? = null, region: String? = null, http: OkHttpClient = Http.client): Page {
        val trimmed = Compose.trimmed(query)
        val url = "$SERVICE/${if (trimmed.isEmpty()) "featured" else "search"}".toHttpUrl().newBuilder()
            .addQueryParameter("client_key", "parfait-android")
            // A multiple of 2 and 3: full rows in two columns or three.
            .addQueryParameter("limit", "30")
            // Bluesky's own setting: about a PG-13 film.
            .addQueryParameter("contentfilter", "low")
            .apply {
                region?.let { addQueryParameter("locale", it.lowercase()) }
                if (trimmed.isNotEmpty()) addQueryParameter("q", trimmed)
                after?.let { addQueryParameter("pos", it) }
            }.build()
        val answer = http.send(Request.Builder().url(url).build())
        if (answer.status != 200) throw XrpcError(answer.status, null, "Couldn't load GIFs. Bluesky's GIF service returned ${answer.status}.")
        val body = ParfaitJson.parseToJsonElement(answer.text) as? JsonObject ?: throw Malformed("not an object")
        val results = body.arr("results").lenient(Result::read)
        val next = body.str("next")
        return Page(results, if (results.isEmpty() || next.isNullOrEmpty()) null else next)
    }
}

/** A GIF chosen for a post, as a draft keeps it: one from the picker, made as Bluesky's app makes it. */
fun Draft.Gif.Companion.of(result: Gifs.Result): Draft.Gif? {
    val gif = result.gif ?: return null
    if (gif.dims.size != 2) return null
    val still = result.formats["preview"]?.url ?: result.still ?: return null
    val url = gif.url.toHttpUrlOrNull() ?: return null
    val builder = url.newBuilder().query(null)
        .addQueryParameter("hh", gif.dims[1].toString())
        .addQueryParameter("ww", gif.dims[0].toString())
    // Klipy names each version differently, so the post carries their names to find them by.
    if (url.host == "static.klipy.com") {
        fun name(format: String) = result.formats[format]?.url?.toHttpUrlOrNull()?.pathSegments?.lastOrNull()?.substringBeforeLast('.')
        name("mp4")?.let { builder.addQueryParameter("mp4", it) }
        name("webm")?.let { builder.addQueryParameter("webm", it) }
    }
    return Draft.Gif(
        uri = builder.build().toString(),
        title = result.contentDescription?.takeIf { it.isNotEmpty() } ?: result.title,
        width = gif.dims[0],
        height = gif.dims[1],
        still = still,
        video = result.formats["mp4"]?.url,
    )
}
