package social.parfait.kit

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.JsonObject

/** A conversation in Bluesky's chat (`chat.bsky.convo.defs#convoView`): who's in it, the last thing said, and how much is unread. */
data class ChatConvo(
    val id: String,
    val members: List<ProfileBasic>,
    val lastMessage: ChatMessage?,
    val muted: Boolean,
    /** A group's own name, where it's one Bluesky made as a group and it was given one. */
    val groupName: String?,
    /** Whether Bluesky has it as a group, whoever's listed in it. */
    val isGroupKind: Boolean,
    /** A group's size: how many are in it, and how many may be, where Bluesky says. */
    val memberCount: Int?,
    val memberLimit: Int?,
    /** A request, from someone the account doesn't follow, until it's accepted or answered. */
    val isRequest: Boolean,
    val unreadCount: Int,
) {
    /** The people in it besides the account looking. */
    fun others(me: String): List<ProfileBasic> = members.filter { it.did != me }

    /** What it's called: a group's name, or the people in it. */
    fun title(me: String): String {
        groupName?.let { return it }
        val others = others(me)
        return if (others.isEmpty()) "Just you" else others.joinToString(", ") { it.name }
    }

    /** Whether it has more than one other person in it, so messages need their sender. */
    fun isGroup(me: String): Boolean = isGroupKind || others(me).size > 1

    /** The last thing said, in a line: "You:" before your own, and in a group, whose it was. */
    fun preview(me: String): String {
        val last = lastMessage ?: return "No messages yet"
        if (last.isDeleted) return last.line
        if (last.sender == me) return "You: ${last.line}"
        if (isGroup(me)) members.firstOrNull { it.did == last.sender }?.let { return "${it.name}: ${last.line}" }
        return last.line
    }

    /** Whether it's a request someone sent the account: they've written and it hasn't yet. */
    fun awaitsAnswer(me: String): Boolean = isRequest && (lastMessage?.let { it.sender != me } ?: false)

    /** Whether it counts as unread: never when muted, or with someone the account has muted. */
    fun isUnread(me: String): Boolean {
        if (unreadCount <= 0 || muted) return false
        val others = others(me)
        return !(others.size == 1 && others[0].viewer?.muted == true)
    }

    companion object {
        fun read(body: JsonObject): ChatConvo {
            val kind = body.obj("kind")
            val isGroup = kind?.lexiconType == "chat.bsky.convo.defs#groupConvo"
            val name = kind?.str("name")?.trim()
            return ChatConvo(
                id = body.need("id"),
                members = body.arr("members").lenient(ProfileBasic::read),
                lastMessage = body.obj("lastMessage")?.let { runCatching { ChatMessage.read(it) }.getOrNull() },
                muted = body.bool("muted") ?: false,
                groupName = name?.takeIf { isGroup && it.isNotEmpty() },
                isGroupKind = isGroup,
                memberCount = if (isGroup) kind.int("memberCount") else null,
                memberLimit = if (isGroup) kind.int("memberLimit") else null,
                isRequest = body.str("status") == "request",
                unreadCount = body.int("unreadCount") ?: 0,
            )
        }
    }
}

/** A message (`chat.bsky.convo.defs#messageView`), or the place of one since deleted. */
data class ChatMessage(
    val id: String,
    val sender: String,
    val sentAt: Instant,
    val text: String,
    val facets: List<Facet>? = null,
    /** A post sent with it, or alone. */
    val embed: Embed? = null,
    val reactions: List<Reaction> = emptyList(),
    val isDeleted: Boolean = false,
    /** What it answers, if it's a reply to another message. */
    val answers: Answered? = null,
) {
    /** The message a reply answers, as the reply carries it: whose, and a line of it. From before the account joined a group, nothing in it. */
    data class Answered(val id: String, val sender: String?, val line: String)

    data class Reaction(val value: String, val sender: String) {
        companion object {
            fun read(body: JsonObject) = Reaction(body.need("value"), body.needObject("sender").need("did"))
        }
    }

    /** As a reply to it would carry it. */
    val answered: Answered get() = Answered(id, sender, line)

    /** In a line, for a list: its words, or what stands in for them. */
    val line: String
        get() {
            if (isDeleted) return "Deleted message"
            val words = text.replace(Regex("\\s+"), " ").trim()
            if (words.isNotEmpty()) return words
            return if (embed == null) "" else "Shared a post"
        }

    /** Its reactions, one per emoji in the order they were first used: and who. */
    val reactionGroups: List<Pair<String, List<String>>>
        get() = reactions.groupBy { it.value }.map { (value, each) -> value to each.map { it.sender } }

    companion object {
        /** What a message says as it's sent, its links written as Markdown as their own words: to know it by when it comes back. */
        internal suspend fun said(text: String): String = Compose.richText(Compose.trimmed(text), formatting = false) { null }.first

        fun read(body: JsonObject): ChatMessage {
            val replyTo = body["replyTo"]
            val answers = when {
                replyTo == null -> null
                // One that can't be read as a message: from before the account joined, most likely.
                else -> replyTo.asObject()?.let { runCatching { read(it) }.getOrNull() }?.answered
                    ?: Answered("", null, "A message from before you joined")
            }
            return ChatMessage(
                id = body.need("id"),
                sender = body.needObject("sender").need("did"),
                sentAt = body.date("sentAt") ?: throw Malformed("sentAt"),
                text = body.str("text") ?: "",
                facets = body.arr("facets")?.let { array -> runCatching { array.map { Facet.read(it.asObject()!!) } }.getOrNull() },
                embed = body.obj("embed")?.let { runCatching { Embed.read(it) }.getOrNull() },
                reactions = body.arr("reactions").lenient(Reaction::read),
                isDeleted = body.lexiconType == "chat.bsky.convo.defs#deletedMessageView",
                answers = answers,
            )
        }
    }
}

