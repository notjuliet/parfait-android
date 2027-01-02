package social.parfait.kit

import java.time.Instant
import java.util.regex.Pattern
import kotlinx.serialization.json.JsonObject

/** How someone has set content to be shown: their label settings, muted words, hidden posts. */
data class ModerationPreferences(
    val adultContentEnabled: Boolean = false,
    /** How each of Bluesky's own kinds of label is shown, whoever applies it. */
    val globalLabelPreferences: Map<String, LabelPreference> = emptyMap(),
    /** The moderation services that count, each with how its labels are shown. A label from one not here is ignored. */
    val preferencesByLabeler: Map<String, Map<String, LabelPreference>> = emptyMap(),
    val keywordFilters: List<KeywordFilter> = emptyList(),
    /** Posts hidden for oneself, by address. */
    val hiddenPosts: List<String> = emptyList(),
    /** Accounts muted for now, by DID. */
    val temporaryMutes: List<String> = emptyList(),
)

/** Everything a decision goes by: who's looking, their settings, and what each subscribed moderation service means by its labels. */
data class ModerationOptions(
    /** The account looking, or none when signed out. */
    val viewer: String?,
    val preferences: ModerationPreferences = ModerationPreferences(),
    /** Each service's own kinds of label, by its DID, then by the label's value. */
    val definitions: Map<String, Map<String, LabelDefinition>> = emptyMap(),
    /** The services subscribed to, as far as reports go: which take what. */
    val services: List<Reporting.Service> = emptyList(),
    /** Whether those are as last kept rather than just read: they're asked again until they can be. */
    val definitionsStale: Boolean = false,
) {
    companion object {
        /** Signed out, or before an account's settings have arrived: blocks, and Bluesky's own labels at their defaults. */
        fun defaults(viewer: String?) = ModerationOptions(
            viewer, ModerationPreferences(preferencesByLabeler = mapOf(Bluesky.LABELER to emptyMap())),
        )
    }
}

/** One reason something might be hidden, covered or pointed out. */
data class ModerationCause(
    val kind: Kind,
    /** Lower comes first when several apply. */
    val priority: Int,
    /** From something quoted rather than the thing itself: it still keeps a post out of feeds, but covers only the quote. */
    val downgraded: Boolean = false,
) {
    sealed interface Kind {
        data class OfLabel(val cause: LabelCause) : Kind

        /** The account looking blocks the author; through a list of theirs, if named. */
        data class Blocking(val list: String?) : Kind
        data object BlockedBy : Kind

        /** The account looking mutes the author; through a list of theirs, if named. */
        data class Muted(val list: String?) : Kind
        data object MutedTemporarily : Kind
        data object MutedWord : Kind

        /** A post hidden for oneself. */
        data object Hidden : Kind
    }

    data class LabelCause(
        /** The service that applied it, or none for the author's own. */
        val source: String?,
        val label: Label,
        val definition: LabelDefinition,
        val target: LabelTarget,
        val preference: LabelPreference,
        val behavior: Behavior,
        val noOverride: Boolean,
    )

    val label: LabelCause? get() = (kind as? Kind.OfLabel)?.cause

    /** Whether it's there by the account's own choice about the thing itself: a mute, a muted word, a post it hid. */
    val isOwnChoice: Boolean
        get() = kind is Kind.Muted || kind is Kind.MutedTemporarily || kind is Kind.MutedWord || kind is Kind.Hidden

    /** A few words saying why something is hidden or covered. */
    val name: String
        get() = when (val kind = kind) {
            is Kind.OfLabel -> {
                val definition = kind.cause.definition
                val words = definition.locales.firstOrNull { it.lang.startsWith("en") } ?: definition.locales.firstOrNull()
                words?.name ?: BUILTIN_NAMES[definition.identifier] ?: definition.identifier
            }
            is Kind.Blocking, Kind.BlockedBy -> "Blocked"
            is Kind.Muted -> kind.list?.let { "Muted through the list “$it”" } ?: "Muted account"
            Kind.MutedTemporarily -> "Muted account"
            Kind.MutedWord -> "Muted word"
            Kind.Hidden -> "Hidden post"
        }

    companion object {
        private val BUILTIN_NAMES = mapOf(
            "porn" to "Adult content", "sexual" to "Sexually suggestive", "nudity" to "Non-sexual nudity",
            "graphic-media" to "Graphic media", "gore" to "Graphic media", "!hide" to "Hidden by moderators",
            "!warn" to "Content warning",
        )
    }
}

