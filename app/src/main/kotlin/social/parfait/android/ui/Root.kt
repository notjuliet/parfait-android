package social.parfait.android.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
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
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import social.parfait.android.AccountContext
import social.parfait.android.AppModel
import social.parfait.android.Arrival
import social.parfait.kit.Bluesky
import social.parfait.kit.Compose
import social.parfait.kit.Draft
import social.parfait.kit.FeedEvent
import social.parfait.kit.Links
import social.parfait.kit.Page
import social.parfait.kit.PostView
import social.parfait.kit.RecordRef
import social.parfait.kit.Route
import social.parfait.kit.Tab
import social.parfait.kit.TabList
import social.parfait.kit.arrived
import social.parfait.kit.conversations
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
    // What's been done here as each account, kept as long as the app's open: shared by its panes, its menus and its writing.
    val interactionsBy = remember { mutableMapOf<String, Interactions>() }
    fun interactionsFor(did: String): Interactions = interactionsBy.getOrPut(did) { Interactions() }
    val interactions = interactionsFor(account.did)
    var tabsOpen by remember { mutableStateOf(false) }
    var signInOpen by remember { mutableStateOf(false) }
    // Signed in: the sheet asking for a handle goes too. (Turned down or gone wrong, it stays, to try again.)
    LaunchedEffect(model) { model.signedIn.collect { signInOpen = false } }
    var writing by remember { mutableStateOf<Writing?>(null) }
    // A search being typed over the page in front, before it's a page of its own: looked for, the results open as one.
    var typingSearch by remember { mutableStateOf<SearchState?>(null) }
    var menuFor by remember { mutableStateOf<Pair<PostView, FeedTell?>?>(null) }
    // Where a finger last came down, kept without drawing anything again: a post's menu drops there (at its "…", or beside
    // the post held), as the iOS app's does.
    val pressed = remember { PressSpot() }
    var menuAt by remember { mutableStateOf(Offset.Zero) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // Pictures and videos opened out of posts, over everything.
    val stage = remember { Stage() }
    stage.autoplay = model.autoplay
    stage.generatedAlt = model.generatedAlt

    /** Said briefly at the foot of the screen; with View, which opens it, where there's a post to go to. */
    fun tell(words: String, view: PostView? = null, action: Pair<String, () -> Unit>? = null, otherwise: (() -> Unit)? = null) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val answer = snackbar.showSnackbar(
                words, actionLabel = view?.let { "View" } ?: action?.first,
                duration = if (view != null || action != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (answer == SnackbarResult.ActionPerformed) {
                if (view != null) model.push(Route.Thread(view.uri), view.pageTitle, view.author.avatar)
                else action?.second?.invoke()
            } else {
                otherwise?.invoke()
            }
        }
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

    /** A new post or a quote opened in the bar, in place of a reply there; a new one given its draft's id now, to know it by. */
    fun write(open: Writing) {
        replying = null
        writing = if (open.draft == null && open.replyTo == null) open.copy(draft = UUID.randomUUID().toString()) else open
    }

    /** Put away: what's written kept in Drafts, said so, with a way to throw it away. */
    fun putAwayWriting() {
        val id = writing?.draft ?: return
        writing = null
        if (model.drafts.worthKeeping(id)) tell("Saved to drafts", action = "Discard" to { throwAwayDraft(id) })
    }

    /** Put away: what's written kept for the post, said so, with a way to throw it away. */
    fun putAwayReply() {
        val post = replying ?: return
        replying = null
        val id = Draft.replyId(post.uri)
        if (model.drafts.worthKeeping(id)) {
            tell("Reply saved", action = "Discard" to { throwAwayDraft(id) })
        }
    }

    val context = LocalContext.current

    /** Likes a post as another of your accounts, from where it's seen as this one, or takes that one's like back: counted here at once, said, with Undo. */
    fun likeAs(post: PostView, other: AccountContext) {
        val name = other.name
        // The count it's liked against, as it's seen here.
        val base = post.likeCount
        model.act {
            val done = interactionsFor(other.did).toggleLikeSeenElsewhere(post, other)
            if (done == null) {
                tell("Couldn't like as $name")
                return@act
            }
            val (was, now) = done
            OthersLikes.note(post.uri, other.did, liked = now, was = was, base = base)
            tell(if (now) "Liked as $name" else "Unliked as $name", action = "Undo" to { likeAs(post, other) })
        }
    }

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
            onMenu = { post, tell ->
                menuAt = pressed.at
                menuFor = post to tell
            },
            say = { words -> tell(words) },
            likeAs = ::likeAs,
        )
    }
    val actions = actionsFor(account)
    // A link the app was opened with, or words shared with it: opened as the account in front, in its tab in front.
    LaunchedEffect(model.arriving) {
        val arrival = model.arriving ?: return@LaunchedEffect
        model.arriving = null
        when (arrival) {
            is Arrival.Link -> {
                val host = Uri.parse(arrival.url).host?.lowercase()?.removePrefix("www.")
                // parfait.social's own, leading to nothing here: said, as the iOS app says it, rather than opened elsewhere.
                if (host == "parfait.social" && Links.target(arrival.url) == null) tell("Couldn't find what that link leads to")
                else actions.open(arrival.url) { context.openInBrowser(it) }
            }
            is Arrival.Words -> if (account.isGuest) tell("Sign in to post that") else write(Writing(text = arrival.text))
        }
    }
    // How many notifications and chats are new, for every account, asked now and then while the app's in front: the one
    // in front for its bell and chats, the others for their pictures at the end of the bar.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(model.accounts, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // Chats follow their log, a small question that says when to read the list again; notifications are asked for.
            for (each in model.accounts) {
                val chat = each.chat ?: continue
                val following = each.following ?: continue
                launch {
                    suspend fun check() = quietly {
                        val (chats, _) = chat.conversations(false)
                        val (requests, _) = chat.conversations(true)
                        each.chatUnread = unreadChats(chats + requests, each.did)
                    }
                    check()
                    following.follow(30_000) { logs -> if (following.changesList(logs)) launch { check() } }
                }
            }
            while (true) {
                for (each in model.accounts) quietly { each.checkUnread() }
                delay(60_000)
            }
        }
    }

    /** Something sent: a reply counted on the post it answers at once; then said once Bluesky has it. */
    fun afterSending(answered: PostView?, sent: RecordRef, carriedTo: AccountContext? = null, quoted: String? = null) {
        val from = carriedTo ?: account
        val noted = interactions
        if (answered != null) noted.noteReply(sent.uri, answered.uri, had = noted.replyCount(answered))
        // Answered or quoted, a post from a feed that asks: told, as the account it was seen as.
        answered?.let { account.telling?.interacted(it.uri, FeedEvent.REPLY) }
        quoted?.let { account.telling?.interacted(it, FeedEvent.QUOTE) }
        // Said once Bluesky has it, as the iOS app does: a new post's then at the top of Following, a reply under the
        // post it answers, and View opens it. Said without View if it's slow to come.
        model.act {
            val made = from.client.arrived(sent.uri)
            // Sent as another of yours than the page's: said whose it went as, as the iOS app does.
            if (answered == null) {
                made?.let { model.posted(it, from) }
                tell(if (carriedTo == null) "Posted" else "Posted as ${carriedTo.name}", made)
            } else {
                made?.let { noted.noteSent(it, under = answered.uri) }
                tell(if (carriedTo == null) "Reply sent" else "Replied as ${carriedTo.name}", made)
            }
        }
    }

    // Room for two side by side: a tablet, or a phone that opens out.
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val roomy = windowWidth >= 720.dp
    // Wide, one tab shown: the bar down the screen's side (see SideBar). Two side by side keep a bar each, to tell them
    // apart by, as the iOS app has them.
    val aside = windowWidth >= 600.dp && !(roomy && model.tabs.sideBySide)

    // The accounts, risen in the bar's place: put away by Back, a tap on the page, or picking one.
    var accountsUp by remember { mutableStateOf(false) }
    BackHandler(enabled = accountsUp) { accountsUp = false }

    // Back from one of the account's places, at its first page: to the tab it was come to from. A page back within a tab
    // is the page stack's (see PageStack), followed as it's drawn.
    BackHandler(enabled = tab != null && tab.path.isEmpty() && tab.place != null) {
        val current = model.tabs.activeTab ?: return@BackHandler
        model.tabs.cameFrom(current.id)?.let { back -> model.changeTabs { activate(back.id) } }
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
        if (model.drafts.worthKeeping(id)) return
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
        val pageKey = page?.let { "${here.did} ${it.id}" }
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
        CompositionLocalProvider(LocalToTop provides TopAskHere(model.toTop.count, shown != null && model.toTop.tab == shown.id)) {
            Box(
                modifier.pointerInput(side, two) {
                    if (!two) return@pointerInput
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (!isFront) model.changeTabs { focus(side) }
                    }
                },
            ) {
                // What's over the bar out of the way while the tabs or the accounts rise out of it.
                CompositionLocalProvider(LocalOverBarAway provides ((tabsOpen || accountsUp) && front)) {
                Scaffold(
                    bottomBar = {
                        val conversation = (page?.route as? Route.Conversation)?.let { model.pageStates.getOrPut(pageKey!!) { ConversationState(it.id) } as ConversationState }
                        val answering = replying
                        val composing = writing
                        if (answering != null && front) {
                            val id = Draft.replyId(answering.uri)
                            val from = writingFrom(id, here)
                            // Kept as whom it goes: one written as an account no longer signed in goes as the page's.
                            LaunchedEffect(id, from.did) { carryIfElsewhere(id, from) }
                            WritingBar(
                                model, from, remember(answering) { Writing(replyTo = answering) },
                                // Back to it: where it's shown, brought into sight; elsewhere, its own page opened.
                                showPost = {
                                    if (replyRows.intValue > 0) bringBack++
                                    else model.push(Route.Thread(answering.uri), answering.pageTitle, answering.author.avatar)
                                },
                                putAway = ::putAwayReply,
                                sent = { ref ->
                                    replying = null
                                    afterSending(answering, ref, from.takeIf { it.did != here.did })
                                },
                                others = writeAsOthers(here, from),
                                carryTo = { other -> model.changeDrafts { carry(id, other.did) } },
                                cantReply = cantReply(answering, from, here),
                            )
                        } else if (composing != null && front) {
                            val id = composing.draft
                            val from = id?.let { writingFrom(it, here) } ?: here
                            if (id != null) LaunchedEffect(id, from.did) { carryIfElsewhere(id, from) }
                            WritingBar(
                                model, from, composing,
                                showPost = { quoted -> model.push(Route.Thread(quoted.uri), quoted.pageTitle, quoted.author.avatar) },
                                putAway = ::putAwayWriting,
                                sent = { ref ->
                                    writing = null
                                    afterSending(null, ref, from.takeIf { it.did != here.did }, quoted = composing.quote?.uri)
                                },
                                open = { writing = it },
                                others = if (id != null) writeAsOthers(here, from) else emptyList(),
                                carryTo = { other -> if (id != null) model.changeDrafts { carry(id, other.did) } },
                            )
                        } else if (typingSearch != null && front) {
                            SearchBar(typingSearch!!, submit = ::lookFor, close = { typingSearch = null }, fade = false)
                        } else if (search != null) {
                            SearchBar(search, submit = { submitSearch(search, it, model, here, page) }, close = { closeSearch(model, page) }, fade = !search.editing)
                        } else if (conversation != null) {
                            ChatBar(conversation, hereActions) {
                                val current = model.tabs.activeTab
                                if (current != null && current.path.isNotEmpty()) model.changeTabs { pop() }
                                else current?.let { model.tabs.cameFrom(it.id) }?.let { back -> model.changeTabs { activate(back.id) } }
                            }
                        } else if (up) {
                            AccountsBar(
                                model, here,
                                close = { accountsUp = false },
                                openProfile = { openProfile(model, here) },
                                signIn = { signInOpen = true },
                            )
                        } else if (!aside) {
                            // Out of the way while the tabs are up: their own row of search and Saved stands in its place,
                            // and the bar's wider pills would show round it.
                            val barShown by animateFloatAsState(
                                if (tabsOpen && front) 0f else 1f, if (tabsOpen && front) tween(140) else tween(200, delayMillis = 60), label = "bar",
                            )
                            Box(Modifier.graphicsLayer { alpha = barShown }) {
                            Bar(
                                model, here, shown,
                                openTabs = { tabsOpen = true },
                                openAccounts = { accountsUp = true },
                                openProfile = { if (here.isGuest) accountsUp = true else openProfile(model, here) },
                                openChats = { model.openPlace(Tab.Place.CHATS, Page(Route.Chats, "Chats"), here.did) },
                                openNotifications = { model.openPlace(Tab.Place.NOTIFICATIONS, Page(Route.Notifications, "Notifications"), here.did) },
                                openSearch = ::openSearch,
                                signIn = { signInOpen = true },
                                // Two side by side: back to this one alone, the other kept among the tabs.
                                showAlone = if (two && shown != null) ({ model.changeTabs { showAlone(shown.id) } }) else null,
                            )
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
                                        PageView(model, each, hereActions, interactionsFor(here.did), bottom)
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
                                    .semantics { contentDescription = "Close search" },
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
                                    modifier = Modifier.align(Alignment.BottomCenter).padding(start = 10.dp, end = 10.dp, bottom = above).widthIn(max = 560.dp)
                                        .heightIn(max = (maxHeight - above - statusBar - 24.dp).coerceAtLeast(120.dp)),
                                )
                            }
                        }
                        // The accounts up: the page dimmed under them, a tap on it puts them away.
                        if (up) {
                            Box(
                                Modifier.fillMaxSize().background(Color.Black.copy(alpha = ACCOUNTS_DIM))
                                    .clickable(interactionSource = null, indication = null, onClickLabel = "Close accounts") { accountsUp = false },
                            )
                        }
                        // A new post, over the bar's end, in reach; on a thread, a reply to the post it's open on, and held, a new post.
                        val ownButton = page?.route == Route.Chats || page?.route is Route.Conversation || page?.route == Route.Settings || page?.route is Route.SettingsPart
                        if (!aside && !here.isGuest && page != null && search == null && hinting == null && !ownButton && !barOpen) {
                            val thread = (page.route as? Route.Thread)?.let { (model.pageStates[pageKey] as? ThreadState)?.shape?.focus?.post }
                            // Gone while the accounts are up, fading as it goes, so nothing unseen is left to tap over them.
                            AnimatedVisibility(!up, overBarEnd(bottom), enter = fadeIn(tween(200, 80)), exit = fadeOut(tween(140))) {
                                NewPostButton(
                                    reply = thread != null,
                                    modifier = Modifier,
                                    write = {
                                        when {
                                            thread == null -> write(Writing())
                                            thread.viewer?.replyDisabled == true -> hereActions.say("Replies are limited on this post")
                                            else -> replying = thread
                                        }
                                    },
                                    newPost = { write(Writing()) },
                                )
                            }
                        }
                    }
                }
                }
            }
        }
    }

    // The time, a minute at a time: what's over by now (a live stream set to end) goes without anything reloading.
    var now by remember { mutableStateOf(java.time.Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = java.time.Instant.now()
        }
    }
    CompositionLocalProvider(
        LocalStage provides stage,
        LocalSignIn provides { signInOpen = true },
        LocalLeftHanded provides model.leftHanded,
        LocalNow provides now,
        LocalBarAside provides aside,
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
            } else if (aside) {
                // Its own column at the screen's leading edge, as Android's navigation rail is, the page in the middle of
                // what's left.
                Row(Modifier.fillMaxSize()) {
                    val side = model.tabs.frontSide ?: TabList.Side.LEADING
                    val shown = model.tabs.shown(side, alone = true)
                    val here = if (shown != null) model.context(shown.account) else account
                    val page = shown?.current
                    val thread = (page?.route as? Route.Thread)?.let { (model.pageStates["${here.did} ${page.id}"] as? ThreadState)?.shape?.focus?.post }
                    val writingHere = replying != null || writing != null
                    SideBar(
                        model, here, shown,
                        openTabs = { tabsOpen = true },
                        openAccounts = { accountsUp = true },
                        openProfile = { if (here.isGuest) accountsUp = true else openProfile(model, here) },
                        openChats = { model.openPlace(Tab.Place.CHATS, Page(Route.Chats, "Chats"), here.did) },
                        openNotifications = { model.openPlace(Tab.Place.NOTIFICATIONS, Page(Route.Notifications, "Notifications"), here.did) },
                        openSearch = ::openSearch,
                        signIn = { signInOpen = true },
                        compose = if (here.isGuest || page == null || writingHere) null else ({
                            // On a thread, a reply to the post it's open on, and held, a new post, as over the bar's end.
                            NewPostButton(
                                reply = thread != null, modifier = Modifier,
                                write = {
                                    when {
                                        thread == null -> write(Writing())
                                        thread.viewer?.replyDisabled == true -> actionsFor(here).say("Replies are limited on this post")
                                        else -> replying = thread
                                    }
                                },
                                newPost = { write(Writing()) },
                            )
                        }),
                    )
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        Pane(side, false, Modifier.align(Alignment.TopCenter).widthIn(max = 640.dp).fillMaxSize())
                    }
                }
            } else {
                Pane(model.tabs.frontSide ?: TabList.Side.LEADING, false, Modifier.align(Alignment.TopCenter).widthIn(max = 640.dp).fillMaxSize())
            }
            // Over the pages, and under what's opened from it: a post's menu from the conversation under a picture, what's
            // said meanwhile.
            StageView(stage)
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp))
            TabsPanel(
                tabsOpen, model, account, roomy, close = { tabsOpen = false }, say = { tell(it) },
                signIn = { tabsOpen = false; signInOpen = true },
                search = { tabsOpen = false; openSearch() },
            )
            menuFor?.let { (post, tell) ->
                Box(Modifier.offset { menuAt.round() }.size(1.dp)) { PostMenu(post, actions, interactions, tell, close = { menuFor = null }) }
            }
            // A post of one of your accounts being edited, from its menu or its pencil: as that account.
            for (each in model.accounts) {
                val theirs = interactionsFor(each.did)
                theirs.editing?.let { post -> EditPostSheet(post, actionsFor(each), theirs) { theirs.editing = null } }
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

/** Puts a search away: back to the page under it, or, where it's a tab of its own, the tab closed. */
private fun openProfile(model: AppModel, account: AccountContext) {
    model.openPlace(Tab.Place.PROFILE, Page(Route.Profile(account.did), account.name, account.profile?.avatar), account.did)
}

/** Puts a search away: back to the page under it, or, where it's a tab of its own, the tab closed. */
private fun closeSearch(model: AppModel, page: Page) {
    val tab = model.tabs.tabs.firstOrNull { it.root.id == page.id || it.path.any { each -> each.id == page.id } } ?: return
    val at = tab.path.indexOfFirst { it.id == page.id }
    if (at >= 0) model.changeTabs { setPath(tab.path.take(at), tab.id) } else model.changeTabs { close(tab.id) }
}


/** The page in front, as its route says, with its state kept as it was left. */
/** How long a page takes to come in, or go, as Material has them: in a little slower, settling; out quicker. */
private const val PAGE_IN = 300
private const val PAGE_OUT = 200
private val settling = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private val leaving = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

/**
 * A tab's pages, moved between as Android's own apps move between screens. One opened comes in on Material's shared axis:
 * the last sliding a little away as it fades, then the new one sliding in after it as it fades in, so the two barely
 * show at once. Gone back from, the one under it is there at once, whole, and the one left shrinks, drifts toward the
 * edge and fades, as Android's predictive back has it, following the finger as back is drawn and going or coming back
 * as it's let go. Another tab is simply there, as is a page whose tab changed under it.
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
    // Opened, gone back from, or put back to its first page: there, from wherever back had drawn it.
    LaunchedEffect(page.id) { if (state.currentState != page.id || state.targetState != page.id) state.animateTo(page.id) }
    PredictiveBackHandler(back && tab.path.isNotEmpty()) { progress ->
        val previous = stack[stack.lastIndex - 1].id
        val here = page.id
        try {
            progress.collect { event -> state.seekTo(event.progress, previous) }
            pop()
        } catch (cancelled: CancellationException) {
            scope.launch { state.animateTo(here) }
            throw cancelled
        }
    }
    rememberTransition(state, label = "page").AnimatedContent(
        transitionSpec = {
            val from = order.indexOf(initialState)
            val to = order.indexOf(targetState)
            // Deeper: the one left was under the one opened. Otherwise it's gone back from, or out of the tab now.
            val deeper = from in 0 until to
            if (deeper) {
                (slideInHorizontally(tween(PAGE_IN, easing = settling)) { it / 10 } + fadeIn(tween(PAGE_IN * 7 / 10, delayMillis = PAGE_IN * 3 / 10)))
                    .togetherWith(slideOutHorizontally(tween(PAGE_IN, easing = settling)) { -it / 10 } + fadeOut(tween(PAGE_IN * 3 / 10, easing = leaving)))
                    .apply { targetContentZIndex = 1f }
            } else {
                scaleIn(tween(PAGE_IN, easing = settling), initialScale = 0.97f)
                    .togetherWith(
                        scaleOut(tween(PAGE_IN, easing = settling), targetScale = 0.9f) +
                            slideOutHorizontally(tween(PAGE_IN, easing = settling)) { it / 6 } +
                            fadeOut(tween(PAGE_OUT, delayMillis = PAGE_IN - PAGE_OUT, easing = leaving)),
                    )
                    .apply { targetContentZIndex = -1f }
            }
        },
        contentKey = { it },
    ) { id ->
        // Whole, so the one under it doesn't show through as one goes over it.
        Box(Modifier.fillMaxSize().background(Parfait.colors.paper)) {
            known[id]?.let { CompositionLocalProvider(LocalPageId provides id) { content(it) } }
        }
    }
}

@Composable
private fun PageView(model: AppModel, page: Page, actions: PostActions, interactions: Interactions, bottom: Int) {
    val key = "${actions.account.did} ${page.id}"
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
        Route.Chats -> ChatsScreen(model.pageStates.getOrPut(key) { ChatsState() } as ChatsState, actions, bottom)
        is Route.Conversation -> ConversationScreen(model.pageStates.getOrPut(key) { ConversationState(route.id) } as ConversationState, actions, interactions, bottom)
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
            Text("${page.title} isn't here yet.", style = MaterialTheme.typography.bodyLarge, color = Parfait.colors.faint)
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
        Icon(if (reply) Icons.Reply else Icons.Compose, if (reply) "Reply" else "New post", Modifier.size(20.dp), tint = colors.ink)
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
                        Box(
                            Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-2).dp).size(11.dp).background(colors.lifted, CircleShape)
                                .padding(1.5.dp).background(colors.gold, CircleShape)
                        )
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
    val canGoBack = tab != null && (tab.path.isNotEmpty() || tab.place != null)
    Column(
        Modifier.fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.width(52.dp).lifted(CircleShape), horizontalAlignment = Alignment.CenterHorizontally) {
            if (canGoBack) {
                Box(
                    Modifier.fillMaxWidth().height(46.dp).clip(CircleShape).clickable(onClickLabel = "Back") {
                        if (tab.path.isNotEmpty()) model.changeTabs { pop() }
                        else model.tabs.cameFrom(tab.id)?.let { back -> model.changeTabs { activate(back.id) } }
                    },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Back, "Back", Modifier.size(20.dp), tint = colors.ink) }
            }
            // Whose these tabs are: round in the pill's round end, as in a round button.
            if (!alone) {
                Box(
                    Modifier.fillMaxWidth().height(52.dp).clip(CircleShape)
                        .combinedClickable(onClickLabel = "Your profile", onClick = openProfile, onLongClickLabel = "Show accounts", onLongClick = { felt.performHapticFeedback(HapticFeedbackType.LongPress); openAccounts() })
                        .pointerInput(account.did) {
                            // Up or down, the next account, as the bar's pill takes it.
                            var moved = 0f
                            detectVerticalDragGestures(onDragStart = { moved = 0f }, onDragEnd = {
                                if (kotlin.math.abs(moved) > 24) model.account(if (moved < 0) 1 else -1, account.did)?.let { next -> felt.performHapticFeedback(HapticFeedbackType.SegmentTick); model.switchAccount(next) }
                            }) { change, amount ->
                                moved += amount
                                change.consume()
                            }
                        }
                        .semantics {
                            customActions = listOf(CustomAccessibilityAction("Accounts") { openAccounts(); true })
                        },
                    contentAlignment = Alignment.Center,
                ) { Avatar(account.profile?.avatar, 34, name = account.name) }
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
                        Box(
                            Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-3).dp).size(11.dp).background(colors.lifted, CircleShape)
                                .padding(1.5.dp).background(colors.gold, CircleShape),
                        )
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
            val chats = InboxHalf(Icons.Chats, "Chats", tab?.place == Tab.Place.CHATS, account.chatUnread > 0, openChats).takeIf { account.chat != null }
            InboxPill(listOfNotNull(bell, chats), vertical = true)
        }
        compose?.invoke()
    }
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
            AsyncImage(image, null, Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)), contentScale = ContentScale.Crop)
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

/** How the bar's pill moves as the way back comes and goes: a quick spring that settles without a bounce. */
private val BAR_SPRING_SIZE = spring<IntSize>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
private val BAR_SPRING_OFFSET = spring<IntOffset>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
private val BAR_SPRING_DP = spring<Dp>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)

