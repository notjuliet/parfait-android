package social.parfait.android.ui

import android.content.ClipData
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Instant
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import social.parfait.android.AccountContext
import social.parfait.kit.ChatConvo
import social.parfait.kit.ChatLayout
import social.parfait.kit.ChatLog
import social.parfait.kit.ChatMessage
import social.parfait.kit.Compose
import social.parfait.kit.GroupMember
import social.parfait.kit.LinkCard
import social.parfait.kit.PostView
import social.parfait.kit.ProfileBasic
import social.parfait.kit.RecordRef
import social.parfait.kit.Route
import social.parfait.kit.XrpcClient
import social.parfait.kit.accept
import social.parfait.kit.conversation
import social.parfait.kit.conversationWith
import social.parfait.kit.conversations
import social.parfait.kit.didOf
import social.parfait.kit.groupMembers
import social.parfait.kit.leave
import social.parfait.kit.markRead
import social.parfait.kit.messages
import social.parfait.kit.posts
import social.parfait.kit.quietly
import social.parfait.kit.react
import social.parfait.kit.send
import social.parfait.kit.setConvoMuted
import social.parfait.kit.suggestPeople

// The list

/** One of the lists of conversations: those accepted, or the requests waiting. */
class ConvoList(private val requests: Boolean) {
    var convos by mutableStateOf<List<ChatConvo>>(emptyList())
        private set

    /** One of them changed here (muted, say), as Bluesky now has it. */
    fun change(id: String, to: (ChatConvo) -> ChatConvo) {
        convos = convos.map { if (it.id == id) to(it) else it }
    }

    /** One of them gone from here: left, declined, or accepted out of the requests. */
    fun forget(id: String) {
        convos = convos.filter { it.id != id }
    }
    var loading by mutableStateOf(false)
        private set
    var refreshing by mutableStateOf(false)
        private set
    var failure by mutableStateOf<String?>(null)
        private set
    var started = false
        private set
    private var cursor: String? = null
    private var ended = false
    val list = LazyListState()

    /** Read again from the top; `quietly`, as it's looked at every so often, without showing it's being read. */
    suspend fun refresh(chat: XrpcClient, quietly: Boolean = false) {
        started = true
        if (!quietly) refreshing = convos.isNotEmpty()
        loading = !quietly
        try {
            val (found, next) = chat.conversations(requests, null)
            convos = found
            cursor = next
            ended = next == null
            failure = null
        } catch (cancelled: CancellationException) {
            if (convos.isEmpty()) started = false
            throw cancelled
        } catch (error: Exception) {
            if (!quietly) failure = error.message ?: "Couldn't load your chats."
        } finally {
            loading = false
            refreshing = false
        }
    }

    suspend fun more(chat: XrpcClient) {
        val at = cursor ?: return
        if (loading || ended) return
        loading = true
        try {
            val (found, next) = chat.conversations(requests, at)
            val have = convos.map { it.id }.toSet()
            convos = convos + found.filter { it.id !in have }
            cursor = next
            ended = next == null || found.isEmpty()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        } finally {
            loading = false
        }
    }

    /** Taken out here at once: left, declined or accepted. */
    fun drop(id: String) {
        convos = convos.filter { it.id != id }
    }
}

/** The account's conversations, as the iOS app keeps them: those it has, and requests from people it doesn't follow, apart. */
class ChatsState {
    enum class Section(val title: String) {
        CHATS("Chats"), REQUESTS("Requests");

        val icon: ImageVector get() = if (this == CHATS) Icons.SectionChats else Icons.SectionRequests
    }

    var section by mutableStateOf(Section.CHATS)
    val lists = Section.entries.associateWith { ConvoList(it == Section.REQUESTS) }
}

/** How many conversations have something unread, requests included, muted ones left out: for the dot on the bar. */
fun unreadChats(convos: List<ChatConvo>, me: String): Int = convos.count { it.isUnread(me) }