/** What a decision means in one place: reasons to leave it out, to cover it, to point it out. */
data class DisplayRestrictions(
    /** Whether what's covered must stay covered. */
    val noOverride: Boolean = false,
    /** Reasons to leave it out of a list altogether. */
    val filters: List<ModerationCause> = emptyList(),
    val blurs: List<ModerationCause> = emptyList(),
    val alerts: List<ModerationCause> = emptyList(),
    val informs: List<ModerationCause> = emptyList(),
) {
    val isEmpty: Boolean get() = filters.isEmpty() && blurs.isEmpty() && alerts.isEmpty() && informs.isEmpty()
}

/** Every reason found for one thing, before asking what they mean in a given place. */
class ModerationDecision internal constructor(val author: String?, viewer: String?) {
    /** Whether it's the account looking's own: mutes and hiding never apply to oneself. */
    val isMe: Boolean = author != null && author == viewer

    var causes: List<ModerationCause> = emptyList()
        private set

    internal fun merged(vararg others: ModerationDecision?): ModerationDecision {
        val merged = ModerationDecision(author, if (isMe) author else null)
        merged.causes = causes + others.flatMap { it?.causes ?: emptyList() }
        return merged
    }

    internal fun downgraded(): ModerationDecision {
        val copy = ModerationDecision(author, if (isMe) author else null)
        copy.causes = causes.map { it.copy(downgraded = true) }
        return copy
    }

    private fun add(kind: ModerationCause.Kind, priority: Int) {
        causes = causes + ModerationCause(kind, priority)
    }

    internal fun considerHidden() = add(ModerationCause.Kind.Hidden, 6)

    internal fun considerBlocking(list: String?) {
        if (!isMe) add(ModerationCause.Kind.Blocking(list), 3)
    }

    internal fun considerBlockedBy() {
        if (!isMe) add(ModerationCause.Kind.BlockedBy, 4)
    }

    internal fun considerMute(list: String?) {
        if (!isMe) add(ModerationCause.Kind.Muted(list), 6)
    }

    internal fun considerTemporaryMute(options: ModerationOptions) {
        if (!isMe && author != null && author in options.preferences.temporaryMutes) add(ModerationCause.Kind.MutedTemporarily, 6)
    }

    internal fun considerMutedWord() = add(ModerationCause.Kind.MutedWord, 6)

    internal fun considerLabels(labels: List<Label>, target: LabelTarget, options: ModerationOptions) {
        for (label in labels) considerLabel(label, target, options)
    }

    internal fun considerLabel(label: Label, target: LabelTarget, options: ModerationOptions) {
        val preferences = options.preferences
        // What the label means: its service's own kind if it defines one, else Bluesky's.
        val found = if (LabelDefinition.isCustom(label.`val`)) options.definitions[label.src]?.get(label.`val`) else null
        val definition = found ?: LabelDefinition.builtins[label.`val`] ?: return

        // Only for people signed out, and someone's signed in.
        if (LabelFlag.UNAUTHENTICATED_ONLY in definition.flags && options.viewer != null) return

        val adultOnly = LabelFlag.ADULT_ONLY in definition.flags
        val selfApplied = label.src == author
        var byLabeler: Map<String, LabelPreference>? = null
        if (selfApplied) {
            // Not one an author may put on themselves.
            if (LabelFlag.NO_SELF in definition.flags) return
        } else {
            // From a service that isn't subscribed to.
            byLabeler = preferences.preferencesByLabeler[label.src] ?: return
        }

        val adultOff = adultOnly && !preferences.adultContentEnabled
        val preference = when {
            LabelFlag.NO_CONFIGURABLE in definition.flags -> definition.defaultPreference
            adultOff -> LabelPreference.HIDE
            else -> byLabeler?.get(label.`val`) ?: preferences.globalLabelPreferences[label.`val`] ?: definition.defaultPreference
        }
        if (preference == LabelPreference.IGNORE) return

        val behavior = definition.behavior[target] ?: emptyMap()
        val noOverride = LabelFlag.NO_OVERRIDE in definition.flags || adultOff
        val priority = when {
            noOverride -> 1
            preference == LabelPreference.HIDE -> 2
            behavior[DisplayContext.PROFILE_VIEW] == ModerationAction.BLUR || behavior[DisplayContext.CONTENT_VIEW] == ModerationAction.BLUR -> 5
            behavior[DisplayContext.CONTENT_LIST] == ModerationAction.BLUR || behavior[DisplayContext.CONTENT_MEDIA] == ModerationAction.BLUR -> 7
            else -> 8
        }
        add(
            ModerationCause.Kind.OfLabel(
                ModerationCause.LabelCause(
                    source = if (selfApplied) null else label.src,
                    label = label, definition = definition, target = target, preference = preference,
                    behavior = behavior, noOverride = noOverride,
                )
            ),
            priority,
        )
    }

