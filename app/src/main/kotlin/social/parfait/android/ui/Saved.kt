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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.text.NumberFormat
import kotlin.coroutines.cancellation.CancellationException
import social.parfait.android.AccountContext
import social.parfait.kit.FeedTuning
import social.parfait.kit.ListInfo
import social.parfait.kit.PackLimits
import social.parfait.kit.Route
import social.parfait.kit.SavedFeed
import social.parfait.kit.StarterPack
import social.parfait.kit.StarterPackInfo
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
        BOOKMARKS("Saved"), LIKES("Likes"), FEEDS("Feeds"), LISTS("Lists"), PACKS("Packs");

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
    var saved by mutableStateOf<List<SavedFeed>?>(null)

    /** The lists and starter packs the account made itself. */
    var ownLists by mutableStateOf<List<ListInfo>?>(null)
    var packs by mutableStateOf<List<StarterPackInfo>?>(null)

    suspend fun loadSaved(account: AccountContext) {
        val preferences = account.preferences ?: return
        quietly { saved = account.client.savedFeeds(preferences) }
    }

    suspend fun loadLists(account: AccountContext) {
        quietly { ownLists = account.client.lists(account.did).first }
    }

    suspend fun loadPacks(account: AccountContext) {
        quietly { packs = account.client.starterPacks(account.did).first }
    }
}

@Composable
fun SavedScreen(state: SavedState, actions: PostActions, interactions: Interactions, bottom: Int) {
    val account = actions.account
    // A new list or starter pack being made, from its section.
    var making by remember { mutableStateOf<SavedState.Section?>(null) }
    when (making) {
        SavedState.Section.LISTS -> ListEditor(null, actions) { making = null }
        SavedState.Section.PACKS -> PackEditor(null, actions) { making = null }
        else -> Unit
    }
    LaunchedEffect(state.section, account.did, account.preferences) {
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
            SavedState.Section.BOOKMARKS -> FeedList(state.bookmarks, actions, interactions, bottom = bottom)
            SavedState.Section.LIKES -> FeedList(state.likes, actions, interactions, bottom = bottom)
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
                    SavedState.Section.FEEDS -> if (state.saved == null) state.loadSaved(account)
                    SavedState.Section.LISTS -> if (state.ownLists == null) {
                        if (state.saved == null) state.loadSaved(account)
                        state.loadLists(account)
                    }
                    SavedState.Section.PACKS -> if (state.packs == null) state.loadPacks(account)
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

/** Something still being read, or a word where there's nothing. */
@Composable
private fun Waiting(empty: String?) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        if (empty == null) Waiting(size = 32.dp)
        else Text(empty, style = MaterialTheme.typography.bodyMedium, color = Parfait.colors.faint)
    }
}

/** A feed's or list's picture, or a sign for its kind. */
@Composable
private fun Picture(url: String?, sign: androidx.compose.ui.graphics.vector.ImageVector) {
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Parfait.colors.raised), contentAlignment = Alignment.Center) {
        if (url != null) AsyncImage(url, null, Modifier.fillMaxSize())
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
    picture: String?, sign: androidx.compose.ui.graphics.vector.ImageVector, name: String, about: String?,
    pinned: Boolean?, open: () -> Unit, togglePin: (() -> Unit)?, remove: (() -> Unit)?,
) {
    val colors = Parfait.colors
    var holding by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().combinedClickable(onLongClickLabel = "Options", onLongClick = { if (remove != null) holding = true }, onClick = open)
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
                    Icon(if (pinned) Icons.PinFilled else Icons.Pin, if (pinned) "Unpin" else "Pin to tabs", Modifier.size(20.dp), tint = if (pinned) colors.gold else colors.faint)
                }
            }
        }
        DropdownMenu(holding, { holding = false }, shape = RoundedCornerShape(18.dp), containerColor = colors.lifted) {
            DropdownMenuItem({ MenuText("Remove from saved", color = colors.live) }, { holding = false; remove?.invoke() })
        }
    }
}

