package social.parfait.android.ui

import android.os.SystemClock
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** An ask, from a tap on the tab or place already in front, for its page to go back to its top: which tab, counted so each tap is told apart. */
data class TopAsk(val tab: String = "", val count: Int = 0)

/** The ask as the page in front sees it: its count, and whether it's for this page's tab. */
data class TopAskHere(val count: Int, val mine: Boolean)

val LocalToTop = compositionLocalOf { TopAskHere(0, false) }

/** A page's scrolling, whatever's laid out in it: whether it's at its top, to within a hair, or well down; and back up. */
interface Scrolled {
    val atTop: Boolean

    /** Two screens down or more, as far as what's in sight tells how tall what's above it is. */
    val farDown: Boolean

    /** Whether it's seen to within a few items of its end. */
    fun nearEnd(within: Int): Boolean

    suspend fun toTop()
}

fun Scrolled(list: LazyListState): Scrolled = object : Scrolled {
    override val atTop get() = list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < 8
    override val farDown get() = list.layoutInfo.run {
        val seen = visibleItemsInfo
        seen.isNotEmpty() && list.firstVisibleItemIndex * seen.sumOf { it.size } / seen.size + list.firstVisibleItemScrollOffset > 2 * viewportSize.height
    }

    override fun nearEnd(within: Int) = list.layoutInfo.run { totalItemsCount > 0 && (visibleItemsInfo.lastOrNull()?.index ?: 0) >= totalItemsCount - within }

    override suspend fun toTop() = list.animateScrollToItem(0)
}

fun Scrolled(grid: LazyStaggeredGridState): Scrolled = object : Scrolled {
    override val atTop get() = grid.firstVisibleItemIndex == 0 && grid.firstVisibleItemScrollOffset < 8
    override val farDown get() = grid.layoutInfo.run {
        val seen = visibleItemsInfo
        // How tall what's in sight is, over how many are: what each adds above it.
        val tall = if (seen.isEmpty()) 0 else seen.maxOf { it.offset.y + it.size.height } - seen.minOf { it.offset.y }
        seen.isNotEmpty() && grid.firstVisibleItemIndex * tall / seen.size + grid.firstVisibleItemScrollOffset > 2 * viewportSize.height
    }

    override fun nearEnd(within: Int) = grid.layoutInfo.run { totalItemsCount > 0 && (visibleItemsInfo.lastOrNull()?.index ?: 0) >= totalItemsCount - within }

    override suspend fun toTop() = grid.animateScrollToItem(0)
}

/** Which pages are well down from their tops, by id: the bar has a way back up there (see ParfaitRoot). */
@Stable
class FarDown {
    var pages by mutableStateOf<Set<String>>(emptySet())
        private set

    fun note(page: String, far: Boolean) {
        pages = if (far) pages + page else pages - page
    }
}

val LocalFarDown = staticCompositionLocalOf { FarDown() }

/**
 * The page taken back to its top when it's asked to be, and told of when it's well down; there already, or once there,
 * `again` does what's done then.
 */
@Composable
fun TakesToTop(scrolled: Scrolled, again: (wasAtTop: Boolean) -> Unit = {}) {
    val ask = LocalToTop.current
    var seen by remember { mutableIntStateOf(ask.count) }
    LaunchedEffect(ask) {
        if (ask.count == seen) return@LaunchedEffect
        seen = ask.count
        if (!ask.mine) return@LaunchedEffect
        val atTop = scrolled.atTop
        if (!atTop) scrolled.toTop()
        again(atTop)
    }
    val far = LocalFarDown.current
    val page = LocalPageId.current ?: return
    LaunchedEffect(scrolled, page) { snapshotFlow { scrolled.farDown }.collect { far.note(page, it) } }
}

/**
 * Reads on as a list's end nears; and again, once more has come, while it still is: `has`, how much there is, or none
 * while it's being read or couldn't be, when nothing more's asked for by itself.
 */
