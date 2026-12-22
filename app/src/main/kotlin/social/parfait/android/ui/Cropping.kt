package social.parfait.android.ui

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import social.parfait.kit.CropFrame
import social.parfait.kit.Draft
import social.parfait.kit.quietly

/** A shape to crop to: its width over its height, in the picture's pixels; none when free. */
private enum class CropShape(val title: String) {
    FREE("Free"), ORIGINAL("Original"), SQUARE("1:1"), PORTRAIT("4:5"), WIDE("16:9");

    fun ratio(wide: Int, tall: Int): Double? = when (this) {
        FREE -> null
        ORIGINAL -> wide.toDouble() / max(tall, 1)
        SQUARE -> 1.0
        PORTRAIT -> 4.0 / 5
        WIDE -> 16.0 / 9
    }
}

/** What a finger took hold of: the frame itself, to move it, or one of its corners or sides, to resize it from there. */
private sealed interface Grip {
    data object Frame : Grip
    data class Edge(val handle: CropFrame.Handle) : Grip
}

/**
 * Cropping a draft's picture, as the web and the iOS app crop one: the picture as it was added, still, and a frame over
 * it. Dragged inside, the frame moves; by a corner or a side, it's resized; or it starts from a shape picked below: free,
 * the picture's own, square, 4:5 or 16:9. Kept plain: no grid over it. Reset takes in the whole picture again; Apply
 * keeps what's in the frame, and nothing's done where nothing changed.
 */
