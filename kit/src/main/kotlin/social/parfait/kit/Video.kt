package social.parfait.kit

import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source

/** A video's captions as Bluesky takes them: WebVTT files, one a language, so many and no larger. */
object VideoCaptions {
    const val MOST = 20
    const val MAX_BYTES = 20_000
    const val MIME = "text/vtt"

    /**
     * The language a captions file is likely in: one named in its file name ("film.fr.vtt", "subs_pt"), as the web reads
     * it, not already taken by another of the video's; else the first of `likely` that isn't; else English.
     */
    fun language(file: String, taken: Set<String>, likely: List<String>): String {
        val codes = PostLanguages.all.map { it.first }.toSet()
        val stem = file.lowercase().removeSuffix(".vtt")
        val named = stem.split('.', '_', '-', ' ').reversed().firstOrNull { it in codes && it !in taken }
        return named ?: (likely + "en").firstOrNull { it !in taken } ?: "en"
    }
}

/** Where an upload has got to, for the progress line: sending the file, then Bluesky's work on it. */
data class VideoProgress(val stage: Stage, private val raw: Double) {
    enum class Stage { UPLOADING, PROCESSING }

    /** How far through that stage, from nought to one. */
    val fraction: Double = raw.coerceIn(0.0, 1.0)
}

/** Bluesky's work on a video sent to it (`app.bsky.video.defs#jobStatus`): how far along, and the stored video once it's done. */
data class VideoJob(
    val jobId: String,
    val state: String?,
    /** Out of a hundred. */
    val progress: Int?,
    val blob: BlobRef?,
    val error: String?,
    val message: String?,
) {
    val failed: Boolean get() = state == "JOB_STATE_FAILED"

    companion object {
        /**
         * The job in what the video service answered: on its own, as an upload's answer has it, or under `jobStatus`, as
         * asking after one does. A video sent before is answered as a refusal, but with the job it already has.
         */
        fun read(data: String): VideoJob? {
            val body = runCatching { ParfaitJson.parseToJsonElement(data) as? JsonObject }.getOrNull() ?: return null
            fun job(it: JsonObject) = VideoJob(
                it.need("jobId"), it.str("state"), it.int("progress"), it.obj("blob")?.let { blob -> runCatching { BlobRef.read(blob) }.getOrNull() },
                it.str("error"), it.str("message"),
            )
            return body.obj("jobStatus")?.let { runCatching { job(it) }.getOrNull() } ?: runCatching { job(body) }.getOrNull()
        }
    }
}

/** Bluesky's video service: it takes the file, converts it for streaming, and stores it in the account's own repository. */
object VideoService {
    const val URL = "https://video.bsky.app"
    const val DID = "did:web:video.bsky.app"

    /** The longest a video's description may be. */
    const val MAX_ALT = 2000

    /** What the file is called on its way: anything, with an ending that says its kind. */
    fun fileName(mime: String, id: String = UUID.randomUUID().toString().lowercase()): String {
        val kind = mime.substringAfterLast('/').ifEmpty { "mp4" }
        return "$id.${if (kind == "quicktime") "mov" else kind}"
    }

    /** What the service says in a refusal, for people. */
    internal fun words(data: String, fallback: String): String {
        val refusal = runCatching { ParfaitJson.parseToJsonElement(data) as? JsonObject }.getOrNull()
        return refusal?.str("message") ?: refusal?.str("error") ?: fallback
    }
}

/** Why a video didn't go up, in words for whoever sent it. */
class VideoError(val reason: String) : Exception(reason)

/** A short-lived pass from the account's own server, for a service to act for it in one thing only: for `minutes`, or as short as servers give. */
suspend fun XrpcClient.serviceAuth(audience: String, method: String, minutes: Int? = 30): String {
    val until = minutes?.let { (Instant.now().epochSecond + it * 60).toInt() }
    return query("com.atproto.server.getServiceAuth", "aud" to audience, "lxm" to method, "exp" to until).need("token")
}

/** A file sent as it's read, a little at a time, saying how much has gone. */
private class Watched(private val file: File, private val type: MediaType, private val progress: (VideoProgress) -> Unit) : RequestBody() {
    override fun contentType() = type
    override fun contentLength() = file.length()

