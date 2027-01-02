package social.parfait.kit

import java.time.Instant
import java.util.regex.Pattern
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** What Bluesky takes of pictures, as the web app has it. */
object ImageLimits {
    /** The most pictures in a post: up to four as its long-standing picture embed; more as a gallery. */
    const val MAX_COUNT = 10
    const val MAX_PLAIN = 4

    /** Bluesky takes up to 2,000,000 bytes a picture; a little under, to be safe. */
    const val MAX_BYTES = 1_950_000
    const val MAX_SIDE = 4000
    const val MIN_SIDE = 320

    /** The longest a picture's description may be. */
    const val MAX_ALT = 2000
}

/** A file a server holds for an account, as records point to one. */
@Serializable
data class BlobRef(val link: String, val mimeType: String, val size: Int) {
    val json: JsonObject
        get() = json("\$type" to "blob", "ref" to json("\$link" to link), "mimeType" to mimeType, "size" to size)

    companion object {
        fun read(body: JsonObject) = BlobRef(
            body.needObject("ref").need("\$link"), body.need("mimeType"), body.int("size") ?: throw Malformed("size"),
        )
    }
}

/** A picture in a post being sent: the file, once the account's server has it, what it shows in words, and its shape. */
data class PostImage(val blob: BlobRef, val alt: String, val width: Int, val height: Int)

/** A video in a post being sent: the file, once Bluesky has it, what it shows in words, its shape and captions. */
data class PostVideo(
    val blob: BlobRef,
    val alt: String,
    val width: Int,
    val height: Int,
    val captions: List<Caption> = emptyList(),
    /** A GIF, sent as a video: played as one, looping and silent with no controls. */
    val gif: Boolean = false,
) {
    data class Caption(val lang: String, val file: BlobRef)
}

/** A link's card as it's posted: where it leads, what the page calls itself, and its picture, once the server has it. */
data class PostCard(val uri: String, val title: String, val description: String, val thumb: BlobRef?) {
    val json: JsonObject get() = json("uri" to uri, "title" to title, "description" to description, "thumb" to thumb?.json)
}

/** Who may reply to a post, and whether it can be quoted. */
@Serializable
data class PostInteraction(
    /** Who may reply besides its author: nothing for anyone, none for nobody. */
    val allow: List<ReplyRule>?,
    val quotes: Boolean,
) {
    /** Some people who may reply: those mentioned, followed, following, or on one of the author's lists. */
    @Serializable
    sealed interface ReplyRule {
        @Serializable data object Mention : ReplyRule
        @Serializable data object Following : ReplyRule
        @Serializable data object Follower : ReplyRule

        /** The members of a list, by its address. */
        @Serializable data class OnList(val uri: String) : ReplyRule

        /** Its `$type`. */
        val type: String
            get() = when (this) {
                Mention -> Threadgate.MENTION
                Following -> Threadgate.FOLLOWING
                Follower -> Threadgate.FOLLOWER
                is OnList -> Threadgate.LIST
            }

        /** As a threadgate's record has it. */
        val record: JsonObject get() = if (this is OnList) json("\$type" to type, "list" to uri) else json("\$type" to type)

        companion object {
            /** Those that aren't a list's, in the order they're offered. */
            val people: List<ReplyRule> = listOf(Mention, Following, Follower)

            /** The most rules a threadgate holds, lists included. */
            const val MOST = 5

            /** From a threadgate's rule: its `$type`, and a list rule's list. Nothing for a kind that isn't known. */
            fun of(type: String, list: String? = null): ReplyRule? = when (type) {
                Threadgate.MENTION -> Mention
                Threadgate.FOLLOWING -> Following
                Threadgate.FOLLOWER -> Follower
                Threadgate.LIST -> list?.let(::OnList)
                else -> null
            }

            fun read(rules: JsonArray?): List<ReplyRule> =
                rules.lenient { rule -> rule.str("\$type")?.let { of(it, rule.str("list")) } }.filterNotNull()
        }
    }

    /** Whether two choices let the same people reply and quote, in whatever order. */
    fun same(other: PostInteraction): Boolean {
        if (quotes != other.quotes || (allow == null) != (other.allow == null)) return false
        val allow = allow ?: return true
        val theirs = other.allow ?: return true
        return allow.toSet() == theirs.toSet() && allow.size == theirs.size
    }

    /** As its chip says it. */
    val label: String
        get() {
            val allow = allow ?: return "Anyone can reply"
            if (allow.isEmpty()) return "No one can reply"
            if (allow.size > 1) return "Some people can reply"
            return when (allow[0]) {
                ReplyRule.Mention -> "People mentioned can reply"
                ReplyRule.Following -> "Followed people can reply"
                ReplyRule.Follower -> "Followers can reply"
                is ReplyRule.OnList -> "People on a list can reply"
            }
        }

    companion object {
        val ANYONE = PostInteraction(allow = null, quotes = true)
        const val DISABLE_QUOTES = "app.bsky.feed.postgate#disableRule"
    }
}

