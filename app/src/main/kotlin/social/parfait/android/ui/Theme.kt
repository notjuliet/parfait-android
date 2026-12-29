package social.parfait.android.ui

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import social.parfait.kit.Accent
import social.parfait.kit.quietly

/**
 * parfait's palette, as the web and the iOS app have it: paper, ink, three greys, a line, and one gold, as a mark
 * (a like, a dot) and as ink (links, small words) that holds its contrast on paper.
 */
@Immutable
data class Palette(
    val paper: Color,
    /** A step off the paper: a card, a field, a cover over what's hidden. */
    val raised: Color,
    val ink: Color,
    /** Words that matter less than the post's own: a description, a count. */
    val muted: Color,
    /** Words to glance at: a handle, a time. */
    val faint: Color,
    val line: Color,
    /** The edge of a picture, where it would otherwise melt into the paper. */
    val edge: Color,
    /** What floats over the page, off it by a soft shadow: the bar's pills, a page's sections. */
    val lifted: Color,
    /** The edge round what floats, so it stands clear of the page, and of a picture under it: dark on light, light on dark. */
    val rim: Color,
    val gold: Color,
    val goldInk: Color,
    /** Your own chat messages' ground: the gold, a breath of it on the paper. */
    val bubble: Color,
    val live: Color,
    /** The same in words and signs, which hold their contrast on what floats too: an error, something that can't be undone. */
    val liveInk: Color,
    val code: Code,
    /** What's drawn on the gold: a switch's thumb. */
    val onGold: Color = Color.White,
) {
    /** Whether it's the dark palette, the accent's hue whatever it is. */
    val dark: Boolean get() = paper.luminance() < 0.5f

    /**
     * The palette with the accent's three colours in a hue (see [Accent]), and its paper, ink and greys leaning toward
     * `greys`, a little further than parfait's own lean toward the gold, as the web's do: those, as tuned, at gold. The greys have a
     * hue of their own, as they turn only once a slide's let go, every screen being drawn in them.
     */
    fun accented(hue: Double, greys: Double = hue): Palette {
        fun pick(both: Accent.Both) = Color(0xFF000000.toInt() or if (dark) both.dark else both.light)
        fun Color.plain() = toArgb() and 0xFFFFFF
        fun ground(color: Color, asFaintAs: Color = color) = Color(0xFF000000.toInt() or Accent.ground(color.plain(), greys, asFaintAs.plain()))
        fun grey(color: Color, on: Color = paper) = Color(0xFF000000.toInt() or Accent.grey(color.plain(), greys, on.plain()))
        val accent = if (hue == Accent.GOLD) this else Accent.shades(hue).let {
            copy(gold = pick(it.gold), goldInk = pick(it.goldInk), bubble = pick(it.bubble))
        }
        if (greys == Accent.GOLD) return accent
        return accent.copy(
            paper = ground(paper), raised = ground(raised), ink = grey(ink), muted = grey(muted), faint = grey(faint), line = ground(line),
            lifted = ground(lifted, asFaintAs = paper), code = code.copy(ground = ground(code.ground), comment = grey(code.comment, on = code.ground)),
        )
    }

    @Immutable
    data class Code(
        val ground: Color, val keyword: Color, val string: Color, val number: Color,
        val function: Color, val type: Color, val property: Color, val comment: Color,
    )

    companion object {
        /**
         * The phone's own colours, whole, as Android's apps take them: its surfaces for the paper and what's raised off it, its
         * words' for the ink and greys, and its first colour where parfait has its gold. Reds and code keep their meaning.
         */
        fun system(from: ColorScheme, dark: Boolean): Palette = (if (dark) Dark else Light).let { own ->
            // What floats a step further off the page than what's raised; on light, both a step nearer it, as Android's menus and
            // bars are: a vivid wallpaper's would be heavy.
            val raised = if (dark) from.surfaceContainer else from.surfaceContainerLow
            val lifted = if (dark) from.surfaceContainerHigh else from.surfaceContainer
            // Android's outline, made stronger only as far as small words need to be read, on the page and on what floats:
            // how dark it is differs from one Android, and one wallpaper, to the next.
            val faint = (0..10).map { lerp(from.outline, from.onSurfaceVariant, it / 10f) }
                .firstOrNull { it.contrastOn(from.surface) >= 4.6f && it.contrastOn(lifted) >= 4f } ?: from.onSurfaceVariant
            own.copy(
                paper = from.surface, raised = raised, ink = from.onSurface, muted = from.onSurfaceVariant, faint = faint,
                line = from.surfaceContainerHighest, lifted = lifted, gold = from.primary, goldInk = from.primary,
                bubble = from.secondaryContainer, liveInk = from.error, onGold = from.onPrimary,
                code = own.code.copy(ground = if (dark) from.surfaceContainerLowest else from.surfaceContainer, comment = faint),
            )
        }

        val Light = Palette(
            paper = Color(0xFFFDFCFA), raised = Color(0xFFF5F4F1), ink = Color(0xFF151411),
            muted = Color(0xFF5D5A56), faint = Color(0xFF77746F), line = Color(0xFFE4E3DF), edge = Color(0x12000000),
            lifted = Color.White, rim = Color(0x24000000), gold = Color(0xFFE79D00), goldInk = Color(0xFF8D6B33), bubble = Color(0xFFFBF3E3), live = Color(0xFFCC272E), liveInk = Color(0xFFCC272E),
            code = Code(
                ground = Color(0xFFF1EFEC), keyword = Color(0xFFA6344F), string = Color(0xFF2F751D), number = Color(0xFFAA4D00),
                function = Color(0xFF4158BD), type = Color(0xFF00767E), property = Color(0xFF076798), comment = Color(0xFF6E6B67),
            ),
        )
        val Dark = Palette(
            paper = Color(0xFF131311), raised = Color(0xFF1F1E1C), ink = Color(0xFFE6E4E0),
            muted = Color(0xFFA5A39D), faint = Color(0xFF8A8883), line = Color(0xFF2E2C2A), edge = Color(0x1AFFFFFF),
            lifted = Color(0xFF2C2B28), rim = Color(0x1FFFFFFF), gold = Color(0xFFDFB956), goldInk = Color(0xFFE5C370), bubble = Color(0xFF302B22), live = Color(0xFFDE3B3D), liveInk = Color(0xFFF0716F),
            code = Code(
                ground = Color(0xFF0B0A09), keyword = Color(0xFFEF8D9D), string = Color(0xFF9FC988), number = Color(0xFFEFAF6F),
                function = Color(0xFF9BB1F5), type = Color(0xFF79CBCA), property = Color(0xFFA2C7DD), comment = Color(0xFF918F8A),
            ),
        )
    }
}

