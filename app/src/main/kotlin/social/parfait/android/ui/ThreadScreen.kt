package social.parfait.android.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch
import social.parfait.android.AccountContext
import social.parfait.android.ThreadPages
import social.parfait.android.trouble
import social.parfait.kit.FeedTuning
import social.parfait.kit.Page
import social.parfait.kit.PostModeration
import social.parfait.kit.PostView
import social.parfait.kit.ReplySort
import social.parfait.kit.Route
import social.parfait.kit.ThreadItem
import social.parfait.kit.ThreadPage
import social.parfait.kit.ThreadShape
import social.parfait.kit.Unavailable
import social.parfait.kit.goOn
import social.parfait.kit.likers
import social.parfait.kit.otherReplies
import social.parfait.kit.quotes
import social.parfait.kit.reposters
import social.parfait.kit.thread

/**
 * Where a thread's posts are left out: three dots where its line would be, as on the web and the iOS app, and what's there,
 * lined up with the posts' words; tapped, them shown. `last`, it ends the thread with a hairline.
 */
@Composable
fun ThreadGap(
    text: String, last: Boolean = false,
    /** Beside it: a thread its author wrote, to read as one. */
    trailing: (@Composable () -> Unit)? = null,
    open: (() -> Unit)? = null,
) {
    val colors = Parfait.colors
    Box(
        Modifier
            .fillMaxWidth()
            .then(if (open != null) Modifier.clickable(onClick = open) else Modifier)
            .drawBehind {
                val x = (16 + PostSize.AVATAR / 2).dp.toPx()
                for (dot in -1..1) drawCircle(colors.faint, 1.5.dp.toPx(), Offset(x, size.height / 2 + dot * 7.dp.toPx()))
                if (last) drawLine(colors.line, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f)
            }
            .padding(start = PostSize.TEXT.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.faint)
            trailing?.invoke()
        }
    }
}

