package social.parfait.android.ui

import android.content.ClipData
import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.icu.text.BreakIterator
import android.text.format.DateFormat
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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import social.parfait.kit.ChatConvo
import social.parfait.kit.ChatLayout
import social.parfait.kit.ChatMessage
import social.parfait.kit.ProfileBasic
import social.parfait.kit.Route
import social.parfait.kit.Text as Characters
import social.parfait.kit.XrpcClient
import social.parfait.kit.XrpcError
import social.parfait.kit.conversationWith
import social.parfait.kit.groupMembers
import social.parfait.kit.quietly
import social.parfait.kit.suggestPeople

// The list

/**
 * The account's conversations, most recent first, and the requests from people it doesn't follow, chosen over the bar:
 * each who it's with, the last thing said and when, a gold dot while something's unread. Looked at again every so often
 * while it's open, as Bluesky's chat can't tell apps as it happens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsScreen(actions: PostActions, bottom: Int) {
    val account = actions.account
    val state = account.chats ?: return
    val me = account.did
    val colors = Parfait.colors
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var starting by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf<String?>(null) }
    var leaving by remember { mutableStateOf<ChatConvo?>(null) }
    val list = state.lists.getValue(state.section)
    LaunchedEffect(state) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            for (each in state.lists.values) if (!each.known) launch { each.refresh() }
            // Looked at more often while it's in sight; what the log says is taken in wherever it's asked from (see ParfaitRoot).
            account.following?.follow(15_000) {}
        }
    }
    val scrolled = remember(list) { Scrolled(list.list) }
    Box(Modifier.fillMaxSize()) {
        Refreshing(list.refreshing, { list.refresh() }, scrolled = scrolled) {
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
                                actions.model.act {
                                    when (done) {
                                        ConvoDone.ACCEPT -> if (!state.accept(convo.id)) actions.say("Couldn't accept the request")
                                        ConvoDone.MUTE -> if (!state.setMuted(!convo.muted, convo)) actions.say("Couldn't change that")
                                    }
                                }
                            }
                        }
                        Hairline()
                    }
                }
                if (list.convos.isEmpty()) {
                    item("empty") {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            val failure = list.failure
                            when {
                                !list.loading && failure != null -> TryAgain(failure) { scope.launch { list.refresh() } }
                                !list.known -> Waiting()
                                state.section == ChatsState.Section.REQUESTS -> Text("No requests.", style = MaterialTheme.typography.bodyLarge, color = colors.faint)
                                // None yet: a way to start one under it, as the iOS app has it.
                                else -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    Text("No chats yet.", style = MaterialTheme.typography.bodyLarge, color = colors.faint)
                                    Text(
                                        "New chat", Modifier.clip(CircleShape).clickable(role = Role.Button) { starting = true }.padding(horizontal = 10.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.titleMedium, color = colors.goldInk,
                                    )
                                }
                            }
                        }
                    }
                }
                if (list.stuck) item("stuck") { TryAgain("Couldn't load more.", Modifier.fillMaxWidth().padding(16.dp)) { scope.launch { list.more() } } }
            }
        }
        ReadsOn(scrolled, 6, { list.convos.size.takeIf { it > 0 && !list.loading && !list.loadingMore && !list.stuck } }) { list.more() }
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
            overBarEnd(bottom).size(52.dp).liftedButton()
                .clickable(onClickLabel = "Start a new chat") { starting = true },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.NewChat, "New chat", Modifier.size(22.dp), tint = colors.ink) }
    }
    if (starting) NewChat(actions, close = { starting = false })
    // Leaving one, or declining a request, from its row: asked first, as from its own page.
    leaving?.let { convo ->
        val request = convo.isRequest
        AskToLeave(request, { leaving = null }) {
            actions.model.act { if (!state.leave(convo.id)) actions.say(if (request) "Couldn't decline the request" else "Couldn't leave the chat") }
        }
    }
}

/** What's done from a conversation's row, held: accepted, or muted or unmuted. Leaving's asked about first. */
private enum class ConvoDone { ACCEPT, MUTE }

