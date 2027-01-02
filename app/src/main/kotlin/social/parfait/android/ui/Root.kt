package social.parfait.android.ui

import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Instant
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import social.parfait.android.AccountContext
import social.parfait.android.AppModel
import social.parfait.android.Arrival
import social.parfait.android.Sending
import social.parfait.kit.Bluesky
import social.parfait.kit.Compose
import social.parfait.kit.Draft
import social.parfait.kit.FeedEvent
import social.parfait.kit.Links
import social.parfait.kit.Page
import social.parfait.kit.PostView
import social.parfait.kit.PushStory
import social.parfait.kit.PushedNotification
import social.parfait.kit.RecordRef
import social.parfait.kit.Route
import social.parfait.kit.Tab
import social.parfait.kit.TabList
import social.parfait.kit.arrived
import social.parfait.kit.post
import social.parfait.kit.quietly
import social.parfait.kit.whyCantReply

/** The app: whoever's using it, and their tabs. */
@Composable
fun ParfaitRoot(model: AppModel) {
    if (!model.ready) {
        Surface(Modifier.fillMaxSize()) {}
        return
    }
    val tab = model.tabs.activeTab
    val account = model.front
    var tabsOpen by remember { mutableStateOf(false) }
    // The accounts, risen in the bar's place: put away by Back, a tap on the page, or picking one.
    var accountsUp by remember { mutableStateOf(false) }
    var signInOpen by remember { mutableStateOf(false) }
    // Signed in: the sheet asking for a handle goes too. (Turned down or gone wrong, it stays, to try again.)
    LaunchedEffect(model) { model.signedIn.collect { signInOpen = false } }
    // Known by its draft, so it's still open if Android let the app go meanwhile, for a picture being picked, say.
    var writing by rememberSaveable(
        stateSaver = Saver<Writing?, String>({ it?.draft }, { id -> Writing(draft = id).takeIf { model.drafts.worthKeeping(id) } }),
    ) { mutableStateOf(null) }
    // A search being typed over the page in front, before it's a page of its own: looked for, the results open as one.
    var typingSearch by remember { mutableStateOf<SearchState?>(null) }
    var menuFor by remember { mutableStateOf<OpenMenu?>(null) }
    // Where a finger last came down, kept without drawing anything again: a post's menu drops there (at its "…", or beside
    // the post held), as the iOS app's does.
    val pressed = remember { PressSpot() }
    var menuAt by remember { mutableStateOf(Offset.Zero) }
    val notices = remember { Notices() }
    val scope = rememberCoroutineScope()
    // Pictures and videos opened out of posts, over everything.
    val stage = remember { Stage() }
    stage.autoplay = model.autoplay
    stage.generatedAlt = model.generatedAlt

    val farDown = remember { FarDown() }

    /** Said for a moment at the head of the screen; with View, which opens it, where there's a post to go to. */
    fun tell(words: String, view: PostView? = null, action: Pair<String, () -> Unit>? = null, otherwise: (() -> Unit)? = null) {
        val offered = if (view != null) "View" to { model.push(Route.Thread(view.uri), view.pageTitle, view.author.avatar) } else action
        notices.say(Notice(words, offered, otherwise))
    }

    /**
     * A draft thrown away, as the iOS app has it: gone at once, and said, with Undo to have it back as it was; its pictures
     * and video kept until the notice has gone without it being taken back.
     */
    fun throwAwayDraft(id: String) {
        val parts = model.drafts.parts(id)
        if (parts.isEmpty()) return
        model.changeDrafts { discard(id) }
        tell(
            "Draft discarded",
            action = "Undo" to { model.changeDrafts { parts.forEach { restore(it) } } },
            otherwise = { parts.forEach(model::forgetFiles) },
        )
    }

    // A reply being written in the bar under the page, as the iOS app has it: the post it answers kept in sight over it.
    var replying by remember { mutableStateOf<PostView?>(null) }
    var bringBack by remember { mutableIntStateOf(0) }
    val replyRows = remember { mutableIntStateOf(0) }
    // Another account in front: its own replies, not this one's.
    LaunchedEffect(account.did) { replying = null }

    /**
     * Who something being written is from, as the web and the iOS app have it: the page's account, or another of yours
     * it's been carried to, the page still seen as its own. One carried to another carries on as that one; sent, or put
     * away with nothing in it, the next starts as the page's again, its draft gone.
     */
    fun writingFrom(id: String, page: AccountContext): AccountContext {
        val did = model.drafts.drafts[id]?.account
        return model.accounts.firstOrNull { it.did == did && it.did != page.did && !it.expired } ?: page
    }

    /** A draft kept as an account it can't go as now (one signed out of): carried to the one it goes as. */
    fun carryIfElsewhere(id: String, from: AccountContext) {
        val kept = model.drafts.drafts[id]?.account
        if (kept != null && kept != from.did) model.changeDrafts { carry(id, from.did) }
    }

    /** Another of yours to write as, or the page's own to go back to. */
    fun writeAsOthers(page: AccountContext, from: AccountContext): List<AccountContext> =
        (listOf(page) + model.accounts).distinctBy { it.did }.filter { it.did != from.did && !it.isGuest && !it.expired }

    // Drafts left empty let go of, once nothing's being written and what was has gone from the foot.
    LaunchedEffect(writing == null && replying == null) {
        if (writing != null || replying != null) return@LaunchedEffect
        delay(500)
        model.pruneDrafts()
    }

    /** A new post or a quote opened in the bar, in place of a reply there; a new one given its draft's id now, to know it by. */
    fun write(open: Writing) {
        replying = null
        writing = if (open.draft == null && open.replyTo == null) open.copy(draft = UUID.randomUUID().toString()) else open
    }

    /** What the round button writes: on a thread, a reply to the post it's open on, where it takes any; else a new post. */
    fun writeFrom(thread: PostView?) {
        when {
            thread == null -> write(Writing())
            thread.viewer?.replyDisabled == true -> tell("Replies to this post are limited")
            else -> replying = thread
        }
    }

    /** Put away: what's written kept in Drafts, said so, with a way to throw it away. */
    fun putAwayWriting() {
        val id = writing?.draft ?: return
        writing = null
        // On its way, it isn't put away for later: how it went is said.
        if (!model.isSending(id) && model.hasSomething(id)) tell("Saved to drafts", action = "Discard" to { throwAwayDraft(id) })
    }

    /** Put away: what's written kept for the post, said so, with a way to throw it away. */
    fun putAwayReply() {
        val post = replying ?: return
        replying = null
        val id = Draft.replyId(post.uri)
        if (!model.isSending(id) && model.hasSomething(id)) {
            tell("Reply saved", action = "Discard" to { throwAwayDraft(id) })
        }
    }

    val context = LocalContext.current

    /** Likes a post as another of your accounts, from where it's seen as this one, or takes that one's like back: counted here at once, said, with Undo. */
    fun likeAs(post: PostView, other: AccountContext) {
        val name = other.called
        // The count it's liked against, as it's seen here.
        val base = post.likeCount
        model.act {
            val done = other.interactions.toggleLikeSeenElsewhere(post, other)
            if (done == null) {
                tell("Couldn't like as $name")
                return@act
            }
            val (was, now) = done
            OthersLikes.note(post.uri, other.did, liked = now, was = was, base = base)
            tell(if (now) "Liked as $name" else "Unliked as $name", action = "Undo" to { likeAs(post, other) })
        }
    }

    // Room for two side by side: a tablet, or a phone that opens out.
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val roomy = windowWidth >= 720.dp
    val roomForTwo by rememberUpdatedState(roomy)

    val actionsBy = remember(model) { mutableMapOf<AccountContext, PostActions>() }
    fun actionsFor(as_: AccountContext): PostActions = actionsBy.getOrPut(as_) {
        PostActions(
            model, as_,
            outside = { context.openInBrowser(it) },
            onReply = {
                writing = null
                replying = it
            },
            onQuote = { write(Writing(quote = it)) },
            onMenu = { post, tell, light ->
                menuAt = pressed.at
                menuFor = OpenMenu(post, tell, light, as_)
            },
            say = { words -> tell(words) },
            likeAs = ::likeAs,
            twoShown = { roomForTwo && model.tabs.sideBySide },
        )
    }
    val actions = actionsFor(account)
    // What the app was opened with: a link or words shared with it as the account in front, in its tab in front.
    LaunchedEffect(model.arriving) {
        val arrival = model.arriving ?: return@LaunchedEffect
        model.arriving = null
        // Whatever's over the page put away: what it opens is on it.
        tabsOpen = false
        accountsUp = false
        typingSearch = null
        menuFor = null
        stage.opened = null
        when (arrival) {
            is Arrival.Link -> {
                val host = Uri.parse(arrival.url).host?.lowercase()?.removePrefix("www.")
                // parfait.social's own, leading to nothing here: said, as the iOS app says it, rather than opened elsewhere.
                if (host == "parfait.social" && Links.target(arrival.url) == null) tell("Couldn't open that link")
                else actions.open(arrival.url) { context.openInBrowser(it) }
            }
            // As the account it's for: someone talking opens their post; a like, a repost or a follow, its notifications.
            is Arrival.Pushed -> model.accounts.firstOrNull { it.did == arrival.notification.recipient }?.let { theirs ->
                val pushed = arrival.notification
                if (pushed.kind?.isTalking == true) model.changeTabs { open(Page(Route.Thread(pushed.uri), ""), theirs.did) }
                else openNotifications(model, theirs)
            }
            is Arrival.Words -> if (account.isGuest) tell("Sign in to post that") else write(Writing(text = arrival.text))
        }
    }
    // How many notifications and chats are new, for every account, asked now and then while the app's in front: the one
    // in front for its bell and chats, the others for their pictures at the end of the bar.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(model.accounts, lifecycle) {
        model.postsFirst()
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // Chats follow their log, a small question that says when to read the list again; notifications are asked for.
            for (each in model.accounts) {
                val chats = each.chats ?: continue
                val following = each.following ?: continue
                launch {
                    chats.check()
                    following.follow(30_000) { logs -> if (following.changesList(logs)) launch { chats.check() } }
                }
            }
            while (true) {
                for (each in model.accounts) quietly { each.checkUnread() }
                delay(60_000)
            }
        }
    }

    /** Something sent, a post or a thread: a reply counted on the post it answers at once; then said once Bluesky has it. */
    fun afterSending(sending: Sending, sent: List<RecordRef>) {
        val from = sending.writer.account
        val page = sending.page
        // Sent as another of yours than the page's: said whose it went as, as the iOS app does.
        val carried = from.did != page.did
        val answered = sending.writer.replyTo
        val noted = page.interactions
        if (answered != null) noted.noteReply(sent.first().uri, answered.uri, had = noted.replyCount(answered))
        // Each of a thread after its first answers the one before, which had no replies.
        val counted = if (answered != null) noted else from.interactions
        for ((before, next) in sent.zipWithNext()) counted.noteReply(next.uri, before.uri, had = 0)
        // Answered or quoted, a post from a feed that asks: told, as the account it was seen as.
        answered?.let { page.telling?.interacted(it.uri, FeedEvent.REPLY) }
        // A quote's counted on what it quotes at once too, as on the web and the iOS app.
        sending.quoted?.let { (uri, had) ->
            page.telling?.interacted(uri, FeedEvent.QUOTE)
            noted.noteQuote(sent.first().uri, uri, had)
        }
        // Said once Bluesky has it, as the iOS app does: a new post's then at the top of Following, a reply under the
        // post it answers, a thread whole, and View opens it. Said without View if it's slow to come.
        model.act {
            val made = from.client.arrived(sent.map { it.uri })
            if (answered == null) {
                model.posted(made, from)
                tell(if (carried) "Posted as ${from.called}" else "Posted", made.firstOrNull())
            } else {
                made.forEachIndexed { index, reply -> noted.noteSent(reply, under = if (index == 0) answered.uri else made[index - 1].uri) }
                tell(if (carried) "Replied as ${from.called}" else "Reply sent", made.firstOrNull())
            }
        }
    }

    // A post on its way carries on whatever's open: its bar goes once it's sent, if it's still the one there; not sent, with
    // its bar gone, that's said, with a way back to it.
    val whenSent by rememberUpdatedState { sending: Sending ->
        val writer = sending.writer
        val replyHere = replying?.let { Draft.replyId(it.uri) } == writer.id
        val postHere = writing?.draft == writer.id
        if (sending.refs != null) {
            if (replyHere) replying = null
            if (postHere) writing = null
            afterSending(sending, sending.refs)
        } else if (!replyHere && !postHere) {
            val answered = writer.replyTo
            tell(
                if (answered != null) "Couldn't send your reply" else "Couldn't post",
                action = "Open" to {
                    if (answered == null) write(Writing(draft = writer.id))
                    else {
                        writing = null
                        replying = answered
                    }
                },
            )
        }
    }
    DisposableEffect(model) {
        val told: (Sending) -> Unit = { whenSent(it) }
        model.whenSent = told
        onDispose { if (model.whenSent === told) model.whenSent = {} }
    }

    // Wide, one tab shown: the bar down the screen's side (see SideBar). Two side by side keep a bar each, to tell them
    // apart by, as the iOS app has them.
    val aside = windowWidth >= 600.dp && !(roomy && model.tabs.sideBySide)

    val popovers = remember { Popovers() }
    // Out of the way of what can open as high up as it's said: a post's menu, the composer's, a search being typed.
    LaunchedEffect(notices) {
        snapshotFlow { menuFor != null || popovers.open != null || typingSearch != null }.collect { if (it) notices.letGo() }
    }

    // Someone talking to one of the accounts here, as it comes: said for a moment, with a way to it, as the iOS app has it.
    // Not where it's in front already: that conversation, or that account's notifications.
    val talked = remember { MutableStateFlow<Pair<PushedNotification, PushStory>?>(null) }
    DisposableEffect(model) {
        val told: (PushedNotification, PushStory) -> Unit = { pushed, story -> talked.value = pushed to story }
        model.whenTalkedTo = told
        onDispose { if (model.whenTalkedTo === told) model.whenTalkedTo = { _, _ -> } }
    }
    LaunchedEffect(notices, roomy) {
        var last: Notice? = null
        // The latest alone, should more come while something else is said that can be acted on, or a menu's open over it.
        talked.filterNotNull().collectLatest { (pushed, story) ->
            snapshotFlow { menuFor == null && popovers.open == null && typingSearch == null && notices.now.let { it?.action == null || it === last } }.first { it }
            talked.value = null
            val tabs = model.tabs
            val inFront = listOfNotNull(tabs.activeTab, tabs.beside?.takeIf { roomy && tabs.sideBySide }?.let(tabs::tab))
            if (inFront.any { model.isInFront(it, pushed, story) }) return@collectLatest
            val to = model.accounts.firstOrNull { it.did == pushed.recipient && it !== model.front }?.profile?.handle
            last = Notice(story.title(to), "View" to { model.arriving = Arrival.Pushed(pushed) }).also(notices::say)
        }
    }

    BackHandler(enabled = accountsUp) { accountsUp = false }

    // Back from the first page of one of the account's places, or of a tab opened from another: to the tab it was come to
    // from. A page back within a tab is the page stack's (see PageStack), followed as it's drawn.
    BackHandler(enabled = !accountsUp && tab != null && tab.path.isEmpty() && model.canGoBack(tab)) {
        model.tabs.activeTab?.let(model::goBack)
    }

    fun openSearch() {
        val shown = model.pageStates["${account.did} ${model.tabs.activeTab?.current?.id}"] as? SearchState
        if (shown != null) shown.editing = true else typingSearch = SearchState("")
    }

    BackHandler(enabled = typingSearch != null) { typingSearch = null }

    // Back puts what's being written away first, kept: after the others, so it's asked before them.
    BackHandler(enabled = replying != null || writing != null) { if (replying != null) putAwayReply() else putAwayWriting() }

    /** A tap on the page with nothing written: put away, so one opened by mistake goes as easily as it came. */
    fun putAwayIfEmpty() {
        val id = replying?.let { Draft.replyId(it.uri) } ?: writing?.draft ?: return
        if (model.hasSomething(id)) return
        if (replying != null) putAwayReply() else putAwayWriting()
    }

    /**
     * A tab, as it's shown: its page, and under it the bar, with a new post over the bar's end. Two side by side, each has
     * its own, and whichever a finger comes down on is the one in front, what it does done there.
     */
    @Composable
    fun Pane(side: TabList.Side, two: Boolean, modifier: Modifier) {
        val shown = model.tabs.shown(side, alone = !two)
        val front = !two || side == (model.tabs.frontSide ?: TabList.Side.LEADING)
        val isFront by rememberUpdatedState(front)
        val here = if (shown != null) model.context(shown.account) else account
        val hereActions = actionsFor(here)
        val page = shown?.current
        val pageKey = page?.let { model.stateKey(it, here.did) }
        val search = (page?.route as? Route.Search)?.let { route -> model.pageStates.getOrPut(pageKey!!) { SearchState(route.query) } as SearchState }
        val up = accountsUp && front

        /** Looks for what was typed over the page: the results opened as a page of their own, kept among recent searches. */
        fun lookFor(words: String) {
            val trimmed = words.trim()
            if (trimmed.isEmpty()) return
            typingSearch = null
            model.push(Route.Search(trimmed), trimmed)
            model.searched(here.did, trimmed)
        }

        /** The search typed over the page put away; on a search's page, back to what it found (or, with nothing found yet, closed). */
        fun putAwaySearch() {
            when {
                typingSearch != null && front -> typingSearch = null
                search != null && search.looked.isEmpty() -> closeSearch(model, page)
                else -> search?.stopEditing()
            }
        }
        CompositionLocalProvider(
            LocalModeration provides here.moderation,
            LocalToTop provides TopAskHere(model.toTop.count, shown != null && model.toTop.tab == shown.id),
            // What's over the bar out of the way while the tabs or the accounts rise out of it.
            LocalOverBarAway provides ((tabsOpen || accountsUp) && front),
        ) {
            Box(
                modifier.pointerInput(side, two) {
                    if (!two) return@pointerInput
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (!isFront) model.changeTabs { focus(side) }
                    }
                },
            ) {
                Scaffold(
                    bottomBar = {
                        val conversation = (page?.route as? Route.Conversation)?.let { model.pageStates.getOrPut(pageKey!!) { ConversationState(it.id, here) } as ConversationState }
                        val answering = replying?.takeIf { front }
                        val composing = writing?.takeIf { front }
                        val typing = typingSearch?.takeIf { front }
                        val foot = when {
                            answering != null -> Foot.Reply(answering, here)
                            composing != null -> Foot.Write(composing, here)
                            typing != null -> Foot.Search(typing, null)
                            up -> Foot.Bar
                            search != null -> Foot.Search(search, page)
                            conversation != null -> Foot.Chat(conversation, hereActions)
                            !aside -> Foot.Bar
                            else -> Foot.None
                        }
                        FootOf(foot) { shows ->
                            when (shows) {
                                // What's being written has its menus over the keyboard (see Popovers).
                                is Foot.Reply -> CompositionLocalProvider(LocalPopovers provides popovers) {
                                    val id = Draft.replyId(shows.post.uri)
                                    val from = writingFrom(id, shows.account)
                                    // Kept as whom it goes: one written as an account no longer signed in goes as the page's.
                                    LaunchedEffect(id, from.did) { carryIfElsewhere(id, from) }
                                    WritingBar(
                                        model, from, shows.account, remember(shows.post) { Writing(replyTo = shows.post) },
                                        // Back to it: where it's shown, brought into sight; elsewhere, its own page opened.
                                        showPost = {
                                            if (replyRows.intValue > 0) bringBack++
                                            else model.push(Route.Thread(shows.post.uri), shows.post.pageTitle, shows.post.author.avatar)
                                        },
                                        putAway = ::putAwayReply,
                                        others = writeAsOthers(shows.account, from),
                                        carryTo = { other -> model.changeDrafts { carry(id, other.did) } },
                                        cantReply = cantReply(shows.post, from, shows.account),
                                    )
                                }
                                is Foot.Write -> CompositionLocalProvider(LocalPopovers provides popovers) {
                                    val id = shows.writing.draft
                                    val from = id?.let { writingFrom(it, shows.account) } ?: shows.account
                                    if (id != null) LaunchedEffect(id, from.did) { carryIfElsewhere(id, from) }
                                    WritingBar(
                                        model, from, shows.account, shows.writing,
                                        showPost = { quoted -> model.push(Route.Thread(quoted.uri), quoted.pageTitle, quoted.author.avatar) },
                                        putAway = ::putAwayWriting,
                                        open = { writing = it },
                                        others = if (id != null) writeAsOthers(shows.account, from) else emptyList(),
                                        carryTo = { other -> if (id != null) model.changeDrafts { carry(id, other.did) } },
                                    )
                                }
                                is Foot.Search -> {
                                    val on = shows.page
                                    if (on == null) SearchBar(shows.state, submit = ::lookFor, close = { typingSearch = null }, fade = false)
                                    else SearchBar(
                                        shows.state, submit = { submitSearch(shows.state, it, model, here, on) }, close = { closeSearch(model, on) },
                                        fade = !shows.state.editing,
                                    )
                                }
                                is Foot.Chat -> ChatBar(shows.state, shows.actions)
                                Foot.Bar -> {
                                    // Out of the way while the tabs are up: their own row of search and Saved stands in its
                                    // place, and the bar's wider pills would show round it.
                                    val barShown by animateFloatAsState(
                                        if (tabsOpen && front) 0f else 1f, if (tabsOpen && front) tween(140) else tween(200, delayMillis = 60), label = "bar",
                                    )
                                    Box(Modifier.graphicsLayer { alpha = barShown }) {
                                        BarOrAccounts(
                                            // Down the screen's side, there's no bar here for the accounts to go back into.
                                            up || aside,
                                            accounts = { motion ->
                                                AccountsBar(
                                                    model, here, motion,
                                                    close = { accountsUp = false },
                                                    openProfile = { openProfile(model, here) },
                                                    signIn = { signInOpen = true },
                                                )
                                            },
                                        ) { motion ->
                                            Bar(
                                                model, here, shown, motion,
                                                openTabs = { tabsOpen = true },
                                                openAccounts = { accountsUp = true },
                                                openProfile = { if (here.isGuest) accountsUp = true else openProfile(model, here) },
                                                openChats = { openChats(model, here) },
                                                openNotifications = { openNotifications(model, here) },
                                                openSearch = ::openSearch,
                                                signIn = { signInOpen = true },
                                                // Two side by side: back to this one alone, the other kept among the tabs.
                                                showAlone = if (two && shown != null) ({ model.changeTabs { showAlone(shown.id) } }) else null,
                                            )
                                        }
                                    }
                                }
                                // The room the phone's own bar takes, kept clear as ever.
                                Foot.None -> Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.systemBars))
                            }
                        }
                    },
                    containerColor = Parfait.colors.paper,
                ) { padding ->
                    val bottom = padding.calculateBottomPadding().value.toInt()
                    // The page the screen's whole height, under the status bar as it scrolls, as under the bar at the foot.
                    val statusBar = padding.calculateTopPadding()
                    val barOpen = (replying != null || writing != null) && front
                    // The page's row over the bar put away as it's read on down, back on the way up: afresh for each page.
                    val density = LocalDensity.current
                    val rowAway = remember(page?.id) { RowAway(with(density) { 24.dp.toPx() }) }
                    // A swipe across the page: through its sections, or on a tab's first page, to the tab beside, as the
                    // iOS app has it. Not while something's being written over it.
                    val swipe = remember(side) { PageSwipe() }
                    val swipeScope = rememberCoroutineScope()
                    val swiping by rememberUpdatedState(Triple(shown, page, two || barOpen || typingSearch != null))
                    Box(
                        Modifier.fillMaxSize().nestedScroll(rowAway.connection).pointerInput(swipe) {
                            swipesAcross(
                                swipe, swipeScope,
                                sections = { swiping.second?.id?.let { swipe.sections[it] }.takeIf { !swiping.third } },
                                canTab = { val (tab, _, busy) = swiping; !busy && tab != null && tab.path.isEmpty() && tab.place == null },
                                hasTab = { step -> swiping.first?.let { model.tabs.neighbour(it.id, step) } != null },
                                stepTab = { step -> swiping.first?.let { model.tabs.neighbour(it.id, step) }?.let { next -> model.changeTabs { activate(next.id) } } },
                            )
                        }.pointerInput(barOpen) {
                            if (!barOpen) return@pointerInput
                            // A tap on the page, not a scroll: watched, not taken, so what's tapped still does its own thing.
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                val up = waitForUpOrCancellation(PointerEventPass.Initial) ?: return@awaitEachGesture
                                if ((up.position - down.position).getDistance() < viewConfiguration.touchSlop) putAwayIfEmpty()
                            }
                        },
                    ) {
                        val barPx = with(LocalDensity.current) { padding.calculateBottomPadding().roundToPx() }
                        val dimmed = remember(page?.id) { mutableStateOf(false) }
                        CompositionLocalProvider(
                            LocalPageTop provides statusBar,
                            LocalPageDimmed provides dimmed,
                            LocalRowAway provides rowAway,
                            LocalBarOpen provides barOpen,
                            LocalReplying provides replying?.takeIf { front }?.let { ReplyingHere(it.uri, barPx, bringBack, replyRows) },
                            LocalPageSwipe provides swipe,
                        ) {
                            if (page != null) {
                                // Back is Android's for a page within the tab, unless something over it takes it first.
                                val backFree = front && !accountsUp && typingSearch == null && replying == null && writing == null
                                // Leaning after a swipe across it, the whole page or (see leansWithSection) what shows its section.
                                Box(Modifier.fillMaxSize().graphicsLayer { if (swipe.whole) translationX = swipe.lean.value }) {
                                    PageStack(shown, page, backFree, pop = { model.changeTabs { pop() } }) { each ->
                                        PageView(model, each, hereActions, bottom)
                                    }
                                }
                            }
                        }
                        // A faint scrim under the status bar, so its clock and signs stay readable over what scrolls beneath.
                        val paper = Parfait.colors.paper
                        val scrim by animateFloatAsState(if (dimmed.value) 0f else 1f, tween(200), label = "scrim")
                        Box(
                            Modifier.fillMaxWidth().height(statusBar + 8.dp).graphicsLayer { alpha = scrim }.background(
                                Brush.verticalGradient(
                                    0f to paper.copy(alpha = 0.88f),
                                    (statusBar / (statusBar + 8.dp)).coerceIn(0f, 1f) to paper.copy(alpha = 0.7f),
                                    1f to paper.copy(alpha = 0f),
                                ),
                            ),
                        )
                        // A search being typed: the page dimmed under the card of filters and what's been looked for, which floats
                        // over the box at the foot, as the iOS app has it. A tap on the page puts it away.
                        val hinting = typingSearch?.takeIf { front } ?: search?.takeIf { it.editing && !barOpen }
                        val focusManager = LocalFocusManager.current
                        AnimatedVisibility(hinting != null, enter = fadeIn(tween(160)), exit = fadeOut(tween(120))) {
                            Box(
                                Modifier.fillMaxSize().background(Color.Black.copy(alpha = PAGE_DIM))
                                    .pointerInput(hinting) {
                                        detectTapGestures {
                                            focusManager.clearFocus()
                                            putAwaySearch()
                                        }
                                    }
                                    .semantics {
                                        contentDescription = "Close search"
                                        onClick { putAwaySearch(); true }
                                    },
                            )
                        }
                        if (hinting != null) {
                            BoxWithConstraints(Modifier.fillMaxSize()) {
                                val above = (bottom - 8).coerceAtLeast(0).dp
                                SearchCard(
                                    hinting, model, here,
                                    submit = { words ->
                                        focusManager.clearFocus()
                                        if (hinting === typingSearch) lookFor(words) else submitSearch(hinting, words, model, here, page!!)
                                    },
                                    openPerson = { who ->
                                        focusManager.clearFocus()
                                        if (hinting === typingSearch) typingSearch = null else hinting.stopEditing()
                                        // Kept among the recent people, as the iOS app keeps them.
                                        model.openedFromSearch(here.did, who)
                                        hereActions.openProfile(who)
                                    },
                                    openLink = { link ->
                                        focusManager.clearFocus()
                                        if (hinting === typingSearch) typingSearch = null else hinting.stopEditing()
                                        hereActions.open(link) { context.openInBrowser(it) }
                                    },
                                    openTrend = { trend ->
                                        focusManager.clearFocus()
                                        if (hinting === typingSearch) typingSearch = null else hinting.stopEditing()
                                        model.openFeed(Route.Feed(trend.feed), trend.name)
                                    },
                                    modifier = Modifier.align(Alignment.BottomCenter).padding(start = 10.dp, end = 10.dp, bottom = above).widthIn(max = 560.dp)
                                        .heightIn(max = (maxHeight - above - statusBar - 24.dp).coerceAtLeast(120.dp)),
                                )
                            }
                        }
                        // The accounts up: the page dimmed under them, a tap on it puts them away.
                        AnimatedVisibility(up, enter = fadeIn(tween(200)), exit = fadeOut(tween(160))) {
                            Box(
                                Modifier.fillMaxSize().background(Color.Black.copy(alpha = ACCOUNTS_DIM))
                                    .clickable(interactionSource = null, indication = null, onClickLabel = "Hide accounts") { accountsUp = false },
                            )
                        }
                        // A new post, over the bar's end, in reach; on a thread, a reply to the post it's open on, and held, a new post.
                        val ownButton = page?.route == Route.Chats || page?.route is Route.Conversation || page?.route == Route.Settings || page?.route is Route.SettingsPart
                        if (!aside && !here.isGuest && page != null && search == null && hinting == null && !ownButton && !barOpen) {
                            val thread = (page.route as? Route.Thread)?.let { (model.pageStates[pageKey] as? ThreadState)?.shape?.focus?.post }
                            // Gone while the accounts are up, fading as it goes, so nothing unseen is left to tap over them; and
                            // fading in as it comes back, what was written in its place gone back into it first.
                            val seen = remember { MutableTransitionState(false) }.apply { targetState = !up }
                            AnimatedVisibility(seen, overBarEnd(bottom), enter = fadeIn(tween(200, 80)), exit = fadeOut(tween(140))) {
                                NewPostButton(
                                    reply = thread != null,
                                    modifier = Modifier,
                                    write = { writeFrom(thread) },
                                    newPost = { write(Writing()) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // The time, a minute at a time: what's over by now (a live stream set to end) goes without anything reloading.
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = Instant.now()
        }
    }
    CompositionLocalProvider(
        LocalStage provides stage,
        LocalModeration provides account.moderation,
        LocalSignIn provides { signInOpen = true },
        LocalLeftHanded provides model.leftHanded,
        LocalNow provides now,
        LocalBarAside provides aside,
        LocalFarDown provides farDown,
        LocalNotices provides notices,
        LocalBackOnline provides model.backOnline,
    ) {
        Box(
            Modifier.fillMaxSize().background(Parfait.colors.paper).pointerInput(Unit) {
                // Watched, never taken: noted for a menu opened by the press.
                awaitEachGesture { pressed.at = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position }
            },
        ) {
            // Two side by side where there's room, once asked for; else one, no wider than reads well, in the middle.
            if (roomy && model.tabs.sideBySide) {
                Row(Modifier.fillMaxSize()) {
                    Pane(TabList.Side.LEADING, true, Modifier.weight(1f).fillMaxHeight())
                    VerticalDivider(color = Parfait.colors.line)
                    Pane(TabList.Side.TRAILING, true, Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                // The bar in a column of its own at the screen's leading edge where it's down the side, as Android's navigation
                // rail is, the page in the middle of what's left. One row either way: turned, the page is the same one, with
                // whatever's open over it.
                Row(Modifier.fillMaxSize()) {
                    val side = model.tabs.frontSide ?: TabList.Side.LEADING
                    if (aside) {
                        val shown = model.tabs.shown(side, alone = true)
                        val here = if (shown != null) model.context(shown.account) else account
                        val page = shown?.current
                        val thread = (page?.route as? Route.Thread)?.let { (model.pageStates[model.stateKey(page, here.did)] as? ThreadState)?.shape?.focus?.post }
                        val writingHere = replying != null || writing != null
                        SideBar(
                            model, here, shown,
                            openTabs = { tabsOpen = true },
                            openAccounts = { accountsUp = true },
                            openProfile = { if (here.isGuest) accountsUp = true else openProfile(model, here) },
                            openChats = { openChats(model, here) },
                            openNotifications = { openNotifications(model, here) },
                            openSearch = ::openSearch,
                            signIn = { signInOpen = true },
                            compose = if (here.isGuest || page == null || writingHere) null else ({
                                // On a thread, a reply to the post it's open on, and held, a new post, as over the bar's end.
                                NewPostButton(
                                    reply = thread != null, modifier = Modifier,
                                    write = { writeFrom(thread) },
                                    newPost = { write(Writing()) },
                                )
                            }),
                        )
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        Pane(side, false, Modifier.align(Alignment.TopCenter).widthIn(max = 640.dp).fillMaxSize())
                    }
                }
            }
            // Over the pages, and under what's opened from it: a post's menu from the conversation under a picture, what's
            // said meanwhile.
            StageView(stage)
            TabsPanel(
                tabsOpen, model, account, roomy, close = { tabsOpen = false }, say = { tell(it) },
                signIn = { tabsOpen = false; signInOpen = true },
                search = { tabsOpen = false; openSearch() },
            )
            PopoverLayer(popovers)
            // Over the tabs too: what couldn't be done from there is said while they're up.
            NoticeLayer(notices, stage, Modifier.align(Alignment.TopCenter))
            // As the account it was opened as, whichever's in front by the time something's chosen.
            menuFor?.let { (post, tell, light, by) ->
                Lights(light)
                Box(Modifier.offset { besideFinger(menuAt, windowWidth) }.size(1.dp)) { PostMenu(post, actionsFor(by), by.interactions, tell, close = { menuFor = null }) }
            }
            // A post of one of your accounts being edited, from its menu or its pencil: as that account.
            for (each in model.accounts) {
                val theirs = each.interactions
                theirs.editing?.let { post -> EditPostSheet(post, actionsFor(each), theirs) { theirs.editing = null } }
                // Who may reply to one of them and quote it, changed the same way.
                theirs.gating?.let { (post, now) ->
                    GatesPicker(now, each, close = { theirs.gating = null }) { chosen -> model.act { theirs.setGates(post, chosen, each, actions.say) } }
                }
            }
        }
    }
    // An account whose sign-in has run out, asked to be signed in again once; turned down, it's left until it's asked for.
    val again = model.signInAgain
    if (signInOpen || model.signingIn || again != null) {
        SignInSheet(model, again) {
            signInOpen = false
            model.signInAgain = null
        }
    }
}

/** An account's own profile, in its place. */
private fun openProfile(model: AppModel, account: AccountContext) {
    model.openPlace(Tab.Place.PROFILE, Page(Route.Profile(account.did), account.name, account.profile?.avatar), account.did)
}

private fun openChats(model: AppModel, account: AccountContext) =
    model.openPlace(Tab.Place.CHATS, Page(Route.Chats, "Chat"), account.did)

private fun openNotifications(model: AppModel, account: AccountContext) =
    model.openPlace(Tab.Place.NOTIFICATIONS, Page(Route.Notifications, "Notifications"), account.did)

/** Puts a search away: back to the page under it, or, where it's a tab of its own, the tab closed. */
private fun closeSearch(model: AppModel, page: Page) {
    val tab = model.tabs.tabs.firstOrNull { it.root.id == page.id || it.path.any { each -> each.id == page.id } } ?: return
    val at = tab.path.indexOfFirst { it.id == page.id }
    if (at >= 0) model.changeTabs { setPath(tab.path.take(at), tab.id) } else model.changeTabs { close(tab.id) }
}

/** How long a page takes to come in or go, and how it eases, as Material has them. */
private const val PAGE_IN = 300
private val settling = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private val leaving = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

/** How far through its move a finger draws a page back: held, it's still whole, and only fades once let go. */
private const val HELD = 0.6f

/** The most of a page's move one frame counts for, in nanoseconds: two of a 60 Hz screen's. */
private const val LONGEST_STEP = 33_000_000L

/**
 * Moves to a page, a frame at a time: once it's been drawn where it starts from, and no frame counting for more than
 * [LONGEST_STEP]. A new page can take as long to draw the first time as the whole of its move, on an older phone above
 * all: timed by the clock alone, it would be there before it was seen to come. One it was on its way from, it goes back
 * to as it came.
 */
private suspend fun SeekableTransitionState<String>.moveTo(page: String) {
    // As fast as the phone's animations are set to go: with none, simply there.
    val scale = currentCoroutineContext()[MotionDurationScale]?.scaleFactor ?: 1f
    if (scale == 0f) return snapTo(page)
    val returning = currentState == page && targetState != page
    val toward = if (returning) targetState else page
    // On from where a finger drawing back had it, if it's that page it was drawn to.
    var moved = if (targetState == toward) fraction else 0f
    seekTo(moved, toward)
    var last = withFrameNanos { it }
    while (if (returning) moved > 0f else moved < 1f) {
        val now = withFrameNanos { it }
        val step = (now - last).coerceAtMost(LONGEST_STEP) / (PAGE_IN * 1_000_000f * scale)
        moved = (if (returning) moved - step else moved + step).coerceIn(0f, 1f)
        last = now
        seekTo(moved, toward)
    }
    snapTo(page)
}

/**
 * Material's shared axis: the last page sliding a little away as it fades, then the new one sliding in after it as it
 * fades in, so the two barely show at once. From the right going deeper, from the left coming back.
 */
private fun alongside(deeper: Boolean): ContentTransform {
    val way = if (deeper) 1 else -1
    // Still sliding as it fades in, so it's seen to come: eased at both ends, not nearly there before it shows.
    return (slideInHorizontally(tween(PAGE_IN)) { way * it / 10 } + fadeIn(tween(PAGE_IN * 7 / 10, delayMillis = PAGE_IN * 3 / 10)))
        .togetherWith(slideOutHorizontally(tween(PAGE_IN)) { -way * it / 10 } + fadeOut(tween(PAGE_IN * 3 / 10, easing = leaving)))
}

/** A page drawn back by a finger, as Android's own are: a card, shrinking over the one under it, gone once let go. */
private fun drawnBack(): ContentTransform {
    val held = (PAGE_IN * HELD).toInt()
    return scaleIn(tween(PAGE_IN, easing = settling), initialScale = 0.97f).togetherWith(
        scaleOut(tween(PAGE_IN, easing = settling), targetScale = 0.9f) +
            slideOutHorizontally(tween(PAGE_IN, easing = settling)) { it / 32 } +
            fadeOut(tween(PAGE_IN - held, delayMillis = held)),
    )
}

/**
 * A tab's pages, moved between as Android's own apps move between screens: along an axis (see [alongside]), one way
 * opening a page and the other going back, or following the finger as back is drawn (see [drawnBack]), going or coming
 * back as it's let go. Another tab is simply there, as is a page whose tab changed under it.
 */
@Composable
private fun PageStack(tab: Tab, page: Page, back: Boolean, pop: () -> Unit, content: @Composable (Page) -> Unit) {
    // The pages it has, and has had while open, by id: one gone back from is still drawn as it goes.
    val known = remember(tab.id) { mutableMapOf<String, Page>() }
    val stack = listOf(tab.root) + tab.path
    for (each in stack) known[each.id] = each
    val order by rememberUpdatedState(stack.map { it.id })
    val state = remember(tab.id) { SeekableTransitionState(page.id) }
    val scope = rememberCoroutineScope()
    // Moving by itself, till a finger takes hold of it; and whether one has, or had till it's there.
    val moving = remember(tab.id) { arrayOfNulls<Job>(1) }
    var drawn by remember(tab.id) { mutableStateOf(false) }
    // How far each was scrolled and what was opened in it, kept while it's under another, till it's gone back from.
    val kept = rememberSaveableStateHolder()
    // Opened, gone back from, or put back to its first page: there, from wherever back had drawn it.
    LaunchedEffect(page.id) {
        moving[0]?.cancel()
        moving[0] = launch {
            if (state.currentState != page.id || state.targetState != page.id) state.moveTo(page.id)
            drawn = false
            for (gone in known.keys - order.toSet()) kept.removeState(gone)
        }
    }
    PredictiveBackHandler(back && tab.path.isNotEmpty()) { progress ->
        val previous = stack[stack.lastIndex - 1].id
        val here = page.id
        try {
            progress.collect { event ->
                // A press of back is no finger drawing it.
                if (event.progress == 0f && !drawn) return@collect
                moving[0]?.cancel()
                drawn = true
                state.seekTo(event.progress * HELD, previous)
            }
            pop()
        } catch (cancelled: CancellationException) {
            moving[0] = scope.launch {
                state.moveTo(here)
                drawn = false
            }
            throw cancelled
        }
    }
    rememberTransition(state, label = "page").AnimatedContent(
        transitionSpec = {
            val from = order.indexOf(initialState)
            val to = order.indexOf(targetState)
            // Deeper: the one left was under the one opened. Otherwise it's gone back from, or out of the tab now.
            val deeper = from in 0 until to
            (if (deeper || !drawn) alongside(deeper) else drawnBack()).apply {
                // Each over the ones it was opened from, the one the app came back on too.
                targetContentZIndex = to.toFloat()
            }
        },
        contentKey = { it },
    ) { id ->
        val card = drawn && transition.targetState == EnterExitState.PostExit
        val shape = RoundedCornerShape(28.dp)
        // Whole, so the one under it doesn't show through as one goes over it.
        Box(
            Modifier.fillMaxSize()
                .then(if (card) Modifier.clip(shape).border(1.dp, Parfait.colors.edge, shape) else Modifier)
                .background(Parfait.colors.paper),
        ) {
            known[id]?.let {
                kept.SaveableStateProvider(id) {
                    CompositionLocalProvider(LocalPageId provides id, LocalPageLeaving provides (transition.targetState == EnterExitState.PostExit)) { content(it) }
                }
            }
        }
    }
}

/** A page, as its route says, with its state kept as it was left. */
@Composable
private fun PageView(model: AppModel, page: Page, actions: PostActions, bottom: Int) {
    val interactions = actions.account.interactions
    val key = model.stateKey(page, actions.account.did)
    when (val route = page.route) {
        Route.Following -> FeedList(model.pageStates.getOrPut(key) { FeedState.following() } as FeedState, actions, interactions, bottom = bottom)
        is Route.Feed -> FeedScreen(
            model.pageStates.getOrPut(key) { FeedPageState(route.uri) { model.translations.readLangs } } as FeedPageState, page.id, actions, interactions, bottom,
            // Over the posts someone signed out first lands on: what parfait is, and the way in.
            welcome = actions.account.isGuest && model.accounts.isEmpty() && route.uri == Bluesky.DISCOVER_FEED,
        )
        is Route.FeedList -> ListScreen(model.pageStates.getOrPut(key) { ListPageState(route.uri) } as ListPageState, page.id, actions, interactions, bottom)
        Route.Saved -> SavedScreen(model.pageStates.getOrPut(key) { SavedState() } as SavedState, actions, interactions, bottom)
        is Route.StarterPack -> StarterPackScreen(model.pageStates.getOrPut(key) { StarterPackState(route.uri) } as StarterPackState, page.id, actions, interactions, bottom)
        Route.Chats -> ChatsScreen(actions, bottom)
        is Route.Conversation -> ConversationScreen(model.pageStates.getOrPut(key) { ConversationState(route.id, actions.account) } as ConversationState, actions, interactions, bottom)
        Route.Settings -> SettingsScreen(actions, bottom)
        is Route.SettingsPart -> SettingsPartScreen(route.section, actions, bottom)
        is Route.People -> PeopleList(model.pageStates.getOrPut(key) { PeopleState.of(route.actor, route.kind) } as PeopleState, actions, interactions, bottom = bottom)
        is Route.EditHistory -> EditHistoryScreen(route.uri, page.id, actions, bottom)
        is Route.Thread -> ThreadScreen(model.pageStates.getOrPut(key) { ThreadState(route.uri, model.opening.remove(route.uri), model.answering.remove(route.uri)) } as ThreadState, actions, interactions, bottom, page.id)
        is Route.Reader -> ReaderScreen(model.pageStates.getOrPut(key) { ReaderState(route.uri) } as ReaderState, actions, interactions, bottom, page.id)
        is Route.Profile -> ProfileScreen(model.pageStates.getOrPut(key) { ProfileState(route.actor) } as ProfileState, actions, interactions, bottom, page.id)
        Route.Notifications -> NotificationsScreen(model.pageStates.getOrPut(key) { NotificationsState() } as NotificationsState, actions, interactions, bottom)
        is Route.Search -> SearchScreen(model.pageStates.getOrPut(key) { SearchState(route.query) } as SearchState, page, model, actions, interactions, bottom)
        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("${page.title} isn't available on Android yet.", style = MaterialTheme.typography.bodyLarge, color = Parfait.colors.faint)
        }
    }
}

/** A new post, round, lifted off the page over the bar's end; on a thread, a reply, and held, a new post all the same. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NewPostButton(reply: Boolean, modifier: Modifier, write: () -> Unit, newPost: () -> Unit) {
    val colors = Parfait.colors
    Box(
        modifier.size(52.dp).liftedButton()
            .combinedClickable(onClickLabel = if (reply) "Reply" else "New post", onClick = write, onLongClickLabel = "New post", onLongClick = newPost),
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(reply, animationSpec = tween(180), label = "sign") { replies ->
            Icon(if (replies) Icons.Reply else Icons.Compose, if (replies) "Reply" else "New post", Modifier.size(20.dp), tint = colors.ink)
        }
    }
}

/** A round button on the bar, the size of the pill's height: a guest's search, in the bell and chats' place. */
@Composable
private fun RoundButton(icon: ImageVector, label: String, action: () -> Unit) {
    Box(
        Modifier.size(52.dp).liftedButton().clickable(onClickLabel = label, onClick = action),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(20.dp), tint = Parfait.colors.ink) }
}

/** One of the inbox's two halves: the bell, or chats. */
private class InboxHalf(val icon: ImageVector, val label: String, val lit: Boolean, val dot: Boolean, val open: () -> Unit)

/**
 * The account's notifications and chats, a gold dot on each when there's something new: one pill, as one place to
 * look, the half you're in lit, as the section you're in is in a row of them: a circle inside, its sign in gold.
 */
@Composable
private fun InboxPill(halves: List<InboxHalf>, vertical: Boolean = false) {
    val colors = Parfait.colors
    // Down the screen's side, one over the other.
    val stack: @Composable (@Composable () -> Unit) -> Unit = { content ->
        if (vertical) Column(Modifier.width(52.dp).lifted(CircleShape)) { content() } else Row(Modifier.height(52.dp).lifted(CircleShape)) { content() }
    }
    stack {
        for (half in halves) {
            // Lit as it's come to, and unlit as it's left, rather than at once; each half giving a little as it's pressed.
            val lit by animateFloatAsState(if (half.lit) 1f else 0f, spring(stiffness = Spring.StiffnessMediumLow), label = "lit")
            Box(
                Modifier.size(52.dp).pressSpring(0.88f).clip(CircleShape).clickable(onClickLabel = half.label, onClick = half.open)
                    .semantics { selected = half.lit },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.matchParentSize().padding(4.dp)
                        .graphicsLayer {
                            alpha = lit
                            scaleX = 0.7f + 0.3f * lit
                            scaleY = 0.7f + 0.3f * lit
                        }
                        .background(colors.ink.copy(alpha = 0.1f), CircleShape),
                )
                // As big as its sign, so the sign's in the circle's middle and the dot on its corner.
                Box(Modifier.size(20.dp)) {
                    Icon(half.icon, half.label, Modifier.size(20.dp), tint = lerp(colors.ink, colors.goldInk, lit))
                    if (half.dot) {
                        NewsDot(Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-2).dp))
                    }
                }
            }
        }
    }
}

