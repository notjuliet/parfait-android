package social.parfait.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import social.parfait.android.AccountContext
import social.parfait.android.trouble
import social.parfait.kit.AuthorSection
import social.parfait.kit.Embed
import social.parfait.kit.FeedInfo
import social.parfait.kit.FeedSlice
import social.parfait.kit.FeedTuning
import social.parfait.kit.ListInfo
import social.parfait.kit.MediaTile
import social.parfait.kit.PeopleKind
import social.parfait.kit.Picture
import social.parfait.kit.PostModeration
import social.parfait.kit.PostNotices
import social.parfait.kit.PostSubscription
import social.parfait.kit.ProfileBasic
import social.parfait.kit.ProfileDetailed
import social.parfait.kit.ProfileEdits
import social.parfait.kit.ProfileLink
import social.parfait.kit.ProfileModeration
import social.parfait.kit.Reporting
import social.parfait.kit.RichText
import social.parfait.kit.Route
import social.parfait.kit.StarterPackInfo
import social.parfait.kit.Unavailable
import social.parfait.kit.WebLink
import social.parfait.kit.addToList
import social.parfait.kit.canChat
import social.parfait.kit.deleteRecord
import social.parfait.kit.feeds
import social.parfait.kit.lists
import social.parfait.kit.listsWith
import social.parfait.kit.likes
import social.parfait.kit.ownLikes
import social.parfait.kit.profileDetailed
import social.parfait.kit.quietly
import social.parfait.kit.starterPacks

/** How tall a profile's buttons are, round or pills, all of them: Material's own, a touch over the iOS app's 34. */
private val HEADER_BUTTON = 40.dp

/**
 * Following them, or not yet: for an account looking at someone else. Followed, it reads Following (Mutuals, where they
 * follow back), and tapped, offers being told when they post, where they let you, as the iOS app has it; and Unfollow,
 * a step away rather than under a thumb.
 */
@Composable
fun FollowPill(profile: ProfileDetailed, actions: PostActions, interactions: Interactions) {
    val account = actions.account
    val who = profile.basic
    if (account.isGuest || who.did == account.did) return
    val colors = Parfait.colors
    val stands = interactions.viewer(who)
    val following = stands.following != null
    val followsYou = stands.followedBy != null
    var open by remember { mutableStateOf(false) }
    val told = interactions.notices(profile)
    val felt = LocalHapticFeedback.current
    // Whether they let you be told of their posts: anyone who follows them unless they've said only mutuals, or nobody.
    val letsYou = when (profile.allowsNotices) {
        PostNotices.FOLLOWERS -> true
        PostNotices.MUTUALS -> followsYou
        PostNotices.NONE -> false
    }
    Box {
        // One button, followed or not, so its shape moves from the one to the other.
        FollowToggle(
            following,
            { now ->
                if (now) {
                    // Felt, as the iOS app has it.
                    felt.performHapticFeedback(HapticFeedbackType.ToggleOn)
                    actions.model.act { interactions.toggleFollow(who, account, actions.say) }
                } else {
                    open = true
                }
            },
            height = HEADER_BUTTON, filled = true, quiet = colors.ink,
        ) {
            if (following && told.isOn) {
                Icon(Icons.Notified, "Notified when they post", Modifier.size(16.dp), tint = colors.goldInk)
                Spacer(Modifier.width(6.dp))
            }
            Text(
                when {
                    following -> if (followsYou) "Mutuals" else "Following"
                    followsYou -> "Follow back"
                    else -> "Follow"
                },
                style = MaterialTheme.typography.titleSmall,
            )
        }
        if (following) Menu(open, { open = false }) {
            if (told.isOn || letsYou) {
                Text(
                    "Get notified when they post", Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelLarge, color = colors.goldInk,
                )
                for ((choice, name) in listOf(
                    PostSubscription(post = true, reply = true) to "Posts and replies",
                    PostSubscription(post = true, reply = false) to "Posts",
                    PostSubscription.NONE to "No notifications",
                )) {
                    DropdownMenuItem(
                        { MenuText(name) },
                        {
                            open = false
                            actions.model.act { interactions.setNotices(choice, profile, account, actions.say) }
                        },
                        leadingIcon = { RadioButton(told == choice, null) },
                    )
                }
                Hairline()
            }
            DropdownMenuItem(
                { MenuText("Unfollow", color = colors.liveInk) },
                { open = false; actions.model.act { interactions.toggleFollow(who, account, actions.say) } },
                leadingIcon = { Icon(Icons.RemovePerson, null, Modifier.size(20.dp), tint = colors.liveInk) },
            )
        }
    }
}

/** What's open from a profile's menu, one at a time. */
private sealed interface ProfileAsking {
    data object Block : ProfileAsking
    data object Report : ProfileAsking
    data object Lists : ProfileAsking
}

/**
 * Sharing someone, and, for someone else's profile, muting them or only their reposts, putting them on your lists,
 * reporting them, and blocking them: as the iOS app's menu on a profile has it.
 */