/** One post as it's sent, its pictures, video and card's picture already with the account's server. */
data class ThreadPart(
    val text: String,
    val quote: RecordRef? = null,
    val images: List<PostImage> = emptyList(),
    val video: PostVideo? = null,
    val card: PostCard? = null,
    /** Who may reply and whether it can be quoted; nothing for anyone and yes. */
    val interaction: PostInteraction? = null,
    val labels: List<String> = emptyList(),
    val langs: List<String> = emptyList(),
)

object Compose {
    /** The most a post holds, in characters as a reader counts them. */
    const val LIMIT = 300

    /** Which app a post says it was posted from, in the field Witchsky and other forks write and show. */
    const val VIA = "parfait android"

    /** A post's words as they'd be sent: nothing but space at either end taken off. */
    fun trimmed(text: String): String = text.trim()

    /** How many characters are left; less than nought when it runs over. */
    fun remaining(text: String): Int = LIMIT - Text.count(posted(trimmed(text)))

    /** What a reply to a post answers: that post, and the one its thread started from (itself, if it started one). */
    fun replyRefs(post: PostView): ReplyRefs {
        val parent = RecordRef(post.uri, post.cid)
        return ReplyRefs(post.record.reply?.root ?: parent, parent)
    }

    /** A post's words as they'll read once sent: its markdown links as their words, escapes left out. What its length is counted on. */
    fun posted(text: String): String = Written.unmarked(text).text

    private val emptyLines = pattern("\\r?\\n(?:[ \\t]*\\r?\\n){2,}")

    /** A post's words tidied as they're sent: trimmed, and two or more empty lines in a row folded into one. */
    fun tidied(text: String): String = emptyLines.matcher(trimmed(text)).replaceAll("\n\n")

    /** The links in some text, as they'll be marked, in order. */
    private fun links(text: String): List<String> {
        val marked = Written.markdownLinks(text).map { it.span to it.uri }
        val bare = Written.links(text).mapNotNull { found ->
            (found.feature as? Facet.Feature.Link)?.let { Span(found.start, found.end) to it.uri }
        }
        val all = marked + bare.filter { item -> marked.none { item.first.start < it.first.end && it.first.start < item.first.end } }
        return all.sortedBy { it.first.start }.map { it.second }
    }

    fun firstLink(text: String): String? = links(text).firstOrNull()

    /** The first link of a kind in some text, wherever it is: what its card is for, or what it quotes a post by. */
    fun firstLink(text: String, kind: LinkKind): String? = links(text).firstOrNull { LinkKind.of(it) == kind }

    /** Where the links written out in some text are. */
    fun linksIn(text: String): List<Span> = Written.links(text).map { Span(it.start, it.end) }

    /**
     * What's left of a link whose last letter one backspace has just taken, the caret at its end till then: to go too, and a
     * space with it from between two words. Nothing if that isn't what changed.
     */
    fun linkErased(was: String, now: String, caret: Int): Span? {
        if (caret !in 1..was.length || now.length != was.length - 1 || now != was.removeRange(caret - 1, caret)) return null
        val link = linksIn(was).firstOrNull { it.end == caret } ?: return null
        val whole = PictureLink.span(was.substring(link.start, link.end), link.start, was)
        return Span(link.start, whole.end - 1)
    }

