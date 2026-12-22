package social.parfait.kit

import java.util.regex.Pattern
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** A stretch of text, by UTF-16 places, as a text field counts them: from `start`, up to but not including `end`. */
data class Span(val start: Int, val end: Int) {
    val length: Int get() = end - start
}

/**
 * A post's words as they're written, read into what's sent: its links, mentions and tags found, its markdown
 * links turned to their words, its formatting marked, its spoilers shifted. A port of the web app's own (its
 * lib/compose.ts and lib/formatting.ts), by way of the iOS app's, rule for rule, so a post written here goes
 * out as the same post written there.
 *
 * Places are counted in UTF-16 units throughout, as the web's are, and turned to the bytes facets are counted
 * in only at the end.
 */
internal object Written {
    /** Something found in the text that leads somewhere: a link, a mention, a tag. */
    data class Found(val start: Int, val end: Int, val feature: Facet.Feature)

    /** Words formatted: where they are, between their markers, and how long a marker is. */
    data class Formatted(val kind: FormatKind, val start: Int, val end: Int, val marker: Int)

    data class MarkdownLink(val span: Span, val words: String, val uri: String)

    // Finding

    /** Punctuation that ends a sentence rather than a link, a mention or a tag; and formatting's markers closing around one. */
    private val trailing = pattern("[.,;:!?'\"’”)\\]*~|`]+$")

    private fun withoutTrailing(words: String, keepingBracket: Boolean = false): String {
        val tail = trailing.find(words) ?: return words
        val kept = words.substring(0, tail.start())
        // A closing bracket is the link's own when it opened one: a Wikipedia address, say.
        if (keepingBracket && tail.group().startsWith(")") && "(" in words) return "$kept)"
        return kept
    }

    /** Endings that are files more often than websites: "node.js" and "index.html" aren't links. */
    private val notDomains = setOf(
        "js", "ts", "jsx", "tsx", "md", "py", "rs", "go", "rb", "sh", "txt", "json", "html", "htm", "css", "png",
        "jpg", "jpeg", "gif", "webp", "svg", "exe", "zip", "pdf", "mp4", "mov",
    )

    private val linkPattern = pattern(
        "((?:^|[\\s(])[*_~|`]*)((https?://[^\\s]+)|((?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,}(?:/[^\\s]*)?))",
        Pattern.CASE_INSENSITIVE or Pattern.MULTILINE,
    )
    private val fullScheme = pattern("^https?://", Pattern.CASE_INSENSITIVE)

    /** Links, full or bare (bsky.app/profile/…), as Bluesky's own composer finds them. */
    fun links(text: String): List<Found> = linkPattern.matches(text).mapNotNull { match ->
        val link = withoutTrailing(match.group(2), keepingBracket = true)
        if (link.isEmpty()) return@mapNotNull null
        val start = match.start() + match.group(1).length
        val bare = fullScheme.find(link) == null
        val host = link.split("/").first()
        val ending = host.split(".").last().lowercase()
        if (bare && (ending !in Tlds.all || ending in notDomains)) return@mapNotNull null
        val uri = if (bare) "https://$link" else link
        if (uri.toHttpUrlOrNull() == null) return@mapNotNull null
        Found(start, start + link.length, Facet.Feature.Link(uri))
    }.toList()

    private val tagPattern = pattern("((?:^|\\s)[*_~|`]*)[#＃]([^\\s#＃]+)")

    /**
     * Hashtags: # and a word with at least one letter in it, up to 64 characters. After a space, or formatting's
     * markers after one (`**#art**`), as links and mentions are too.
     */
    fun tags(text: String): List<Found> = tagPattern.matches(text).mapNotNull { match ->
        val tag = withoutTrailing(match.group(2))
        if (tag.isEmpty() || tag.codePoints().noneMatch(Text::isLetter) || tag.length > 64) return@mapNotNull null
        val start = match.start() + match.group(1).length
        Found(start, start + 1 + tag.length, Facet.Feature.Tag(tag))
    }.toList()

    private val mentionPattern = pattern("((?:^|[\\s(])[*_~|`]*)@([a-z0-9][a-z0-9.-]*\\.[a-z0-9-]+)", Pattern.CASE_INSENSITIVE)
    private val mentionTail = pattern("[.-]+$")