/** How well it's told from what it's on, from 1, not at all, to 21: small words need 4.5. */
private fun Color.contrastOn(ground: Color): Float {
    val (light, dark) = listOf(luminance(), ground.luminance()).sortedDescending()
    return (light + 0.05f) / (dark + 0.05f)
}

private val LocalPalette = staticCompositionLocalOf { Palette.Light }

/** parfait's own colours, past Material's roles: `Parfait.colors.faint`. */
object Parfait {
    val colors: Palette
        @Composable @ReadOnlyComposable get() = LocalPalette.current
}

/**
 * Material's roles, filled from parfait's palette: its components, parfait's paper, ink and gold. Those the palette has no
 * colour for, tuned beside its gold and its greys, turn with them (see [Palette.accented]).
 */
private fun scheme(p: Palette, dark: Boolean, accent: Double, greys: Double): ColorScheme {
    fun gold(hex: Int) = Color(0xFF000000.toInt() or Accent.mark(hex, accent))
    fun ground(hex: Int) = Color(0xFF000000.toInt() or Accent.ground(hex, greys))
    fun grey(hex: Int, on: Int) = Color(0xFF000000.toInt() or Accent.grey(hex, greys, on))
    return if (dark) darkColorScheme(
        primary = p.goldInk, onPrimary = gold(0x2A1F05),
        primaryContainer = gold(0x4A3A12), onPrimaryContainer = gold(0xF6E7C3),
        secondary = p.muted, onSecondary = p.paper,
        secondaryContainer = ground(0x2E2C2A), onSecondaryContainer = p.ink,
        tertiary = p.code.type, onTertiary = p.paper,
        background = p.paper, onBackground = p.ink, surface = p.paper, onSurface = p.ink,
        surfaceVariant = p.raised, onSurfaceVariant = p.muted, surfaceTint = p.paper,
        surfaceDim = ground(0x0E0E0C), surfaceBright = ground(0x2A2927),
        surfaceContainerLowest = ground(0x0E0E0C), surfaceContainerLow = ground(0x1A1917), surfaceContainer = p.raised,
        surfaceContainerHigh = ground(0x262523), surfaceContainerHighest = ground(0x2E2C2A),
        inverseSurface = ground(0xE6E4E0), inverseOnSurface = grey(0x151411, on = 0xE6E4E0), inversePrimary = gold(0x8D6B33),
        outline = p.faint, outlineVariant = p.line, error = p.liveInk, onError = p.paper,
        scrim = Color.Black,
    ) else lightColorScheme(
        primary = p.goldInk, onPrimary = Color.White,
        primaryContainer = gold(0xF6E7C3), onPrimaryContainer = gold(0x2E2205),
        secondary = p.muted, onSecondary = p.paper,
        secondaryContainer = ground(0xECEAE6), onSecondaryContainer = p.ink,
        tertiary = p.code.type, onTertiary = Color.White,
        background = p.paper, onBackground = p.ink, surface = p.paper, onSurface = p.ink,
        surfaceVariant = p.raised, onSurfaceVariant = p.muted, surfaceTint = p.paper,
        surfaceDim = ground(0xE9E8E4), surfaceBright = p.paper,
        surfaceContainerLowest = Color.White, surfaceContainerLow = ground(0xF9F8F5), surfaceContainer = p.raised,
        surfaceContainerHigh = ground(0xEFEEEA), surfaceContainerHighest = ground(0xE9E8E4),
        inverseSurface = ground(0x2A2927), inverseOnSurface = grey(0xF5F4F1, on = 0x2A2927), inversePrimary = gold(0xE5C370),
        outline = p.faint, outlineVariant = p.line, error = p.liveInk, onError = Color.White,
        scrim = Color.Black,
    )
}

