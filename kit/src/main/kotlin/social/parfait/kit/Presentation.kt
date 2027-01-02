package social.parfait.kit

import java.time.Duration
import java.time.Instant
import kotlin.math.ceil
import kotlinx.serialization.Serializable

/** Something covered, and whether it may be uncovered: the reason in a few words. */
data class ModerationCover(val label: String, val canUncover: Boolean)

/** A label to point out on a post rather than cover or hide it for. */
data class LabelBadge(
    val id: String,
    val name: String,
    /** Pointed out strongly, as a warning, rather than just noted. */
    val alert: Boolean,
    /** On the author's account as a whole, not on the post itself. */
    val onAccount: Boolean,
    /** The labeler that put it there, by DID; none for the author's own. */
    val labeler: String? = null,
    /** What it's for, in the labeler's words. */
    val description: String? = null,
    /** When it stops applying, if it does. */
    val expires: Instant? = null,
) {
    /** How long until it stops applying, as the web says it: "26 days left", "3 hours left". */
    fun left(now: Instant = Instant.now()): String? {
        val expires = expires ?: return null
        val left = Duration.between(now, expires).toMillis() / 1000.0
        if (left <= 0) return "ended"
        val hours = ceil(left / 3600).toInt()
        if (hours < 24) return "$hours hour${if (hours == 1) "" else "s"} left"
        val days = ceil(hours / 24.0).toInt()
        return "$days day${if (days == 1) "" else "s"} left"
    }
}

/**
 * How a post is shown in one place, by someone's settings: left out, folded away behind its reason, its media
 * covered, its author's picture withheld, and what's pointed out on it.
 */
data class PostModeration(
    /** Left out of feeds altogether. */
    val isFiltered: Boolean,
    /** Folded away where it's kept anyway (a thread, its author's profile): why. */
    val fold: ModerationCover?,
    /** Its pictures or video covered: why. */
    val media: ModerationCover?,
    val hidesAvatar: Boolean,
    /** The labels to point out under its byline: the post's own, and warnings on its author. */
    val badges: List<LabelBadge>,
    /**
     * The rest of the labels on its author's account, only noted: on their picture, as the web and the iOS app mark them,
     * rather than spelled out under every post of theirs.
     */
    val authorBadges: List<LabelBadge> = emptyList(),
) {
    companion object {
        /**
         * @param asked Whether the post is somewhere it was asked for: its author's own profile, say. What the
         *   account's own choices would fold (a mute, a muted word, a post it hid) is then shown at once.
         */
        fun of(post: PostView, options: ModerationOptions, context: DisplayContext = DisplayContext.CONTENT_LIST, asked: Boolean = false): PostModeration {
            val decision = Moderation.decide(post, options)
            val shown = decision.restrictions(context)
            // Causes that come from a quoted post fold only the quote's card. A label that would leave a post out
            // of a feed doesn't fold it where it was asked for: what it covers is its media. Mutes, muted words and
            // hidden posts still fold it. Among others' replies it's kept out as well (see [hiding]).
            val own = (shown.filters.filter { it.label == null } + shown.blurs).filter { !it.downgraded && !(asked && it.isOwnChoice) }
            val content = decision.restrictions(DisplayContext.CONTENT_VIEW)
            val all = labelBadges(listOf(content.alerts to true, content.informs to false))
            return PostModeration(
                isFiltered = decision.restrictions(DisplayContext.CONTENT_LIST).filters.isNotEmpty(),
                fold = own.firstOrNull()?.let { ModerationCover(it.name, !shown.noOverride) },
                media = mediaCover(decision),
                hidesAvatar = Moderation.hidesPicture(post.author, options),
                badges = all.filter { it.alert || !it.onAccount },
                authorBadges = all.filter { !it.alert && it.onAccount },
            )
        }

        /**
         * Why a post isn't to be shown among others in a thread, as in a feed: a label the account has set to hide, on it or
         * on its author, whatever else the label would cover. None where there's no such label.
         */
        fun hiding(post: PostView, options: ModerationOptions): ModerationCover? {
            if (post.labels.isEmpty() && post.author.labels.isEmpty()) return null
            val shown = Moderation.byLabels(post, options).restrictions(DisplayContext.CONTENT_LIST)
            return shown.filters.firstOrNull { it.label != null }?.let { ModerationCover(it.name, !shown.noOverride) }
        }

        /** A quoted post, as the card it's shown as inside another. */
        fun of(quoted: Embed.QuotedPost, options: ModerationOptions): PostModeration {
            val decision = Moderation.decide(quoted, options)
            val shown = decision.restrictions(DisplayContext.CONTENT_LIST)
            // A card is folded for anything that would keep the post out of a feed, labels included.
            val cause = shown.filters.firstOrNull() ?: shown.blurs.firstOrNull()
            return PostModeration(
                isFiltered = shown.filters.isNotEmpty(),
                fold = cause?.let { ModerationCover(it.name, !shown.noOverride) },
                media = mediaCover(decision),
                hidesAvatar = Moderation.hidesPicture(quoted.author, options),
                badges = emptyList(),
            )
        }

        private fun mediaCover(decision: ModerationDecision): ModerationCover? {
            val shown = decision.restrictions(DisplayContext.CONTENT_MEDIA)
            return shown.blurs.firstOrNull()?.let { ModerationCover(it.name, !shown.noOverride) }
        }

    }
}

