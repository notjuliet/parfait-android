package social.parfait.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * How far down a page's own content starts: below the status bar, which the page runs under as it scrolls, the screen's
 * whole height its own.
 */
val LocalPageTop = compositionLocalOf { 0.dp }

/** A page's list's room at its ends: clear of the status bar at the top (and `top` more), of the bar and new post's at the foot. */
@Composable
fun pagePadding(bottom: Int, top: Dp = 0.dp, end: Int = 72): PaddingValues =
    PaddingValues(top = LocalPageTop.current + top, bottom = (bottom + end).dp)

/**
 * Whether the page is dimmed under a card risen over it (see [RisingCard]), told to the tab it's in: the scrim under the
 * status bar fades meanwhile, so the dim reaches the top unbroken.
 */
val LocalPageDimmed = compositionLocalOf<MutableState<Boolean>?> { null }

/**
 * A page's row over the bar put away while reading on down, and back on the way up, as the iOS app's: told by the page's
 * scrolling, a finger's or its fling's, once it's gone a little way the same way. Back at the top, or anything chosen in
 * the row, it's there again.
 */
@Stable
class RowAway(private val turn: Float) {
    var away by mutableStateOf(false)
        private set

    /** How far the page has gone the same way since it last turned: up the page less than none. */
    private var run = 0f

    fun back() {
        away = false
        run = 0f
    }

    val connection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            // Pulled on past the top: there again.
            if (available.y > 0f && consumed.y == 0f) {
                back()
                return Offset.Zero
            }
            val moved = consumed.y
            if (moved == 0f) return Offset.Zero
            if ((moved > 0f) != (run > 0f)) run = 0f
            run += moved
            if (run < -turn) away = true else if (run > turn) away = false
            return Offset.Zero
        }
    }
}

val LocalRowAway = compositionLocalOf<RowAway?> { null }

/** Whether something's being written in the bar's place under the page: its row over the bar steps aside meanwhile. */
val LocalBarOpen = compositionLocalOf { false }

/** Whether the app's laid out for a left hand: the round buttons and the new post's at the left, each page's row at the right. */
val LocalLeftHanded = staticCompositionLocalOf { false }

/**
 * How far over the foot of the screen what stands over the bar stands, the bar's place being `bottom` tall: the room the
 * bar keeps over its pill (for the page's end to clear it) left out, and as far over the pill as the iOS app's row is. Never
 * under the foot: for a frame as the phone's turned upright, the bar's back and its place isn't known yet.
 */
@Composable
fun overBarFoot(bottom: Int): Int = if (LocalBarAside.current) bottom + ROW_GAP else (bottom - BAR_ROOM + ROW_GAP).coerceAtLeast(1)

/**
 * Whether the bar's down the screen's side (see SideBar in Root), on a wide window: the page runs to the foot with nothing
 * under it, what stood over the bar stands over the foot, with no new post's button there to keep clear of.
 */
val LocalBarAside = compositionLocalOf { false }

/** The room the bar keeps over its pill within its place at the foot, and the gap between a page's row and the pill. */
const val BAR_ROOM = 18
const val ROW_GAP = 11

/** How tall what stands over the bar is: a page's row, and the round button beside it. */
const val OVER_BAR = 52

/**
 * Where a page's row over the bar goes: at the start, clear of the new post button at the end (`clear`); mirrored for a
 * left hand, at the end, clear of it at the start. As the iOS app's.
 */
@Composable
fun BoxScope.overBar(bottom: Int, clear: Boolean = true): Modifier {
    val left = LocalLeftHanded.current
    // With the bar aside, there's no new post's button over its end to keep clear of.
    val keepClear = clear && !LocalBarAside.current
    // Still while the page under it leans with a swipe across it; gone while the tabs or the accounts are up.
    return Modifier.align(if (left) Alignment.BottomEnd else Alignment.BottomStart).padding(
        start = if (left && keepClear) 84.dp else 16.dp, end = if (!left && keepClear) 84.dp else 16.dp, bottom = overBarFoot(bottom).dp,
    ).stillOverPage().givesWayToBar()
}

/**
 * How dark the page goes under what rises over it (the tabs, a card about the page, a search being typed), as the iOS
 * app has it: only a touch, in light and dark alike, so the page still reads as there, just set back.
 */
