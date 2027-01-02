package social.parfait.android.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Duration
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import social.parfait.android.AccountContext
import social.parfait.android.AppModel
import social.parfait.android.trouble
import social.parfait.kit.AuthorSection
import social.parfait.kit.FeedPage
import social.parfait.kit.FeedSlice
import social.parfait.kit.FeedSlices
import social.parfait.kit.FeedTuning
import social.parfait.kit.FeedViewPost
import social.parfait.kit.ModerationOptions
import social.parfait.kit.PostModeration
import social.parfait.kit.PostView
import social.parfait.kit.ProfileBasic
import social.parfait.kit.Route
import social.parfait.kit.SearchSort
import social.parfait.kit.authorFeed
import social.parfait.kit.feed
import social.parfait.kit.feeds
import social.parfait.kit.findPosts
import social.parfait.kit.isLongOwnThread
import social.parfait.kit.listFeed
import social.parfait.kit.quietly
import social.parfait.kit.timeline

/** A feed as it's read: its entries as they came, grouped into rows, and where the next page starts. */
class FeedState(
    private val tuning: FeedTuning,
    private val asked: Boolean = false,
    /** Whether newer posts are looked for while it's read, and offered at its top (see [NewPosts]). */
    val offersNew: Boolean = false,
    /**
     * Whether the reader's own posts are new to them: on their own profile, those made in other apps are; anywhere else,
     * they know what they've just posted.
     */
    private val ownCount: (AccountContext) -> Boolean = { false },
    private val load: suspend (AccountContext, String?) -> FeedPage,
) {
    var slices by mutableStateOf<List<FeedSlice>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var refreshing by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var items = listOf<FeedViewPost>()

    /** The service that makes it, where it's a custom feed that asks to be told what's done with its posts. */
    var tellsTo by mutableStateOf<String?>(null)
    private var cursor: String? = null
    /** Loaded at least once: until then there's nothing to add a post above. */
    var started by mutableStateOf(false)
        private set

    /** When it was last read from the top: what's been saved since goes over it (see SavedScreen). */
    var readAt: Instant = Instant.EPOCH
        private set

    /** Which reading of it from the top this is: what one before it finds, coming in late, isn't put under it. */
    private var reading = 0
    var ended by mutableStateOf(false)
        private set
    val list = LazyListState()

    /**
     * Who's in what's come in at the top since it was last loaded, as the newest page has it: the first few to show for
     * them, newest first. Empty while there's nothing new.
     */
    var news by mutableStateOf<List<ProfileBasic>>(emptyList())
        private set

    /** That newest page, kept to show at once when asked for, while it's still recent. */
    private var waiting: Pair<FeedPage, Instant>? = null

    /** When it last asked whether there was anything new, or loaded it all. */
    private var lastLooked = Instant.EPOCH

    /** What a feed leaves out: by the account's settings for it, and by its moderation. */
    private fun kept(item: FeedViewPost, account: AccountContext): Boolean {
        if (!tuning.keeps(item, account.viewer, account.homeView)) return false
        if (tuning.isFeed) {
            if (item.post.viewer?.threadMuted == true) return false
            val by = (item.reason as? FeedViewPost.Reason.Repost)?.by
            if (by?.viewer?.mutedOnlyReposts == true) return false
        }
        // A reply to someone left out (muted, say) goes with them: it would show what they said, or that it's them.
        return asked || listOfNotNull(item.post, item.reply?.parent?.post, item.reply?.root?.post).none { leavesOut(it, account) }
    }

    /**
     * Whether the account's settings leave a post out of feeds, found out once for each version of one: with each page added
     * every post so far is gone through again, and looking for muted words in all of those holds the scrolling up.
     */
    private fun leavesOut(post: PostView, account: AccountContext): Boolean {
        val by = account.moderation
        if (by !== judgedBy) {
            judgedBy = by
            verdicts.clear()
        }
        return verdicts.getOrPut(post.uri + post.cid) { PostModeration.of(post, by).isFiltered }
    }

    /**
     * Whether a row's gone from it by something changed here since it was read, as it would be read again: its thread muted,
     * or someone's reposts hidden, where it's a feed; or someone in it muted or blocked, where they weren't asked for.
     */
    fun leftOutNow(slice: FeedSlice, interactions: Interactions): Boolean {
        val item = slice.item
        if (tuning.isFeed) {
            if (interactions.isThreadMuted(item.post)) return true
            val by = (item.reason as? FeedViewPost.Reason.Repost)?.by
            if (by != null && interactions.changed(by.did)?.mutedOnlyReposts == true) return true
        }
        return !asked && (slice.above + item.post).any { post -> interactions.changed(post.author.did)?.let { it.muted || it.blocking != null } == true }
    }

    private val verdicts = HashMap<String, Boolean>()
    private var judgedBy: ModerationOptions? = null

    private fun group(account: AccountContext, keeping: List<FeedSlice>): List<FeedSlice> =
        FeedSlices.group(FeedViewPost.countedAlike(items).filter { kept(it, account) }, keeping) { !leavesOut(it, account) }

    /** What it leaves out worked out again, by the account's settings as they are now: what's been read keeps its place. */
    fun goOver(account: AccountContext) {
        if (started) slices = group(account, slices)
    }

    /** Read ahead, before it's shown, as the section beside the one shown: only if it never has been, and isn't being. */
    suspend fun prepare(account: AccountContext) {
        if (!started && !loading) refresh(account)
    }

    /** From the top again; `anew`, whatever read of it is under way, as that one's of something else (another order). */
    suspend fun refresh(account: AccountContext, anew: Boolean = false) {
        if (refreshing && !anew) return
        val mine = ++reading
        refreshing = slices.isNotEmpty()
        loading = true
        error = null
        try {
            account.settled()
            val page = load(account, null)
            if (mine != reading) return
            startOver(page, account)
            if (slices.isEmpty()) readOn(account, mine)
        } catch (cancelled: CancellationException) {
            // The page left the screen meanwhile: not a failure, and loaded when it's back.
            throw cancelled
        } catch (failure: Exception) {
            if (mine == reading) error = trouble(failure, "Couldn't load posts.")
        } finally {
            if (mine == reading) {
                loading = false
                refreshing = false
            }
            account.firstPosts.complete(Unit)
        }
    }

    /** Its first page, in place of all that's been read. */
    private fun startOver(page: FeedPage, account: AccountContext) {
        verdicts.clear()
        items = page.feed
        cursor = page.cursor
        ended = page.cursor == null
        slices = group(account, emptyList())
        started = true
        news = emptyList()
        waiting = null
        lastLooked = Instant.now()
        readAt = lastLooked
    }

    /** The next page; and, with nothing in it to show (all of it muted, or none there), those after, up to a few. */
    private suspend fun readOn(account: AccountContext, mine: Int) {
        val had = slices.size
        repeat(MOST_EMPTY) {
            if (ended || slices.size > had) return
            val at = cursor
            val page = load(account, at)
            if (mine != reading) return
            items = items + page.feed
            cursor = page.cursor
            ended = page.cursor == null || (page.feed.isEmpty() && page.cursor == at)
            // Rows already shown keep their shape: nothing grows above what's being read.
            slices = group(account, slices)
        }
    }

    /**
     * A post just made here, or a thread, newest first, put at the top: what's been read keeps its place under it. Not
     * where the feed hasn't loaded yet (it'll come with it), nor twice.
     */
    fun prepend(entries: List<FeedViewPost>, account: AccountContext) {
        if (!started || items.any { item -> entries.any { it.post.uri == item.post.uri } }) return
        items = entries + items
        slices = group(account, slices)
    }

    /**
     * Asks for the newest page and sets what's new in it apart: only posts actually more recent than the newest shown
     * count, so a feed that reorders itself doesn't keep claiming news; not the reader's own, who knows what they've
     * just posted. Not while it's loading. Still looked for once some are offered, so what's waiting stays fresh enough
     * to show as it is when tapped.
     */
    suspend fun checkNew(account: AccountContext) {
        if (!started || loading || items.isEmpty() || Duration.between(lastLooked, Instant.now()).seconds < 25) return
        lastLooked = Instant.now()
        val page = try {
            load(account, null)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return
        }
        if (loading) return
        val ids = items.map { it.id }.toSet()
        // A profile's pinned post, at its top whenever it was posted, is looked past.
        val newest = items.filter { it.reason != FeedViewPost.Reason.Pin }.take(10).maxOfOrNull(::cameAt) ?: Instant.EPOCH
        val own = ownCount(account)
        val arrived = page.feed.filter { kept(it, account) && it.reason != FeedViewPost.Reason.Pin }.takeWhile { it.id !in ids }
            .filter { cameAt(it) > newest && (own || from(it).did != account.viewer) }
        if (arrived.isEmpty()) return
        news = arrived.map(::from).distinctBy { it.did }.take(3)
        waiting = page to Instant.now()
    }

    /** Whether what's new is already here, fetched recently enough to show as it is. */
    val newsReady: Boolean get() = waiting?.let { Duration.between(it.second, Instant.now()).seconds < 60 } == true

    /** What's new shown, from the top: the page already fetched if it's recent, else loaded now. */
    suspend fun showNew(account: AccountContext) {
        val page = waiting?.first
        if (page == null || !newsReady) return refresh(account)
        // More being read meanwhile is of what's gone: left, and not waited for.
        reading++
        loading = false
        refreshing = false
        error = null
        startOver(page, account)
    }

    /** Who an entry is from: who reposted it, or who wrote it. */
    private fun from(item: FeedViewPost): ProfileBasic = (item.reason as? FeedViewPost.Reason.Repost)?.by ?: item.post.author

    /** When an entry came: a repost's, when it was reposted; otherwise the post's. */
    private fun cameAt(item: FeedViewPost): Instant = (item.reason as? FeedViewPost.Reason.Repost)?.at ?: item.post.indexedAt

    suspend fun more(account: AccountContext) {
        if (loading || ended || cursor == null) return
        val mine = reading
        loading = true
        error = null
        try {
            readOn(account, mine)
        } catch (cancelled: CancellationException) {
            // The page left the screen meanwhile: not a failure, and loaded when it's back.
            throw cancelled
        } catch (failure: Exception) {
            if (mine == reading) error = trouble(failure, "Couldn't load more.")
        } finally {
            if (mine == reading) loading = false
        }
    }

    companion object {
        /** How many pages with nothing to show are read past at a time. */
        private const val MOST_EMPTY = 6

        fun following() = FeedState(FeedTuning.FOLLOWING, offersNew = true) { account, cursor -> account.client.timeline(cursor) }
        /** A custom feed, told the languages its reader reads (`langs`, as they are when it's asked). */
        fun feed(uri: String, langs: () -> List<String>) =
            FeedState(FeedTuning.CUSTOM, offersNew = true) { account, cursor -> account.client.feed(uri, langs(), cursor) }
        fun list(uri: String) = FeedState(FeedTuning.FOLLOWING, offersNew = true) { account, cursor -> account.client.listFeed(uri, cursor) }
        /** Someone's posts of a kind: new ones offered on their posts and replies, past their pinned post, as on the web. */
        fun author(actor: String, section: AuthorSection) = FeedState(
            FeedTuning.NONE, asked = true, offersNew = section != AuthorSection.MEDIA,
            ownCount = { account -> actor == account.did || actor == account.profile?.handle },
        ) { account, cursor -> account.client.authorFeed(actor, section, cursor) }
        fun search(words: String, sort: SearchSort) = FeedState(FeedTuning.NONE) { account, cursor ->
            findPosts(account.client.takeIf { !account.isGuest }, words, sort, account.viewer, cursor)
        }
    }
}

