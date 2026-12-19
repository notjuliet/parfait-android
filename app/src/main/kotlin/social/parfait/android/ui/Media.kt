package social.parfait.android.ui

import android.app.Activity
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.ui.PlayerView
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import coil3.compose.AsyncImage
import coil3.compose.rememberAsyncImagePainter
import java.io.File
import java.net.URL
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import social.parfait.kit.Embed
import social.parfait.kit.Gif
import social.parfait.kit.Http
import social.parfait.kit.fileAddress
import social.parfait.kit.quietly

/**
 * A video's player, kept while either its post or full screen has it: full screen can outlast the post it came out of,
 * and let go of last, whichever that is.
 */
class HeldPlayer(val player: ExoPlayer) {
    /** Its post is still on the page. */
    var inPost = true

    /** Full screen has it. */
    var full = false

    fun letGo() {
        if (!inPost && !full) player.release()
    }
}

/**
 * Pictures and videos opened out of a post, over everything, as the iOS app opens them: what's open, and where each
 * picture is on the screen, to grow out of and go back into.
 */
class Stage {
    sealed interface Opened {
        /** A post's pictures, from the one tapped. */
        data class Pictures(val images: List<Embed.Image>, val start: Int, val post: String? = null) : Opened

        /** A post's video, playing on from where it was, with its controls; growing out of its place on the page (`from`). */
        data class Video(val video: Embed.VideoView, val held: HeldPlayer, val from: String? = null) : Opened
    }

    var opened by mutableStateOf<Opened?>(null)

    /**
     * Where each picture is on the screen, by its address, as much of it as is seen, as last laid out: read when it's
     * needed, as a strip may have moved since to the one it goes back into.
     */
    val places = mutableMapOf<String, Rect>()

    /** The picture out of its place, which the page hides meanwhile, so it isn't there twice. */
    var away by mutableStateOf<String?>(null)

    /** Which of the videos on screen plays by itself. */
    val turns = VideoTurns()

    /** Whether videos and GIFs play by themselves, as chosen in Settings. */
    var autoplay by mutableStateOf(true)

    /** Descriptions written for pictures posted without alt text, shown in the viewer as their own. */
    var generatedAlt: GeneratedAlt? = null
}

val LocalStage = staticCompositionLocalOf<Stage?> { null }

/**
 * Which of the videos on screen plays by itself: one at a time, as on the web and the iOS app, so two in view don't both
 * run. The newest to come mostly on screen takes over from the one before, unless that one's sound is on, which someone's
 * listening to; and when the one playing leaves, the one still on screen nearest the middle takes over.
 */
class VideoTurns {
    var playing by mutableStateOf<Any?>(null)
        private set
    private var loud: Any? = null

    /** Those mostly on screen, by how far each is from the middle of it. */
    private val onScreen = mutableMapOf<Any, Float>()

    fun place(video: Any, mostly: Boolean, fromMiddle: Float) {
        val was = video in onScreen
        if (mostly) {
            onScreen[video] = fromMiddle
            if (!was && (playing == null || loud != playing)) playing = video
        } else if (was) {
            leave(video)
        }
    }

    /** Played by hand: its turn, whatever's playing. */
    fun byHand(video: Any) {
        playing = video
    }

    fun sound(video: Any, on: Boolean) {
        if (on) loud = video else if (loud == video) loud = null
    }

    fun leave(video: Any) {
        onScreen.remove(video)
        if (loud == video) loud = null
        if (playing == video) playing = onScreen.minByOrNull { it.value }?.key
    }
}

/**
 * The decoders videos play with: the phone's own first, as they're quickest; once one fails partway through a stream,
 * as the emulator's can, software ones first from then on. One failing as it starts, the player tries the next itself.
 */
@OptIn(UnstableApi::class)
private object Decoders {
    @Volatile
    var softwareFirst = false

    val selector = MediaCodecSelector { mime, secure, tunneling ->
        val all = try {
            MediaCodecUtil.getDecoderInfos(mime, secure, tunneling)
        } catch (_: MediaCodecUtil.DecoderQueryException) {
            emptyList()
        }
        if (softwareFirst) all.sortedBy { it.hardwareAccelerated } else all
    }
}

/** A connection as fast as any stream Bluesky sends asks, in bits a second: the sharpest is picked to start with. */
private const val SHARPEST_FIRST = 50_000_000L

