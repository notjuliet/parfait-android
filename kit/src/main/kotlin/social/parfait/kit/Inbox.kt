package social.parfait.kit

import java.nio.ByteBuffer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Base64
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** What parfait's Worker on parfait.social says when it says nothing: too many asked for, not set up, or failed. */
sealed class WorkerFailure(message: String) : Exception(message) {
    class TooMany(what: String) : WorkerFailure("Too many $what asked for just now.")
    class NotSetUp(what: String) : WorkerFailure("${what.replaceFirstChar { it.uppercase() }} aren't available just now.")
    class Failed(message: String) : WorkerFailure(message)
}

private fun HttpAnswer.checked(what: String, failed: String): HttpAnswer = when (status) {
    200 -> this
    429 -> throw WorkerFailure.TooMany(what)
    503 -> throw WorkerFailure.NotSetUp(what)
    else -> throw WorkerFailure.Failed(failed)
}

/**
 * Posts translated by parfait, with Claude, through its Worker on parfait.social, as the web app has them: a post by its
 * address (`/api/translate`), or a thread its author wrote as one, by its first post's (`/api/translate-thread`). Only an
 * address is sent, never text: the Worker looks the post up itself, keeps each translation, and asks visitors to go easy.
 */
object Translation {
    internal const val SERVICE = "https://parfait.social/api/"

    private suspend fun ask(path: String, uri: String, lang: String, http: OkHttpClient): JsonObject {
        val url = "$SERVICE$path".toHttpUrl().newBuilder().addQueryParameter("uri", uri).addQueryParameter("to", lang).build()
        val answer = http.send(Request.Builder().url(url).build()).checked("translations", "Couldn't translate.")
        return runCatching { ParfaitJson.parseToJsonElement(answer.text) as? JsonObject }.getOrNull() ?: throw WorkerFailure.Failed("Couldn't translate.")
    }

    /** A post's words in `lang` (as the phone names it: "fr", "pt-BR"). */
    suspend fun post(uri: String, lang: String, http: OkHttpClient = Http.client): String =
        ask("translate", uri, lang, http).str("text") ?: throw WorkerFailure.Failed("Couldn't translate.")

    /** A thread's posts in `lang` at once, from its first post: each that came back, by its address. */
    suspend fun thread(uri: String, lang: String, http: OkHttpClient = Http.client): Map<String, String> =
        ask("translate-thread", uri, lang, http).arr("posts").lenient { it.need("uri") to it.need("text") }.distinctBy { it.first }.toMap()

    /**
     * A post's mentions, links and hashtags, found again in its translation, as the web finds them (its post-text.tsx):
     * each is looked for there by what it said, and is what it was in the post. The longest first, so #France🇫🇷 isn't
     * taken for #France; each place taken once; a whole word only, so #photo isn't the start of #photography. A hashtag
     * the translation changed all the same is still one, as the composer finds them. By UTF-8 byte.
     */
    fun facets(translated: String, original: String, facets: List<Facet>?): List<Facet> {
        val bytes = original.encodeToByteArray()
        val found = mutableListOf<Triple<Int, Int, List<Facet.Feature>>>()
        fun free(start: Int, end: Int) = found.all { end <= it.first || start >= it.second }
        val written = (facets ?: emptyList()).withIndex().mapNotNull { (index, facet) ->
            val start = facet.index.byteStart
            val end = facet.index.byteEnd
            if (start < 0 || end > bytes.size || start >= end) return@mapNotNull null
            val text = runCatching { Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes, start, end - start)).toString() }.getOrNull()
                ?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            Triple(index, facet, text)
        }
            // Longest first, by length as the web counts it (UTF-16), and as they came among the same.
            .sortedWith(compareByDescending<Triple<Int, Facet, String>> { it.third.length }.thenBy { it.first })
        for ((_, facet, text) in written) {
            var from = 0
            while (from <= translated.length - text.length) {
                val at = translated.indexOf(text, from)
                if (at < 0) break
                val end = at + text.length
                if (!continuesWord(translated, end) && free(at, end)) {
                    found += Triple(at, end, facet.features)
                    break
                }
                from = at + 1
            }
        }
        for (tag in Written.tags(translated)) if (free(tag.start, tag.end)) found += Triple(tag.start, tag.end, listOf(tag.feature))
        return found.sortedBy { it.first }.map { (start, end, features) ->
            Facet(Facet.ByteSlice(utf8Length(translated, 0, start), utf8Length(translated, 0, end)), features)
        }
    }

    /** Whether what follows a place would carry on a word: a letter, a number or an underscore, read as the one UTF-16 unit there. */
    private fun continuesWord(text: String, index: Int): Boolean {
        if (index >= text.length) return false
        val unit = text[index]
        if (unit.isSurrogate()) return false
        return when (Character.getType(unit).toByte()) {
            Character.UPPERCASE_LETTER, Character.LOWERCASE_LETTER, Character.TITLECASE_LETTER, Character.MODIFIER_LETTER,
            Character.OTHER_LETTER, Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER -> true
            else -> unit == '_'
        }
    }
}