/**
 * At the bottom, where a thumb reaches, floating over the page as it fades out under it: the tab in front, by name, on
 * a pill. Tapped, it opens all the tabs and the accounts with them; swiped along, it steps to the next one. On it, the
 * way back, and the account's picture: its profile, or held, the accounts. Beside it, a new post; for a guest, signing in.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bar(
    model: AppModel,
    account: AccountContext,
    tab: Tab?,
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
    // Felt, as the iOS app has it: holding for the accounts, and stepping to the next one.
    val felt = LocalHapticFeedback.current
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    val leftHanded = LocalLeftHanded.current
    val alone = account.isGuest && model.accounts.isEmpty()
    val canGoBack = tab != null && (tab.path.isNotEmpty() || tab.place != null)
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
                val chats = InboxHalf(Icons.Chats, "Chats", tab?.place == Tab.Place.CHATS, account.chatUnread > 0, openChats)
                    .takeIf { account.chat != null }
                InboxPill(listOfNotNull(bell, chats).let { if (leftHanded) it.reversed() else it })
            }
            if (leftHanded) signInPill()
        }
        if (leftHanded) ends()
        Row(
            Modifier
                .weight(1f)
                .height(52.dp)
                // Not giving as a whole when pressed: the way back and your picture in it are buttons of their own.
                .lifted(CircleShape)
                .combinedClickable(onClickLabel = "Show tabs", onClick = openTabs, onLongClickLabel = "Show accounts", onLongClick = { felt.performHapticFeedback(HapticFeedbackType.LongPress); openAccounts() })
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
                                if (active != null && kotlin.math.abs(moved.x) > 80) {
                                    model.tabs.neighbour(active, if (moved.x < 0) 1 else -1)?.let { next -> model.changeTabs { activate(next.id) } }
                                }
                            } else if (sideways == false && kotlin.math.abs(moved.y) > 24) {
                                model.account(if (moved.y < 0) 1 else -1, account.did)?.let { next -> felt.performHapticFeedback(HapticFeedbackType.SegmentTick); model.switchAccount(next) }
                            }
                        },
                        onDrag = { change, amount ->
                            moved += amount
                            if (sideways == null) sideways = kotlin.math.abs(moved.x) >= kotlin.math.abs(moved.y)
                            change.consume()
                        },
                    )
                }
                .semantics {
                    customActions = listOf(CustomAccessibilityAction("Accounts") { openAccounts(); true })
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // In the middle of the pill's round end, as the iOS app has it: where the picture's middle is with no way back.
            // Lit in a circle that end's own shape, a little in from it. Sliding in from that end as it comes, what's beside
            // it making room, and back out the same way, as the iOS app's.
            AnimatedVisibility(
                canGoBack,
                enter = expandHorizontally(BAR_SPRING_SIZE, Alignment.Start) + slideInHorizontally(BAR_SPRING_OFFSET) { -it } + fadeIn(tween(160)),
                exit = shrinkHorizontally(BAR_SPRING_SIZE, Alignment.Start) + slideOutHorizontally(BAR_SPRING_OFFSET) { -it } + fadeOut(tween(120)),
            ) {
                PillButton("Back", 46.dp, Alignment.CenterStart, ring = 6.dp, onClick = {
                    val shown = tab ?: return@PillButton
                    if (shown.path.isNotEmpty()) model.changeTabs { pop() }
                    else model.tabs.cameFrom(shown.id)?.let { back -> model.changeTabs { activate(back.id) } }
                }) { Icon(Icons.Back, "Back", Modifier.size(20.dp), tint = colors.ink) }
            }
            // Whose these tabs are, always in sight.
            val pictureStart by animateDpAsState(if (canGoBack) 4.dp else 8.dp, BAR_SPRING_DP, label = "picture")
            if (!alone) {
                Avatar(
                    account.profile?.avatar, 36,
                    modifier = Modifier.padding(start = pictureStart).clip(CircleShape)
                        .combinedClickable(onClickLabel = "Your profile", onClick = openProfile, onLongClickLabel = "Show accounts", onLongClick = { felt.performHapticFeedback(HapticFeedbackType.LongPress); openAccounts() }),
                )
            }
            // The page's name, slid a little the way it's gone: in from the end going in, from the start coming back.
            val depth = tab?.path?.size ?: 0
            AnimatedContent(
                Triple(tab?.id, depth, tab?.current?.title),
                // Kept to its own room, so the name going out never passes under the picture beside it.
                Modifier.weight(1f).padding(start = if (alone && !canGoBack) 20.dp else 10.dp, end = 8.dp).clipToBounds(),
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
                label = "title",
            ) { (_, inside, title) ->
                Column(Modifier.fillMaxWidth()) {
                    // Inside a feed: the feed it's in, small over the page's name.
                    if (tab != null && inside > 0) {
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
                    contentDescription = "Something new for " + others.joinToString(" and ") { it.name }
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
        if (!leftHanded) ends()
    }
}

/**
 * Your accounts, the whole bar theirs, grown out of its pill: each picture, the one you're on ringed in gold and something
 * new a gold dot; then another to add, and the settings of the one you're on at the far end. Slid along where they don't
 * all fit. As the iOS app's.
 */