/**
 * The account's conversations, most recent first, and the requests from people it doesn't follow, chosen over the bar:
 * each who it's with, the last thing said and when, a gold dot while something's unread. Looked at again every so often
 * while it's open, as Bluesky's chat can't tell apps as it happens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsScreen(state: ChatsState, actions: PostActions, bottom: Int) {
    val account = actions.account
    val chat = account.chat ?: return
    val me = account.did
    val colors = Parfait.colors
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var starting by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf<String?>(null) }
    var leaving by remember { mutableStateOf<ChatConvo?>(null) }
    val list = state.lists.getValue(state.section)
    LaunchedEffect(state, me) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            for (each in state.lists.values) if (!each.started) launch { each.refresh(chat) }
            // Read again whenever the chat log says something that changes them has happened.
            val following = account.following ?: return@repeatOnLifecycle
            following.follow(15_000) { logs ->
                if (following.changesList(logs)) launch { for (each in state.lists.values) each.refresh(chat, quietly = true) }
            }
        }
    }
    LaunchedEffect(state.lists.values.map { it.convos }) { account.chatUnread = state.lists.values.sumOf { unreadChats(it.convos, me) } }
    Box(Modifier.fillMaxSize()) {
        Refreshing(list.refreshing, { list.refresh(chat) }, atTop = { list.list.atTop() }, toTop = { list.list.animateScrollToItem(0) }) {
            LazyColumn(Modifier.fillMaxSize(), state = list.list, contentPadding = pagePadding(bottom)) {
                items(list.convos, key = { it.id }) { convo ->
                    // Each parted from the next by a line, as the iOS app's. Held, what its own page has in its menu, without
                    // opening it, which would mark it read.
                    Column {
                        Box {
                            ConvoRow(convo, me, hold = { holding = convo.id }) {
                                actions.model.push(Route.Conversation(convo.id), convo.title(me), convo.others(me).firstOrNull()?.avatar)
                            }
                            ConvoMenu(holding == convo.id, convo, me, close = { holding = null }, actions, leave = { leaving = convo }) { done ->
                                scope.launch {
                                    when (done) {
                                        ConvoDone.ACCEPT -> runCatching { chat.accept(convo.id) }
                                            .onSuccess { for (each in state.lists.values) each.refresh(chat, quietly = true) }
                                            .onFailure { actions.say("Couldn't accept it") }
                                        ConvoDone.MUTE -> runCatching { chat.setConvoMuted(!convo.muted, convo.id) }
                                            .onSuccess { list.change(convo.id) { it.copy(muted = !convo.muted) } }
                                            .onFailure { actions.say("Couldn't change that") }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = colors.line)
                    }
                }
                if (list.convos.isEmpty()) {
                    item("empty") {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            val failure = list.failure
                            when {
                                list.loading -> Waiting()
                                failure != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(failure, style = MaterialTheme.typography.bodyLarge, color = colors.faint)
                                    TextButton({ scope.launch { list.refresh(chat) } }) { Text("Try again") }
                                }
                                state.section == ChatsState.Section.REQUESTS -> Text("No requests.", style = MaterialTheme.typography.bodyLarge, color = colors.faint)
                                // None yet: a way to start one under it, as the iOS app has it.
                                else -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    Text("No conversations yet.", style = MaterialTheme.typography.bodyLarge, color = colors.faint)
                                    Text(
                                        "New chat", Modifier.clip(CircleShape).clickable(role = Role.Button) { starting = true }.padding(horizontal = 10.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.titleMedium, color = colors.goldInk,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        LaunchedEffect(list) {
            androidx.compose.runtime.snapshotFlow { (list.list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= list.list.layoutInfo.totalItemsCount - 6 }
                .collect { near -> if (near && list.convos.isNotEmpty()) list.more(chat) }
        }
        // One not read yet: news, a gold dot on their sign while another section's chosen, as the iOS app has it.
        val unreadRequest = state.lists.getValue(ChatsState.Section.REQUESTS).convos.any { it.isUnread(me) }
        Sections(
            ChatsState.Section.entries.map { it.title to it.icon },
            state.section.ordinal, { state.section = ChatsState.Section.entries[it] },
            overBar(bottom),
            news = if (unreadRequest) setOf(ChatsState.Section.REQUESTS.ordinal) else emptySet(),
        )
        // A conversation started, where the new post button is on other pages.
        Box(
            overBarEnd(bottom).size(52.dp).lifted(CircleShape, press = true)
                .clickable(onClickLabel = "New chat") { starting = true },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.NewChat, "New chat", Modifier.size(22.dp), tint = colors.ink) }
    }
    if (starting) NewChat(actions, close = { starting = false })
    // Leaving one, or declining a request, from its row: asked first, as from its own page.
    leaving?.let { convo ->
        val request = convo.isRequest
        AlertDialog(
            onDismissRequest = { leaving = null },
            title = { Text(if (request) "Decline this request?" else "Leave this conversation?") },
            text = { Text(if (request) "They aren't told." else "It goes from your chats, its messages with it. The others keep theirs.", color = colors.muted) },
            confirmButton = {
                TextButton({
                    leaving = null
                    scope.launch {
                        runCatching { chat.leave(convo.id) }
                            .onSuccess { for (each in state.lists.values) each.forget(convo.id) }
                            .onFailure { actions.say("Couldn't leave it") }
                    }
                }) { Text(if (request) "Decline" else "Leave", color = colors.live) }
            },
            dismissButton = { TextButton({ leaving = null }) { Text("Cancel") } },
            containerColor = colors.paper,
        )
    }
}

/** What's done from a conversation's row, held: accepted, or muted or unmuted. Leaving's asked about first. */
private enum class ConvoDone { ACCEPT, MUTE }

/** A conversation's row held: what its own page has in its menu, as the iOS app has it. */
@Composable
private fun ConvoMenu(open: Boolean, convo: ChatConvo, me: String, close: () -> Unit, actions: PostActions, leave: () -> Unit, done: (ConvoDone) -> Unit) {
    val others = convo.others(me)
    DropdownMenu(open, close, shape = RoundedCornerShape(18.dp), containerColor = Parfait.colors.lifted) {
        if (convo.awaitsAnswer(me)) MenuRow(Icons.Done, "Accept") { close(); done(ConvoDone.ACCEPT) }
        else MenuRow(if (convo.muted) Icons.Bell else Icons.BellOff, if (convo.muted) "Unmute" else "Mute") { close(); done(ConvoDone.MUTE) }
        if (others.size == 1 && !convo.isGroupKind) MenuRow(Icons.Person, "View profile") { close(); actions.openProfile(others[0]) }
        MenuRow(Icons.SignOut, if (convo.isRequest) "Decline" else "Leave", danger = true) { close(); leave() }
    }
}

/** Where each of a group's pictures sits, as fractions of the whole: how big, which corner, how far in, and whether ringed. */
private class GroupPlace(val size: Float, val corner: Alignment, val inset: Float, val ring: Boolean)

private val groupPlaces = mapOf(
    2 to listOf(GroupPlace(0.7f, Alignment.TopStart, 0f, false), GroupPlace(0.7f, Alignment.BottomEnd, 0f, true)),
    3 to listOf(GroupPlace(0.6f, Alignment.TopStart, 0f, false), GroupPlace(0.4f, Alignment.TopEnd, 0.02f, false), GroupPlace(0.55f, Alignment.BottomEnd, 0f, true)),
    4 to listOf(
        GroupPlace(0.6f, Alignment.TopStart, 0f, false), GroupPlace(0.4f, Alignment.TopEnd, 0.02f, false),
        GroupPlace(0.35f, Alignment.BottomStart, 0.03f, false), GroupPlace(0.55f, Alignment.BottomEnd, 0f, true),
    ),
)