/**
 * A picture described for its alt text while a post's being written, as the web does: by parfait, with Claude, through
 * its Worker (`POST /api/describe`). The picture's made small first (by the app: a JPEG, at most 1024 across, on white),
 * and the post's words go with it to help. What comes back is a draft of a description, for whoever's writing to check.
 */
object AltText {
    internal const val SERVICE = "https://parfait.social/api/describe"
    internal const val POSTED_SERVICE = "https://parfait.social/api/describe-posted"

    /** Plenty to describe a picture by, at a fraction of what a full-size one costs to send. */
    const val MAX_SIDE = 1024

    /** A description of a picture (already made small, as a JPEG), written in `lang`, the post's words and those it replies to given to help. */
    suspend fun describe(small: ByteArray, lang: String, post: String? = null, replyTo: String? = null, http: OkHttpClient = Http.client): String {
        val body = json(
            "image" to Base64.getEncoder().encodeToString(small), "type" to "image/jpeg", "lang" to lang,
            "post" to post?.let(Compose::trimmed)?.takeIf { it.isNotEmpty() }?.take(3000),
            "replyTo" to replyTo?.let(Compose::trimmed)?.takeIf { it.isNotEmpty() }?.take(3000),
        )
        val request = Request.Builder().url(SERVICE).post(body.toString().toRequestBody("application/json".toMediaType())).build()
        return text(http.send(request))
    }

    /** A picture someone posted without alt text, described for whoever's looking, in `lang`: only the post's address and which picture are sent. */
    suspend fun describePosted(post: String, index: Int, lang: String, http: OkHttpClient = Http.client): String {
        val url = POSTED_SERVICE.toHttpUrl().newBuilder()
            .addQueryParameter("uri", post).addQueryParameter("index", index.toString()).addQueryParameter("to", lang).build()
        return text(http.send(Request.Builder().url(url).build()))
    }

    /** What parfait's Worker said, or why it said nothing. */
    internal fun text(answer: HttpAnswer): String {
        answer.checked("descriptions", "Couldn't describe it.")
        val text = runCatching { (ParfaitJson.parseToJsonElement(answer.text) as? JsonObject)?.str("text")?.trim() }.getOrNull()
        return text?.takeIf { it.isNotEmpty() } ?: throw WorkerFailure.Failed("Couldn't describe it.")
    }
}

// Labelers

/** A moderation service as its profile shows it: who runs it, and the labels it gives, each with its name and what it's for. */
data class LabelerDetails(val creator: ProfileBasic, val labels: List<LabelDefinition.Described>)

/** The most labelers that can be subscribed to besides Bluesky's, as Bluesky's app allows. */
object Labelers {
    const val MOST = 20
}

/** Its name and what it's for, in English if it has them so. */
val LabelDefinition.Described.words: LabelDefinition.Locale?
    get() = locales.firstOrNull { it.lang.startsWith("en") } ?: locales.firstOrNull()

