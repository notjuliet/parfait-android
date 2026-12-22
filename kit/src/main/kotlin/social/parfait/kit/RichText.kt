package social.parfait.kit

import java.time.Instant
import kotlinx.serialization.json.JsonObject

/**
 * A stretch of a post's text that is something: a link, a mention, a tag (`app.bsky.richtext.facet`).
 * Where it is, is counted in bytes of the text as UTF-8.
 */
data class Facet(val index: ByteSlice, val features: List<Feature>) {
    data class ByteSlice(val byteStart: Int, val byteEnd: Int)

    sealed interface Feature {
        data class Mention(val did: String) : Feature
        data class Link(val uri: String) : Feature
        data class Tag(val tag: String) : Feature

        /** Formatting, parfait's own or pckt's (see [FormatKind]): other apps skip it. */
        data class Format(val kind: FormatKind) : Feature

        /** A time written with its zone, as the moment it means: parfait's own, shown in each reader's own time (see [Times]). */
        data class Time(val moment: Instant) : Feature
        data class Unknown(val type: String) : Feature

        val json: JsonObject
            get() = when (this) {
                is Mention -> json("\$type" to "app.bsky.richtext.facet#mention", "did" to did)
                is Link -> json("\$type" to "app.bsky.richtext.facet#link", "uri" to uri)
                is Tag -> json("\$type" to "app.bsky.richtext.facet#tag", "tag" to tag)
                is Format -> json("\$type" to kind.lexicon)
                is Time -> json("\$type" to Times.LEXICON, "datetime" to Times.stamp(moment))
                is Unknown -> json("\$type" to type)
            }

        companion object {
            fun read(body: JsonObject): Feature = when (val type = body.lexiconType) {
                "app.bsky.richtext.facet#mention" -> Mention(body.need("did"))
                "app.bsky.richtext.facet#link" -> Link(body.need("uri"))
                "app.bsky.richtext.facet#tag" -> Tag(body.need("tag"))
                // One that doesn't say a moment is only words.
                Times.LEXICON -> body.str("datetime")?.let(Times::moment)?.let(::Time) ?: Unknown(Times.LEXICON)
                else -> type?.let(FormatKind::of)?.let(::Format) ?: Unknown(type ?: "")
            }
        }
    }

    /** As written into a post: the same shape it's read from. */
    val json: JsonObject
        get() = json(
            "index" to json("byteStart" to index.byteStart, "byteEnd" to index.byteEnd),
            "features" to features.map { it.json },
        )

    companion object {
        fun read(body: JsonObject): Facet {
            val index = body.needObject("index")
            return Facet(
                ByteSlice(index.int("byteStart") ?: throw Malformed("byteStart"), index.int("byteEnd") ?: throw Malformed("byteEnd")),
                (body.arr("features") ?: throw Malformed("features")).map { Feature.read(it.asObject() ?: throw Malformed("feature")) },
            )
        }
    }
}

/** A run of a post's text, with what it is (a link, a mention), if anything. */
data class RichTextSegment(val text: String, val features: List<Facet.Feature> = emptyList()) {
    /** What tapping it does: the first thing it is that this app knows. */
    val feature: Facet.Feature?
        get() = features.firstOrNull { it !is Facet.Feature.Unknown && it !is Facet.Feature.Format }

    /** How it's formatted, if it is. */
    val kinds: Set<FormatKind> get() = features.mapNotNull { (it as? Facet.Feature.Format)?.kind }.toSet()
}

/**
 * Bold, italics, strikethrough, code and spoilers, written as markdown in a post: `**bold**`, `*italic*` or
 * `_italic_`, `~~struck~~`, `` `code` `` and `||spoiler||`. Bluesky has no formatting, so the markers stay in
 * the post's text, as anyone reads them anywhere, and a facet of parfait's own marks the words between them,
 * for parfait to show as they're meant without the markers. Other apps skip a facet they don't know.
 */
enum class FormatKind {
    // In the order their markers are looked for around their words.
    BOLD, ITALIC, STRIKETHROUGH, CODE, SPOILER,

    /** pckt's alone, only ever shown, never written: nothing marks them in the text. */
    UNDERLINE, HIGHLIGHT;

    val rawValue: String get() = name.lowercase()

    /** As a facet's feature names it: pckt's own by pckt's name, so they read back the same. */
    val lexicon: String get() = "${if (this in PCKT_ONLY) PCKT else NSID}#$rawValue"