@Composable
private fun AccountsBar(model: AppModel, account: AccountContext, close: () -> Unit, openProfile: () -> Unit, signIn: () -> Unit) {
    val colors = Parfait.colors
    Row(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = BAR_ROOM.dp, bottom = 8.dp),
    ) {
        Row(Modifier.weight(1f).height(52.dp).lifted(CircleShape).padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                for (each in model.switchable(account.did)) {
                    val current = each.did == account.did
                    // Something new, for any of them: the bell and chats are put away while this is up.
                    val news = each.unread + each.chatUnread > 0
                    PillButton(
                        if (current) "Your profile" else "Switch to ${each.name}", 44.dp,
                        modifier = Modifier.semantics { if (current) selected = true },
                        onClick = {
                            close()
                            if (!current) model.switchAccount(each.did) else if (!each.isGuest) openProfile()
                        },
                        over = {
                            if (news) {
                                Box(
                                    Modifier.align(Alignment.TopEnd).padding(top = 7.dp, end = 3.dp).size(12.dp).clip(CircleShape).background(colors.paper)
                                        .padding(1.5.dp).clip(CircleShape).background(colors.gold),
                                )
                            }
                        },
                    ) {
                        Avatar(
                            each.profile?.avatar, 32,
                            modifier = (if (current) Modifier.border(2.dp, colors.gold, CircleShape) else Modifier).padding(2.5.dp),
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
                AccountsRound(Icons.SectionSettings, "Settings") {
                    close()
                    model.openPlace(Tab.Place.SETTINGS, Page(Route.Settings, "Settings"), account.did)
                }
            }
        }
    }
}

@Composable
private fun AccountsRound(icon: ImageVector, label: String, action: () -> Unit) {
    val colors = Parfait.colors
    PillButton(label, 44.dp, circle = 37.dp, onClick = action) {
        Box(Modifier.matchParentSize().background(colors.ink.copy(alpha = 0.06f)))
        Icon(icon, label, Modifier.size(20.dp), tint = colors.ink)
    }
}

/**
 * A button in one of the bar's pills: the whole of its place, the pill's full height, takes a finger, but what lights as
 * it's pressed and held is a circle round its sign, as Android's own icon buttons light, rather than a block the pill's
 * round end cuts off on one side and leaves square on the other. Its sign where `alignment` puts it in that place, the
 * circle round it, moved by `ring` where the sign sits off its middle.
 */
@Composable
private fun PillButton(
    label: String, width: Dp, alignment: Alignment = Alignment.Center, modifier: Modifier = Modifier,
    circle: Dp = 40.dp, ring: Dp = 0.dp, onClick: () -> Unit,
    /** Over it, outside the circle: a dot on its corner, say. */
    over: @Composable BoxScope.() -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    Box(
        modifier.size(width = width, height = 52.dp).clickable(press, indication = null, onClickLabel = label, role = Role.Button, onClick = onClick),
        contentAlignment = alignment,
    ) {
        Box(
            Modifier.offset(x = ring).size(circle).clip(CircleShape).indication(press, ripple()),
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
    ModalBottomSheet(onDismissRequest = { if (!model.signingIn) close() }) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(if (again != null) "Sign in again" else "Sign in", style = MaterialTheme.typography.headlineSmall)
            Text(
                if (again != null) "Your sign-in to ${again.name} has run out."
                else "You'll approve it on your account's server.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                handle, { handle = it }, Modifier.fillMaxWidth(), label = { Text("Handle") }, placeholder = { Text("you.bsky.social") },
                singleLine = true, enabled = !model.signingIn,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onGo = { if (handle.isNotBlank()) model.signIn(handle) }),
            )
            model.signInError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button({ model.signIn(handle) }, modifier = Modifier.fillMaxWidth(), enabled = handle.isNotBlank() && !model.signingIn, shapes = ButtonDefaults.shapes()) {
                Text(if (model.signingIn) "Waiting for your approval…" else "Sign in")
            }
            // Where to make an account, for someone with none yet, as the iOS app offers: Bluesky's own site, in the browser,
            // as parfait may be the app Android opens its links with.
            if (again == null) {
                val context = LocalContext.current
                Text(
                    "New to Bluesky? Make an account",
                    Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(8.dp))
                        .clickable(onClickLabel = "Make an account on Bluesky's site", role = Role.Button) { context.openInBrowser("https://bsky.app") }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.titleSmall, color = Parfait.colors.goldInk,
                )
            }
        }
    }
    // Signed in: the sheet goes.
    val before = remember { model.accounts.size }
    LaunchedEffect(model.accounts.size) { if (model.accounts.size > before) close() }
}

/** Where a finger last came down on the screen: not state, so noting it draws nothing again. */
private class PressSpot {
    var at = Offset.Zero
}