/** A feed's rows: each reply under what it answers, joined by the thread's line, a long chain folded in the middle. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedList(
    state: FeedState, actions: PostActions, interactions: Interactions, header: (@Composable () -> Unit)? = null, bottom: Int = 0,
    /** Its rows as they stand now, changed here since it was read: one let go of, or pinned at its top. */
    asLeft: (List<FeedSlice>) -> List<FeedSlice> = { it },
    /** What else is read again as it's refreshed: what the page is about. */
    alsoRefresh: suspend () -> Unit = {},
    /** What's said with no posts: a search says it found none. */
    empty: String = "No posts yet.",
) {
    val slices = asLeft(state.slices.filterNot { state.leftOutNow(it, interactions) })
    val scope = rememberCoroutineScope()
    val account = actions.account
    // Read once it's shown. Already being read for the first time (made ready ahead, as the section beside the one shown),
    // that read is waited for rather than read again; one left unfinished (the list drawn again meanwhile, its first read
    // stopped with it), read now. Pulled down, or tried again, it's read whatever.
    LaunchedEffect(state, account.did) {
        snapshotFlow { state.loading }.first { !it }
        if (state.slices.isEmpty()) state.refresh(account)
    }
    val scrolled = remember(state) { Scrolled(state.list) }
    // Read from the very top, it's kept there as something's put over what was first (a post just made, or pinned); read
    // further down, left be. Before the list's laid out again, so it's never seen to move.
    val first = slices.firstOrNull()?.id
    val was = remember(state) { arrayOf(first) }
    SideEffect {
        if (first != was[0] && scrolled.atTop) state.list.requestScrollToItem(0)
        was[0] = first
    }
    ReadsOn(scrolled, 6, { state.slices.size.takeIf { !state.loading && state.error == null } }) { state.more(account) }
    // Newer posts looked for every so often while it's on screen and the app's in front, as on the web.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    if (state.offersNew) {
        LaunchedEffect(state, account.did, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(30_000)
                    state.checkNew(account)
                }
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Refreshing(state.refreshing, { together(alsoRefresh) { state.refresh(account) } }, scrolled = scrolled) {
            // The first page, outside the list: a row kept by its key would hold the list where it was as the
            // posts come in above it, and open it scrolled down to the end.
            if (slices.isEmpty() && header == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    when {
                        state.error != null -> TryAgain(state.error ?: "", Modifier.padding(24.dp)) { scope.launch { state.refresh(account) } }
                        state.started && !state.loading -> Text(empty, style = MaterialTheme.typography.bodyLarge, color = Parfait.colors.faint)
                        else -> PostsLoading(Modifier.align(Alignment.TopCenter).padding(top = LocalPageTop.current))
                    }
                }
                return@Refreshing
            }
            LazyColumn(state = state.list, modifier = Modifier.fillMaxSize(), contentPadding = pagePadding(bottom)) {
                header?.let { item("header") { it() } }
                items(slices, key = { it.id }) { slice ->
                    val service = state.tellsTo
                    if (service == null) SliceView(slice, actions, interactions)
                    else {
                        val tell = FeedTell(service, slice.item.feedContext, slice.item.reqId)
                        // Shown from a feed that asks: seen, and what's done with it told to it.
                        LaunchedEffect(slice.id) { account.telling?.showed(slice.item.post.uri, tell) }
                        CompositionLocalProvider(LocalFeedTell provides tell) { SliceView(slice, actions, interactions) }
                    }
                }
                item("end ${slices.isEmpty()}") {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        when {
                            state.loading && !state.refreshing -> Waiting()
                            state.error != null -> TryAgain(state.error ?: "") { scope.launch { if (state.slices.isEmpty()) state.refresh(account) else state.more(account) } }
                            state.started && slices.isEmpty() -> Text(empty, style = MaterialTheme.typography.bodyLarge, color = Parfait.colors.faint)
                        }
                    }
                }
            }
        }
        // Below the status bar always, as a profile's page runs its banner under it with no room kept there.
        NewPosts(state, account, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp))
    }
}

