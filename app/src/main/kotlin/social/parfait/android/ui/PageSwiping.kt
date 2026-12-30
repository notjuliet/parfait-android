package social.parfait.android.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** A page's sections, as its row of them tells a swipe across the page: how many, which is shown, and choosing another. */
class SectionSwipe(val count: Int, val selected: Int, val movesPage: Boolean, val choose: (Int) -> Unit) {
    fun canStep(step: Int) = selected + step in 0 until count
}

/**
 * A sideways swipe across a pane's page, as the iOS app has it: through the page's sections, if it's begun towards one;
 * else, on a tab's first page, to the tab beside. The page leans after the finger as it goes; let go far enough, or
 * flicked, the next comes in from the side the finger was taking it to and settles where it belongs. A page whose sections
 * sit under something of its own (a thread's, under its post) stays still, and only what shows the section leans.
 */
@Stable
class PageSwipe {
    /** Each page's sections, by its id, as its row of them is shown. */
    val sections = HashMap<String, SectionSwipe>()

    /** How far the page, or what shows its section, leans just now. */
    val lean = Animatable(0f)

    /** Whether it's the whole page that leans, or only what shows its section. */
    var whole by mutableStateOf(true)

    /** Whether the next is sliding in just now: only then is it faint, coming up as it settles. */
    var arriving by mutableStateOf(false)
}

/** The pane's swipe across its page, for the page's sections to be told to, and what's over the bar to keep still. */
val LocalPageSwipe = staticCompositionLocalOf<PageSwipe?> { null }

/** The page being drawn, by its id, for its sections to be known by. */
val LocalPageId = staticCompositionLocalOf<String?> { null }

/** Whether the page something's on is going, another taking its place. */
val LocalPageLeaving = compositionLocalOf { false }

/** How much of the finger's way the page follows: most of it, held back a little, as the iOS app's. */
private const val FOLLOW = 0.6f

/** How far the page leans at most, and the next comes in from: far enough that it reads as the page going. */
private val REACH = 120.dp

/** A page's row of sections telling the swipe across the page about them, as long as it's shown. */
@Composable
fun TellsSwipe(count: Int, selected: Int, movesPage: Boolean, choose: (Int) -> Unit) {
    val swipe = LocalPageSwipe.current ?: return
    val page = LocalPageId.current ?: return
    val now = SectionSwipe(count, selected, movesPage, choose)
    SideEffect { swipe.sections[page] = now }
    DisposableEffect(swipe, page) { onDispose { swipe.sections.remove(page) } }
}

/** What shows a page's section, where the page itself stays still: leaning with a swipe between sections. */
@Composable
fun Modifier.leansWithSection(): Modifier {
    val swipe = LocalPageSwipe.current ?: return this
    val reach = with(LocalDensity.current) { REACH.toPx() }
    return graphicsLayer {
        if (!swipe.whole) {
            translationX = swipe.lean.value
            alpha = if (swipe.arriving) 1f - min(abs(swipe.lean.value) / reach, 1f) * 0.4f else 1f
        }
    }
}

/** A list's item that shows a page's section, where the page itself stays still: leaning as one, its parts in a column. */
@Composable
fun Leaning(content: @Composable () -> Unit) {
    Column(Modifier.leansWithSection()) { content() }
}

/** What stands over the bar, kept still while the page under it leans. */
@Composable
fun Modifier.stillOverPage(): Modifier {
    val swipe = LocalPageSwipe.current ?: return this
    return graphicsLayer { if (swipe.whole) translationX = -swipe.lean.value }
}

/**
 * Follows a sideways swipe across the page: `sections`, the page's own, if any; `canTab`, whether it's on a tab's first
 * page, alone in its pane; `hasTab` and `stepTab`, the tab beside that way, and going to it.
 */
suspend fun PointerInputScope.swipesAcross(
    swipe: PageSwipe,
    scope: CoroutineScope,
    sections: () -> SectionSwipe?,
    canTab: () -> Boolean,
    hasTab: (Int) -> Boolean,
    stepTab: (Int) -> Unit,
) {
    val reach = REACH.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val tracker = VelocityTracker()
        tracker.addPointerInputChange(down)
        // Which way, and through what: decided as the finger first goes sideways, and only if there's somewhere to go.
        var step = 0
        var found: SectionSwipe? = null
        var tabs = false
        var moved = 0f
        val started = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
            if (step == 0) {
                step = if (over < 0) 1 else -1
                found = sections()?.takeIf { it.canStep(step) }
                tabs = found == null && canTab()
            }
            // With nowhere to go too: it does nothing then, but it's still no tap on what's under the finger.
            moved = over
            change.consume()
        } ?: return@awaitEachGesture
        val through = found
        if (through == null && !tabs) return@awaitEachGesture
        val open = through != null || hasTab(step)
        swipe.whole = through?.movesPage ?: true
        scope.launch { swipe.lean.stop() }
        val ended = horizontalDrag(started.id) { change ->
            moved += change.positionChange().x
            tracker.addPointerInputChange(change)
            change.consume()
            // Only the way it began: back past where it started, it's at rest. With no tab that way, it gives a little.
            val held = if (step > 0) min(moved, 0f) else max(moved, 0f)
            val leaned = (if (open) held * FOLLOW else held / 4).coerceIn(-reach, reach)
            scope.launch { swipe.lean.snapTo(leaned) }
        }
        val predicted = moved + tracker.calculateVelocity().x * 0.25f
        val toward = -step.toFloat()
        val far = ended && open && if (through != null) {
            moved * toward > 60.dp.toPx() || predicted * toward > 160.dp.toPx()
        } else {
            moved * toward > size.width * 0.3f || predicted * toward > size.width * 0.6f
        }
        scope.launch {
            if (far) {
                // The next in at once, from the side the finger was taking the page to, then settling where it belongs.
                if (through != null) through.choose(through.selected + step) else stepTab(step)
                swipe.arriving = true
                try {
                    swipe.lean.snapTo(step * reach)
                    swipe.lean.animateTo(0f, tween(280, easing = FastOutSlowInEasing))
                } finally {
                    // Caught by another swipe as it settles, or settled: no longer coming in.
                    swipe.arriving = false
                }
            } else {
                swipe.lean.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium))
            }
        }
    }
}
