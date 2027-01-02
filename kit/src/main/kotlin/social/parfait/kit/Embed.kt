package social.parfait.kit

import java.net.URI
import java.time.Instant
import kotlinx.serialization.json.JsonObject

/** What's attached to a post, as the AppView hands it over (the `#view` of each embed). */
sealed interface Embed {
    data class Images(val images: List<Image>) : Embed
    data class Link(val external: External) : Embed
    data class Video(val video: VideoView) : Embed
    data class Record(val record: Quote) : Embed
    data class RecordWithMedia(val record: Quote, val withMedia: Embed) : Embed

    /** A kind this app doesn't know yet, by its name. */
    data class Unknown(val type: String) : Embed

    /** How wide something is to how tall, when its author's app said. */
    data class AspectRatio(val width: Double, val height: Double) {
        /** Width over height, or nothing for one that can't be (a side of nought). */
        val ratio: Double? get() = if (width > 0 && height > 0) width / height else null

        companion object {
            fun read(body: JsonObject) = AspectRatio(body.double("width") ?: throw Malformed("width"), body.double("height") ?: throw Malformed("height"))
        }
    }

    data class Image(val thumb: String, val fullsize: String, val alt: String, val aspectRatio: AspectRatio? = null) {
        companion object {
            fun read(body: JsonObject) = Image(
                body.need("thumb"), body.need("fullsize"), body.need("alt"), body.obj("aspectRatio")?.let { runCatching { AspectRatio.read(it) }.getOrNull() },
            )
        }
    }

    /** A link shown as a card. */
    data class External(val uri: String, val title: String, val description: String, val thumb: String?) {
        /** The site it's on, as the card names it. */
        val host: String? get() = runCatching { URI(uri).host }.getOrNull()?.removePrefix("www.")

        companion object {
            fun read(body: JsonObject) = External(body.need("uri"), body.need("title"), body.need("description"), body.str("thumb")?.takeIf(::isAddress))
        }
    }

    data class VideoView(
        val cid: String,
        val playlist: String,
        val thumbnail: String?,
        val alt: String?,
        val aspectRatio: AspectRatio?,
        /** How it's meant to play: "gif" for a GIF sent as a video, looping and silent with no controls; otherwise as a video. */
        val presentation: String? = null,
    ) {
        companion object {
            fun read(body: JsonObject) = VideoView(
                body.need("cid"), body.need("playlist"), body.str("thumbnail"), body.str("alt"),
                body.obj("aspectRatio")?.let { runCatching { AspectRatio.read(it) }.getOrNull() },
                body.str("presentation"),
            )
        }
    }

    /** What a post quotes: another post, or what stands in its place. */
    sealed interface Quote {
        data class Post(val post: QuotedPost) : Quote

        /** Deleted, or taken off by its author: why, in a word. */
        data class Unavailable(val why: String) : Quote

        /** Its author and the account looking have a block between them: who, and which way. */
        data class Blocked(val did: String, val viewer: ProfileBasic.Viewer?) : Quote
        data class Feed(val feed: FeedInfo) : Quote
        data class List(val list: ListInfo) : Quote
        data class StarterPack(val pack: StarterPackInfo) : Quote

        /** Something else quoted, by its kind. */
        data class Other(val type: String) : Quote
    }

    data class QuotedPost(
        val uri: String,
        val author: ProfileBasic,
        val record: PostRecord,
        val embeds: kotlin.collections.List<Embed>,
        val indexedAt: Instant?,
        val labels: kotlin.collections.List<Label>,
        /** The version shown: what a post quoting it points to may be an older one. */
        val cid: String? = null,
        /** When the version shown was made by an edit: none for a post never edited. */
        val editedAt: Instant? = null,
    )

    /** What it quotes, if it quotes anything, with or without media beside it. */
    val quote: Quote?
        get() = when (this) {
            is Record -> record
            is RecordWithMedia -> record
            else -> null
        }

    /**
     * What of it there is to see, as on the web and the iOS app: nothing of a list of pictures with none in it, as some posts
     * come with, and the quote alone beside one. Kept, the room for a strip of them was left empty.
     */
    val seen: Embed?
        get() = when {
            this is Images && images.isEmpty() -> null
            this is RecordWithMedia && withMedia.seen == null -> Record(record)
            else -> this
        }

    /** Its pictures, video or link, apart from anything it quotes. */
    val media: Embed?
        get() = when (this) {
            is Images, is Link, is Video -> this
            is RecordWithMedia -> withMedia
            else -> null
        }

    companion object {
        fun read(body: JsonObject): Embed = when (val type = body.lexiconType) {
            "app.bsky.embed.images#view" -> Images(body.arr("images")?.lenient(Image::read) ?: throw Malformed("images"))
            // More pictures than four: the same pictures, as far as showing them goes.
            "app.bsky.embed.gallery#view" -> Images(
                (body.arr("items") ?: throw Malformed("items")).lenient {
                    Image(it.need("thumbnail"), it.need("fullsize"), it.need("alt"), it.obj("aspectRatio")?.let(AspectRatio::read))
                }
            )
            "app.bsky.embed.external#view" -> Link(External.read(body.needObject("external")))
            "app.bsky.embed.video#view" -> Video(VideoView.read(body))
            "app.bsky.embed.record#view" -> Record(quote(body.needObject("record")))
            // The quote sits one level further in: a record#view, holding the record.
            "app.bsky.embed.recordWithMedia#view" -> RecordWithMedia(
                quote(body.needObject("record").needObject("record")), read(body.needObject("media")),
            )
            else -> Unknown(type ?: "")
        }

        private fun quote(body: JsonObject): Quote = when (val type = body.lexiconType) {
            "app.bsky.embed.record#viewRecord" -> Quote.Post(
                QuotedPost(
                    uri = body.need("uri"),
                    author = ProfileBasic.read(body.needObject("author")),
                    record = body.obj("value")?.let { runCatching { PostRecord.read(it) }.getOrNull() } ?: PostRecord.EMPTY,
                    embeds = body.arr("embeds").lenient(::read).mapNotNull { it.seen },
                    indexedAt = body.date("indexedAt"),
                    labels = body.arr("labels").lenient(Label::read),
                    cid = body.str("cid"),
                    editedAt = body.date("editedAt"),
                )
            )
            "app.bsky.embed.record#viewNotFound" -> Quote.Unavailable("deleted")
            "app.bsky.embed.record#viewBlocked" -> {
                val author = body.obj("author")
                Quote.Blocked(author?.str("did") ?: "", author?.obj("viewer")?.let { runCatching { ProfileBasic.Viewer.read(it) }.getOrNull() })
            }
            "app.bsky.embed.record#viewDetached" -> Quote.Unavailable("removed")
            "app.bsky.feed.defs#generatorView" -> runCatching { Quote.Feed(FeedInfo.read(body)) }.getOrElse { Quote.Other("feed") }
            "app.bsky.graph.defs#listView" -> runCatching { Quote.List(ListInfo.read(body)) }.getOrElse { Quote.Other("list") }
            "app.bsky.graph.defs#starterPackViewBasic", "app.bsky.graph.defs#starterPackView" ->
                runCatching { Quote.StarterPack(StarterPackInfo.read(body)) }.getOrElse { Quote.Other("starter pack") }
            else -> Quote.Other(type ?: "")
        }
    }
}