    /** What might be mentions: @ and a handle's shape, before anyone's looked up. */
    fun mentionCandidates(text: String): List<Pair<String, Span>> = mentionPattern.matches(text).map { match ->
        val handle = mentionTail.matcher(match.group(2)).replaceAll("")
        val start = match.start() + match.group(1).length
        handle to Span(start, start + 1 + handle.length)
    }.toList()

    private val markdownLinkPattern = pattern("\\[([^\\[\\]\\n]+)\\]\\(([^\\s()]+(?:\\([^\\s()]*\\)[^\\s()]*)*)\\)")
    private val topLevel = pattern("\\.[a-z]{2,}$", Pattern.CASE_INSENSITIVE)

    /**
     * Markdown's links, [words](address): the words shown, the address they lead to. An address without its
     * https:// is taken as a website's, as a bare one in the text is.
     */
    fun markdownLinks(text: String): List<MarkdownLink> = markdownLinkPattern.matches(text).mapNotNull { match ->
        val words = match.group(1)
        val address = match.group(2)
        val full = fullScheme.find(address) != null
        val uri = if (full) address else "https://$address"
        val host = uri.toHttpUrlOrNull()?.host ?: return@mapNotNull null
        if (!full && topLevel.find(host) == null) return@mapNotNull null
        if (words.isBlank()) return@mapNotNull null
        MarkdownLink(Span(match.start(), match.end()), words, uri)
    }.toList()

    private val blockPattern = pattern("(?<=^|\\n)```([^\\s`]*)[^\\S\\n]*\\n([\\s\\S]*?)\\n```[^\\S\\n]*(?=\\n|$)")

    /** Code blocks, fences and all: kept as they're typed, whatever is in them. */
    fun codeBlocks(text: String): List<Span> {
        if ("```" !in text) return emptyList()
        return blockPattern.matches(text).map { Span(it.start(), it.end()) }.toList()
    }

    /** Spans in order, none overlapping: those given first keep their place over later ones. */
    private fun <T> settle(first: List<T>, rest: List<T>, span: (T) -> Span): List<T> {
        val kept = first.toMutableList()
        for (item in rest.sortedBy { span(it).start }) {
            val at = span(item)
            if (kept.any { at.start < span(it).end && span(it).start < at.end }) continue
            kept += item
        }
        return kept.sortedBy { span(it).start }
    }

    /**
     * What will be links in some text as it's written, by where they are: links and tags as they'll be marked
     * when sent, mentions by their shape. In order, none overlapping.
     */
    fun linkedSpans(text: String): List<Span> {
        val marked = markdownLinks(text).map { it.span }
        val found = mentionCandidates(text).map { it.second } +
            links(text).map { Span(it.start, it.end) } +
            tags(text).map { Span(it.start, it.end) }
        val spans = mutableListOf<Span>()
        var end = -1
        for (item in settle(marked, found) { it }) {
            if (item.start < end) continue
            end = item.end
            spans += item
        }
        return spans
    }

    // Formatting

    /** Stands in for what can't be a marker (code, an escaped one) while markers are looked for. */
    private const val HIDDEN = ''

    /** What a backslash keeps as it's written. */
    private val escapable = "*_~`|\\".toSet()

    private class Pass(val kind: FormatKind, val marker: String, val pattern: Pattern)

    /** The double and single markers, in the order they're looked for: the longer ones first. */
    private val passes: List<Pass> = listOf(
        FormatKind.SPOILER to "||", FormatKind.BOLD to "**", FormatKind.STRIKETHROUGH to "~~",
        FormatKind.ITALIC to "*", FormatKind.ITALIC to "_",
    ).map { (kind, marker) ->
        fun escape(text: String) = text.replace("*", "\\*").replace("|", "\\|")
        val one = escape(marker.first().toString())
        // A marker around words: not straight after or before a letter, a digit or another of the same, and its
        // words neither starting nor ending with a space (nor, for a single marker, with itself); but for a
        // spoiler's, which only need something in them. The words' optional tail is lazy (`??`): greedy, it would rather
        // stretch one word than close at the marker right after it, so `**a** **b**` read as one `a** **b`.
        val words = when {
            marker == "||" -> "[^\\n]*?\\S[^\\n]*?"
            marker.length == 1 -> "[^\\s$one](?:[^\\n]*?[^\\s$one])??"
            else -> "\\S(?:[^\\n]*?\\S)??"
        }
        val source = "(?<![\\p{L}\\p{N}$one])${escape(marker)}($words)${escape(marker)}(?![\\p{L}\\p{N}$one])"
        Pass(kind, marker, pattern(source))
    }

