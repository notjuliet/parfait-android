package social.parfait.android.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Something said for a moment, and what can be done about it, if anything; `otherwise`, once it's gone without that. */
internal class Notice(val words: String, val action: Pair<String, () -> Unit>? = null, val otherwise: (() -> Unit)? = null)

/** What's said over the pages: one thing at a time, the next in its place. */
@Stable
internal class Notices {
    var now by mutableStateOf<Notice?>(null)
        private set

    fun say(notice: Notice) {
        letGo()
        now = notice
    }

    /** Does what one offers, if it's still there to. */
    fun act(notice: Notice) {
        if (now !== notice) return
        now = null
        notice.action?.second?.invoke()
    }

    /** Puts one away, what it offers not taken. */
    fun letGo(notice: Notice? = now) {
        if (notice == null || now !== notice) return
        now = null
        notice.otherwise?.invoke()
    }
}

internal val LocalNotices = staticCompositionLocalOf { Notices() }

/**
 * What's said for a moment, as the iOS app has it: a pill as the bar's are, at the head of the screen, clear of all that's
 * opened from the foot. Gone by itself, sooner where there's nothing to do about it; tapped, or swiped up or aside, at once.
 * Under the buttons over a picture, where one's open.
 */
@Composable
internal fun NoticeLayer(notices: Notices, stage: Stage, modifier: Modifier = Modifier) {
    AnimatedContent(
        notices.now, modifier,
        transitionSpec = {
            (slideInVertically(tween(220)) { -it } + fadeIn(tween(160))) togetherWith
                (slideOutVertically(tween(180)) { -it } + fadeOut(tween(140))) using SizeTransform(clip = false)
        },
        contentAlignment = Alignment.TopCenter, label = "notice",
    ) { notice ->
        // Room left round it for its shadow.
        if (notice != null) {
            NoticePill(notice, notices, Modifier.statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = if (stage.opened != null) 60.dp else 8.dp, bottom = 24.dp))
        }
    }
}

@Composable
private fun NoticePill(notice: Notice, notices: Notices, modifier: Modifier) {
    val colors = Parfait.colors
    val style = MaterialTheme.typography.titleSmall
    val scope = rememberCoroutineScope()
    val width = LocalWindowInfo.current.containerSize.width.toFloat()
    val accessibility = LocalAccessibilityManager.current
    val moved = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(held) {
        if (held) return@LaunchedEffect
        // Longer when there's something to do about it, or more to read; as long as someone's set their phone to give them.
        val usual = if (notice.action != null) 5_000L else maxOf(2_500L, notice.words.length * 60L)
        delay(accessibility?.calculateRecommendedTimeoutMillis(usual, containsIcons = false, containsControls = notice.action != null) ?: usual)
        notices.letGo(notice)
    }
    Row(
        modifier.widthIn(max = 480.dp)
            .pointerInput(notice) {
                val speed = VelocityTracker()
                detectDragGestures(
                    onDragStart = {
                        held = true
                        speed.resetTracking()
                    },
                    onDragCancel = {
                        held = false
                        scope.launch { moved.animateTo(Offset.Zero) }
                    },
                    onDragEnd = {
                        val flick = speed.calculateVelocity()
                        val fast = 300.dp.toPx()
                        val (x, y) = moved.value
                        when {
                            abs(x) > size.width / 3 || (abs(flick.x) > fast && abs(flick.x) > abs(flick.y)) -> scope.launch {
                                moved.animateTo(Offset(if ((if (abs(flick.x) > fast) flick.x else x) < 0) -width else width, y), tween(180))
                                notices.letGo(notice)
                            }
                            y < -size.height / 3 || flick.y < -fast -> notices.letGo(notice)
                            else -> {
                                held = false
                                scope.launch { moved.animateTo(Offset.Zero) }
                            }
                        }
                    },
                ) { change, by ->
                    change.consume()
                    speed.addPosition(change.uptimeMillis, change.position)
                    // Up or aside with the finger, never down over the page.
                    val to = moved.value + by
                    scope.launch { moved.snapTo(Offset(to.x, minOf(to.y, 0f))) }
                }
            }
            .graphicsLayer {
                translationX = moved.value.x
                translationY = moved.value.y
            }
            .lifted(RoundedCornerShape(20.dp)).heightIn(min = 40.dp)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                dismiss { notices.letGo(notice); true }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            notice.words,
            Modifier.weight(1f, fill = false).clickable(interactionSource = null, indication = null, onClickLabel = "Dismiss") { notices.letGo(notice) }
                .padding(start = 16.dp, end = if (notice.action != null) 4.dp else 16.dp, top = 10.dp, bottom = 10.dp),
            style = style, color = colors.ink,
        )
        notice.action?.let { (name, _) ->
            Text(
                name, Modifier.clickable(role = Role.Button) { notices.act(notice) }.padding(start = 10.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                style = style, color = colors.goldInk, maxLines = 1,
            )
        }
    }
}