/** Who a conversation's with: one person's picture, or a group's first few, overlapping. */
@Composable
private fun ConvoPicture(convo: ChatConvo, me: String, size: Int = PostSize.AVATAR) {
    val others = convo.others(me)
    if (others.size <= 1) {
        Avatar(others.firstOrNull()?.avatar, size)
        return
    }
    // Up to four, as the iOS app has them: the first largest at the top left, the next largest at the bottom right, ringed
    // in the page's colour so it reads apart from the one it overlaps, the others small in the gaps.
    val shown = others.take(4)
    val places = groupPlaces.getValue(shown.size)
    Box(Modifier.size(size.dp)) {
        for ((who, place) in shown.zip(places)) {
            val inset = (size * place.inset).dp
            Box(
                Modifier.align(place.corner).padding(inset)
                    .then(if (place.ring) Modifier.clip(CircleShape).background(Parfait.colors.paper).padding(1.5.dp) else Modifier),
            ) { Avatar(who.avatar, (size * place.size).toInt(), name = who.name) }
        }
    }
}

/** A conversation in the list: who it's with, the last thing said in a line, and when; a gold dot and its name heavier while something's unread. */
@Composable
private fun ConvoRow(convo: ChatConvo, me: String, hold: () -> Unit, open: () -> Unit) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    val unread = convo.isUnread(me)
    Row(
        Modifier.fillMaxWidth().combinedClickable(onLongClickLabel = "Conversation options", onLongClick = hold, onClick = open)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ConvoPicture(convo, me)
        Spacer(Modifier.width(PostSize.GAP.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The name and its muted sign taking what's left, the time at the end: one weight, not two sharing the room.
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        convo.title(me), Modifier.weight(1f, fill = false), style = type.titleMedium.copy(fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Medium),
                        color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (convo.muted) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.BellOff, "Muted", Modifier.size(15.dp), tint = colors.faint)
                    }
                }
                convo.lastMessage?.let {
                    Spacer(Modifier.width(8.dp))
                    Text(Ago.short(it.sentAt), style = type.bodyMedium, color = colors.faint)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    convo.preview(me), Modifier.weight(1f), style = type.bodyMedium, color = if (unread) colors.ink else colors.faint,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (unread) {
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.size(8.dp).clip(CircleShape).background(colors.gold))
                }
            }
        }
    }
}

/**
 * Starting a conversation: someone looked up by name or handle, then the conversation with them, or a new one. People who
 * don't take messages from the account are shown, but can't be picked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewChat(actions: PostActions, close: () -> Unit) {
    val account = actions.account
    val colors = Parfait.colors
    val field = rememberTextFieldState()
    val typed = field.text.toString()
    var found by remember { mutableStateOf<List<ProfileBasic>>(emptyList()) }
    // Opened to look someone up: the keyboard comes up with it.
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { quietly { focus.requestFocus() } }
    LaunchedEffect(typed) {
        if (typed.isBlank()) {
            found = emptyList()
            return@LaunchedEffect
        }
        delay(250)
        found = runCatching { account.client.suggestPeople(typed.trim().removePrefix("@"), limit = 12) }.getOrDefault(emptyList())
    }
    ModalBottomSheet(close, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)), containerColor = colors.paper) {
        Column(Modifier.fillMaxHeight().imePadding()) {
            // Who to write to, looked up in a plain capsule, as the iOS app has it.
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(44.dp).clip(CircleShape).background(colors.raised).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Search, null, Modifier.size(20.dp), tint = colors.faint)
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    field, Modifier.weight(1f).focusRequester(focus), lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.ink), cursorBrush = SolidColor(colors.gold),
                    decorator = { inner ->
                        Box {
                            if (typed.isEmpty()) Text("Who to write to", style = MaterialTheme.typography.bodyLarge, color = colors.faint)
                            inner()
                        }
                    },
                )
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                items(found.filter { it.did != account.did }, key = { it.did }) { who ->
                    val allowed = who.takesMessages(account.did)
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = allowed) {
                            close()
                            openChatWith(actions, who)
                        }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(who.avatar, PostSize.AVATAR, modifier = Modifier.alpha(if (allowed) 1f else 0.5f))
                        Spacer(Modifier.width(PostSize.GAP.dp))
                        Column(Modifier.weight(1f)) {
                            Text(who.name, style = MaterialTheme.typography.titleMedium, color = if (allowed) colors.ink else colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (allowed) "@${who.handle}" else "Doesn't take messages from you",
                                style = MaterialTheme.typography.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Opens the conversation with someone: the one there already, or a new one, empty until something's written. */
fun openChatWith(actions: PostActions, who: ProfileBasic) {
    val chat = actions.account.chat ?: return
    actions.model.act {
        runCatching { chat.conversationWith(who.did) }
            .onSuccess { convo -> actions.model.push(Route.Conversation(convo.id), who.name, who.avatar) }
            .onFailure { actions.say("@${who.handle} doesn't take messages from you") }
    }
}

// A conversation

/**
 * One conversation being read and written in, as the iOS app keeps one: its messages, oldest first, kept up to date
 * while it's open; messages on their way out, shown already; what's being typed, and what it answers.
 */