/**
 * The system's own typeface, set as parfait sets its text: a post at 16sp, close enough to read as a paragraph; the
 * words around it (a handle, a time, a count) at 14sp; no letter-spacing, which Material adds and parfait doesn't.
 */
private val type = Typography().run {
    fun TextStyle.plain(size: Int, line: Int, weight: FontWeight? = fontWeight) =
        copy(fontSize = size.sp, lineHeight = line.sp, letterSpacing = 0.sp, fontWeight = weight)
    copy(
        headlineSmall = headlineSmall.plain(26, 32, FontWeight.SemiBold).copy(letterSpacing = (-0.4).sp),
        titleLarge = titleLarge.plain(20, 26, FontWeight.SemiBold),
        titleMedium = titleMedium.plain(16, 22, FontWeight.Medium),
        titleSmall = titleSmall.plain(14, 20, FontWeight.Medium),
        bodyLarge = bodyLarge.plain(16, 22),
        bodyMedium = bodyMedium.plain(14, 20),
        bodySmall = bodySmall.plain(12, 16),
        labelLarge = labelLarge.plain(14, 20, FontWeight.Medium),
        labelMedium = labelMedium.plain(12, 16, FontWeight.Medium),
        labelSmall = labelSmall.plain(11, 16, FontWeight.Medium),
    )
}

/** A post's words opened on its own, a size up: as the iOS app's title3. */
val Typography.openPost: TextStyle get() = bodyLarge.copy(fontSize = 19.sp, lineHeight = 26.sp)

/**
 * Material 3, in parfait's colours: paper, ink and gold, in the phone's light or dark. Its expressive motion, as Android's
 * own apps move now: menus, sheets, switches, chips and buttons settle on springs, a little lively, as the iOS app's do.
 * Or in the phone's own colours (`system`), from Android 12, which has them.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ParfaitTheme(
    dark: Boolean = isSystemInDarkTheme(), accent: Double = Accent.GOLD, greys: Double = accent, system: Boolean = false, content: @Composable () -> Unit,
) {
    val tones = Tones(accent, greys, system)
    val (palette, scheme) = tones.colours(dark)
    CompositionLocalProvider(LocalPalette provides palette, LocalTones provides tones) {
        MaterialExpressiveTheme(colorScheme = scheme, motionScheme = MotionScheme.expressive(), shapes = shapes, typography = type, content = content)
    }
}

/** Material's shapes, its fields as round as parfait's buttons and cards rather than nearly square. */
private val shapes = Shapes(extraSmall = RoundedCornerShape(14.dp))