    /** The markers it's written with. */
    val markers: List<String>
        get() = when (this) {
            BOLD -> listOf("**")
            ITALIC -> listOf("*", "_")
            STRIKETHROUGH -> listOf("~~")
            CODE -> listOf("`")
            SPOILER -> listOf("||")
            UNDERLINE, HIGHLIGHT -> emptyList()
        }

    companion object {
        const val NSID = "social.parfait.richtext.facet"

        /** pckt.blog's formatting, as its posts and those of apps writing its way carry it. */
        const val PCKT = "blog.pckt.richtext.facet"
        private val PCKT_KINDS = setOf(BOLD, ITALIC, STRIKETHROUGH, CODE, UNDERLINE, HIGHLIGHT)
        private val PCKT_ONLY = setOf(UNDERLINE, HIGHLIGHT)

        /** Parfait's own formatting, or pckt's, as the web reads them. */
        fun of(lexicon: String): FormatKind? {
            val parts = lexicon.split("#", limit = 2)
            if (parts.size != 2) return null
            val kind = entries.firstOrNull { it.rawValue == parts[1] } ?: return null
            return when (parts[0]) {
                NSID -> kind.takeIf { it !in PCKT_ONLY }
                PCKT -> kind.takeIf { it in PCKT_KINDS }
                else -> null
            }
        }
    }
}

/** A piece of a post's text as it's shown: its words, what tapping it does if anything, and how it's formatted. */
data class RichTextPiece(
    val text: String,
    /** Its mention, link or tag, if it's one. */
    val feature: Facet.Feature? = null,
    val kinds: Set<FormatKind> = emptySet(),
    /** Which of the post's spoilers it's part of, counted from nought: pieces of one are shown together. */
    val spoiler: Int? = null,
)

/** A post's text as it's laid out: runs of words, and code set apart in blocks. */
sealed interface RichTextChunk {
    data class Words(val pieces: List<RichTextPiece>) : RichTextChunk

    /** A code block, with its language if it's given. */
    data class Code(val language: String, val code: String) : RichTextChunk
}

private class Run(val start: Int, var end: Int, val features: List<Facet.Feature>)

object RichText {
    private val scheme = pattern("^(?i)https?://(www\\.)?")
    private val trailingSlash = pattern("^([^?#]+)/$")

    /**
     * A link written out as its address, shown without its http(s):// (or www.), as Bluesky's app shows it:
     * where it goes, not how. Nor the slash it ends with, after its site or its path. As the web's.
     */
    fun bare(link: String): String {
        val without = scheme.matcher(link).replaceFirst("")
        return trailingSlash.find(without)?.group(1) ?: without
    }

    private val mentionInBio = pattern("(?:^|[\\s(])(@[a-zA-Z0-9-]+(?:\\.[a-zA-Z0-9-]+)+)")
    private val tagInBio = pattern("(?:^|\\s)([#＃][^\\s#＃]*[^\\s#＃\\p{P}])")

    /**
     * The links, mentions and tags found in plain text that says nothing of its own: a bio. A mention is kept
     * by its handle, which opens a profile as well as a DID does.
     */
    fun detect(text: String): List<Facet> {
        val found = mutableListOf<Triple<Int, Int, Facet.Feature>>()
        for (link in Written.links(text)) found += Triple(link.start, link.end, link.feature)
        for (match in mentionInBio.matches(text)) {
            found += Triple(match.start(1), match.end(1), Facet.Feature.Mention(match.group(1).drop(1).lowercase()))
        }
        for (match in tagInBio.matches(text)) {
            val tag = match.group(1).drop(1)
            // A number alone isn't a tag.
            if (tag.codePoints().allMatch(Text::isNumber) || Text.count(tag) > 64) continue
            found += Triple(match.start(1), match.end(1), Facet.Feature.Tag(tag))
        }
        val facets = mutableListOf<Facet>()
        var end = 0
        // In order, and none inside another: a tag in a link's address is part of the link.
        for ((start, stop, feature) in found.sortedBy { it.first }) {
            if (start < end) continue
            facets += Facet(Facet.ByteSlice(utf8Length(text, 0, start), utf8Length(text, 0, stop)), listOf(feature))
            end = stop
        }
        return facets
    }