    /** What this decision means for showing its subject in `context`. */
    fun restrictions(context: DisplayContext): DisplayRestrictions {
        var noOverride = false
        val filters = mutableListOf<ModerationCause>()
        val blurs = mutableListOf<ModerationCause>()
        val alerts = mutableListOf<ModerationCause>()
        val informs = mutableListOf<ModerationCause>()
        val inList = context == DisplayContext.PROFILE_LIST || context == DisplayContext.CONTENT_LIST
        fun act(action: ModerationAction?, cause: ModerationCause, strict: Boolean = false) {
            if (cause.downgraded) return
            when (action) {
                ModerationAction.BLUR -> {
                    noOverride = noOverride || strict
                    blurs += cause
                }
                ModerationAction.ALERT -> alerts += cause
                ModerationAction.INFORM -> informs += cause
                null -> Unit
            }
        }
        for (cause in causes) {
            when (val kind = cause.kind) {
                is ModerationCause.Kind.OfLabel -> {
                    val label = kind.cause
                    if (label.preference == LabelPreference.HIDE && !isMe) {
                        if (context == DisplayContext.PROFILE_LIST && label.target == LabelTarget.ACCOUNT) filters += cause
                        else if (context == DisplayContext.CONTENT_LIST && label.target != LabelTarget.PROFILE) filters += cause
                    }
                    act(label.behavior[context], cause, label.noOverride && !isMe)
                }
                is ModerationCause.Kind.Muted, ModerationCause.Kind.MutedTemporarily -> {
                    if (inList) filters += cause
                    act(MUTE_BEHAVIOR[context], cause)
                }
                ModerationCause.Kind.MutedWord -> {
                    if (context == DisplayContext.CONTENT_LIST) filters += cause
                    act(WORD_BEHAVIOR[context], cause)
                }
                ModerationCause.Kind.Hidden -> {
                    if (inList) filters += cause
                    act(HIDE_BEHAVIOR[context], cause)
                }
                is ModerationCause.Kind.Blocking, ModerationCause.Kind.BlockedBy -> {
                    if (inList) filters += cause
                    act(BLOCK_BEHAVIOR[context], cause, true)
                }
            }
        }
        // By priority, and as found among equals.
        fun sorted(found: List<ModerationCause>) = found.withIndex().sortedWith(compareBy({ it.value.priority }, { it.index })).map { it.value }
        return DisplayRestrictions(noOverride, sorted(filters), sorted(blurs), sorted(alerts), sorted(informs))
    }

    private companion object {
        val BLOCK_BEHAVIOR: Behavior = mapOf(
            DisplayContext.PROFILE_LIST to ModerationAction.BLUR, DisplayContext.PROFILE_VIEW to ModerationAction.ALERT,
            DisplayContext.PROFILE_MEDIA to ModerationAction.BLUR, DisplayContext.CONTENT_LIST to ModerationAction.BLUR,
            DisplayContext.CONTENT_VIEW to ModerationAction.BLUR,
        )
        val MUTE_BEHAVIOR: Behavior = mapOf(
            DisplayContext.PROFILE_LIST to ModerationAction.INFORM, DisplayContext.PROFILE_VIEW to ModerationAction.ALERT,
            DisplayContext.CONTENT_LIST to ModerationAction.BLUR, DisplayContext.CONTENT_VIEW to ModerationAction.INFORM,
        )
        val WORD_BEHAVIOR: Behavior = mapOf(DisplayContext.CONTENT_LIST to ModerationAction.BLUR, DisplayContext.CONTENT_VIEW to ModerationAction.BLUR)
        val HIDE_BEHAVIOR: Behavior = mapOf(DisplayContext.CONTENT_LIST to ModerationAction.BLUR, DisplayContext.CONTENT_VIEW to ModerationAction.BLUR)
    }
}