/** What the theme's colours are made from: the accent's hue and the greys', or the phone's own. */
private data class Tones(val accent: Double = Accent.GOLD, val greys: Double = Accent.GOLD, val system: Boolean = false) {
    /** parfait's palette in them, light or dark, and Material's roles to go with it. */
    @Composable
    fun colours(dark: Boolean): Pair<Palette, ColorScheme> {
        val context = LocalContext.current
        return remember(this, dark, context) {
            if (system && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // No tint laid over what's raised: its own surface says so already.
                val own = (if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)).let { it.copy(surfaceTint = it.surface) }
                Palette.system(own, dark) to own
            } else {
                (if (dark) Palette.Dark else Palette.Light).accented(accent, greys).let { it to scheme(it, dark, accent, greys) }
            }
        }
    }
}

/** What the theme was given: for a part of the screen in the other palette. */
private val LocalTones = staticCompositionLocalOf { Tones() }

/**
 * In the dark palette whatever the app's in, its accent kept: for what's over a picture or video on black, as the iOS
 * app draws its signs and counts there.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnDark(content: @Composable () -> Unit) {
    val (palette, scheme) = LocalTones.current.colours(dark = true)
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialExpressiveTheme(colorScheme = scheme, motionScheme = MotionScheme.expressive(), typography = type, content = content)
    }
}

/** Lifted off the page: a soft shadow, the lifted colour, a hairline edge. */
@Composable
fun Modifier.lifted(shape: Shape): Modifier {
    val colors = Parfait.colors
    return shadow(12.dp, shape, ambientColor = colors.liftedShadow, spotColor = colors.liftedSpot)
        .clip(shape).background(colors.lifted).border(1.dp, colors.rim, shape)
}

// A deeper shadow on light, where the pill's white is the page's all but; on dark, a lighter fill and its rim do it.
private val Palette.liftedShadow get() = Color.Black.copy(alpha = if (dark) 0.30f else 0.18f)
private val Palette.liftedSpot get() = Color.Black.copy(alpha = if (dark) 0.38f else 0.26f)

/**
 * A round button lifted off the page, as [lifted]. Pressed, it gives a little and its round ends square off, and it springs
 * back as it's let go, as Android's expressive buttons do. The finger's watched, not taken, so what's pressed still does its
 * own thing; and it's all in its layer and its drawing, so nothing's composed or laid out again for it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Modifier.liftedButton(): Modifier {
    val colors = Parfait.colors
    return this then LiftedButtonElement(colors.lifted, colors.rim, colors.liftedShadow, colors.liftedSpot, MaterialTheme.motionScheme.fastSpatialSpec())
}

private data class LiftedButtonElement(
    val fill: Color, val rim: Color, val shadow: Color, val spot: Color, val spring: FiniteAnimationSpec<Float>,
) : ModifierNodeElement<LiftedButtonNode>() {
    override fun create() = LiftedButtonNode(fill, rim, shadow, spot, spring)

    override fun InspectorInfo.inspectableProperties() {
        name = "liftedButton"
    }

    override fun update(node: LiftedButtonNode) {
        node.fill = fill
        node.rim = rim
        node.shadow = shadow
        node.spot = spot
        node.spring = spring
    }
}

private class LiftedButtonNode(
    fill: Color, rim: Color, shadow: Color, spot: Color, var spring: FiniteAnimationSpec<Float>,
) : Modifier.Node(), LayoutModifierNode, DrawModifierNode, PointerInputModifierNode {
    // Watched, for the button to be drawn again as the theme changes: it's drawn in its own layer, which invalidateDraw,
    // asked of a node that lays out too, doesn't reach.
    var fill by mutableStateOf(fill)
    var rim by mutableStateOf(rim)
    var shadow by mutableStateOf(shadow)
    var spot by mutableStateOf(spot)

    /** 0 at rest, 1 held down; a spring's overshoot a little past either. */
    private val press = Animatable(0f)
    private var down = false

    private fun press(now: Boolean) {
        if (now == down) return
        down = now
        coroutineScope.launch { press.animateTo(if (now) 1f else 0f, spring) }
    }

    /** Its corners at [t]: round at rest, a quarter of its height held down. */
    private fun corner(size: Size, t: Float): Float {
        val round = size.minDimension / 2
        return round - (round - size.minDimension / 4) * t.coerceIn(0f, 1f)
    }

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass != PointerEventPass.Initial) return
        when {
            pointerEvent.changes.any { it.changedToDownIgnoreConsumed() } -> press(true)
            pointerEvent.changes.all { !it.pressed } -> press(false)
        }
    }

    override fun onCancelPointerInput() = press(false)

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                val t = press.value
                scaleX = 1f - 0.05f * t
                scaleY = 1f - 0.05f * t
                shape = RoundedCornerShape(corner(size, t))
                clip = true
                shadowElevation = 12.dp.toPx()
                ambientShadowColor = shadow
                spotShadowColor = spot
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val corner = corner(size, press.value)
        drawRoundRect(fill, cornerRadius = CornerRadius(corner))
        drawContent()
        // A hairline just inside its edge, over what's in it, as a border is.
        val line = 1.dp.toPx()
        drawRoundRect(
            rim, topLeft = Offset(line / 2, line / 2), size = Size(size.width - line, size.height - line),
            cornerRadius = CornerRadius(corner - line / 2), style = Stroke(line),
        )
    }
}

