package social.parfait.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import social.parfait.android.AccountContext
import social.parfait.android.trouble
import social.parfait.kit.Facet
import social.parfait.kit.FeedInfo
import social.parfait.kit.ListInfo
import social.parfait.kit.PeopleKind
import social.parfait.kit.ProfileBasic
import social.parfait.kit.RichText
import social.parfait.kit.Route
import social.parfait.kit.blockList
import social.parfait.kit.deleteRecord
import social.parfait.kit.feedInfo
import social.parfait.kit.listInfo
import social.parfait.kit.listMembers
import social.parfait.kit.mayTellFeeds
import social.parfait.kit.people
import social.parfait.kit.quietly
import social.parfait.kit.setListMuted
import social.parfait.kit.setPinned

// People

/** What a list of people is called, at the top of its page. */
val PeopleKind.title: String
    get() = when (this) {
        PeopleKind.FOLLOWERS -> "Followers"
        PeopleKind.FOLLOWING -> "Following"
        PeopleKind.KNOWN -> "Followers you know"
        PeopleKind.MUTED -> "Muted accounts"
        PeopleKind.BLOCKED -> "Blocked accounts"
        PeopleKind.MEMBERS -> "People"
    }

/** What's said where there's no one. */
private val PeopleKind.empty: String
    get() = when (this) {
        PeopleKind.FOLLOWERS -> "No followers yet."
        PeopleKind.FOLLOWING -> "Not following anyone yet."
        PeopleKind.KNOWN -> "No one you follow follows them."
        PeopleKind.MUTED -> "You haven't muted anyone."
        PeopleKind.BLOCKED -> "You haven't blocked anyone."
        PeopleKind.MEMBERS -> "This list is currently empty."
    }

/**
 * A list of people, read a page at a time, as the iOS app's PeopleModel: someone's followers or those they follow, the
 * followers of theirs you know, or the people on a list.
 */
class PeopleState(
    val empty: String,
    /** For a list's people: each one's place on it, by who, as read; what's taken away to take them off. */
    val places: MutableMap<String, String> = mutableMapOf(),
    private val fetch: suspend (AccountContext, String?) -> Pair<List<ProfileBasic>, String?>,
) {
    var people by mutableStateOf<List<ProfileBasic>>(emptyList())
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
    var started = false
        private set
    private var cursor: String? = null
    private var ended = false

    /** Which reading of it from the top this is: what one before it finds, coming in late, isn't put under it. */
    private var reading = 0
    val list = LazyListState()

    /** Read ahead, before it's shown, as the section beside the one shown: only if it never has been. */
    suspend fun prepare(account: AccountContext) {
        if (!started) refresh(account)
    }

    suspend fun refresh(account: AccountContext) {
        val mine = ++reading
        started = true
        refreshing = people.isNotEmpty()
        loading = true
        try {
            val (found, next) = fetch(account, null)
            if (mine != reading) return
            people = found
            cursor = next
            ended = next == null
            failure = null
            stuck = false
        } catch (cancelled: CancellationException) {
            // The page left the screen meanwhile: read when it's back.
            if (people.isEmpty()) started = false
            throw cancelled
        } catch (error: Exception) {
            if (mine == reading) failure = trouble(error, "Couldn't load people.")
        } finally {
            if (mine == reading) {
                loading = false
                refreshing = false
            }
        }
    }

    /**
     * Everyone, every page read: so whoever's already on a list is known before anyone's put on it twice. False if they
     * couldn't all be.
     */
    suspend fun all(account: AccountContext): Boolean {
        while (true) {
            // One read under way elsewhere, waited for.
            snapshotFlow { loading }.first { !it }
            if (!started || failure != null) {
                refresh(account)
                if (!started || failure != null) return false
            }
            if (ended) return true
            val at = cursor
            more(account)
            if (stuck) more(account)
            // No further than it was: it can't be read to its end just now.
            if (stuck || (cursor == at && !ended)) return false
        }
    }

    /** Put on the list from here: shown at once, at the top, as Bluesky's newest first. */
    fun added(who: ProfileBasic, item: String) {
        places[who.did] = item
        people = listOf(who) + people.filter { it.did != who.did }
    }

    /** Taken off the list from here: gone at once. */
    fun removed(did: String) {
        places.remove(did)
        people = people.filter { it.did != did }
    }

    suspend fun more(account: AccountContext) {
        val at = cursor ?: return
        if (loading || ended) return
        val mine = reading
        loading = true
        stuck = false
        try {
            val (found, next) = fetch(account, at)
            if (mine != reading) return
            val have = people.map { it.did }.toSet()
            people = people + found.filter { it.did !in have }
            cursor = next
            ended = next == null || found.isEmpty()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (mine == reading) stuck = true
        } finally {
            if (mine == reading) loading = false
        }
    }

    companion object {
        fun of(actor: String, kind: PeopleKind) = PeopleState(kind.empty) { account, cursor -> account.client.people(kind, actor, cursor) }

        /** `empty` is what's said with no one on it: a starter pack says it its own way. */
        fun members(list: String, empty: String = PeopleKind.MEMBERS.empty): PeopleState {
            val places = mutableMapOf<String, String>()
            return PeopleState(empty, places) { account, cursor ->
                account.client.listMembers(list, cursor).let { (members, next) ->
                    for (member in members) places[member.who.did] = member.item
                    members.map { it.who } to next
                }
            }
        }
    }
}