@Composable
fun DraftCropper(file: File, picture: Draft.Attached, cancel: () -> Unit, done: (Draft.Crop?) -> Unit) {
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var shape by remember { mutableStateOf(CropShape.FREE) }
    // The frame, as fractions of the picture; where it was left, if it's been cropped before.
    var crop by remember { mutableStateOf(picture.crop ?: CropFrame.WHOLE) }
    val scope = rememberCoroutineScope()
    BackHandler { cancel() }
    LaunchedEffect(file) {
        // The picture as it was added: shown no larger than a screen needs.
        bitmap = withContext(Dispatchers.IO) {
            quietly {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val longest = max(info.size.width, info.size.height)
                    if (longest > 2048) {
                        val scale = 2048f / longest
                        decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1), (info.size.height * scale).roundToInt().coerceAtLeast(1))
                    }
                }
            }
        }
        if (bitmap == null) failed = true
    }

    /** The frame changed, gliding there, as a shape picked or Reset moves it. */
    fun glide(to: Draft.Crop) {
        val from = crop
        scope.launch {
            val t = Animatable(0f)
            t.animateTo(1f, tween(220)) {
                val f = value.toDouble()
                crop = Draft.Crop(
                    from.x + (to.x - from.x) * f, from.y + (to.y - from.y) * f,
                    from.width + (to.width - from.width) * f, from.height + (to.height - from.height) * f,
                )
            }
        }
    }

    Dialog(cancel, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            // No title: what it's for is plain from it.
            // Across the whole width, the picture inset within it: so the grips at its sides can be kept from Android's
            // back gesture all the way out to the screen's edge.
            Box(Modifier.fillMaxWidth().weight(1f).padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                val shown = bitmap
                when {
                    // Shown smaller, it keeps its shape: its pixels' shape is the picture's.
                    shown != null -> CropCanvas(shown, crop, shape.ratio(shown.width, shown.height)) { crop = it }
                    failed -> Text("Couldn't read that picture.", color = Color.White.copy(alpha = 0.7f))
                    else -> CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
                }
            }
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                    for (each in CropShape.entries) {
                        val on = each == shape
                        Text(
                            each.title,
                            Modifier.clip(RoundedCornerShape(50)).background(if (on) Color.White else Color.White.copy(alpha = 0.12f))
                                .clickable {
                                    shape = each
                                    val shown = bitmap ?: return@clickable
                                    // The largest frame of that shape, centred on the one there is.
                                    val ratio = each.ratio(shown.width, shown.height) ?: return@clickable
                                    glide(CropFrame.fitted(ratio, shown.width.toDouble(), shown.height.toDouble(), crop.x + crop.width / 2, crop.y + crop.height / 2))
                                }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            style = MaterialTheme.typography.labelLarge, color = if (on) Color.Black else Color.White,
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    // Only once there's something to take back.
                    if (!CropFrame.isWhole(crop)) {
                        TextButton({
                            shape = CropShape.FREE
                            glide(CropFrame.WHOLE)
                        }) { Text("Reset", color = Color.White) }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(cancel) { Text("Cancel", color = Color.White) }
                    TextButton(
                        {
                            if (CropFrame.isWhole(crop)) {
                                if (picture.crop == null) cancel() else done(null)
                            } else {
                                done(crop)
                            }
                        },
                        enabled = bitmap != null,
                    ) { Text("Apply", color = if (bitmap != null) Color.White else Color.White.copy(alpha = 0.4f), fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

/**
 * The picture at its own shape, as large as fits, what's left out dimmed, and the frame over it with a grip at each
 * corner and on each side. A finger on the frame moves it; on a grip, resizes it from there.
 */
@Composable
private fun CropCanvas(bitmap: Bitmap, crop: Draft.Crop, ratio: Double?, change: (Draft.Crop) -> Unit) {
    val density = LocalDensity.current
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val wide = bitmap.width.toDouble()
    val tall = bitmap.height.toDouble()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val inset = with(density) { 24.dp.toPx() }
        val roomW = constraints.maxWidth.toFloat()
        val roomH = constraints.maxHeight.toFloat()
        // Where the picture sits: at its own shape, as large as fits within the inset, in the middle.
        val shape = (wide / max(tall, 1.0)).toFloat()
        val placeW = minOf(roomW - inset * 2, roomH * shape)
        val placeH = placeW / shape
        val place = Rect(Offset((roomW - placeW) / 2, (roomH - placeH) / 2), Size(placeW, placeH))
        val frame = Rect(
            Offset(place.left + (crop.x * placeW).toFloat(), place.top + (crop.y * placeH).toFloat()),
            Size((crop.width * placeW).toFloat(), (crop.height * placeH).toFloat()),
        )
        val reach = with(density) { 24.dp.toPx() }
        val side = with(density) { 16.dp.toPx() }
        val latest = rememberUpdatedState(crop)
        val latestRatio = rememberUpdatedState(ratio)
        val latestPlace = rememberUpdatedState(place)

        /** What's under a finger: a corner first, then a side, then the frame itself; nothing outside it. */
        fun grip(at: Offset): Grip? {
            val now = latestPlace.value.let { p ->
                val c = latest.value
                Rect(
                    Offset(p.left + (c.x * p.width).toFloat(), p.top + (c.y * p.height).toFloat()),
                    Size((c.width * p.width).toFloat(), (c.height * p.height).toFloat()),
                )
            }
            val corners = listOf(
                CropFrame.Handle.TOP_LEFT to now.topLeft, CropFrame.Handle.TOP_RIGHT to now.topRight,
                CropFrame.Handle.BOTTOM_LEFT to now.bottomLeft, CropFrame.Handle.BOTTOM_RIGHT to now.bottomRight,
            )
            corners.minByOrNull { (it.second - at).getDistance() }?.takeIf { (it.second - at).getDistance() <= reach }?.let { return Grip.Edge(it.first) }
            val alongX = at.x in now.left..now.right
            val alongY = at.y in now.top..now.bottom
            when {
                alongX && abs(at.y - now.top) <= side -> return Grip.Edge(CropFrame.Handle.TOP)
                alongX && abs(at.y - now.bottom) <= side -> return Grip.Edge(CropFrame.Handle.BOTTOM)
                alongY && abs(at.x - now.left) <= side -> return Grip.Edge(CropFrame.Handle.LEFT)
                alongY && abs(at.x - now.right) <= side -> return Grip.Edge(CropFrame.Handle.RIGHT)
            }
            return if (now.contains(at)) Grip.Frame else null
        }

        Canvas(
            Modifier.fillMaxSize()
                .semantics {
                    contentDescription = "Crop frame"
                    stateDescription = "${(crop.width * 100).roundToInt()}% wide, ${(crop.height * 100).roundToInt()}% tall"
                }
                .pointerInput(bitmap) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val held = grip(down.position) ?: return@awaitEachGesture
                        down.consume()
                        val start = latest.value
                        var moved = Offset.Zero
                        drag(down.id) { finger ->
                            moved += finger.positionChange()
                            finger.consume()
                            val p = latestPlace.value
                            val dx = moved.x / max(p.width, 1f).toDouble()
                            val dy = moved.y / max(p.height, 1f).toDouble()
                            change(
                                when (held) {
                                    Grip.Frame -> CropFrame.moved(start, dx, dy)
                                    is Grip.Edge -> CropFrame.resized(start, held.handle, dx, dy, latestRatio.value, wide, tall)
                                },
                            )
                        }
                    }
                },
        ) {
            drawImage(
                image, dstOffset = IntOffset(place.left.roundToInt(), place.top.roundToInt()),
                dstSize = IntSize(place.width.roundToInt(), place.height.roundToInt()),
            )
            // What's left out, dimmed.
            val dim = Color.Black.copy(alpha = 0.55f)
            drawRect(dim, place.topLeft, Size(place.width, frame.top - place.top))
            drawRect(dim, Offset(place.left, frame.bottom), Size(place.width, place.bottom - frame.bottom))
            drawRect(dim, Offset(place.left, frame.top), Size(frame.left - place.left, frame.height))
            drawRect(dim, Offset(frame.right, frame.top), Size(place.right - frame.right, frame.height))
            // The frame.
            drawRect(Color.White.copy(alpha = 0.9f), frame.topLeft, frame.size, style = Stroke(1.dp.toPx()))
            // Its sides' grips: a bar in each side's middle.
            val bar = 24.dp.toPx()
            val thin = 6.dp.toPx()
            for ((center, across) in listOf(
                Offset(frame.center.x, frame.top) to false, Offset(frame.center.x, frame.bottom) to false,
                Offset(frame.left, frame.center.y) to true, Offset(frame.right, frame.center.y) to true,
            )) {
                val size = if (across) Size(thin, bar) else Size(bar, thin)
                val at = center - Offset(size.width / 2, size.height / 2)
                drawRoundRect(Color.White, at, size, CornerRadius(thin / 2))
                drawRoundRect(Color.Black.copy(alpha = 0.4f), at, size, CornerRadius(thin / 2), style = Stroke(1.dp.toPx()))
            }
            // Its corners' grips: small white squares.
            val square = 16.dp.toPx()
            for (corner in listOf(frame.topLeft, frame.topRight, frame.bottomLeft, frame.bottomRight)) {
                val at = corner - Offset(square / 2, square / 2)
                drawRoundRect(Color.White, at, Size(square, square), CornerRadius(3.dp.toPx()))
                drawRoundRect(Color.Black.copy(alpha = 0.4f), at, Size(square, square), CornerRadius(3.dp.toPx()), style = Stroke(1.dp.toPx()))
            }
        }
        // The grips near the screen's sides taken from Android's back gesture, so a finger on one holds it rather than
        // going back. A few small places each side, as Android allows only so much of a side.
        val room = with(density) { 48.dp.toPx() }
        for (point in listOf(
            frame.topLeft, Offset(frame.left, frame.center.y), frame.bottomLeft,
            frame.topRight, Offset(frame.right, frame.center.y), frame.bottomRight,
        )) {
            Box(
                Modifier.offset { IntOffset((point.x - room / 2).roundToInt(), (point.y - room / 2).roundToInt()) }
                    .size(with(density) { room.toDp() })
                    .systemGestureExclusion(),
            )
        }
    }
}