/**
 * What's offered at the top of a feed with newer posts waiting: who they're from, their pictures overlapping, and that
 * they're new. Tapped, back to the top and in: at once where they're already fetched, else a moment's loading. Out of the
 * way while something's said in its place (see [NoticeLayer]), and while reading on down, as the iOS app's (see [RowAway]).
 */
@Composable
private fun NewPosts(state: FeedState, account: AccountContext, modifier: Modifier) {
    val colors = Parfait.colors
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var reloading by remember { mutableStateOf(false) }
    androidx.compose.animation.AnimatedVisibility(
        (state.news.isNotEmpty() && LocalRowAway.current?.away != true || reloading) && LocalNotices.current.now == null, modifier,
        enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut() + scaleOut(targetScale = 0.9f),
    ) {
        Row(
            Modifier.heightIn(min = 40.dp).liftedButton()
                .clickable(enabled = !reloading, onClickLabel = "Show new posts") {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    scope.launch {
                        // A jump, not a slide: the posts change under it as it goes.
                        state.list.scrollToItem(0)
                        reloading = !state.newsReady
                        try {
                            state.showNew(account)
                        } finally {
                            reloading = false
                        }
                    }
                }
                .padding(start = 5.dp, end = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (reloading) {
                CircularProgressIndicator(Modifier.padding(start = 9.dp).size(18.dp), color = colors.gold, strokeWidth = 2.dp)
            } else {
                Box {
                    state.news.forEachIndexed { index, who ->
                        PersonPicture(
                            who, 26,
                            Modifier.padding(start = (18 * index).dp).zIndex((state.news.size - index).toFloat())
                                .border(2.dp, colors.lifted, CircleShape),
                        )
                    }
                }
            }
            Text("New posts", style = MaterialTheme.typography.titleMedium, color = colors.ink)
        }
    }
}

@Composable
private fun SliceView(slice: FeedSlice, actions: PostActions, interactions: Interactions) {
    var unfolded by remember(slice.id) { mutableStateOf(false) }
    Column {
        val item = slice.item
        slice.above.forEachIndexed { index, post ->
            if (!unfolded && slice.folds(index)) return@forEachIndexed
            // What the top one answers, where that isn't shown over it, as Bluesky's app says it.
            val note = if (index != 0) null else when (val answers = slice.topAnswers) {
                is FeedSlice.TopAnswers.Author -> if (answers.who.did == actions.account.did) "you" else answers.who.called
                FeedSlice.TopAnswers.Post -> "a post"
                null -> null
            }
            PostRow(post, actions, interactions, replyingTo = note, above = index > 0, below = true, answers = slice.above.getOrNull(index - 1))
            if (index == 0) {
                // All its author's own thread: theirs to read as one, from the row between, as on the web and the iOS app.
                val own = item.continuesOwnThread && slice.above.all { it.author.did == item.post.author.did }
                val read: (@Composable () -> Unit)? = if (own) ({ ReadThread(item.post, check = slice.skipped, actions) }) else null
                when {
                    // With a gap, the thread is the way to all of them.
                    slice.skipped -> ThreadGap("View full thread", trailing = read) { actions.openThread(item.post) }
                    !unfolded && slice.foldedCount > 0 -> ThreadGap("Show ${slice.foldedCount} more replies", trailing = read) { unfolded = true }
                }
            }
        }
        PostRow(
            item.post, actions, interactions, reason = item.reason,
            replyingTo = item.replyingTo?.called?.takeIf { slice.above.isEmpty() },
            above = slice.above.isNotEmpty(),
            // What it answers, as the feed brought it.
            answers = slice.above.lastOrNull() ?: item.reply?.parent?.post,
        )
    }
}

/** Whether a post is part of a thread its author wrote as one, as Bluesky said when asked: once per post, for the app's life. */
private val longThreads = mutableMapOf<String, Boolean>()

/**
 * A thread its author wrote as one, offered to read as one from a feed, as the iOS app has it. When the feed can't be sure
 * (posts are left out, and one may be someone else's), offered once Bluesky has said so, asked only as the row comes on
 * screen, and once per thread.
 */
@Composable
private fun ReadThread(post: PostView, check: Boolean, actions: PostActions) {
    val colors = Parfait.colors
    val sure by produceState(if (check) longThreads[post.uri] else true, post.uri) {
        if (value != null) return@produceState
        // Not found out, it's asked again the next time the row comes on screen.
        val found = quietly { actions.account.client.isLongOwnThread(post.uri) } ?: return@produceState
        longThreads[post.uri] = found
        value = found
    }
    AnimatedVisibility(sure == true, enter = fadeIn(tween(200))) {
        Row(
            Modifier.padding(start = 14.dp).clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Read thread") { actions.openReader(post) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Read, null, Modifier.size(16.dp), tint = colors.faint)
            Text("  Read thread", style = MaterialTheme.typography.bodyMedium, color = colors.faint)
        }
    }
}

/**
 * Posts on their way: the shapes of a few rows, faint and breathing in a slow wave down them, laid out as real posts are, so
 * the posts take their place without the page jumping. Only a picture, a name and its words, as a page of them is to be
 * calm. Held back a moment, so a quick answer never flashes them, as on the web and the iOS app.
 * @param shown How far they've come in. Given where they're drawn in two places, one taking over from the other.
 * @param count How many. A few are as many as are coming; more, and the last of them fade away down the page, as there's
 *   more than can be told.
 */
@Composable
fun PostsLoading(modifier: Modifier = Modifier, count: Int = MOST_SHAPES, shown: Animatable<Float, AnimationVector1D> = remember { Animatable(0f) }) {
    val tint = Parfait.colors.ink.copy(alpha = 0.09f)
    LaunchedEffect(shown) { if (shown.value == 0f) shown.animateTo(1f, tween(240, delayMillis = 300)) }
    // By the clock, so that two of them breathe as one.
    val breath by produceState(0f) {
        if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) return@produceState
        while (true) withInfiniteAnimationFrameMillis { value = (it % 1800) / 1800f }
    }
    Canvas(modifier.fillMaxWidth().height((count * SHAPE_HEIGHT).dp).semantics { contentDescription = "Loading" }) {
        val words = PostSize.TEXT.dp.toPx()
        val room = size.width - words - 16.dp.toPx()
        val picture = PostSize.AVATAR.dp.toPx() / 2
        val corner = CornerRadius(4.dp.toPx())
        repeat(count) { index ->
            // Never so far it can't be made out, each a little after the one above it.
            val at = (breath - index * 0.1f).mod(1f)
            val breathed = 1f - 0.4f * FastOutSlowInEasing.transform(if (at < 0.5f) at * 2 else 2 - at * 2)
            val fade = if (count > 3) 1f - maxOf(index - 1, 0) / (count - 1f) else 1f
            val alpha = shown.value * breathed * fade
            val top = (index * SHAPE_HEIGHT).dp.toPx()
            drawCircle(tint, picture, Offset(16.dp.toPx() + picture, top + 14.dp.toPx() + picture), alpha)
            // Names and rows end at different lengths, as they do.
            val ends = listOf(listOf(0.34f, 0.25f, 0.42f, 0.3f), listOf(1f, 0.94f, 0.98f, 0.9f), listOf(0.7f, 0.45f, 0.85f, 0.6f))
            ends.forEachIndexed { row, lengths ->
                drawRoundRect(tint, Offset(words, top + (18 + row * 22).dp.toPx()), Size(room * lengths[index % 4], 12.dp.toPx()), corner, alpha = alpha)
            }
        }
    }
}