/** A conversation's row held: what its own page has in its menu, as the iOS app has it. */
@Composable
private fun ConvoMenu(open: Boolean, convo: ChatConvo, me: String, close: () -> Unit, actions: PostActions, leave: () -> Unit, done: (ConvoDone) -> Unit) {
    val others = convo.others(me)
    Menu(open, close) {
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
        others.firstOrNull()?.let { PersonPicture(it, size) } ?: Avatar(null, size)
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
            ) { PersonPicture(who, (size * place.size).toInt()) }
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
        Modifier.fillMaxWidth().combinedClickable(onLongClickLabel = "Show chat options", onLongClick = hold, onClick = open)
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
                    Box(Modifier.size(8.dp).clip(CircleShape).background(colors.gold).semantics { contentDescription = "New" })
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
    // Those found for what's typed: none yet, till they've been looked for; and whether they couldn't be.
    var found by remember { mutableStateOf<List<ProfileBasic>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(typed) {
        failed = false
        if (typed.isBlank()) {
            found = null
            return@LaunchedEffect
        }
        delay(250)
        val people = quietly { account.client.suggestPeople(typed.trim().removePrefix("@"), limit = 12) }
        found = people?.filter { it.did != account.did }
        failed = people == null
    }
    ModalBottomSheet(close, sheetState = wholeSheet(), containerColor = colors.paper) {
        Column(Modifier.fillMaxHeight().imePadding()) {
            FindField(field, "Find someone to message", Modifier.padding(horizontal = 16.dp, vertical = 8.dp).typedInAtOnce())
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                if (failed || found?.isEmpty() == true) item("none") {
                    Text(
                        if (failed) "Couldn't search people." else "No user found.", Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodyLarge, color = colors.faint,
                    )
                }
                items(found.orEmpty(), key = { it.did }) { who ->
                    val allowed = who.takesMessages(account.did)
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = allowed) {
                            close()
                            openChatWith(actions, who)
                        }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PersonPicture(who, PostSize.AVATAR, Modifier.alpha(if (allowed) 1f else 0.5f))
                        Spacer(Modifier.width(PostSize.GAP.dp))
                        Column(Modifier.weight(1f)) {
                            Text(who.called, style = MaterialTheme.typography.titleMedium, color = if (allowed) colors.ink else colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (!allowed || who.givenName != null) Text(
                                if (allowed) "@${who.handle}" else "Doesn't accept messages from you",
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
        try {
            val convo = chat.conversationWith(who.did)
            actions.model.pushAs(actions.account, Route.Conversation(convo.id), who.name, who.avatar)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            actions.say(if (failure is XrpcError && failure.status in 400..499) "@${who.handle} doesn't accept messages from you" else "Couldn't open the chat")
        }
    }
}

// A conversation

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
    val me = account.did
    val colors = Parfait.colors
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state) {
        if (state.convo == null) state.load()
        // While it's open, what happens in it as the account's chat log tells it, looked at every few seconds, as the web
        // and the iOS app do; caught up once the log is being followed, for anything said between loading and then.
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            account.following?.follow(4_000, onStart = { launch { state.load(quietly = true) } }, onLogs = state::apply)
        }
    }
    // Left from here: its page goes.
    val pageId = LocalPageId.current
    LaunchedEffect(state.left) {
        if (state.left && pageId != null) actions.model.changeTabs { leave(pageId) }
    }
    val convo = state.convo
    val placed = remember(state.messages, state.pending) { ChatLayout.place(state.messages + state.pending).reversed() }
    // At its foot, it's kept there as more is said; your own, sent, brought into sight wherever you'd read back to, as the
    // iOS app has it. Before the list's laid out again, or the new one would come in under the field.
    val newest = placed.firstOrNull()?.id
    val sent = state.pending.lastOrNull()?.id
    val was = remember(state) { arrayOf(newest, sent) }
    SideEffect {
        val list = state.list
        val atFoot = list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < 40
        if (newest != was[0] && atFoot || sent != null && sent != was[1]) list.requestScrollToItem(0)
        was[0] = newest
        was[1] = sent
    }
    ReadsOn(remember(state) { Scrolled(state.list) }, 6, { state.messages.size.takeIf { it > 0 } }) { state.older() }
    Column(Modifier.fillMaxSize()) {
        ConvoHeader(state, actions, interactions) {
            // Its own tab, where two are side by side.
            val model = actions.model
            (model.tabs.tabs.firstOrNull { it.current.id == pageId } ?: model.tabs.activeTab)?.let(model::goBack)
        }
        Hairline()
        // How far down from the list's top an item starts: it's laid out from its foot.
        fun fromTop(item: LazyListItemInfo) = state.list.layoutInfo.viewportEndOffset - (item.offset + item.size)
        // The day of what's at the top, once its own label's gone past there; and the message under that label, where that's the
        // one at the top: its own isn't shown as well.
        val reading by remember(state.list, placed) {
            derivedStateOf {
                val top = state.list.layoutInfo.visibleItemsInfo.filter { it.index < placed.size }.maxByOrNull { it.index } ?: return@derivedStateOf null
                val each = placed.getOrNull(top.index) ?: return@derivedStateOf null
                if (each.startsDay && fromTop(top) >= 0) null else chatDay(each.message.sentAt) to each.id.takeIf { each.startsDay }
            }
        }
        // The page's whole width, so what's in its middle (waiting, a failure) is in the page's.
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                convo == null && state.failure != null -> TryAgain(state.failure ?: "", Modifier.align(Alignment.Center).padding(24.dp)) { scope.launch { state.load() } }
                convo == null -> Waiting(Modifier.align(Alignment.Center))
                else -> LazyColumn(
                    Modifier.fillMaxSize(), state = state.list, reverseLayout = true,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = (bottom + 12).dp),
                ) {
                    items(placed, key = { it.id }) { each ->
                        Column {
                            if (each.startsDay) {
                                Box(
                                    Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp).graphicsLayer { alpha = if (reading?.second == each.id) 0f else 1f },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    DayLabel(chatDay(each.message.sentAt))
                                }
                            }
                            MessageRow(
                                each, convo, state, actions,
                                // What a reply answers, brought into sight, where it's among those read.
                                show = { answered ->
                                    val at = placed.indexOfFirst { it.id == answered }
                                    if (at >= 0) scope.launch { state.list.animateScrollToItem(at) }
                                },
                            ) { emoji -> state.react(each.message, emoji, actions.say) }
                        }
                    }
                    if (placed.isEmpty() && !convo.awaitsAnswer(me)) {
                        item("empty") {
                            Text(
                                "No messages yet.", Modifier.fillMaxWidth().padding(24.dp), style = MaterialTheme.typography.bodyLarge, color = colors.faint,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
            // The day being read, held at the top once its own label's scrolled up to there, till the next day's pushes it out,
            // as the iOS app's are.
            reading?.let { (day) ->
                Box(Modifier.matchParentSize().clipToBounds()) {
                    DayLabel(
                        day,
                        Modifier.align(Alignment.TopCenter).offset {
                            val next = state.list.layoutInfo.visibleItemsInfo.filter { placed.getOrNull(it.index)?.startsDay == true }.map(::fromTop).filter { it > 0 }.minOrNull()
                            IntOffset(0, minOf(0, (next ?: Int.MAX_VALUE) - 36.dp.roundToPx()))
                        }.padding(top = 10.dp),
                    )
                }
            }
            // Back down to the newest, once you've scrolled up to read back: in the middle, over the field, as a feed's
            // new posts are at its top, as the iOS app has it.
            val readingBack by remember(state.list) { derivedStateOf { state.list.firstVisibleItemIndex > 2 } }
            androidx.compose.animation.AnimatedVisibility(
                readingBack && convo != null, Modifier.align(Alignment.BottomCenter).padding(bottom = (bottom + 8).dp),
                enter = fadeIn() + scaleIn(initialScale = 0.8f), exit = fadeOut() + scaleOut(targetScale = 0.8f),
            ) {
                Box(
                    Modifier.size(44.dp).liftedButton().clickable(onClickLabel = "Go to the newest messages") { scope.launch { state.list.animateScrollToItem(0) } },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.ToLatest, "Go to the newest messages", Modifier.size(20.dp), tint = colors.ink) }
            }
        }
    }
}

/**
 * The way back, who it's with, and what can be done with the conversation itself, as the iOS app has it: their profile, or a
 * group's members, or each of several people's; muting it, leaving it. The way back alone till it's read.
 */
@Composable
private fun ConvoHeader(state: ConversationState, actions: PostActions, interactions: Interactions, back: () -> Unit) {
    val account = actions.account
    val colors = Parfait.colors
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = LocalPageTop.current + 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(back) { Icon(Icons.Back, "Back", Modifier.size(20.dp), tint = colors.ink) }
        val convo = state.convo
        val chat = account.chat
        if (convo != null && chat != null) ConvoTitle(state, convo, chat, actions, interactions)
    }
}

@Composable
private fun RowScope.ConvoTitle(state: ConversationState, convo: ChatConvo, chat: XrpcClient, actions: PostActions, interactions: Interactions) {
    val colors = Parfait.colors
    val me = actions.account.did
    var menu by remember { mutableStateOf(false) }
    var seeingMembers by remember { mutableStateOf(false) }
    val others = convo.others(me)
    val request = convo.awaitsAnswer(me)
    if (seeingMembers) GroupMembers(convo.id, convo.memberCount, convo.memberLimit, chat, actions, interactions) { seeingMembers = false }
    // Its name, as the iOS app has it: one person's picture beside it, and a muted one's sign after it.
    val single = others.size == 1 && !convo.isGroupKind
    Row(
        Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(enabled = single) { others.firstOrNull()?.let(actions::openProfile) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (single) {
            PersonPicture(others[0], 28)
            Spacer(Modifier.width(8.dp))
        }
        Text(convo.title(me), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (state.muted) {
            Spacer(Modifier.width(6.dp))
            Icon(Icons.BellOff, "Muted", Modifier.size(15.dp), tint = colors.faint)
        }
    }
    Box {
        IconButton({ menu = true }) { Icon(Icons.More, "Show chat options", tint = colors.muted) }
        Menu(menu, { menu = false }) {
            when {
                single -> MenuRow(Icons.Person, "View profile") { menu = false; actions.openProfile(others[0]) }
                // A group: its members as Bluesky's app lists them, roles and all.
                convo.isGroupKind -> MenuRow(Icons.People, "Members") { menu = false; seeingMembers = true }
                // Several people, not made as a group: each a way to their profile.
                others.isNotEmpty() -> {
                    Text("People", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium, color = colors.faint)
                    for (who in others) DropdownMenuItem(
                        { MenuText(who.called, maxLines = 1, overflow = TextOverflow.Ellipsis) }, { menu = false; actions.openProfile(who) },
                        leadingIcon = { PersonPicture(who, 24) },
                    )
                }
            }
            // A request: nothing to mute yet, and declined rather than left, as the iOS app has it.
            if (!request) {
                MenuRow(if (state.muted) Icons.Bell else Icons.BellOff, if (state.muted) "Unmute" else "Mute") {
                    menu = false
                    actions.model.act { state.setMuted(!state.muted, actions.say) }
                }
            }
            MenuRow(Icons.SignOut, if (request) "Decline" else "Leave", danger = true) { menu = false; state.askingToLeave = true }
        }
    }
    if (state.askingToLeave) {
        AskToLeave(request, { state.askingToLeave = false }) { actions.model.act { state.leave(actions.say) } }
    }
}

/** Leaving a conversation, or declining a request: asked first, from its row or its own page. */
@Composable
private fun AskToLeave(request: Boolean, dismiss: () -> Unit, leave: () -> Unit) =
    if (request) Confirm("Decline this request?", "They won't know.", "Decline", dismiss, confirm = leave)
    else Confirm("Leave this chat?", "Messages will be deleted for you, not for anyone else.", "Leave", dismiss, confirm = leave)

/** A group's members, as Bluesky's app lists them, whoever runs it first: each a way to their profile, with following them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupMembers(convo: String, count: Int?, limit: Int?, chat: XrpcClient, actions: PostActions, interactions: Interactions, close: () -> Unit) {
    val colors = Parfait.colors
    val members = rememberFetched(convo) { chat.groupMembers(convo) }
    ModalBottomSheet(close, sheetState = wholeSheet(), containerColor = colors.paper) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.Bottom) {
                Text("Members", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = colors.ink)
                // How many there are of the most there can be, as the iOS app shows it.
                val held = count ?: members.value?.size
                if (limit != null && held != null) Text("$held/$limit", style = MaterialTheme.typography.bodyMedium, color = colors.faint)
            }
            members.Shown("Couldn't load the members.") { shown ->
                LazyColumn {
                    items(shown, key = { it.id }) { member ->
                        PersonRow(member.who, actions, interactions, note = if (member.isOwner) "Owner" else null) { close() }
                    }
                }
            }
        }
    }
}

/** A request someone sent, over the field: take it, or leave it, which they aren't told. Replying takes it too. */
@Composable
private fun RequestCard(state: ConversationState, actions: PostActions) {
    val colors = Parfait.colors
    var accepting by remember { mutableStateOf(false) }
    // One line, then declining quietly and accepting filled, as the iOS app's request bar.
    Row(
        Modifier.fillMaxWidth().padding(bottom = 6.dp).lifted(RoundedCornerShape(22.dp)).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("They won't know if you decline.", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        Text(
            "Decline", Modifier.clip(CircleShape).clickable(role = Role.Button) { state.askingToLeave = true }.padding(horizontal = 10.dp, vertical = 8.dp),
            style = MaterialTheme.typography.titleSmall, color = colors.muted,
        )
        Box(
            Modifier.heightIn(min = 34.dp).clip(CircleShape).background(colors.ink)
                .clickable(enabled = !accepting, role = Role.Button) { accepting = true; actions.model.act { state.accept(actions.say); accepting = false } }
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
                Box(Modifier.width(28.dp)) {
                    if (each.endsRun) sender?.let {
                        PersonPicture(it, 28, Modifier.roundClickable(28) { actions.openProfile(it) }.semantics { contentDescription = it.name })
                    } ?: Avatar(null, 28)
                }
                Spacer(Modifier.width(8.dp))
            }
            Box {
                // The words in their bubble; a post sent with them under it, out of it, as the iOS app and the web have it;
                // a post sent alone in the bubble's place.
                Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val hold = Modifier.combinedClickable(onLongClickLabel = "Show message options", onLongClick = { if (!sending && !message.isDeleted) holding = true }) {}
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
                                        .clickable(enabled = answered.id.isNotEmpty(), onClickLabel = "Show the message this replies to") { show(answered.id) }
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
                                message.isDeleted -> Text("Deleted message", style = type.bodyLarge.copy(fontStyle = FontStyle.Italic), color = colors.faint)
                                message.text.isNotEmpty() -> RichTextView(message.text, message.facets ?: emptyList(), actions, style = type.bodyLarge)
                            }
                        }
                    }
                    if (!message.isDeleted) message.embed?.let { Box(Modifier.widthIn(max = 280.dp).then(hold)) { EmbedView(it, actions) } }
                }
                Menu(holding, { holding = false }) {
                    Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        for (emoji in reactions) {
                            Text(emoji, Modifier.clip(CircleShape).clickable { holding = false; react(emoji) }.padding(8.dp), style = type.titleLarge)
                        }
                        // Any other, from the keyboard's own emoji, as the iOS app has it.
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = "React with another emoji") { holding = false; state.reactingTo = message },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Add, "React with another emoji", Modifier.size(20.dp), tint = colors.muted) }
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
                for ((emoji, who) in message.reactionGroups) {
                    // Yours ringed in gold, as the iOS app has it.
                    val yours = me in who
                    Box(
                        Modifier.heightIn(min = 24.dp).clip(CircleShape).background(colors.raised)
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

/** The day a message was said, its date as the phone writes dates. */
private fun chatDay(at: Instant): String = ChatLayout.day(at) { DateFormat.getBestDateTimePattern(Locale.getDefault(), it) }

/** A message's time of day, as the phone says times: "3:42 PM", or "15:42". */
private fun clockTime(at: Instant): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(ZoneId.systemDefault()).format(at)

/**
 * Where a conversation is written in, in the bar's place at the foot, rising with the keyboard: the field, and sending;
 * what a reply answers on a line of its own over it. Over that, a request to be answered.
 */
@Composable
fun ChatBar(state: ConversationState, actions: PostActions) {
    val account = actions.account
    val colors = Parfait.colors
    // A post link written: its post read, to attach, a moment after the typing stops.
    val link = state.postLink
    LaunchedEffect(link) {
        if (link == null) return@LaunchedEffect
        delay(300)
        state.lookUpLinked()
    }
    // A message chosen to reply to: ready to be typed at once, as the iOS app has it. Not one there as the page is come to.
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val answering = state.answering?.id
    val was = remember { arrayOf(answering) }
    LaunchedEffect(answering) {
        if (answering == was[0]) return@LaunchedEffect
        was[0] = answering
        if (answering == null) return@LaunchedEffect
        // Once the message's menu has gone, which holds the focus as it closes.
        delay(250)
        quietly { focus.requestFocus() }
        keyboard?.show()
    }
    Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
        // What went wrong, over the field, as the iOS app has it; one that couldn't be loaded says so in its page's middle.
        state.failure?.takeIf { state.convo != null }?.let {
            Text(it, Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 6.dp), style = MaterialTheme.typography.bodyMedium, color = colors.liveInk)
        }
        if (state.convo?.awaitsAnswer(account.did) == true) RequestCard(state, actions)
        val reacting = state.reactingTo
        if (reacting != null) ReactingBar(state, reacting, actions.say, Modifier.fillMaxWidth())
        else Column(Modifier.fillMaxWidth().heightIn(min = 52.dp).lifted(RoundedCornerShape(26.dp))) {
            // What it answers, on a line of its own over the words, in the same pill, as the iOS app has it.
            state.answering?.let { answered ->
                val who = answered.sender.let { sender -> if (sender == account.did) "You" else state.convo?.members?.firstOrNull { it.did == sender }?.name ?: "Someone" }
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Reply, null, Modifier.size(15.dp), tint = colors.faint)
                    Spacer(Modifier.width(6.dp))
                    Text("$who: ${answered.line}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Box(Modifier.size(30.dp).clip(CircleShape).clickable(onClickLabel = "Cancel reply") { state.answering = null }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Close, "Cancel reply", Modifier.size(15.dp), tint = colors.faint)
                    }
                }
            }
            // The post its link attaches, as it will show under the message, with a way not to.
            state.attaching?.let { post ->
                Box(Modifier.padding(start = 10.dp, end = 10.dp, top = 10.dp)) {
                    Removable({ state.declined = state.postLink }, "Remove attached post") {
                        QuotedDraft(post)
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
                    Modifier.weight(1f).focusRequester(focus).padding(vertical = 10.dp),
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
                // More than Bluesky takes, how much more is said, and it isn't sent: never cut short, as what's pasted would be.
                val over = remember(state.typed) { Characters.count(state.typed.trim()) - ConversationState.MOST }
                if (over > 0) Text("-$over", Modifier.padding(start = 8.dp, bottom = 13.dp), style = MaterialTheme.typography.labelMedium, color = colors.liveInk)
                val ready = state.typed.isNotBlank() && over <= 0
                // Something to send: gold, filled, as it says it's ready; nothing yet, faint.
                val fill by animateColorAsState(if (ready) colors.gold else Color.Transparent, label = "send")
                Box(
                    Modifier.size(44.dp).clip(CircleShape)
                        .clickable(enabled = ready, onClickLabel = "Send", onClick = state::send),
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

/**
 * Reacting with an emoji picked from the keyboard's own, as the iOS app has it: every one there is, and the ones used most
 * first, where a row of a few chosen has neither. In the field's place, what it's for, with a way not to; the keyboard up
 * under it, and the first emoji typed the reaction.
 */
@Composable
private fun ReactingBar(state: ConversationState, message: ChatMessage, say: (String) -> Unit, modifier: Modifier) {
    val colors = Parfait.colors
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
    LaunchedEffect(message.id) {
        snapshotFlow { catcher.text.toString() }.collect { typed ->
            if (typed.isEmpty()) return@collect
            val emoji = firstEmoji(typed)
            if (emoji == null) {
                catcher.clearText()
                return@collect
            }
            state.reactingTo = null
            keyboard?.hide()
            state.react(message, emoji, say)
        }
    }
    Row(
        modifier.heightIn(min = 52.dp).lifted(RoundedCornerShape(26.dp)).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Emoji, null, Modifier.size(15.dp), tint = colors.muted)
        Spacer(Modifier.width(6.dp))
        Text(
            if (message.text.isBlank()) "React to this message" else "React to “${message.text}”", Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        // Where the keyboard types: out of sight, only there to be typed in.
        BasicTextField(catcher, Modifier.size(1.dp).alpha(0f).focusRequester(focus), lineLimits = TextFieldLineLimits.SingleLine)
        Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = "Close without reacting") { state.reactingTo = null }, contentAlignment = Alignment.Center) {
            Icon(Icons.Close, "Close without reacting", Modifier.size(15.dp), tint = colors.faint)
        }
    }
}

/** The first thing typed, if it's an emoji, whole: a flag, a skin tone, a family joined into one. */
private fun firstEmoji(typed: String): String? {
    val breaks = BreakIterator.getCharacterInstance()
    breaks.setText(typed)
    val end = breaks.next().takeIf { it != BreakIterator.DONE } ?: return null
    val first = typed.substring(0, end)
    val point = first.codePointAt(0)
    val emoji = UCharacter.hasBinaryProperty(point, UProperty.EXTENDED_PICTOGRAPHIC) ||
        UCharacter.hasBinaryProperty(point, UProperty.REGIONAL_INDICATOR)
    return first.takeIf { emoji }
}

/** A day in a conversation, over its first message, and floating at the top while it's read: a small capsule, as the iOS app's. */
@Composable
private fun DayLabel(day: String, modifier: Modifier = Modifier) {
    Text(
        day, modifier.lifted(CircleShape).padding(horizontal = 12.dp, vertical = 5.dp),
        style = MaterialTheme.typography.titleSmall, color = Parfait.colors.muted,
    )
}
