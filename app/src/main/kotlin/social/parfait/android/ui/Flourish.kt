package social.parfait.android.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/**
 * The little motions a post's signs make as they're lit here and now, as the iOS app and the web make them: a heart grown
 * while it fills and landing with a little give; a bookmark's ribbon tugged down and let go, swinging from its top edge
 * before it settles. Only when lit, never when taken back; still where Android's asked to take animations off, as its
 * animation scale is then nought.
 */
enum class Flourish { LIKE, BOOKMARK }

/**
 * A sign that fills once it's the account's own doing: its outline always, and over it its filled form, shown as far as
 * it's filled; a heart from below, a bookmark from the top, emptying the same way when taken back. A heart lit here and
 * now is filled by a wave poured in, rising and drifting across it, as the iOS app pours it; found lit already, it's
 * simply full.
 */
@Composable
fun PouredSign(
    outline: ImageVector, filled: ImageVector, on: Boolean, contentDescription: String?, tint: Color, modifier: Modifier = Modifier,
    fromTop: Boolean = false, wave: Boolean = false,
) {
    val level by animateFloatAsState(
        if (on) 1f else 0f,
        if (fromTop) tween(280, easing = CubicBezierEasing(0.3f, 0.2f, 0.4f, 1f)) else tween(400, easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)),
        label = "filled",
    )
    // Poured, how far it's risen: none while it's not being poured.
    var poured by remember { mutableStateOf<Float?>(null) }
    var was by remember { mutableStateOf(on) }
    LaunchedEffect(on) {
        val newly = !was && on
        was = on
        if (!newly || !wave) return@LaunchedEffect
        try {
            animate(0f, 1f, animationSpec = tween(480, easing = CubicBezierEasing(0.3f, 0.1f, 0.6f, 1f))) { value, _ -> poured = value }
        } finally {
            poured = null
        }
    }
    Box(modifier) {
        Icon(outline, contentDescription, Modifier.matchParentSize(), tint = tint)
        Icon(
            filled, null,
            Modifier.matchParentSize().drawWithContent {
                val risen = poured
                if (risen != null) {
                    clipPath(pouredSurface(size, risen)) { this@drawWithContent.drawContent() }
                } else if (level > 0f) {
                    val shown = size.height * level
                    clipRect(top = if (fromTop) 0f else size.height - shown, bottom = if (fromTop) shown else size.height) {
                        this@drawWithContent.drawContent()
                    }
                }
            },
            tint = tint,
        )
    }
}

/**
 * What's poured into a heart, as the web draws it in the heart's 24 points: one broad swell across, deep enough to fill it
 * from below; from its crest at the heart's tip to its trough just over its top as it rises (`risen`, nought to one),
 * drifting half a swell to the right as poured liquid tilts.
 */
private fun pouredSurface(size: Size, risen: Float): Path {
    val unit = size.width / 24f
    val dx = -24f + 12f * risen
    val dy = 20f - 21f * risen
    fun x(at: Float) = (at + dx) * unit
    fun y(at: Float) = (at + dy) * unit
    return Path().apply {
        moveTo(x(0f), y(2f))
        // A swell, then the same mirrored, four times across.
        for (index in 0 until 4) {
            val start = index * 12f
            quadraticTo(x(start + 6f), y(if (index % 2 == 0) -2.4f else 6.4f), x(start + 12f), y(2f))
        }
        lineTo(x(48f), y(30f))
        lineTo(x(0f), y(30f))
        close()
    }
}

/** A sign's flourish (see [Flourish]), played each time it's lit here and now. */
@Composable
fun Modifier.flourish(kind: Flourish?, on: Boolean): Modifier {
    if (kind == null) return this
    // How far through it is, in milliseconds: none while it's still.
    var at by remember { mutableFloatStateOf(-1f) }
    var was by remember { mutableStateOf(on) }
    LaunchedEffect(on) {
        val newly = !was && on
        was = on
        if (!newly) return@LaunchedEffect
        val length = if (kind == Flourish.LIKE) LIKE_LENGTH else BOOKMARK_LENGTH
        try {
            animate(0f, length, animationSpec = tween(length.toInt(), easing = LinearEasing)) { value, _ -> at = value }
        } finally {
            at = -1f
        }
    }
    return graphicsLayer {
        if (at < 0f) return@graphicsLayer
        when (kind) {
            Flourish.LIKE -> {
                // Grown as it fills, held, then landing with a little give.
                val grown = keyed(at, 0f to 1f, 70f to 1.35f, 490f to 1.35f, 580f to 0.95f, 650f to 1f)
                scaleX = grown
                scaleY = grown
            }
            Flourish.BOOKMARK -> {
                // Tugged down and let go, then swinging from its top edge till it settles.
                transformOrigin = TransformOrigin(0.5f, 0f)
                translationY = keyed(at, 0f to 0f, 110f to 2f, 220f to 0f).dp.toPx()
                rotationZ = keyed(at, 0f to 0f, 220f to 0f, 320f to 9f, 430f to -6f, 530f to 2f, 620f to 0f)
            }
        }
    }
}

private const val LIKE_LENGTH = 650f
private const val BOOKMARK_LENGTH = 620f

/** A value along its keyframes (milliseconds to values) at `at`, eased from each to the next. */
private fun keyed(at: Float, vararg frames: Pair<Float, Float>): Float {
    val next = frames.indexOfFirst { it.first >= at }
    if (next <= 0) return frames[if (next == 0) 0 else frames.lastIndex].second
    val (fromAt, from) = frames[next - 1]
    val (toAt, to) = frames[next]
    val t = FastOutSlowInEasing.transform(((at - fromAt) / (toAt - fromAt)).coerceIn(0f, 1f))
    return from + (to - from) * t
}