/** Deciding how posts and people are shown, by someone's settings. A port of @atcute/bluesky-moderation, which the web app uses. */
object Moderation {
    /** Someone, as an account: mutes, blocks, and the labels on them. */
    fun decide(profile: ProfileBasic, options: ModerationOptions): ModerationDecision {
        val decision = ModerationDecision(profile.did, options.viewer)
        profile.viewer?.let { viewer ->
            if (viewer.muted) decision.considerMute(viewer.mutedByList)
            if (viewer.blocking != null) decision.considerBlocking(viewer.blockingByList)
            if (viewer.blockedBy) decision.considerBlockedBy()
        }
        decision.considerTemporaryMute(options)
        for (label in profile.labels) {
            // On the profile record, it's about the profile; anywhere else, the whole account.
            val onProfile = label.uri.endsWith("/app.bsky.actor.profile/self")
            val target = if (!onProfile || label.`val` == "!no-unauthenticated") LabelTarget.ACCOUNT else LabelTarget.PROFILE
            decision.considerLabel(label, target, options)
        }
        return decision
    }

    /** A post: its own labels, hiding and muted words, then its author's, then what it quotes. */
    fun decide(post: PostView, options: ModerationOptions): ModerationDecision {
        val decision = ModerationDecision(post.author.did, options.viewer)
        decision.considerLabels(post.labels, LabelTarget.CONTENT, options)
        if (isHidden(post.uri, post.embed?.quote, options)) decision.considerHidden()
        if (!decision.isMe && options.preferences.keywordFilters.isNotEmpty() &&
            mutedWord(post.record, post.embed, post.author, options) != null
        ) decision.considerMutedWord()
        return decision.merged(decide(post.author, options), post.embed?.quote?.let { decideQuote(it, options) }?.downgraded())
    }

    /** A post by its labels and its author alone: quick, for a whole thread at once, its words not looked through. */
    internal fun byLabels(post: PostView, options: ModerationOptions): ModerationDecision {
        val decision = ModerationDecision(post.author.did, options.viewer)
        decision.considerLabels(post.labels, LabelTarget.CONTENT, options)
        return decision.merged(decide(post.author, options))
    }

    /** A quoted post, shown as a card inside another: as a post of its own would be decided. */
    fun decide(quoted: Embed.QuotedPost, options: ModerationOptions): ModerationDecision {
        val decision = ModerationDecision(quoted.author.did, options.viewer)
        decision.considerLabels(quoted.labels, LabelTarget.CONTENT, options)
        val inner = quoted.embeds.firstOrNull()
        if (isHidden(quoted.uri, inner?.quote, options)) decision.considerHidden()
        if (!decision.isMe && options.preferences.keywordFilters.isNotEmpty() &&
            mutedWord(quoted.record, inner, quoted.author, options) != null
        ) decision.considerMutedWord()
        return decision.merged(decide(quoted.author, options))
    }

    /** What a post quotes, as far as it bears on the post quoting it. */
    private fun decideQuote(quote: Embed.Quote, options: ModerationOptions): ModerationDecision? = when (quote) {
        is Embed.Quote.Post -> {
            val decision = ModerationDecision(quote.post.author.did, options.viewer)
            decision.considerLabels(quote.post.labels, LabelTarget.CONTENT, options)
            decision.merged(decide(quote.post.author, options))
        }
        is Embed.Quote.Blocked -> {
            val decision = ModerationDecision(quote.did, options.viewer)
            if (quote.viewer?.muted == true) decision.considerMute(quote.viewer.mutedByList)
            if (quote.viewer?.blocking != null) decision.considerBlocking(quote.viewer.blockingByList)
            if (quote.viewer?.blockedBy == true) decision.considerBlockedBy()
            decision
        }
        // A feed, list or starter pack shared bears on the post no more than a link would.
        else -> null
    }

    private fun isHidden(uri: String, quote: Embed.Quote?, options: ModerationOptions): Boolean {
        val hidden = options.preferences.hiddenPosts
        if (hidden.isEmpty()) return false
        if (uri in hidden) return true
        return quote is Embed.Quote.Post && quote.post.uri in hidden
    }

    /**
     * The first muted word found in a post: in its text and tags, its pictures' descriptions, its link's card, or the post,
     * feed, list or starter pack it quotes.
     */
    private fun mutedWord(record: PostRecord, embed: Embed?, author: ProfileBasic, options: ModerationOptions): KeywordFilter? {
        val filters = options.preferences.keywordFilters
        return KeywordFilter.match(filters, record.text, record.allTags, author) ?: mutedWord(embed, author, filters)
    }

