package social.parfait.kit

import kotlinx.serialization.json.JsonObject

/**
 * Searching posts with filters typed into the query, as on the web: `from:alice.bsky.social`, `has:video`,
 * `since:2026-11-01`, and `-` before one to leave out what it names. They're read here into Bluesky's search options
 * (`app.bsky.feed.searchPostsV2`); the rest is the words searched for, quoted phrases and `-word`s included.
 */
data class SearchQuery(
    val query: String? = null,
    val authors: List<String> = emptyList(),
    val excludeAuthors: List<String> = emptyList(),
    val following: Boolean = false,
    val mentions: List<String> = emptyList(),
    val excludeMentions: List<String> = emptyList(),
    val hasMedia: Boolean = false,
    val hasVideo: Boolean = false,
    val repliesOnly: Boolean = false,
    val excludeReplies: Boolean = false,
    val languages: List<String> = emptyList(),
    val excludeLanguages: List<String> = emptyList(),
    val since: String? = null,
    val until: String? = null,
    val domains: List<String> = emptyList(),
    val excludeDomains: List<String> = emptyList(),
    val hashtags: List<String> = emptyList(),
    val excludeHashtags: List<String> = emptyList(),
) {
    /** As the search is asked: each option it has, by the name Bluesky takes it under. */
    val items: List<Pair<String, String>>
        get() {
            val items = mutableListOf<Pair<String, String>>()
            fun add(name: String, values: List<String>) = values.forEach { items += name to it }
            fun add(name: String, on: Boolean) {
                if (on) items += name to "true"
            }
            add("query", listOfNotNull(query))
            add("authors", authors)
            add("excludeAuthors", excludeAuthors)
            add("following", following)
            add("mentions", mentions)
            add("excludeMentions", excludeMentions)
            add("hasMedia", hasMedia)
            add("hasVideo", hasVideo)
            add("repliesOnly", repliesOnly)
            add("excludeReplies", excludeReplies)
            add("languages", languages)
            add("excludeLanguages", excludeLanguages)
            add("since", listOfNotNull(since))
            add("until", listOfNotNull(until))
            add("domains", domains)
            add("excludeDomains", excludeDomains)
            add("hashtags", hashtags)
            add("excludeHashtags", excludeHashtags)
            return items
        }

    /** Its words alone, tags among them: what people and feeds are looked for by, which know nothing of its filters. */
    val plainWords: String get() = (listOfNotNull(query) + hashtags).joinToString(" ")

    companion object {
        /** The filters this knows, and whether `-` before each means anything. */
        private val filters = mapOf(
            "from" to true, "mentions" to true, "has" to false, "is" to true, "since" to false, "until" to false,
            "lang" to true, "domain" to true,
        )

        private val token = pattern("-?\"[^\"]*\"?|\\S+")
        private val tag = Regex("(-?)#([^\\s#]+)")
        private val typed = Regex("(-?)([a-z]+):(.*)")

        /** The query's parts: words and quoted phrases whole, a phrase's spaces included. */
        fun tokenize(text: String): List<String> = token.matches(text).map { it.group() }.toList()

        /**
         * The search a query asks for: its filters as options, the rest its words. `me` stands for the account
         * searching, in `from:me`; a filter left without a value is searched for as written.
         */
        fun parse(text: String, me: String? = null): SearchQuery {
            val words = mutableListOf<String>()
            val authors = mutableListOf<String>()
            val excludeAuthors = mutableListOf<String>()
            val mentions = mutableListOf<String>()
            val excludeMentions = mutableListOf<String>()
            val languages = mutableListOf<String>()
            val excludeLanguages = mutableListOf<String>()
            val domains = mutableListOf<String>()
            val excludeDomains = mutableListOf<String>()
            val hashtags = mutableListOf<String>()
            val excludeHashtags = mutableListOf<String>()
            var following = false
            var hasMedia = false
            var hasVideo = false
            var repliesOnly = false
            var excludeReplies = false
            var since: String? = null
            var until: String? = null
            for (token in tokenize(text)) {
                tag.matchEntire(token)?.let { match ->
                    if (match.groupValues[1].isEmpty()) hashtags += match.groupValues[2] else excludeHashtags += match.groupValues[2]
                    continue
                }
                val match = typed.matchEntire(token)
                val negatable = match?.let { filters[it.groupValues[2]] }
                if (match == null || negatable == null) {
                    words += token
                    continue
                }
                val negated = match.groupValues[1].isNotEmpty()
                val value = match.groupValues[3].removePrefix("@")
                if (value.isEmpty() || (negated && !negatable)) {
                    words += token
                    continue
                }
                when (match.groupValues[2]) {
                    "from" -> {
                        // Signed out, there's no you, nor anyone you follow: those are left out.
                        if (me == null && (value == "me" || value == "following")) continue
                        if (value == "following" && !negated) {
                            following = true
                        } else {
                            val who = if (value == "me") me ?: value else value
                            if (negated) excludeAuthors += who else authors += who
                        }
                    }
                    "mentions" -> {
                        if (me == null && value == "me") continue
                        val who = if (value == "me") me ?: value else value
                        if (negated) excludeMentions += who else mentions += who
                    }
                    "has" -> when (value) {
                        "video" -> hasVideo = true
                        "media" -> hasMedia = true
                        else -> words += token
                    }
                    "is" -> when {
                        value != "reply" -> words += token
                        negated -> excludeReplies = true
                        else -> repliesOnly = true
                    }
                    "lang" -> if (negated) excludeLanguages += value else languages += value
                    "since" -> since = value
                    "until" -> until = value
                    "domain" -> if (negated) excludeDomains += value else domains += value
                    else -> words += token
                }
            }
            return SearchQuery(
                words.takeIf { it.isNotEmpty() }?.joinToString(" "), authors, excludeAuthors, following, mentions, excludeMentions,
                hasMedia, hasVideo, repliesOnly, excludeReplies, languages, excludeLanguages, since, until, domains, excludeDomains,
                hashtags, excludeHashtags,
            )
        }
    }
}

