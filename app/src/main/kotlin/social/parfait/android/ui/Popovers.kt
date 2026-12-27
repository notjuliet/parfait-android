package social.parfait.android.ui

import android.os.Build
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Menus that float in the app's own window. One of Android's has a window to itself, which takes the keyboard from what's
 * being typed in: opened over the composer, it'd drop to the foot of the screen, and come back up after. In here, the
 * keyboard stays, and can be typed on in the menu too.
 */
@Stable
internal class Popovers {
    var open by mutableStateOf<Popover?>(null)
}

@Stable
internal class Popover(val close: () -> Unit, val content: @Composable () -> Unit) {
    /** What it's opened by, on the screen. */
    var anchor by mutableStateOf(Rect.Zero)
}

/** Where a menu opened while something's being typed floats: none where there's nowhere for one, in a sheet say. */
internal val LocalPopovers = compositionLocalOf<Popovers?> { null }

/**
 * A menu as [Menu] is, dropped from what it's put in, the keyboard left up under it (see [Popovers]). Not on a phone on its
 * side, whose keyboard leaves no room for one: there it goes, as it does for any of Android's.
 */
@Composable
internal fun MenuOverKeyboard(open: Boolean, close: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val short = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height < 480.dp.roundToPx() }
    val popovers = LocalPopovers.current?.takeIf { !short } ?: return Menu(open, close, modifier, content = content)
    val closing by rememberUpdatedState(close)
    val shape by rememberUpdatedState(modifier)
    val inside by rememberUpdatedState(content)
    val popover = remember {
        Popover({ closing() }) {
            Column(shape.width(IntrinsicSize.Max).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) { inside() }
        }
    }
    Spacer(Modifier.onGloballyPositioned { it.parentLayoutCoordinates?.let { by -> popover.anchor = by.boundsInRoot() } })
    DisposableEffect(open) {
        if (open) popovers.open = popover
        onDispose { if (popovers.open === popover) popovers.open = null }
    }
}

/** The menu that's open among [Popovers], over everything: beside what opened it, clear of the keyboard and the screen's sides. */
@Composable
internal fun PopoverLayer(popovers: Popovers) {
    val open = popovers.open
    // The last one, still drawn as it goes.
    val last = remember { arrayOfNulls<Popover>(1) }
    if (open != null) last[0] = open
    val seen = remember { MutableTransitionState(false) }.apply { targetState = open != null }
    val shown = last[0] ?: return
    if (!seen.currentState && !seen.targetState) return
    if (open != null) {
        BackFirst(open.close)
        // A tap anywhere else puts it away, and does nothing else.
        Box(
            Modifier.fillMaxSize().pointerInput(open) { detectTapGestures { open.close() } }.semantics {
                contentDescription = "Close menu"
                onClick { open.close(); true }
            },
        )
    }
    val here by rememberTransition(seen, "popover").animateFloat({ if (targetState) tween(160) else tween(110) }, "here") { if (it) 1f else 0f }
    val foot = WindowInsets.ime.union(WindowInsets.navigationBars)
    val head = WindowInsets.statusBars
    // Where it grows from: the middle of what opened it, on the side it's on. Known once it's laid out, used as it's drawn.
    val origin = remember { arrayOf(TransformOrigin.Center) }
    Box(
        Modifier.layout { measurable, constraints ->
            val margin = 4.dp.roundToPx()
            val anchor = shown.anchor
            val top = head.getTop(this) + margin
            val bottom = constraints.maxHeight - foot.getBottom(this) - margin
            val roomUnder = bottom - anchor.bottom.roundToInt()
            val roomOver = anchor.top.roundToInt() - top
            // Too little on either side, on a small phone: all there is, over what opened it.
            val room = maxOf(roomUnder, roomOver).let { if (it < 200.dp.roundToPx()) bottom - top else it }
            val menu = measurable.measure(
                constraints.copy(minWidth = 0, minHeight = 0, maxWidth = (constraints.maxWidth - margin * 2).coerceAtLeast(0), maxHeight = room.coerceAtLeast(0)),
            )
            val above = menu.height > roomUnder
            // From its start where there's room, else ending where it ends.
            val start = anchor.left.roundToInt()
            val beside = if (start + menu.width + margin <= constraints.maxWidth) start else anchor.right.roundToInt() - menu.width
            val x = beside.coerceIn(margin, maxOf(margin, constraints.maxWidth - margin - menu.width))
            val y = (if (above) anchor.top.roundToInt() - menu.height else anchor.bottom.roundToInt()).coerceIn(top, maxOf(top, bottom - menu.height))
            origin[0] = TransformOrigin(((anchor.center.x - x) / menu.width.coerceAtLeast(1)).coerceIn(0f, 1f), if (above) 1f else 0f)
            layout(constraints.maxWidth, constraints.maxHeight) {
                menu.placeWithLayer(x, y) {
                    alpha = here
                    scaleX = 0.9f + 0.1f * here
                    scaleY = scaleX
                    transformOrigin = origin[0]
                }
            }
        },
    ) {
        Box(Modifier.untouched(open == null).padding(4.dp).lifted(RoundedCornerShape(18.dp)).semantics { paneTitle = "Menu" }) { key(shown) { shown.content() } }
    }
}

/** Back does this before it puts the keyboard away, where Android lets it (from 13); before that, after. */
@Composable
private fun BackFirst(back: () -> Unit) {
    val now by rememberUpdatedState(back)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return BackHandler { now() }
    val view = LocalView.current
    DisposableEffect(view) {
        val asked = view.findOnBackInvokedDispatcher()
        val does = OnBackInvokedCallback { now() }
        asked?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, does)
        onDispose { asked?.unregisterOnBackInvokedCallback(does) }
    }
}