/**
 * A player for something in a post, silent and looping: one that fails partway through is made ready again, with
 * software decoders first if it was the decoder that failed, a couple of times at most.
 */
@OptIn(UnstableApi::class)
private fun loopingPlayer(context: Context, item: MediaItem): ExoPlayer {
    val renderers = DefaultRenderersFactory(context).setMediaCodecSelector(Decoders.selector).setEnableDecoderFallback(true)
    // Started on its sharpest stream, as the iOS app starts them, rather than the smallest a cautious guess at the
    // connection would pick: what's measured as it plays then steps it down, if it needs to.
    val meter = DefaultBandwidthMeter.Builder(context).setInitialBitrateEstimate(SHARPEST_FIRST).build()
    return ExoPlayer.Builder(context, renderers).setBandwidthMeter(meter).build().apply {
        setMediaItem(item)
        repeatMode = Player.REPEAT_MODE_ONE
        volume = 0f
        var retries = 0
        addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                if (error is ExoPlaybackException && error.type == ExoPlaybackException.TYPE_RENDERER) Decoders.softwareFirst = true
                if (retries++ < 2) prepare()
            }
        })
        prepare()
    }
}

/** Whether videos and GIFs play by themselves: not where the phone's set to take animations away. */
fun autoplays(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f

/** As large as fits in `room`, in the middle of it, at `ratio` (width over height). */
private fun fitted(ratio: Double?, room: Rect): Rect {
    val shape = (ratio?.takeIf { it.isFinite() && it > 0 } ?: 1.0).toFloat()
    val width = if (shape > room.width / room.height) room.width else room.height * shape
    val height = width / shape
    return Rect(Offset(room.center.x - width / 2, room.center.y - height / 2), Size(width, height))
}

/** Lays what it's on out at `rect`, wherever its parent put it: for what flies across the screen. */
private fun Modifier.at(rect: Rect): Modifier = layout { measurable, _ ->
    val width = rect.width.roundToInt().coerceAtLeast(1)
    val height = rect.height.roundToInt().coerceAtLeast(1)
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(width, height) { placeable.place(rect.left.roundToInt(), rect.top.roundToInt()) }
}

/** What's opened out of a post, over everything; nothing when nothing is. */
@Composable
fun StageView(stage: Stage) {
    val opened = stage.opened ?: return
    // Light marks on the dark while it's up: the clock and the rest at the top.
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        val wasLight = bars?.isAppearanceLightStatusBars
        val wasLightBelow = bars?.isAppearanceLightNavigationBars
        bars?.isAppearanceLightStatusBars = false
        bars?.isAppearanceLightNavigationBars = false
        onDispose {
            if (wasLight != null) bars.isAppearanceLightStatusBars = wasLight
            if (wasLightBelow != null) bars.isAppearanceLightNavigationBars = wasLightBelow
        }
    }
    key(opened) {
        when (opened) {
            is Stage.Opened.Pictures -> PictureViewer(stage, opened)
            is Stage.Opened.Video -> VideoFull(stage, opened)
        }
    }
}

/**
 * A post's pictures, opened, as the iOS app opens them: the one tapped grows out of its place onto black, cropped as
 * it's shown there and opening out to the whole of it; swiped between; pinched or double tapped to look closer; pulled
 * down, it follows the finger, smaller the further it goes, and let go far enough, goes back into its place. What its
 * author said it shows is under it; a tap clears everything but the picture.
 */