    /**
     * Some text as it's sent, and its mentions, links and tags as Bluesky stores them, in order and not
     * overlapping: markdown links as their words, linked; and its formatting as facets of parfait's own over the
     * words between their markers. A mention counts only if its handle is someone's.
     * @param formatting Whether its formatting is read, as a post's is; a chat message's isn't.
     */
    suspend fun richText(written: String, formatting: Boolean = true, resolve: suspend (String) -> String?): Pair<String, List<Facet>> {
        val unmarked = Written.unmarked(written, formatting)
        val text = unmarked.text
        val marked = unmarked.links
        val formats = unmarked.formats
        // Code and spoilers are plain words: nothing in them is a link.
        val plain = formats.filter { it.kind == FormatKind.CODE || it.kind == FormatKind.SPOILER } +
            (if (formatting) Written.codeBlocks(text) else emptyList()).map { Written.Formatted(FormatKind.CODE, it.start, it.end, 0) }
        fun inPlainWords(start: Int, end: Int) = plain.any { start < it.end + it.marker && it.start - it.marker < end }
        val found = mutableListOf<Written.Found>()
        for ((handle, span) in Written.mentionCandidates(text)) {
            if (inPlainWords(span.start, span.end)) continue
            resolve(handle.lowercase())?.let { found += Written.Found(span.start, span.end, Facet.Feature.Mention(it)) }
        }
        found += (Written.links(text) + Written.tags(text)).filter { !inPlainWords(it.start, it.end) }
        // A post's times with their zone, too, for parfait to show each reader in theirs (see Times), but not those kept
        // as written.
        if (formatting) {
            found += Times.found(text)
                .filter { it.at !in unmarked.keptTimes && !inPlainWords(it.start, it.end) }
                .map { Written.Found(it.start, it.end, Facet.Feature.Time(it.moment)) }
        }

        val kept = mutableListOf<Written.Found>()
        var end = -1
        val all = marked + found.sortedBy { it.start }.filter { item -> marked.none { item.start < it.end && it.start < item.end } }
        for (item in all.sortedBy { it.start }) {
            if (item.start < end) continue
            end = item.end
            kept += item
        }
        // Formatting holds a link whole, or isn't marked.
        val shown = formats.filter { format ->
            kept.none { it.start < format.end && format.start < it.end && (it.start < format.start || it.end > format.end) }
        }
        return text to Written.facets(text, kept, shown)
    }

    private val markdownLinkInText = pattern("\\[[^\\]\\n]*\\]\\([^)\\s]*\\)")
    private val wordEnd = pattern("\\S(?=\\s|$)")
    private val paragraphEnd = pattern("\\S(?=\\n\\s*\\n)")
    private val sentenceEnd = pattern("[.!?…][\"'’”)]*(?=\\s)")

    /**
     * A post too long for one, as a thread: as few posts as it takes, each as full as it can be while ending
     * somewhere natural. A paragraph's end if one comes past the middle, else a sentence's past a third, else a
     * space, else (one very long word) wherever it has to. Never inside a link written as markdown.
     */
    fun splitIntoPosts(text: String): List<String> {
        val posts = mutableListOf<String>()
        var rest = trimmed(text)
        fun fits(part: String) = remaining(trimmed(part)) >= 0
        while (rest.isNotEmpty() && !fits(rest)) {
            val current = rest
            val links = markdownLinkInText.matches(current).map { it.start() until it.end() }.toList()
            fun free(at: Int) = links.none { at > it.first && at < it.last + 1 }
            // Where it could end, latest first: just after what the pattern found.
            fun ends(pattern: Pattern) =
                pattern.matches(current).map { it.end() }.filter { free(it) && fits(current.substring(0, it)) }.toList().reversed()
            val words = ends(wordEnd)
            val longest = words.firstOrNull() ?: 0
            // A paragraph's end is taken before the blank line: the words, not the gap.
            val paragraph = paragraphEnd.matches(current).map { it.end() }
                .filter { free(it) && fits(current.substring(0, it)) }.toList()
                .lastOrNull { it >= longest / 2 }
            var at = paragraph ?: ends(sentenceEnd).firstOrNull { it >= longest / 3 } ?: words.firstOrNull()
            if (at == null) {
                // One word longer than a post: as many characters as fit.
                val characters = Text.graphemes(current)
                var end = 0
                var taken = 0
                while (taken < characters.size && fits(current.substring(0, end + characters[taken].length))) {
                    end += characters[taken].length
                    taken += 1
                }
                at = if (end > 0) end else characters.first().length
            }
            posts += trimmed(current.substring(0, at))
            rest = trimmed(current.substring(at))
        }
        if (rest.isNotEmpty()) posts += rest
        return posts
    }