    class Read(val formats: List<Formatted>, val escapes: List<Int>, val linked: List<Span>, val blocks: List<Span>)

    /**
     * The formatting in some text as it's written, and the backslashes that keep a marker as it is (left out when
     * it's posted). `linked` are its links, mentions and tags: a marker inside one is part of it, and formatting
     * holds one whole or leaves it be. Code is kept as it's typed, whatever is in it, and wins over any link or
     * mention in it.
     *
     * Only where it's plainly meant: a marker opens after a space or punctuation and closes before one, hugging
     * its words, on one line, so `2*3*4`, `*nix` and `snake_case` stay as they are.
     */
    fun formatting(text: String, linked: List<Span>): Read {
        val count = text.length
        val chars = text.toCharArray()
        val masked = chars.copyOf()
        val blocks = codeBlocks(text)
        for (block in blocks) for (at in block.start until block.end) masked[at] = HIDDEN
        fun inside(at: Int, spans: List<Span>) = spans.any { at >= it.start && at < it.end }
        // Where a time with its zone has its digits (after its day, if it has one): a backslash just before keeps it as
        // written too, not shown in each reader's own (see Times).
        val times = if (text.any(Char::isDigit)) Times.found(text).map { it.at }.toSet() else emptySet()

        val formats = mutableListOf<Formatted>()
        val escapes = mutableListOf<Int>()
        var at = 0
        while (at < count) {
            if (inside(at, linked) || inside(at, blocks)) {
                at += 1
                continue
            }
            if (chars[at] == '\\' && at + 1 < count && (chars[at + 1] in escapable || at + 1 in times)) {
                escapes += at
                masked[at] = HIDDEN
                masked[at + 1] = HIDDEN
                at += 1
            } else if (chars[at] == '`') {
                // Code: to the next backtick on the line, with something between.
                val close = (at + 1 until count).firstOrNull { chars[it] == '`' }
                val line = (at + 1 until count).firstOrNull { chars[it] == '\n' }
                if (close != null && close > at + 1 && (line == null || line > close) && text.substring(at + 1, close).isNotBlank()) {
                    formats += Formatted(FormatKind.CODE, at + 1, close, 1)
                    for (index in at..close) masked[index] = HIDDEN
                    at = close
                }
            }
            at += 1
        }
        val code = formats.toList()
        // A link, mention or tag in code is code.
        val outsideCode = linked.filter { span ->
            code.none { span.start < it.end + 1 && it.start - 1 < span.end } &&
                blocks.none { span.start < it.end && it.start < span.end }
        }
        val markers = "*_~|".toSet()
        for (span in outsideCode) {
            for (index in span.start until minOf(span.end, count)) if (masked[index] in markers) masked[index] = HIDDEN
        }

        for (pass in passes) {
            val length = pass.marker.length
            val looked = String(masked)
            for (match in pass.pattern.matches(looked).toList()) {
                val start = match.start() + length
                val end = start + match.group(1).length
                // Formatting holds a link whole, or leaves it be.
                if (outsideCode.any { it.start < end && start < it.end && (it.start < start || it.end > end) }) continue
                val outer = Span(start - length, end + length)
                val crosses = formats.any { other ->
                    val whole = Span(other.start - other.marker, other.end + other.marker)
                    if (whole.end <= outer.start || outer.end <= whole.start) return@any false
                    val within = outer.start >= other.start && outer.end <= other.end
                    val holds = whole.start >= start && whole.end <= end
                    !within && !holds
                }
                if (crosses) continue
                formats += Formatted(pass.kind, start, end, length)
                for (index in 0 until length) {
                    masked[outer.start + index] = HIDDEN
                    masked[end + index] = HIDDEN
                }
            }
        }
        formats.sortWith(compareBy<Formatted> { it.start }.thenByDescending { it.end })
        // Links, mentions and tags inside a spoiler are left as plain words: theirs would give it away.
        val spoilers = formats.filter { it.kind == FormatKind.SPOILER }
        val shown = outsideCode.filter { span -> spoilers.none { span.start < it.end && it.start < span.end } }
        return Read(formats, escapes, shown, blocks)
    }