@Composable
fun ProfileMore(profile: ProfileDetailed, actions: PostActions, interactions: Interactions) {
    val account = actions.account
    val who = profile.basic
    val colors = Parfait.colors
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf<ProfileAsking?>(null) }
    val stands = interactions.viewer(who)
    val other = !account.isGuest && who.did != account.did
    val link = WebLink.profile(who.did)
    Box {
        Box(
            Modifier.size(HEADER_BUTTON).clip(CircleShape).border(1.dp, colors.line, CircleShape)
                .clickable(onClickLabel = "Show options") { open = true },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.More, "More", Modifier.size(18.dp), tint = colors.ink) }
        Menu(open, { open = false }) {
            // Shared, or its link copied, side by side, as in a post's menu and the iOS app's.
            ShareRow(link, WebLink.profile(who.did, onBsky = true), actions.say) { open = false }
            // Your other accounts, to see them as one of those instead, as the web and the iOS app offer.
            val others = actions.openAs
            if (others.isNotEmpty()) {
                Hairline()
                Text("Open as", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium, color = colors.faint)
                for (each in others) {
                    DropdownMenuItem(
                        { MenuText(if (each.isGuest) "Guest" else each.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        { open = false; actions.openProfileAs(who, each) },
                        leadingIcon = { Avatar(each.profile?.avatar, 24) },
                    )
                }
            }
            if (other) {
                Hairline()
                DropdownMenuItem(
                    { MenuText(if (stands.muted) "Unmute account" else "Mute account") },
                    { open = false; actions.model.act { interactions.toggleMute(who, account, actions.say) } },
                    leadingIcon = { Icon(if (stands.muted) Icons.Unmute else Icons.Mute, null, Modifier.size(20.dp), tint = Parfait.colors.muted) },
                )
                // Their reposts alone kept out of feeds, as on the web: not while they're muted anyway.
                if (!stands.muted) {
                    DropdownMenuItem(
                        { MenuText(if (stands.mutedOnlyReposts) "Show reposts in feeds" else "Hide reposts in feeds") },
                        { open = false; actions.model.act { interactions.toggleRepostMute(who, account, actions.say) } },
                        leadingIcon = { Icon(if (stands.mutedOnlyReposts) Icons.Repost else Icons.Hide, null, Modifier.size(20.dp), tint = Parfait.colors.muted) },
                    )
                }
                DropdownMenuItem(
                    { MenuText("Add to lists") },
                    { open = false; asking = ProfileAsking.Lists },
                    leadingIcon = { Icon(Icons.ModerationLists, null, Modifier.size(20.dp), tint = Parfait.colors.muted) },
                )
                DropdownMenuItem(
                    { MenuText("Report account") },
                    { open = false; asking = ProfileAsking.Report },
                    leadingIcon = { Icon(Icons.Report, null, Modifier.size(20.dp), tint = Parfait.colors.muted) },
                )
                if (stands.blocking != null) {
                    DropdownMenuItem(
                        { MenuText("Unblock account") },
                        { open = false; actions.model.act { interactions.toggleBlock(who, account, actions.say) } },
                        leadingIcon = { Icon(Icons.Unblock, null, Modifier.size(20.dp), tint = Parfait.colors.muted) },
                    )
                } else {
                    DropdownMenuItem(
                        { MenuText("Block account", color = colors.liveInk) },
                        { open = false; asking = ProfileAsking.Block },
                        leadingIcon = { Icon(Icons.Block, null, Modifier.size(20.dp), tint = colors.liveInk) },
                    )
                }
            }
        }
    }
    when (asking) {
        ProfileAsking.Block -> Confirm(
            "Block @${who.handle}?",
            "Neither of you will see the other's posts, and they won't be able to follow, mention, or reply to you. Blocks are public.",
            "Block", dismiss = { asking = null },
        ) {
            asking = null
            actions.model.act { interactions.toggleBlock(who, account, actions.say) }
        }
        ProfileAsking.Report -> ReportSheet(Reporting.Subject.Account(who.did), actions) { asking = null }
        ProfileAsking.Lists -> AddToLists(profile.basic, actions) { asking = null }
        null -> Unit
    }
}