    // Helping a post as it's written

    /** How a stretch of a post being written is shown. */
    enum class Mark {
        /** A link, mention or tag as it'll be marked when sent. */
        LINKED,

        /** A marker, or the backslash that keeps one: there, but quiet. */
        FAINT,
        BOLD, ITALIC, STRUCK,

        /** Code, on its own ground. */
        CODE,

        /** A spoiler, on a darker one (written plain: it's shifted as it's posted). */
        SPOILER,

        /** A time with its zone, underlined, dotted, as it'll be shown in each reader's own time. */
        TIME,
    }

    /**
     * A time with its zone in a post being written: where it is, its day too if it's written; where its digits start,
     * for the backslash that keeps it as written to go just before; and whether one's there.
     */
    data class WrittenTime(val start: Int, val end: Int, val at: Int, val kept: Boolean)

    /**
     * The times with their zone in a post as it's written, where they'll be shown in each reader's own time once it's
     * posted, or kept as written: not in code, a link, a mention or a tag. As the web's (its writtenTimes).
     */
    private fun writtenTimes(text: String, found: Written.Read): List<WrittenTime> {
        if (text.none(Char::isDigit)) return emptyList()
        val outside = found.linked + found.blocks + found.formats.filter { it.kind == FormatKind.CODE }.map { Span(it.start, it.end) }
        return Times.found(text)
            .filter { time -> outside.none { time.start < it.end && it.start < time.end } }
            .map { WrittenTime(it.start, it.end, it.at, kept = it.at - 1 in found.escapes) }
    }

    /** The time with its zone the caret's in, if it's in one: for the way to keep it as written, or have it shown in each reader's own time again. */
    fun time(text: String, caret: Int): WrittenTime? {
        if (text.none(Char::isDigit)) return null
        val found = Written.formatting(text, Written.linkedSpans(text))
        return writtenTimes(text, found).firstOrNull { it.start <= caret && caret <= it.end }
    }

    /** What's shown in a post as it's written: its links, mentions and tags (but not in code), and its formatting, its markers faint. */
    fun marks(text: String): List<Pair<Span, Mark>> {
        val found = Written.formatting(text, Written.linkedSpans(text))
        val marks = mutableListOf<Pair<Span, Mark>>()
        fun add(start: Int, end: Int, mark: Mark) {
            if (end > start) marks += Span(start, end) to mark
        }
        for (span in found.linked) add(span.start, span.end, Mark.LINKED)
        for (escape in found.escapes) add(escape, escape + 1, Mark.FAINT)
        for (time in writtenTimes(text, found)) if (!time.kept) add(time.start, time.end, Mark.TIME)
        for (block in found.blocks) {
            add(block.start, block.end, Mark.CODE)
            // Its fences, and the language after the first.
            val open = text.indexOf('\n', block.start).takeIf { it in block.start until block.end }
            if (open != null) add(block.start, open, Mark.FAINT)
            add(block.end - 3, block.end, Mark.FAINT)
        }
        for (format in found.formats) {
            add(format.start - format.marker, format.start, Mark.FAINT)
            add(format.end, format.end + format.marker, Mark.FAINT)
            when (format.kind) {
                FormatKind.BOLD -> add(format.start, format.end, Mark.BOLD)
                FormatKind.ITALIC -> add(format.start, format.end, Mark.ITALIC)
                FormatKind.STRIKETHROUGH -> add(format.start, format.end, Mark.STRUCK)
                FormatKind.CODE -> add(format.start, format.end, Mark.CODE)
                FormatKind.SPOILER -> add(format.start, format.end, Mark.SPOILER)
                // Never written here (see FormatKind).
                FormatKind.UNDERLINE, FormatKind.HIGHLIGHT -> Unit
            }
        }
        return marks
    }

    // Letters of any kind, though a handle has only plain ones: people are looked for by their names as well.
    private val typingMention = pattern("(?:^|[\\s(])@([\\p{L}\\p{M}\\p{N}.-]*)$")

    /** The @handle being typed just before the caret, if any: what mention suggestions look for. */
    fun mentionBeingTyped(text: String, caret: Int): Pair<String, Int>? {
        if (caret < 0 || caret > text.length) return null
        val match = typingMention.find(text.substring(0, caret)) ?: return null
        val query = match.group(1)
        return query to (caret - query.length - 1)
    }