/**
 * Pressed, it gives a little, shadow and all, and springs back as it's let go, as Android's expressive buttons and the
 * iOS app's do. The finger's watched, not taken, so what's pressed still does its own thing; only a layer's scale
 * changes, so nothing's laid out or drawn again for it.
 */
fun Modifier.pressSpring(pressed: Float = 0.92f): Modifier = this then PressSpringElement(pressed)

private data class PressSpringElement(val pressed: Float) : ModifierNodeElement<PressSpringNode>() {
    override fun create() = PressSpringNode(pressed)

    override fun InspectorInfo.inspectableProperties() {
        name = "pressSpring"
        properties["pressed"] = pressed
    }

    override fun update(node: PressSpringNode) {
        node.pressed = pressed
    }
}

private class PressSpringNode(var pressed: Float) : Modifier.Node(), LayoutModifierNode, PointerInputModifierNode {
    private val scale = Animatable(1f)
    private var down = false

    private fun press(now: Boolean) {
        if (now == down) return
        down = now
        coroutineScope.launch {
            scale.animateTo(
                if (now) pressed else 1f,
                if (now) spring(stiffness = Spring.StiffnessHigh) else spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
            )
        }
    }

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass != PointerEventPass.Initial) return
        when {
            pointerEvent.changes.any { it.changedToDownIgnoreConsumed() } -> press(true)
            pointerEvent.changes.all { !it.pressed } -> press(false)
        }
    }

    override fun onCancelPointerInput() = press(false)

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                scaleX = scale.value
                scaleY = scale.value
            }
        }
    }
}

/** Wider than its place by `horizontal` on each side: a row of buttons whose icons line up with the text above. */
fun Modifier.bleed(horizontal: Dp): Modifier = layout { measurable, constraints ->
    val extra = horizontal.roundToPx()
    val placeable = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + 2 * extra, minWidth = constraints.minWidth))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
}

/**
 * A menu dropped from what it's opened by, as the app's all look: rounded, lifted off the page. `over`, from a button at the
 * page's foot, which it's always above: how far it stays from it, and from those beside it.
 */
@Composable
fun Menu(open: Boolean, close: () -> Unit, modifier: Modifier = Modifier, over: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) =
    DropdownMenu(
        open, close, modifier, offset = DpOffset(0.dp, -over), shape = RoundedCornerShape(18.dp), containerColor = Parfait.colors.lifted, border = BorderStroke(1.dp, Parfait.colors.rim),
        content = content,
    )

/** What a menu's choices are of, small over them, in line with their words. */
@Composable
fun MenuHeading(words: String) = Text(
    words, Modifier.padding(horizontal = 12.dp, vertical = 6.dp).semantics { heading() }, style = MaterialTheme.typography.labelMedium,
    color = Parfait.colors.muted,
)

/** A sheet that's up whole or not at all, with no stop halfway. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun wholeSheet(
    /** Whether it's to stay, whatever's swiped or tapped: something in it is on its way. */
    held: Boolean = false,
): SheetState {
    val stays by rememberUpdatedState(held)
    return rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)) { it != SheetValue.Hidden || !stays }
}