    private fun mutedWord(embed: Embed?, author: ProfileBasic, filters: List<KeywordFilter>): KeywordFilter? {
        embed ?: return null
        when (val media = embed.media) {
            is Embed.Link -> KeywordFilter.match(filters, "${media.external.title} ${media.external.description}", author = author)?.let { return it }
            is Embed.Images -> for (image in media.images.filter { it.alt.isNotEmpty() }) {
                KeywordFilter.match(filters, image.alt, author = author)?.let { return it }
            }
            is Embed.Video -> media.video.alt?.takeIf { it.isNotEmpty() }?.let { alt ->
                KeywordFilter.match(filters, alt, author = author)?.let { return it }
            }
            else -> Unit
        }
        return when (val quote = embed.quote) {
            is Embed.Quote.Post -> KeywordFilter.match(filters, quote.post.record.text, quote.post.record.allTags, quote.post.author)
                ?: mutedWord(quote.post.embeds.firstOrNull(), quote.post.author, filters)
            // A feed, list or starter pack shared: in its name and words, as said by who made it.
            is Embed.Quote.Feed -> KeywordFilter.match(filters, "${quote.feed.displayName} ${quote.feed.description ?: ""}", author = quote.feed.creator)
            is Embed.Quote.List -> KeywordFilter.match(filters, "${quote.list.name} ${quote.list.description ?: ""}", author = quote.list.creator)
            is Embed.Quote.StarterPack -> KeywordFilter.match(filters, "${quote.pack.name} ${quote.pack.description ?: ""}", author = quote.pack.creator)
            is Embed.Quote.Blocked, is Embed.Quote.Unavailable, is Embed.Quote.Other, null -> null
        }
    }

    /** Whether someone's picture is withheld, wherever it'd be shown: labelled, say, with what the account has covered or hidden. */
    fun hidesPicture(who: ProfileBasic, options: ModerationOptions): Boolean = hidesPicture(decide(who, options))

    internal fun hidesPicture(who: ModerationDecision): Boolean {
        val shown = who.restrictions(DisplayContext.PROFILE_MEDIA)
        return shown.blurs.isNotEmpty() || shown.filters.isNotEmpty()
    }
}

/** A word or tag someone has muted: what's looked for, where, from whom, and until when. */
class KeywordFilter(preference: Preference) {
    val id: String? = preference.id
    val expiresAt: Instant? = preference.expiresAt?.let(ATProtoDate::parse)

    /** Looked for in a post's text (and so its tags too). */
    val appliesToContent: Boolean = "content" in preference.targets

    /** Looked for in a post's tags. */
    val appliesToTags: Boolean = "tag" in preference.targets

    /** Not looked for in posts by people followed. */
    val excludesFollowing: Boolean = preference.actorTarget == "exclude-following"
    private val expression: Pattern? = expression(preference.value)

    /** A muted word as preferences keep it (`app.bsky.actor.defs#mutedWord`). */
    data class Preference(
        val id: String? = null,
        val value: String,
        val targets: List<String> = listOf("content"),
        val actorTarget: String? = null,
        val expiresAt: String? = null,
    ) {
        companion object {
            fun read(body: JsonObject) = Preference(
                body.str("id"), body.need("value"), body.strings("targets") ?: throw Malformed("targets"),
                body.str("actorTarget"), body.str("expiresAt"),
            )
        }
    }

    fun matches(text: String): Boolean = expression?.matcher(text)?.find() ?: false

    companion object {
        /**
         * A word looked for anywhere in a text, whatever its case; as a whole word where it starts or ends with a
         * letter, a digit or an underscore, so "cat" isn't found in "category". Spaces in it stand for any run of them.
         */
        private fun expression(value: String): Pattern? {
            val trimmed = value.trim()
            // Nothing to look for is never found, rather than found everywhere.
            if (trimmed.isEmpty()) return null
            fun isWord(c: Char?) = c != null && c.code < 128 && (c.isLetterOrDigit() || c == '_')
            val source = StringBuilder()
            if (isWord(trimmed.first())) source.append("(?<![A-Za-z0-9_])")
            source.append(trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString("\\s+") { Pattern.quote(it) })
            if (isWord(trimmed.last())) source.append("(?![A-Za-z0-9_])")
            return runCatching { pattern(source.toString(), Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE) }.getOrNull()
        }

        /** The first of some muted words found in a text or among tags, for a post by `author`. */
        fun match(filters: List<KeywordFilter>, text: String, tags: List<String> = emptyList(), author: ProfileBasic?, now: Instant = Instant.now()): KeywordFilter? =
            filters.firstOrNull { filter ->
                if (filter.expiresAt != null && filter.expiresAt <= now) return@firstOrNull false
                if (filter.excludesFollowing && author?.viewer?.following != null) return@firstOrNull false
                // A word muted in text is muted in tags as well, not only one muted as a tag.
                if ((filter.appliesToContent || filter.appliesToTags) && tags.any(filter::matches)) return@firstOrNull true
                filter.appliesToContent && filter.matches(text)
            }
    }
}
