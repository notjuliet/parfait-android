package social.parfait.android.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch
import social.parfait.android.AccountContext
import social.parfait.kit.FeedTuning
import social.parfait.kit.FeedViewPost
import social.parfait.kit.ListInfo
import social.parfait.kit.PackLimits
import social.parfait.kit.PostView
import social.parfait.kit.ProfileBasic
import social.parfait.kit.Route
import social.parfait.kit.SavedFeed
import social.parfait.kit.StarterPack
import social.parfait.kit.StarterPackInfo
import social.parfait.kit.XrpcError
import social.parfait.kit.bookmarks
import social.parfait.kit.everyone
import social.parfait.kit.followAll
import social.parfait.kit.lists
import social.parfait.kit.ownLikes
import social.parfait.kit.quietly
import social.parfait.kit.savedFeeds
import social.parfait.kit.starterPack
import social.parfait.kit.starterPacks
import social.parfait.kit.unsave

// Saved

/**
 * What an account has kept, as the web's Saved page: its bookmarks, what it's liked, every feed and list it's saved with
 * their pins, and its starter packs; each a section, chosen over the bar.
 */
class SavedState {
    enum class Section(val title: String) {
        BOOKMARKS("Posts"), LIKES("Likes"), FEEDS("Feeds"), LISTS("Lists"), PACKS("Starter packs");

        val icon: ImageVector
            get() = when (this) {
                BOOKMARKS -> Icons.SectionBookmarks
                LIKES -> Icons.SectionLikes
                FEEDS -> Icons.SectionFeeds
                LISTS -> Icons.SectionLists
                PACKS -> Icons.SectionStarterPacks
            }
    }

    var section by mutableStateOf(Section.BOOKMARKS)
    val bookmarks = FeedState(FeedTuning.NONE, asked = true) { account, cursor -> account.client.bookmarks(cursor) }
    val likes = FeedState(FeedTuning.NONE, asked = true) { account, cursor -> account.client.ownLikes(account.did, cursor) }

    /** The saved feeds and lists as the account's preferences have them now, read afresh. */
    val saved = Fetched<List<SavedFeed>>()

    /** The lists and starter packs the account made itself. */
    val ownLists = Fetched<List<ListInfo>>()
    val packs = Fetched<List<StarterPackInfo>>()

    suspend fun loadSaved(account: AccountContext) {
        val preferences = account.preferences
        // Its preferences still on their way, or not to be had: they're asked for again by themselves.
        if (preferences != null || account.settingsFailures > 0) saved.read { preferences?.let { account.client.savedFeeds(it) } }
    }

    suspend fun loadLists(account: AccountContext) = ownLists.read { account.client.lists(account.did).first }

    suspend fun loadPacks(account: AccountContext) = packs.read { account.client.starterPacks(account.did).first }
}

/**
 * Posts bookmarked or liked here since a list of them was read, put at its top, where they'd be if it were read again; and
 * those let go of since, gone from it.
 */
@Composable
fun KeptPosts(
    state: FeedState, kept: List<Interactions.Kept>, gone: (PostView) -> Boolean, actions: PostActions, interactions: Interactions, bottom: Int,
    alsoRefresh: suspend () -> Unit = {}, empty: String = "Nothing liked yet.",
) {
    val ready = state.started && !state.loading
    fun stays(post: PostView) = !gone(post) && interactions.gone(post) != Interactions.Gone.DELETED
    LaunchedEffect(state, kept, ready) {
        // Bluesky can take a moment to list one: those from just before are looked for too.
        if (ready) for (each in kept.filter { it.at.isAfter(state.readAt.minusSeconds(30)) && stays(it.post) }.reversed()) state.prepend(listOf(FeedViewPost(each.post)), actions.account)
    }
    FeedList(state, actions, interactions, bottom = bottom, asLeft = { slices -> slices.filter { stays(it.item.post) } }, alsoRefresh = alsoRefresh, empty = empty)
}

