package social.parfait.android.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import social.parfait.android.AccountContext
import social.parfait.android.AppModel
import social.parfait.kit.Bluesky
import social.parfait.kit.Page
import social.parfait.kit.Route
import social.parfait.kit.Tab
import social.parfait.kit.setPinned

/**
 * All the tabs, as the iOS app's panel has them, floating over the page above the bar rather than in a sheet: the tabs,
 * then the accounts they belong to (the one in front ringed in gold, a dot where another has something new), adding one,
 * and Settings. The bar's own place, under it, becomes search and what's saved, in reach where the bar was. It grows out
 * of the bar and goes back into it: put away by a tap beside it, a swipe down, or Android's back, which shrinks it toward
 * the bar as it's drawn. Signing out is Settings', asked about first.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BoxScope.TabsPanel(
    open: Boolean, model: AppModel, account: AccountContext, roomy: Boolean, close: () -> Unit, say: (String) -> Unit,
    signIn: () -> Unit, search: () -> Unit,
) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    val context = LocalContext.current
    val leftHanded = LocalLeftHanded.current
    val density = LocalDensity.current
    // How far it's been drawn down by a finger, or back by Android's back gesture (0 to 1): it follows, then goes or
    // comes back.
    var dragged by remember { mutableFloatStateOf(0f) }
    var backed by remember { mutableFloatStateOf(0f) }
    // Set straight when it opens; left as it was while it goes, so it goes from where the finger or back left it.
    LaunchedEffect(open) {
        if (open) {
            dragged = 0f
            backed = 0f
        }
    }
    val closing by rememberUpdatedState(close)
    val scope = rememberCoroutineScope()
    // Let go: put away if drawn a fair way or flicked down, else eased back up.
    val settle: (Float) -> Unit = remember(density) {
        { velocity ->
            if (dragged > with(density) { 96.dp.toPx() } || velocity > 1800f) closing()
            else scope.launch { animate(dragged, 0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { value, _ -> dragged = value } }
        }
    }
    // Its feeds held and slid into another order, as on the web and the iOS app: saved to the account's Bluesky
    // preferences, so its app agrees. Two or more, and the account's own: a guest's aren't saved anywhere.
    val list = rememberLazyListState()
    val haptics = LocalHapticFeedback.current
    var moving by remember { mutableStateOf<PinnedMove?>(null) }
    val all = model.tabs.ordered(account.did)
    val pinned = all.filter { it.pinned }
    val canMove = pinned.size > 1 && account.pds != null
    val shown = moving?.let { move ->
        move.order.mapNotNull { id -> pinned.firstOrNull { it.id == id } } + pinned.filter { it.id !in move.order } + all.filter { !it.pinned }
    } ?: all
    val moves = object : PinnedMoves {
        override fun lift(tab: Tab) {
            val at = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == tab.id } ?: return
            moving = PinnedMove(tab.id, pinned.map { it.id }, at.offset)
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }

        override fun slide(by: Float) {
            if (moving?.slide(by, list.layoutInfo) == true) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }

        override fun drop() {
            val move = moving ?: return
            if (move.order != pinned.map { it.id }) model.reorderPinned(move.order, account, say)
            // Settled into its new place, from wherever it was let go.
            scope.launch {
                val from = move.moved
                animate(0f, 1f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { done, _ ->
                    val place = (list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == move.id }?.offset ?: move.from) - move.from
                    move.moved = from + (place - from) * done
                }
                if (moving === move) moving = null
            }
        }

        override fun step(tab: Tab, by: Int) {
            val ids = pinned.map { it.id }.toMutableList()
            val at = ids.indexOf(tab.id)
            if (at < 0 || at + by !in ids.indices) return
            ids.add(at + by, ids.removeAt(at))
            model.reorderPinned(ids, account, say)
        }

        override fun canStep(tab: Tab, by: Int): Boolean = pinned.indexOfFirst { it.id == tab.id }.let { it >= 0 && it + by in pinned.indices }
    }
    // A drag over the tabs goes to the list first; what it can't scroll (down, at its top) draws the panel down, and
    // back up before the list scrolls again: as Android's own sheets do.
    val following = remember(settle) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y >= 0 || dragged <= 0f) return Offset.Zero
                val used = maxOf(available.y, -dragged)
                dragged += used
                return Offset(0f, used)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                dragged += available.y
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dragged <= 0f) return Velocity.Zero
                settle(available.y)
                return available
            }
        }
    }
    PredictiveBackHandler(open) { progress ->
        try {
            progress.collect { backed = it.progress }
            close()
        } catch (cancelled: CancellationException) {
            backed = 0f
            throw cancelled
        }
    }
    // Behind it, the page dimmed: a tap there puts it away.
    AnimatedVisibility(open, enter = fadeIn(tween(200)), exit = fadeOut(tween(160))) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = PAGE_DIM))
                .pointerInput(Unit) { detectTapGestures { close() } }
                .semantics { contentDescription = "Close tabs" },
        )
    }
    BoxWithConstraints(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
        val tall = maxHeight
        AnimatedVisibility(
            open, Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(tween(180)) + scaleIn(tween(240), initialScale = 0.9f, transformOrigin = TransformOrigin(0.5f, 1f)),
            exit = fadeOut(tween(150)) + scaleOut(tween(180), targetScale = 0.9f, transformOrigin = TransformOrigin(0.5f, 1f)),
        ) {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                    .graphicsLayer {
                        // Shrunk toward the bar as Android's back is drawn; down with a finger.
                        val shrink = 1f - 0.08f * backed
                        scaleX = shrink
                        scaleY = shrink
                        transformOrigin = TransformOrigin(0.5f, 1f)
                        translationY = dragged
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // The panel: no taller than most of the screen, its tabs scrolling past that.
                Column(
                    Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(max = tall * 0.72f)
                        .shadow(18.dp, RoundedCornerShape(28.dp), ambientColor = Color.Black.copy(alpha = 0.2f), spotColor = Color.Black.copy(alpha = 0.25f))
                        .clip(RoundedCornerShape(28.dp)).background(colors.lifted).border(1.dp, colors.line.copy(alpha = 0.7f), RoundedCornerShape(28.dp))
                        .nestedScroll(following)
                        .draggable(
                            rememberDraggableState { delta -> dragged = (dragged + delta).coerceAtLeast(0f) },
                            Orientation.Vertical,
                            onDragStopped = { velocity -> settle(velocity) },
                        ),
                ) {
                    LazyColumn(Modifier.weight(1f, fill = false), state = list, contentPadding = PaddingValues(top = 8.dp)) {
                        items(shown, key = { it.id }) { tab ->
                            val lifted = moving?.id == tab.id
                            TabRow(
                                tab, model, roomy, close, say,
                                // The one held follows the finger, over the rest; they slide out of its way.
                                modifier = if (lifted) Modifier.zIndex(1f).graphicsLayer { translationY = moving?.shift(list.layoutInfo) ?: 0f }
                                else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                                lifted = lifted,
                                move = if (canMove && tab.pinned) moves else null,
                            )
                        }
                        // Bluesky's links opened here: Android asks the person, in its settings, as they aren't this
                        // app's to claim. Said here to a guest; to an account, in Settings.
                        if (account.isGuest && !context.opensBlueskyLinks()) {
                            item("links") {
                                Row(
                                    Modifier.fillMaxWidth().clickable(onClickLabel = "Open Android's settings") { context.openLinkSettings() }
                                        .padding(horizontal = 20.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Link, null, Modifier.size(20.dp), tint = colors.faint)
                                    Spacer(Modifier.width(14.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("Open Bluesky links here", style = type.bodyLarge, color = colors.ink)
                                        Text("In Android's settings, tap Add link and tick bsky.app", style = type.bodyMedium, color = colors.faint)
                                    }
                                }
                            }
                        }
                    }
                    // In their own place, as the iOS app has them, as chats and notifications are: never pushed onto the tab
                    // in front, and found where they were left.
                    AccountsRow(model, account, signIn) {
                        close()
                        model.openPlace(Tab.Place.SETTINGS, Page(Route.Settings, "Settings"), account.did)
                    }
                }
                // Where the bar is, under the panel: search, and what's saved, at the bar's own height and place.
                Row(
                    Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    val saved: @Composable () -> Unit = {
                        if (!account.isGuest) {
                            Box(
                                Modifier.size(52.dp).lifted(CircleShape, press = true).clickable(onClickLabel = "Saved") {
                                    close()
                                    model.openPlace(Tab.Place.SAVED, Page(Route.Saved, "Saved"), account.did)
                                },
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.SectionBookmarks, "Saved", Modifier.size(20.dp), tint = colors.ink) }
                        }
                    }
                    if (leftHanded) saved()
                    Row(
                        Modifier.weight(1f).height(52.dp).lifted(CircleShape, press = true).clickable(onClickLabel = "Search", onClick = search)
                            .padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Search, null, Modifier.size(20.dp), tint = colors.ink)
                        Spacer(Modifier.width(10.dp))
                        Text("Search", style = type.bodyLarge, color = colors.muted)
                    }
                    if (!leftHanded) saved()
                }
            }
        }
    }
}


/** What the panel does with a pinned feed's tab held and slid: lifted, moved by a finger, let go; or a step up or down. */
private interface PinnedMoves {
    fun lift(tab: Tab)
    fun slide(by: Float)
    fun drop()
    fun step(tab: Tab, by: Int)
    fun canStep(tab: Tab, by: Int): Boolean
}