/**
 * People one under another, each with a way to follow them unless they're listed to be kept away from (a moderation
 * list's): pulled down to refresh, longer as the end nears.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeopleList(
    state: PeopleState, actions: PostActions, interactions: Interactions, header: (@Composable () -> Unit)? = null, bottom: Int = 0,
    followable: Boolean = true,
    /** On one of the account's own lists: a way to take each off it. */
    remove: ((ProfileBasic) -> Unit)? = null,
    /** What else is read again as it's refreshed: what the page is about. */
    alsoRefresh: suspend () -> Unit = {},
) {
    val account = actions.account
    val scope = rememberCoroutineScope()
    val colors = Parfait.colors
    // Read once it's shown, after any read already under way (made ready ahead; or the list drawn again meanwhile, its
    // first read stopped with it, so not started after all).
    LaunchedEffect(state, account.did) {
        snapshotFlow { state.loading }.first { !it }
        if (!state.started) state.refresh(account)
    }
    val scrolled = remember(state) { Scrolled(state.list) }
    ReadsOn(scrolled, 8, { state.people.size.takeIf { it > 0 && !state.loading && !state.stuck } }) { state.more(account) }
    Refreshing(state.refreshing, { together(alsoRefresh) { state.refresh(account) } }, scrolled = scrolled) {
        LazyColumn(Modifier.fillMaxSize(), state = state.list, contentPadding = pagePadding(bottom)) {
            header?.let { item("header") { it() } }
            items(state.people, key = { it.did }) { who ->
                if (remove == null) PersonRow(who, actions, interactions, followable = followable)
                else Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { PersonRow(who, actions, interactions, followable = false) }
                    TextButton({ remove(who) }, Modifier.padding(end = 8.dp)) { Text("Remove", color = Parfait.colors.liveInk) }
                }
            }
            if (state.people.isEmpty()) {
                item("empty") {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        val failure = state.failure
                        when {
                            state.loading -> Waiting()
                            failure != null -> TryAgain(failure) { scope.launch { state.refresh(account) } }
                            else -> Text(state.empty, style = MaterialTheme.typography.bodyMedium, color = colors.faint)
                        }
                    }
                }
            }
            if (state.stuck) item("stuck") { TryAgain("Couldn't load more.", Modifier.fillMaxWidth().padding(16.dp)) { scope.launch { state.more(account) } } }
        }
    }
}

// What someone made, at the top of its page

/**
 * What something someone made is, at the top of its page, as the web and the iOS app have it: its picture, its name,
 * what kind it is and who made it, then what it's for; under that, whatever can be done with it.
 */
