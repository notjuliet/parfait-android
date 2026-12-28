package social.parfait.android.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import social.parfait.android.AccountContext
import social.parfait.android.AppModel

/** What an account's picture in the row of them is given to be moved along it. */
internal class StripPlace(
    /** For the whole of it, outermost: where it is. */
    val at: Modifier,
    /** For what's in it, under anything it does when tapped, so the press that moved it isn't a tap: held, it's taken along. */
    val holds: Modifier,
)

/**
 * Accounts by their pictures, each `size`, `step` from one to the next: more than fit slid along, faded at an end with more
 * past it, from the one in front. Held, then slid along the row, one goes to another place in it, the others making way: the
 * order's kept between launches. The guest, not one of them, stays last.
 */
@Composable
internal fun AccountsStrip(
    model: AppModel, accounts: List<AccountContext>, front: AccountContext, size: DpSize, step: Dp, modifier: Modifier = Modifier,
    picture: @Composable (AccountContext, StripPlace) -> Unit,
) {
    val strip = rememberScrollState()
    // Each set at its place in the row, going there when it changes.
    val apart = with(LocalDensity.current) { step.toPx() }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val ids = accounts.filter { !it.isGuest }.map { it.did }
    // As they are now, for a hold begun before the last move.
    val idsNow by rememberUpdatedState(ids)
    var lifted by remember { mutableStateOf<String?>(null) }
    var from by remember { mutableIntStateOf(0) }
    var slid by remember { mutableFloatStateOf(0f) }
    fun target() = (from + (slid / apart).roundToInt()).coerceIn(0, idsNow.lastIndex)
    fun placeOf(did: String): Int {
        val at = ids.indexOf(did)
        if (at < 0) return ids.size
        if (lifted == null) return at
        val target = target()
        return when {
            did == lifted -> target
            at in from + 1..target -> at - 1
            at in target until from -> at + 1
            else -> at
        }
    }
    fun moved(did: String, to: Int): List<String> = idsNow.toMutableList().apply { remove(did); add(to, did) }
    val shown = accounts.indexOfFirst { it.did == front.did }
    LaunchedEffect(front.did, strip.viewportSize) {
        if (shown >= 0 && strip.viewportSize > 0) strip.keepInMiddle(shown * apart, apart)
    }
    Box(modifier.fadesAtEnds(strip).horizontalScroll(strip).size(step * (accounts.size - 1) + size.width, size.height)) {
        for (each in accounts) key(each.did) {
            val place = placeOf(each.did)
            val held = lifted == each.did
            val x = remember { Animatable(place * apart) }
            LaunchedEffect(place, held) { if (!held) x.animateTo(place * apart, spring(stiffness = Spring.StiffnessMediumLow)) }
            val lift by animateFloatAsState(if (held) 1f else 0f, spring(stiffness = Spring.StiffnessMedium), label = "lift")
            val moves = ids.size > 1 && !each.isGuest
            picture(
                each,
                StripPlace(
                    at = Modifier
                        .offset { IntOffset((if (held) from * apart + slid else x.value).roundToInt(), 0) }
                        .zIndex(if (held) 1f else 0f)
                        .graphicsLayer {
                            scaleX = 1f + 0.1f * lift
                            scaleY = 1f + 0.1f * lift
                        }
                        .semantics {
                            if (!moves) return@semantics
                            val at = ids.indexOf(each.did)
                            customActions = listOfNotNull(
                                CustomAccessibilityAction("Move left") { model.reorderAccounts(moved(each.did, at - 1)); true }.takeIf { at > 0 },
                                CustomAccessibilityAction("Move right") { model.reorderAccounts(moved(each.did, at + 1)); true }.takeIf { at < ids.lastIndex },
                            )
                        },
                    holds = if (!moves) Modifier else Modifier.pointerInput(each.did) {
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
                                val now = target()
                                if (now != was) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                was = now
                            }
                            // Let go: the press that began it isn't a tap. Into its new place, from where it was left.
                            currentEvent.changes.forEach { it.consume() }
                            val to = target()
                            val left = from * apart + slid
                            scope.launch {
                                x.snapTo(left)
                                if (to != from) model.reorderAccounts(moved(each.did, to))
                                lifted = null
                                slid = 0f
                            }
                        }
                    },
                ),
            )
        }
    }
}