/**
 * On a wide window (a foldable opened out, a tablet, a phone on its side), what's at the foot of a tab is down the screen's
 * leading edge instead, at its foot, under a thumb, as the iOS app has it on a screen with a bar down its side and as
 * Android's own apps put a navigation rail there: the page runs top to bottom, with nothing under it. A pill of the way
 * back, your picture (tapped, your profile; held, your accounts; swiped up or down, the next account) and the tab by its
 * sign (tapped, all your tabs; something new for another account, a dot on it); under it, notifications and chats, and a
 * new post. As the tab in front.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SideBar(
    model: AppModel, account: AccountContext, tab: Tab?,
    openTabs: () -> Unit, openAccounts: () -> Unit, openProfile: () -> Unit, openNotifications: () -> Unit, openChats: () -> Unit,
    openSearch: () -> Unit, signIn: () -> Unit,
    /** A new post, or on a thread a reply, at the foot: none where nothing's to be written just now. */
    compose: (@Composable () -> Unit)?,
) {
    // Felt, as the iOS app has it: holding for the accounts, and stepping to the next one.
    val felt = LocalHapticFeedback.current
    val colors = Parfait.colors
    val alone = account.isGuest && model.accounts.isEmpty()
    val canGoBack = tab != null && model.canGoBack(tab)
    var steppedUp by remember { mutableStateOf(true) }
    Column(
        // Not clear of the keyboard, which it's left under rather than squeezed by; taller than the screen is, it scrolls.
        Modifier.fillMaxHeight().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
            .verticalScroll(rememberScrollState(Int.MAX_VALUE)).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.width(52.dp).lifted(CircleShape), horizontalAlignment = Alignment.CenterHorizontally) {
            if (canGoBack) {
                Box(
                    Modifier.fillMaxWidth().height(46.dp).clip(CircleShape).clickable(onClickLabel = "Back") {
                        model.goBack(tab)
                    },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Back, "Back", Modifier.size(20.dp), tint = colors.ink) }
            } else if (tab != null && tab.current.id in LocalFarDown.current.pages) {
                Box(
                    Modifier.fillMaxWidth().height(46.dp).clip(CircleShape).clickable(onClickLabel = "Back to top") { model.scrollToTop(tab.id) },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.ToTop, "Back to top", Modifier.size(20.dp), tint = colors.ink) }
            }
            // Whose these tabs are: round in the pill's round end, as in a round button.
            if (!alone) {
                Box(
                    Modifier.fillMaxWidth().height(52.dp).clip(CircleShape)
                        .combinedClickable(onClickLabel = if (account.isGuest) "Show accounts" else "Open your profile", onClick = openProfile, onLongClickLabel = "Show accounts", onLongClick = { felt.performHapticFeedback(HapticFeedbackType.LongPress); openAccounts() })
                        .pointerInput(account.did) {
                            // Up or down, the next account, as the bar's pill takes it.
                            var moved = 0f
                            detectVerticalDragGestures(onDragStart = { moved = 0f }, onDragEnd = {
                                if (abs(moved) > 24) model.account(if (moved < 0) 1 else -1, account.did)?.let { next ->
                                    steppedUp = moved < 0
                                    felt.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    model.switchAccount(next)
                                }
                            }) { change, amount ->
                                moved += amount
                                change.consume()
                            }
                        }
                        .semantics {
                            contentDescription = account.pictureLabel
                            customActions = listOf(CustomAccessibilityAction("Accounts") { openAccounts(); true })
                        },
                    contentAlignment = Alignment.Center,
                ) { SteppedPicture(account, steppedUp) { Avatar(it.profile?.avatar, 34, name = it.name) } }
            }
            // The tab by what it was opened on: what's open in it now is the page itself.
            Box(
                Modifier.fillMaxWidth().height(52.dp).clip(CircleShape)
                    .combinedClickable(onClickLabel = "Show tabs", onClick = openTabs, onLongClickLabel = "Show accounts", onLongClick = { felt.performHapticFeedback(HapticFeedbackType.LongPress); openAccounts() })
                    .semantics { contentDescription = tab?.root?.title?.ifBlank { null } ?: "Tabs" },
                contentAlignment = Alignment.Center,
            ) {
                Box {
                    TabSign(tab)
                    // Another account with something new: its tabs are a tap away, as the pill at the foot shows them.
                    if (model.withNews(account.did).isNotEmpty()) {
                        NewsDot(Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-3).dp))
                    }
                }
            }
        }
        if (alone) {
            Box(
                Modifier.size(52.dp).liftedButton().clickable(onClickLabel = "Sign in", onClick = signIn),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Account, "Sign in", Modifier.size(20.dp), tint = colors.goldInk) }
        }
        if (account.isGuest) RoundButton(Icons.Search, "Search", action = openSearch)
        else {
            val bell = InboxHalf(Icons.Bell, "Notifications", tab?.place == Tab.Place.NOTIFICATIONS, account.unread > 0, openNotifications)
            val chats = InboxHalf(Icons.Chats, "Chat", tab?.place == Tab.Place.CHATS, account.chatUnread > 0, openChats).takeIf { account.chat != null }
            InboxPill(listOfNotNull(bell, chats), vertical = true)
        }
        compose?.invoke()
    }
}