@Composable
fun MadeHeader(
    picture: String?, name: String, kind: String, creator: ProfileBasic, description: String?, facets: List<Facet>?,
    actions: PostActions, note: String? = null,
    /** A line under it, at the top of a page; none in a card. */
    line: Boolean = true,
    buttons: @Composable () -> Unit = {},
) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(PostSize.AVATAR.dp).clip(RoundedCornerShape(10.dp)).background(colors.raised), contentAlignment = Alignment.Center) {
                if (picture != null) SmallPicture(picture, Modifier.fillMaxSize())
                else Icon(
                    when {
                        kind.contains("Moderation") -> Icons.Block
                        kind.contains("List") -> Icons.List
                        kind.contains("Starter") -> Icons.StarterPack
                        else -> Icons.Feed
                    },
                    null, Modifier.size(24.dp), tint = colors.muted,
                )
            }
            Spacer(Modifier.width(PostSize.GAP.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                // The whole of it, on as many lines as it takes: it's what the page is.
                Text(name, style = type.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.ink)
                // Whose, the handle a step darker than the words around it.
                Text(
                    buildAnnotatedString {
                        append("$kind by ")
                        withStyle(SpanStyle(color = colors.muted)) { append("@${creator.handle}") }
                    },
                    Modifier.clickable { actions.openProfile(creator) },
                    style = type.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!description.isNullOrBlank()) RichTextView(description, facets ?: RichText.detect(description), actions, style = type.bodyLarge.copy(color = colors.muted))
        note?.let { Text(it, style = type.bodyMedium, color = colors.faint) }
        // Wrapping where they don't all fit, each row's evenly apart.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
    }
    if (line) Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
}

/** One of a page's buttons: filled in ink to do something; an outline once it's done, to undo. */
@Composable
fun PageButton(label: String, done: Boolean, enabled: Boolean = true, padding: Dp = 18.dp, action: () -> Unit) {
    val colors = Parfait.colors
    // On one line, always: a word broken over two in a pill reads as two.
    if (done) {
        OutlinedButton(action, enabled = enabled, border = BorderStroke(1.dp, colors.line), contentPadding = PaddingValues(horizontal = padding), shapes = ButtonDefaults.shapes()) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = colors.ink, maxLines = 1, softWrap = false)
        }
    } else {
        Button(
            action, enabled = enabled, colors = ButtonDefaults.buttonColors(containerColor = colors.ink, contentColor = colors.paper),
            contentPadding = PaddingValues(horizontal = padding),
            shapes = ButtonDefaults.shapes(),
        ) { Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false) }
    }
}

/**
 * Following someone, or not, as Android's toggle buttons show it: round to follow, a rounded square once you do, its
 * corners moving from the one to the other, and squaring a little more under the finger. Filled in ink to follow on a
 * profile; an outline in a list of people. Followed, a soft grey.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FollowToggle(
    following: Boolean, change: (Boolean) -> Unit, modifier: Modifier = Modifier, height: Dp = 32.dp, filled: Boolean = false,
    /** The words' colour once followed. */
    quiet: Color = Parfait.colors.muted, content: @Composable RowScope.() -> Unit,
) {
    val colors = Parfait.colors
    ToggleButton(
        checked = following, onCheckedChange = change, modifier = modifier.heightIn(min = height),
        shapes = ToggleButtonDefaults.shapesFor(height),
        colors = ToggleButtonDefaults.colors(
            containerColor = if (filled) colors.ink else Color.Transparent, contentColor = if (filled) colors.paper else colors.ink,
            checkedContainerColor = colors.raised, checkedContentColor = quiet,
        ),
        border = if (following || filled) null else BorderStroke(1.dp, colors.line),
        contentPadding = PaddingValues(horizontal = if (height < 40.dp) 14.dp else 20.dp),
        content = content,
    )
}

/** Whether a feed or list is pinned among an account's tabs. */
fun pinned(actions: PostActions, route: Route): Boolean =
    actions.model.tabs.tabs.any { it.account == actions.account.did && it.pinned && it.root.route == route }

/** Pins a feed or list among the account's tabs, or unpins it: its tabs then follow, once Bluesky has it. */
fun pin(actions: PostActions, type: String, uri: String, pin: Boolean, done: (Boolean) -> Unit) {
    val account = actions.account
    actions.model.act {
        try {
            account.repo.setPinned(type, uri, pin)
            actions.model.followPinned(account)
            actions.say(if (pin) "Pinned to your tabs" else "Unpinned")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            done(!pin)
            actions.say(if (pin) "Couldn't pin it" else "Couldn't unpin it")
        }
    }
}

// Feeds

/** A custom feed's page: what it is, read once it's looked at, and its posts. */
class FeedPageState(val uri: String, langs: () -> List<String>) {
    val posts = FeedState.feed(uri, langs)

    /** What it is shown in a card over what's in it, risen from the row (see [RisingCard]); and whether that's been chosen for opening yet. */
    var showsCard by mutableStateOf(false)
    var openingChosen = false
    var info by mutableStateOf<FeedInfo?>(null)
        private set