/**
 * A pinned feed held and being slid into another place among the panel's tabs: the order as it's being made, and how far
 * the finger has taken it from where it was picked up (`from`, its place in the list then). Drawn where the finger has
 * it: that, less where the list now lays it out, the others having moved out of its way.
 */
private class PinnedMove(val id: String, ids: List<String>, val from: Int) {
    var order by mutableStateOf(ids)
    var moved by mutableFloatStateOf(0f)

    fun shift(layout: LazyListLayoutInfo): Float = from + moved - (layout.visibleItemsInfo.firstOrNull { it.key == id }?.offset ?: from)

    /** Taken a little further: its middle over the feed next to it, half over it, the two change places. Whether they did. */
    fun slide(by: Float, layout: LazyListLayoutInfo): Boolean {
        moved += by
        val self = layout.visibleItemsInfo.firstOrNull { it.key == id } ?: return false
        val at = order.indexOf(id)
        // Laid out as the order now has it, or waited for, a frame at most: else they'd change places back.
        if (self.index != at) return false
        val middle = from + moved + self.size / 2f
        val next = layout.visibleItemsInfo.firstOrNull { it.key != id && it.key in order && middle >= it.offset && middle < it.offset + it.size }
            ?: return false
        order = order.toMutableList().apply { removeAt(at); add(order.indexOf(next.key), id) }
        return true
    }
}