class ConversationState(val id: String) {
    var convo by mutableStateOf<ChatConvo?>(null)
        private set
    var messages by mutableStateOf<List<ChatMessage>>(emptyList())
        private set
    /** Messages on their way out, shown already, by the id each has meanwhile. */
    var pending by mutableStateOf<List<ChatMessage>>(emptyList())
        private set
    var failure by mutableStateOf<String?>(null)
        private set
    /** What's being typed: a message is at most a thousand characters, as Bluesky takes them. */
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
    suspend fun lookUpLinked(bluesky: XrpcClient) {
        val link = postLink ?: return
        if (linked?.first == link) return
        val (actor, key) = LinkCard.postLink(link) ?: return
        val post = quietly { bluesky.posts(listOf("at://${bluesky.didOf(actor)}/app.bsky.feed.post/$key")).firstOrNull() } ?: return
        if (postLink == link) linked = link to post
    }
    var left by mutableStateOf(false)
        private set
    private var cursor: String? = null
    private var ended = false
    private var loadingOlder = false
    val list = LazyListState()

    suspend fun load(chat: XrpcClient) {
        try {
            // Shown together, once both are in: the conversation alone would read as one with nothing said in it.
            val found = chat.conversation(id)
            val (said, next) = chat.messages(id)
            convo = found
            messages = said
            cursor = next
            ended = next == null
            failure = null
            quietly { chat.markRead(id) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure = error.message ?: "Couldn't load this conversation."
        }
    }

    /** What's come since: the newest page again, put together with what's here. Read once it's seen. */
    suspend fun newer(chat: XrpcClient, me: String) {
        val (found, _) = runCatching { chat.messages(id, limit = 30) }.getOrNull() ?: return
        val known = messages.associateBy { it.id }
        val came = found.any { it.id !in known && it.sender != me }
        messages = (messages.filter { kept -> found.none { it.id == kept.id } } + found).sortedBy { it.sentAt }
        if (came) quietly { chat.markRead(id) }
    }

    /**
     * What the log says happened here: messages come or deleted, reactions added or taken back. Whether something came
     * from someone else, to be read as it's on screen.
     */
    fun apply(logs: List<ChatLog>, me: String): Boolean {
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
        return arrived
    }

    /** The page before the oldest shown. */
    suspend fun older(chat: XrpcClient) {
        val at = cursor ?: return
        if (ended || loadingOlder) return
        loadingOlder = true
        try {
            val (found, next) = chat.messages(id, at)
            val have = messages.map { it.id }.toSet()
            messages = found.filter { it.id !in have } + messages
            cursor = next
            ended = next == null || found.isEmpty()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        } finally {
            loadingOlder = false
        }
    }

    /** Sends what's typed: shown at once, and taken back, words and all, if Bluesky refuses. */
    suspend fun send(chat: XrpcClient, account: AccountContext, say: (String) -> Unit) {
        val text = typed.trim()
        if (text.isEmpty()) return
        val answered = answering
        val attached = attaching
        val stand = ChatMessage("pending:${UUID.randomUUID()}", account.did, Instant.now(), text, answers = answered?.answered)
        pending = pending + stand
        box.clearText()
        answering = null
        linked = null
        declined = null
        try {
            val sent = chat.send(text, id, answering = answered?.id, post = attached?.let { RecordRef(it.uri, it.cid) }, resolver = account.client)
            messages = (messages.filter { it.id != sent.id } + sent).sortedBy { it.sentAt }
            // Replying to a request takes it.
            convo = convo?.let { if (it.isRequest) it.copy(isRequest = false) else it }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            box.setTextAndPlaceCursorAtEnd(text)
            answering = answered
            say("Couldn't send that")
        } finally {
            pending = pending.filter { it.id != stand.id }
        }
    }

    /** Reacts to a message with an emoji, or takes that reaction back if it's there. */
    suspend fun react(chat: XrpcClient, message: ChatMessage, emoji: String, me: String) {
        val mine = message.reactions.any { it.value == emoji && it.sender == me }
        runCatching { chat.react(emoji, message.id, id, remove = mine) }.onSuccess { changed ->
            messages = messages.map { if (it.id == changed.id) changed else it }
        }
    }

    suspend fun accept(chat: XrpcClient) {
        runCatching { chat.accept(id) }.onSuccess { convo = convo?.copy(isRequest = false) }
    }

    suspend fun setMuted(chat: XrpcClient, muted: Boolean) {
        runCatching { chat.setConvoMuted(muted, id) }.onSuccess { convo = convo?.copy(muted = muted) }
    }

    suspend fun leave(chat: XrpcClient) {
        runCatching { chat.leave(id) }.onSuccess { left = true }
    }
}

/** A few emoji to react with, as Bluesky's app offers first. */
private val reactions = listOf("❤️", "😂", "👍", "😮", "😢", "🙏")

/**
 * One conversation: its messages, newest at the bottom, by day; yours on the right, theirs on the left, a run from one
 * person read as one group. Kept up to date while it's open, read as soon as it's seen; written in at the foot, in the
 * bar's place (see [ChatBar]).
 */
@Composable
fun ConversationScreen(state: ConversationState, actions: PostActions, interactions: Interactions, bottom: Int) {
    val account = actions.account
    val chat = account.chat ?: return
    val me = account.did
    val colors = Parfait.colors
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state, me) {
        if (state.convo == null) {
            state.load(chat)
            // Read here: no longer counted on the dot, before Bluesky says so.
            if (state.convo?.isUnread(me) == true) account.chatUnread = (account.chatUnread - 1).coerceAtLeast(0)
        }
        // While it's open, what happens in it as the account's chat log tells it, looked at every few seconds, as the web
        // and the iOS app do; caught up once the log is being followed, for anything said between loading and then.
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val following = account.following ?: return@repeatOnLifecycle
            following.follow(4_000, onStart = { launch { state.newer(chat, me) } }) { logs ->
                if (state.apply(logs, me)) launch { quietly { chat.markRead(state.id) } }
            }
        }
    }
    // Left from here: its page goes.
    LaunchedEffect(state.left) {
        if (state.left) actions.model.changeTabs { pop() }
    }
    val convo = state.convo
    val placed = remember(state.messages, state.pending) { ChatLayout.place(state.messages + state.pending).reversed() }
    LaunchedEffect(state.list) {
        androidx.compose.runtime.snapshotFlow { (state.list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.list.layoutInfo.totalItemsCount - 6 }
            .collect { near -> if (near && state.messages.isNotEmpty()) state.older(chat) }
    }
    Column(Modifier.fillMaxSize()) {
        ConvoHeader(state, actions, interactions)
        HorizontalDivider(color = colors.line)
        // The page's whole width, so what's in its middle (waiting, a failure) is in the page's.
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                convo == null && state.failure != null -> Text(state.failure ?: "", Modifier.align(Alignment.Center).padding(24.dp), style = MaterialTheme.typography.bodyLarge, color = colors.faint)
                convo == null -> Waiting(Modifier.align(Alignment.Center))
                else -> LazyColumn(
                    Modifier.fillMaxSize(), state = state.list, reverseLayout = true,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = (bottom + 12).dp),
                ) {
                    if (convo.awaitsAnswer(me)) item("request") { RequestCard(state, chat) }
                    items(placed, key = { it.id }) { each ->
                        Column {
                            if (each.startsDay) {
                                Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
                                    DayLabel(ChatLayout.day(each.message.sentAt))
                                }
                            }
                            MessageRow(
                                each, convo, state, actions,
                                // What a reply answers, brought into sight, where it's among those read.
                                show = { answered ->
                                    val at = placed.indexOfFirst { it.id == answered }
                                    if (at >= 0) scope.launch { state.list.animateScrollToItem(at + if (convo.awaitsAnswer(me)) 1 else 0) }
                                },
                            ) { emoji -> scope.launch { state.react(chat, each.message, emoji, me) } }
                        }
                    }
                    if (placed.isEmpty() && !convo.awaitsAnswer(me)) {
                        item("empty") {
                            Text(
                                "Nothing said yet.", Modifier.fillMaxWidth().padding(24.dp), style = MaterialTheme.typography.bodyLarge, color = colors.faint,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }
            }
            // The day being read, floating at the top while its own label's scrolled up out of sight, as the iOS app's stay:
            // gone where that label shows.
            val reading by remember(state.list, placed) {
                derivedStateOf {
                    val info = state.list.layoutInfo
                    val top = info.visibleItemsInfo.filter { it.index < placed.size + if (convo?.awaitsAnswer(me) == true) 1 else 0 }
                        .maxByOrNull { it.index } ?: return@derivedStateOf null
                    val at = top.index - if (convo?.awaitsAnswer(me) == true) 1 else 0
                    val each = placed.getOrNull(at) ?: return@derivedStateOf null
                    // Laid out from the foot: how far down from the list's top the item starts.
                    val starts = info.viewportEndOffset - (top.offset + top.size)
                    if (each.startsDay && starts >= 0) null else ChatLayout.day(each.message.sentAt)
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                reading != null && convo != null, Modifier.align(Alignment.TopCenter).padding(top = 10.dp),
                enter = fadeIn(), exit = fadeOut(),
            ) {
                var shown by remember { mutableStateOf("") }
                reading?.let { shown = it }
                DayLabel(shown)
            }
            // Back down to the newest, once you've scrolled up to read back: in the middle, over the field, as a feed's
            // new posts are at its top, as the iOS app has it.
            val readingBack by remember(state.list) { derivedStateOf { state.list.firstVisibleItemIndex > 2 } }
            androidx.compose.animation.AnimatedVisibility(
                readingBack && convo != null, Modifier.align(Alignment.BottomCenter).padding(bottom = (bottom + 8).dp),
                enter = fadeIn() + scaleIn(initialScale = 0.8f), exit = fadeOut() + scaleOut(targetScale = 0.8f),
            ) {
                Box(
                    Modifier.size(44.dp).lifted(CircleShape, press = true).clickable(onClickLabel = "Newest messages") { scope.launch { state.list.animateScrollToItem(0) } },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.ToLatest, "Newest messages", Modifier.size(20.dp), tint = colors.ink) }
            }
        }
    }
}