@Composable
fun ReadsOn(scrolled: Scrolled, within: Int, has: () -> Int?, more: suspend () -> Unit) {
    val now by rememberUpdatedState(has)
    val read by rememberUpdatedState(more)
    LaunchedEffect(scrolled) {
        snapshotFlow { if (scrolled.nearEnd(within)) now() else null }.collect { count ->
            if (count == null) return@collect
            // Laid out with what's just come, the end may be far off again.
            withFrameNanos { }
            if (scrolled.nearEnd(within)) read()
        }
    }
}

/** Signing in, asked for from inside a page: the welcome atop a signed-out one. */
val LocalSignIn = staticCompositionLocalOf<() -> Unit> { {} }

/** Parfait's mark, as the favicon has it, in the colours the web draws it in for refreshing: warmer and darker in light, paler in dark. */
private object MarkColors {
    fun top(dark: Boolean) = Color(if (dark) 0xFFF6E7C3 else 0xFFDFB956)
    fun middle(dark: Boolean) = Color(if (dark) 0xFFDFB956 else 0xFFCA9D33)
    fun bottom(dark: Boolean) = Color(if (dark) 0xFFAC8622 else 0xFF996B00)
}

/** One whole wave of the mark while waiting, and the beat between one layer and the next: each rises a little after the one below. As the web's. */
private const val WAVE_MS = 900
private const val BEAT_MS = 120

/**
 * The mark built up a layer at a time from the bottom, each dropping into place as it comes, as far as `built` says (0 to
 * 1); waiting, each lifts and lands a beat after the one below, as the web's does while a page loads. As the iOS app's.
 */
@Composable
fun RefreshMark(built: Float, waiting: Boolean, size: Dp = 22.dp) {
    val dark = Parfait.colors.dark
    // The layers, bottom to top, in a 20-wide dot: where each sits, how tall it is. The outer two run past the dot's edge,
    // hidden by its round cut, so lifting never shows a sliver.
    val layers = listOf(Triple(14f, 8f, MarkColors.bottom(dark)), Triple(8f, 4f, MarkColors.middle(dark)), Triple(-2f, 8f, MarkColors.top(dark)))
    val now = if (waiting) {
        val wave = rememberInfiniteTransition("wave")
        wave.animateFloat(0f, WAVE_MS.toFloat(), infiniteRepeatable(tween(WAVE_MS, easing = LinearEasing)), "now").value
    } else {
        0f
    }

    /** How far a layer is lifted just now while waiting: a little hop up and down in the first half of the wave, then still till the next. */
    fun lift(index: Int): Float {
        if (!waiting) return 0f
        val phase = (now - index * BEAT_MS) / WAVE_MS
        val t = phase - floor(phase)
        val eased = { x: Float -> x * x * (3 - 2 * x) }
        val up = when {
            t < 0.25f -> eased(t / 0.25f)
            t < 0.55f -> 1 - eased((t - 0.25f) / 0.3f)
            else -> 0f
        }
        return -1.5f * up
    }

    Canvas(Modifier.size(size).clip(CircleShape)) {
        val scale = this.size.width / 20f
        layers.forEachIndexed { index, (y, height, color) ->
            val shown = (built * layers.size - index).coerceIn(0f, 1f)
            if (shown <= 0f) return@forEachIndexed
            val top = y * scale + (shown - 1) * 6 * scale + lift(index) * scale
            drawRect(color.copy(alpha = shown), Offset(0f, top), Size(this.size.width, height * scale))
        }
    }
}