/**
 * Putting someone on your lists, or taking them off, as on the web: every list of yours, each ticked if they're on it;
 * a tap changes it at once, saved behind, and put back with a word if Bluesky refuses.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddToLists(who: ProfileBasic, actions: PostActions, close: () -> Unit) {
    val account = actions.account
    val colors = Parfait.colors
    val lists = rememberFetched(who.did) { account.client.listsWith(who.did) }
    // Their place on each list, as changed here since it was read: by the list, the item's address, or none.
    val places = remember { mutableStateMapOf<String, String?>() }
    var making by remember { mutableStateOf(false) }
    // What couldn't be done, said here: under the sheet, it wouldn't be seen.
    var refused by remember { mutableStateOf<String?>(null) }
    if (making) {
        ListEditor(null, actions, adding = who) { made ->
            making = false
            if (made) close()
        }
    }
    ModalBottomSheet(close, sheetState = wholeSheet(), containerColor = colors.paper) {
        Column(Modifier.fillMaxHeight().navigationBarsPadding()) {
            Text("Add to lists", Modifier.padding(horizontal = 20.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = colors.ink)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("@${who.handle}", Modifier.padding(horizontal = 20.dp, vertical = 2.dp).weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.faint)
                if (lists.value != null) TextButton({ making = true }, Modifier.padding(end = 8.dp)) { Text("New list") }
            }
            refused?.let { Text(it, Modifier.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium, color = colors.liveInk) }
            lists.Shown("Couldn't load your lists.") { shown ->
                if (shown.isEmpty()) Text(
                    "You haven't created any lists yet.", Modifier.padding(20.dp), style = MaterialTheme.typography.bodyMedium, color = colors.muted,
                ) else LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(shown, key = { it.list.uri }) { membership ->
                        val list = membership.list
                        val item = if (list.uri in places) places[list.uri] else membership.item
                        val on = item != null
                        Row(
                            Modifier.fillMaxWidth().toggleable(on, enabled = item != "pending", role = Role.Checkbox) {
                                val did = account.viewer ?: return@toggleable
                                refused = null
                                if (on) {
                                    places[list.uri] = null
                                    actions.model.act {
                                        try {
                                            account.client.deleteRecord(item)
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            places[list.uri] = item
                                            refused = "Couldn't remove them from ${list.name}"
                                        }
                                    }
                                } else {
                                    places[list.uri] = "pending"
                                    actions.model.act {
                                        try {
                                            places[list.uri] = account.client.addToList(list.uri, who.did, did)
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            places[list.uri] = null
                                            refused = "Couldn't add them to ${list.name}"
                                        }
                                    }
                                }
                            }.padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(colors.raised), contentAlignment = Alignment.Center) {
                                if (list.avatar != null) SmallPicture(list.avatar, Modifier.fillMaxSize())
                                else Icon(Icons.List, null, Modifier.size(20.dp), tint = colors.muted)
                            }
                            Spacer(Modifier.width(PostSize.GAP.dp))
                            Column(Modifier.weight(1f)) {
                                Text(list.name, style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (list.isModeration) "Moderation list" else "List", style = MaterialTheme.typography.bodyMedium, color = colors.faint)
                            }
                            Checkbox(on, null)
                        }
                    }
                }
            }
        }
    }
}

/** Something someone made, as a row: its picture or a sign for its kind, its name, and what it is. */
@Composable
fun MadeRow(picture: String?, sign: ImageVector, name: String, about: String, open: () -> Unit) {
    val colors = Parfait.colors
    Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(PostSize.AVATAR.dp).clip(RoundedCornerShape(10.dp)).background(colors.raised), contentAlignment = Alignment.Center) {
            if (picture != null) SmallPicture(picture, Modifier.fillMaxSize())
            else Icon(sign, null, Modifier.size(20.dp), tint = colors.muted)
        }
        Spacer(Modifier.width(PostSize.GAP.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(about, style = MaterialTheme.typography.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * What someone's made (`what`, "feeds"), one under another, under their profile, more of it as its end nears: still being
 * read, or a word where there's none.
 */
@Composable
fun <T : Any> MadeList(
    made: Paged<T>, what: String, empty: String, header: @Composable () -> Unit, bottom: Int, account: AccountContext, alsoRefresh: suspend () -> Unit, row: @Composable (T) -> Unit,
) {
    val colors = Parfait.colors
    val scope = rememberCoroutineScope()
    val shown = made.items
    LaunchedEffect(made, account.did) { made.start(account) }
    val scrolled = remember(made) { Scrolled(made.list) }
    ReadsOn(scrolled, 6, { made.items?.size?.takeIf { it > 0 && !made.loading && !made.failed } }) { made.more(account) }
    Refreshing(false, { together(alsoRefresh) { made.refresh(account) } }, scrolled = scrolled) {
        LazyColumn(Modifier.fillMaxSize(), state = made.list, contentPadding = pagePadding(bottom)) {
            item("header") { header() }
            when {
                shown == null -> item("waiting") {
                    if (made.failed) TryAgain("Couldn't load $what.", Modifier.fillMaxWidth().padding(24.dp)) { scope.launch { made.refresh(account) } } else OnItsWay()
                }
                shown.isEmpty() -> item("none") {
                    Text(
                        empty, Modifier.fillMaxWidth().padding(32.dp), style = MaterialTheme.typography.bodyMedium, color = colors.faint,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            items(shown.orEmpty()) { row(it) }
            if (made.failed && !shown.isNullOrEmpty()) item("stuck") {
                TryAgain("Couldn't load more.", Modifier.fillMaxWidth().padding(16.dp)) { scope.launch { made.more(account) } }
            }
        }
    }
}

/**
 * Photos and videos from someone's posts, as a wall of thumbnails in their own shapes, three across, as the web and the
 * iOS app have it: pictures and videos opening to be looked at, one after another, their post under them, a GIF its post; a
 * video, a GIF or several pictures marked; one the account's settings cover, covered, saying why.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaWall(
    state: FeedState, actions: PostActions, interactions: Interactions, header: @Composable () -> Unit, bottom: Int,
    grid: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    /** What else is read again as it's refreshed: whose it is. */
    alsoRefresh: suspend () -> Unit = {},
) {
    val account = actions.account
    val colors = Parfait.colors
    val scope = rememberCoroutineScope()
    // Read once it's shown, after any first read already under way (made ready ahead, as the section beside the one shown).
    LaunchedEffect(state, account.did) {
        snapshotFlow { state.loading }.first { !it }
        if (state.slices.isEmpty()) state.refresh(account)
    }
    val tiles = remember(state.slices) { state.slices.mapNotNull { MediaTile.of(it.item.post) }.distinctBy { it.id } }
    val stage = LocalStage.current
    // Those shown from under their covers, here or opened: uncovered in both, until they're covered again.
    val shown = remember(state) { mutableMapOf<String, MutableState<Boolean>>() }
    fun shown(tile: MediaTile) = shown.getOrPut(tile.id) { mutableStateOf(false) }

    /** What a tile opens, each with its post and why it's covered: nothing that may not be seen at all. */
    fun opens(tile: MediaTile): List<Stage.Opened.Gallery.Item> {
        val shows = tile.shows.ifEmpty { return emptyList() }
        val moderation = PostModeration.of(interactions.asSeen(tile.post), account.moderation)
        if (moderation.media?.canUncover == false) return emptyList()
        val from = MediaPost.of(tile.post, moderation.hidesAvatar, actions, interactions)
        val cover = moderation.media?.let { MediaCover(it.label, shown(tile)) }
        return shows.map { Stage.Opened.Gallery.Item(it, from, cover) }
    }

    // Opened from here, and gone through: more of it as there is more, asked for as its end nears, and the tile of the one in
    // front in sight, for it to go back into.
    var opened by remember { mutableStateOf<Stage.Opened.Gallery?>(null) }
    val gallery = opened?.takeIf { stage?.opened === it }
    val tilesNow by rememberUpdatedState(tiles)
    LaunchedEffect(gallery, tiles) { gallery?.extend(tiles.flatMap(::opens)) }
    LaunchedEffect(gallery) {
        if (gallery == null) return@LaunchedEffect
        launch {
            snapshotFlow { state.slices.size.takeIf { gallery.nearEnd && !state.loading && state.error == null } }.collect { if (it != null) state.more(account) }
        }
        snapshotFlow { gallery.front.from.uri }.drop(1).collect { post ->
            // After the header.
            val at = tilesNow.indexOfFirst { it.id == post } + 1
            if (at > 0) grid.bringIntoSight(at)
        }
    }
    val scrolled = remember(grid) { Scrolled(grid) }
    ReadsOn(scrolled, 9, { state.slices.size.takeIf { !state.loading && state.error == null } }) { state.more(account) }
    Refreshing(state.refreshing, { together(alsoRefresh) { state.refresh(account) } }, scrolled = scrolled) {
        LazyVerticalStaggeredGrid(
            StaggeredGridCells.Fixed(3), Modifier.fillMaxSize(), state = grid,
            contentPadding = pagePadding(bottom), verticalItemSpacing = 2.dp,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item("header", span = StaggeredGridItemSpan.FullLine) { header() }
            items(tiles.size, key = { tiles[it].id }) { index ->
                val tile = tiles[index]
                MediaTileView(tile, actions, interactions, shown(tile)) {
                    val items = tiles.flatMap(::opens)
                    val at = items.indexOfFirst { it.from.uri == tile.id }
                    // A GIF opens its post, and what may not be seen at all is left to it, to say why.
                    if (at < 0) return@MediaTileView actions.openThread(tile.post)
                    shown(tile).value = true
                    opened = Stage.Opened.Gallery(items, at).also { stage?.opened = it }
                }
            }
            if (tiles.isEmpty() || state.error != null) {
                item("empty", span = StaggeredGridItemSpan.FullLine) {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        when {
                            state.loading -> Waiting(size = 32.dp)
                            state.error != null -> TryAgain(state.error ?: "") { scope.launch { if (tiles.isEmpty()) state.refresh(account) else state.more(account) } }
                            else -> Text("No media yet.", style = MaterialTheme.typography.bodyMedium, color = colors.faint)
                        }
                    }
                }
            }
        }
    }
}

/** Scrolls to one that isn't wholly in sight, a little down from the top. */
private suspend fun LazyStaggeredGridState.bringIntoSight(index: Int) {
    val now = layoutInfo
    val seen = now.visibleItemsInfo.firstOrNull { it.index == index }
    val top = now.viewportStartOffset + now.beforeContentPadding
    val foot = now.viewportEndOffset - now.afterContentPadding
    if (seen != null && seen.offset.y >= top && seen.offset.y + seen.size.height <= foot) return
    scrollToItem(index, -(foot - top) / 3)
}

/** What a tile is, for TalkBack. */
private val MediaTile.Kind.said: String
    get() = when (this) {
        MediaTile.Kind.VIDEO -> "Video"
        MediaTile.Kind.GIF -> "GIF"
        MediaTile.Kind.IMAGES -> "Images"
        else -> "Image"
    }

/**
 * One of the wall's tiles. Pictures and videos open in the viewer, growing out of it, their post under them; a GIF opens
 * its post. Covered, it says why under its sign, so a tap on it, which shows it, is knowing what it shows: `shown`, here
 * and opened, with a way to cover it again there.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaTileView(tile: MediaTile, actions: PostActions, interactions: Interactions, shown: State<Boolean>, open: () -> Unit) {
    val account = actions.account
    val colors = Parfait.colors
    val stage = LocalStage.current
    val moderation = remember(tile.post, account.moderation) { PostModeration.of(interactions.asSeen(tile.post), account.moderation) }
    val veil = moderation.media.takeIf { !shown.value }
    val place = Stage.Opened.Gallery.tilePlace(tile.id)
    // Held, opened in a new tab instead, as the iOS app offers.
    var holding by remember { mutableStateOf(false) }

    Box(
        Modifier.fillMaxWidth().aspectRatio((1 / tile.height).toFloat()).picturePlace(stage, place).background(colors.raised)
            .combinedClickable(onClickLabel = "Open", onLongClickLabel = "Open in new tab", onLongClick = { holding = true }) { open() },
    ) {
        // From the tile held.
        Menu(holding, { holding = false }) {
            MenuRow(Icons.Outward, "Open in new tab") { holding = false; actions.openInNewTab(tile.post) }
        }
        if (veil?.canUncover != false) {
            AsyncImage(
                // With no description of its own, what it is.
                tile.thumb, tile.alt.ifEmpty { tile.kind.said }.takeIf { veil == null },
                Modifier.fillMaxSize().then(if (veil != null) Modifier.unseen(24.dp) else Modifier),
                contentScale = ContentScale.Crop,
            )
        }
        if (veil != null) {
            Column(
                Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.25f)).padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val white = Color.White.copy(alpha = 0.9f)
                Icon(Icons.Hide, null, Modifier.size(20.dp), tint = white)
                Text(veil.label, style = MaterialTheme.typography.labelMedium, color = white, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
            return@Box
        }
        val mark = when (tile.kind) {
            MediaTile.Kind.VIDEO -> Icons.Video
            MediaTile.Kind.IMAGES -> Icons.Pictures
            else -> null
        }
        if (mark != null) Icon(mark, null, Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp), tint = Color.White)
        if (tile.kind == MediaTile.Kind.GIF) {
            Text(
                "GIF", Modifier.align(Alignment.TopEnd).padding(6.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp),
                style = MaterialTheme.typography.labelSmall, color = Color.White,
            )
        }
    }
}

/**
 * Someone's profile: who they are, and, chosen over the bar, their posts, replies and media, and what they've liked;
 * and the feeds, lists and starter packs they've made, where they've made any, as the web and the iOS app show them.
 */
class ProfileState(val actor: String) {
    enum class Section(val title: String, val posts: AuthorSection?) {
        // A labeler's labels first, as what it's for.
        LABELS("Labels", null),
        POSTS("Posts", AuthorSection.POSTS), REPLIES("Replies", AuthorSection.REPLIES), MEDIA("Media", AuthorSection.MEDIA),
        LIKES("Likes", null), FEEDS("Feeds", null), LISTS("Lists", null), PACKS("Starter packs", null);
        val icon: ImageVector
            get() = when (this) {
                LABELS -> Icons.SectionLabels
                POSTS -> Icons.SectionPosts
                REPLIES -> Icons.SectionReplies
                MEDIA -> Icons.SectionMedia
                LIKES -> Icons.SectionLikes
                FEEDS -> Icons.SectionFeeds
                LISTS -> Icons.SectionLists
                PACKS -> Icons.SectionStarterPacks
            }
    }

    var profile by mutableStateOf<ProfileDetailed?>(null)
    var section by mutableStateOf(Section.POSTS)

    /** The labelers whose labels its profile was read with: read again once the account's are known, or change. */
    var readWith: List<String>? = null
        private set

    /** Why they couldn't be read, when they couldn't. */
    var failure by mutableStateOf<String?>(null)
        private set

    /** Why Bluesky won't show them, when trying again won't help. */
    var unavailable by mutableStateOf<Unavailable?>(null)
        private set

    /** A labeler's opened on its labels, as on the web: once, so going to its posts stays there. */
    var openedOnLabels = false

    /** Who they are shown in a card over their posts, risen from the row (see [RisingCard]); and whether that's been chosen for opening yet. */
    var showsCard by mutableStateOf(false)
    var openingChosen = false

    /** Each kind of their posts, as it was left: switching back finds it where it was. */
    val feeds = Section.entries.mapNotNull { section -> section.posts?.let { section to FeedState.author(actor, it) } }.toMap()

    /** Where the wall of their media is read to. */
    val wall = LazyStaggeredGridState()

    /**
     * What they've liked: Bluesky lists an account's likes to itself alone, but anyone's are there to read on their own
     * server. Other people's posts, left out as in any feed.
     */
    val likes = FeedState(FeedTuning.NONE) { account, cursor ->
        if (actor == account.did || profile?.basic?.did == account.did) account.client.ownLikes(account.did, cursor) else account.client.likes(actor, cursor)
    }

    /** What they've made, read once its section is looked at. */
    val madeFeeds = Paged<FeedInfo>({ it.uri }) { account, cursor -> account.client.feeds(actor, cursor) }
    val madeLists = Paged<ListInfo>({ it.uri }) { account, cursor -> account.client.lists(actor, cursor) }
    val madePacks = Paged<StarterPackInfo>({ it.uri }) { account, cursor -> account.client.starterPacks(actor, cursor) }

    suspend fun load(account: AccountContext) {
        val labelers = account.preferences?.labelers
        failure = null
        try {
            profile = account.client.profileDetailed(actor)
            readWith = labelers
            failure = null
            unavailable = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // Read again later (after an edit, say): who they were stays shown.
            if (profile != null) return
            failure = trouble(error, "Try again in a moment.")
            unavailable = Unavailable.of(error)
        }
    }

    /**
     * Saved: who they are read again until Bluesky's view of them has caught up, a little longer apart each time, as read at
     * once it still has them as they were.
     */
    suspend fun reload(account: AccountContext, saved: ProfileEdits) {
        val was = profile
        fun shows(now: String?, before: String?, change: Picture) = when (change) {
            is Picture.New -> now != null && now != before
            Picture.Removed -> now == null
            Picture.Unchanged -> true
        }
        for (attempt in 0 until 8) {
            delay(400L + attempt * 400L)
            load(account)
            val now = profile ?: continue
            if (now.basic.displayName.orEmpty() == saved.displayName.trim() && now.description == saved.description.trim() && now.pronouns == saved.pronouns.trim() &&
                shows(now.basic.avatar, was?.basic?.avatar, saved.avatar) && shows(now.banner, was?.banner, saved.banner)
            ) return
        }
    }

    /** The sections this profile has: what they've made only where there's any. */
    fun sections(): List<Section> {
        val shown = profile
        return Section.entries.filter { section ->
            when (section) {
                Section.LABELS -> shown?.isLabeler == true
                Section.FEEDS -> (shown?.feedCount ?: 0) > 0
                Section.LISTS -> (shown?.listCount ?: 0) > 0
                Section.PACKS -> (shown?.starterPackCount ?: 0) > 0
                else -> true
            }
        }
    }

    /** A section made ready before it's shown, as the one beside the one shown. */
    suspend fun prepare(account: AccountContext, section: Section) {
        when (section) {
            Section.POSTS, Section.REPLIES, Section.MEDIA -> feeds.getValue(section).prepare(account)
            Section.LIKES -> likes.prepare(account)
            Section.FEEDS -> madeFeeds.start(account)
            Section.LISTS -> madeLists.start(account)
            Section.PACKS -> madePacks.start(account)
            Section.LABELS -> Unit
        }
    }
}

@Composable
fun ProfileScreen(state: ProfileState, actions: PostActions, interactions: Interactions, bottom: Int, page: String? = null) {
    val account = actions.account
    val labelers = account.preferences?.labelers
    LaunchedEffect(state, account.did, labelers) {
        if (state.profile == null || state.readWith != labelers) state.load(account)
    }
    // Named in the bar by who they are once that's known: opened from a link, or by their DID, it was only that.
    LaunchedEffect(state.profile) {
        val who = state.profile?.basic ?: return@LaunchedEffect
        if (page != null) actions.model.changeTabs { describe(page, who.name, who.avatar) }
    }
    if (state.profile == null && state.failure != null) {
        ProfileUnavailable(state, account)
        return
    }
    val shown = state.sections()
    val section = state.section.takeIf { it in shown } ?: ProfileState.Section.POSTS
    // Pulled down in any section, who they are is read again with it.
    val whoToo: suspend () -> Unit = { state.load(account) }
    LaunchedEffect(state.profile?.isLabeler) {
        if (state.profile?.isLabeler == true && !state.openedOnLabels) {
            state.openedOnLabels = true
            state.section = ProfileState.Section.LABELS
        }
    }
    // Someone new to you opens with who they are over their posts, to tell whether to follow them; someone you follow, have
    // looked at before, or yourself, straight on their posts.
    LaunchedEffect(state.profile?.basic?.did) {
        val who = state.profile?.basic ?: return@LaunchedEffect
        if (state.openingChosen) return@LaunchedEffect
        state.openingChosen = true
        val seen = actions.model.seenBefore(account.did, who.did)
        if (who.did != account.did && interactions.asSeen(who).viewer?.following == null && !seen) state.showsCard = true
    }
    // Gone to something tapped in it: put away for coming back.
    DisposableEffect(state) { onDispose { state.showsCard = false } }
    val top = LocalPageTop.current
    val preview = actions.model.seen[state.actor]
    // Who they are: in the card over their posts, or, across a block, at the top of the page.
    val header: @Composable (inCard: Boolean) -> Unit = { inCard ->
        ProfileHeader(state.profile, actions, interactions, if (inCard) 0.dp else top, preview = preview, line = !inCard) { saved ->
            actions.model.act {
                state.reload(account, saved)
                actions.model.refresh(account)
            }
        }
    }
    // A block between you: who they are, then whose block it is where their posts would be, and nothing to switch between.
    val blocked = state.profile?.basic?.let { interactions.asSeen(it) }?.takeIf { it.viewer?.blocking != null || it.viewer?.blockingByList != null || it.viewer?.blockedBy == true }
    if (blocked != null) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pagePadding(bottom)) {
            item("header") { CompositionLocalProvider(LocalPageTop provides 0.dp) { header(false) } }
            item("block") { BlockNote(blocked.viewer) }
        }
        return
    }
    // Straight on what's in it, each section as it was left: switching back finds it where it was.
    val none: @Composable () -> Unit = {}
    var makingPack by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        // Asked for by coming here: what your own choices would fold in a feed, a mute, shown at once.
        CompositionLocalProvider(LocalAskedFor provides true) { when (section) {
            ProfileState.Section.LABELS -> state.profile?.let { LabelerLabels(it.basic.did, actions, none, bottom) }
            ProfileState.Section.POSTS -> FeedList(
                state.feeds.getValue(section), actions, interactions, bottom = bottom, alsoRefresh = whoToo,
                asLeft = { slices ->
                    // Yours: a pin changed here shows at once, as on the web and the iOS app.
                    val change = interactions.pinChange.takeIf { state.profile?.basic?.did == account.did }
                    if (change == null) slices else FeedSlice.pinning(slices, change.post)
                },
            )
            ProfileState.Section.REPLIES -> FeedList(state.feeds.getValue(section), actions, interactions, bottom = bottom, alsoRefresh = whoToo)
            ProfileState.Section.MEDIA -> MediaWall(state.feeds.getValue(section), actions, interactions, none, bottom, state.wall, whoToo)
            ProfileState.Section.LIKES ->
                if (state.profile?.basic?.did == account.did) KeptPosts(state.likes, interactions.likedHere, interactions::isUnliked, actions, interactions, bottom, whoToo)
                else FeedList(state.likes, actions, interactions, bottom = bottom, alsoRefresh = whoToo, empty = "Nothing liked yet.")
            ProfileState.Section.FEEDS -> MadeList(state.madeFeeds, "feeds", "No feeds yet.", none, bottom, account, whoToo) { feed -> FeedRow(feed, actions) }
            ProfileState.Section.LISTS -> MadeList(state.madeLists, "lists", "No lists.", none, bottom, account, whoToo) { list ->
                MadeRow(list.avatar, if (list.isModeration) Icons.Block else Icons.List, list.name, if (list.isModeration) "Moderation list" else "List") {
                    actions.model.push(Route.FeedList(list.uri), list.name, list.avatar)
                }
            }
            // Your own: a way to make another at the top, as the iOS app has it.
            ProfileState.Section.PACKS -> MadeList(
                state.madePacks, "starter packs", "No starter packs yet.",
                if ((state.profile?.basic?.did ?: state.actor) != account.did || account.isGuest) none else ({
                    NewRow("New starter pack") { makingPack = true }
                    Hairline()
                }),
                bottom, account, whoToo,
            ) { pack ->
                MadeRow(null, Icons.StarterPack, pack.name, pack.people?.let { if (it == 1) "1 person" else "$it people" } ?: "Starter pack") {
                    actions.model.push(Route.StarterPack(pack.uri), pack.name)
                }
            }
        } }
        RisingCard(state.showsCard, bottom, close = { state.showsCard = false }) { header(true) }
        if (makingPack) {
            PackEditor(null, actions) { made ->
                makingPack = false
                // Made: read again, the new one among them.
                if (made) actions.model.act { state.madePacks.refresh(account) }
            }
        }
        val who = state.profile?.basic ?: preview
        Sections(
            shown.map { it.title to it.icon }, shown.indexOf(section),
            {
                state.section = shown[it]
                state.showsCard = false
            },
            // Clear of the new post button, scrolling where there are more than fit.
            overBar(bottom),
            lead = SectionLead(
                who?.avatar, name = who?.name, on = state.showsCard, label = "Profile",
                action = { state.showsCard = !state.showsCard },
            ),
            prepare = { state.prepare(account, shown[it]) },
        )
    }
}

/** That you've muted someone, on their profile, with a way to undo it there, unless it's one of your lists that mutes them. */
@Composable
private fun MutedNote(byList: Boolean, unmute: () -> Unit) {
    val colors = Parfait.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp)).background(colors.raised).padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Mute, null, Modifier.size(17.dp), tint = colors.muted)
        Spacer(Modifier.width(8.dp))
        Text("You've muted this account", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        // Muted through one of your lists, it's undone there.
        if (!byList) {
            Text(
                "Unmute", Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = unmute).padding(horizontal = 10.dp, vertical = 8.dp),
                style = MaterialTheme.typography.titleSmall, color = colors.ink,
            )
        }
    }
}