    /** What it is couldn't be read: its posts, alone. */
    var failed by mutableStateOf(false)
        private set

    suspend fun load(account: AccountContext) {
        quietly { account.client.feedInfo(uri) }?.let { info = it }
        failed = info == null
    }
}

/**
 * A custom feed: its posts, and what it is and who made it, with a way to pin it, in a card risen over them from its
 * picture in the row over the bar, as the iOS app has it. One new to you opens with the card up; one pinned, yours, or
 * looked at before, straight on its posts. Signed out, what it is stays over its posts, where the row is kept to the way in.
 */
@Composable
fun FeedScreen(state: FeedPageState, page: String, actions: PostActions, interactions: Interactions, bottom: Int, welcome: Boolean = false) {
    val account = actions.account
    LaunchedEffect(state, account.did) { if (state.info == null) state.load(account) }
    // Named, in the bar and the list of tabs, as it calls itself.
    LaunchedEffect(state.info) { state.info?.let { actions.model.changeTabs { describe(page, it.displayName, it.avatar) } } }
    // A feed that asks to be told what's done with its posts, where the sign-in lets the account tell it: its posts' menus
    // offer Show more and Show less.
    LaunchedEffect(state.info, account.did) {
        val info = state.info ?: return@LaunchedEffect
        val scope = account.session?.data?.scope ?: return@LaunchedEffect
        state.posts.tellsTo = info.did?.takeIf { info.acceptsInteractions == true && mayTellFeeds(scope) }
    }
    val route = Route.Feed(state.uri)
    val isPinned = pinned(actions, route)
    LaunchedEffect(state.info?.uri) {
        val info = state.info ?: return@LaunchedEffect
        if (state.openingChosen || account.isGuest) return@LaunchedEffect
        state.openingChosen = true
        val seen = actions.model.seenBefore(account.did, info.uri)
        if (info.creator.did != account.did && !pinned(actions, route) && !seen) state.showsCard = true
    }
    // Gone to something tapped in it: put away for coming back.
    DisposableEffect(state) { onDispose { state.showsCard = false } }
    // Signed out and opened unpinned: what it is shows over its posts while it's looked at.
    val about = remember(state) { !isPinned } && account.isGuest
    val header: (@Composable () -> Unit)? = when {
        welcome && about -> ({ WelcomeCard(); FeedAbout(state, actions) })
        welcome -> ({ WelcomeCard() })
        about -> ({ FeedAbout(state, actions) })
        else -> null
    }
    Box(Modifier.fillMaxSize()) {
        FeedList(state.posts, actions, interactions, header = header, bottom = bottom, alsoRefresh = { state.load(account) }, empty = "This feed is currently empty.")
        val info = state.info
        if (info != null && !account.isGuest) {
            RisingCard(state.showsCard, bottom, close = { state.showsCard = false }) { FeedAbout(state, actions, line = false) }
            // Nothing to switch between: only its picture, for what it is.
            Sections(
                emptyList(), 0, {}, overBar(bottom),
                lead = SectionLead(
                    info.avatar, square = true, sign = Icons.Feed, on = state.showsCard, label = "About this feed",
                    action = { state.showsCard = !state.showsCard },
                ),
            )
        }
    }
}

@Composable
private fun FeedAbout(state: FeedPageState, actions: PostActions, line: Boolean = true) {
    if (state.failed) return
    val info = state.info ?: return Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) {
        Waiting(size = 32.dp)
    }
    var pinnedHere by remember { mutableStateOf<Boolean?>(null) }
    val isPinned = pinnedHere ?: pinned(actions, Route.Feed(state.uri))
    MadeHeader(
        info.avatar, info.displayName, "Feed", info.creator, info.description, info.descriptionFacets, actions,
        note = info.likeCount?.takeIf { it > 0 }?.let { "Liked by ${compact(it)} ${if (it == 1) "person" else "people"}" }, line = line,
    ) {
        if (!actions.account.isGuest) {
            PageButton(if (isPinned) "Unpin" else "Pin tab", done = isPinned) {
                pinnedHere = !isPinned
                pin(actions, "feed", state.uri, !isPinned) { pinnedHere = it }
            }
        }
    }
}

// Lists