/** Every feed the account has saved, in its order, each with its pin: pinned, it's among the account's tabs. */
@Composable
private fun SavedFeeds(state: SavedState, actions: PostActions, bottom: Int) {
    val saved = state.saved?.filter { it !is SavedFeed.OfList }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pagePadding(bottom, top = 8.dp)) {
        if (saved == null) item("waiting") { Waiting(null) }
        items(saved.orEmpty(), key = { it.id }) { item ->
            when (item) {
                is SavedFeed.Following -> SavedRow(
                    null, Icons.Home, "Following", "Posts from people you follow", item.pinned,
                    open = { actions.model.push(Route.Following, "Following") },
                    togglePin = { changePin(state, actions, "timeline", null, item) },
                    remove = null,
                )
                is SavedFeed.Feed -> SavedRow(
                    item.feed.avatar, Icons.Feed, item.feed.displayName, "Feed by @${item.feed.creator.handle}", item.pinned,
                    open = { actions.model.push(Route.Feed(item.feed.uri), item.feed.displayName, item.feed.avatar) },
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
    val own = state.ownLists
    val savedLists = state.saved?.filterIsInstance<SavedFeed.OfList>()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pagePadding(bottom, top = 8.dp)) {
        if (!actions.account.isGuest) item("new") { NewRow("New list", make) }
        if (own == null || savedLists == null) {
            item("waiting") { Waiting(null) }
            return@LazyColumn
        }
        val others = savedLists.filter { saved -> own.none { it.uri == saved.list.uri } }
        if (own.isEmpty() && others.isEmpty()) item("none") { Waiting("No lists yet.") }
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
        open = { actions.model.push(Route.FeedList(list.uri), list.name, list.avatar) },
        togglePin = { changePin(state, actions, "list", list.uri, saved ?: SavedFeed.OfList(list, false)) },
        // Only what's saved can be taken out: one of your own you haven't saved stays, being yours.
        remove = saved?.let { { removeSaved(state, actions, "list", list.uri, it) } },
    )
}

/** Pinned among the tabs, or unpinned: shown so at once, saved behind; a list not saved yet, saved as it's pinned. */
private fun changePin(state: SavedState, actions: PostActions, type: String, uri: String?, item: SavedFeed) {
    val was = state.saved
    val now = !item.pinned
    val changed: SavedFeed = when (item) {
        is SavedFeed.Following -> item.copy(pinned = now)
        is SavedFeed.Feed -> item.copy(pinned = now)
        is SavedFeed.OfList -> item.copy(pinned = now)
    }
    state.saved = if (was.orEmpty().any { it.id == item.id }) was.orEmpty().map { if (it.id == item.id) changed else it } else was.orEmpty() + changed
    pin(actions, type, uri ?: "following", now) { state.saved = was }
}

/** Taken out of the saved ones at once; back if Bluesky won't have it. */
private fun removeSaved(state: SavedState, actions: PostActions, type: String, uri: String, item: SavedFeed) {
    val was = state.saved
    state.saved = was?.filter { it.id != item.id }
    val account = actions.account
    actions.model.act {
        try {
            (account.pds ?: account.client).unsave(type, uri)
            actions.model.refresh(account)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            state.saved = was
            actions.say("Couldn't remove it")
        }
    }
}

/** The account's own starter packs, as on its profile: Bluesky has no saving anyone else's. */
@Composable
private fun OwnPacks(state: SavedState, actions: PostActions, bottom: Int, make: () -> Unit) {
    val packs = state.packs
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pagePadding(bottom, top = 8.dp)) {
        if (!actions.account.isGuest) item("new") { NewRow("New starter pack", make) }
        when {
            packs == null -> item("waiting") { Waiting(null) }
            packs.isEmpty() -> item("none") { Waiting("You haven't made a starter pack.") }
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
    var failed by mutableStateOf(false)
        private set
    var section by mutableStateOf(Section.PEOPLE)
    private var members: PeopleState? = null

    /** One of yours, being changed, or having people put in it. */
    var editing by mutableStateOf(false)
    var adding by mutableStateOf(false)

    /** Who's in it, a page at a time, once its list is known. */
    fun people(): PeopleState? = members ?: pack?.info?.list?.let { list -> PeopleState.members(list).also { members = it } }

    suspend fun load(account: AccountContext) {
        runCatching { account.client.starterPack(uri) }.onSuccess { pack = it }.onFailure { failed = it !is CancellationException }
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
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.TopCenter) {
            if (state.failed) Text("This starter pack can't be found.", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            else Waiting()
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
        LaunchedEffect(Unit) { people.all(account) }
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
    var asking by remember { mutableStateOf<List<String>?>(null) }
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
            PageButton(if (done) "Following all" else if (following) "Looking…" else "Follow all", done = done, enabled = !following && !done) {
                val list = pack.info.list ?: return@PageButton
                following = true
                actions.model.act {
                    // Everyone in it, in full, and who of them isn't followed yet: asked about first.
                    val everyone = runCatching { account.client.everyone(list) }.getOrNull()
                    following = false
                    if (everyone == null) {
                        actions.say("Couldn't read who's in it")
                        return@act
                    }
                    asking = everyone.filter { it.did != account.did && it.viewer?.following == null && it.viewer?.blocking == null && it.viewer?.blockedBy != true }.map { it.did }
                }
            }
        }
    }
    asking?.let { left ->
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text(if (left.isEmpty()) "You follow everyone in it" else "Follow ${left.size} ${if (left.size == 1) "person" else "people"}?") },
            text = { if (left.isNotEmpty()) Text("Everyone in “${pack.info.name}” you don't follow yet.", color = colors.muted) },
            confirmButton = {
                TextButton({
                    asking = null
                    if (left.isEmpty()) return@TextButton
                    val did = account.viewer ?: return@TextButton
                    following = true
                    actions.model.act {
                        runCatching { account.client.followAll(left, did) }
                            .onSuccess { made ->
                                done = true
                                actions.say("Followed ${made.size} ${if (made.size == 1) "person" else "people"}")
                                state.people()?.refresh(account)
                            }
                            .onFailure { actions.say("Couldn't follow them") }
                        following = false
                    }
                }) { Text(if (left.isEmpty()) "OK" else "Follow all") }
            },
            dismissButton = { if (left.isNotEmpty()) TextButton({ asking = null }) { Text("Cancel") } },
            containerColor = colors.paper,
        )
    }
}