@Composable
private fun PictureViewer(stage: Stage, opened: Stage.Opened.Pictures) {
    val images = opened.images
    val pager = rememberPagerState(initialPage = opened.start) { images.size }
    val progress = remember { Animatable(0f) }
    // How far it's pulled down, kept as it's dragged, so it's read as it is when let go.
    var pulled by remember { mutableFloatStateOf(0f) }
    var closing by remember { mutableStateOf(false) }
    var chrome by remember { mutableStateOf(true) }
    val zooms = remember { mutableStateMapOf<Int, Float>() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Said here, over the picture, where the page's own notices would be under it.
    var told by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(told) {
        if (told != null) {
            delay(2200)
            told = null
        }
    }
    val say: (String) -> Unit = { told = it }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screen = Rect(0f, 0f, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val current = pager.currentPage
        val zoomed = (zooms[current] ?: 1f) > 1.01f

        fun source(index: Int): Rect? = stage.places[images[index].thumb]?.takeIf { it.width > 1 && it.height > 1 && it.overlaps(screen) }

        fun close() {
            if (closing) return
            closing = true
            stage.away = images[pager.currentPage].thumb
            scope.launch {
                progress.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
                stage.away = null
                stage.opened = null
            }
        }

        LaunchedEffect(Unit) {
            stage.away = images[opened.start].thumb
            progress.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
            stage.away = null
        }
        BackHandler { close() }

        val pullFraction = (abs(pulled) / (screen.height * 0.5f)).coerceIn(0f, 1f)
        val shrink = 1f - pullFraction * 0.35f
        val at = progress.value
        val flying = at < 1f || closing

        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = at * (1f - pullFraction * 0.85f))))

        // At rest: the pictures, swiped between, following any pull.
        HorizontalPager(
            state = pager,
            // The pull's taken outside what it moves, so the finger's measured against the screen, not the picture.
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    val tracker = VelocityTracker()
                    var pulling = false
                    detectVerticalDragGestures(
                        onDragStart = {
                            tracker.resetTracking()
                            pulling = (zooms[pager.currentPage] ?: 1f) <= 1.01f && progress.value == 1f
                        },
                        onDragEnd = {
                            if (!pulling) return@detectVerticalDragGestures
                            val speed = tracker.calculateVelocity().y
                            if (abs(pulled) > screen.height * 0.12f || abs(speed) > 1600f) close()
                            else scope.launch { animate(pulled, 0f, animationSpec = tween(200)) { at, _ -> pulled = at } }
                        },
                        onDragCancel = { scope.launch { animate(pulled, 0f, animationSpec = tween(200)) { at, _ -> pulled = at } } },
                    ) { change, dy ->
                        if (!pulling) return@detectVerticalDragGestures
                        tracker.addPosition(change.uptimeMillis, change.position)
                        change.consume()
                        pulled += dy
                    }
                }
                .graphicsLayer {
                    alpha = if (flying) 0f else 1f
                    translationY = pulled
                    scaleX = shrink
                    scaleY = shrink
                },
            userScrollEnabled = !zoomed,
            beyondViewportPageCount = 1,
        ) { index ->
            ZoomablePicture(
                images[index], screen.size,
                onTap = { chrome = !chrome },
                onScale = { zooms[index] = it },
            )
        }

        // On its way out of its place or back into it: the picture as it's shown small, filling a frame that moves
        // from its place to where it rests, cropped to it as it goes.
        if (flying) {
            val image = images[current]
            val rest = fitted(image.aspectRatio?.ratio, screen).let { rect ->
                Rect(
                    Offset(rect.center.x - rect.width * shrink / 2, rect.center.y - rect.height * shrink / 2 + pulled),
                    Size(rect.width * shrink, rect.height * shrink),
                )
            }
            val from = source(current)
            val rect = if (from != null) lerp(from, rest, at) else rest
            AsyncImage(
                image.thumb, null,
                Modifier.at(rect).clip(RoundedCornerShape(((1f - at) * 12f).dp)).graphicsLayer { alpha = if (from != null) 1f else at },
                contentScale = ContentScale.Crop,
            )
        }

        AnimatedVisibility(chrome && !flying && pullFraction < 0.05f, Modifier.fillMaxSize(), enter = fadeIn(), exit = fadeOut()) {
            PictureChrome(
                images, current, opened.post, stage.generatedAlt,
                describe = { index -> val post = opened.post; val generated = stage.generatedAlt; if (post != null && generated != null) scope.launch { generated.describe(post, index) } },
                close = ::close,
                share = { scope.launch { sharePicture(context, images[current].fullsize, say) } },
                save = { scope.launch { savePicture(context, images[current].fullsize, say) } },
            )
        }
        told?.let {
            Text(
                it,
                Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodyMedium, color = Color.White,
            )
        }
    }
}