/** A labeler, with its labels: those only it uses itself (`!`-led) left out. */
suspend fun XrpcClient.labeler(did: String): LabelerDetails? {
    val view = query("app.bsky.labeler.getServices", "dids" to listOf(did), "detailed" to true).arr("views").lenient { it }.firstOrNull() ?: return null
    val labels = view.obj("policies")?.arr("labelValueDefinitions").lenient(LabelDefinition.Described::read).filter { !it.identifier.startsWith("!") }
    return LabelerDetails(ProfileBasic.read(view.needObject("creator")), labels)
}

/** Who runs each of some labelers, in the order asked. */
suspend fun XrpcClient.labelerCreators(dids: List<String>): List<ProfileBasic> {
    if (dids.isEmpty()) return emptyList()
    val found = query("app.bsky.labeler.getServices", "dids" to dids).arr("views").lenient { ProfileBasic.read(it.needObject("creator")) }
    return dids.mapNotNull { did -> found.firstOrNull { it.did == did } }
}

// The moderation inbox

/**
 * The account's moderation inbox, as Bluesky's moderation service keeps it, as the web shows it: the reports it's made and
 * what came of them; what's been done to its posts or account, and appealing it; and its standing. Asked through the
 * account's own server (see [reporting]). Bluesky's only: other labelers keep no inbox.
 */
object ModInbox {
    /** The inbox's sections, as Bluesky marks each read. */
    enum class Section(val rawValue: String) { REPORTS("reports"), SUBJECTS("subjects"), ACCOUNT_STATUS("accountStatus") }

    /** Something reported, or of the account's: a post, an account, or a message. */
    sealed interface Subject {
        data class Post(val uri: String, val cid: String) : Subject
        data class Record(val uri: String, val cid: String) : Subject
        data class Account(val did: String) : Subject
        data object Message : Subject
        data object Other : Subject

        val stored: JsonObject?
            get() = when (this) {
                is Post -> json("\$type" to "com.atproto.repo.strongRef", "uri" to uri, "cid" to cid)
                is Record -> json("\$type" to "com.atproto.repo.strongRef", "uri" to uri, "cid" to cid)
                is Account -> json("\$type" to "com.atproto.admin.defs#repoRef", "did" to did)
                else -> null
            }

        /** What it is, in a word. */
        val what: String
            get() = when (this) {
                is Post -> "post"
                is Record -> "record"
                is Account -> "account"
                Message -> "message"
                Other -> "item"
            }
    }