/** The labels among some causes, warnings first, each once, as chips: on a post, or on someone's profile. */
private fun labelBadges(groups: List<Pair<List<ModerationCause>, Boolean>>): List<LabelBadge> {
    val badges = mutableListOf<LabelBadge>()
    for ((causes, alert) in groups) {
        for (cause in causes.filter { !it.downgraded }) {
            val label = cause.label ?: continue
            val id = "${label.source ?: "self"} ${label.definition.identifier}"
            if (badges.any { it.id == id }) continue
            val words = label.definition.locales.firstOrNull { it.lang.startsWith("en") } ?: label.definition.locales.firstOrNull()
            badges += LabelBadge(
                id, cause.name, alert, label.target != LabelTarget.CONTENT, label.source,
                words?.description?.takeIf { it.isNotEmpty() },
                label.label.exp?.let(ATProtoDate::parse),
            )
        }
    }
    return badges
}

/**
 * How someone's profile is shown: their picture and banner withheld, what's pointed out about them, and whether there's a block.
 * What's said about them that isn't a label is in notices; labels are badges, as on a post.
 */
data class ProfileModeration(
    val hidesPictures: Boolean,
    /** What's said about them besides labels, a mute for one: in a few words each. */
    val notices: List<String>,
    val isBlocked: Boolean,
    /** The labels on them, to show as chips: warnings first, each once. */
    val badges: List<LabelBadge> = emptyList(),
) {
    companion object {
        fun of(profile: ProfileBasic, options: ModerationOptions): ProfileModeration {
            val decision = Moderation.decide(profile, options)
            val shown = decision.restrictions(DisplayContext.PROFILE_VIEW)
            // A block's said in full where their posts would be, whose it is: not as a notice too.
            val causes = (shown.blurs + shown.alerts + shown.informs)
                .filter { it.kind !is ModerationCause.Kind.Blocking && it.kind !is ModerationCause.Kind.BlockedBy }
            return ProfileModeration(
                hidesPictures = Moderation.hidesPicture(decision),
                notices = causes.filter { it.label == null }.map { it.name }.distinct(),
                isBlocked = decision.causes.any { it.kind is ModerationCause.Kind.Blocking || it.kind is ModerationCause.Kind.BlockedBy },
                badges = labelBadges(listOf(shown.blurs to true, shown.alerts to true, shown.informs to false)),
            )
        }
    }
}

/** Reporting a post or an account to Bluesky's moderators, as Bluesky's app does. */
object Reporting {
    sealed interface Subject {
        data class Post(val uri: String, val cid: String) : Subject
        data class Account(val did: String) : Subject
    }

    /** A moderation service an account subscribes to, as far as reports go: who, and what it says it takes. */
    @Serializable
    data class Service(
        val did: String,
        val name: String,
        val avatar: String? = null,
        val subjectTypes: List<String>?,
        val subjectCollections: List<String>?,
        val reasonTypes: List<String>?,
    )

    /** Somewhere a report can go: a service, with the reason as it takes it. */
    data class Target(val did: String, val name: String, val reasonType: String)

    data class Reason(val value: String, val label: String)
    data class Group(val id: String, val label: String, val about: String, val reasons: List<Reason>)

    /** The longest note a report takes. */
    const val MAX_NOTE = 2000

    /** The older, broader reason a newer one falls under, as every service knows them. */
    private val OLDER = mapOf(
        "misleading" to "Misleading", "harassment" to "Rude", "violence" to "Violation", "sexual" to "Sexual",
        "child" to "Violation", "self-harm" to "Violation", "rules" to "Violation", "other" to "Other",
    )

    internal fun older(reason: String): String {
        if (reason == "tools.ozone.report.defs#reasonMisleadingSpam") return "com.atproto.moderation.defs#reasonSpam"
        val group = groups.firstOrNull { group -> group.reasons.any { it.value == reason } }?.id ?: "other"
        return "com.atproto.moderation.defs#reason${OLDER[group] ?: "Other"}"
    }