const val PAGE_DIM = 0.16f

/** Under the accounts, which are the bar itself: lighter still, as the iOS app's. */
const val ACCOUNTS_DIM = 0.08f

/**
 * Whether what's over the bar gives way just now: the tabs or the accounts risen out of the bar, which stand where it is,
 * so it's not left showing round their edges, as the iOS app's card covers it.
 */
val LocalOverBarAway = compositionLocalOf { false }

/** What's over the bar, fading and sinking a little out of the way while the tabs or the accounts are up. */
@Composable
fun Modifier.givesWayToBar(): Modifier {
    val away = LocalOverBarAway.current
    val shown by animateFloatAsState(
        if (away) 0f else 1f, if (away) tween(140) else tween(200, delayMillis = 80), label = "over bar",
    )
    return graphicsLayer {
        alpha = shown
        translationY = (1f - shown) * 12.dp.toPx()
    }
}

/** Where a round button over the bar's end goes: the right end, or for a left hand, the left. */
@Composable
fun BoxScope.overBarEnd(bottom: Int): Modifier {
    val left = LocalLeftHanded.current
    return Modifier.align(if (left) Alignment.BottomStart else Alignment.BottomEnd)
        // A little taller than the row beside it: level with it, its middle with the row's.
        .padding(start = if (left) 16.dp else 0.dp, end = if (left) 0.dp else 16.dp, bottom = (overBarFoot(bottom) - 1).dp)
        .stillOverPage().givesWayToBar()
}