/**
 * A tab in the panel: its picture and the page it's on, the tab's name under it where that's another; its way to close.
 * A pinned feed's, given `move`, is held and slid to put the feeds in another order; held and let go where it was, it
 * does what holding the others does.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabRow(
    tab: Tab, model: AppModel, roomy: Boolean, close: () -> Unit, say: (String) -> Unit, modifier: Modifier = Modifier, lifted: Boolean = false,
    move: PinnedMoves? = null,
) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    val active = tab.id == model.tabs.active
    val two = roomy && model.tabs.sideBySide
    // Shown beside the one in front: lit less than it.
    val beside = two && tab.id == model.tabs.beside
    var holding by remember { mutableStateOf(false) }
    // A pinned feed's, unpinned from here, as the iOS app lets it be: kept among the account's saved feeds, as unpinning
    // does elsewhere.
    val owner = model.context(tab.account)
    val savedAs = when (val route = tab.root.route) {
        Route.Following -> "timeline" to "following"
        is Route.Feed -> "feed" to route.uri
        is Route.FeedList -> "list" to route.uri
        else -> null
    }?.takeIf { tab.pinned && !owner.isGuest }
    val scope = rememberCoroutineScope()
    fun unpin() {
        val (kind, uri) = savedAs ?: return
        scope.launch {
            runCatching { (owner.pds ?: owner.client).setPinned(kind, uri, false) }
                .onSuccess { model.refresh(owner); say("Unpinned") }
                .onFailure { say("Couldn't unpin it") }
        }
    }
    // Two side by side only when asked for, by holding the one to have beside; either of the two, held, to have it alone
    // again. Where there's room for two. A pinned feed's held, to unpin it.
    val sideways = roomy && !(active && !two)
    val holds = sideways || savedAs != null
    val moves by rememberUpdatedState(move)
    val holdsNow by rememberUpdatedState(holds)
    val shape = RoundedCornerShape(20.dp)
    val lift by animateFloatAsState(if (lifted) 1f else 0f, spring(stiffness = Spring.StiffnessMedium), label = "lift")
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .graphicsLayer {
                scaleX = 1f + 0.03f * lift
                scaleY = 1f + 0.03f * lift
                shadowElevation = 12.dp.toPx() * lift
                this.shape = shape
            }
            .background(colors.lifted, shape)
            .clip(shape)
            .background(if (active) colors.ink.copy(alpha = 0.07f) else if (beside) colors.ink.copy(alpha = 0.04f) else Color.Transparent)
            .then(
                if (move == null) Modifier
                else Modifier.semantics {
                    customActions = listOfNotNull(
                        CustomAccessibilityAction("Move up") { moves?.step(tab, -1); true }.takeIf { move.canStep(tab, -1) },
                        CustomAccessibilityAction("Move down") { moves?.step(tab, 1); true }.takeIf { move.canStep(tab, 1) },
                        CustomAccessibilityAction(if (two && (active || beside)) "Show alone" else "Open beside") { holding = true; true }.takeIf { sideways },
                        CustomAccessibilityAction("Unpin") { unpin(); true }.takeIf { savedAs != null },
                    )
                },
            )
            .combinedClickable(
                onClick = {
                    // The one in front already: back to its first page, and there, to its top (then refreshed).
                    when {
                        !active -> model.changeTabs { activate(tab.id) }
                        tab.path.isNotEmpty() -> model.changeTabs { setPath(emptyList(), tab.id) }
                        else -> model.scrollToTop(tab.id)
                    }
                    close()
                },
                // A pinned feed's hold is its own (below): it moves it, or let go where it was, is this.
                onLongClickLabel = if (!holds || move != null) null else if (two && (active || beside)) "Show alone" else "Open beside",
                onLongClick = if (!holds || move != null) null else ({ holding = true }),
            )
            .then(
                if (move == null) Modifier
                else Modifier.pointerInput(tab.id) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                        moves?.lift(tab)
                        var travelled = 0f
                        drag(held.id) { change ->
                            val by = change.positionChange().y
                            travelled += abs(by)
                            moves?.slide(by)
                            change.consume()
                        }
                        // Let go: the press that began it isn't a tap.
                        currentEvent.changes.forEach { it.consume() }
                        moves?.drop()
                        if (travelled < viewConfiguration.touchSlop && holdsNow) holding = true
                    }
                },
            )
            .padding(start = 12.dp, end = 4.dp)
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // For a left hand, the way to close it at the left, in reach.
        if (!tab.pinned && model.leftHanded) {
            IconButton({ model.changeTabs { close(tab.id) } }) { Icon(Icons.Close, "Close tab", Modifier.size(20.dp), tint = colors.faint) }
        }
        Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) { PageSign(tab.current) }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(tab.current.title, style = type.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (tab.path.isNotEmpty()) Text(tab.root.title, style = type.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!tab.pinned && !model.leftHanded) {
            IconButton({ model.changeTabs { close(tab.id) } }) { Icon(Icons.Close, "Close tab", Modifier.size(20.dp), tint = colors.faint) }
        }
        DropdownMenu(holding, { holding = false }, shape = RoundedCornerShape(18.dp), containerColor = colors.lifted) {
            if (!sideways) Unit
            else if (two && (active || beside)) {
                DropdownMenuItem(
                    { MenuText("Show alone") }, leadingIcon = { Icon(Icons.ShowAlone, null, Modifier.size(20.dp), tint = Parfait.colors.muted) },
                    onClick = {
                        holding = false
                        model.changeTabs { showAlone(tab.id) }
                        close()
                    },
                )
            } else if (!active) {
                DropdownMenuItem(
                    { MenuText("Open beside") }, leadingIcon = { Icon(Icons.SideBySide, null, Modifier.size(20.dp), tint = Parfait.colors.muted) },
                    onClick = {
                        holding = false
                        model.changeTabs { openBeside(tab.id) }
                        close()
                    },
                )
            }
            if (savedAs != null) MenuRow(Icons.Pin, "Unpin") { holding = false; unpin() }
        }
    }
}

/** The panel's foot: the accounts (the one in front ringed in gold, a dot where another has something new), adding one, and Settings. */
@Composable
private fun AccountsRow(model: AppModel, account: AccountContext, signIn: () -> Unit, settings: () -> Unit) {
    val colors = Parfait.colors
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Held, then slid along the row into another order, as the iOS app has it: the others making way, kept between
            // launches. Each set at its place in the row, going there when it changes.
            val step = with(LocalDensity.current) { 56.dp.toPx() }
            val haptics = LocalHapticFeedback.current
            val scope = rememberCoroutineScope()
            val ids = model.accounts.map { it.did }
            // As they are now, for a hold begun before the last move.
            val idsNow by rememberUpdatedState(ids)
            var lifted by remember { mutableStateOf<String?>(null) }
            var from by remember { mutableIntStateOf(0) }
            var slid by remember { mutableFloatStateOf(0f) }
            val target = if (lifted == null) from else (from + (slid / step).roundToInt()).coerceIn(0, ids.lastIndex)
            fun placeOf(did: String): Int {
                val at = ids.indexOf(did)
                return when {
                    lifted == null -> at
                    did == lifted -> target
                    from < target && at in from + 1..target -> at - 1
                    target < from && at in target until from -> at + 1
                    else -> at
                }
            }
            fun moved(did: String, to: Int): List<String> = idsNow.toMutableList().apply { remove(did); add(to, did) }
            Box(Modifier.width((ids.size * 56 - 8).coerceAtLeast(0).dp).height(48.dp)) {
                for (each in model.accounts) key(each.did) {
                    val front = each.did == account.did
                    val news = !front && each.unread + each.chatUnread > 0
                    val place = placeOf(each.did)
                    val held = lifted == each.did
                    val x = remember { Animatable(place * step) }
                    LaunchedEffect(place, held) { if (!held) x.animateTo(place * step, spring(stiffness = Spring.StiffnessMediumLow)) }
                    val lift by animateFloatAsState(if (held) 1f else 0f, spring(stiffness = Spring.StiffnessMedium), label = "lift")
                    Box(
                        Modifier
                            .offset { IntOffset((if (held) from * step + slid else x.value).roundToInt(), 0) }
                            .zIndex(if (held) 1f else 0f)
                            .graphicsLayer {
                                scaleX = 1f + 0.1f * lift
                                scaleY = 1f + 0.1f * lift
                            }
                            // Lit as it's pressed in a circle round it, unclipped, so the dot on its ring's corner isn't cut off.
                            .size(48.dp)
                            .clickable(
                                interactionSource = null, indication = ripple(bounded = false, radius = 24.dp),
                                onClickLabel = if (front) null else "Switch to ${each.name}",
                            ) { model.switchAccount(each.did) }
                            .then(
                                if (ids.size < 2) Modifier
                                else Modifier.pointerInput(each.did) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val hold = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                                        from = idsNow.indexOf(each.did)
                                        slid = 0f
                                        lifted = each.did
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        var was = from
                                        drag(hold.id) { change ->
                                            slid += change.positionChange().x
                                            change.consume()
                                            val now = (from + (slid / step).roundToInt()).coerceIn(0, idsNow.lastIndex)
                                            if (now != was) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                            was = now
                                        }
                                        // Let go: the press that began it isn't a tap. Into its new place, from where it was left.
                                        currentEvent.changes.forEach { it.consume() }
                                        val to = (from + (slid / step).roundToInt()).coerceIn(0, idsNow.lastIndex)
                                        val left = from * step + slid
                                        scope.launch {
                                            x.snapTo(left)
                                            if (to != from) model.reorderAccounts(moved(each.did, to))
                                            lifted = null
                                            slid = 0f
                                        }
                                    }
                                },
                            )
                            .semantics {
                                contentDescription = each.name + if (news) ", something new" else ""
                                if (ids.size > 1) {
                                    val at = ids.indexOf(each.did)
                                    customActions = listOfNotNull(
                                        CustomAccessibilityAction("Move left") { model.reorderAccounts(moved(each.did, at - 1)); true }.takeIf { at > 0 },
                                        CustomAccessibilityAction("Move right") { model.reorderAccounts(moved(each.did, at + 1)); true }.takeIf { at < ids.lastIndex },
                                    )
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Avatar(
                            each.profile?.avatar, 40, name = each.name,
                            modifier = if (front) Modifier.border(2.dp, colors.gold, CircleShape).padding(3.dp) else Modifier.padding(3.dp),
                        )
                        if (news) {
                            // On the ring's corner, as the iOS app has it, rimmed in the panel's colour.
                            Box(
                                Modifier.align(Alignment.TopEnd).offset(x = (-1).dp, y = 1.dp).size(12.dp).background(colors.lifted, CircleShape)
                                    .padding(1.5.dp).background(colors.gold, CircleShape),
                            )
                        }
                    }
                }
            }
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = if (model.accounts.isEmpty()) "Sign in" else "Add an account", onClick = signIn),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(40.dp).background(colors.ink.copy(alpha = 0.06f), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Add, null, Modifier.size(24.dp), tint = colors.muted)
                }
            }
        }
        if (!account.isGuest) {
            Row(
                Modifier.padding(start = 8.dp).height(44.dp).clip(CircleShape).background(colors.ink.copy(alpha = 0.06f))
                    .clickable(onClickLabel = "Settings", onClick = settings).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.SectionSettings, null, Modifier.size(20.dp), tint = colors.ink)
                Text("Settings", style = MaterialTheme.typography.titleSmall, color = colors.ink)
            }
        }
    }
}


