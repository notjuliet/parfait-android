package social.parfait.kit

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * A link to a picture pasted by itself, for the picture to take its place: some apps copy only a picture's address. The
 * web app's own (its lib/picture-links.ts), rule for rule.
 */
object PictureLink {
    private val endings = setOf("jpg", "jpeg", "png", "webp", "gif")

    /**
     * What was pasted, less its trackers, if it's a picture's address and nothing else. Told by its ending, which a page
     * about a picture can have too: whether it's one is seen once it's here.
     */
    fun of(pasted: String): String? {
        val link = pasted.trim()
        if (link.any(Char::isWhitespace)) return null
        val name = link.toHttpUrlOrNull()?.pathSegments?.last() ?: return null
        return if (name.substringAfterLast('.', "").lowercase() in endings) Trackers.untrackedUrl(link) else null
    }

    /**
     * Whether what's between two places in some words stands by itself: a space or nothing on each side, or another
     * picture's link, pasted one after the other. Not so in a markdown link, begun or whole, nor a longer address.
     */
    private fun standsAlone(text: String, start: Int, end: Int): Boolean =
        listOf(text.substring(0, start).takeLastWhile { !it.isWhitespace() }, text.substring(end).takeWhile { !it.isWhitespace() })
            .all { touching -> touching.isEmpty() || of(touching) != null }

    /** Where a link stands by itself in some words, the last time if it's there twice. */
    fun find(link: String, text: String): Int? = generateSequence(text.lastIndexOf(link)) { if (it == 0) null else text.lastIndexOf(link, it - 1) }
        .takeWhile { it >= 0 }
        .firstOrNull { at -> standsAlone(text, at, at + link.length) }

    /** Whether a place in some words has others on both sides of it on its line: a link put there is meant as a link. */
    fun isAmidWords(place: Span, text: String): Boolean =
        text.substring(0, place.start).substringAfterLast('\n').isNotBlank() && text.substring(place.end).substringBefore('\n').isNotBlank()

    /** What to take out with it: from between two words, or from before one, a space too. */
    fun span(link: String, at: Int, text: String): Span {
        val end = at + link.length
        return Span(at, if (text.getOrNull(at - 1)?.isWhitespace() != false && text.getOrNull(end) == ' ') end + 1 else end)
    }

    /** Put back where it was in the words as they are now, apart from those either side: what to put in, and where. */
    fun back(link: String, at: Int, text: String): Pair<Int, String> {
        val place = at.coerceIn(0, text.length)
        val before = if (text.getOrNull(place - 1)?.isWhitespace() == false) " " else ""
        val after = if (text.getOrNull(place)?.isWhitespace() == false) " " else ""
        return place to before + link + after
    }

    /**
     * The picture a link points at, had through Bluesky's link-preview service, as a card's is. Nothing if it can't be had,
     * or it's a page after all, as Wikipedia's "File:Cat.jpg" is.
     */
    suspend fun fetch(link: String, http: OkHttpClient = Http.client): ByteArray? {
        val service = "https://cardyb.bsky.app/v1/image".toHttpUrl().newBuilder().addQueryParameter("url", link).build()
        val answer = quietly { http.send(Request.Builder().url(service).build()) } ?: return null
        return answer.body.takeIf { answer.status == 200 && it.isNotEmpty() && answer.header("Content-Type")?.startsWith("image/") == true }
    }

    fun isGif(bytes: ByteArray): Boolean = bytes.size > 4 && bytes.decodeToString(0, 4) == "GIF8"
}