/** Over an opened picture: a way out and what can be done with it at the top; its description and which it is, under it. */
@Composable
private fun PictureChrome(
    images: List<Embed.Image>, current: Int, post: String?, generated: GeneratedAlt?, describe: (Int) -> Unit,
    close: () -> Unit, share: () -> Unit, save: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent)))
                .statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(close) { Icon(Icons.Close, "Close", tint = Color.White) }
            Spacer(Modifier.weight(1f))
            IconButton(save) { Icon(Icons.Download, "Save to Pictures", tint = Color.White) }
            IconButton(share) { Icon(Icons.Share, "Share picture", tint = Color.White) }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                .navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val alt = images[current].alt
            val written = generated?.text(post, current)
            when {
                alt.isNotBlank() -> Description(alt)
                written != null -> {
                    Description(written)
                    Text("Written for you by parfait", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.6f))
                }
                // None of its own: one written for whoever's looking, as on the web, in the caption's place.
                post != null && generated != null -> {
                    val asking = generated.isAsking(post, current)
                    Text(
                        when {
                            asking -> "Generating…"
                            generated.hasFailed(post, current) -> "Couldn't generate it. Try again"
                            else -> "Generate alt text"
                        },
                        Modifier.clickable(enabled = !asking) { describe(current) }.padding(vertical = 6.dp),
                        style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = if (asking) 0.4f else 0.75f),
                    )
                }
            }
            if (images.size > 1) {
                if (images.size > 12) {
                    Text("${current + 1} of ${images.size}", Modifier.align(Alignment.CenterHorizontally), style = MaterialTheme.typography.labelLarge, color = Color.White)
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                        repeat(images.size) { index ->
                            Box(Modifier.size(6.dp).clip(CircleShape).background(if (index == current) Color.White else Color.White.copy(alpha = 0.35f)))
                        }
                    }
                }
            }
        }
    }
}

/**
 * A picture's description under it, as the web and the iOS app have it: four lines, so the picture stays what's looked
 * at, with More for the rest in a scrolling space of its own; Less folds it again. More only when there is more.
 */
@Composable
private fun Description(text: String) {
    var open by remember(text) { mutableStateOf(false) }
    var more by remember(text) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text,
            Modifier.heightIn(max = 240.dp).then(if (open) Modifier.verticalScroll(rememberScrollState()) else Modifier),
            style = MaterialTheme.typography.bodyMedium, color = Color.White,
            maxLines = if (open) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!open) more = it.hasVisualOverflow },
        )
        if (more || open) {
            Text(
                if (open) "Less" else "More", Modifier.clickable { open = !open }.padding(vertical = 2.dp),
                style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.8f),
            )
        }
    }
}

/**
 * One picture to look at closely: pinched, or double tapped, to look closer, and moved about while it's bigger than the
 * screen. At its own size, it takes no drag of one finger: that's for swiping to the next, or pulling it away.
 */
@Composable
private fun ZoomablePicture(image: Embed.Image, screen: Size, onTap: () -> Unit, onScale: (Float) -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val scope = rememberCoroutineScope()
    val fit = fitted(image.aspectRatio?.ratio, Rect(Offset.Zero, screen)).size
    val middle = Offset(screen.width / 2, screen.height / 2)

    fun clamped(at: Offset, size: Float): Offset {
        val x = max(0f, (fit.width * size - screen.width) / 2)
        val y = max(0f, (fit.height * size - screen.height) / 2)
        return Offset(at.x.coerceIn(-x, x), at.y.coerceIn(-y, y))
    }

    fun zoomTo(target: Float, about: Offset) {
        val from = scale
        val start = offset
        val end = clamped((about - middle) * (1 - target), target)
        onScale(target)
        scope.launch {
            animate(0f, 1f, animationSpec = tween(220, easing = FastOutSlowInEasing)) { t, _ ->
                scale = from + (target - from) * t
                offset = start + (end - start) * t
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers > 1 || scale > 1.01f) {
                            val now = scale
                            val next = (now * event.calculateZoom()).coerceIn(1f, 5f)
                            val change = next / now
                            val centroid = event.calculateCentroid(useCurrent = false)
                            var moved = offset
                            if (centroid.isSpecified) moved = (centroid - middle) * (1 - change) + moved * change
                            moved += event.calculatePan()
                            scale = next
                            offset = clamped(moved, next)
                            onScale(next)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { at -> if (scale > 1.01f) zoomTo(1f, middle) else zoomTo(2.5f, at) },
                    onTap = { onTap() },
                )
            },
    ) {
        AsyncImage(
            image.fullsize, image.alt.ifEmpty { null },
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
            // The picture already shown small, until the whole of it's here.
            placeholder = rememberAsyncImagePainter(image.thumb),
            contentScale = ContentScale.Fit,
        )
    }
}

/** A picture's file, as it was posted: fetched for sharing or saving, rather than what's drawn on the screen. */
private suspend fun pictureBytes(url: String): ByteArray = withContext(Dispatchers.IO) { URL(url).openStream().use { it.readBytes() } }