/**
 * A page by its picture, or by its sign in muted where it has none, as the iOS app's tab rows show it: someone's picture
 * round, a feed's or a list's squared off.
 */
@Composable
private fun PageSign(page: Page, size: Int = 26) {
    val route = page.route
    val image = page.image
    if (image != null) {
        val person = route is Route.Thread || route is Route.Reader || route is Route.EditHistory || route is Route.Profile ||
            route is Route.People || route is Route.Conversation
        if (person) Avatar(image, size)
        else AsyncImage(image, null, Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.27f).dp)), contentScale = ContentScale.Crop)
        return
    }
    val sign = when (route) {
        Route.Following -> Icons.Home
        is Route.Feed -> if (route.uri == Bluesky.DISCOVER_FEED) Icons.Discover else Icons.Feed
        is Route.FeedList -> Icons.List
        is Route.Thread -> Icons.Comment
        is Route.Reader -> Icons.Read
        is Route.EditHistory -> Icons.History
        is Route.Profile -> Icons.Person
        Route.Drafts -> Icons.Compose
        Route.Notifications -> Icons.Bell
        is Route.Search -> Icons.Search
        is Route.People -> Icons.People
        is Route.StarterPack -> Icons.StarterPack
        Route.Saved -> Icons.Bookmark
        Route.Settings, is Route.SettingsPart -> Icons.Settings
        Route.Chats, is Route.Conversation -> Icons.Chats
    }
    Icon(sign, null, Modifier.size((size * 0.84f).dp), tint = Parfait.colors.muted)
}