/** Which posts a search lists first: the ones most made of, or the newest. */
enum class SearchSort { TOP, LATEST }

/** Whether a refusal says the server doesn't have what was asked for at all. */
internal fun lacksMethod(error: XrpcError): Boolean =
    error.status == 404 || error.status == 501 || error.error == "MethodNotImplemented" || error.error == "XRPCNotSupported"

/** Posts matching a query as it's typed, filters and all (see [SearchQuery]), a page at a time. */
suspend fun XrpcClient.searchPosts(text: String, sort: SearchSort, me: String? = null, cursor: String? = null, limit: Int = 30): FeedPage {
    val items = SearchQuery.parse(text, me).items.toMutableList()
    items += "sort" to if (sort == SearchSort.LATEST) "recent" else "top"
    // Everything ever posted, as Bluesky's app asks for: left out, only the last little while is searched.
    items += "allTime" to "true"
    items += "limit" to limit.toString()
    if (cursor != null) items += "cursor" to cursor
    fun read(found: JsonObject) = found.arr("posts").lenient(PostView::read) to found.str("cursor")
    val (posts, next) = try {
        query("app.bsky.feed.searchPostsV2", items, read = ::read)
    } catch (error: XrpcError) {
        if (!lacksMethod(error)) throw error
        // The older search, for a server without the newer: the query as typed, which it reads its own filters from.
        query("app.bsky.feed.searchPosts", "q" to text, "sort" to if (sort == SearchSort.LATEST) "latest" else "top", "limit" to limit, "cursor" to cursor, read = ::read)
    }
    // Who the replies answer, which a search doesn't bring: asked for together, once for the page, as the web does.
    val answered = posts.map { post -> post.record.reply?.let { RecordAddress.parse(it.parent.uri)?.repo } }
    val byDid = profilesByDid(answered.filterNotNull())
    return FeedPage(posts.mapIndexed { index, post -> FeedViewPost(post, answers = answered[index]?.let(byDid::get)) }, next)
}

/**
 * Posts found as the web finds them: as the account, for its likes and follows on what's found; signed out (no
 * `account`), or where its sign-in doesn't reach the search, as anyone, at Bluesky's AppView itself, since its public
 * copy refuses post searches without an account.
 */
suspend fun findPosts(account: XrpcClient?, text: String, sort: SearchSort, me: String? = null, cursor: String? = null): FeedPage {
    if (account != null) {
        try {
            return account.searchPosts(text, sort, me, cursor)
        } catch (error: XrpcError) {
            if (error.status != 401 && error.status != 403) throw error
        }
    }
    return XrpcClient.anyone.searchPosts(text, sort, me, cursor)
}

/** People matching some words: by name, handle, or what they say of themselves. */
suspend fun XrpcClient.searchPeople(text: String, limit: Int = 50): List<ProfileBasic> =
    query("app.bsky.actor.searchActors", "q" to text, "limit" to limit).arr("actors").lenient(ProfileBasic::read)

/** Feeds by name or description, from Bluesky's directory of them. */
suspend fun XrpcClient.searchFeeds(text: String, limit: Int = 30): List<FeedInfo> =
    query("app.bsky.unspecced.getPopularFeedGenerators", "query" to text, "limit" to limit).arr("feeds").lenient(FeedInfo::read)

/** Something much talked about just now: what Bluesky calls it, what it's about, and its feed of it. */
data class Trend(val name: String, val about: String, val feed: String) {
    /** Whether a word muted is in it: what it opens on would be left out. */
    fun isMuted(options: ModerationOptions): Boolean = KeywordFilter.match(options.preferences.keywordFilters, "$name $about", author = null) != null