private suspend fun sharePicture(context: Context, url: String, say: (String) -> Unit) {
    try {
        val bytes = pictureBytes(url)
        val file = withContext(Dispatchers.IO) {
            File(context.cacheDir, "shared").apply { mkdirs() }.resolve("picture.jpg").apply { writeBytes(bytes) }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.pictures", file)
        val send = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The picture itself, for the chooser to show and to let whatever's chosen read it.
        send.clipData = ClipData.newRawUri(null, uri)
        context.startActivity(Intent.createChooser(send, null))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        say("Couldn't share the picture")
    }
}

/** Into the phone's Pictures, in a folder of parfait's own: no asking, as it's only adding to them. */
private suspend fun savePicture(context: Context, url: String, say: (String) -> Unit) {
    try {
        val bytes = pictureBytes(url)
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val details = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "parfait-${System.currentTimeMillis()}.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/parfait")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val saved = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, details) ?: error("No room for it")
            resolver.openOutputStream(saved)?.use { it.write(bytes) } ?: error("Couldn't write it")
            resolver.update(saved, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        }
        say("Saved to Pictures")
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        say("Couldn't save the picture")
    }
}

/**
 * A post's video as it was posted, the file and not its stream, from its author's own server: into the phone's Movies, in
 * a folder of parfait's own, as the web downloads it and the iOS app saves it. Named as the web names it. Said as it
 * starts, as a large one takes a while, and once it's there.
 */
suspend fun saveVideo(context: Context, video: Embed.VideoView, say: (String) -> Unit) {
    say("Saving the video…")
    var saved: android.net.Uri? = null
    val resolver = context.contentResolver
    try {
        val address = video.fileAddress()
        withContext(Dispatchers.IO) {
            Http.client.newCall(Request.Builder().url(address).build()).execute().use { response ->
                if (!response.isSuccessful) error("${response.code}")
                val kind = response.header("Content-Type")?.substringBefore(';')?.trim()?.takeIf { it.startsWith("video/") } ?: "video/mp4"
                val ending = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(kind) ?: "mp4"
                val details = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, "bluesky-video-${video.cid.takeLast(8)}.$ending")
                    put(MediaStore.Video.Media.MIME_TYPE, kind)
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/parfait")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val into = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, details) ?: error("No room for it")
                saved = into
                resolver.openOutputStream(into)?.use { out -> response.body.byteStream().copyTo(out) } ?: error("Couldn't write it")
                resolver.update(into, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            }
        }
        say("Saved to Movies")
    } catch (cancelled: CancellationException) {
        saved?.let { resolver.delete(it, null, null) }
        throw cancelled
    } catch (_: Exception) {
        // Half written: not left there.
        saved?.let { quietly { resolver.delete(it, null, null) } }
        say("Couldn't save the video")
    }
}

/**
 * A post's video, full screen, as the iOS app has it: grown out of its place on the page, cropped as it's shown there and
 * opening out to the whole of it, its corners squaring as it comes, while the dark fades in behind; playing on from where
 * it was, sound on, with the player's own controls once it's at rest; put away with its close button or Back, back into
 * its place the same way, where it plays on silently. Off the screen there, it fades in and out where it rests instead.
 */