    // As it's sent

    class Unmarked(
        val text: String,
        val links: List<Found>,
        val formats: List<Formatted>,
        /** Times kept as written by a backslash before them: where each starts once it's left out. */
        val keptTimes: List<Int> = emptyList(),
    )

    /**
     * Some text as it'll be posted, its markdown links as their words alone, and those links where they now are;
     * its formatting where it now is, the backslashes that keep a marker as written left out; and its spoilers'
     * words shifted, in place.
     * @param reading A post's, with its formatting read; else a message's, its markdown links alone.
     */
    fun unmarked(text: String, reading: Boolean = true): Unmarked {
        val blocks = if (reading) codeBlocks(text) else emptyList()
        val marked = markdownLinks(text).filter { link -> blocks.none { link.span.start < it.end && it.start < link.span.end } }
        val read = if (reading) formatting(text, linkedSpans(text)) else null
        val written = read?.formats ?: emptyList()
        val cuts = (marked.flatMap { link ->
            listOf(
                Span(link.span.start, link.span.start + 1),
                Span(link.span.start + 1 + link.words.length, link.span.end),
            )
        } + (read?.escapes ?: emptyList()).map { Span(it, it + 1) }).sortedBy { it.start }
        val out = StringBuilder()
        var at = 0
        for (cut in cuts) {
            if (cut.start < at) continue
            out.append(text, at, cut.start)
            at = cut.end
        }
        out.append(text, minOf(at, text.length), text.length)
        fun moved(index: Int): Int {
            var by = 0
            for (cut in cuts) {
                if (cut.end > index) break
                by += cut.end - cut.start
            }
            return index - by
        }
        val links = marked.map { link ->
            Found(moved(link.span.start + 1), moved(link.span.start + 1 + link.words.length), Facet.Feature.Link(link.uri))
        }
        val formats = written.map { Formatted(it.kind, moved(it.start), moved(it.end), it.marker) }
        // Times kept as written by a backslash before them: where each starts once it's left out.
        val timeStarts = if (reading) Times.found(text).map { it.at }.toSet() else emptySet()
        val keptTimes = (read?.escapes ?: emptyList()).filter { it + 1 in timeStarts }.map { moved(it + 1) }
        // A spoiler inside another is shifted once, with it.
        for (spoiler in formats.filter { it.kind == FormatKind.SPOILER }) {
            val inner = formats.any { it != spoiler && it.kind == FormatKind.SPOILER && it.start <= spoiler.start && spoiler.end <= it.end }
            if (inner) continue
            out.replace(spoiler.start, spoiler.end, RichText.shift(out.substring(spoiler.start, spoiler.end)))
        }
        return Unmarked(out.toString(), links, formats, keptTimes)
    }

    /**
     * Facets from links, mentions and tags (apart) and formatting (around them, or inside each other): cut where
     * any starts or ends, each piece with all that covers it, pieces that are alike and side by side joined
     * again. Where formatting holds a link, one facet has both, the link first, for apps that look only at the first.
     */
    fun facets(text: String, kept: List<Found>, formats: List<Formatted>): List<Facet> {
        class Piece(val start: Int, var end: Int, val item: Found?, val kinds: List<FormatKind>)
        val points = (kept.flatMap { listOf(it.start, it.end) } + formats.flatMap { listOf(it.start, it.end) }).toSortedSet().toList()
        val pieces = mutableListOf<Piece>()
        for ((start, end) in points.zipWithNext()) {
            val item = kept.firstOrNull { it.start <= start && end <= it.end }
            val kinds = mutableListOf<FormatKind>()
            for (format in formats) {
                if (format.start <= start && end <= format.end && format.kind !in kinds) kinds += format.kind
            }
            if (item == null && kinds.isEmpty()) continue
            val last = pieces.lastOrNull()
            if (last != null && last.end == start && last.item == item && last.kinds == kinds) last.end = end
            else pieces += Piece(start, end, item, kinds)
        }
        // Facets point into the post's text by UTF-8 byte, not by character.
        fun byte(index: Int) = utf8Length(text, 0, minOf(index, text.length))
        return pieces.map { piece ->
            Facet(
                Facet.ByteSlice(byte(piece.start), byte(piece.end)),
                listOfNotNull(piece.item?.feature) + piece.kinds.map { Facet.Feature.Format(it) },
            )
        }
    }
}