@Composable
fun SavedScreen(state: SavedState, actions: PostActions, interactions: Interactions, bottom: Int) {
    val account = actions.account
    // A new list or starter pack being made, from its section.
    var making by remember { mutableStateOf<SavedState.Section?>(null) }
    when (making) {
        SavedState.Section.LISTS -> ListEditor(null, actions) { made ->
            making = null
            if (made) actions.model.act { state.loadLists(account) }
        }
        SavedState.Section.PACKS -> PackEditor(null, actions) { made ->
            making = null
            if (made) actions.model.act { state.loadPacks(account) }
        }
        else -> Unit
    }
    LaunchedEffect(state.section, account.did, account.preferences, account.settingsFailures) {
        when (state.section) {
            SavedState.Section.FEEDS -> state.loadSaved(account)
            SavedState.Section.LISTS -> {
                state.loadSaved(account)
                state.loadLists(account)
            }
            SavedState.Section.PACKS -> state.loadPacks(account)
            else -> Unit
        }
    }
    Box(Modifier.fillMaxSize()) {
        when (state.section) {
            SavedState.Section.BOOKMARKS -> KeptPosts(state.bookmarks, interactions.bookmarkedHere, interactions::isUnsaved, actions, interactions, bottom, empty = "No saved posts yet.")
            SavedState.Section.LIKES -> KeptPosts(state.likes, interactions.likedHere, interactions::isUnliked, actions, interactions, bottom)
            SavedState.Section.FEEDS -> SavedFeeds(state, actions, bottom)
            SavedState.Section.LISTS -> SavedLists(state, actions, bottom) { making = SavedState.Section.LISTS }
            SavedState.Section.PACKS -> OwnPacks(state, actions, bottom) { making = SavedState.Section.PACKS }
        }
        Sections(
            SavedState.Section.entries.map { it.title to it.icon }, state.section.ordinal, { state.section = SavedState.Section.entries[it] },
            overBar(bottom),
            prepare = { at ->
                when (SavedState.Section.entries[at]) {
                    SavedState.Section.BOOKMARKS -> state.bookmarks.prepare(account)
                    SavedState.Section.LIKES -> state.likes.prepare(account)
                    SavedState.Section.FEEDS -> if (state.saved.value == null) state.loadSaved(account)
                    SavedState.Section.LISTS -> if (state.ownLists.value == null) {
                        if (state.saved.value == null) state.loadSaved(account)
                        state.loadLists(account)
                    }
                    SavedState.Section.PACKS -> if (state.packs.value == null) state.loadPacks(account)
                }
            },
        )
    }
}

/** A way to make something new, at the top of its section. */
@Composable
internal fun NewRow(label: String, make: () -> Unit) {
    val colors = Parfait.colors
    Row(Modifier.fillMaxWidth().clickable(onClick = make).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(PostSize.AVATAR.dp).clip(RoundedCornerShape(10.dp)).background(colors.raised), contentAlignment = Alignment.Center) {
            Icon(Icons.Add, null, Modifier.size(22.dp), tint = colors.goldInk)
        }
        Spacer(Modifier.width(PostSize.GAP.dp))
        Text(label, style = MaterialTheme.typography.titleMedium, color = colors.ink)
    }
}

/** A word where there's nothing. */
@Composable
private fun Nothing(what: String) {
    Text(
        what, Modifier.fillMaxWidth().padding(32.dp), style = MaterialTheme.typography.bodyMedium, color = Parfait.colors.faint,
        textAlign = TextAlign.Center,
    )
}

/** What's not here yet (`what`, "your feeds"): on its way, or not to be had, with a way to try again. */
@Composable
private fun NotYet(failed: Boolean, what: String, actions: PostActions, load: suspend (AccountContext) -> Unit) {
    if (!failed) return OnItsWay()
    TryAgain("Couldn't load $what.", Modifier.fillMaxWidth().padding(24.dp)) {
        actions.model.act {
            if (actions.account.preferences == null) actions.model.settleSettings(now = true)
            load(actions.account)
        }
    }
}