    private val until = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)

    /** Where things stand for something: labelled, removed, taken down, suspended, until when. */
    data class Enforcement(val state: String, val expiresAt: Instant?, val labels: List<String>?) {
        /** In a few words; nothing when nothing's been done. */
        val words: String?
            get() {
                val said = when (state) {
                    "labeled" -> "Labelled" + if (!labels.isNullOrEmpty()) ": " + labels.joinToString(", ") else ""
                    "removed" -> "Removed"
                    "suspended" -> "Suspended"
                    "takendown" -> "Taken down"
                    else -> return null
                }
                val expiresAt = expiresAt ?: return said
                return "$said until ${until.format(expiresAt.atZone(ZoneId.systemDefault()))}"
            }

        companion object {
            fun read(body: JsonObject) = Enforcement(body.need("state"), body.date("expiresAt"), body.strings("labels"))
        }
    }

    data class Report(
        val id: Int,
        val isRead: Boolean,
        val reasonType: String,
        val reason: String?,
        val lastActionTaken: String?,
        val subject: Subject,
        val pending: Boolean,
        val updatedAt: Instant,
    ) {
        /** What came of it, in a few words. */
        val outcome: String get() = if (pending) "Pending" else actionName(lastActionTaken) ?: "Reviewed"

        companion object {
            fun read(body: JsonObject) = Report(
                id = body.int("id") ?: throw Malformed("id"),
                isRead = body.bool("isRead") ?: true,
                reasonType = body.str("reasonType") ?: "",
                reason = body.str("reason"),
                lastActionTaken = body.str("lastActionTaken"),
                subject = subject(body.obj("subject")),
                pending = body.str("status") != "resolved",
                updatedAt = body.date("updatedAt") ?: Instant.now(),
            )
        }
    }

    /** Something of the account's that moderators acted on, and where an appeal stands. */
    data class Actioned(
        val subject: Subject,
        val enforcement: Enforcement?,
        val appeal: Appeal?,
        val canAppeal: Boolean,
        val action: Action?,
        val isRead: Boolean,
        val updatedAt: Instant,
    ) {
        val id: String get() = "$subject-${action?.id ?: 0}"

        data class Appeal(val state: String, val outcome: String?, val appealableUntil: Instant?) {
            /** Where it stands, in a few words; nothing before one's made. */
            val words: String?
                get() = when (state) {
                    "pending" -> "Appeal pending"
                    "resolved" -> if (outcome == "approved") "Appeal approved" else "Appeal denied"
                    "expired" -> "Appeal closed"
                    else -> null
                }
        }

        data class Action(val id: Int, val type: String, val reversedAt: Instant?, val policies: List<Policy>?)

        /** A rule it was found to break, and where it's written. */
        data class Policy(val key: String, val displayName: String?, val link: String?) {
            val name: String get() = displayName ?: key
        }

        /** What was done, in a few words. */
        val done: String get() = enforcement?.words ?: actionName(action?.type) ?: "Reviewed"

        companion object {
            fun read(body: JsonObject): Actioned {
                val action = body.obj("latestAction")?.let { latest ->
                    runCatching {
                        Action(
                            latest.int("id") ?: throw Malformed("id"), latest.need("type"), latest.date("reversedAt"),
                            latest.arr("policies")?.lenient { Policy(it.need("key"), it.str("displayName"), it.str("link")) },
                        )
                    }.getOrNull()
                }
                val appeal = body.obj("appeal")?.let { runCatching { Appeal(it.need("state"), it.str("outcome"), it.date("appealableUntil")) }.getOrNull() }
                val available = body.strings("availableActions") ?: emptyList()
                return Actioned(
                    subject = subject(body.obj("subject")),
                    enforcement = body.obj("enforcement")?.let { runCatching { Enforcement.read(it) }.getOrNull() },
                    appeal = appeal,
                    canAppeal = action != null && "appeal" in available && appeal?.state != "pending",
                    action = action,
                    isRead = body.bool("isRead") ?: true,
                    updatedAt = body.date("updatedAt") ?: Instant.now(),
                )
            }
        }
    }

    /** The account's standing. */
    data class Standing(val standing: String, val hasActiveStrikes: Boolean?, val enforcement: Enforcement?) {
        val words: String
            get() = when (standing) {
                "warning" -> "Strikes on your account"
                "atRisk" -> "At risk of suspension"
                else -> "Good standing"
            }

        val isGood: Boolean get() = standing != "warning" && standing != "atRisk"

        /** What's behind it, when there's anything. */
        val detail: String?
            get() = listOfNotNull(if (hasActiveStrikes == true) "Active strikes" else null, enforcement?.words).takeIf { it.isNotEmpty() }?.joinToString(" · ")

        companion object {
            fun read(body: JsonObject) = Standing(body.need("standing"), body.bool("hasActiveStrikes"), body.obj("enforcement")?.let { runCatching { Enforcement.read(it) }.getOrNull() })
        }
    }

    /** How much is new, in all and by section. */
    data class Unread(val total: Int = 0, val reports: Int? = null, val subjects: Int? = null, val accountStatus: Int? = null) {
        companion object {
            fun read(body: JsonObject) = Unread(body.int("total") ?: 0, body.int("reports"), body.int("subjects"), body.int("accountStatus"))
        }
    }

    private val known = mapOf(
        "takedown" to "Taken down", "reverseTakedown" to "Restored", "labelApplied" to "Label added", "labelRemoved" to "Label removed",
        "label" to "Labelled", "suspend" to "Suspended", "warn" to "Warning", "warning" to "Warning", "acknowledge" to "Reviewed, no action",
        "noAction" to "No action", "removed" to "Removed", "strike" to "Strike",
    )

    /** What a moderation action did, in a few words: Bluesky names them; unknown ones spelled out. */
    fun actionName(type: String?): String? {
        if (type.isNullOrEmpty()) return null
        known[type]?.let { return it }
        val words = type.replace(Regex("([a-z])([A-Z])"), "$1 $2").lowercase()
        return words.replaceFirstChar { it.uppercase() }
    }

    internal fun subject(body: JsonObject?): Subject = when (body?.lexiconType) {
        "com.atproto.repo.strongRef" -> {
            val uri = body.str("uri")
            val cid = body.str("cid")
            if (uri == null || cid == null) Subject.Other
            else if ("/app.bsky.feed.post/" in uri) Subject.Post(uri, cid) else Subject.Record(uri, cid)
        }
        "com.atproto.admin.defs#repoRef" -> body.str("did")?.let { Subject.Account(it) } ?: Subject.Other
        "chat.bsky.convo.defs#messageRef", "chat.bsky.convo.defs#convoRef" -> Subject.Message
        else -> Subject.Other
    }
}