/**
 * A profile's links, as on the web and the iOS app: each its icon and name in gold, side by side, running on to the next
 * line as they need. Tapped, each opens where it leads.
 */
@Composable
private fun ProfileLinks(links: List<ProfileLink>) {
    val colors = Parfait.colors
    val context = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (link in links) {
            Row(
                Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClickLabel = link.label) { context.openInBrowser(link.url) }.padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                val icon = link.shownIcon
                if (icon != null) AsyncImage(icon, null, Modifier.size(14.dp).clip(RoundedCornerShape(3.dp)))
                else Icon(Icons.Link, null, Modifier.size(14.dp), tint = colors.faint)
                Text(link.label, style = MaterialTheme.typography.bodyMedium, color = colors.goldInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Those you follow who follow them: a few faces, and how many, a tap from the whole list. */
@Composable
private fun KnownFollowersLine(known: ProfileDetailed.KnownFollowers, open: () -> Unit) {
    val colors = Parfait.colors
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Show followers you know", onClick = open).padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            known.followers.take(3).forEachIndexed { index, who ->
                PersonPicture(
                    who, 22,
                    Modifier.padding(start = (16 * index).dp).zIndex((3 - index).toFloat()).border(1.5.dp, colors.paper, CircleShape),
                )
            }
        }
        Text(
            buildAnnotatedString {
                append("Followed by ")
                withStyle(SpanStyle(color = colors.muted)) { append(compact(known.count)) }
                append(if (known.count == 1) " person you follow" else " people you follow")
            },
            style = MaterialTheme.typography.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Why their posts aren't shown, where they would be, plainly enough to be seen: whose block it is, as the web says it,
 * and yours through which of your lists if it's by one. Theirs said first, as nothing you do lifts it; yours is lifted by
 * Unblock, in the profile's menu.
 */
@Composable
private fun BlockNote(viewer: ProfileBasic.Viewer?) {
    val colors = Parfait.colors
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(56.dp).background(colors.raised, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Block, null, Modifier.size(24.dp), tint = colors.muted)
        }
        Text(
            when {
                viewer?.blockedBy == true -> "This account has blocked you"
                viewer?.blockingByList != null -> "You've blocked this account through the list “${viewer.blockingByList}”"
                else -> "You've blocked this account"
            },
            style = MaterialTheme.typography.titleMedium, color = colors.ink, textAlign = TextAlign.Center,
        )
    }
}

/**
 * A profile that couldn't be read: why, where it's turned off, suspended or not there (nothing of it shown, not even
 * its outline, and nothing to try again); otherwise that it couldn't, and a way to try again.
 */
@Composable
private fun ProfileUnavailable(state: ProfileState, account: AccountContext) {
    val colors = Parfait.colors
    val scope = rememberCoroutineScope()
    val unavailable = state.unavailable
    Column(
        Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Icon(
            when (unavailable) {
                null -> Icons.Offline
                Unavailable.SUSPENDED -> Icons.Block
                else -> Icons.Person
            },
            null, Modifier.size(36.dp), tint = colors.faint,
        )
        Text(
            unavailable?.title ?: "Couldn't load this profile", style = MaterialTheme.typography.titleMedium,
            color = colors.ink, textAlign = TextAlign.Center,
        )
        if (unavailable == null) {
            state.failure?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.muted, textAlign = TextAlign.Center) }
            OnceBackOnline { scope.launch { state.load(account) } }
            TextButton({ scope.launch { state.load(account) } }) { Text("Try again") }
        }
    }
}