/** A feed's or list's picture, or a sign for its kind. */
@Composable
private fun Picture(url: String?, sign: ImageVector) {
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Parfait.colors.raised), contentAlignment = Alignment.Center) {
        if (url != null) SmallPicture(url, Modifier.fillMaxSize())
        else Icon(sign, null, Modifier.size(20.dp), tint = Parfait.colors.muted)
    }
}

/**
 * One saved feed or list: its picture, name and maker; its pin, gold once it's among the account's tabs; held, a way to
 * take it out of the saved ones.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SavedRow(
    picture: String?, sign: ImageVector, name: String, about: String?,
    pinned: Boolean?, open: () -> Unit, togglePin: (() -> Unit)?, remove: (() -> Unit)?,
) {
    val colors = Parfait.colors
    var holding by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().combinedClickable(onLongClickLabel = "Show options", onLongClick = { if (remove != null) holding = true }, onClick = open)
                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Picture(picture, sign)
            Spacer(Modifier.width(PostSize.GAP.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                about?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            if (pinned != null && togglePin != null) {
                val felt = LocalHapticFeedback.current
                IconButton({ felt.performHapticFeedback(HapticFeedbackType.SegmentTick); togglePin() }) {
                    Icon(if (pinned) Icons.PinFilled else Icons.Pin, if (pinned) "Unpin" else "Pin tab", Modifier.size(20.dp), tint = if (pinned) colors.gold else colors.faint)
                }
            }
        }
        Menu(holding, { holding = false }) {
            DropdownMenuItem({ MenuText("Remove from Saved", color = colors.liveInk) }, { holding = false; remove?.invoke() })
        }
    }
}

/** Every feed the account has saved, in its order, each with its pin: pinned, it's among the account's tabs. */
@Composable
private fun SavedFeeds(state: SavedState, actions: PostActions, bottom: Int) {
    val saved = state.saved.value?.filter { it !is SavedFeed.OfList }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pagePadding(bottom, top = 8.dp)) {
        if (saved == null) item("waiting") { NotYet(state.saved.failed, "your feeds", actions, state::loadSaved) }
        items(saved.orEmpty(), key = { it.id }) { item ->
            when (item) {
                is SavedFeed.Following -> SavedRow(
                    null, Icons.Home, "Following", "Posts from people you follow", item.pinned,
                    open = { actions.model.openFeed(Route.Following, "Following") },
                    togglePin = { changePin(state, actions, "timeline", null, item) },
                    remove = null,
                )
                is SavedFeed.Feed -> SavedRow(
                    item.feed.avatar, Icons.Feed, item.feed.displayName, "Feed by @${item.feed.creator.handle}", item.pinned,
                    open = { actions.model.openFeed(Route.Feed(item.feed.uri), item.feed.displayName, item.feed.avatar) },
                    togglePin = { changePin(state, actions, "feed", item.feed.uri, item) },
                    remove = { removeSaved(state, actions, "feed", item.feed.uri, item) },
                )
                is SavedFeed.OfList -> Unit
            }
        }
    }
}

/** Lists: the ones the account made, then others' it's saved, as on the web; each to read with its pin. */
@Composable
private fun SavedLists(state: SavedState, actions: PostActions, bottom: Int, make: () -> Unit) {
    val own = state.ownLists.value
    val savedLists = state.saved.value?.filterIsInstance<SavedFeed.OfList>()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pagePadding(bottom, top = 8.dp)) {
        if (!actions.account.isGuest) item("new") { NewRow("New list", make) }
        if (own == null || savedLists == null) {
            item("waiting") {
                NotYet(state.ownLists.failed || state.saved.failed, "your lists", actions) {
                    state.loadSaved(it)
                    state.loadLists(it)
                }
            }
            return@LazyColumn
        }
        val others = savedLists.filter { saved -> own.none { it.uri == saved.list.uri } }
        if (own.isEmpty() && others.isEmpty()) item("none") { Nothing("No lists yet.") }
        items(own, key = { "own" + it.uri }) { list ->
            val saved = savedLists.firstOrNull { it.list.uri == list.uri }
            ListRow(list, saved, state, actions)
        }
        items(others, key = { "saved" + it.list.uri }) { saved -> ListRow(saved.list, saved, state, actions) }
    }
}