/** A post with the conversation around it: what it answers above, then each reply with the conversation it started. */
class ThreadState(
    val uri: String,
    /** The post as it was tapped, shown at once at the top while its thread comes, held there as what it answers comes in above it. */
    val preview: PostView? = null,
    /** What it answers, where where it was tapped had it (a feed brings it with a reply): there above it at once too. */
    val answers: PostView? = null,
) {
    /** Whether the post's been put at the page's top yet, the first time its thread came. */
    var placed = false

    /** Where it's read to, kept while something's opened from it; and the room at its foot, once worked out (see ThreadScreen). */
    val list = LazyListState()
    var room by mutableStateOf<Int?>(null)

    /**
     * How far its replies have come in, faded in from the top down as they arrive, as the iOS app has them: there at once if it
     * had them already. And how far what stands in for them till then had (see PostsLoading).
     */
    val arrival = Animatable(0f)
    val shapes = Animatable(0f)

    /** What's under the post a thread is open on, as the iOS app has it: its replies, and whatever else there's any of. */
    enum class Section(val title: String) {
        REPLIES("Replies"), QUOTES("Quotes"), REPOSTS("Reposts"), LIKES("Likes");

        val icon: ImageVector
            get() = when (this) {
                REPLIES -> Icons.SectionReplies
                QUOTES -> Icons.SectionQuotes
                REPOSTS -> Icons.SectionReposts
                LIKES -> Icons.SectionLikes
            }
    }

    var shape by mutableStateOf<ThreadShape?>(null)
    var error by mutableStateOf<String?>(null)
        private set
    var order: List<String> = emptyList()

    /**
     * How it's asked for, as the phone keeps it, told by the page before it's read: its replies as a tree or not, and its
     * quotes the most liked first or the newest.
     */
    var tree = false
    var topQuotes = false

    /** When it was last read. */
    private var readAt = 0L

    /**
     * Come back to after a while (gone back to, its tab switched to, the app returned to): read again by itself, for its
     * counts and new replies; once, not on a timer while it's read, and with nothing moving under you, as on the web and the
     * iOS app.
     */
    suspend fun comeBack(account: AccountContext) {
        if (shape == null || SystemClock.elapsedRealtime() - readAt >= STALE_MS) load(account)
    }

    /** Pulled down: the thread read again, and with it whatever of its is being looked at. */
    suspend fun refresh(account: AccountContext) = together({ load(account) }) {
        when (section) {
            Section.REPLIES -> Unit
            Section.QUOTES -> quotes.refresh(account)
            Section.REPOSTS -> reposters.refresh(account)
            Section.LIKES -> likers.refresh(account)
        }
    }

    /** How it was last read: in which order, and whether as a tree. */
    private var readAs: Pair<ReplySort, Boolean>? = null

    /** Whether a post's somewhere on it, by its address. */
    fun shows(post: String): Boolean = shape?.let { on -> on.focus?.post?.uri == post || on.above.any { it.post?.uri == post } || post in shownUris(on) } == true

    fun readsAs(sort: ReplySort, tree: Boolean): Boolean = readAs == (sort to tree)

    /** The thread as it came: its [shape] is this with what its conversations went on with since. */
    private var came: ThreadShape? = null

    /** What conversations cut short went on with, once asked for, each by the post it was cut short at: kept as it's read again. */
    private var onward = emptyMap<String, ThreadShape.Onward>()

    /** Those being followed on just now, and those that couldn't be, the last time. */
    var goingOn by mutableStateOf(emptySet<String>())
        private set
    var notGoneOn by mutableStateOf(emptySet<String>())
        private set

    /**
     * Follows a conversation on from where it was cut short (`cut`), here, under it, rather than on a page of its own, one on
     * another as it goes on, as the web and the iOS app do: a stretch at a time; or, of a thread someone wrote as one (`own`),
     * the rest of it, as it comes.
     */
    suspend fun goOn(cut: PostView, own: Boolean, account: AccountContext) {
        val reading = readAs ?: return
        if (cut.uri in goingOn) return
        goingOn += cut.uri
        notGoneOn -= cut.uri
        var theirs = own
        try {
            while (true) {
                val had = onward[cut.uri]
                val next = account.client.goOn(had?.posts?.lastOrNull() ?: cut, reading.first, theirs)
                // In another order since, or as a tree: it's not that conversation any more.
                if (readAs != reading) return
                // Theirs up to here, but others' from here on: a conversation like any other.
                if (theirs && next.posts.isEmpty() && had == null) {
                    theirs = false
                    continue
                }
                // None: what it has is by others, or isn't to be shown here.
                onward += cut.uri to ThreadShape.Onward(had?.posts.orEmpty() + next.posts, next.more, ended = next.posts.isEmpty())
                shape = came?.carrying(onward)
                if (!theirs || next.more == 0 || next.posts.isEmpty()) return
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            notGoneOn += cut.uri
        } finally {
            goingOn -= cut.uri
        }
    }

    private fun show(page: ThreadPage, sort: ReplySort, asTree: Boolean) {
        // In another order, as it comes; else each reply where it was, so none moves under you.
        val read = ThreadShape.of(page.thread).let { if (readAs == null || readAs?.first == sort) it.keeping(order) else it }
        if (readAs != sort to asTree) {
            onward = emptyMap()
            notGoneOn = emptySet()
        }
        readAs = sort to asTree
        order = read.replyOrder
        came = read
        val now = read.carrying(onward)
        ownThreadLength = page.ownThreadLength
        // Those kept apart stay as they're read again, but for any that's among the rest now; not if there are some for the
        // first time, still to be asked for.
        others = if (page.hasOtherReplies && !hasOthers) null else shownUris(now).let { shown -> others?.filter { it.uri !in shown } }
        hasOthers = page.hasOtherReplies
        shape = now
    }

    /** How long its author's own thread is, as far as the stretch loaded shows: worth reading as one from three. */
    var ownThreadLength by mutableIntStateOf(0)
        private set

    /**
     * Whether Bluesky keeps some replies apart (ones the author hid, ones from accounts you've muted, ones it ranks too
     * low to show at first), and those, once asked for: fetched only then.
     */
    var hasOthers by mutableStateOf(false)
        private set
    var others by mutableStateOf<List<PostView>?>(null)
        private set
    var loadingOthers by mutableStateOf(false)
        private set
    var othersFailed by mutableStateOf(false)
        private set

    /** The replies Bluesky keeps apart, without any already shown: none, where those kept apart are only so here. */
    suspend fun loadOthers(account: AccountContext) {
        if (loadingOthers || others != null) return
        if (!hasOthers) {
            others = emptyList()
            return
        }
        loadingOthers = true
        othersFailed = false
        try {
            val shown = shape?.let(::shownUris).orEmpty()
            others = account.client.otherReplies(postUri).filter { it.uri !in shown }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            othersFailed = true
        } finally {
            loadingOthers = false
        }
    }

    var section by mutableStateOf(Section.REPLIES)

    /**
     * The post's own address, once it's loaded: one opened from a link may name its author by handle, which the thread
     * is read by, but not who liked or quoted it.
     */
    private val postUri: String get() = shape?.focus?.post?.uri ?: uri

    /** Those quoting it, and who reposted or liked it, each read once its section is looked at. */
    val quotes = FeedState(FeedTuning.NONE, asked = true) { account, cursor -> account.client.quotes(postUri, top = quotesTop, cursor = cursor) }

    /** The order the quotes are being read in, and the one those shown were: read on in that, until they're read again in another. */
    private var quotesTop = false
    private var quotesShown: Boolean? = null

    /** Reads the quotes in the order chosen now, unless that's how they are, or are being read, already. */
    suspend fun readQuotes(account: AccountContext) {
        val top = topQuotes
        if (if (quotes.loading) quotesTop == top else quotes.slices.isNotEmpty() && quotesShown == top) return
        quotesTop = top
        quotes.refresh(account, anew = true)
        if (quotes.error == null) quotesShown = top else quotesTop = quotesShown ?: top
    }
    val reposters = PeopleState("No reposts yet.") { account, cursor -> account.client.reposters(postUri, cursor) }
    val likers = PeopleState("No likes yet.") { account, cursor -> account.client.likers(postUri, cursor) }

    /** The sections the post has: its replies, and whatever else there's any of. */
    fun sections(post: PostView, interactions: Interactions): List<Section> {
        val done = interactions.of(post)
        return Section.entries.filter { section ->
            when (section) {
                Section.REPLIES -> true
                Section.QUOTES -> interactions.quoteCount(post) > 0
                Section.REPOSTS -> done.repostCount - interactions.quoteCount(post) > 0
                Section.LIKES -> done.likeCount > 0
            }
        }
    }

    suspend fun load(account: AccountContext) {
        val sort = account.replySort
        val asTree = tree
        val key = ThreadPages.Key(uri, sort, asTree)
        // Read lately: shown as it was at once, and loaded again behind it, for its counts and new replies, those after
        // the ones it had, nothing moving under you.
        if (shape == null) account.threadPages.kept(key)?.let {
            arrival.snapTo(1f)
            show(it, sort, asTree)
        }
        error = null
        try {
            show(account.threadPages.load(key, account.client), sort, asTree)
            readAt = SystemClock.elapsedRealtime()
        } catch (cancelled: CancellationException) {
            // The page left the screen meanwhile: not a failure, and loaded when it's back.
            throw cancelled
        } catch (failure: Exception) {
            error = trouble(failure, "Couldn't load this thread.")
        }
    }
}

/** How long a thread's left as it is before coming back to it reads it again. */
private const val STALE_MS = 30_000L

/** How long a thread's replies take to come in, all of them, in milliseconds; and each, a little after the one above it. */
private const val ARRIVING = 300
private const val EACH = 200

/** One of a thread's replies, fading in as they come, the further down the page the later; leaning with a swipe as the section does. */
@Composable
private fun Arriving(state: ThreadState, content: @Composable () -> Unit) {
    val top = remember { floatArrayOf(0f) }
    val window = LocalWindowInfo.current.containerSize.height.coerceAtLeast(1)
    Box(
        Modifier.onPlaced { top[0] = it.positionInWindow().y }.graphicsLayer {
            if (state.arrival.value == 1f) return@graphicsLayer
            val after = (top[0] / window).coerceIn(0f, 1f) * (ARRIVING - EACH)
            alpha = FastOutSlowInEasing.transform(((state.arrival.value * ARRIVING - after) / EACH).coerceIn(0f, 1f))
        },
    ) { Leaning(content) }
}

@Composable
fun ThreadScreen(state: ThreadState, actions: PostActions, interactions: Interactions, bottom: Int, page: String? = null) {
    val account = actions.account
    val model = actions.model
    state.tree = model.threadTree
    state.topQuotes = model.topQuotes
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state, account.did, lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { state.comeBack(account) } }
    // Read again as asked for since: in another order, or as a tree or not.
    LaunchedEffect(account.replySort, model.threadTree) {
        if (state.shape != null && !state.readsAs(account.replySort, model.threadTree)) state.load(account)
    }
    // Named by who wrote it and how it starts once that's known: opened from a link, it's nameless until then.
    val opened = state.shape?.focus?.post
    LaunchedEffect(opened?.uri, page) {
        if (opened != null && page != null) actions.model.changeTabs { describe(page, opened.pageTitle, opened.author.avatar) }
    }
    val shape = state.shape
    val list = state.list
    if (shape == null) {
        val scope = rememberCoroutineScope()
        val error = state.error
        // The post as it was tapped, at the top, and its replies' shapes under it while its thread comes: what it answers
        // comes in above it, the list keeping it where it is, as the iOS app holds it. Opened from a link, the shapes alone.
        val preview = state.preview
        if (preview != null) {
            // What it answers above it, scrolled to, as it will be once the thread comes; known or not, a reply's line up to
            // it, as there's more above and it's on its way.
            val answers = state.answers?.takeIf { it.uri == preview.record.reply?.parent?.uri }
            LaunchedEffect(answers) { if (answers != null && list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0) list.requestScrollToItem(1) }
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = pagePadding(bottom)) {
                if (answers != null) item("answers") { PostRow(answers, actions, interactions, below = true) }
                item("focus") { OpenPost(preview, actions, interactions, above = preview.record.reply != null) }
                // Its replies' shapes, as many as it says it has, as far as they fill the page; none said to be coming, still a
                // sign the rest is on its way, as more of a feed is at its foot.
                val replies = interactions.replyCount(preview)
                item("waiting") {
                    // The post there, as it was tapped, but not its conversation.
                    if (error != null) TryAgain("Couldn't load the replies", Modifier.fillMaxWidth().padding(24.dp)) { scope.launch { state.load(account) } }
                    else if (replies > 0) PostsLoading(count = minOf(replies, MOST_SHAPES), shown = state.shapes)
                    else Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) { Waiting(size = 28.dp) }
                }
                // Room to scroll, so the post can stand at the top with what it answers above it.
                if (answers != null) item("room") { Spacer(Modifier.fillParentMaxHeight()) }
            }
            return
        }
        if (error == null) return PostsLoading(Modifier.padding(top = LocalPageTop.current), shown = state.shapes)
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            TryAgain(error) { scope.launch { state.load(account) } }
        }
        return
    }
    val colors = Parfait.colors
    LaunchedEffect(state) { state.arrival.animateTo(1f, tween(ARRIVING, easing = LinearEasing)) }
    val shows = remember(shape) { shape.above.mapNotNull { it.post?.uri }.toSet() + listOfNotNull(shape.focus?.post?.uri) + shownUris(shape) }
    // As a tree, as far in as there's room for: on a phone, four steps.
    val wide = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= 600.dp
    val most = if (wide) ThreadShape.TREE_DEPTH else 4
    // Replies sent from here to the post it's open on that it doesn't have yet: first among its replies, as the iOS
    // app has them.
    val sent = shape.focus?.post?.let { focus -> interactions.sentUnder(focus.uri).filter { it.uri !in shows } }.orEmpty()
    val focusPost = shape.focus?.post
    // Deleted from here, there's nothing left of its page: on to what it answered, or back to where it was opened from.
    if (focusPost != null && page != null) {
        val gone = interactions.gone(focusPost) == Interactions.Gone.DELETED
        val wasThere = remember(focusPost.uri) { !gone }
        val parent = shape.above.lastOrNull()?.post
        LaunchedEffect(gone) {
            if (gone && wasThere) model.changeTabs { leave(page, parent?.let { Page(Route.Thread(it.uri), it.pageTitle, it.author.avatar) }) }
        }
    }
    val scrolled = remember(list) { Scrolled(list) }
    val sections = focusPost?.let { state.sections(it, interactions) } ?: listOf(ThreadState.Section.REPLIES)
    val section = state.section.takeIf { it in sections } ?: ThreadState.Section.REPLIES
    // How much room the list's foot needs for the post to stand at the top, once that's been worked out: from where the
    // post starts to the end of what's under it, against the page's height.
    LaunchedEffect(list, state) {
        snapshotFlow { list.layoutInfo }.collect { info ->
            if (!state.placed) return@collect
            val end = info.visibleItemsInfo.firstOrNull { it.key == "room" } ?: return@collect
            // Read down to the end with the post gone off the top: there's more than a page under it already.
            val focus = info.visibleItemsInfo.firstOrNull { it.key == "focus" } ?: return@collect run { state.room = 0 }
            val page = info.viewportSize.height - info.beforeContentPadding - info.afterContentPadding
            state.room = (page - (end.offset - focus.offset)).coerceAtLeast(0)
        }
    }
    // Its thread come, the first time: the post at the page's top, what it answers above it, a scroll up. Where it was
    // shown as it was tapped, it stays just where it was. Before the list's laid out again, so it's never seen to move.
    SideEffect {
        if (state.placed) return@SideEffect
        state.placed = true
        // Where the post as tapped stood, kept: scrolled up to what it answers above it or not.
        val shown = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "focus" }
        val held = if (state.preview != null && shown != null) -shown.offset else 0
        list.requestScrollToItem((if (shape.startsHigher) 1 else 0) + shape.above.size, held)
    }
    // Each section read once it's looked at, and more of it as its end nears.
    LaunchedEffect(section, model.topQuotes, account.did) {
        when (section) {
            ThreadState.Section.QUOTES -> state.readQuotes(account)
            ThreadState.Section.REPOSTS -> if (!state.reposters.started) state.reposters.refresh(account)
            ThreadState.Section.LIKES -> if (!state.likers.started) state.likers.refresh(account)
            ThreadState.Section.REPLIES -> Unit
        }
    }
    val people = if (section == ThreadState.Section.REPOSTS) state.reposters else state.likers
    ReadsOn(scrolled, 6, {
        when (section) {
            ThreadState.Section.QUOTES -> state.quotes.slices.size.takeIf { it > 0 && !state.quotes.loading && state.quotes.error == null }
            ThreadState.Section.REPOSTS, ThreadState.Section.LIKES -> people.people.size.takeIf { it > 0 && !people.loading && !people.stuck }
            ThreadState.Section.REPLIES -> null
        }
    }) { if (section == ThreadState.Section.QUOTES) state.quotes.more(account) else people.more(account) }
    // Without the replies by a label the account's set to hide, as feeds are: behind the same row as those Bluesky keeps
    // apart. Not those of whoever wrote the post it's open on, asked for by opening it.
    val author = shape.focus?.post?.author?.did
    val (laid, apart) = remember(shape, account.moderation, model.threadTree) {
        shape.without(model.threadTree) { it.author.did != author && PostModeration.hiding(it, account.moderation) != null }
    }
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalShownHere provides shows) {
            Refreshing(
                false,
                {
                    state.refresh(account)
                    if (state.error != null) actions.say("Couldn't load this thread")
                },
                scrolled = scrolled,
            ) {
                LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = pagePadding(bottom)) {
                    if (shape.startsHigher) item("higher") {
                        val top = shape.above.firstNotNullOfOrNull { it.post }
                        ThreadGap("View earlier posts", open = top?.let { post -> { actions.openThread(post) } })
                    }
                    items(shape.above, key = { "above" + it.uri }) { item ->
                        val post = item.post
                        if (post == null) {
                            val why = (item.content as? ThreadItem.Content.Unavailable)?.why ?: "unavailable"
                            val words = when (why) {
                                "deleted" -> "Deleted post"
                                "blocked" -> "Blocked post"
                                "only shown to people signed in" -> "Only shown when signed in"
                                else -> "Post unavailable"
                            }
                            AwayRow(words, above = item != shape.above.first() || shape.startsHigher, below = true, small = false)
                        } else {
                            PostRow(post, actions, interactions, above = item != shape.above.first() || shape.startsHigher, below = true, foldsHidden = post.author.did != author)
                        }
                    }
                    shape.focus?.post?.let { post ->
                        item("focus") {
                            // A reply's rules for replying are its thread's first post's, where that's shown.
                            val first = shape.above.firstOrNull()?.post?.takeIf { !shape.startsHigher }
                            OpenPost(
                                post, actions, interactions, above = shape.above.isNotEmpty(), gates = first,
                                // Its author's own thread, long enough, and this one of it: not someone else's reply under a
                                // thread that is.
                                readable = state.ownThreadLength >= 3 && shape.focus?.opThread == true,
                            )
                            post.threadgate?.why(post.author.handle)?.takeIf { post.viewer?.replyDisabled == true }?.let {
                                Text(
                                    it, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                    style = MaterialTheme.typography.bodyMedium, color = colors.faint,
                                )
                            }
                        }
                    }
                    if (shape.focus?.post == null) {
                        item("gone") {
                            val why = (shape.focus?.content as? ThreadItem.Content.Unavailable)?.why
                            Text(
                                when (why) {
                                    "blocked" -> "Blocked post"
                                    "only shown to people signed in" -> "Only shown when signed in"
                                    // Bluesky says the same of one deleted as of one never there.
                                    else -> "Post not found"
                                },
                                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
                                style = MaterialTheme.typography.bodyMedium, color = colors.muted, textAlign = TextAlign.Center,
                            )
                        }
                    }
                    when (section) {
                        ThreadState.Section.REPLIES -> {
                            // Each leaning with a swipe between sections, the post over them still, as the iOS app has it.
                            items(sent, key = { "sent" + it.uri }) { reply -> Arriving(state) { PostRow(reply, actions, interactions) } }
                            // As a tree: every reply under the one it answers, each root apart from the next.
                            if (model.threadTree) items(laid.tree.filter { interactions.gone(it.post) == null }, key = { "tree" + it.id }) { node ->
                                Arriving(state) {
                                    ReplyTree(node, state, depth = 1, steps = 1, most = most, actions = actions, interactions = interactions)
                                    Hairline()
                                }
                            } else for (branch in laid.branches) {
                                branch.posts.forEachIndexed { index, post ->
                                    item(post.uri) {
                                        Arriving(state) {
                                            PostRow(post, actions, interactions, above = index > 0, below = index < branch.posts.lastIndex || branch.more > 0)
                                            if (index == branch.posts.lastIndex && branch.goesOn) {
                                                // Where it was cut short as it came, which what it went on with since goes under.
                                                val cut = branch.posts[ThreadShape.DEPTH - 1]
                                                ThreadGap(onwardWords(state, cut), last = true, trailing = { if (cut.uri in state.goingOn) GoingOn() }) {
                                                    val own = branch.posts.all { it.author.did == cut.author.did }
                                                    model.act { state.goOn(cut, own, account) }
                                                }
                                            } else if (index == branch.posts.lastIndex && branch.more > 0) {
                                                ThreadGap(moreReplies(branch.more), last = true) { actions.openThread(post) }
                                            }
                                        }
                                    }
                                }
                            }
                            // The replies kept apart, by Bluesky or by a label set to hide: behind a quiet row, Bluesky's fetched
                            // only when asked for.
                            if (state.hasOthers || apart.isNotEmpty()) {
                                val others = state.others?.let { others -> apart + others.filter { other -> apart.none { it.uri == other.uri } } }
                                if (others == null) {
                                    item("others") { Arriving(state) {
                                        val scope = rememberCoroutineScope()
                                        Row(
                                            Modifier.fillMaxWidth().clickable(enabled = !state.loadingOthers) { scope.launch { state.loadOthers(account) } }
                                                .padding(16.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                if (state.othersFailed) "Couldn't load more replies. Try again" else "Show more replies",
                                                style = MaterialTheme.typography.bodyMedium, color = colors.faint,
                                            )
                                            if (state.loadingOthers) CircularProgressIndicator(Modifier.size(14.dp), color = colors.faint, strokeWidth = 1.5.dp)
                                        }
                                    } }
                                } else {
                                    items(others, key = { "other" + it.uri }) { post ->
                                        // Asked for: someone you've muted is read at once, not folded away again.
                                        CompositionLocalProvider(LocalAskedFor provides true) { Leaning { PostRow(post, actions, interactions) } }
                                    }
                                    if (others.isEmpty()) {
                                        item("others-none") {
                                            Leaning {
                                                Text(
                                                    "No more replies.", Modifier.fillMaxWidth().padding(16.dp),
                                                    style = MaterialTheme.typography.bodyMedium, color = colors.faint,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        ThreadState.Section.QUOTES -> {
                            items(state.quotes.slices, key = { "quote" + it.id }) { slice -> Leaning { PostRow(slice.item.post, actions, interactions) } }
                            if (state.quotes.slices.isEmpty() || state.quotes.error != null) item("quotes-empty") {
                                Leaning {
                                    SectionWaiting(state.quotes.loading || !state.quotes.started, "No quotes yet.", state.quotes.error) {
                                        if (state.quotes.slices.isEmpty()) state.quotes.refresh(account) else state.quotes.more(account)
                                    }
                                }
                            }
                        }
                        ThreadState.Section.REPOSTS, ThreadState.Section.LIKES -> {
                            items(people.people, key = { section.name + it.did }) { who -> Leaning { PersonRow(who, actions, interactions, followable = true) } }
                            if (people.people.isEmpty() || people.stuck) item("people-empty") {
                                Leaning {
                                    SectionWaiting(people.loading || !people.started, people.empty, if (people.stuck) "Couldn't load more." else people.failure) {
                                        if (people.people.isEmpty()) people.refresh(account) else people.more(account)
                                    }
                                }
                            }
                        }
                    }
                    // Room at the foot for the post to stand at the page's top, however little is under it: the screen's
                    // height while it's put there, then only what it takes.
                    item("room") {
                        val px = state.room
                        Spacer(if (px == null) Modifier.fillParentMaxHeight() else Modifier.height(with(LocalDensity.current) { px.toDp() }))
                    }
                }
            }
        }
        // What stood in for the replies fading away where it was, over them as they come.
        val arriving by remember(state) { derivedStateOf { state.arrival.value < 1f && state.shapes.value > 0f } }
        if (arriving && focusPost != null) {
            val replies = interactions.replyCount(focusPost)
            PostsLoading(
                Modifier.graphicsLayer {
                    val focus = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "focus" }
                    translationY = focus?.let { (it.offset + it.size - list.layoutInfo.viewportStartOffset).toFloat() } ?: size.height
                    alpha = (1f - state.arrival.value * 1.6f).coerceAtLeast(0f)
                },
                count = minOf(replies, MOST_SHAPES), shown = state.shapes,
            )
        }
        // The order of the replies, and whether they're a tree, or of the quotes: a round button beside the row, towards
        // the reply button, as the iOS app has it. Where there's something to put in order.
        val sorts = focusPost != null && (section == ThreadState.Section.REPLIES && interactions.replyCount(focusPost) > 0 || section == ThreadState.Section.QUOTES)
        if (sections.size > 1 || sorts) {
            val left = LocalLeftHanded.current
            Row(
                // As near the reply button as they are to each other, so all four sections still fit with it there.
                overBar(bottom, gap = 8.dp).graphicsLayer { alpha = (state.arrival.value * 2f).coerceAtMost(1f) }, horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (left && sorts) ThreadOrder(section, actions)
                if (sections.size > 1) {
                    Sections(
                        sections.map { it.title to it.icon }, sections.indexOf(section), { state.section = sections[it] },
                        // Clear of the reply button, scrolling where there are more than fit.
                        Modifier.weight(1f, fill = false),
                        // The post over them still as they're swiped between, as the iOS app has it.
                        movesPage = false,
                        prepare = { at ->
                            when (sections[at]) {
                                ThreadState.Section.QUOTES -> if (!state.quotes.started) state.readQuotes(account)
                                ThreadState.Section.REPOSTS -> state.reposters.prepare(account)
                                ThreadState.Section.LIKES -> state.likers.prepare(account)
                                ThreadState.Section.REPLIES -> Unit
                            }
                        },
                    )
                }
                if (!left && sorts) ThreadOrder(section, actions)
            }
        }
    }
}

private fun moreReplies(count: Int): String = "$count more ${if (count == 1) "reply" else "replies"}"

/** The way on with a conversation from where it was cut short, in words: to try again, where it couldn't be had. */
private fun onwardWords(state: ThreadState, cut: PostView): String =
    if (cut.uri in state.notGoneOn) "Couldn't load more replies. Try again" else "Continue thread"

/** Beside those words, while it's on its way. */
@Composable
private fun GoingOn() = CircularProgressIndicator(Modifier.padding(start = 8.dp).size(14.dp), color = Parfait.colors.faint, strokeWidth = 1.5.dp)

/** A section still being read, or a word where there's nothing in it, or it couldn't be, with a way to try again. */
@Composable
private fun SectionWaiting(loading: Boolean, empty: String, failure: String?, again: suspend () -> Unit) {
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        if (loading) Waiting(size = 32.dp)
        else if (failure != null) TryAgain(failure) { scope.launch { again() } }
        else Text(empty, style = MaterialTheme.typography.bodyMedium, color = Parfait.colors.faint)
    }
}

/** Every reply a thread's shape shows, as a conversation or as a tree, by address. */
private fun shownUris(shape: ThreadShape): Set<String> {
    fun under(nodes: List<ThreadShape.Node>): List<String> = nodes.flatMap { node -> listOf(node.id) + under(node.replies) + node.onward?.posts.orEmpty().map { it.uri } }
    return (shape.branches.flatMap { branch -> branch.posts.map { it.uri } } + under(shape.tree)).toSet()
}

/**
 * The order of a thread's replies, and whether they're a tree; or of its quotes: a round button over the bar, its menu
 * ticking what's chosen, as the iOS app's. The replies' order is the account's, kept in its Bluesky preferences; the
 * tree, and the quotes' order, kept on this phone.
 */
@Composable
private fun ThreadOrder(section: ThreadState.Section, actions: PostActions) {
    if (LocalBarOpen.current) return
    val model = actions.model
    val account = actions.account
    val colors = Parfait.colors
    var open by remember { mutableStateOf(false) }
    val replies = section == ThreadState.Section.REPLIES
    val label = if (replies) "Sort replies" else "Sort quotes"
    // Away with the row beside it while reading on down.
    AnimatedVisibility(
        LocalRowAway.current?.away != true,
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
        exit = fadeOut(tween(150)) + slideOutVertically(tween(200)) { it / 2 },
    ) { Box {
        Box(
            Modifier.size(50.dp).liftedButton().clickable(onClickLabel = label) { open = true },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filters, label, Modifier.size(20.dp), tint = colors.ink) }
        Menu(open, { open = false }, over = 8.dp) {
            @Composable
            fun choice(name: String, on: Boolean, pick: () -> Unit) = DropdownMenuItem(
                { Text(name, style = MaterialTheme.typography.bodyLarge, color = colors.ink) },
                {
                    open = false
                    pick()
                },
                trailingIcon = { if (on) Tick("Selected") },
            )
            if (replies) {
                DropdownMenuItem(
                    { Text("Tree view", style = MaterialTheme.typography.bodyLarge, color = colors.ink) },
                    {
                        open = false
                        model.chooseThreadTree(!model.threadTree)
                    },
                    trailingIcon = { if (model.threadTree) Tick("On") },
                )
                MenuLine(Modifier.padding(vertical = 4.dp))
            }
            Text(label, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium, color = colors.faint)
            if (replies) {
                for ((sort, name) in listOf(ReplySort.TOP to "Top", ReplySort.NEWEST to "Newest", ReplySort.OLDEST to "Oldest")) {
                    choice(name, account.replySort == sort) { model.chooseReplySort(account, sort) { actions.say("Couldn't change the reply order") } }
                }
            } else {
                for ((top, name) in listOf(true to "Top", false to "Newest")) {
                    choice(name, model.topQuotes == top) {
                        if (model.topQuotes == top) return@choice
                        // Started over, in the new order (see ThreadScreen).
                        model.chooseTopQuotes(top)
                    }
                }
            }
        }
    } }
}

/**
 * The lengths a tree is drawn to, as the iOS app's: pictures 28 wide, 16 in from a row's edge and 12 down, so the line
 * runs down their middle; a step in is 26.
 */
private object TreeLine {
    const val PICTURE_TOP = 12
    const val PICTURE = PostSize.SMALL_AVATAR
    const val X = 16 + PICTURE / 2
    const val STEP = 26
    const val CORNER = 10
}

/**
 * A reply, and under it every reply to it, and theirs, each a step further in, as a tree: who answers whom, at a glance,
 * as on the web and the iOS app. A tap on a branch's line folds it away, and back. Its one reply, when it has only one,
 * goes straight on under it rather than a step in, so a long back-and-forth keeps its width. As far in as there's room
 * for (`most` steps), or as came, it's gone on with when asked, straight down from there.
 */
@Composable
private fun ReplyTree(
    node: ThreadShape.Node, state: ThreadState, depth: Int, steps: Int, most: Int, actions: PostActions, interactions: Interactions,
    /** The one reply to the one above: straight under it, joined by a straight line. */
    straight: Boolean = false,
) {
    var folded by rememberSaveable(node.id) { mutableStateOf(false) }
    val atEdge = steps >= most
    val replies = if (atEdge) emptyList() else node.replies.filter { interactions.gone(it.post) == null }
    val onward = node.onward
    val deeper = (atEdge || depth >= ThreadShape.TREE_DEPTH) && replies.isEmpty() && (onward?.more ?: node.post.replyCount) > 0
    val only = replies.singleOrNull()?.takeIf { node.more == 0 }
    val fold = { folded = !folded }
    Column {
        val line = onward?.posts.orEmpty()
        PostRow(node.post, actions, interactions, above = straight, below = deeper || replies.isNotEmpty() || line.isNotEmpty(), small = true)
        line.forEachIndexed { index, post -> PostRow(post, actions, interactions, above = true, below = deeper || index < line.lastIndex, small = true) }
        if (deeper) Hanging(last = true, toPicture = false) {
            if (onward?.ended == true) Onward(moreReplies(onward.more)) { actions.openThread(line.lastOrNull() ?: node.post) }
            else Onward(onwardWords(state, node.post), arrow = false, busy = node.id in state.goingOn) { actions.model.act { state.goOn(node.post, own = false, actions.account) } }
        }
        if (replies.isNotEmpty()) when {
            folded -> Hanging(last = true, toPicture = false, fold = fold, folded = true) {
                val count = maxOf(node.post.replyCount, replies.size)
                Onward(if (count == 1) "1 reply" else "$count replies", arrow = false, act = fold)
            }
            only != null -> ReplyTree(only, state, depth + 1, steps, most, actions, interactions, straight = true)
            else -> {
                replies.forEachIndexed { index, reply ->
                    Hanging(last = index == replies.lastIndex && node.more == 0, toPicture = true, fold = fold) {
                        ReplyTree(reply, state, depth + 1, steps + 1, most, actions, interactions)
                    }
                }
                if (node.more > 0) Hanging(last = true, toPicture = false, fold = fold) {
                    Onward(moreReplies(node.more)) { actions.openThread(node.post) }
                }
            }
        }
    }
}

/**
 * In a tree, what hangs off a branch's line: a reply, or a way on in words, a step in. The line comes down from the picture
 * above and curves into this one's picture, or its words; it carries on past it to the ones after, unless this is the
 * last. That stretch of the line, a finger wide, folds the branch.
 */
@Composable
private fun Hanging(last: Boolean, toPicture: Boolean, fold: (() -> Unit)? = null, folded: Boolean = false, content: @Composable () -> Unit) {
    val colors = Parfait.colors
    val into = if (toPicture) TreeLine.PICTURE_TOP + TreeLine.PICTURE / 2 else 20
    Box(
        Modifier.fillMaxWidth().drawWithContent {
            drawContent()
            val x = TreeLine.X.dp.toPx()
            val width = 2.dp.toPx()
            if (!last) drawLine(colors.line, Offset(x, 0f), Offset(x, size.height), width)
            // Down, then round to the right, as far as the picture's edge.
            val y = into.dp.toPx()
            val r = TreeLine.CORNER.dp.toPx()
            val end = (TreeLine.STEP + 16 - if (toPicture) 0 else 4).dp.toPx()
            val curve = Path().apply {
                moveTo(x, 0f)
                lineTo(x, y - r)
                quadraticTo(x, y, x + r, y)
                lineTo(end, y)
            }
            drawPath(curve, colors.line, style = Stroke(width))
        },
    ) {
        Box(Modifier.padding(start = TreeLine.STEP.dp)) { content() }
        if (fold != null) {
            Box(Modifier.matchParentSize()) {
                Box(
                    Modifier.offset(x = (TreeLine.X - 12).dp).width(24.dp).then(if (last) Modifier.height((into + 6).dp) else Modifier.fillMaxHeight())
                        .clickable(onClickLabel = if (folded) "Show replies" else "Hide replies", onClick = fold),
                )
            }
        }
    }
}

/** A way on from a tree, in words: a little in from where the line curves into it. */
@Composable
private fun Onward(text: String, arrow: Boolean = true, busy: Boolean = false, act: () -> Unit) {
    val colors = Parfait.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable(onClick = act).padding(start = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.faint)
        if (arrow) Icon(Icons.Go, null, Modifier.size(14.dp), tint = colors.faint)
        if (busy) GoingOn()
    }
}
