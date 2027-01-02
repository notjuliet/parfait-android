package social.parfait.kit

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * A post's first picture, or its video's or GIF's still: how its media is shown small, as a tile of a wall of
 * pictures.
 */
data class MediaTile(
    val post: PostView,
    val thumb: String,
    val alt: String,
    val kind: Kind,
    /** Its width over its height, when the post says: its shape, before it loads. */
    val ratio: Double?,
) {
    enum class Kind {
        IMAGE,

        /** The first of several pictures. */
        IMAGES,
        VIDEO,
        GIF,
    }

    val id: String get() = post.uri

    /** One thing it opens: a picture, or a video. */
    sealed interface Shows {
        /** Which of its post's this is, and how many it has. */
        val index: Int
        val count: Int

        data class Picture(val images: List<Embed.Image>, override val index: Int) : Shows {
            override val count: Int get() = images.size
            val image: Embed.Image get() = images[index]
        }

        data class Video(val video: Embed.VideoView) : Shows {
            override val index: Int get() = 0
            override val count: Int get() = 1
        }
    }

    /** What it opens, in order: all of its post's pictures, or its video; nothing for a GIF, which opens its post. */
    val shows: List<Shows>
        get() {
            val media = post.embed?.media
            return when {
                media is Embed.Images -> media.images.indices.map { Shows.Picture(media.images, it) }
                media is Embed.Video && kind == Kind.VIDEO -> listOf(Shows.Video(media.video))
                else -> emptyList()
            }
        }

    /**
     * Its height for a width of one: the picture's own shape, but no taller than twice its width and no shorter
     * than half; what's past that is cropped. Square, when the post doesn't say.
     */
    val height: Double get() = minOf(2.0, maxOf(0.5, ratio?.let { 1 / it } ?: 1.0))

    companion object {
        /** A post's tile, if it has pictures, a video or a GIF. Other link previews don't count. */
        fun of(post: PostView): MediaTile? = when (val media = post.embed?.media) {
            is Embed.Images -> media.images.firstOrNull()?.let { first ->
                MediaTile(post, first.thumb, first.alt, if (media.images.size > 1) Kind.IMAGES else Kind.IMAGE, first.aspectRatio?.ratio)
            }
            is Embed.Video -> media.video.thumbnail?.let { still ->
                MediaTile(post, still, media.video.alt ?: "", if (media.video.gif != null) Kind.GIF else Kind.VIDEO, media.video.aspectRatio?.ratio)
            }
            is Embed.Link -> {
                val external = media.external
                val still = external.thumb
                val size = gifSize(external.uri)
                if (still == null || size == null) null else {
                    // As Bluesky's GIF picker writes one: its description, less the word before it.
                    val described = external.description.removePrefix("Alt: ")
                    MediaTile(post, still, described.ifEmpty { external.title }, Kind.GIF, size)
                }
            }
            else -> null
        }

        /** The shape of a GIF as Bluesky's GIF picker shares one, if a link is one: a .gif at Klipy or Tenor, its size in the address. */
        internal fun gifSize(uri: String): Double? {
            val url = uri.toHttpUrlOrNull() ?: return null
            if (url.host !in setOf("static.klipy.com", "media.tenor.com") || !url.encodedPath.endsWith(".gif")) return null
            val width = url.queryParameter("ww")?.toDoubleOrNull() ?: return null
            val height = url.queryParameter("hh")?.toDoubleOrNull() ?: return null
            return if (width > 0 && height > 0) width / height else null
        }
    }
}

/**
 * How several pictures are laid out as a strip that unrolls sideways: each at its own shape, all the same height,
 * the next one peeking in at the edge. When they all fit side by side, there's nothing to scroll; when they nearly
 * fit, the strip is made a little shorter so they do.
 */
data class StripLayout(val height: Double, val widths: List<Double>, val scrolls: Boolean) {
    companion object {
        /** The gap between pictures. */
        const val GAP = 4.0

        /** The widest a picture is, as a share of the strip: never so wide the next can't peek in. */
        private const val WIDEST = 0.85

        /** How much wider than the strip its pictures can be and still be fitted in, a little shorter. */
        private const val NEARLY_FITS = 1.15

        /** The strip's own height in a room that wide, before any fitting. */
        fun fullHeight(room: Double): Double = minOf(360.0, 0.7 * room)

        /** @param shapes Each picture's width over its height. @param room How wide the strip is. */
        fun of(shapes: List<Double>, room: Double): StripLayout {
            val full = fullHeight(room)
            val widestShape = shapes.maxOrNull() ?: 1.0
            // A wide picture would lose its top and bottom at full height: the strip is made shorter so it shows
            // whole, though never below 60%, for a panorama.
            var height = maxOf(minOf(full, WIDEST * room / widestShape), 0.6 * full)
            val gaps = GAP * maxOf(0, shapes.size - 1)
            val natural = shapes.map { height * it }
            val total = natural.sum() + gaps
            // Any picture still held narrower than its shape can't shrink evenly.
            val held = natural.any { it > WIDEST * room + 1 }
            val scrolls = when {
                total <= room + 1 && !held -> false
                total <= room * NEARLY_FITS && !held -> {
                    height *= (room - gaps) / (total - gaps)
                    false
                }
                else -> true
            }
            return StripLayout(height, shapes.map { minOf(height * it, WIDEST * room) }, scrolls)
        }
    }
}

/**
 * A GIF, as Bluesky's GIF picker shares it: a link to Klipy (or, in older posts, Tenor) with the size in the address
 * and, for Klipy, the name of a lighter video version of the same loop.
 */
data class Gif(
    val width: Double,
    val height: Double,
    /** The loop as a video, where there's one: lighter, and what plays. */
    val video: String?,
    /** The GIF itself. */
    val image: String,
    val poster: String?,
    val alt: String,
) {
    val ratio: Double get() = width / height
}

private val altPrefix = Regex("(?is)alt: (.*)")
private val name = Regex("[\\w-]+")

/** The GIF this video is, if it was sent as one: played as the GIFs Bluesky's picker shares are, its still until it plays. */
val Embed.VideoView.gif: Gif?
    get() {
        if (presentation != "gif") return null
        val still = thumbnail ?: return null
        val size = aspectRatio?.takeIf { it.ratio != null }
        return Gif(size?.width ?: 1.0, size?.height ?: 1.0, playlist, still, still, alt ?: "")
    }

/** The GIF a link is, if it's one as Bluesky's app shares them. */
val Embed.External.gif: Gif?
    get() {
        val url = uri.toHttpUrlOrNull() ?: return null
        if (!url.encodedPath.endsWith(".gif")) return null
        val width = url.queryParameter("ww")?.toDoubleOrNull() ?: return null
        val height = url.queryParameter("hh")?.toDoubleOrNull() ?: return null
        if (width <= 0 || height <= 0) return null
        // Written for it ("Alt: "), or the GIF service's own ("ALT: "), as Bluesky's app marks them.
        val alt = altPrefix.matchEntire(description)?.groupValues?.get(1) ?: title
        return when (url.host) {
            "static.klipy.com" -> {
                // The same folder holds the video version, named in the address.
                val video = url.queryParameter("mp4")?.takeIf { name.matches(it) }?.let { mp4 ->
                    url.newBuilder().query(null).removePathSegment(url.pathSize - 1).addPathSegment("$mp4.mp4").build().toString()
                }
                Gif(width, height, video, uri, thumb, alt)
            }
            "media.tenor.com" -> Gif(width, height, null, uri, thumb, alt)
            else -> null
        }
    }