@OptIn(UnstableApi::class)
@Composable
private fun VideoFull(stage: Stage, opened: Stage.Opened.Video) {
    val held = opened.held
    val player = held.player
    // How far out of its place it is: 0 there, 1 at rest.
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val screen = Rect(0f, 0f, window.width.toFloat(), window.height.toFloat())
    val below = WindowInsets.navigationBars.getBottom(density)
    // At rest: as large as fits above the bar at the foot, at its own shape.
    val ratio = opened.video.aspectRatio?.ratio
        ?: player.videoSize.takeIf { it.height > 0 }?.let { it.width.toDouble() / it.height }
    val target = fitted(ratio, Rect(0f, 0f, screen.width, screen.height - below))

    /** Where it is on the page, read when it's needed: nowhere, or off the screen, and it fades instead. */
    fun source(): Rect? = opened.from?.let { stage.places[it] }?.takeIf { it.width > 1 && it.height > 1 && it.overlaps(screen) }
    var from by remember { mutableStateOf(source()) }

    fun close() {
        if (closing) return
        closing = true
        // Back to where it is now: the page may have moved under it.
        from = source()
        scope.launch {
            progress.animateTo(0f, tween(260))
            stage.away = null
            stage.opened = null
        }
    }

    DisposableEffect(held) {
        held.full = true
        val wasVolume = player.volume
        player.volume = 1f
        player.play()
        onDispose {
            player.volume = wasVolume
            held.full = false
            held.letGo()
        }
    }
    LaunchedEffect(Unit) {
        // Out of its place on the page, which hides meanwhile, so it isn't there twice.
        stage.away = opened.from
        progress.animateTo(1f, tween(300))
    }
    BackHandler { close() }

    val resting = progress.value == 1f && !closing
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = progress.value)))
    if (!resting) {
        // On its way: the video itself, flying between its place and where it rests.
        val start = from
        val fraction = progress.value
        ContentFrame(
            player,
            Modifier.at(if (start == null) target else lerp(start, target, fraction))
                .clip(RoundedCornerShape(lerp(12.dp, 0.dp, fraction)))
                .graphicsLayer { alpha = if (start == null) fraction else 1f },
            surfaceType = SURFACE_TYPE_TEXTURE_VIEW, contentScale = ContentScale.Crop, keepContentOnReset = true,
        ) { AsyncImage(opened.video.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        return
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { context ->
                PlayerView(context).apply {
                    this.player = player
                    setShowNextButton(false)
                    setShowPreviousButton(false)
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    controllerShowTimeoutMs = 2500
                    setBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            onRelease = { it.player = null },
        )
        IconButton(::close, Modifier.statusBarsPadding().padding(4.dp)) {
            Icon(Icons.Close, "Close", tint = Color.White)
        }
    }
}

/** How long, in minutes and seconds. */
private fun clock(millis: Long): String {
    val seconds = (millis + 999) / 1000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

/**
 * How much of it is in the window, and how far its middle is from the window's: for playing what's mostly on screen.
 * Told as it's laid out, and looked at again a couple of times a second, as a page sliding in moves it without
 * laying it out again.
 */
@Composable
private fun Modifier.onScreen(report: (fraction: Float, fromMiddle: Float) -> Unit): Modifier {
    val placed = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val latest by rememberUpdatedState(report)
    fun tell(coordinates: LayoutCoordinates) {
        if (!coordinates.isAttached) return
        val seen = coordinates.boundsInWindow()
        val height = coordinates.size.height.toFloat()
        latest(if (height > 0) seen.height / height else 0f, seen.center.y)
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(400)
            placed[0]?.let(::tell)
        }
    }
    return this.then(
        Modifier.onGloballyPositioned {
            placed[0] = it
            tell(it)
        },
    )
}

/**
 * A post's video, as the iOS app has it: it plays where it is, silently, looping, while it's mostly on screen and its
 * turn (see [VideoTurns]), and stops when scrolled away; its player's made when it comes on the page and let go of
 * when it leaves, as a feed can hold hundreds. At its foot, how much is left and a way to turn its sound on. Tapped,
 * it opens full screen with the player's own controls. Where the phone's set to take animations away, it waits.
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoPost(video: Embed.VideoView, ratio: Float) {
    val stage = LocalStage.current
    val context = LocalContext.current
    val turns = stage?.turns
    val me = remember { Any() }
    val held = remember(video.playlist) {
        HeldPlayer(loopingPlayer(context, MediaItem.Builder().setUri(video.playlist).setMimeType(MimeTypes.APPLICATION_M3U8).build()))
    }
    DisposableEffect(held) {
        onDispose {
            turns?.leave(me)
            held.inPost = false
            held.letGo()
        }
    }
    val full = (stage?.opened as? Stage.Opened.Video)?.held === held
    val place = "video ${video.playlist}"
    var sound by remember { mutableStateOf(false) }
    val resumed by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val autoplay = remember { autoplays(context) } && (stage?.autoplay ?: true)
    val middle = LocalWindowInfo.current.containerSize.height / 2f
    val plays = resumed.isAtLeast(Lifecycle.State.RESUMED) && (full || (autoplay && turns?.playing == me))
    LaunchedEffect(plays) { if (plays) held.player.play() else held.player.pause() }
    LaunchedEffect(sound) {
        held.player.volume = if (sound) 1f else 0f
        turns?.sound(me, sound)
    }
    val left by produceState<Long?>(null, held) {
        while (true) {
            val length = held.player.duration
            value = if (length > 0) (length - held.player.currentPosition).coerceAtLeast(0) else null
            delay(500)
        }
    }
    val colors = Parfait.colors
    Box(
        Modifier
            .heightIn(max = 480.dp)
            .aspectRatio(ratio)
            .picturePlace(stage, place)
            .clip(PostSize.corner)
            .background(Color.Black)
            .border(1.dp, colors.edge, PostSize.corner)
            .onScreen { fraction, at -> turns?.place(me, fraction >= 0.6f, abs(at - middle)) }
            .clickable(onClickLabel = "Open full screen") {
                turns?.byHand(me)
                stage?.opened = Stage.Opened.Video(video, held, from = place)
            },
    ) {
        // Full screen has the picture meanwhile; back, it's drawn here again.
        if (!full) {
            ContentFrame(
                held.player, Modifier.fillMaxSize(), surfaceType = SURFACE_TYPE_TEXTURE_VIEW, contentScale = ContentScale.Crop,
                keepContentOnReset = true,
            ) { AsyncImage(video.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        } else {
            AsyncImage(video.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        if (!plays) {
            Box(
                Modifier.align(Alignment.Center).size(52.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Play, null, Modifier.size(26.dp), tint = Color.White) }
        }
        left?.let {
            Text(
                clock(it),
                Modifier.align(Alignment.BottomStart).padding(8.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 6.dp, vertical = 1.dp),
                style = MaterialTheme.typography.labelSmall, color = Color.White,
            )
        }
        Box(
            Modifier.align(Alignment.BottomEnd).padding(6.dp).size(28.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f))
                .clickable(onClickLabel = if (sound) "Turn sound off" else "Turn sound on") {
                    sound = !sound
                    if (sound) turns?.byHand(me)
                },
            contentAlignment = Alignment.Center,
        ) { Icon(if (sound) Icons.SoundOn else Icons.SoundOff, if (sound) "Sound on" else "Sound off", Modifier.size(14.dp), tint = Color.White) }
    }
}

/**
 * A GIF, as the iOS app has it: it plays by itself, looping and silent, while it's on screen, and stops when scrolled
 * away; a tap pauses or plays it. It's the GIF's lighter video version that plays; one with none is shown still.
 */
@OptIn(UnstableApi::class)
@Composable
fun GifPost(gif: Gif, ratio: Float, still: @Composable () -> Unit) {
    val movie = gif.video ?: return still()
    val context = LocalContext.current
    val player = remember(movie) { loopingPlayer(context, MediaItem.fromUri(movie)) }
    DisposableEffect(player) { onDispose { player.release() } }
    var shown by remember { mutableStateOf(false) }
    val stage = LocalStage.current
    var paused by remember { mutableStateOf(!autoplays(context) || stage?.autoplay == false) }
    val resumed by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val plays = shown && !paused && resumed.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(plays) { if (plays) player.play() else player.pause() }
    val colors = Parfait.colors
    Box(
        Modifier
            .heightIn(max = 480.dp)
            .aspectRatio(ratio)
            .clip(PostSize.corner)
            .background(colors.raised)
            .border(1.dp, colors.edge, PostSize.corner)
            .onScreen { fraction, _ -> shown = fraction >= 0.5f }
            .clickable(onClickLabel = if (plays) "Pause" else "Play") { paused = !paused },
    ) {
        ContentFrame(
            player, Modifier.fillMaxSize(), surfaceType = SURFACE_TYPE_TEXTURE_VIEW, contentScale = ContentScale.Crop,
            keepContentOnReset = true,
        ) { AsyncImage(gif.poster ?: gif.image, gif.alt.ifEmpty { null }, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        Text(
            "GIF",
            Modifier.align(Alignment.BottomStart).padding(8.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(5.dp))
                .padding(horizontal = 5.dp, vertical = 1.dp),
            style = MaterialTheme.typography.labelSmall, color = Color.White,
        )
        if (!plays && paused) {
            Box(
                Modifier.align(Alignment.Center).size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Play, "Play", Modifier.size(26.dp), tint = Color.White) }
        }
    }
}

/** Where a picture is on the screen, told to the stage, so it can grow out of it and go back into it; hidden meanwhile. */
fun Modifier.picturePlace(stage: Stage?, address: String): Modifier = if (stage == null) this else this
    .onGloballyPositioned { stage.places[address] = it.boundsInWindow() }
    .graphicsLayer { alpha = if (stage.away == address) 0f else 1f }