    companion object {
        fun read(body: JsonObject): Trend {
            val link = Links.target("https://bsky.app" + body.need("link"))
            if (link !is Links.Target.Feed || !link.actor.startsWith("did:")) throw Malformed("link")
            return Trend(body.need("displayName"), body.str("description") ?: "", "at://${link.actor}/app.bsky.feed.generator/${link.rkey}")
        }
    }
}

/** What's much talked about on Bluesky just now, in its order. */
suspend fun XrpcClient.trends(limit: Int = 10): List<Trend> =
    query("app.bsky.unspecced.getTrends", "limit" to limit).arr("trends").lenient(Trend::read)

/** Help with a search as it's typed: what the word being typed could be. */
object SearchAssist {
    data class Filter(val insert: String, val meaning: String)

    /** A filter that takes something after it, asked for from the filters' button: what's put in, what it's called, and its sign. */
    data class Fill(val insert: String, val label: String, val symbol: String)

    /** A filter that applies as it is, ticked while it's in the search. */
    data class Toggle(
        val token: String,
        val label: String,
        val symbol: String,
        /** Its pair, which it takes the place of. */
        val replaces: String,
    ) {
        /** Whether it means something only signed in: yours, or those you follow. */
        val needsAccount: Boolean get() = token.startsWith("from:")
    }

    /** The filters, in the order they're suggested, and what each means. */
    val filters = listOf(
        Filter("from:", "From…"), Filter("mentions:", "Mentioning…"), Filter("has:media", "Pictures or video"),
        Filter("has:video", "Video"), Filter("is:reply", "A reply"), Filter("-is:reply", "Not a reply"), Filter("since:", "Since…"),
        Filter("until:", "Until…"), Filter("lang:", "In language…"), Filter("domain:", "Linking to…"),
    )

    /** The filters that take something after them, in twos, as on the web. */
    val fills = listOf(
        Fill("from:", "From…", "person"), Fill("mentions:", "Mentioning…", "mention"),
        Fill("since:", "Since…", "date"), Fill("until:", "Until…", "date"),
        Fill("lang:", "In language…", "language"), Fill("domain:", "Linking to…", "link"),
    )

    /** The filters that apply as they are, in twos, as on the web. */
    val toggles = listOf(
        Toggle("from:me", "From you", "person", "from:following"),
        Toggle("from:following", "Following", "people", "from:me"),
        Toggle("has:media", "With media", "picture", "has:video"),
        Toggle("has:video", "With video", "video", "has:media"),
        Toggle("is:reply", "Replies", "reply", "-is:reply"),
        Toggle("-is:reply", "No replies", "no-replies", "is:reply"),
    )

    /** Whether a toggle's in the search. */
    fun has(toggle: Toggle, text: String): Boolean = toggle.token in SearchQuery.tokenize(text)

    /** The search with a toggle switched: taken out if it's in, put in (in its pair's place) if not; a space after, for more. */
    fun toggling(toggle: Toggle, text: String): String {
        val tokens = SearchQuery.tokenize(text)
        val next = if (toggle.token in tokens) tokens.filter { it != toggle.token } else tokens.filter { it != toggle.replaces } + toggle.token
        return if (next.isEmpty()) "" else next.joinToString(" ") + " "
    }

    /** The search with a filter to fill in put at its end, its value to be typed next. */
    fun adding(insert: String, text: String): String {
        val kept = text.trim(' ', '\t')
        return if (kept.isEmpty()) insert else "$kept $insert"
    }

    /** The word being typed: the last of the text, if it doesn't end in a space. */
    fun word(text: String): String {
        if (text.isEmpty() || text.last().isWhitespace()) return ""
        return text.split(Regex("\\s+")).lastOrNull { it.isNotEmpty() } ?: ""
    }

    /** The text with the word being typed replaced, a space after unless more is to follow it. */
    fun replacingWord(text: String, word: String): String =
        text.dropLast(word(text).length) + word + if (word.endsWith(":")) "" else " "

    /** The filters the word being typed could be: those it starts, but not one it already is. */
    fun filters(word: String): List<Filter> {
        if (word.isEmpty()) return emptyList()
        val typed = word.lowercase()
        return filters.filter { it.insert.startsWith(typed) && it.insert != typed }
    }

    private val personFilter = Regex("(-?(?:from|mentions):)@?([A-Za-z0-9.-]*)")

    /** In a filter that takes a person: the filter as typed, and how the person starts. */
    fun person(word: String): Pair<String, String>? = personFilter.matchEntire(word)?.let { it.groupValues[1] to it.groupValues[2] }

    /** In a date filter: the filter as typed, to offer dates after. */
    fun date(word: String): String? = word.takeIf { it == "since:" || it == "until:" }
}