    /** What a formatting button puts around what's selected. */
    enum class FormatButton(val marker: String, internal val kind: FormatKind?) {
        BOLD("**", FormatKind.BOLD), ITALIC("*", FormatKind.ITALIC), STRIKETHROUGH("~~", FormatKind.STRIKETHROUGH),
        CODE("`", FormatKind.CODE), SPOILER("||", FormatKind.SPOILER), LINK("", null),
    }

    /** What to type over and what with, and what to select after. */
    data class Change(val range: Span, val text: String, val select: Span)

    /**
     * Formats what's selected in a post being written: the markers put around the words, or taken off them if
     * they're there already, so the same button turns it on and off. The words themselves stay selected. With
     * nothing selected, a pair of markers with the caret between them, to type into; and pressed again at the end of
     * what's been typed, the caret steps out of them, or back in.
     */
    fun format(text: String, selection: Span, kind: FormatButton): Change {
        if (selection.start == selection.end) stepped(text, selection.start.coerceIn(0, text.length), kind)?.let { return it }
        fun isSpace(at: Int) = text[at].isWhitespace()
        // Spaces picked up at either end stay outside: markers hug their words.
        var from = selection.start.coerceIn(0, text.length)
        var to = selection.end.coerceIn(from, text.length)
        while (from < to && isSpace(from)) from += 1
        while (to > from && isSpace(to - 1)) to -= 1
        val words = text.substring(from, to)
        val length = to - from

        if (kind == FormatButton.LINK) {
            // The words linked, the caret where the address goes; with none, where they go.
            val caret = if (words.isEmpty()) from + 1 else from + length + 3
            return Change(Span(from, to), "[$words]()", Span(caret, caret))
        }
        val marker = kind.marker
        val m = marker.length
        fun slice(start: Int, end: Int) = if (start >= 0 && end <= text.length && end >= start) text.substring(start, end) else ""
        /** How many asterisks there are in a row, back from a place or on from it. */
        fun run(at: Int, back: Boolean): Int {
            var count = 0
            while (true) {
                val index = if (back) at - 1 - count else at + count
                if (index < 0 || index >= text.length || text[index] != '*') return count
                count += 1
            }
        }
        // Already formatted so: the markers come off. For asterisks, by how many there are, so italics inside
        // bold (***both***) is told apart from bold alone.
        val around = if (kind == FormatButton.BOLD || kind == FormatButton.ITALIC) {
            val before = run(from, back = true)
            val after = run(to, back = false)
            if (kind == FormatButton.ITALIC) before % 2 == 1 && after % 2 == 1
            else before >= 2 && after >= 2 && (before != 3 || after == 3)
        } else {
            slice(from - m, from) == marker && slice(to, to + m) == marker
        }
        if (around) return Change(Span(from - m, to + m), words, Span(from - m, from - m + length))
        // Or picked up with them: the same.
        if (length > 2 * m && words.startsWith(marker) && words.endsWith(marker)) {
            return Change(Span(from, to), words.substring(m, length - m), Span(from, from + length - 2 * m))
        }
        return Change(Span(from, to), "$marker$words$marker", Span(from + m, from + m + length))
    }

    /** The caret out of a formatting it's at the end of, or back into one it's just after: null where it's at neither. */
    private fun stepped(text: String, caret: Int, button: FormatButton): Change? {
        val kind = button.kind ?: return null
        fun formats(text: String) = Written.formatting(text, Written.linkedSpans(text)).formats
        // Spaces typed at the end go outside: the markers hug their words, and aren't read as any until they do.
        val end = text.substring(0, caret).trimEnd().length
        val spaces = text.substring(end, caret)
        val hugged = text.removeRange(end, caret)
        val typed = formats(hugged)
        var out = end
        while (true) {
            // Past the markers of any inside it first.
            val closing = typed.firstOrNull { it.end == out } ?: break
            out += closing.marker
            if (closing.kind != kind) continue
            val after = Span(out + spaces.length, out + spaces.length)
            if (spaces.isEmpty()) return Change(Span(caret, caret), "", after)
            return Change(Span(end, out + spaces.length), hugged.substring(end, out) + spaces, after)
        }
        val written = if (spaces.isEmpty()) typed else formats(text)
        var back = caret
        while (true) {
            val closed = written.firstOrNull { it.end + it.marker == back } ?: return null
            back = closed.end
            if (closed.kind == kind) return Change(Span(caret, caret), "", Span(back, back))
        }
    }
}

