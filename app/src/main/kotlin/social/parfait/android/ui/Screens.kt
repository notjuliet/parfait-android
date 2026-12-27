package social.parfait.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.roundToInt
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

/**
 * Where a page's row over the bar goes: at the start, clear of the new post button at the end (`clear`); mirrored for a
 * left hand, at the end, clear of it at the start. As the iOS app's.
 */
@Composable
fun BoxScope.overBar(bottom: Int, clear: Boolean = true, /** How far it stays from the new post button. */ gap: Dp = 16.dp): Modifier {
    val left = LocalLeftHanded.current
    // With the bar aside, there's no new post's button over its end to keep clear of.
    val keepClear = clear && !LocalBarAside.current
    // Still while the page under it leans with a swipe across it; gone while the tabs or the accounts are up.
    return Modifier.align(if (left) Alignment.BottomEnd else Alignment.BottomStart).padding(
        start = if (left && keepClear) 68.dp + gap else 16.dp, end = if (!left && keepClear) 68.dp + gap else 16.dp, bottom = overBarFoot(bottom).dp,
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
    val haptics = LocalHapticFeedback.current
    val selectedNow by rememberUpdatedState(selected)
    val chooseNow by rememberUpdatedState(choose)
    val lit = sliding ?: selected
    val style = MaterialTheme.typography.titleMedium
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val titles = sections.map { it.first }
    val turn = remember(titles, style, density, lead != null) {
        SectionTurn(titles.map { measurer.measure(it, style, maxLines = 1).size.width.toFloat() }, lead != null, selected, density)
    }
    LaunchedEffect(turn, lit) { turn.to(lit) }
    // The one chosen kept in sight where they don't all fit: chosen, or come back to, the row slides as far as it shows
    // whole, as the iOS app's does, by where it'll be once its name's out, along with it.
    LaunchedEffect(turn, selected, scroll.viewportSize) {
        val room = scroll.viewportSize - 2 * turn.inset
        // Its picture alone, on a page with no sections to it: nothing to bring into sight.
        if (room <= 0 || selected !in titles.indices) return@LaunchedEffect
        val (start, end) = turn.restingPlace(selected)
        val to = when {
            start < scroll.value -> start
            end > scroll.value + room -> end - room
            else -> scroll.value.toFloat()
        }.coerceIn(0f, maxOf(0f, turn.restingWidth(selected) - room))
        if (to.roundToInt() != scroll.value) scroll.animateScrollTo(to.roundToInt(), SectionTurn.motion)
    }
    // Put away while reading on down, back on the way up (see [RowAway]): sliding off where it stands, and back.
    val away = LocalRowAway.current
    AnimatedVisibility(
        away?.away != true, modifier,
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
        exit = fadeOut(tween(150)) + slideOutVertically(tween(200)) { it / 2 },
    ) {
        Layout(
            content = {
                lead?.let { lead ->
                    Box(
                        Modifier.fillMaxSize().clip(CircleShape)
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
                    SectionChip(title, sign, index == lit, index in news, { turn.open(index) }) { choose(index) }
                }
            },
            Modifier.lifted(CircleShape)
                .then(
                    if (scroll.maxValue > 0 || titles.isEmpty()) Modifier
                    else Modifier.pointerInput(turn) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                sliding?.let { if (it != selectedNow) chooseNow(it) }
                                sliding = null
                            },
                            onDragCancel = { sliding = null },
                        ) { change, _ ->
                            change.consume()
                            val over = turn.at(change.position.x - turn.inset)
                            if (over != sliding) {
                                sliding = over
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                        }
                    },
                )
                .fadesAtEnds(scroll)
                // Scrolled only where they don't fit: else it'd take the slide for itself.
                .horizontalScroll(scroll, enabled = scroll.maxValue > 0).padding(4.dp).selectableGroup()
                // Where you are, going from one to the next under them.
                .drawBehind {
                    val (start, width) = turn.highlight()
                    drawRoundRect(colors.ink, Offset(start, 0f), Size(width, size.height), CornerRadius(size.height / 2), alpha = 0.07f)
                },
        ) { chips, _ ->
            val height = 42.dp.roundToPx()
            // Laid out by where each starts and ends, whole pixels only at the last: added up, what's rounded never shakes.
            val places = chips.indices.map { turn.place(it) }
            val placed = chips.mapIndexed { index, chip ->
                chip.measure(Constraints.fixed(places[index].second.roundToInt() - places[index].first.roundToInt(), height))
            }
            layout(places.lastOrNull()?.second?.roundToInt() ?: 0, height) {
                placed.forEachIndexed { index, chip -> chip.place(places[index].first.roundToInt(), 0) }
            }
        }
    }
}

/**
 * How a page's sections stand in their row: each a sign's width, the one chosen wider by its name. Going from one to the
 * next is one movement for all of it: as one's name closes the other's opens by as much, so the row goes straight from as wide
 * as it was to as wide as it'll be, and each sign from where it was to where it'll be, nothing giving way and coming back.
 */
@Stable
private class SectionTurn(private val names: List<Float>, private val lead: Boolean, chosen: Int, density: Density) {
    private val chip = with(density) { 46.dp.toPx() }
    private val beside = with(density) { 7.dp.toPx() }