/**
 * Something that happened in one of an account's conversations, as Bluesky's chat log has it (`chat.bsky.convo.getLog`):
 * a message come or deleted, a reaction added or taken back, a message or the whole conversation read, a conversation
 * begun, accepted, left or muted.
 */
data class ChatLog(
    /** What happened; none for a kind not known here, passed over. */
    val kind: Kind?,
    val convo: String,
    /** The message it was about, as it is after. */
    val message: ChatMessage? = null,
) {
    enum class Kind(val rawValue: String) {
        BEGIN_CONVO("logBeginConvo"), ACCEPT_CONVO("logAcceptConvo"), LEAVE_CONVO("logLeaveConvo"), MUTE_CONVO("logMuteConvo"),
        UNMUTE_CONVO("logUnmuteConvo"), CREATE_MESSAGE("logCreateMessage"), DELETE_MESSAGE("logDeleteMessage"),
        READ_MESSAGE("logReadMessage"), ADD_REACTION("logAddReaction"), REMOVE_REACTION("logRemoveReaction"),

        /** The whole conversation read, here or elsewhere: its dot goes out. */
        READ_CONVO("logReadConvo"),
    }

    companion object {
        fun read(body: JsonObject) = ChatLog(
            kind = body.lexiconType?.substringAfterLast('#')?.let { name -> Kind.entries.firstOrNull { it.rawValue == name } },
            convo = body.need("convoId"),
            message = body.obj("message")?.let { runCatching { ChatMessage.read(it) }.getOrNull() },
        )
    }
}

/** How a conversation's messages are laid out to be read. */
object ChatLayout {
    /** One message as it's shown among the others: the first of its day, and the first and last of a run from one person. */
    data class Placed(val message: ChatMessage, val startsDay: Boolean, val startsRun: Boolean, val endsRun: Boolean) {
        val id: String get() = message.id
    }

    /** How long apart two messages from one person can be and still read as one group. */
    private val together = Duration.ofMinutes(5)

    /** Messages, oldest first, each with where it falls in its day and its run. */
    fun place(messages: List<ChatMessage>, zone: ZoneId = ZoneId.systemDefault()): List<Placed> {
        fun day(at: Instant) = at.atZone(zone).toLocalDate()
        fun joined(a: ChatMessage, b: ChatMessage) =
            a.sender == b.sender && Duration.between(a.sentAt, b.sentAt).abs() < together && day(a.sentAt) == day(b.sentAt)
        return messages.mapIndexed { index, message ->
            val before = messages.getOrNull(index - 1)
            val after = messages.getOrNull(index + 1)
            Placed(
                message,
                startsDay = before?.let { day(it.sentAt) != day(message.sentAt) } ?: true,
                startsRun = before?.let { !joined(it, message) } ?: true,
                endsRun = after?.let { !joined(message, it) } ?: true,
            )
        }
    }