/**
 * Who a profile is, as the web lays it out on a phone: the banner fading into the page, their picture and name starting
 * within the fade; then how many follow them, what's to know about them, and what they say of themselves.
 */
@Composable
private fun ProfileHeader(
    profile: ProfileDetailed?, actions: PostActions, interactions: Interactions, top: Dp = 0.dp, preview: ProfileBasic? = null,
    /** A line under it, at the top of a page; none in a card. */
    line: Boolean = true,
    edited: (ProfileEdits) -> Unit = {},
) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    if (profile == null) {
        // A banner's shape, as most have, fading into the page as theirs does, the picture over it where it will be: else
        // the picture drops as the profile comes, as on the web. Fainter than the rest, being so large. Over it, who they
        // are as they were tapped, at once, while the rest comes; else the picture's place, and that it's on its way.
        Column(Modifier.fillMaxWidth()) {
            Box(Modifier.bannerShape().background(colors.raised.copy(alpha = 0.5f))) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(72.dp).background(Brush.verticalGradient(listOf(colors.paper.copy(alpha = 0f), colors.paper))))
            }
            Column(Modifier.pullUp(40.dp).padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (preview == null) {
                    Box(Modifier.size(88.dp).border(3.dp, colors.paper, CircleShape).clip(CircleShape).background(colors.raised), contentAlignment = Alignment.Center) {
                        Waiting(size = 40.dp)
                    }
                } else {
                    PersonPicture(preview, 88, Modifier.border(3.dp, colors.paper, CircleShape))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        preview.givenName?.let { Text(it, style = type.headlineSmall, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        Text("@${preview.handle}", style = type.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        return
    }
    val who = profile.basic
    val stands = interactions.changed(who.did)
    val moderation = remember(profile, stands, actions.account.moderation) { ProfileModeration.of(interactions.asSeen(who), actions.account.moderation) }
    val banner = profile.banner?.takeIf { !moderation.hidesPictures }
    // Their banner and picture, tapped, opened whole, grown out of their places as a post's pictures are.
    val stage = LocalStage.current
    // Each at its own shape, as Bluesky keeps them (a banner three wide to one high, a picture square), to grow true.
    fun view(picture: String, shape: Embed.AspectRatio) {
        stage?.opened = Stage.Opened.Pictures(listOf(Embed.Image(picture, picture, "", shape)), 0)
    }
    Column(Modifier.fillMaxWidth()) {
        if (banner != null) {
            Box(Modifier.bannerShape().background(colors.raised).clickable(onClickLabel = "View banner") { view(banner, Embed.AspectRatio(3.0, 1.0)) }) {
                AsyncImage(banner, "Banner", Modifier.matchParentSize().picturePlace(stage, banner), contentScale = ContentScale.Crop)
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(72.dp).background(Brush.verticalGradient(listOf(colors.paper.copy(alpha = 0f), colors.paper))))
            }
        }
        Column(
            Modifier.then(if (banner != null) Modifier.pullUp(40.dp) else Modifier.padding(top = top + 16.dp)).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                val picture = who.avatar?.takeIf { !moderation.hidesPictures }
                Avatar(
                    who.avatar, 88, moderation.hidesPictures,
                    Modifier.border(3.dp, colors.paper, CircleShape).then(
                        if (picture == null) Modifier
                        else Modifier.clip(CircleShape).semantics { contentDescription = "Avatar" }.clickable(onClickLabel = "View avatar") { view(picture, Embed.AspectRatio(1.0, 1.0)) }.picturePlace(stage, picture),
                    ),
                    live = who.liveNow() != null, name = who.name,
                )
                Spacer(Modifier.weight(1f))
                // Its buttons, round or pills, each as tall as the next and evenly apart, their foot level with the
                // picture's, as the web and the iOS app line them up: no room kept round some and not others.
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides HEADER_BUTTON) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val account = actions.account
                        val own = who.did == account.did
                        // How they stand with you as changed here: a block either way, yours or theirs, or by a list.
                        val stands = interactions.viewer(who)
                        val blocking = stands.blocking != null
                        val blocked = blocking || stands.blockingByList != null || stands.blockedBy
                        // Sharing them, and, for someone else's, muting or blocking them: first, as on the web and the iOS
                        // app, so Follow, or Edit profile, ends the row in the same place on every profile.
                        ProfileMore(profile, actions, interactions)
                        // A conversation with them, where they take messages from you: never across a block, made here or not.
                        // Where their settings alone would say not, Bluesky's asked: they may have written to you before.
                        val takes = interactions.asSeen(who).takesMessages(account.did)
                        val writable by produceState(false, who.did, blocked, takes) {
                            value = !blocked && !takes && !own && quietly { account.chat?.canChat(who.did) } == true
                        }
                        if (account.chat != null && !blocked && (takes || writable)) {
                            Box(
                                Modifier.size(HEADER_BUTTON).clip(CircleShape).border(1.dp, colors.line, CircleShape)
                                    .clickable(onClickLabel = "Message") { openChatWith(actions, who) },
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Chats, "Message", Modifier.size(18.dp), tint = colors.ink) }
                        }
                        // A labeler's: subscribing to it, beside following it.
                        if (profile.isLabeler && !own && !blocked) SubscribeButton(who.did, actions)
                        when {
                            account.isGuest -> Unit
                            // Your own: changed from here, in Follow's place and shape.
                            own -> {
                                var editing by remember { mutableStateOf(false) }
                                OutlinedButton(
                                    { editing = true }, modifier = Modifier.heightIn(min = HEADER_BUTTON), border = BorderStroke(1.dp, colors.line),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.ink), contentPadding = PaddingValues(horizontal = 18.dp),
                                    shapes = ButtonDefaults.shapes(),
                                ) { Text("Edit profile", style = MaterialTheme.typography.titleSmall) }
                                if (editing) EditProfile(profile, actions) { saved -> editing = false; saved?.let(edited) }
                            }
                            // Blocked by you: unblocking, in Follow's place and shape, as the iOS app has it.
                            blocking -> OutlinedButton(
                                { actions.model.act { interactions.toggleBlock(who, account, actions.say) } }, modifier = Modifier.heightIn(min = HEADER_BUTTON),
                                border = BorderStroke(1.dp, colors.line),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.ink), contentPadding = PaddingValues(horizontal = 18.dp),
                                shapes = ButtonDefaults.shapes(),
                            ) { Text("Unblock", style = MaterialTheme.typography.titleSmall) }
                            // Across a block of theirs, or a list's: nothing to follow.
                            blocked -> Unit
                            else -> FollowPill(profile, actions, interactions)
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                // With no name of their own, the handle is who they are.
                val named = who.givenName != null
                if (named) {
                    // On one line: a long name a size or two smaller, and only past that cut short.
                    BasicText(
                        who.name, style = type.headlineSmall.copy(color = colors.ink), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 26.sp, stepSize = 1.sp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "@${who.handle}", Modifier.weight(1f, fill = false),
                        style = if (named) type.bodyMedium else type.titleLarge,
                        color = if (named) colors.faint else colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (profile.pronouns.isNotEmpty()) Text(profile.pronouns, style = type.bodyMedium, color = colors.muted, maxLines = 1)
                }
            }
            // Streaming now: the way to watch, right under who they are.
            who.liveNow()?.takeIf { who.viewer?.blocking == null && who.viewer?.blockedBy != true }?.let { LiveCard(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Counted(profile.followersCount, if (profile.followersCount == 1) "follower" else "followers") {
                    actions.model.push(Route.People(who.did, PeopleKind.FOLLOWERS), PeopleKind.FOLLOWERS.title)
                }
                Counted(profile.followsCount, "following") { actions.model.push(Route.People(who.did, PeopleKind.FOLLOWING), PeopleKind.FOLLOWING.title) }
            }
            if (moderation.notices.isNotEmpty() || moderation.badges.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (moderation.notices.isNotEmpty()) {
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            for (notice in moderation.notices) {
                                Text(
                                    notice, Modifier.background(colors.raised, CircleShape).padding(horizontal = 9.dp, vertical = 4.dp),
                                    style = type.titleSmall, color = colors.goldInk, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    // Labels on them, as chips: each labeler's picture and its labels, together, wrapping to new lines.
                    if (moderation.badges.isNotEmpty()) Badges(moderation.badges, actions, top = 0, onPost = false)
                }
            }
            if (profile.description.isNotEmpty()) {
                RichTextView(profile.description, RichText.detect(profile.description), actions)
            }
            // Their links, after their bio, as on the web and the iOS app: not across a block.
            val blocked = who.viewer?.blocking != null || who.viewer?.blockedBy == true
            if (profile.links.isNotEmpty() && !blocked) ProfileLinks(profile.links)
            // That you've muted them, with a way to undo it right there, so a mute is never forgotten, as the iOS app has it.
            if (who.did != actions.account.did && interactions.viewer(who).muted) MutedNote(interactions.viewer(who).mutedByList != null) {
                actions.model.act { interactions.toggleMute(who, actions.account, actions.say) }
            }
            // Who of those you follow follows them, a tap from the whole list: not on your own.
            val known = profile.knownFollowers
            if (known != null && who.did != actions.account.did) KnownFollowersLine(known) {
                actions.model.push(Route.People(who.did, PeopleKind.KNOWN), PeopleKind.KNOWN.title)
            }
        }
        if (line) Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
    }
}

/** A count, then its word: the number a step darker. Tapped, the people counted. */
@Composable
private fun Counted(count: Int, word: String, open: () -> Unit) {
    val colors = Parfait.colors
    Text(
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClickLabel = "Show $word", onClick = open).padding(vertical = 2.dp),
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = colors.muted)) { append(compact(count)) }
            append(" ")
            append(word)
        },
        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = colors.faint,
    )
}

/** A banner's room: its shape across the page, but a strip of it on a phone on its side, else it's all there'd be of them. */
@Composable
private fun Modifier.bannerShape(): Modifier {
    val short = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < 480.dp
    return fillMaxWidth().then(if (short) Modifier.height(112.dp) else Modifier.aspectRatio(2.3f))
}

/** Laid out `by` higher than it stands, into what's above it: a profile's picture into its banner's fade. */
private fun Modifier.pullUp(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val up = by.roundToPx()
    layout(placeable.width, (placeable.height - up).coerceAtLeast(0)) { placeable.place(0, -up) }
}