    /** Back to where a character starts in UTF-8: never inside one. */
    private fun boundary(bytes: ByteArray, offset: Int): Int {
        var at = offset.coerceIn(0, bytes.size)
        while (at > 0 && at < bytes.size && (bytes[at].toInt() and 0xC0) == 0x80) at -= 1
        return at
    }

    private fun slice(bytes: ByteArray, from: Int, to: Int) = String(bytes, from, to - from, Charsets.UTF_8)

    /**
     * A post's text cut where its facets say: plain runs, and runs that are something. Facets are anyone's to
     * write, so nothing's taken on trust: one that overlaps the one before, runs past the end, or stops in the
     * middle of a character is left out or pulled in, and the text always comes back whole.
     */
    fun segments(text: String, facets: List<Facet>?): List<RichTextSegment> {
        if (facets.isNullOrEmpty() || text.isEmpty()) return if (text.isEmpty()) emptyList() else listOf(RichTextSegment(text))
        val bytes = text.encodeToByteArray()
        return runs(bytes, facets).map { RichTextSegment(slice(bytes, it.start, it.end), it.features) }
    }

    /**
     * The text cut at every place a facet starts or ends, each stretch with everything that covers it: facets
     * may lie one inside another, bold around a link. Of two that both lead somewhere, the earlier is kept.
     */
    private fun runs(bytes: ByteArray, facets: List<Facet>): List<Run> {
        val kept = mutableListOf<Run>()
        var linkedUntil = 0
        for (facet in facets.sortedBy { it.index.byteStart }) {
            val start = boundary(bytes, facet.index.byteStart)
            val end = boundary(bytes, facet.index.byteEnd)
            if (end <= start || facet.features.isEmpty()) continue
            val leads = facet.features.any { it !is Facet.Feature.Format }
            if (leads) {
                if (start < linkedUntil) continue
                linkedUntil = end
            }
            kept += Run(start, end, facet.features)
        }
        val cuts = (kept.flatMap { listOf(it.start, it.end) } + listOf(0, bytes.size)).toSortedSet().toList()
        val runs = mutableListOf<Run>()
        for ((start, end) in cuts.zipWithNext()) {
            val features = kept.filter { it.start <= start && it.end >= end }.flatMap { it.features }
            // Joined to the one before when nothing differs: plain text between facets is one piece.
            val last = runs.lastOrNull()
            if (last != null && last.end == start && last.features == features) last.end = end
            else runs += Run(start, end, features)
        }
        return runs
    }

    /**
     * Words with their letters and digits shifted, a spoiler's as it's posted: ROT13 for the letters A to Z,
     * ROT5 for digits, anything else as it is. Each is its own undoing; and the words keep their length.
     */
    fun shift(text: String): String = buildString(text.length) {
        for (c in text) append(
            when (c) {
                in '0'..'9' -> '0' + (c - '0' + 5) % 10
                in 'A'..'Z' -> 'A' + (c - 'A' + 13) % 26
                in 'a'..'z' -> 'a' + (c - 'a' + 13) % 26
                else -> c
            }
        )
    }

    /**
     * A post's text in pieces, by its facets: each with its mention, link or tag, if any, and its formatting.
     * Formatting's markers are left out, where they're there around its words as it was written with them. A
     * spoiler's words are shifted back to what they say.
     */
    fun pieces(text: String, facets: List<Facet>?): List<RichTextPiece> {
        if (facets.isNullOrEmpty() || text.isEmpty()) return if (text.isEmpty()) emptyList() else listOf(RichTextPiece(text))
        val bytes = text.encodeToByteArray()
        val runs = runs(bytes, facets)
        val spoilerOf = arrayOfNulls<Int>(runs.size)
        val kinds = runs.map { run -> run.features.mapNotNull { (it as? Facet.Feature.Format)?.kind }.toSet() }
        if (kinds.all { it.isEmpty() }) {
            return runs.map { RichTextPiece(slice(bytes, it.start, it.end), RichTextSegment("", it.features).feature) }
        }

        // The markers around each formatted stretch, to leave out.
        val hidden = mutableListOf<IntRange>()
        var spoilers = 0
        for (kind in FormatKind.entries) {
            var index = 0
            while (index < runs.size) {
                if (kind !in kinds[index]) {
                    index += 1
                    continue
                }
                val start = runs[index].start
                // As far as it runs, whatever else comes and goes inside it.
                var last = index
                while (last + 1 < runs.size && kind in kinds[last + 1] && runs[last + 1].start == runs[last].end) last += 1
                if (kind == FormatKind.SPOILER) {
                    for (at in index..last) spoilerOf[at] = spoilers
                    spoilers += 1
                }
                val end = runs[last].end
                for (marker in kind.markers.map { it.encodeToByteArray() }) {
                    val length = marker.size
                    if (start < length || end + length > bytes.size) continue
                    if (!bytes.copyOfRange(start - length, start).contentEquals(marker) ||
                        !bytes.copyOfRange(end, end + length).contentEquals(marker)
                    ) continue
                    hidden += (start - length) until start
                    hidden += end until (end + length)
                    break
                }
                index = last + 1
            }
        }

        return runs.mapIndexedNotNull { index, run ->
            val kept = (run.start until run.end).filter { at -> hidden.none { at in it } }.map { bytes[it] }
            if (kept.isEmpty()) return@mapIndexedNotNull null
            val words = kept.toByteArray().toString(Charsets.UTF_8)
            RichTextPiece(
                if (FormatKind.SPOILER in kinds[index]) shift(words) else words,
                feature = RichTextSegment("", run.features).feature,
                kinds = kinds[index],
                spoiler = spoilerOf[index],
            )
        }
    }