/**
 * Who it's with, and what can be done with the conversation itself, as the iOS app has it: their profile, or a group's
 * members, or each of several people's; muting it, leaving it.
 */
@Composable
private fun ConvoHeader(state: ConversationState, actions: PostActions, interactions: Interactions) {
    val account = actions.account
    val chat = account.chat ?: return
    val colors = Parfait.colors
    val scope = rememberCoroutineScope()
    val convo = state.convo ?: return
    val me = account.did
    var menu by remember { mutableStateOf(false) }
    var seeingMembers by remember { mutableStateOf(false) }
    val others = convo.others(me)
    val request = convo.awaitsAnswer(me)
    if (seeingMembers) GroupMembers(convo.id, convo.memberCount, convo.memberLimit, chat, actions, interactions) { seeingMembers = false }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = LocalPageTop.current + 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        // Its name, as the iOS app has it: one person's picture beside it, and a muted one's sign after it.
        val single = others.size == 1 && !convo.isGroupKind
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(enabled = single) { others.firstOrNull()?.let(actions::openProfile) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (single) {
                Avatar(others[0].avatar, 28, name = others[0].name)
                Spacer(Modifier.width(8.dp))
            }
            Text(convo.title(me), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (convo.muted) {
                Spacer(Modifier.width(6.dp))
                Icon(Icons.BellOff, "Muted", Modifier.size(15.dp), tint = colors.faint)
            }
        }
        Box {
            IconButton({ menu = true }) { Icon(Icons.More, "Conversation options", tint = colors.muted) }
            DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(18.dp), containerColor = colors.lifted) {
                when {
                    single -> MenuRow(Icons.Person, "View profile") { menu = false; actions.openProfile(others[0]) }
                    // A group: its members as Bluesky's app lists them, roles and all.
                    convo.isGroupKind -> MenuRow(Icons.People, "Members") { menu = false; seeingMembers = true }
                    // Several people, not made as a group: each a way to their profile.
                    others.isNotEmpty() -> {
                        Text("People", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium, color = colors.faint)
                        for (who in others) DropdownMenuItem(
                            { MenuText(who.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }, { menu = false; actions.openProfile(who) },
                            leadingIcon = { Avatar(who.avatar, 24, name = who.name) },
                        )
                    }
                }
                // A request: nothing to mute yet, and declined rather than left, as the iOS app has it.
                if (!request) {
                    MenuRow(if (convo.muted) Icons.Bell else Icons.BellOff, if (convo.muted) "Unmute" else "Mute") {
                        menu = false
                        scope.launch { state.setMuted(chat, !convo.muted) }
                    }
                }
                MenuRow(Icons.SignOut, if (request) "Decline" else "Leave", danger = true) { menu = false; state.askingToLeave = true }
            }
        }
    }
    if (state.askingToLeave) {
        AlertDialog(
            onDismissRequest = { state.askingToLeave = false },
            title = { Text(if (request) "Decline this request?" else "Leave this conversation?") },
            text = { Text(if (request) "They aren't told." else "It goes from your chats, its messages with it. The others keep theirs.", color = colors.muted) },
            confirmButton = {
                TextButton({ state.askingToLeave = false; scope.launch { state.leave(chat) } }) { Text(if (request) "Decline" else "Leave", color = colors.live) }
            },
            dismissButton = { TextButton({ state.askingToLeave = false }) { Text("Cancel") } },
            containerColor = colors.paper,
        )
    }
}