/** What that picture is called: whose it is, by handle once that's known, as the iOS app says it. */
private val AccountContext.pictureLabel: String
    get() = if (isGuest) "Guest" else profile?.handle?.let { "Your profile, @$it" } ?: "Your profile"

/**
 * The picture of whose tabs these are: stepped to by a swipe, it pushes the one before it out of its place, the way the
 * finger went, as the iOS app's does.
 */
@Composable
private fun SteppedPicture(account: AccountContext, up: Boolean, picture: @Composable (AccountContext) -> Unit) {
    AnimatedContent(
        account, contentKey = { it.did }, label = "whose",
        transitionSpec = {
            val way = if (up) 1 else -1
            (slideInVertically(BAR_SPRING_OFFSET) { it * way } + fadeIn(tween(200)))
                .togetherWith(slideOutVertically(BAR_SPRING_OFFSET) { -it * way } + fadeOut(tween(160)))
                .using(null)
        },
    ) { picture(it) }
}

/** A tab's sign down the side, by what it was opened on: its picture where it has one, else the sign of the place it is. */
@Composable
private fun TabSign(tab: Tab?) {
    val colors = Parfait.colors
    val root = tab?.root
    val image = root?.image
    if (image != null) {
        // A feed's or a list's squared off, as their pictures are elsewhere; someone's round.
        if (root.route is Route.Feed || root.route is Route.FeedList) {
            SmallPicture(image, Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)))
        } else {
            Avatar(image, 28)
        }
        return
    }
    val sign = when (root?.route) {
        Route.Following -> Icons.Home
        Route.Notifications -> Icons.Bell
        Route.Chats -> Icons.Chats
        Route.Saved -> Icons.Bookmark
        is Route.Search -> Icons.Search
        else -> Icons.Feed
    }
    Icon(sign, null, Modifier.size(20.dp), tint = colors.ink)
}