    /**
     * The line above a day's messages: Today and Yesterday, the weekday for the rest of the past week, then the date, as the
     * place the phone's set to writes one (`pattern`, given what's to be in it).
     */
    fun day(
        date: Instant, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault(),
        pattern: (String) -> String = { if ('y' in it) "d MMMM yyyy" else "d MMMM" },
    ): String {
        val day: LocalDate = date.atZone(zone).toLocalDate()
        val today: LocalDate = now.atZone(zone).toLocalDate()
        if (day == today) return "Today"
        if (day == today.minusDays(1)) return "Yesterday"
        if (ChronoUnit.DAYS.between(day, today) in 0..6) return day.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
        return DateTimeFormatter.ofPattern(pattern(if (day.year == today.year) "dMMMM" else "dMMMMy"), locale).format(day)
    }
}

/** Its chat service, as an account's server is asked to forward chat to it. */
const val CHAT_PROXY = "did:web:api.bsky.chat#bsky_chat"

/** Chat as an account: through its own server to Bluesky's chat service. */
fun XrpcClient.Companion.chat(session: OAuthSession): XrpcClient = XrpcClient(session, CHAT_PROXY)

/** The account's conversations, most recent first: those accepted, or the requests. */
suspend fun XrpcClient.conversations(requests: Boolean = false, cursor: String? = null): Pair<List<ChatConvo>, String?> {
    val page = query("chat.bsky.convo.listConvos", "limit" to 50, "cursor" to cursor, "status" to if (requests) "request" else "accepted")
    return page.arr("convos").lenient(ChatConvo::read) to page.str("cursor")
}

suspend fun XrpcClient.conversation(id: String): ChatConvo = ChatConvo.read(query("chat.bsky.convo.getConvo", "convoId" to id).needObject("convo"))

/** What's happened in the account's conversations since `cursor`, oldest first, and where to ask from next. */
suspend fun XrpcClient.chatLog(cursor: String? = null): Pair<List<ChatLog>, String?> {
    val page = query("chat.bsky.convo.getLog", "cursor" to cursor)
    return page.arr("logs").lenient(ChatLog::read) to page.str("cursor")
}

/** Whether someone can be written to though their settings alone would say not: Bluesky's answer. */
suspend fun XrpcClient.canChat(did: String): Boolean = query("chat.bsky.convo.getConvoAvailability", "members" to listOf(did)).bool("canChat") ?: false

/** The conversation with someone: the one already there, or a new one, empty until something's written. */
suspend fun XrpcClient.conversationWith(did: String): ChatConvo =
    ChatConvo.read(query("chat.bsky.convo.getConvoForMembers", "members" to listOf(did)).needObject("convo"))

/** A page of a conversation's messages, oldest first: the newest, or those before `cursor`. */
suspend fun XrpcClient.messages(convo: String, cursor: String? = null, limit: Int = 50): Pair<List<ChatMessage>, String?> =
    query("chat.bsky.convo.getMessages", "convoId" to convo, "limit" to limit, "cursor" to cursor) { page ->
        // They come newest first; system notices, which aren't messages, are left out.
        page.arr("messages").lenient(ChatMessage::read).reversed() to page.str("cursor")
    }

/**
 * Sends words to a conversation, their links, mentions and tags marked as in a post, and markdown links as their words,
 * linked, as the web sends a message; its formatting left as it's typed.
 */
suspend fun XrpcClient.send(text: String, convo: String, answering: String? = null, post: RecordRef? = null, resolver: XrpcClient = XrpcClient.guest): ChatMessage {
    val (sent, facets) = Compose.richText(Compose.trimmed(text), formatting = false) { handle ->
        quietly { resolver.didOf(handle) }
    }
    val message = json(
        "text" to sent,
        "facets" to facets.takeIf { it.isNotEmpty() }?.map { it.json },
        "embed" to post?.let { json("\$type" to "app.bsky.embed.record", "record" to it.json) },
        "replyTo" to answering?.let { json("messageId" to it) },
    )
    return ChatMessage.read(procedure("chat.bsky.convo.sendMessage", json("convoId" to convo, "message" to message), once = true))
}

/** A message being sent, and what tells it from the others should it have gone though no answer came for it. */
class OutgoingMessage(
    /** As typed. */
    val words: String,
    /** As it goes out, links written as Markdown as their own words. */
    private val said: String,
    private val since: Instant,
    /** The messages here before it, by id. */
    private val known: Set<String>,
) {
    /** Whether this is it, come back: the phone's clock and Bluesky's needn't agree to the second. */
    fun isIt(message: ChatMessage, me: String): Boolean =
        message.sender == me && message.id !in known && message.text == said && message.sentAt > since.minusSeconds(60)

    companion object {
        suspend fun of(words: String, known: Set<String>, since: Instant = Instant.now()) = OutgoingMessage(words, ChatMessage.said(words), since, known)
    }
}