/** A list's page: what it is, its posts, and who's on it. */
class ListPageState(val uri: String) {
    enum class Section(val title: String) {
        POSTS("Posts"), PEOPLE("People");

        val icon: ImageVector get() = if (this == POSTS) Icons.SectionPosts else Icons.SectionPeople
    }

    val posts = FeedState.list(uri)
    val people = PeopleState.members(uri)

    /** What it is shown in a card over what's in it, risen from the row (see [RisingCard]); and whether that's been chosen for opening yet. */
    var showsCard by mutableStateOf(false)
    var openingChosen = false
    var section by mutableStateOf(Section.POSTS)
    var info by mutableStateOf<ListInfo?>(null)
        private set

    /** What it is couldn't be read: its posts, alone. */
    var failed by mutableStateOf(false)
        private set

    /** Muting or blocking everyone on it, as changed here since it was read: the block by its record's address. */
    var muted by mutableStateOf<Boolean?>(null)
    var blocked by mutableStateOf<String?>(null)
    var unblocked by mutableStateOf(false)

    /** One of yours, being changed, or having people put on it. */
    var editing by mutableStateOf(false)
    var adding by mutableStateOf(false)

    suspend fun load(account: AccountContext) {
        failed = false
        quietly { account.client.listInfo(uri) }?.let { info = it }
        failed = info == null
    }
}

/**
 * A list: for a list to read, its posts or its people, chosen over the bar, and for a moderation list, its people alone;
 * what it is and who made it, with what can be done with it, in a card risen over them from its picture at the row's
 * start, as the iOS app has it. One new to you opens with the card up; one pinned, yours, or looked at before, without.
 */
@Composable
fun ListScreen(state: ListPageState, page: String, actions: PostActions, interactions: Interactions, bottom: Int) {
    val account = actions.account
    LaunchedEffect(state, account.did) { if (state.info == null) state.load(account) }
    LaunchedEffect(state.info) { state.info?.let { actions.model.changeTabs { describe(page, it.name, it.avatar) } } }
    LaunchedEffect(state.info?.uri) {
        val info = state.info ?: return@LaunchedEffect
        if (state.openingChosen) return@LaunchedEffect
        state.openingChosen = true
        val seen = !account.isGuest && actions.model.seenBefore(account.did, info.uri)
        if (info.creator.did != account.viewer && !pinned(actions, Route.FeedList(state.uri)) && !seen) state.showsCard = true
    }
    DisposableEffect(state) { onDispose { state.showsCard = false } }
    if (state.failed && state.info == null) {
        val again = rememberCoroutineScope()
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { TryAgain("Couldn't load this list") { again.launch { state.load(account) } } }
        return
    }
    val moderation = state.info?.isModeration == true
    val section = if (moderation) ListPageState.Section.PEOPLE else state.section
    Box(Modifier.fillMaxSize()) {
        when (section) {
            ListPageState.Section.POSTS -> FeedList(state.posts, actions, interactions, bottom = bottom, alsoRefresh = { state.load(account) }, empty = "No posts from this list yet.")
            ListPageState.Section.PEOPLE -> PeopleList(
                state.people, actions, interactions, bottom = bottom, followable = !moderation,
                remove = if (ownList(state, actions)) ({ who -> takeOff(state.people, who, actions) }) else null,
                alsoRefresh = { state.load(account) },
            )
        }
        val info = state.info
        if (info != null) {
            RisingCard(state.showsCard, bottom, close = { state.showsCard = false }) { ListAbout(state, actions, line = false) }
            // A moderation list has its people alone: only its picture, for what it is.
            val sections = if (moderation) emptyList() else ListPageState.Section.entries
            Sections(
                sections.map { it.title to it.icon }, section.ordinal,
                {
                    state.section = ListPageState.Section.entries[it]
                    state.showsCard = false
                },
                overBar(bottom),
                lead = SectionLead(
                    info.avatar, square = true, sign = if (moderation) Icons.Block else Icons.List, on = state.showsCard, label = "About this list",
                    action = { state.showsCard = !state.showsCard },
                ),
                prepare = { at ->
                    when (ListPageState.Section.entries[at]) {
                        ListPageState.Section.POSTS -> state.posts.prepare(account)
                        ListPageState.Section.PEOPLE -> state.people.prepare(account)
                    }
                },
            )
        }
    }
    val info = state.info
    val scope = rememberCoroutineScope()
    if (state.editing && info != null) {
        ListEditor(info, actions) { changed ->
            state.editing = false
            if (changed) reread(scope) { state.load(account) }
        }
    }
    if (state.adding && info != null) {
        AddPeople(info.uri, info.name, state.people, actions) {
            state.adding = false
            // Posts from whoever came or went, once Bluesky has caught up.
            scope.launch { state.posts.refresh(account) }
        }
    }
}