@Composable
private fun ListRow(list: ListInfo, saved: SavedFeed.OfList?, state: SavedState, actions: PostActions) {
    val own = list.creator.did == actions.account.did
    SavedRow(
        list.avatar, if (list.isModeration) Icons.Block else Icons.List, list.name,
        "${if (list.isModeration) "Moderation list" else "List"}${if (own) "" else " by @${list.creator.handle}"}",
        // A moderation list mutes or blocks; there's no feed of it to pin.
        pinned = if (list.isModeration) null else saved?.pinned ?: false,
        open = { actions.model.openFeed(Route.FeedList(list.uri), list.name, list.avatar) },
        togglePin = { changePin(state, actions, "list", list.uri, saved ?: SavedFeed.OfList(list, false)) },
        // Only what's saved can be taken out: one of your own you haven't saved stays, being yours.
        remove = saved?.let { { removeSaved(state, actions, "list", list.uri, it) } },
    )
}

/** Pinned among the tabs, or unpinned: shown so at once, saved behind; a list not saved yet, saved as it's pinned. */
private fun changePin(state: SavedState, actions: PostActions, type: String, uri: String?, item: SavedFeed) {
    val was = state.saved.value
    val now = !item.pinned
    val changed: SavedFeed = when (item) {
        is SavedFeed.Following -> item.copy(pinned = now)
        is SavedFeed.Feed -> item.copy(pinned = now)
        is SavedFeed.OfList -> item.copy(pinned = now)
    }
    state.saved.value = if (was.orEmpty().any { it.id == item.id }) was.orEmpty().map { if (it.id == item.id) changed else it } else was.orEmpty() + changed
    pin(actions, type, uri ?: "following", now) { state.saved.value = was }
}

/** Taken out of the saved ones at once; back if Bluesky won't have it. */
private fun removeSaved(state: SavedState, actions: PostActions, type: String, uri: String, item: SavedFeed) {
    val was = state.saved.value
    state.saved.value = was?.filter { it.id != item.id }
    val account = actions.account
    actions.model.act {
        try {
            account.repo.unsave(type, uri)
            actions.model.followPinned(account)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            state.saved.value = was
            actions.say("Couldn't remove it")
        }
    }
}

/** The account's own starter packs, as on its profile: Bluesky has no saving anyone else's. */
@Composable
private fun OwnPacks(state: SavedState, actions: PostActions, bottom: Int, make: () -> Unit) {
    val packs = state.packs.value
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pagePadding(bottom, top = 8.dp)) {
        if (!actions.account.isGuest) item("new") { NewRow("New starter pack", make) }
        when {
            packs == null -> item("waiting") { NotYet(state.packs.failed, "your starter packs", actions, state::loadPacks) }
            packs.isEmpty() -> item("none") { Nothing("No starter packs yet.") }
        }
        items(packs.orEmpty(), key = { it.uri }) { pack ->
            SavedRow(
                null, Icons.StarterPack, pack.name, pack.people?.let { if (it == 1) "1 person" else "$it people" }, null,
                open = { actions.model.push(Route.StarterPack(pack.uri), pack.name) }, togglePin = null, remove = null,
            )
        }
    }
}

// Starter packs

/** A starter pack's page: what it is, who's in it, and its feeds. */
class StarterPackState(val uri: String) {
    /** What it is shown in a card over who's in it, risen from the row (see [RisingCard]); and whether that's been chosen for opening yet. */
    var showsCard by mutableStateOf(false)
    var openingChosen = false

    enum class Section(val title: String) {
        PEOPLE("People"), FEEDS("Feeds");

        val icon: ImageVector get() = if (this == PEOPLE) Icons.SectionPeople else Icons.SectionFeeds
    }