/** What a post being sent carries besides its words: pictures, a post quoted, or both. */
internal sealed interface NewEmbed {
    data class Images(val images: List<PostImage>) : NewEmbed
    data class Video(val video: PostVideo) : NewEmbed
    data class External(val card: PostCard) : NewEmbed
    data class Record(val ref: RecordRef) : NewEmbed
    data class RecordWithMedia(val ref: RecordRef, val media: NewEmbed) : NewEmbed

    val json: JsonObject
        get() = when (this) {
            // Bluesky's long-standing picture embed, which every app shows; more than that, as a gallery.
            is Images -> if (images.size <= ImageLimits.MAX_PLAIN) {
                json("\$type" to "app.bsky.embed.images", "images" to images.map { picture(it) })
            } else {
                json("\$type" to "app.bsky.embed.gallery", "items" to images.map { picture(it, "app.bsky.embed.gallery#image") })
            }
            is Video -> json(
                "\$type" to "app.bsky.embed.video",
                "video" to video.blob.json,
                "aspectRatio" to json("width" to video.width, "height" to video.height),
                "presentation" to "gif".takeIf { video.gif },
                "alt" to video.alt.trim().takeIf { it.isNotEmpty() },
                "captions" to video.captions.takeIf { it.isNotEmpty() }?.map { json("lang" to it.lang, "file" to it.file.json) },
            )
            is External -> json("\$type" to "app.bsky.embed.external", "external" to card.json)
            is Record -> json("\$type" to "app.bsky.embed.record", "record" to ref.json)
            is RecordWithMedia -> json("\$type" to "app.bsky.embed.recordWithMedia", "record" to Record(ref).json, "media" to media.json)
        }

    companion object {
        private fun picture(image: PostImage, type: String? = null) = json(
            "\$type" to type,
            "image" to image.blob.json,
            "alt" to image.alt.trim(),
            "aspectRatio" to json("width" to image.width, "height" to image.height),
        )

        /** What a post carries, if anything: a video, or pictures, or a page's card, beside a quote or not. */
        fun of(images: List<PostImage>, video: PostVideo? = null, card: PostCard? = null, quote: RecordRef?): NewEmbed? {
            val media = video?.let(::Video) ?: if (images.isEmpty()) card?.let(::External) else Images(images)
            return when {
                media == null && quote == null -> null
                quote == null -> media
                media == null -> Record(quote)
                else -> RecordWithMedia(quote, media)
            }
        }
    }
}

/** A post's record, as it's sent: its words with their links, mentions and tags, what it answers, carries and is written in, and its warnings. */
internal suspend fun newPost(
    part: ThreadPart, reply: ReplyRefs?, createdAt: String, resolver: XrpcClient, anyone: XrpcClient = XrpcClient.guest,
): JsonObject {
    val (text, facets) = Compose.richText(Compose.tidied(part.text)) { resolver.mentioned(it, anyone) }
    return newPostRecord(text, facets, reply, NewEmbed.of(part.images, part.video, part.card, part.quote), part.langs, part.labels, createdAt)
}

internal fun newPostRecord(
    text: String,
    facets: List<Facet>,
    reply: ReplyRefs?,
    embed: NewEmbed?,
    langs: List<String>,
    labels: List<String>,
    createdAt: String,
) = json(
    "\$type" to "app.bsky.feed.post",
    "text" to text,
    "facets" to facets.takeIf { it.isNotEmpty() }?.map { it.json },
    "reply" to reply?.json,
    "embed" to embed?.json,
    "langs" to langs.takeIf { it.isNotEmpty() },
    "labels" to labels.takeIf { it.isNotEmpty() }?.let { values ->
        json("\$type" to "com.atproto.label.defs#selfLabels", "values" to values.map { json("val" to it) })
    },
    "createdAt" to createdAt,
    "via" to Compose.VIA,
)

/**
 * Posts words as an account, answering or quoting a post if it does, with pictures already handed to its server if it has
 * any. Under `key`, if it's been chosen: known beforehand, it can be looked for if no answer comes back (see [posted]).
 */