/** A group's members, as Bluesky's app lists them, whoever runs it first: each a way to their profile, with following them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupMembers(convo: String, count: Int?, limit: Int?, chat: XrpcClient, actions: PostActions, interactions: Interactions, close: () -> Unit) {
    val colors = Parfait.colors
    var failed by remember { mutableStateOf(false) }
    val members by produceState<List<GroupMember>?>(null, convo) {
        value = quietly { chat.groupMembers(convo) }
        if (value == null) failed = true
    }
    ModalBottomSheet(close, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)), containerColor = colors.paper) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.Bottom) {
                Text("Members", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = colors.ink)
                // How many there are of the most there can be, as the iOS app shows it.
                val held = count ?: members?.size
                if (limit != null && held != null) Text("$held/$limit", style = MaterialTheme.typography.bodyMedium, color = colors.faint)
            }
            val shown = members
            when {
                shown != null -> LazyColumn {
                    items(shown, key = { it.id }) { member ->
                        PersonRow(member.who, actions, interactions, note = if (member.isOwner) "Owner" else null) { close() }
                    }
                }
                failed -> Text("Couldn't load the members.", Modifier.padding(20.dp), style = MaterialTheme.typography.bodyLarge, color = colors.faint)
                else -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { Waiting() }
            }
        }
    }
}

/** A request someone sent: take it, or leave it, which they aren't told. Replying takes it too. */
@Composable
private fun RequestCard(state: ConversationState, chat: XrpcClient) {
    val colors = Parfait.colors
    val scope = rememberCoroutineScope()
    var accepting by remember { mutableStateOf(false) }
    // One line, then declining quietly and accepting filled, as the iOS app's request bar.
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp).clip(RoundedCornerShape(22.dp)).background(colors.raised).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("They won't know if you decline.", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        Text(
            "Decline", Modifier.clip(CircleShape).clickable(role = Role.Button) { state.askingToLeave = true }.padding(horizontal = 10.dp, vertical = 8.dp),
            style = MaterialTheme.typography.titleSmall, color = colors.muted,
        )
        Box(
            Modifier.height(34.dp).clip(CircleShape).background(colors.ink)
                .clickable(enabled = !accepting, role = Role.Button) { accepting = true; scope.launch { state.accept(chat); accepting = false } }
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) { Text("Accept", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = colors.paper) }
    }
}