/**
 * A choice between a page's sections, over the bar at the foot of the screen, as the iOS app has it: each a sign, the one
 * chosen with its name beside it, in gold, so it says where you are and the rest stay small enough to fit; those with
 * something new in them (`news`), a gold dot on their sign. Each sign's name is said to TalkBack, and shown held.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sections(
    sections: List<Pair<String, ImageVector>>, selected: Int, choose: (Int) -> Unit, modifier: Modifier = Modifier, news: Set<Int> = emptySet(),
    /** Before the sections, a picture that shows something over them rather than being one: on a profile, who they are. */
    lead: SectionLead? = null,
    /** Whether the whole page leans with a swipe between them, or only what's marked to (`leansWithSection`). */
    movesPage: Boolean = true,
    /** A section made ready to be shown, by its place: started reading if it hasn't been. */
    prepare: (suspend (Int) -> Unit)? = null,
) {
    if (LocalBarOpen.current) return
    // Stepped through by a swipe across the page too, as the iOS app has it, as long as they're shown.
    TellsSwipe(sections.size, selected, movesPage, choose)
    // Those either side of the one shown made ready, as the iOS app has them, so one swiped to isn't still loading:
    // read for as long as the row's shown, not stopped by the section changing.
    if (prepare != null) {
        val readying = rememberCoroutineScope()
        val latest by rememberUpdatedState(prepare)
        LaunchedEffect(selected, sections.size) {
            for (near in listOf(selected + 1, selected - 1)) if (near in sections.indices) readying.launch { latest(near) }
        }
    }
    val colors = Parfait.colors
    val scroll = rememberScrollState()
    // A finger sliding along the row, as in a tab bar: the section it's over lit as it goes, past either end the one at
    // that end; let go, that one's chosen. The page stays as it is till then. Where they don't all fit, a slide
    // scrolls them instead.
    var sliding by remember { mutableStateOf<Int?>(null) }
    var row by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val places = remember { mutableMapOf<Int, LayoutCoordinates>() }
    val haptics = LocalHapticFeedback.current
    val lit = sliding ?: selected
    // The one chosen kept in sight where they don't all fit: chosen, or come back to, the row slides as far as it shows
    // whole, as the iOS app's does. Again as the chosen one widens with its name.
    val inset = with(LocalDensity.current) { 4.dp.toPx() }
    LaunchedEffect(selected, scroll.maxValue) {
        if (scroll.maxValue == 0) return@LaunchedEffect
        val frame = row?.takeIf { it.isAttached } ?: return@LaunchedEffect
        val chip = places[selected]?.takeIf { it.isAttached } ?: return@LaunchedEffect
        val start = frame.localPositionOf(chip, Offset.Zero).x
        val end = start + chip.size.width
        val by = when {
            start < inset -> start - inset
            end > frame.size.width - inset -> end - (frame.size.width - inset)
            else -> 0f
        }
        if (by != 0f) scroll.animateScrollBy(by)
    }
    // Put away while reading on down, back on the way up (see [RowAway]): sliding off where it stands, and back.
    val away = LocalRowAway.current
    AnimatedVisibility(
        away?.away != true, modifier,
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
        exit = fadeOut(tween(150)) + slideOutVertically(tween(200)) { it / 2 },
    ) {
        Row(
            Modifier.lifted(CircleShape)
                .onGloballyPositioned { row = it }
                .then(
                    if (scroll.maxValue > 0) Modifier
                    else Modifier.pointerInput(sections.size) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                sliding?.let { if (it != selected) choose(it) }
                                sliding = null
                            },
                            onDragCancel = { sliding = null },
                        ) { change, _ ->
                            val from = row ?: return@detectHorizontalDragGestures
                            change.consume()
                            val x = change.position.x
                            val spans = sections.indices.mapNotNull { at ->
                                places[at]?.takeIf { it.isAttached }?.let { at to from.localPositionOf(it, Offset.Zero).x.let { start -> start..(start + it.size.width) } }
                            }
                            val over = when {
                                spans.isEmpty() -> return@detectHorizontalDragGestures
                                x < spans.first().second.start -> spans.first().first
                                x >= spans.last().second.endInclusive -> spans.last().first
                                else -> spans.firstOrNull { x in it.second }?.first ?: return@detectHorizontalDragGestures
                            }
                            if (over != sliding) {
                                sliding = over
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                        }
                    }
                )
                // Scrolled only where they don't fit: else it'd take the slide for itself.
                .horizontalScroll(scroll, enabled = scroll.maxValue > 0).padding(4.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            lead?.let { lead ->
                Box(
                    Modifier.height(42.dp).width(46.dp).clip(CircleShape)
                        .background(if (lead.on) colors.ink.copy(alpha = 0.07f) else Color.Transparent)
                        .clickable(onClickLabel = lead.label, role = Role.Button, onClick = lead.action)
                        .semantics {
                            this.selected = lead.on
                            contentDescription = lead.label
                        },
                    contentAlignment = Alignment.Center,
                ) { LeadPicture(lead) }
            }
            sections.forEachIndexed { index, (title, sign) ->
                val chosen = index == lit
                // Chosen and left gliding, as the iOS app's do: its name growing in beside its sign as the gold comes on.
                val on by animateFloatAsState(if (chosen) 1f else 0f, spring(stiffness = Spring.StiffnessMediumLow), label = "chosen")
                // Held, its name over it; tapped, chosen. Not both: a hold isn't a tap as it lifts.
                val tip = rememberTooltipState()
                val scope = rememberCoroutineScope()
                TooltipBox(
                    TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                    tooltip = { PlainTooltip { Text(title) } },
                    state = tip,
                    enableUserInput = false,
                ) {
                    Row(
                        Modifier.onGloballyPositioned { places[index] = it }.height(42.dp).widthIn(min = 46.dp).clip(CircleShape)
                            .background(colors.ink.copy(alpha = 0.07f * on))
                            .combinedClickable(
                                role = Role.Tab,
                                onLongClick = if (chosen) null else ({ scope.launch { tip.show() } }),
                                onLongClickLabel = "Show its name",
                            ) { choose(index) }
                            .semantics {
                                this.selected = chosen
                                contentDescription = title
                            }
                            .padding(horizontal = (13 * on).dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box {
                            Icon(sign, null, Modifier.size(20.dp), tint = lerp(colors.ink, colors.goldInk, on))
                            // Not chosen, the dot on its sign's corner.
                            if (!chosen && index in news) {
                                NewsDot(Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-2).dp), 9.dp, colors.paper)
                            }
                        }
                        AnimatedVisibility(
                            chosen,
                            enter = expandHorizontally(spring(stiffness = Spring.StiffnessMediumLow), expandFrom = Alignment.Start) + fadeIn(tween(160, delayMillis = 60)),
                            exit = shrinkHorizontally(spring(stiffness = Spring.StiffnessMediumLow), shrinkTowards = Alignment.Start) + fadeOut(tween(100)),
                        ) {
                            Text(
                                title, Modifier.padding(start = 7.dp).clearAndSetSemantics {}, maxLines = 1,
                                style = MaterialTheme.typography.titleMedium, color = colors.goldInk,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Something new: a gold dot on the corner of what it's in, rimmed in the colour of what that's on. */
@Composable
fun NewsDot(modifier: Modifier, size: Dp = 11.dp, rim: Color = Parfait.colors.lifted) {
    Box(
        modifier.size(size).background(rim, CircleShape).padding(1.5.dp).background(Parfait.colors.gold, CircleShape)
            .semantics { contentDescription = "New" },
    )
}

/** A picture leading a page's row of sections, showing what the page is about over them when tapped (see [RisingCard]). */
class SectionLead(
    val picture: String?,
    /** A thing's picture, squared off, rather than someone's, round. */
    val square: Boolean = false,
    /** What stands for it with no picture of its own. */
    val sign: ImageVector? = null,
    /** Whose it is, for their initial with no picture of their own. */
    val name: String? = null,
    /** Whether what it shows is showing. */
    val on: Boolean,
    val label: String,
    val action: () -> Unit,
)

/** The lead's picture: someone round, a feed, list or pack squared off, or its sign. */
@Composable
private fun LeadPicture(lead: SectionLead) {
    val colors = Parfait.colors
    val corner = RoundedCornerShape(7.dp)
    when {
        !lead.square -> Avatar(lead.picture, 26, name = lead.name)
        lead.picture == null -> Box(Modifier.size(26.dp).background(colors.raised, corner), contentAlignment = Alignment.Center) {
            lead.sign?.let { Icon(it, null, Modifier.size(15.dp), tint = colors.muted) }
        }
        else -> SmallPicture(lead.picture, Modifier.size(26.dp).clip(corner))
    }
}

/**
 * What a page is about, in a card risen over it from the row at its foot, as the iOS app has it: a profile's who they
 * are, a feed's, list's or pack's what it is. The page dimmed under it, the row left over the dim, its picture putting the
 * card away again, as a tap on the dim or back does. Grown out of the row's start and back into it. No taller than most
 * of the page, a strip of it left above, dimmed, to tell it's a card over it; past that, what's in it scrolls.
 */
@Composable
fun BoxScope.RisingCard(up: Boolean, bottom: Int, close: () -> Unit, content: @Composable () -> Unit) {
    val colors = Parfait.colors
    val left = LocalLeftHanded.current
    val top = LocalPageTop.current
    val closing by rememberUpdatedState(close)
    BackHandler(up) { closing() }
    val dimmed = LocalPageDimmed.current
    val row = LocalRowAway.current
    LaunchedEffect(up) {
        dimmed?.value = up
        // Its row there under it, to put it away by.
        if (up) row?.back()
    }
    DisposableEffect(dimmed) { onDispose { dimmed?.value = false } }
    AnimatedVisibility(up, enter = fadeIn(tween(200)), exit = fadeOut(tween(160))) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = PAGE_DIM))
                .pointerInput(Unit) { detectTapGestures { closing() } }
                .semantics {
                    contentDescription = "Close"
                    onClick { closing(); true }
                },
        )
    }
    BoxWithConstraints(Modifier.matchParentSize()) {
        // Over the row: as far above the bar as the row stands, its height, and a gap.
        val above = (overBarFoot(bottom) + 50 + 10).dp
        val grows = TransformOrigin(if (left) 0.6f else 0.1f, 1f)
        AnimatedVisibility(
            up, Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(tween(180)) + scaleIn(tween(240), initialScale = 0.85f, transformOrigin = grows),
            exit = fadeOut(tween(150)) + scaleOut(tween(180), targetScale = 0.85f, transformOrigin = grows),
        ) {
            val shape = RoundedCornerShape(30.dp)
            Box(
                Modifier.padding(start = 10.dp, end = 10.dp, bottom = above).widthIn(max = 560.dp).fillMaxWidth()
                    .heightIn(max = minOf(maxHeight * 0.75f, maxHeight - above - top - 8.dp).coerceAtLeast(160.dp))
                    .shadow(18.dp, shape, ambientColor = Color.Black.copy(alpha = 0.2f), spotColor = Color.Black.copy(alpha = 0.25f))
                    .clip(shape).background(colors.paper).border(1.dp, colors.rim, shape)
                    .verticalScroll(rememberScrollState()),
            ) { content() }
        }
    }
}
