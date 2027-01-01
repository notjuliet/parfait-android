package social.parfait.kit

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** A label on a post or an account: what it says (`val`), who says so (`src`), and of what. */
data class Label(
    /** Who applied it, by DID: a moderation service, or the author themselves. */
    val src: String,
    /** What it's on, by address: a post, a profile, or an account as a whole. */
    val uri: String,
    val `val`: String,
    /** When it stops applying, if it does. */
    val exp: String? = null,
) {
    companion object {
        fun read(body: JsonObject) = Label(body.need("src"), body.need("uri"), body.need("val"), body.str("exp"))
    }
}

/** What a label is on, as far as how it's acted on goes. */
enum class LabelTarget {
    /** An account's content: a post. */
    CONTENT,

    /** An account's profile: its picture, name and bio. */
    PROFILE,

    /** The account as a whole: its content and its profile. */
    ACCOUNT,
}

/** Where something is being shown. */
enum class DisplayContext {
    /** A post opened on its own. */
    CONTENT_VIEW,

    /** The pictures or video in a post. */
    CONTENT_MEDIA,

    /** A post in a feed or list. */
    CONTENT_LIST,

    /** A profile opened on its own. */
    PROFILE_VIEW,

    /** Someone's picture or banner. */
    PROFILE_MEDIA,

    /** Someone's name or bio. */
    PROFILE_BIO,

    /** Someone in a list of people. */
    PROFILE_LIST,
}

/** What's done about it there. */
enum class ModerationAction { BLUR, ALERT, INFORM }

/** How someone has chosen to see a label. */
enum class LabelPreference {
    IGNORE, WARN, HIDE;

    val rawValue: String get() = name.lowercase()

    companion object {
        fun of(value: String?): LabelPreference? = entries.firstOrNull { it.rawValue == value }
    }
}

enum class LabelFlag {
    /** Uncovering isn't allowed. */
    NO_OVERRIDE,

    /** Can't be set to anything else. */
    NO_CONFIGURABLE,

    /** An author can't put it on themselves. */
    NO_SELF,

    /** Only for those who've turned adult content on. */
    ADULT_ONLY,

    /** Only applies to people not signed in. */
    UNAUTHENTICATED_ONLY,
}

enum class BlurLevel {
    NONE,

    /** Only the media in the content. */
    MEDIA,

    /** The whole content. */
    CONTENT,

    /** Profile and content, for certain. */
    FORCED,
}

enum class SeverityLevel { NONE, INFORM, ALERT }

/** What's done in each place something is shown. */
typealias Behavior = Map<DisplayContext, ModerationAction>