    var pack by mutableStateOf<StarterPack?>(null)
        private set
    /** Whether it couldn't be read; and whether that's as there's no such pack, which trying again won't help. */
    var failed by mutableStateOf(false)
        private set
    var missing by mutableStateOf(false)
        private set
    var section by mutableStateOf(Section.PEOPLE)
    private var members: PeopleState? = null

    /** One of yours, being changed, or having people put in it. */
    var editing by mutableStateOf(false)
    var adding by mutableStateOf(false)

    /** Who's in it, a page at a time, once its list is known. */
    fun people(): PeopleState? = members ?: pack?.info?.list?.let { list -> PeopleState.members(list, "This starter pack is currently empty.").also { members = it } }

    suspend fun load(account: AccountContext) {
        failed = false
        try {
            pack = account.client.starterPack(uri)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failed = true
            missing = error is XrpcError && error.isGone
        }
    }
}

/**
 * A starter pack: a set of people, and a few feeds, someone gathered for newcomers to follow. Its people, each to follow,
 * and its feeds, each to open; what it is and who made it, with a way to follow everyone in it at once, in a card risen
 * over them from the row, as the iOS app has it. One new to you opens with the card up; yours, or looked at before, without.
 */
@Composable
fun StarterPackScreen(state: StarterPackState, page: String, actions: PostActions, interactions: Interactions, bottom: Int) {
    val account = actions.account
    val colors = Parfait.colors
    LaunchedEffect(state, account.did) { if (state.pack == null) state.load(account) }
    LaunchedEffect(state.pack) { state.pack?.let { actions.model.changeTabs { describe(page, it.info.name, null) } } }
    LaunchedEffect(state.pack?.info?.uri) {
        val info = state.pack?.info ?: return@LaunchedEffect
        if (state.openingChosen) return@LaunchedEffect
        state.openingChosen = true
        val seen = !account.isGuest && actions.model.seenBefore(account.did, info.uri)
        if (info.creator.did != account.viewer && !seen) state.showsCard = true
    }
    DisposableEffect(state) { onDispose { state.showsCard = false } }
    val pack = state.pack
    if (pack == null) {
        val again = rememberCoroutineScope()
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            when {
                !state.failed -> Waiting()
                state.missing -> Text("Starter pack not found.", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                else -> TryAgain("Couldn't load this starter pack") { again.launch { state.load(account) } }
            }
        }
        return
    }
    val own = account.viewer != null && pack.info.creator.did == account.viewer
    val section = if (pack.feeds.isEmpty()) StarterPackState.Section.PEOPLE else state.section
    Box(Modifier.fillMaxSize()) {
        when (section) {
            StarterPackState.Section.PEOPLE -> state.people()?.let { people ->
                PeopleList(
                    people, actions, interactions, bottom = bottom,
                    remove = if (own) ({ who -> takeOff(people, who, actions) }) else null,
                    alsoRefresh = { state.load(account) },
                )
            }
            StarterPackState.Section.FEEDS -> LazyColumn(Modifier.fillMaxSize(), contentPadding = pagePadding(bottom)) {
                items(pack.feeds, key = { it.uri }) { feed -> FeedRow(feed, actions) }
            }
        }
        RisingCard(state.showsCard, bottom, close = { state.showsCard = false }) { PackAbout(pack, state, actions, line = false) }
        // Feeds only for a pack that brings some; else only its sign, for what it is.
        val sections = if (pack.feeds.isEmpty()) emptyList() else StarterPackState.Section.entries
        Sections(
            sections.map { it.title to it.icon }, section.ordinal,
            {
                state.section = StarterPackState.Section.entries[it]
                state.showsCard = false
            },
            overBar(bottom),
            lead = SectionLead(
                null, square = true, sign = Icons.StarterPack, on = state.showsCard, label = "About this starter pack",
                action = { state.showsCard = !state.showsCard },
            ),
            // Its feeds come with it: only its people to read ahead.
            prepare = { at -> if (StarterPackState.Section.entries[at] == StarterPackState.Section.PEOPLE) state.people()?.prepare(account) },
        )
    }
    val scope = rememberCoroutineScope()
    if (state.editing) {
        PackEditor(pack, actions) { changed ->
            state.editing = false
            if (changed) reread(scope) { state.load(account) }
        }
    }
    val people = state.people()
    val list = pack.info.list
    if (state.adding && people != null && list != null) {
        AddPeople(list, pack.info.name, people, actions, most = PackLimits.PEOPLE) { state.adding = false }
    }
}