    /**
     * Where a report can go, as the web has it (its lib/reports.ts reportTargets): Bluesky first, always, then each
     * service subscribed to that takes reports about this kind of thing, for this reason, newer or older.
     */
    fun targets(services: List<Service>, subject: Subject, reason: String): List<Target> {
        val bluesky = Target(Bluesky.LABELER, "Bluesky", reason)
        val (kind, collection) = when (subject) {
            is Subject.Post -> "record" to "app.bsky.feed.post"
            is Subject.Account -> "account" to null
        }
        val others = services.mapNotNull { service ->
            if (service.did == Bluesky.LABELER) return@mapNotNull null
            if (service.subjectTypes != null && kind !in service.subjectTypes) return@mapNotNull null
            if (collection != null && service.subjectCollections != null && collection !in service.subjectCollections) return@mapNotNull null
            val takes = service.reasonTypes
            val reasonType = if (takes?.contains(reason) == true) reason else older(reason)
            if (takes != null && reasonType !in takes) return@mapNotNull null
            Target(service.did, service.name, reasonType)
        }
        return listOf(bluesky) + others
    }

    private fun r(name: String, label: String) = Reason("tools.ozone.report.defs#reason$name", label)

    /** The kinds of report, each with what it covers, as Bluesky's moderators sort them. */
    val groups: List<Group> = listOf(
        Group("misleading", "Spam or misleading", "Spam, scams, fake accounts, or false information", listOf(
            r("MisleadingSpam", "Spam"), r("MisleadingScam", "Scam"), r("MisleadingBot", "Fake account or bot"),
            r("MisleadingImpersonation", "Impersonation"), r("MisleadingElections", "False information about elections"),
            r("MisleadingOther", "Something else misleading"),
        )),
        Group("harassment", "Harassment or hate", "Trolling, targeted abuse, hate speech, or doxxing", listOf(
            r("HarassmentTroll", "Trolling"), r("HarassmentTargeted", "Targeted harassment"),
            r("HarassmentHateSpeech", "Hate speech"), r("HarassmentDoxxing", "Sharing someone's private information"),
            r("HarassmentOther", "Something else abusive"),
        )),
        Group("violence", "Violence", "Threats, graphic violence, or extremism", listOf(
            r("ViolenceThreats", "Threats or incitement"), r("ViolenceGraphicContent", "Graphic violence"),
            r("ViolenceGlorification", "Glorifying violence"), r("ViolenceExtremistContent", "Extremist content"),
            r("ViolenceTrafficking", "Human trafficking"), r("ViolenceAnimal", "Animal cruelty"),
            r("ViolenceOther", "Something else violent"),
        )),
        Group("sexual", "Adult content", "Unlabelled, non-consensual, or abusive sexual content", listOf(
            r("SexualUnlabeled", "Adult content without a warning"), r("SexualNCII", "Intimate images shared without consent"),
            r("SexualDeepfake", "Sexual deepfake"), r("SexualAbuseContent", "Sexual abuse"),
            r("SexualAnimal", "Sexual content involving animals"), r("SexualOther", "Something else sexual"),
        )),
        Group("child", "Child safety", "Anything that puts a minor at risk", listOf(
            r("ChildSafetyCSAM", "Child sexual abuse material"), r("ChildSafetyGroom", "Grooming or predatory behaviour"),
            r("ChildSafetyPrivacy", "A minor's private information"), r("ChildSafetyHarassment", "Harassment of a minor"),
            r("ChildSafetyOther", "Something else"),
        )),
        Group("self-harm", "Self-harm", "Encouraging self-harm, eating disorders, or dangerous acts", listOf(
            r("SelfHarmContent", "Encouraging self-harm or suicide"), r("SelfHarmED", "Encouraging eating disorders"),
            r("SelfHarmStunts", "Dangerous challenges or stunts"), r("SelfHarmSubstances", "Dangerous drug use"),
            r("SelfHarmOther", "Something else"),
        )),
        Group("rules", "Breaking Bluesky's rules", "Selling banned goods, hacking, or evading a ban", listOf(
            r("RuleProhibitedSales", "Selling banned goods or services"), r("RuleSiteSecurity", "Hacking or phishing"),
            r("RuleBanEvasion", "Evading a ban"), r("RuleOther", "Breaking another rule"),
        )),
        Group("other", "Something else", "Anything not covered above", listOf(r("Other", "Something else"))),
    )
}