    override fun writeTo(sink: BufferedSink) {
        val total = file.length().coerceAtLeast(1)
        var sent = 0L
        file.source().use { source ->
            while (true) {
                val read = source.read(sink.buffer, 64 * 1024)
                if (read == -1L) break
                sink.flush()
                sent += read
                progress(VideoProgress(VideoProgress.Stage.UPLOADING, sent.toDouble() / total))
            }
        }
    }
}

/**
 * Uploads a video as an account, through Bluesky's video service, and waits while it's converted. Returns the stored
 * video, ready to be embedded in a post as that account; throws Bluesky's reason when it refuses one. Called on the
 * account's own server (`pds`), which vouches for it to the video service.
 */
suspend fun XrpcClient.uploadVideo(
    file: File, mime: String, did: String, pds: String, http: OkHttpClient = Http.client, progress: (VideoProgress) -> Unit,
): BlobRef {
    // Asked first whether it may; if that can't be asked, the upload itself says when a limit's been reached.
    runCatching { serviceAuth(VideoService.DID, "app.bsky.video.getUploadLimits") }.getOrNull()?.let { pass ->
        val limits = runCatching {
            http.send(Request.Builder().url("${VideoService.URL}/xrpc/app.bsky.video.getUploadLimits").header("authorization", "Bearer $pass").build())
        }.getOrNull()?.let { runCatching { ParfaitJson.parseToJsonElement(it.text) as? JsonObject }.getOrNull() }
        if (limits?.bool("canUpload") == false) throw VideoError(limits.str("message") ?: "You can't upload a video right now.")
    }
    // The video service stores the result in the account's own repository, as the account.
    val host = runCatching { pds.toHttpUrl().host }.getOrNull() ?: throw VideoError("Couldn't find your hosting provider's address.")
    val pass = serviceAuth("did:web:$host", "com.atproto.repo.uploadBlob")
    val address = "${VideoService.URL}/xrpc/app.bsky.video.uploadVideo".toHttpUrl().newBuilder()
        .addQueryParameter("did", did).addQueryParameter("name", VideoService.fileName(mime)).build()
    val sent = http.send(
        Request.Builder().url(address).header("authorization", "Bearer $pass").post(Watched(file, mime.toMediaType(), progress)).build()
    )
    var job = VideoJob.read(sent.text) ?: throw VideoError(VideoService.words(sent.text, "Couldn't upload the video. Bluesky's video service returned ${sent.status}."))

    // Converted on Bluesky's side: asked after every second or so until it's done, a few answers lost in a row let pass, as
    // the whole of it would have to be sent again.
    var lost = 0
    while (true) {
        kotlin.coroutines.coroutineContext.ensureActive()
        job.blob?.let { return it }
        if (job.failed) throw VideoError(job.message ?: job.error ?: "Bluesky couldn't process this video.")
        progress(VideoProgress(VideoProgress.Stage.PROCESSING, (job.progress ?: 0) / 100.0))
        delay(1200)
        val asking = "${VideoService.URL}/xrpc/app.bsky.video.getJobStatus".toHttpUrl().newBuilder().addQueryParameter("jobId", job.jobId).build()
        val answer = try {
            http.send(Request.Builder().url(asking).build())
        } catch (unanswered: IOException) {
            if (++lost > MOST_LOST) throw unanswered
            continue
        }
        val now = VideoJob.read(answer.text)
        if (now == null && ++lost > MOST_LOST) throw VideoError(VideoService.words(answer.text, "Couldn't upload the video. Bluesky's video service didn't return its processing status."))
        if (now != null) {
            job = now
            lost = 0
        }
    }
}

/** How many answers in a row about a video being converted can be lost before it's given up on. */
private const val MOST_LOST = 5

/** Whose a video is, by their DID: in its stream's address, as Bluesky's video service gives it. */
val Embed.VideoView.owner: String?
    get() = playlist.toHttpUrlOrNull()?.pathSegments?.firstOrNull { it.startsWith("did:") }

/**
 * Where a post's video is kept as it was posted, the file rather than its stream: on its author's own server, by its cid,
 * whose it is being in its stream's address. As the web downloads it and the iOS app saves it.
 */
suspend fun Embed.VideoView.fileAddress(resolver: IdentityResolver = IdentityResolver()): String {
    val did = owner ?: throw Malformed("playlist")
    val server = resolver.resolve(did).pds.trimEnd('/')
    return "$server/xrpc/com.atproto.sync.getBlob".toHttpUrl().newBuilder()
        .addQueryParameter("did", did).addQueryParameter("cid", cid).build().toString()
}