/** How wide the way back or up on the bar's pill is to be tapped in; and how long after it's gone a tap there is taken for one meant for it. */
private const val ARROW_WIDTH = 44
private const val ARROW_GRACE_MS = 500L

/** How the bar's pill moves as the way back comes and goes: a quick spring that settles without a bounce. */
private val BAR_SPRING_SIZE = spring<IntSize>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
private val BAR_SPRING_OFFSET = spring<IntOffset>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
private val BAR_SPRING_DP = spring<Dp>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)

/**
 * At the bottom, where a thumb reaches, floating over the page as it fades out under it: the tab in front, by name, on
 * a pill. Tapped, it opens all the tabs and the accounts with them; swiped along, it steps to the next one. On it, the
 * account's picture: its profile, or held, the accounts; and after that, the way back, or up, when there's one. Beside it, a
 * new post; for a guest, signing in.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bar(
    model: AppModel,
    account: AccountContext,
    shown: Tab?,
    motion: BarMotion,
    openTabs: () -> Unit,
    openAccounts: () -> Unit,
    openProfile: () -> Unit,
    openNotifications: () -> Unit,
    openChats: () -> Unit,
    openSearch: () -> Unit,
    signIn: () -> Unit,
    /** Two side by side: this one alone again, at the end of its pill. */
    showAlone: (() -> Unit)? = null,
) {
    // It moves as the page does, once that's been drawn (see moveTo): on a slow phone, that takes as long as the bar's move.
    val (tab, whose) = produceState(shown to account, shown, account) {
        repeat(2) { withFrameNanos { } }
        value = shown to account
    }.value
    // Which way the last account was stepped to, for its picture to come that way.
    var steppedUp by remember { mutableStateOf(true) }
    // Felt, as the iOS app has it: holding for the accounts, and stepping to the next one.
    val felt = LocalHapticFeedback.current
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    val leftHanded = LocalLeftHanded.current
    val alone = account.isGuest && model.accounts.isEmpty()
    val canGoBack = tab != null && model.canGoBack(tab)
    // Nowhere back to, and well down the page: the way back up, where back would be, as the iOS app has it.
    val farUp = tab != null && !canGoBack && tab.current.id in LocalFarDown.current.pages
    // When that arrow last left the pill: the name slides into its place, where a tap meant for it can still come.
    val arrowLeft = remember { longArrayOf(0L) }
    if (canGoBack || farUp) DisposableEffect(Unit) { onDispose { arrowLeft[0] = SystemClock.uptimeMillis() } }
    // Where the last touch on the pill was, along it.
    val touched = remember { floatArrayOf(0f) }
    val arrowEnd = with(LocalDensity.current) { ((if (alone) 4 else 44) + ARROW_WIDTH).dp.toPx() }
    Row(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = BAR_ROOM.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // What's beside the pill, at the screen's edge: signing in, or the round buttons. Mirrored for a left hand, chats
        // still at the screen's edge, the bell inside it, as the iOS app has them.
        val ends: @Composable RowScope.() -> Unit = {
            val signInPill: @Composable () -> Unit = {
                if (alone) {
                    Box(
                        Modifier.height(52.dp).liftedButton().clickable(onClick = signIn).padding(horizontal = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("Sign in", style = type.titleMedium, color = colors.goldInk) }
                }
            }
            if (!leftHanded) signInPill()
            if (account.isGuest) RoundButton(Icons.Search, "Search", action = openSearch)
            else {
                // Notifications and chats in one pill, as one place to look, as the iOS app has them.
                val bell = InboxHalf(Icons.Bell, "Notifications", tab?.place == Tab.Place.NOTIFICATIONS, account.unread > 0, openNotifications)
                val chats = InboxHalf(Icons.Chats, "Chat", tab?.place == Tab.Place.CHATS, account.chatUnread > 0, openChats)
                    .takeIf { account.chat != null }
                InboxPill(listOfNotNull(bell, chats).let { if (leftHanded) it.reversed() else it })
            }
            if (leftHanded) signInPill()
        }
        val beside: @Composable () -> Unit = {
            Row(motion.beside, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { ends() }
        }
        if (leftHanded) beside()
        Row(
            Modifier
                .weight(1f)
                .height(52.dp)
                .then(motion.pill)
                // Not giving as a whole when pressed: the way back and your picture in it are buttons of their own.
                .lifted(CircleShape)
                .pointerInput(Unit) {
                    awaitEachGesture { touched[0] = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position.x }
                }
                .combinedClickable(
                    // Nothing for a tap where the arrow was, too soon after it's gone.
                    onClickLabel = "Show tabs", onClick = { if (touched[0] > arrowEnd || SystemClock.uptimeMillis() - arrowLeft[0] >= ARROW_GRACE_MS) openTabs() },
                    onLongClickLabel = "Show accounts", onLongClick = { felt.performHapticFeedback(HapticFeedbackType.LongPress); openAccounts() },
                )
                .pointerInput(tab?.id, account.did) {
                    // Sideways, the next tab of this account; up or down, the next account.
                    var moved = Offset.Zero
                    var sideways: Boolean? = null
                    detectDragGestures(
                        onDragStart = {
                            moved = Offset.Zero
                            sideways = null
                        },
                        onDragEnd = {
                            if (sideways == true) {
                                val active = model.tabs.active
                                if (active != null && abs(moved.x) > 80) {
                                    model.tabs.neighbour(active, if (moved.x < 0) 1 else -1)?.let { next -> model.changeTabs { activate(next.id) } }
                                }
                            } else if (sideways == false && abs(moved.y) > 24) {
                                model.account(if (moved.y < 0) 1 else -1, account.did)?.let { next ->
                                    steppedUp = moved.y < 0
                                    felt.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    model.switchAccount(next)
                                }
                            }
                        },
                        onDrag = { change, amount ->
                            moved += amount
                            if (sideways == null) sideways = abs(moved.x) >= abs(moved.y)
                            change.consume()
                        },
                    )
                }
                .semantics {
                    customActions = listOf(CustomAccessibilityAction("Accounts") { openAccounts(); true })
                }
                .then(motion.inside),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Whose these tabs are, always in sight, and always there: it's the way back that comes and goes beside it.
            if (!alone) {
                val press = remember { MutableInteractionSource() }
                Box(
                    Modifier.padding(start = 8.dp).then(motion.picture).semantics { contentDescription = account.pictureLabel }
                        .combinedClickable(
                            press, indication = null, onClickLabel = if (account.isGuest) "Show accounts" else "Open your profile", onClick = openProfile,
                            onLongClickLabel = "Show accounts", onLongClick = { felt.performHapticFeedback(HapticFeedbackType.LongPress); openAccounts() },
                        ),
                ) {
                    SteppedPicture(whose, steppedUp) { Avatar(it.profile?.avatar, 36) }
                    // Lit in the picture's place, where it's not cut off as it moves.
                    Box(Modifier.matchParentSize().clip(CircleShape).indication(press, ripple()))
                }
            }
            // The way back, or up: after the picture, as the iOS app has it, not before it in the screen's corner, which a right
            // thumb has to stretch for. Popped in and out in its place, the name making room.
            AnimatedVisibility(
                canGoBack || farUp,
                // With no picture, in the middle of the pill's round end.
                Modifier.padding(start = if (alone) 4.dp else 0.dp),
                enter = expandHorizontally(BAR_SPRING_SIZE, Alignment.Start, clip = false) + scaleIn(spring(0.6f, Spring.StiffnessMediumLow), 0.5f) + fadeIn(tween(160)),
                exit = shrinkHorizontally(BAR_SPRING_SIZE, Alignment.Start, clip = false) + scaleOut(tween(120), 0.5f) + fadeOut(tween(120)),
            ) {
                // Which it is as it's shown: kept as it goes, rather than turning into the other on its way out.
                var up by remember { mutableStateOf(!canGoBack) }
                if (canGoBack || farUp) up = !canGoBack
                PillButton(if (up) "Back to top" else "Back", ARROW_WIDTH.dp, onClick = {
                    val on = shown ?: return@PillButton
                    if (up) model.scrollToTop(on.id) else model.goBack(on)
                }) { Icon(if (up) Icons.ToTop else Icons.Back, if (up) "Back to top" else "Back", Modifier.size(20.dp), tint = colors.ink) }
            }
            // Further from the arrow than that is from the picture.
            val nameStart by animateDpAsState(if (canGoBack || farUp) 3.dp else if (alone) 20.dp else 10.dp, BAR_SPRING_DP, label = "name")
            // The page's name, slid a little the way it's gone: in from the end going in, from the start coming back.
            val depth = tab?.path?.size ?: 0
            AnimatedContent(
                Triple(tab?.id, depth, tab?.current?.title),
                // Kept to its own room, so the name going out never passes under what's beside it.
                Modifier.weight(1f).padding(start = nameStart, end = 8.dp).clipToBounds(),
                transitionSpec = {
                    val sameTab = initialState.first == targetState.first
                    val inward = targetState.second >= initialState.second
                    val shift = if (!sameTab) 0 else if (inward) 1 else -1
                    // No size of its own to animate: the pill's room already moves, and the two at once put the name
                    // under the picture for a moment.
                    (slideInHorizontally(BAR_SPRING_OFFSET) { it / 6 * shift } + fadeIn(tween(180, 60)))
                        .togetherWith(slideOutHorizontally(BAR_SPRING_OFFSET) { -it / 6 * shift } + fadeOut(tween(120)))
                        .using(null)
                },
                contentAlignment = Alignment.CenterStart,
                // The same name, on another account's tab: left as it is.
                contentKey = { (_, inside, title) -> inside to title },
                label = "title",
            ) { (_, inside, title) ->
                Column(Modifier.fillMaxWidth()) {
                    // Inside a feed: the feed it's in, small over the page's name. Not with the phone's text much larger: the
                    // two lines wouldn't fit in the pill.
                    if (tab != null && inside > 0 && LocalDensity.current.fontScale <= 1.3f) {
                        Text(tab.root.title, style = type.labelMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(title ?: "parfait", style = type.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            // Who else has something new, small, at the pill's end: whose it is said, not just that there's something.
            // Two, one over the other; past that, the first and how many more.
            val others = model.withNews(account.did)
            if (others.isNotEmpty()) {
                Box(Modifier.padding(end = 8.dp).semantics(mergeDescendants = true) {
                    val names = others.map { it.name }
                    contentDescription = "Unread notifications or messages for " +
                        if (names.size < 3) names.joinToString(" and ") else names.dropLast(1).joinToString(", ") + ", and " + names.last()
                }) {
                    Avatar(others[0].profile?.avatar, 22, modifier = Modifier.border(1.5.dp, colors.gold, CircleShape))
                    if (others.size == 2) {
                        Avatar(others[1].profile?.avatar, 22, modifier = Modifier.offset(x = 10.dp, y = 6.dp).border(1.5.dp, colors.gold, CircleShape))
                    } else if (others.size > 2) {
                        Box(
                            Modifier.offset(x = 12.dp, y = 8.dp).size(18.dp).clip(CircleShape).background(colors.gold),
                            contentAlignment = Alignment.Center,
                        ) { Text("+${others.size - 1}", style = type.labelSmall, color = colors.paper) }
                    }
                }
                if (others.size > 1) Spacer(Modifier.width(10.dp))
            }
            // In from the pill's end, as the iOS app's; two side by side, the way back to one there.
            if (showAlone != null) {
                PillButton("Show alone", 44.dp, onClick = showAlone) { Icon(Icons.ShowAlone, "Show alone", Modifier.size(20.dp), tint = colors.ink) }
            } else {
                Spacer(Modifier.width(6.dp))
            }
        }
        if (!leftHanded) beside()
    }
}

/**
 * Your accounts, the whole bar theirs, grown out of its pill: each picture, the one you're on ringed in gold and something
 * new a gold dot; then another to add, and the settings of the one you're on at the far end. Where they don't all fit,
 * the pictures slide along, the rest staying in sight.
 */
@Composable
private fun AccountsBar(model: AppModel, account: AccountContext, motion: BarMotion, close: () -> Unit, openProfile: () -> Unit, signIn: () -> Unit) {
    val colors = Parfait.colors
    Row(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = BAR_ROOM.dp, bottom = 8.dp),
    ) {
        Row(
            Modifier.weight(1f).height(52.dp).then(motion.pill).lifted(CircleShape).then(motion.inside).padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                // Held and slid along into another order, as in the list of tabs.
                AccountsStrip(
                    model, model.switchable(account.did), account, DpSize(44.dp, 52.dp), step = 44.dp, Modifier.weight(1f, fill = false),
                ) { each, place ->
                    val current = each.did == account.did
                    // Something new, for any of them: the bell and chats are put away while this is up.
                    val news = each.unread + each.chatUnread > 0
                    PillButton(
                        // A guest's tap only puts the row away: nothing to say it does.
                        if (!current) "Switch to ${each.name}" else if (!each.isGuest) "Open your profile" else null, 44.dp,
                        modifier = place.at.semantics { if (current) selected = true },
                        onClick = {
                            close()
                            if (!current) model.switchAccount(each.did) else if (!each.isGuest) openProfile()
                        },
                        over = {
                            if (news) {
                                NewsDot(Modifier.align(Alignment.TopEnd).padding(top = 7.dp, end = 3.dp), 12.dp, colors.paper)
                            }
                            Box(Modifier.matchParentSize().then(place.holds))
                        },
                    ) {
                        Avatar(
                            each.profile?.avatar, 32,
                            modifier = (if (current) motion.picture.border(2.dp, colors.gold, CircleShape) else Modifier).padding(2.5.dp),
                        )
                    }
                }
                AccountsRound(Icons.Add, "Add account") {
                    close()
                    signIn()
                }
            }
            // The settings at the far end, as at the foot of the tabs.
            if (!account.isGuest) {
                // In their own place, as the iOS app has them, as chats and notifications are.
                AccountsRound(Icons.SectionSettings, "Settings", "Open Settings") {
                    close()
                    model.openPlace(Tab.Place.SETTINGS, Page(Route.Settings, "Settings"), account.did)
                }
            }
        }
    }
}

@Composable
private fun AccountsRound(icon: ImageVector, label: String, clickLabel: String = label, action: () -> Unit) {
    val colors = Parfait.colors
    PillButton(clickLabel, 44.dp, circle = 37.dp, onClick = action) {
        Box(Modifier.matchParentSize().background(colors.ink.copy(alpha = 0.06f)))
        Icon(icon, label, Modifier.size(20.dp), tint = colors.ink)
    }
}

/**
 * A button in one of the bar's pills: the whole of its place, the pill's full height, takes a finger, but what lights as
 * it's pressed and held is a circle round its sign, as Android's own icon buttons light, rather than a block the pill's
 * round end cuts off on one side and leaves square on the other.
 */
@Composable
private fun PillButton(
    label: String?, width: Dp, modifier: Modifier = Modifier, circle: Dp = 40.dp, onClick: () -> Unit,
    /** Over it, outside the circle: a dot on its corner, say. */
    over: @Composable BoxScope.() -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    Box(
        modifier.size(width = width, height = 52.dp).clickable(press, indication = null, onClickLabel = label, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(circle).clip(CircleShape).indication(press, ripple()),
            contentAlignment = Alignment.Center,
            content = content,
        )
        over()
    }
}

/**
 * Why the account a reply's from can't reply to its post, once Bluesky has said, as the web says it: asked as that
 * account, once for each account and post, and only for another of yours than the page's, which the post already speaks
 * for. Until it's said, or when it can't be told, nothing: left to Bluesky to refuse.
 */
@Composable
private fun cantReply(post: PostView, from: AccountContext, page: AccountContext): String? {
    val why by produceState<String?>(null, from.did, post.uri, page.did) {
        value = null
        if (from.did != page.did) value = from.client.whyCantReply(post, from.name)
    }
    return why
}

/** Signing in with a Bluesky account, by handle: its server's own page opens to approve it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SignInSheet(model: AppModel, again: AccountContext?, close: () -> Unit) {
    var handle by remember(again) { mutableStateOf(again?.let { it.profile?.handle ?: it.did } ?: "") }
    val colors = Parfait.colors
    ModalBottomSheet(close, sheetState = wholeSheet(held = model.signingIn), containerColor = colors.paper) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(if (again != null) "Sign in again" else "Sign in", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, color = colors.ink)
            Text(
                when {
                    again == null -> "You'll be redirected to your hosting provider to sign in. parfait never sees your password."
                    again.expired -> again.profile?.handle?.let { "Your sign-in to @$it has expired." } ?: "Your sign-in has expired."
                    again.settingsRefused -> "Signing in again lets parfait read your saved feeds and settings."
                    else -> "Signing in again lets parfait send notifications to this phone."
                },
                color = colors.muted,
            )
            OutlinedTextField(
                handle, { handle = it }, Modifier.fillMaxWidth().semantics { contentType = ContentType.Username }, label = { Text("Handle") }, placeholder = { Text("you.bsky.social") },
                singleLine = true, enabled = !model.signingIn,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onGo = { if (handle.isNotBlank()) model.signIn(handle) }),
            )
            model.signInError?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.liveInk) }
            Button(
                { model.signIn(handle) }, modifier = Modifier.fillMaxWidth(), enabled = handle.isNotBlank() && !model.signingIn,
                colors = ButtonDefaults.buttonColors(containerColor = colors.ink, contentColor = colors.paper), shapes = ButtonDefaults.shapes(),
            ) {
                Text(if (model.signingIn) "Waiting for your approval…" else "Sign in")
            }
            val context = LocalContext.current
            // Agreed to before anything's posted, as Google Play asks.
            Text(
                buildAnnotatedString {
                    append("By signing in, you agree to the ")
                    val look = TextLinkStyles(SpanStyle(color = colors.muted, textDecoration = TextDecoration.Underline))
                    withLink(LinkAnnotation.Clickable("terms", look) { context.openInBrowser("https://parfait.social/terms") }) { append("terms") }
                    append(".")
                },
                Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = colors.faint, textAlign = TextAlign.Center,
            )
            // Nowhere here to make an account: Google Play would then want a way to delete it here too, which a sign-in can't.
        }
    }
    // Signed in: the sheet goes.
    val before = remember { model.accounts.size }
    LaunchedEffect(model.accounts.size) { if (model.accounts.size > before) close() }
}

/**
 * Where a post's menu drops from: where the finger came down, or as near it as leaves the menu, at its widest, clear of both of
 * the screen's sides. Material would put one that fits on neither side of the finger flush against the edge.
 */
private fun Density.besideFinger(at: Offset, window: Dp): IntOffset {
    val margin = 8.dp.toPx()
    val menu = (POST_MENU + 8).dp.toPx()
    val width = window.toPx()
    val x = if (at.x < width / 2) minOf(at.x, maxOf(margin, width - menu)) else maxOf(at.x, minOf(menu, width - margin))
    return IntOffset(x.roundToInt(), at.y.roundToInt())
}

/** A post's menu that's open: its post, what to tell of it to the feed it came from, and its row's light. */
private data class OpenMenu(val post: PostView, val tell: FeedTell?, val light: PostLight, val by: AccountContext)

/** Where a finger last came down on the screen: not state, so noting it draws nothing again. */
private class PressSpot {
    var at = Offset.Zero
}

/**
 * Whether what's said to an account is in front already, in a tab: in its notifications, or in the thread it answers a post
 * of, which is read again for it to show there, nothing moving.
 */
private fun AppModel.isInFront(tab: Tab, pushed: PushedNotification, story: PushStory): Boolean = when (tab.current.route) {
    Route.Notifications -> tab.account == pushed.recipient
    is Route.Thread -> {
        val thread = pageStates[stateKey(tab.current, tab.account)] as? ThreadState
        val answered = story.post?.record?.reply?.parent?.uri
        val here = thread != null && (thread.shows(pushed.uri) || (answered != null && thread.shows(answered)))
        if (here) act { thread.load(context(tab.account)) }
        here
    }
    else -> false
}