suspend fun XrpcClient.post(
    part: ThreadPart, reply: ReplyRefs? = null, did: String, resolver: XrpcClient = XrpcClient.guest, key: String? = null,
    anyone: XrpcClient = XrpcClient.guest,
): RecordRef {
    val record = newPost(part, reply, Instant.now().atproto, resolver, anyone)
    val interaction = part.interaction
    if (interaction == null || interaction == PostInteraction.ANYONE) {
        return createRecord(did, "app.bsky.feed.post", record, key)
    }
    // With its rules, all in one write, under one key: a post never goes out without the rules asked for it.
    return write(listOf(record to interaction), did, key?.let(::listOf)).first()
}

/**
 * Posts a thread as an account, each post after the first answering the one before, the first answering `reply`
 * if it's given: all in one write, so it goes out whole or not at all. A reply names the post it answers by
 * address and version, and the version is the record's own hash, so each is worked out here before anything is
 * sent (see [RecordCid]), as Bluesky's app and the web do. Under `keys`, one each, if they've been chosen (see
 * [posted]). Where each went, in order.
 */
suspend fun XrpcClient.postThread(
    parts: List<ThreadPart>, reply: ReplyRefs? = null, did: String, resolver: XrpcClient = XrpcClient.guest, keys: List<String>? = null,
): List<RecordRef> {
    val records = mutableListOf<Pair<JsonObject, PostInteraction?>>()
    val refs = mutableListOf<RecordRef>()
    var root = reply?.root
    val start = Instant.now()
    for ((index, part) in parts.withIndex()) {
        val answering = if (index == 0) reply else root?.let { ReplyRefs(it, refs[index - 1]) }
        // A millisecond apart, so they read in the order written wherever they're sorted.
        val record = newPost(part, answering, start.plusMillis(index.toLong()).atproto, resolver)
        records += record to part.interaction
        // Its address and version as they'll be: the next post answers it by them.
        val ref = RecordRef("at://$did/app.bsky.feed.post/${keys?.get(index) ?: RecordKey.new()}", RecordCid.of(record))
        refs += ref
        root = root ?: ref
    }
    return write(records, did, refs.map { it.uri.split("/").last() })
}

/**
 * Posts sent under keys chosen beforehand, if they were made after all though no answer came back: where each went, in
 * order. Null if they weren't: a thread goes out in one write, all of it or none.
 */
suspend fun XrpcClient.posted(keys: List<String>, did: String): List<RecordRef>? = keys.map { key ->
    val found = try {
        ownRecord("app.bsky.feed.post", key, did)
    } catch (error: XrpcError) {
        // Said another way by some servers.
        if (error.isGone) null else throw error
    }
    RecordRef("at://$did/app.bsky.feed.post/$key", found?.cid ?: return null)
}

/**
 * Posts one post, or a thread, under keys chosen beforehand, so it goes out once: when no answer comes back it may have gone
 * all the same, so it's looked for under them, then and before it's sent `again`. Where each went, in order.
 */
suspend fun XrpcClient.postOnce(
    parts: List<ThreadPart>, reply: ReplyRefs?, did: String, keys: List<String>, again: Boolean, resolver: XrpcClient = XrpcClient.guest,
): List<RecordRef> {
    // Not found out, it's sent all the same: under the same keys, it can't be made twice.
    if (again) quietly { posted(keys, did) }?.let { return it }
    return try {
        if (parts.size == 1) listOf(post(parts[0], reply, did, resolver, keys[0])) else postThread(parts, reply, did, resolver, keys)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        // Refused outright: it didn't go. Unless that's for being there already.
        if (!again && failure is XrpcError && failure.status in 400..499) throw failure
        quietly { posted(keys, did) } ?: throw failure
    }
}