/**
 * What it is, who made it and what it's for; how many it brings, and a way to follow them all, after saying how many
 * that will be. Whoever's already followed, or can't be (the account itself, across a block), is left out.
 */
@Composable
private fun PackAbout(pack: StarterPack, state: StarterPackState, actions: PostActions, line: Boolean = true) {
    val account = actions.account
    val colors = Parfait.colors
    var asking by remember { mutableStateOf<List<ProfileBasic>?>(null) }
    var following by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    // How many people it brings: its feeds are a section of their own.
    val about = pack.people?.let { if (it == 1) "1 person" else "${NumberFormat.getIntegerInstance().format(it)} people" }
    MadeHeader(null, pack.info.name, "Starter pack", pack.info.creator, pack.info.description, null, actions, note = about, line = line) {
        if (account.viewer != null && pack.info.creator.did == account.viewer) {
            PageButton("Edit", done = true) { state.editing = true }
            if (pack.info.list != null) {
                // At most 150, as Bluesky has them.
                val full = (state.people()?.people?.size ?: pack.people ?: 0) >= PackLimits.PEOPLE
                PageButton("Add people", done = true, enabled = !full) { state.adding = true }
            }
        }
        if (!account.isGuest && pack.info.list != null) {
            // Everyone followed, once it's done: felt, as the iOS app has it.
            val felt = LocalHapticFeedback.current
            var wasDone by remember { mutableStateOf(done) }
            LaunchedEffect(done) {
                if (done && !wasDone) felt.performHapticFeedback(HapticFeedbackType.Confirm)
                wasDone = done
            }
            PageButton(if (done) "Following all" else if (following) "Following…" else "Follow all", done = done, enabled = !following && !done) {
                val list = pack.info.list ?: return@PageButton
                following = true
                actions.model.act {
                    // Everyone in it, in full, and who of them isn't followed yet: asked about first.
                    val everyone = quietly { account.client.everyone(list) }
                    following = false
                    if (everyone == null) {
                        actions.say("Couldn't load the people in this starter pack")
                        return@act
                    }
                    asking = everyone.filter { it.did != account.did && it.viewer?.following == null && it.viewer?.blocking == null && it.viewer?.blockedBy != true }
                }
            }
        }
    }
    asking?.let { left ->
        AskDialog(
            if (left.isEmpty()) "You already follow everyone in this starter pack" else "Follow ${left.size} ${if (left.size == 1) "person" else "people"}?", { asking = null },
            text = if (left.isEmpty()) null else ({ Text("You can unfollow any of them later.") }),
            confirm = {
                TextButton({
                    asking = null
                    if (left.isEmpty()) return@TextButton
                    val did = account.viewer ?: return@TextButton
                    following = true
                    actions.model.act {
                        val made = quietly { account.client.followAll(left.map { it.did }, did) }
                        following = false
                        if (made == null) return@act actions.say("Couldn't follow them")
                        // Those Bluesky took: the rest, a few at a time, can be refused.
                        account.interactions.followed(left, made)
                        done = made.size == left.size
                        actions.say(if (done) "Followed ${made.size} ${if (made.size == 1) "person" else "people"}" else "Followed ${made.size} of ${left.size} people")
                        state.people()?.refresh(account)
                    }
                }) { Text(if (left.isEmpty()) "OK" else "Follow all") }
            },
            cancel = if (left.isEmpty()) null else ({ TextButton({ asking = null }) { Text("Cancel", color = colors.ink) } }),
        )
    }
}