/** Whether the list is the account's own. */
private fun ownList(state: ListPageState, actions: PostActions): Boolean {
    val viewer = actions.account.viewer ?: return false
    return state.info?.creator?.did == viewer
}

/** Someone taken off one of your lists, or a starter pack's: gone at once, back if Bluesky refuses. */
fun takeOff(people: PeopleState, who: ProfileBasic, actions: PostActions) {
    val account = actions.account
    val item = people.places[who.did] ?: return
    people.removed(who.did)
    actions.model.act {
        try {
            account.repo.deleteRecord(item)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            people.added(who, item)
            actions.say("Couldn't remove them")
        }
    }
}

@Composable
private fun ListAbout(state: ListPageState, actions: PostActions, line: Boolean = true) {
    if (state.failed) return
    val info = state.info ?: return Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) {
        Waiting(size = 32.dp)
    }
    val account = actions.account
    var pinnedHere by remember { mutableStateOf<Boolean?>(null) }
    val isPinned = pinnedHere ?: pinned(actions, Route.FeedList(state.uri))
    val muted = state.muted ?: info.muted
    val block = if (state.unblocked) null else state.blocked ?: info.blocked
    MadeHeader(
        info.avatar, info.name, if (info.isModeration) "Moderation list" else "List", info.creator, info.description, info.descriptionFacets, actions,
        note = when {
            block != null -> "You're blocking everyone on this list."
            muted -> "You're muting everyone on this list."
            else -> null
        },
        line = line,
    ) {
        if (account.isGuest) return@MadeHeader
        if (info.creator.did == account.viewer) {
            PageButton("Edit", done = true) { state.editing = true }
            PageButton("Add people", done = true) { state.adding = true }
        }
        if (!info.isModeration) {
            PageButton(if (isPinned) "Unpin" else "Pin tab", done = isPinned) {
                pinnedHere = !isPinned
                pin(actions, "list", state.uri, !isPinned) { pinnedHere = it }
            }
        } else {
            // Muting or blocking everyone on a moderation list, as Bluesky has them: a block is public, a mute isn't.
            PageButton(if (muted) "Unmute list" else "Mute list", done = muted) {
                state.muted = !muted
                actions.model.act {
                    try {
                        account.client.setListMuted(!muted, state.uri)
                        actions.say(if (muted) "List unmuted" else "List muted")
                        actions.model.feedsChanged(account)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        state.muted = muted
                        actions.say(if (muted) "Couldn't unmute the list" else "Couldn't mute the list")
                    }
                }
            }
            // Blocking asked about first, as the iOS app asks: it's public, and seen both ways. Unblocking done at once.
            var asking by remember { mutableStateOf(false) }
            PageButton(if (block != null) "Unblock list" else "Block list", done = block != null) {
                if (account.viewer == null) return@PageButton
                if (block == null) {
                    asking = true
                    return@PageButton
                }
                actions.model.act {
                    state.unblocked = true
                    try {
                        account.client.deleteRecord(block)
                        state.blocked = null
                        actions.say("List unblocked")
                        actions.model.feedsChanged(account)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        state.unblocked = false
                        actions.say("Couldn't unblock the list")
                    }
                }
            }
            if (asking) {
                Confirm(
                    "Block everyone on this list?",
                    "People on this list, now or added later, won't see your posts, and you won't be able to see theirs. They won't be able to follow, mention, or reply to you. Blocks are public.",
                    "Block", dismiss = { asking = false },
                ) {
                    val did = account.viewer ?: return@Confirm
                    actions.model.act {
                        val made = quietly { account.client.blockList(state.uri, did) }
                        if (made == null) return@act actions.say("Couldn't block the list")
                        state.unblocked = false
                        state.blocked = made
                        actions.say("List blocked")
                        actions.model.feedsChanged(account)
                    }
                }
            }
        }
    }
}