/** A kind of label, as how it's acted on: Bluesky's own kinds, and each moderation service's. */
data class LabelDefinition(
    val identifier: String,
    val defaultPreference: LabelPreference,
    val blur: BlurLevel,
    val severity: SeverityLevel,
    val flags: Set<LabelFlag>,
    val behavior: Map<LabelTarget, Behavior>,
    val locales: List<Locale>,
) {
    /**
     * What it does when it's on, short of having what's labelled left out, in Bluesky's words: covers it or warns of it, or
     * only marks it. Nothing for one that does neither, which is only ever off or left out.
     */
    val shownAs: String?
        get() = when {
            blur != BlurLevel.NONE || severity == SeverityLevel.ALERT -> "Warn"
            severity == SeverityLevel.INFORM -> "Show badge"
            else -> null
        }

    /** Its name and what it's for, in one language, in its service's words. */
    @Serializable
    data class Locale(val lang: String, val name: String, val description: String)

    /** A kind of label as a moderation service describes it (`com.atproto.label.defs#labelValueDefinition`). */
    @Serializable
    data class Described(
        val identifier: String,
        val severity: String,
        val blurs: String,
        val defaultSetting: String? = null,
        val adultOnly: Boolean? = null,
        val locales: List<Locale> = emptyList(),
    ) {
        companion object {
            fun read(body: JsonObject) = Described(
                body.need("identifier"), body.need("severity"), body.need("blurs"), body.str("defaultSetting"),
                body.bool("adultOnly"),
                body.arr("locales")?.map { element ->
                    val locale = element.asObject() ?: throw Malformed("locale")
                    Locale(locale.need("lang"), locale.need("name"), locale.need("description"))
                } ?: emptyList(),
            )
        }
    }

    companion object {
        /** What a label does where, from how much it covers and how loudly it's pointed out. */
        fun behavior(blur: BlurLevel, severity: SeverityLevel, flags: Set<LabelFlag>): Map<LabelTarget, Behavior> {
            val adult = LabelFlag.ADULT_ONLY in flags
            val notice = when (severity) {
                SeverityLevel.ALERT -> ModerationAction.ALERT
                SeverityLevel.INFORM -> ModerationAction.INFORM
                SeverityLevel.NONE -> null
            }
            // A place with nothing to do there is left out.
            fun places(vararg pairs: Pair<DisplayContext, ModerationAction?>): Behavior =
                pairs.mapNotNull { (place, action) -> action?.let { place to it } }.toMap()
            val blurAction = ModerationAction.BLUR
            return when (blur) {
                BlurLevel.FORCED -> mapOf(
                    LabelTarget.ACCOUNT to places(
                        DisplayContext.PROFILE_LIST to blurAction, DisplayContext.PROFILE_VIEW to blurAction,
                        DisplayContext.PROFILE_MEDIA to blurAction, DisplayContext.PROFILE_BIO to blurAction,
                        DisplayContext.CONTENT_LIST to blurAction, DisplayContext.CONTENT_VIEW to blurAction,
                    ),
                    LabelTarget.PROFILE to places(DisplayContext.PROFILE_MEDIA to blurAction, DisplayContext.PROFILE_BIO to blurAction),
                    LabelTarget.CONTENT to places(DisplayContext.CONTENT_LIST to blurAction, DisplayContext.CONTENT_VIEW to blurAction),
                )
                BlurLevel.CONTENT -> mapOf(
                    LabelTarget.ACCOUNT to places(
                        DisplayContext.PROFILE_LIST to notice, DisplayContext.PROFILE_VIEW to notice,
                        DisplayContext.CONTENT_LIST to blurAction,
                        DisplayContext.CONTENT_VIEW to if (adult) blurAction else notice,
                    ),
                    LabelTarget.PROFILE to places(DisplayContext.PROFILE_LIST to notice, DisplayContext.PROFILE_VIEW to notice),
                    LabelTarget.CONTENT to places(
                        DisplayContext.CONTENT_LIST to blurAction, DisplayContext.CONTENT_VIEW to if (adult) blurAction else notice,
                    ),
                )
                BlurLevel.MEDIA -> mapOf(
                    LabelTarget.ACCOUNT to places(
                        DisplayContext.PROFILE_LIST to notice, DisplayContext.PROFILE_VIEW to notice, DisplayContext.PROFILE_MEDIA to blurAction,
                    ),
                    LabelTarget.PROFILE to places(
                        DisplayContext.PROFILE_LIST to notice, DisplayContext.PROFILE_VIEW to notice, DisplayContext.PROFILE_MEDIA to blurAction,
                    ),
                    LabelTarget.CONTENT to places(DisplayContext.CONTENT_MEDIA to blurAction),
                )
                BlurLevel.NONE -> mapOf(
                    LabelTarget.ACCOUNT to places(
                        DisplayContext.PROFILE_LIST to notice, DisplayContext.PROFILE_VIEW to notice,
                        DisplayContext.CONTENT_LIST to notice, DisplayContext.CONTENT_VIEW to notice,
                    ),
                    LabelTarget.PROFILE to places(DisplayContext.PROFILE_LIST to notice, DisplayContext.PROFILE_VIEW to notice),
                    LabelTarget.CONTENT to places(DisplayContext.CONTENT_LIST to notice, DisplayContext.CONTENT_VIEW to notice),
                )
            }
        }

        private fun builtin(identifier: String, preference: LabelPreference, blur: BlurLevel, severity: SeverityLevel, vararg flags: LabelFlag) =
            LabelDefinition(
                identifier, preference, blur, severity, flags.toSet(),
                // Built-in kinds act by how much they cover alone, however loud they are.
                behavior(blur, SeverityLevel.NONE, emptySet()),
                emptyList(),
            )

        /** Bluesky's own kinds, which mean the same whoever applies them. */
        val builtins: Map<String, LabelDefinition> = mapOf(
            "!hide" to builtin("!hide", LabelPreference.HIDE, BlurLevel.FORCED, SeverityLevel.ALERT, LabelFlag.NO_OVERRIDE, LabelFlag.NO_CONFIGURABLE, LabelFlag.NO_SELF),
            "!warn" to builtin("!warn", LabelPreference.WARN, BlurLevel.FORCED, SeverityLevel.NONE, LabelFlag.NO_CONFIGURABLE, LabelFlag.NO_SELF),
            "!no-unauthenticated" to builtin(
                "!no-unauthenticated", LabelPreference.HIDE, BlurLevel.FORCED, SeverityLevel.NONE,
                LabelFlag.NO_OVERRIDE, LabelFlag.NO_CONFIGURABLE, LabelFlag.UNAUTHENTICATED_ONLY,
            ),
            "porn" to builtin("porn", LabelPreference.WARN, BlurLevel.MEDIA, SeverityLevel.NONE, LabelFlag.ADULT_ONLY),
            "sexual" to builtin("sexual", LabelPreference.WARN, BlurLevel.MEDIA, SeverityLevel.NONE, LabelFlag.ADULT_ONLY),
            "graphic-media" to builtin("graphic-media", LabelPreference.WARN, BlurLevel.MEDIA, SeverityLevel.NONE, LabelFlag.ADULT_ONLY),
            "nudity" to builtin("nudity", LabelPreference.WARN, BlurLevel.MEDIA, SeverityLevel.NONE, LabelFlag.ADULT_ONLY),
        )

        /** Whether a label's value is one a moderation service may define for itself: lowercase letters and hyphens. */
        fun isCustom(value: String): Boolean = value.isNotEmpty() && value.all { it in 'a'..'z' || it == '-' }

        fun of(described: Described): LabelDefinition {
            val blur = when (described.blurs) {
                "content" -> BlurLevel.CONTENT
                "media" -> BlurLevel.MEDIA
                else -> BlurLevel.NONE
            }
            val severity = when (described.severity) {
                "alert" -> SeverityLevel.ALERT
                "inform" -> SeverityLevel.INFORM
                else -> SeverityLevel.NONE
            }
            val preference = when (described.defaultSetting) {
                "hide" -> LabelPreference.HIDE
                "ignore" -> LabelPreference.IGNORE
                else -> LabelPreference.WARN
            }
            val flags = mutableSetOf(LabelFlag.NO_SELF)
            if (described.adultOnly == true) flags += LabelFlag.ADULT_ONLY
            return LabelDefinition(described.identifier, preference, blur, severity, flags, behavior(blur, severity, flags), described.locales)
        }

        /** A moderation service's own kinds, from how it describes itself: those it both defines and lists as its values. */
        fun definitions(values: List<String>, described: List<Described>): Map<String, LabelDefinition> =
            described.filter { isCustom(it.identifier) && it.identifier in values }.associate { it.identifier to of(it) }
    }
}
