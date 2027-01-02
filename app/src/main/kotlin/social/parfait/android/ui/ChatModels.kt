package social.parfait.android.ui

import android.util.Log
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import java.time.Instant
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import social.parfait.android.AccountContext
import social.parfait.android.trouble
import social.parfait.kit.ChatConvo
import social.parfait.kit.ChatLog
import social.parfait.kit.ChatMessage
import social.parfait.kit.Compose
import social.parfait.kit.LinkCard
import social.parfait.kit.OutgoingMessage
import social.parfait.kit.PostView
import social.parfait.kit.RecordRef
import social.parfait.kit.ReturnedWords
import social.parfait.kit.XrpcClient
import social.parfait.kit.XrpcError
import social.parfait.kit.accept
import social.parfait.kit.conversation
import social.parfait.kit.conversations
import social.parfait.kit.didOf
import social.parfait.kit.leave
import social.parfait.kit.markRead
import social.parfait.kit.messages
import social.parfait.kit.posts
import social.parfait.kit.quietly
import social.parfait.kit.react
import social.parfait.kit.send
import social.parfait.kit.sendOnce
import social.parfait.kit.setConvoMuted

/** One of the lists of conversations: those accepted, or the requests waiting. */
@Stable
class ConvoList(
    private val chat: XrpcClient, private val requests: Boolean,
    /** A conversation as it's been left here, or nothing once it's gone from here, whatever Bluesky says of it yet. */
    private val asLeft: (ChatConvo) -> ChatConvo?,
) {
    var convos by mutableStateOf<List<ChatConvo>>(emptyList())
        private set

    /** Whether it's been read at all: until then, having none says nothing. */
    var known by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var refreshing by mutableStateOf(false)
        private set
    var failure by mutableStateOf<String?>(null)
        private set

    /** Whether reading on from its end failed: tried again when asked. */
    var stuck by mutableStateOf(false)
        private set
    var loadingMore by mutableStateOf(false)
        private set
    private var cursor: String? = null
    private var reading = 0
    val list = LazyListState()

    /**
     * Read again from the top; `quietly`, as it's looked at every so often, without showing it's being read. Laid over
     * what's been read of it: those further down than the page goes are kept, and those it should have had, gone.
     */
    suspend fun refresh(quietly: Boolean = false) {
        val mine = ++reading
        if (!quietly) {
            refreshing = convos.isNotEmpty()
            loading = true
        }
        try {
            val (found, next) = chat.conversations(requests, null)
            if (mine != reading) return
            val fresh = found.map { it.id }.toSet()
            val oldest = found.lastOrNull()?.lastMessage?.sentAt
            val further = if (next == null) emptyList() else convos.filter {
                val last = it.lastMessage?.sentAt
                // With nothing to tell when it was last written in, it can't be told gone.
                it.id !in fresh && (oldest == null || last == null || last < oldest)
            }
            if (further.isEmpty()) cursor = next
            convos = (found + further).mapNotNull(asLeft)
            known = true
            failure = null
            stuck = false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("parfait", "chats not loaded", error)
            if (mine == reading && (!quietly || !known)) failure = trouble(error, "Couldn't load your chats.")
        } finally {
            if (!quietly || mine == reading) {
                loading = false
                refreshing = false
            }
        }
    }

    suspend fun more() {
        val at = cursor ?: return
        if (loadingMore) return
        loadingMore = true
        stuck = false
        try {
            val (found, next) = chat.conversations(requests, at)
            // Read again from the top meanwhile: that one goes on from elsewhere.
            if (cursor != at) return
            val have = convos.map { it.id }.toSet()
            convos = convos + found.filter { it.id !in have }.mapNotNull(asLeft)
            cursor = next.takeIf { found.isNotEmpty() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            stuck = true
        } finally {
            loadingMore = false
        }
    }

    /** What's been done here since shown in it. */
    fun tidy() {
        convos = convos.mapNotNull(asLeft)
    }
}

/**
 * An account's conversations, as the iOS app keeps them: those it has, and requests from people it doesn't follow, apart;
 * and how many have something unread, for the dot. What's done to one shows wherever it's listed at once.
 */
@Stable
class ChatsState(private val chat: XrpcClient, private val me: String) {
    enum class Section(val title: String) {
        CHATS("Chats"), REQUESTS("Requests");

        val icon: ImageVector get() = if (this == CHATS) Icons.SectionChats else Icons.SectionRequests
    }

    var section by mutableStateOf(Section.CHATS)

    // Conversations left from here, requests taken, those muted or not, and how far each was read, by id.
    private val gone = mutableSetOf<String>()
    private val taken = mutableSetOf<String>()
    private val muted = mutableMapOf<String, Boolean>()
    private val read = mutableMapOf<String, String?>()

    val lists = Section.entries.associateWith { section ->
        ConvoList(chat, section == Section.REQUESTS) { convo ->
            when {
                convo.id in gone || (section == Section.REQUESTS && convo.id in taken) -> null
                else -> convo.copy(
                    muted = muted[convo.id] ?: convo.muted,
                    unreadCount = if (convo.id in read && read[convo.id] == convo.lastMessage?.id) 0 else convo.unreadCount,
                )
            }
        }
    }

    /** How many conversations have something unread, requests included, muted ones left out. */
    val unread: Int by derivedStateOf { lists.values.sumOf { list -> list.convos.count { it.isUnread(me) } } }

    /** Read again, both, without showing it. */
    suspend fun check() = coroutineScope { for (each in lists.values) launch { each.refresh(quietly = true) } }

    private fun tidy() = lists.values.forEach(ConvoList::tidy)

    /** A conversation as the lists have it now, if they do. */
    fun listed(id: String): ChatConvo? = lists.values.firstNotNullOfOrNull { list -> list.convos.firstOrNull { it.id == id } }

    /** A conversation was read here: no longer counted, before Bluesky says so. */
    fun noteRead(id: String) {
        read[id] = listed(id)?.lastMessage?.id
        tidy()
    }

    /** A request taken from here, by accepting or by answering it. */
    fun noteAccepted(id: String) {
        taken += id
        tidy()
    }

    /** Mutes a conversation, or unmutes it: at once, and back if Bluesky refuses. Whether it did. */
    suspend fun setMuted(on: Boolean, convo: ChatConvo): Boolean {
        val before = convo.muted
        muted[convo.id] = on
        tidy()
        if (done { chat.setConvoMuted(on, convo.id) }) return true
        muted[convo.id] = before
        tidy()
        return false
    }

    /** Leaves a conversation, or declines a request, which is the same. Whether it's gone. */
    suspend fun leave(id: String): Boolean {
        if (!done { chat.leave(id) }) return false
        gone += id
        tidy()
        return true
    }

    /** Accepts a request: it moves to the account's chats, as replying to it would. Whether it did. */
    suspend fun accept(id: String): Boolean {
        if (!done { chat.accept(id) }) return false
        noteAccepted(id)
        check()
        return true
    }

    private suspend fun done(act: suspend () -> Unit): Boolean = try {
        act()
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Log.w("parfait", "chat not changed", failure)
        false
    }
}

/**
 * One conversation being read and written in, as the iOS app keeps one: its messages, oldest first, kept up to date
 * while it's open; messages on their way out, shown already; what's being typed, and what it answers.
 */
@Stable
class ConversationState(val id: String, private val account: AccountContext) {
    companion object {
        /** The most characters in a message, as Bluesky takes them. */
        const val MOST = 1000
    }

    private val chat = account.chat
    private val chats = account.chats
    private val me = account.did
    var convo by mutableStateOf<ChatConvo?>(null)
        private set
    var messages by mutableStateOf<List<ChatMessage>>(emptyList())
        private set

    /** Messages on their way out, shown already, by the id each has meanwhile. */
    var pending by mutableStateOf<List<ChatMessage>>(emptyList())
        private set
    var failure by mutableStateOf<String?>(null)
        private set

    /** What's being typed: at most [MOST] characters to a message. */
    val box = TextFieldState()
    val typed: String get() = box.text.toString()
    var answering by mutableStateOf<ChatMessage?>(null)

    /** Leaving it, or declining it while it's a request, being asked about first, as the iOS app asks. */
    var askingToLeave by mutableStateOf(false)

    /** A message being reacted to with an emoji picked from the keyboard's own, rather than one of the few offered. */
    var reactingTo by mutableStateOf<ChatMessage?>(null)

    /**
     * The post a Bluesky post link in what's written points at, once read: attached to the message while the link's still
     * there, as the web and the iOS app attach it. A link whose post was declined isn't attached again while it's there.
     */
    private var linked by mutableStateOf<Pair<String, PostView>?>(null)
    var declined by mutableStateOf<String?>(null)

    /** The link in what's written that a post might be attached for. */
    val postLink: String? get() = Compose.firstLink(typed)?.takeIf { LinkCard.postLink(it) != null }

    /** The post to attach: only while its link is still in what's written, and wanted. */
    val attaching: PostView? get() = linked?.takeIf { (link, _) -> link != declined && Compose.firstLink(typed) == link }?.second

    /** Reads the post a link in what's written points at, once for each link. */
    suspend fun lookUpLinked() {
        val link = postLink ?: return
        if (linked?.first == link) return
        val (actor, key) = LinkCard.postLink(link) ?: return
        val bluesky = account.client
        val post = quietly { bluesky.posts(listOf("at://${bluesky.didOf(actor)}/app.bsky.feed.post/$key")).firstOrNull() } ?: return
        if (postLink == link) linked = link to post
    }

    /** Whether there's something of yours in it that'd be lost with it: words typed, or on their way. */
    val hasYours: Boolean get() = !left && (typed.isNotBlank() || pending.isNotEmpty())

    /** Left from here: its page goes. */
    var left by mutableStateOf(false)
        private set
    private var cursor: String? = null
    private var loadingOlder = false
    val list = LazyListState()

    /**
     * The newest page, laid over what's here: older ones read before are kept, and those come since it was asked for.
     * `quietly`, to catch up with anything missed, a failure not said. Read, as it's on screen.
     */
    suspend fun load(quietly: Boolean = false) {
        val chat = chat ?: return
        if (!quietly) failure = null
        try {
            // Shown together, once both are in: the conversation alone would read as one with nothing said in it.
            val (found, page) = coroutineScope {
                val asked = async { convo ?: chat.conversation(id) }
                chat.messages(id).let { asked.await() to it }
            }
            val (said, next) = page
            val newest = messages.lastOrNull()?.id
            val fresh = said.map { it.id }.toSet()
            val others = messages.filter { it.id !in fresh }
            val before = others.filter { old -> said.firstOrNull()?.let { old.sentAt < it.sentAt } ?: true }
            val since = others.filter { new -> said.lastOrNull()?.let { new.sentAt > it.sentAt } ?: false }
            // More said since than a page holds: what's here doesn't join up with it any more, so it goes on from the page.
            val apart = before.isNotEmpty() && next != null && messages.none { it.id in fresh }
            if (convo == null) convo = found
            messages = if (apart) said + since else before + said + since
            if (apart || (cursor == null && before.isEmpty())) cursor = next
            failure = null
            noticeArrived()
            if (!quietly || said.lastOrNull()?.id != newest) markRead()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("parfait", "conversation not loaded", error)
            if (!quietly) failure = trouble(error, "Couldn't load this chat.")
        }
    }

    private fun markRead() {
        chats?.noteRead(id)
        account.scope.launch { quietly { chat?.markRead(id) } }
    }

    /** What the log says happened here: messages come or deleted, reactions added or taken back. */
    fun apply(logs: List<ChatLog>) {
        var arrived = false
        for (log in logs) {
            if (log.convo != id) continue
            val message = log.message ?: continue
            val at = messages.indexOfFirst { it.id == message.id }
            when (log.kind) {
                ChatLog.Kind.CREATE_MESSAGE -> if (at < 0) {
                    messages = (messages + message).sortedBy { it.sentAt }
                    if (message.sender != me) arrived = true
                }
                ChatLog.Kind.DELETE_MESSAGE -> if (at >= 0) messages = messages.toMutableList().also { it[at] = message }
                ChatLog.Kind.ADD_REACTION, ChatLog.Kind.REMOVE_REACTION ->
                    if (at >= 0) messages = messages.toMutableList().also { it[at] = it[at].copy(reactions = message.reactions) }
                else -> Unit
            }
        }
        noticeArrived()
        // Read, as it's on screen.
        if (arrived) markRead()
    }

    /** The page before the oldest shown. */
    suspend fun older() {
        val at = cursor ?: return
        if (loadingOlder) return
        loadingOlder = true
        try {
            val (found, next) = chat?.messages(id, at) ?: return
            if (cursor != at) return
            val have = messages.map { it.id }.toSet()
            messages = found.filter { it.id !in have } + messages
            cursor = next.takeIf { found.isNotEmpty() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Tried again the next time its start comes into view.
        } finally {
            loadingOlder = false
        }
    }

    // Sending

    /** Those no answer came back for: they may have gone all the same. */
    private val unanswered = mutableListOf<OutgoingMessage>()
    private val returned = ReturnedWords()

    /** One after another, in the order written, as on the web. */
    private val turns = Mutex()

    /** Sends what's typed: shown at once, and taken back, words and all, if Bluesky refuses. Carried on if its page goes. */
    fun send() {
        val words = Compose.trimmed(typed)
        if (words.isEmpty() || chat == null) return
        val answered = answering
        val attached = attaching
        val stand = ChatMessage("pending:${UUID.randomUUID()}", me, Instant.now(), words, answers = answered?.answered)
        pending = pending + stand
        box.clearText()
        returned.forget()
        answering = null
        linked = null
        declined = null
        failure = null
        account.scope.launch { turns.withLock { deliver(chat, words, answered, attached, stand) } }
    }

    private suspend fun deliver(chat: XrpcClient, words: String, answered: ChatMessage?, attached: PostView?, stand: ChatMessage) {
        // Sent before, with no answer: looked for first, so it isn't said twice.
        val last = unanswered.firstOrNull { it.words == words }
        val message = last ?: OutgoingMessage.of(words, messages.map { it.id }.toSet(), stand.sentAt)
        unanswered.remove(message)
        try {
            place(chat.sendOnce(message, id, me, again = last != null, answered?.id, attached?.let { RecordRef(it.uri, it.cid) }, account.client))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("parfait", "message not sent", error)
            if (error !is XrpcError || error.status !in 400..499) unanswered += message
            if (typed.isBlank() && answering == null) answering = answered
            box.setTextAndPlaceCursorAtEnd(returned.into(typed, words))
            failure = trouble(error, "Couldn't send the message.")
            // Come in by the log meanwhile, after all.
            noticeArrived()
        } finally {
            pending = pending.filter { it.id != stand.id }
        }
    }

    /** Bluesky's own message, in place of the one shown for it. */
    private fun place(sent: ChatMessage) {
        messages = (messages.filter { it.id != sent.id } + sent).sortedBy { it.sentAt }
        // A request answered is a request accepted, as Bluesky has it.
        if (convo?.isRequest == true) {
            convo = convo?.copy(isRequest = false)
            chats?.noteAccepted(id)
        }
    }

    /** Messages said not to have gone that have after all: their words, put back in the field, taken out of it. */
    private fun noticeArrived() {
        for (sent in unanswered.filter { sent -> messages.any { sent.isIt(it, me) } }) {
            unanswered.remove(sent)
            failure = null
            val rest = ReturnedWords.without(typed, sent.words) ?: continue
            box.setTextAndPlaceCursorAtEnd(rest)
            if (rest.isEmpty()) answering = null
        }
    }

    // What's done to it

    /** Reacts to a message with an emoji, or takes that reaction back if it's there: shown at once, and back if it fails. */
    fun react(message: ChatMessage, emoji: String, say: (String) -> Unit) {
        val chat = chat ?: return
        val mine = ChatMessage.Reaction(emoji, me)
        val had = mine in message.reactions
        fun change(to: (ChatMessage) -> ChatMessage) {
            messages = messages.map { if (it.id == message.id) to(it) else it }
        }
        change { it.copy(reactions = if (had) it.reactions - mine else it.reactions + mine) }
        account.scope.launch {
            try {
                val changed = chat.react(emoji, message.id, id, remove = had)
                change { changed }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                change { it.copy(reactions = if (had) it.reactions + mine else it.reactions - mine) }
                say(if (had) "Couldn't remove that reaction" else "Couldn't add that reaction")
            }
        }
    }

    /** Whether it's muted, as the account's lists have it now. */
    val muted: Boolean get() = chats?.listed(id)?.muted ?: (convo?.muted == true)

    suspend fun accept(say: (String) -> Unit) {
        if (chats?.accept(id) == true) convo = convo?.copy(isRequest = false) else say("Couldn't accept the request")
    }

    suspend fun setMuted(on: Boolean, say: (String) -> Unit) {
        val was = convo?.copy(muted = muted) ?: return
        if (chats?.setMuted(on, was) == true) convo = convo?.copy(muted = on) else say("Couldn't change that")
    }

    suspend fun leave(say: (String) -> Unit) {
        // Declined, for a request, as its menu has it.
        val request = convo?.awaitsAnswer(me) == true
        if (chats?.leave(id) == true) left = true else say(if (request) "Couldn't decline the request" else "Couldn't leave the chat")
    }
}