    /** The row's room round them. */
    val inset = with(density) { 4.dp.roundToPx() }

    /** How open each was as this turn began, all of them together one; and how far it's gone. */
    private var from by mutableStateOf(names.indices.map { if (it == chosen) 1f else 0f })
    private var chosen by mutableIntStateOf(chosen)
    private val gone = Animatable(1f)

    /** To another section, from however they stand. */
    suspend fun to(next: Int) {
        if (next == chosen) return
        val now = names.indices.map(::open)
        gone.snapTo(0f)
        from = now
        chosen = next
        gone.animateTo(1f, motion)
    }

    /** How open a section is: its name out beside its sign, at one. */
    fun open(index: Int): Float = from[index] + ((if (index == chosen) 1f else 0f) - from[index]) * gone.value

    /** Where each of the row's places starts and ends, the picture leading it among them. */
    fun place(at: Int, open: (Int) -> Float = ::open): Pair<Float, Float> {
        var start = 0f
        for (before in 0 until at) start += width(before, open)
        return start to start + width(at, open)
    }

    private fun width(at: Int, open: (Int) -> Float): Float {
        val index = if (lead) at - 1 else at
        return if (index < 0) chip else chip + (beside + names[index]) * open(index)
    }

    private fun placeOf(index: Int) = if (lead) index + 1 else index

    /** The light under the one chosen: from its last place to its next, as wide as each. */
    fun highlight(): Pair<Float, Float> {
        var start = 0f
        var width = 0f
        for (index in names.indices) {
            val open = open(index)
            if (open == 0f) continue
            start += place(placeOf(index)).first * open
            width += (chip + beside + names[index]) * open
        }
        return start to width
    }

    /** Where a section is once it's the one chosen, and how wide the row is then. */
    fun restingPlace(index: Int) = place(placeOf(index)) { if (it == index) 1f else 0f }
    fun restingWidth(index: Int) = place(placeOf(names.lastIndex)) { if (it == index) 1f else 0f }.second

    /** The section there, or past either end, the one at that end. */
    fun at(x: Float): Int = names.indices.firstOrNull { x < place(placeOf(it)).second } ?: names.lastIndex

    companion object {
        val motion = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 550f)
    }
}

/** One section in its row: its sign where it always is, and its name out beside it as far as it's `open`. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SectionChip(title: String, sign: ImageVector, chosen: Boolean, news: Boolean, open: () -> Float, choose: () -> Unit) {
    val colors = Parfait.colors
    // Held, its name over it; tapped, chosen. Not both: a hold isn't a tap as it lifts.
    val tip = rememberTooltipState()
    val scope = rememberCoroutineScope()
    TooltipBox(
        TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(title) } },
        state = tip,
        enableUserInput = false,
    ) {
        Box(
            Modifier.fillMaxSize().clip(CircleShape)
                .combinedClickable(
                    role = Role.Tab,
                    onLongClick = if (chosen) null else ({ scope.launch { tip.show() } }),
                    onLongClickLabel = "Show its name",
                    onClick = choose,
                )
                .semantics {
                    this.selected = chosen
                    contentDescription = title
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.padding(start = 13.dp)) {
                Icon(sign, null, Modifier.size(20.dp), tint = colors.ink)
                // The gold coming on over it.
                Icon(sign, null, Modifier.size(20.dp).graphicsLayer { alpha = open() }, tint = colors.goldInk)
                // Not chosen, the dot on its sign's corner.
                if (!chosen && news) NewsDot(Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-2).dp), 9.dp, colors.paper)
            }
            // Its own width whatever room there is yet, coming clear as there's enough.
            Text(
                title,
                Modifier.padding(start = 40.dp).wrapContentWidth(Alignment.Start, unbounded = true)
                    .graphicsLayer { alpha = ((open() - 0.45f) / 0.55f).coerceIn(0f, 1f) }.clearAndSetSemantics {},
                maxLines = 1, softWrap = false, style = MaterialTheme.typography.titleMedium, color = colors.goldInk,
            )
        }
    }
}

/** Slides something in the row, so wide from there, to the middle of what's in sight, or as near it as the row goes. */
suspend fun ScrollState.keepInMiddle(start: Float, width: Float) =
    scrollTo((start + width / 2 - viewportSize / 2f).roundToInt().coerceIn(0, maxValue))

/**
 * Faded at an end with more past it, as the web and the iOS app have a row that slides: it reads as more that way, rather
 * than as something cut off.
 */
fun Modifier.fadesAtEnds(scroll: ScrollState, reach: Dp = 28.dp): Modifier =
    graphicsLayer { compositingStrategy = if (scroll.maxValue > 0) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
        .drawWithContent {
            drawContent()
            val fade = reach.toPx()
            // In step with how much there is past it, so it comes and goes as the row slides.
            val before = min(scroll.value.toFloat(), fade)
            val after = min((scroll.maxValue - scroll.value).toFloat(), fade)
            if (before > 0f) drawRect(
                Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), 0f, before), size = Size(before, size.height), blendMode = BlendMode.DstIn,
            )
            if (after > 0f) drawRect(
                Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - after, size.width),
                Offset(size.width - after, 0f), Size(after, size.height), blendMode = BlendMode.DstIn,
            )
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