/**
 * Pulled down from its top, the page refreshes, shown as Android's own apps show it: a shape coming down with the finger,
 * growing and turning as it comes, felt as it comes whole; let go then, it refreshes, the shape waiting at the top,
 * morphing from one to the next, a moment at least, until the page is done. Its tab or place tapped again while it's in
 * front takes it to its top, and tapped again there, refreshes it.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Refreshing(
    refreshing: Boolean,
    refresh: suspend () -> Unit,
    modifier: Modifier = Modifier.fillMaxSize(),
    scrolled: Scrolled? = null,
    /** Whether there's something new to read: asked back to its top, it's refreshed as well. */
    hasNew: () -> Boolean = { false },
    content: @Composable BoxScope.() -> Unit,
) {
    val pull = rememberPullToRefreshState()
    // Where the page's top is on the screen, so what's shown waiting clears the status bar.
    var top by remember { mutableIntStateOf(0) }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    // A refresh begun here, shown waiting as long as a wave of the mark at least, so a quick one doesn't just flicker; or one begun elsewhere.
    var mine by remember { mutableStateOf(false) }
    val waiting = mine || refreshing
    fun start() {
        if (waiting) return
        mine = true
        scope.launch {
            val began = SystemClock.uptimeMillis()
            try {
                refresh()
                delay((WAVE_MS - (SystemClock.uptimeMillis() - began)).coerceAtLeast(0))
            } finally {
                mine = false
            }
        }
    }
    // Felt as the mark comes whole, so it's known letting go will refresh.
    val whole by remember { derivedStateOf { pull.distanceFraction >= 1f } }
    LaunchedEffect(whole) { if (whole && !waiting) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) }
    // Its place tapped again: to the top, and at the top, refreshed.
    if (scrolled != null) TakesToTop(scrolled) { wasAtTop ->
        if (!wasAtTop) {
            if (hasNew()) start()
        } else if (!waiting) {
            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            start()
        }
    }
    PullToRefreshBox(
        isRefreshing = waiting,
        onRefresh = ::start,
        modifier = modifier.onPlaced { top = it.positionInWindow().y.roundToInt() }.semantics {
            // Asked for by name, as a pull would: TalkBack's own way to refresh.
            customActions = listOf(CustomAccessibilityAction("Refresh") { start(); true })
        },
        state = pull,
        indicator = {
            val fraction = pull.distanceFraction
            if (waiting || fraction > 0f) {
                // Out from under the top of the page, with the finger; waiting, a little way down: below the status bar,
                // where the page runs under it.
                val down = if (waiting) 52.dp else 80.dp * fraction.coerceAtMost(1.5f)
                val status = WindowInsets.statusBars
                Box(
                    Modifier.align(Alignment.TopCenter)
                        .offset { IntOffset(0, (down - 44.dp).roundToPx() + (status.getTop(this) - top).coerceAtLeast(0)) }
                        .size(40.dp).lifted(CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    // Android's own: a shape that grows and turns with the pull, then morphs from one to the next while it waits.
                    if (waiting) LoadingIndicator(Modifier.size(30.dp), color = Parfait.colors.gold)
                    else LoadingIndicator({ fraction.coerceIn(0f, 1f) }, Modifier.size(30.dp), color = Parfait.colors.gold)
                }
            }
        },
        content = content,
    )
}

/**
 * Over the posts someone signed out first lands on: what parfait is, and the way in. Quiet enough to read past, and
 * scrolled away with the posts, so looking around comes first. As the iOS app's.
 */
@Composable
fun WelcomeCard(outside: (String) -> Unit) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    val signIn = LocalSignIn.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp).clip(RoundedCornerShape(22.dp)).background(colors.raised).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RefreshMark(built = 1f, waiting = false, size = 36.dp)
            Column {
                Text("Welcome to parfait", style = type.titleMedium, color = colors.ink)
                Text("Bluesky, with tabs and alts", style = type.bodyMedium, color = colors.muted)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(
                Modifier.heightIn(min = 38.dp).clip(CircleShape).background(colors.ink).clickable(onClickLabel = "Sign in", onClick = signIn).padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Sign in", style = type.bodyMedium, fontWeight = FontWeight.Medium, color = colors.paper) }
            // Where a Bluesky account is made: parfait reads and writes with one, but doesn't make it.
            Text(
                "New to Bluesky?",
                Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Make an account on Bluesky's site") { outside("https://bsky.app") }.padding(4.dp),
                style = type.bodyMedium, fontWeight = FontWeight.Medium, color = colors.goldInk,
            )
        }
    }
}