/** Posts, each with its rules for who may reply and quote, in one write: each under a key of its own, its rules under the same. */
private suspend fun XrpcClient.write(records: List<Pair<JsonObject, PostInteraction?>>, did: String, keys: List<String>? = null): List<RecordRef> {
    val writes = mutableListOf<JsonObject>()
    val uris = mutableListOf<String>()
    fun create(collection: String, rkey: String, value: JsonObject) =
        json("\$type" to "com.atproto.repo.applyWrites#create", "collection" to collection, "rkey" to rkey, "value" to value)
    for ((index, pair) in records.withIndex()) {
        val (record, interaction) = pair
        val rkey = keys?.get(index) ?: RecordKey.new()
        val uri = "at://$did/app.bsky.feed.post/$rkey"
        uris += uri
        writes += create("app.bsky.feed.post", rkey, record)
        val createdAt = record.str("createdAt")
        interaction?.allow?.let { allow ->
            writes += create(
                "app.bsky.feed.threadgate", rkey,
                json("\$type" to "app.bsky.feed.threadgate", "post" to uri, "allow" to allow.map { it.record }, "createdAt" to createdAt),
            )
        }
        if (interaction?.quotes == false) {
            writes += create(
                "app.bsky.feed.postgate", rkey,
                json(
                    "\$type" to "app.bsky.feed.postgate", "post" to uri,
                    "embeddingRules" to listOf(json("\$type" to PostInteraction.DISABLE_QUOTES)), "createdAt" to createdAt,
                ),
            )
        }
    }
    val done = procedure("com.atproto.repo.applyWrites", json("repo" to did, "writes" to writes))
    // As Bluesky made them, by address: the versions it says, which are those worked out.
    val made = done.arr("results").lenient { (it.str("uri") ?: "") to (it.str("cid") ?: "") }.toMap()
    return uris.map { uri ->
        RecordRef(uri, made[uri]?.takeIf { it.isNotEmpty() } ?: throw XrpcError(200, null, "Your hosting provider returned an incomplete response. The post might have gone through; check your profile before posting again."))
    }
}

/** What a link adds to a post: a page's its card, a Bluesky post's that post, quoted. A post has one of each, side by side. */
enum class LinkKind {
    PAGE, POST;

    companion object {
        fun of(uri: String): LinkKind = if (LinkCard.postLink(uri) == null) PAGE else POST
    }
}

/** A page's card, as Bluesky's own card service reads it. */
@Serializable
data class LinkCard(val uri: String, val title: String, val description: String, val image: String? = null) {
    companion object {
        /** A page that says nothing of itself, or can't be read: only its address. */
        fun address(uri: String) = LinkCard(uri, uri.toHttpUrlOrNull()?.host?.removePrefix("www.") ?: uri, "")

        /**
         * A link to a Bluesky post, on bsky.app, another client or parfait: its author and the post's key. A link
         * like that quotes the post, as Bluesky's composer has it, rather than getting a card. Only where it would open
         * here as one: another site's /name/post/id is a page of its own.
         */
        fun postLink(uri: String): Pair<String, String>? {
            if (uri.toHttpUrlOrNull() == null) return null
            return when (val target = Links.target(uri)) {
                is Links.Target.Thread -> target.actor to target.rkey
                is Links.Target.EditHistory -> target.actor to target.rkey
                else -> null
            }
        }

        /** Reads a page's card. Nothing if the page can't be read. */
        suspend fun fetch(uri: String, http: OkHttpClient = Http.client): LinkCard? {
            if (uri.toHttpUrlOrNull() == null) return null
            val service = "https://cardyb.bsky.app/v1/extract".toHttpUrlOrNull()!!.newBuilder().addQueryParameter("url", uri).build()
            val answer = quietly { http.send(Request.Builder().url(service).build()) } ?: return null
            if (answer.status != 200) return null
            val page = runCatching { ParfaitJson.parseToJsonElement(answer.text) as? JsonObject }.getOrNull() ?: return null
            val title = page.str("title") ?: ""
            if (page.str("error") != null && title.isEmpty()) return null
            return LinkCard(
                uri = uri,
                title = title.ifEmpty { address(uri).title },
                description = page.str("description") ?: "",
                image = page.str("image")?.takeIf { it.isNotEmpty() },
            )
        }

        /** A card's picture, to be sent with it; nothing if it can't be read. */
        suspend fun picture(address: String, http: OkHttpClient = Http.client): ByteArray? {
            val link = address.toHttpUrlOrNull() ?: return null
            return quietly { http.send(Request.Builder().url(link).build()) }?.takeIf { it.status == 200 }?.body?.takeIf { it.isNotEmpty() }
        }
    }
}

/** Hands a file to the account's own server, to be pointed to from a record written next. */
suspend fun XrpcClient.uploadBlob(data: ByteArray, mime: String): BlobRef =
    BlobRef.read(upload("com.atproto.repo.uploadBlob", data, mime).needObject("blob"))