/**
 * Something asked, or a few words written, over the page: one look wherever it is, floating as what else floats does, its
 * buttons in words. It keeps to the room over the keyboard, `text` given what the title and the buttons leave: what's in
 * it is to give way, as Android otherwise slides the whole of it about as it's typed in.
 */
@Composable
fun AskDialog(
    title: String, dismiss: () -> Unit, confirm: @Composable () -> Unit, cancel: (@Composable () -> Unit)? = null,
    /** Whether a tap beside it leaves it there: something's been typed in it. */
    stays: Boolean = false,
    text: (@Composable () -> Unit)? = null,
) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    val away by rememberUpdatedState(dismiss)
    // As big as the screen, clear but for the card: Android tells one only as big as what's in it of the keyboard too late.
    Dialog(dismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(Modifier.matchParentSize().pointerInput(stays) { if (!stays) detectTapGestures { away() } })
            Surface(
                Modifier.safeDrawingPadding().padding(horizontal = 40.dp, vertical = 8.dp).widthIn(min = 280.dp, max = 560.dp).semantics { paneTitle = title },
                shape = AlertDialogDefaults.shape, color = colors.lifted,
            ) {
                BoxWithConstraints(propagateMinConstraints = true) {
                    // Where there's hardly any room (a phone on its side, its keyboard up), scrolled to what's typed in.
                    Column(Modifier.verticalScroll(rememberScrollState()).heightIn(max = maxOf(maxHeight, 320.dp)).padding(24.dp)) {
                        Text(title, Modifier.padding(bottom = 16.dp), style = type.titleLarge, color = colors.ink)
                        if (text != null) {
                            Box(Modifier.weight(1f, fill = false).padding(bottom = 24.dp)) {
                                CompositionLocalProvider(LocalContentColor provides colors.muted, LocalTextStyle provides type.bodyMedium, content = text)
                            }
                        }
                        FlowRow(Modifier.align(Alignment.End), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(12.dp)) {
                            cancel?.invoke()
                            confirm()
                        }
                    }
                }
            }
        }
    }
}

/** The line between one thing and the next down a list: as thin as the screen draws. */
@Composable
fun Hairline(modifier: Modifier = Modifier) = HorizontalDivider(modifier, Dp.Hairline, Parfait.colors.line)

/** [Hairline], in what floats: its rim's colour, as a page's line can't be seen on it in the dark. */
@Composable
fun MenuLine(modifier: Modifier = Modifier) = HorizontalDivider(modifier, Dp.Hairline, Parfait.colors.rim)

/** The tick beside what's chosen. */
@Composable
fun Tick(said: String? = null, size: Dp = 18.dp) = Icon(Icons.Done, said, Modifier.size(size), tint = Parfait.colors.goldInk)

/**
 * A field typed in as soon as what it's in opens, the keyboard coming up with it: asked for once a sheet's window is the one
 * being used, as Android turns it down before.
 */
@Composable
fun Modifier.typedInAtOnce(): Modifier {
    val focus = remember { FocusRequester() }
    val window = LocalWindowInfo.current
    LaunchedEffect(Unit) {
        snapshotFlow { window.isWindowFocused }.first { it }
        quietly { focus.requestFocus() }
    }
    return focusRequester(focus)
}

/** A plain capsule to look something up in, as the iOS app has it: in a sheet, over what's found. */
@Composable
fun FindField(state: TextFieldState, placeholder: String, modifier: Modifier = Modifier) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    BasicTextField(
        state, modifier.fillMaxWidth(), lineLimits = TextFieldLineLimits.SingleLine, textStyle = type.bodyLarge.copy(color = colors.ink),
        cursorBrush = SolidColor(colors.gold), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        decorator = { field ->
            Row(
                Modifier.heightIn(min = 44.dp).background(colors.ink.copy(alpha = 0.06f), CircleShape).padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Search, null, Modifier.size(20.dp), tint = colors.faint)
                Box(Modifier.weight(1f)) {
                    if (state.text.isEmpty()) Text(placeholder, style = type.bodyLarge, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
            }
        },
    )
}

/**
 * Something on its way, as Android's own apps show it now: a shape turning, morphing from one to the next, in gold. Kept
 * for waiting on a page or a list; a ring stays where something's being done in a button.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Waiting(modifier: Modifier = Modifier, size: Dp = 44.dp) {
    LoadingIndicator(modifier.size(size), color = Parfait.colors.gold)
}