/** The feed in a page's state, where that's what it shows. */
fun feedIn(state: Any?): FeedState? = when (state) {
    is FeedState -> state
    is FeedPageState -> state.posts
    is ListPageState -> state.posts
    else -> null
}

/** How many posts' shapes fill a page, for as many as may come; and how tall each is, with the room under it. */
const val MOST_SHAPES = 8
private const val SHAPE_HEIGHT = 106

/**
 * A post made here has arrived at Bluesky, or a thread, its posts in order: at the top of its account's Following wherever
 * that's open, and of the account's own posts where its profile is open; a thread whole, in one row.
 */
fun AppModel.posted(posts: List<PostView>, account: AccountContext) {
    val author = posts.firstOrNull()?.author ?: return
    val did = author.did
    val entries = FeedViewPost.ofThread(posts)
    for (tab in tabs.tabs.filter { it.account == did }) {
        for (page in listOf(tab.root) + tab.path) {
            when (val state = pageStates["$did ${page.id}"]) {
                is FeedState -> if (page.route == Route.Following) state.prepend(entries, account)
                is ProfileState -> if (state.actor == did || state.actor.equals(author.handle, ignoreCase = true)) {
                    state.feeds.getValue(ProfileState.Section.POSTS).prepend(entries, account)
                    state.feeds.getValue(ProfileState.Section.REPLIES).prepend(entries, account)
                }
            }
        }
    }
}