    private val codeBlock = pattern("(?<=^|\\n)```([^\\s`]*)[^\\S\\n]*\\n([\\s\\S]*?)\\n```[^\\S\\n]*(?=\\n|$)")

    /**
     * Code blocks, as markdown writes them: a line of three backticks, with the language straight after if it's
     * given, the code, and a line of three backticks. Where each is, in bytes of the text.
     */
    internal fun codeBlocks(text: String): List<Triple<IntRange, String, String>> {
        if ("```" !in text) return emptyList()
        return codeBlock.matches(text).map { match ->
            val start = utf8Length(text, 0, match.start())
            val end = start + utf8Length(text, match.start(), match.end())
            Triple(start until end, match.group(1).lowercase(), match.group(2))
        }.toList()
    }

    /** A post's text as it's laid out: its words in pieces, and its code blocks set apart. */
    fun chunks(text: String, facets: List<Facet>?): List<RichTextChunk> {
        val blocks = codeBlocks(text)
        if (blocks.isEmpty()) {
            val pieces = pieces(text, facets)
            return if (pieces.isEmpty()) emptyList() else listOf(RichTextChunk.Words(pieces))
        }
        val bytes = text.encodeToByteArray()
        val chunks = mutableListOf<RichTextChunk>()
        /** The words between two blocks, with the facets that lie wholly within them. */
        fun words(fromAt: Int, toAt: Int) {
            var from = fromAt
            var to = toAt
            while (from < to && bytes[from] == 0x0A.toByte()) from += 1
            while (to > from && bytes[to - 1] == 0x0A.toByte()) to -= 1
            if (to <= from) return
            val within = (facets ?: emptyList()).mapNotNull { facet ->
                if (facet.index.byteStart < from || facet.index.byteEnd > to) null
                else Facet(Facet.ByteSlice(facet.index.byteStart - from, facet.index.byteEnd - from), facet.features)
            }
            val pieces = pieces(slice(bytes, from, to), within)
            if (pieces.isNotEmpty()) chunks += RichTextChunk.Words(pieces)
        }
        var cursor = 0
        for ((range, language, code) in blocks) {
            words(cursor, range.first)
            chunks += RichTextChunk.Code(language, code)
            cursor = range.last + 1
        }
        words(cursor, bytes.size)
        return chunks
    }

    /** A post's facets with only their formatting: for its words where links would fight what holds them (a quote). */
    fun formattingOnly(facets: List<Facet>?): List<Facet> = (facets ?: emptyList()).mapNotNull { facet ->
        val features = facet.features.filterIsInstance<Facet.Feature.Format>()
        if (features.isEmpty()) null else Facet(facet.index, features)
    }

    private val openingFence = pattern("(^|\\n)```[^\\s`]*[^\\S\\n]*\\n")
    private val closingFence = pattern("\\n```[^\\S\\n]*(?=\\n|$)")