/** A report's reason in a few words, by its full name, newer or older. */
fun Reporting.name(reasonType: String): String {
    for (group in groups) group.reasons.firstOrNull { it.value == reasonType }?.let { return it.label }
    val older = mapOf(
        "reasonSpam" to "Spam", "reasonViolation" to "Breaking the rules", "reasonMisleading" to "Misleading", "reasonSexual" to "Adult content",
        "reasonRude" to "Rude or harassing", "reasonOther" to "Something else", "reasonAppeal" to "Appeal",
    )
    return older[reasonType.substringAfterLast('#')] ?: "Something else"
}

// Asked of Bluesky's moderation service (see `reporting`).

suspend fun XrpcClient.inboxReports(cursor: String? = null): Pair<List<ModInbox.Report>, String?> {
    val page = query("tools.ozone.inbox.listReports", "sortField" to "updatedAt", "limit" to 30, "cursor" to cursor)
    val items = page.arr("reports").lenient(ModInbox.Report::read)
    return items to if (items.isEmpty()) null else page.str("cursor")
}

suspend fun XrpcClient.inboxActioned(cursor: String? = null): Pair<List<ModInbox.Actioned>, String?> {
    val page = query("tools.ozone.inbox.listActionedSubjects", "sortField" to "updatedAt", "limit" to 30, "cursor" to cursor)
    val items = page.arr("subjects").lenient(ModInbox.Actioned::read)
    return items to if (items.isEmpty()) null else page.str("cursor")
}

suspend fun XrpcClient.inboxStanding(): ModInbox.Standing = ModInbox.Standing.read(query("tools.ozone.inbox.getAccountStatus"))

suspend fun XrpcClient.inboxUnread(): ModInbox.Unread = ModInbox.Unread.read(query("tools.ozone.inbox.getUnreadCount").needObject("unreadCounts"))

/** Marks sections read. */
suspend fun XrpcClient.markInboxSeen(sections: List<ModInbox.Section>) {
    procedure("tools.ozone.inbox.updateSeen", json("sections" to sections.map { it.rawValue }))
}

/** Appeals what was done to something of the account's, with a note if there's one. */
suspend fun XrpcClient.appeal(item: ModInbox.Actioned, reason: String) {
    val action = item.action ?: throw IllegalArgumentException("This can't be appealed from parfait.")
    val subject = item.subject.stored ?: throw IllegalArgumentException("This can't be appealed from parfait.")
    procedure(
        "tools.ozone.inbox.appealActionedSubject",
        json(
            "action" to json("\$type" to "tools.ozone.inbox.appealActionedSubject#actionRef", "id" to action.id),
            "subject" to subject,
            "reason" to Compose.trimmed(reason).takeIf { it.isNotEmpty() },
        ),
    )
}

/** Whether a sign-in may read the inbox: one with full access, or that asked for it by name. */
fun mayReadInbox(scope: String): Boolean =
    scope.split(" ").any { it == "transition:generic" || it.startsWith("rpc:tools.ozone.inbox.listReports") }