/**
 * One message: yours on the right, in a cream of their own; theirs on the left, in grey. A run from one person reads as
 * one group, its corners tighter where two meet, timed once at its end. In a group, their name is over the first of a run
 * and their picture beside the last. Held, it offers a reaction, a reply, and its words to copy.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageRow(
    each: ChatLayout.Placed, convo: ChatConvo, state: ConversationState, actions: PostActions, show: (String) -> Unit, react: (String) -> Unit,
) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    val me = actions.account.did
    val message = each.message
    val mine = message.sender == me
    val group = convo.isGroup(me)
    val sender = convo.members.firstOrNull { it.did == message.sender }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var holding by remember { mutableStateOf(false) }
    val big = 18.dp
    val small = 5.dp
    val shape = if (mine) RoundedCornerShape(big, if (each.startsRun) big else small, if (each.endsRun) big else small, big)
    else RoundedCornerShape(if (each.startsRun) big else small, big, big, if (each.endsRun) big else small)
    val sending = message.id.startsWith("pending:")
    // Beside their picture's room in a group: 28, and 8 apart, as the iOS app has it.
    val aside = if (group && !mine) 36.dp else 0.dp
    // A reply set a little apart from what comes before it; a run's start more so. Still being sent: faded, as the iOS app has it.
    Column(
        Modifier.fillMaxWidth().padding(top = if (each.startsRun) 10.dp else if (message.answers != null) 6.dp else 2.dp).alpha(if (sending) 0.55f else 1f),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
    ) {
        if (group && !mine && each.startsRun) {
            Text(sender?.name ?: "", Modifier.padding(start = aside + 12.dp, bottom = 3.dp), style = type.titleSmall, color = colors.faint)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            if (group && !mine) {
                Box(Modifier.width(28.dp)) { if (each.endsRun) Avatar(sender?.avatar, 28, name = sender?.name) }
                Spacer(Modifier.width(8.dp))
            }
            Box {
                // The words in their bubble; a post sent with them under it, out of it, as the iOS app and the web have it;
                // a post sent alone in the bubble's place.
                Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val hold = Modifier.combinedClickable(onLongClickLabel = "Message options", onLongClick = { if (!sending) holding = true }) {}
                    if (message.isDeleted || message.text.isNotEmpty() || message.answers != null || message.embed == null) {
                        Column(
                            Modifier.widthIn(max = 300.dp).clip(shape).background(if (mine) colors.bubble else colors.raised).then(hold)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            // What it answers, at its top, in a shade of its own: who said it, and its line.
                            message.answers?.takeIf { !message.isDeleted }?.let { answered ->
                                Column(
                                    Modifier.offset(x = (-5).dp).clip(RoundedCornerShape(10.dp)).background(colors.ink.copy(alpha = 0.06f))
                                        .clickable(enabled = answered.id.isNotEmpty(), onClickLabel = "Show the message it answers") { show(answered.id) }
                                        .padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                ) {
                                    answered.sender?.let { who ->
                                        Text(
                                            if (who == me) "You" else convo.members.firstOrNull { it.did == who }?.name ?: "Someone",
                                            style = type.titleSmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(answered.line, style = type.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            when {
                                message.isDeleted -> Text("Message deleted", style = type.bodyLarge.copy(fontStyle = FontStyle.Italic), color = colors.faint)
                                message.text.isNotEmpty() -> RichTextView(message.text, message.facets ?: emptyList(), actions, style = type.bodyLarge)
                            }
                        }
                    }
                    if (!message.isDeleted) message.embed?.let { Box(Modifier.widthIn(max = 280.dp).then(hold)) { EmbedView(it, actions) } }
                }
                DropdownMenu(holding, { holding = false }, shape = RoundedCornerShape(18.dp), containerColor = colors.lifted) {
                    Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        for (emoji in reactions) {
                            Text(emoji, Modifier.clip(CircleShape).clickable { holding = false; react(emoji) }.padding(8.dp), style = type.titleLarge)
                        }
                        // Any other, from the keyboard's own emoji, as the iOS app has it.
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = "Another emoji") { holding = false; state.reactingTo = message },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Add, "Another emoji", Modifier.size(20.dp), tint = colors.muted) }
                    }
                    MenuRow(Icons.Reply, "Reply") { holding = false; state.answering = message }
                    if (message.text.isNotEmpty()) {
                        MenuRow(Icons.Copy, "Copy text") {
                            holding = false
                            scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Message", message.text))) }
                        }
                    }
                }
            }
        }
        if (message.reactions.isNotEmpty()) {
            Row(Modifier.padding(top = 3.dp, start = aside), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for ((emoji, who) in message.reactions.groupBy { it.value }) {
                    // Yours ringed in gold, as the iOS app has it.
                    val yours = who.any { it.sender == me }
                    Box(
                        Modifier.height(24.dp).clip(CircleShape).background(colors.raised)
                            .then(if (yours) Modifier.border(1.dp, colors.gold, CircleShape) else Modifier)
                            .clickable { react(emoji) }.padding(horizontal = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(if (who.size > 1) "$emoji ${who.size}" else emoji, style = type.bodyMedium, color = colors.ink) }
                }
            }
        }
        // When the run ended, by the clock, as the iOS app has it; nothing while it's still being sent.
        if (each.endsRun && !sending) {
            Text(
                clockTime(message.sentAt),
                Modifier.padding(top = 3.dp, start = aside + 4.dp, end = 4.dp),
                style = type.bodyMedium, color = colors.faint,
            )
        }
    }
}

/** A message's time of day, as the phone says times: "3:42 PM", or "15:42". */
private fun clockTime(at: java.time.Instant): String =
    java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT).withZone(java.time.ZoneId.systemDefault()).format(at)

/**
 * Where a conversation is written in, in the bar's place at the foot, rising with the keyboard: a way back, the field,
 * and sending; what a reply answers on a line of its own over it.
 */