    /**
     * A post's words as plain text, for where it's named rather than shown (a tab, a notification): formatting's
     * markers and a code block's fences left out, struck words still struck, each spoiler said to be one rather
     * than shown. The web app's `plainOf`.
     */
    fun plain(text: String, facets: List<Facet>?): String {
        val out = StringBuilder()
        var last: Int? = null
        for (piece in pieces(text, facets)) {
            if (piece.spoiler != null && piece.spoiler != last) {
                out.append("[spoiler]")
            } else if (piece.spoiler == null) {
                if (FormatKind.STRIKETHROUGH in piece.kinds) Text.graphemes(piece.text).forEach { out.append(it).append('̶') }
                else out.append(piece.text)
            }
            last = piece.spoiler
        }
        val unfenced = openingFence.replaceAll(out.toString()) { it.group(1) }
        return closingFence.matcher(unfenced).replaceAll("")
    }

    private val spaces = pattern("\\s+")

    /** The same on one line: what a post's tab or notification is named by. */
    fun plainLine(text: String, facets: List<Facet>?): String = spaces.matcher(plain(text, facets)).replaceAll(" ").trim()

    /**
     * Words with punctuation standing alone kept on the line of the word before it, not left to start the next
     * line by itself: an emoticon, ":(", French spacing, "quoi ?", a dash. And a few marks run together kept
     * whole. `before` and `after` are what's either side in the pieces around. As the web's, for words as
     * they're shown, never as they're sent.
     */
    fun unbroken(text: String, before: String = "", after: String = ""): String {
        if (text.codePoints().noneMatch(::isMark)) return text
        val head = before.codePoints().toArray()
        val all = (head.toList() + text.codePoints().toArray().toList() + after.codePoints().toArray().toList()).toIntArray()
        val range = head.size until (all.size - after.codePoints().count().toInt())
        fun space(at: Int) = Text.isWhitespace(all[at])
        for (at in range) {
            if (all[at] != ' '.code) continue
            // A word before it: something wordy in the run of what isn't space up to it.
            var back = at - 1
            var word = false
            while (back >= 0 && !space(back)) {
                if (isWordy(all[back])) { word = true; break }
                back -= 1
            }
            if (!word) continue
            // Marks alone after it, as far as a space or the end.
            var ahead = at + 1
            while (ahead < all.size && isMark(all[ahead])) ahead += 1
            if (ahead <= at + 1 || !(ahead == all.size || space(ahead))) continue
            all[at] = 0x00A0
        }
        // Each few marks run together joined, nothing to part them.
        val shown = StringBuilder()
        var at = range.first
        while (at <= range.last) {
            var end = at
            while (end <= range.last && isMark(all[end])) end += 1
            if (end - at in 2..8) {
                for (each in at until end) {
                    if (each > at) shown.append('⁠')
                    shown.appendCodePoint(all[each])
                }
                at = end
            } else if (end > at) {
                for (each in at until end) shown.appendCodePoint(all[each])
                at = end
            } else {
                shown.appendCodePoint(all[at])
                at += 1
            }
        }
        return shown.toString()
    }

    /** Words copied from what's shown, as they were written: without what [unbroken] put in to keep them together. */
    fun rebroken(text: String): String = text.replace("\u2060", "").replace('\u00A0', ' ')

    /** What words are made of: letters, numbers, emoji. */
    private fun isWordy(scalar: Int): Boolean = when (Character.getType(scalar).toByte()) {
        Character.UPPERCASE_LETTER, Character.LOWERCASE_LETTER, Character.TITLECASE_LETTER, Character.MODIFIER_LETTER,
        Character.OTHER_LETTER, Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER,
        Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
        else -> Text.isEmoji(scalar)
    }

    /** A punctuation mark, or a symbol. Not an emoji, nor what an emoji's made of besides. */
    private fun isMark(scalar: Int): Boolean = when (Character.getType(scalar).toByte()) {
        Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION, Character.END_PUNCTUATION,
        Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION, Character.OTHER_PUNCTUATION,
        Character.MATH_SYMBOL, Character.CURRENCY_SYMBOL, Character.MODIFIER_SYMBOL, Character.OTHER_SYMBOL -> !Text.isEmoji(scalar)
        else -> false
    }
}

/** How many bytes a stretch of text is in UTF-8, by its UTF-16 places. */
internal fun utf8Length(text: String, from: Int, to: Int): Int {
    var bytes = 0
    var at = from
    while (at < to) {
        val point = text.codePointAt(at)
        bytes += when {
            point < 0x80 -> 1
            point < 0x800 -> 2
            point < 0x10000 -> 3
            else -> 4
        }
        at += Character.charCount(point)
    }
    return bytes
}