/**
 * Sends a message once: when no answer comes back it may have gone all the same, so it's looked for, then and before it's
 * sent `again`, rather than said twice.
 */
suspend fun XrpcClient.sendOnce(
    message: OutgoingMessage, convo: String, me: String, again: Boolean, answering: String? = null, post: RecordRef? = null, resolver: XrpcClient = XrpcClient.guest,
): ChatMessage {
    suspend fun look() = messages(convo).first.lastOrNull { message.isIt(it, me) }
    if (again) look()?.let { return it }
    return try {
        send(message.words, convo, answering, post, resolver)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        // Refused outright, or never on its way: it didn't go.
        if (failure is XrpcError && failure.status in 400..499 || failure.neverLeft) throw failure
        quietly { look() } ?: throw failure
    }
}

/** Words that couldn't be sent, back in the field they were written in: before anything typed there since. */
class ReturnedWords {
    /** What's been put back, while it's still at the field's start: the next goes after it. */
    private var returned = ""

    /** Something else sent: what's in the field from now on is new. */
    fun forget() {
        returned = ""
    }

    /** What the field should hold, with words put back into what's `typed`. */
    fun into(typed: String, words: String): String {
        val already = returned.takeIf { it.isNotEmpty() && (typed == it || typed.startsWith(it + "\n")) }.orEmpty()
        val since = Compose.trimmed(typed.drop(already.length))
        returned = if (already.isEmpty()) words else "$already\n$words"
        return if (since.isEmpty()) returned else "$returned\n$since"
    }

    companion object {
        /** What's left of what's `typed` once words put back turn out to have gone after all; null where they've been changed since. */
        fun without(typed: String, words: String): String? =
            if (typed == words || typed.startsWith(words + "\n")) Compose.trimmed(typed.drop(words.length)) else null
    }
}

/** Marks a conversation read, up to now. */
suspend fun XrpcClient.markRead(convo: String) {
    procedure("chat.bsky.convo.updateRead", json("convoId" to convo))
}

/** Accepts a message request: the conversation moves to the account's chats. */
suspend fun XrpcClient.accept(convo: String) {
    procedure("chat.bsky.convo.acceptConvo", json("convoId" to convo))
}

/** Mutes a conversation, or unmutes it: no notifications from it, and it never counts as unread. */
suspend fun XrpcClient.setConvoMuted(muted: Boolean, convo: String) {
    procedure(if (muted) "chat.bsky.convo.muteConvo" else "chat.bsky.convo.unmuteConvo", json("convoId" to convo))
}

/** Leaves a conversation: gone from the account's chats, its messages with it. Declining a request is leaving it. */
suspend fun XrpcClient.leave(convo: String) {
    procedure("chat.bsky.convo.leaveConvo", json("convoId" to convo))
}

/** Reacts to a message with an emoji, or takes that reaction back: the message as it is after. */
suspend fun XrpcClient.react(value: String, message: String, convo: String, remove: Boolean = false): ChatMessage = ChatMessage.read(
    procedure(
        if (remove) "chat.bsky.convo.removeReaction" else "chat.bsky.convo.addReaction",
        json("convoId" to convo, "messageId" to message, "value" to value),
    ).needObject("message")
)

/** Someone in a group chat, as its member list has them: and whether they run it. */
data class GroupMember(val who: ProfileBasic, val isOwner: Boolean) {
    val id: String get() = who.did

    companion object {
        fun read(body: JsonObject): GroupMember {
            val kind = body.obj("kind")
            return GroupMember(ProfileBasic.read(body), kind?.lexiconType == "chat.bsky.actor.defs#groupConvoMember" && kind.str("role") == "owner")
        }
    }
}

/** Everyone in a group chat, whoever runs it first, read a page at a time as Bluesky gives them. */
suspend fun XrpcClient.groupMembers(convo: String): List<GroupMember> {
    val found = mutableListOf<GroupMember>()
    var cursor: String? = null
    repeat(10) {
        val page = query("chat.bsky.convo.getConvoMembers", "convoId" to convo, "limit" to 100, "cursor" to cursor)
        val members = page.arr("members").lenient(GroupMember::read)
        found += members
        cursor = page.str("cursor")
        if (cursor == null || members.isEmpty()) return found.sortedBy { if (it.isOwner) 0 else 1 }
    }
    // Stable: whoever runs it first, everyone else as Bluesky lists them.
    return found.sortedBy { if (it.isOwner) 0 else 1 }
}