@Composable
fun ChatBar(state: ConversationState, actions: PostActions, back: () -> Unit) {
    val account = actions.account
    val chat = account.chat
    val colors = Parfait.colors
    val scope = rememberCoroutineScope()
    // A post link written: its post read, to attach, a moment after the typing stops.
    val link = state.postLink
    LaunchedEffect(link) {
        if (link == null) return@LaunchedEffect
        delay(300)
        state.lookUpLinked(account.client)
    }
    Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
        // What went wrong, over the field, where the messages already shown would otherwise hide it, as the iOS app has it.
        state.failure?.takeIf { state.messages.isNotEmpty() }?.let {
            Text(it, Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 6.dp), style = MaterialTheme.typography.bodyMedium, color = colors.live)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Box(Modifier.size(52.dp).lifted(CircleShape, press = true).clickable(onClickLabel = "Back", onClick = back), contentAlignment = Alignment.Center) {
                Icon(Icons.Back, "Back", Modifier.size(22.dp), tint = colors.ink)
            }
            Spacer(Modifier.width(8.dp))
            val reacting = state.reactingTo
            if (reacting != null && chat != null) ReactingBar(state, reacting, chat, account.did, Modifier.weight(1f))
            else Column(Modifier.weight(1f).heightIn(min = 52.dp).lifted(RoundedCornerShape(26.dp))) {
            // What it answers, on a line of its own over the words, in the same pill, as the iOS app has it.
            state.answering?.let { answered ->
                val who = answered.sender.let { sender -> if (sender == account.did) "You" else state.convo?.members?.firstOrNull { it.did == sender }?.name ?: "Someone" }
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Reply, null, Modifier.size(15.dp), tint = colors.faint)
                    Spacer(Modifier.width(6.dp))
                    Text("$who: ${answered.line}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Box(Modifier.size(30.dp).clip(CircleShape).clickable(onClickLabel = "Don't reply to it") { state.answering = null }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Close, "Don't reply to it", Modifier.size(15.dp), tint = colors.faint)
                    }
                }
            }
            // The post its link attaches, as it will show under the message, with a way not to.
            state.attaching?.let { post ->
                Box(Modifier.padding(start = 10.dp, end = 10.dp, top = 10.dp)) {
                    Removable({ state.declined = state.postLink }, "Don't attach it") {
                        QuotedDraft(post.author.name, post.author.handle, post.author.avatar, post.record.text)
                    }
                }
            }
            // Sending at the end of its last line, in the same pill: what it sends is what's in it.
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                BasicTextField(
                    state.box,
                    Modifier.weight(1f).padding(vertical = 10.dp),
                    inputTransformation = InputTransformation.maxLengthTrim(1000),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.ink),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 6),
                    cursorBrush = SolidColor(colors.gold),
                    decorator = { inner ->
                        Box {
                            if (state.typed.isEmpty()) Text("Message", style = MaterialTheme.typography.bodyLarge, color = colors.faint)
                            inner()
                        }
                    },
                )
                val ready = state.typed.isNotBlank() && chat != null
                // Something to send: gold, filled, as it says it's ready; nothing yet, faint.
                val fill by animateColorAsState(if (ready) colors.gold else Color.Transparent, label = "send")
                Box(
                    Modifier.size(44.dp).clip(CircleShape)
                        .clickable(enabled = ready, onClickLabel = "Send") { if (chat != null) scope.launch { state.send(chat, account, actions.say) } },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(34.dp).background(fill, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.SendUp, "Send", Modifier.size(18.dp), tint = if (ready) colors.paper else colors.faint)
                    }
                }
            }
            }
        }
    }
}

/**
 * Reacting with an emoji picked from the keyboard's own, as the iOS app has it: every one there is, and the ones used most
 * first, where a row of a few chosen has neither. In the field's place, what it's for, with a way not to; the keyboard up
 * under it, and the first emoji typed the reaction.
 */
@Composable
private fun ReactingBar(state: ConversationState, message: ChatMessage, chat: XrpcClient, me: String, modifier: Modifier) {
    val colors = Parfait.colors
    val scope = rememberCoroutineScope()
    val catcher = rememberTextFieldState()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(message.id) {
        catcher.clearText()
        // Once the message's menu has gone, which holds the focus as it closes: asked any sooner, the keyboard stays down.
        delay(250)
        quietly { focus.requestFocus() }
        keyboard?.show()
    }
    LaunchedEffect(catcher) {
        snapshotFlow { catcher.text.toString() }.collect { typed ->
            if (typed.isEmpty()) return@collect
            val emoji = firstEmoji(typed)
            if (emoji == null) {
                catcher.clearText()
                return@collect
            }
            state.reactingTo = null
            keyboard?.hide()
            scope.launch { state.react(chat, message, emoji, me) }
        }
    }
    Row(
        modifier.heightIn(min = 52.dp).lifted(RoundedCornerShape(26.dp)).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Emoji, null, Modifier.size(15.dp), tint = colors.muted)
        Spacer(Modifier.width(6.dp))
        Text(
            "React to “${message.text.ifBlank { "this message" }}”", Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        // Where the keyboard types: out of sight, only there to be typed in.
        BasicTextField(catcher, Modifier.size(1.dp).alpha(0f).focusRequester(focus), lineLimits = TextFieldLineLimits.SingleLine)
        Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = "Don't react") { state.reactingTo = null }, contentAlignment = Alignment.Center) {
            Icon(Icons.Close, "Don't react", Modifier.size(15.dp), tint = colors.faint)
        }
    }
}

/** The first thing typed, if it's an emoji, whole: a flag, a skin tone, a family joined into one. */
private fun firstEmoji(typed: String): String? {
    val breaks = android.icu.text.BreakIterator.getCharacterInstance()
    breaks.setText(typed)
    val end = breaks.next().takeIf { it != android.icu.text.BreakIterator.DONE } ?: return null
    val first = typed.substring(0, end)
    val point = first.codePointAt(0)
    val emoji = android.icu.lang.UCharacter.hasBinaryProperty(point, android.icu.lang.UProperty.EXTENDED_PICTOGRAPHIC) ||
        android.icu.lang.UCharacter.hasBinaryProperty(point, android.icu.lang.UProperty.REGIONAL_INDICATOR)
    return first.takeIf { emoji }
}

/** A day in a conversation, over its first message, and floating at the top while it's read: a small capsule, as the iOS app's. */
@Composable
private fun DayLabel(day: String) {
    Text(
        day, Modifier.lifted(CircleShape).padding(horizontal = 12.dp, vertical = 5.dp),
        style = MaterialTheme.typography.titleSmall, color = Parfait.colors.muted,
    )
}
