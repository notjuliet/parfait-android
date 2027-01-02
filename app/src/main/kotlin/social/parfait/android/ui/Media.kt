package social.parfait.android.ui

import android.app.Activity
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.round
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import coil3.compose.AsyncImage
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import social.parfait.kit.Draft
import social.parfait.kit.Embed
import social.parfait.kit.Gif
import social.parfait.kit.Http
import social.parfait.kit.LinkCard
import social.parfait.kit.PostView
import social.parfait.kit.MediaTile
import social.parfait.kit.ProfileBasic
import social.parfait.kit.Route
import social.parfait.kit.VideoTurns
import social.parfait.kit.WebLink
import social.parfait.kit.fileAddress
import social.parfait.kit.quietly

/**
 * A video's player, made as it's first needed, and kept while either its post or full screen has it: full screen can outlast
 * the post it came out of, and let go of last, whichever that is.
 */
class HeldPlayer(make: (LoadAhead) -> ExoPlayer) {
    /** How much of what it plays is loaded ahead. */
    val ahead = LoadAhead()
    private val made = lazy(LazyThreadSafetyMode.NONE) { make(ahead) }
    val player: ExoPlayer by made

    /** Its post is still on the page. */
    var inPost = true

    /** Full screen has it. */
    var full = false

    fun letGo() {
        if (!inPost && !full && made.isInitialized()) player.release()
    }

    /** Full screen's done with it. */
    fun putDown() {
        full = false
        letGo()
    }
}

/**
 * Pictures and videos opened out of a post, over everything, as the iOS app opens them: what's open, and where each
 * picture is on the screen, to grow out of and go back into.
 */
class Stage {
    sealed interface Opened {
        /** The post it's from, told under it (see [MediaPost]). */
        val from: MediaPost?

        /** Why it's covered, where its post covers it, and whether it's been shown (see [MediaCover]). */
        val cover: MediaCover?

        /**
         * A post's pictures, from the one tapped, each going back into its place on the page by its address there, if it
         * has one; the post they're in by its address, for describing one posted without alt text.
         */
        data class Pictures(
            val images: List<Embed.Image>, val start: Int, val post: String? = null,
            override val from: MediaPost? = null, override val cover: MediaCover? = null,
            val places: List<String?> = images.map { it.thumb },
        ) : Opened

        /** A post's video, playing on from where it was, with its controls; growing out of its place on the page (`place`). */
        data class Video(
            val video: Embed.VideoView, val held: HeldPlayer, val place: String? = null,
            override val from: MediaPost? = null, override val cover: MediaCover? = null,
        ) : Opened

        /**
         * Someone's pictures and videos opened from their wall (see [MediaWall]), to go through one after another, as the web
         * and the iOS app do: all of a post's, then the next tile's, in the wall's order. What may not be seen, and GIFs, which
         * open their post, are passed over.
         */
        @Stable
        class Gallery(first: List<Item>, start: Int) : Opened {
            class Item(val shows: MediaTile.Shows, val from: MediaPost, val cover: MediaCover?) {
                val id = "${from.uri} ${shows.index}"

                /** Its tile's place on the wall, which shows the first of its post's: another of them is faded where it is. */
                val place: String? = if (shows.index == 0) tilePlace(from.uri) else null
                val isCovered: Boolean get() = cover?.shown?.value == false
            }

            val items = mutableStateListOf<Item>().apply { addAll(first) }

            /** The one in front. */
            var at by mutableIntStateOf(start)
            val front: Item get() = items[at]
            override val from: MediaPost get() = front.from
            override val cover: MediaCover? get() = front.cover

            /** Few are left after the one in front: time for more. */
            val nearEnd: Boolean get() = items.size - at <= 6

            /** The players of the video in front and of those either side of it. */
            val players = mutableStateMapOf<String, HeldPlayer>()

            /** Whether the sound's been turned off: for the videos after too. */
            var silenced = false

            /** More come to the wall while it's open. */
            fun extend(more: List<Item>) {
                val had = items.mapTo(mutableSetOf()) { it.from.uri }
                items += more.filter { it.from.uri !in had }
            }

            companion object {
                /** A post's tile by its place on the page (see [picturePlace]). */
                fun tilePlace(post: String) = "tile $post"
            }
        }
    }

    var opened by mutableStateOf<Opened?>(null)

    /**
     * Where each picture is on the screen, by its address, as much of it as is seen, as last laid out: read when it's
     * needed, as a strip may have moved since to the one it goes back into.
     */
    val places = mutableMapOf<String, Rect>()

    /** The picture out of its place, which the page hides meanwhile, so it isn't there twice. */
    var away by mutableStateOf<String?>(null)

    /** Whose turn it is of the videos on screen, and the one playing. */
    val turns = VideoTurns { playing = it }
    var playing by mutableStateOf<Any?>(null)
        private set

    /** Whether videos and GIFs play by themselves, as chosen in Settings. */
    var autoplay by mutableStateOf(true)

    /** Descriptions written for pictures posted without alt text, shown in the viewer as their own. */
    var generatedAlt: GeneratedAlt? = null
}

val LocalStage = staticCompositionLocalOf<Stage?> { null }

/**
 * Who posted pictures or a video and what they said, told under them once they're opened, with the post's own buttons, as
 * the web and the iOS app have it: a big picture leaves little of its post to tap. A post with all that's known of it, or
 * a quoted one, opened by its address, with no counts to show.
 */
@Stable
class MediaPost(
    /** The post itself, where it's known whole. */
    val post: PostView?,
    val uri: String,
    val author: ProfileBasic,
    /** Whether the post's moderation hides its author's picture. */
    val hidesAvatar: Boolean,
    /** What they said with them. */
    val text: String,
    /** Opened on the post's own page, which opening it goes back to. */
    val here: Boolean,
    val actions: PostActions,
    val interactions: Interactions?,
) {
    /** Its conversation, over the page in front. */
    fun open() {
        if (post != null) actions.openThread(post) else actions.model.push(Route.Thread(uri), titled(author.name, text, null), author.avatar)
    }

    companion object {
        fun of(post: PostView, hidesAvatar: Boolean, actions: PostActions, interactions: Interactions, here: Boolean = false) =
            MediaPost(post, post.uri, post.author, hidesAvatar, post.record.text.trim(), here, actions, interactions)

        fun of(quoted: Embed.QuotedPost, hidesAvatar: Boolean, actions: PostActions) =
            MediaPost(null, quoted.uri, quoted.author, hidesAvatar, quoted.record.text.trim(), here = false, actions, interactions = null)
    }
}

/** The post the pictures or video here are in, told under them once they're opened (see [MediaPost]). */
val LocalMediaPost = staticCompositionLocalOf<MediaPost?> { null }

/**
 * Why what's opened is covered, as its post covers it, and whether it's been shown: where it was opened from follows,
 * uncovered with it, and covered again with it.
 */
class MediaCover(val label: String, val shown: MutableState<Boolean>)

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
 * How much of a video's loaded ahead, as the iOS app has it: half a minute of one that's watched, or has played a while in
 * its post; a few seconds before that, as most in a feed are scrolled past.
 */
@OptIn(UnstableApi::class)
class LoadAhead : DefaultLoadControl() {
    /** Whether it's full screen, or heard. */
    @Volatile
    var watched = false
    private var played = 0L

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        played = maxOf(played, parameters.playbackPositionUs)
        val seconds = if (watched || played > 5_000_000) 30 else if (played > 1_000_000) 10 else 4
        return parameters.bufferedDurationUs < seconds * 1_000_000L && super.shouldContinueLoading(parameters)
    }
}

/** Plays it, or plays it on: made ready again first, if it had given up on a connection that's back. */
private fun Player.start() {
    if (playbackState == Player.STATE_IDLE) prepare()
    play()
}

/** Whether what's loaded is paid for by how much it is: mobile data, or someone's hotspot. */
internal fun Context.isMetered(): Boolean = getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true

/**
 * A player for something in a post, silent and looping: one that fails partway through is made ready again, with
 * software decoders first if it was the decoder that failed, a couple of times at most.
 */
@OptIn(UnstableApi::class)
private fun loopingPlayer(context: Context, item: MediaItem, ahead: LoadAhead): ExoPlayer {
    val renderers = DefaultRenderersFactory(context).setMediaCodecSelector(Decoders.selector).setEnableDecoderFallback(true)
    // Started on its sharpest stream, as the iOS app starts them, rather than the smallest a cautious guess at the
    // connection would pick: what's measured as it plays then steps it down, if it needs to.
    val meter = DefaultBandwidthMeter.Builder(context).setInitialBitrateEstimate(SHARPEST_FIRST).build()
    return ExoPlayer.Builder(context, renderers).setBandwidthMeter(meter).setLoadControl(ahead).build().apply {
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

/**
 * A video's sound turned on or off. On, it's heard as anything else is: whatever was playing gives way to it, and it stops
 * for a call, or as the headphones come out. Silent, it leaves your music be.
 */
@OptIn(UnstableApi::class)
private fun ExoPlayer.sound(on: Boolean) {
    setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), on)
    setHandleAudioBecomingNoisy(on)
    volume = if (on) 1f else 0f
}

/**
 * How long something has to stay on the page before a player's made for it: a feed flung past dozens of videos needn't make
 * one, and let it go, for each.
 */
private const val SETTLED = 150L

/** Whether it's been on the page a moment (see [SETTLED]). */
@Composable
private fun settled(what: Any): Boolean {
    var settled by remember(what) { mutableStateOf(false) }
    LaunchedEffect(what) {
        delay(SETTLED)
        settled = true
    }
    return settled
}

/** Whether videos and GIFs play by themselves: not where the phone's set to take animations away. */
private fun autoplays(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f

/** The same, and as chosen in Settings. */
@Composable
internal fun playByThemselves(): Boolean {
    val context = LocalContext.current
    return remember { autoplays(context) } && LocalStage.current?.autoplay != false
}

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
    // Put away, as the page under it is by then: it may have gone dark meanwhile.
    val dark by rememberUpdatedState(Parfait.colors.dark)
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        bars?.isAppearanceLightStatusBars = false
        bars?.isAppearanceLightNavigationBars = false
        onDispose {
            bars?.isAppearanceLightStatusBars = !dark
            bars?.isAppearanceLightNavigationBars = !dark
        }
    }
    key(opened) {
        when (opened) {
            is Stage.Opened.Pictures -> PictureViewer(stage, opened)
            is Stage.Opened.Video -> VideoFull(stage, opened)
            is Stage.Opened.Gallery -> GalleryViewer(stage, opened)
        }
    }
}

/** Something done with what's opened, held. */
private class Hold(val icon: ImageVector, val name: String, val act: () -> Unit)

/** Said over what's opened, briefly, where the page's own notices would be under it. */
private class Told {
    var words by mutableStateOf<String?>(null)
}

/** Says how something done with what's opened went: over it, or on the page once it's been put away. */
private fun Stage.sayer(opened: Stage.Opened, told: Told): (String) -> Unit =
    { words -> if (this.opened === opened) told.words = words else opened.from?.actions?.say?.invoke(words) }

/** Does something with what's opened, carried on if it's put away meanwhile, as a large one takes a while. */
private fun Stage.Opened.act(scope: CoroutineScope, work: suspend () -> Unit) {
    val model = from?.actions?.model
    if (model != null) model.act(work) else scope.launch { work() }
}

/**
 * What's opened out of a post, as the web and the iOS app have it, pictures and videos alike: it grows out of its place on
 * the page onto black, cropped as it's shown there and opening out to the whole of it, and goes back into it; pulled down,
 * it follows the finger, smaller the further it goes, and let go far enough, goes back. Over it, a way to close it at the
 * top, and beside that which of several pictures this is; at the foot, what's said of it, the post it's from with that
 * post's own buttons, and whatever's under them (a video's controls). A tap clears all that, the phone's bars with it;
 * held, what can be done with it itself. Its post's reply button brings the conversation up in a sheet under it, which
 * it shrinks to fit above.
 * Covered where its post covers it: blurred under why until a tap shows it, with a way to cover it again.
 *
 * What's open is drawn by `media`, in one place whether it's flying or at rest, so nothing playing in it starts again: given
 * the frame it fills while it flies (nothing at rest), the room it has at rest, and what a tap and a hold on it do.
 */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaViewer(
    stage: Stage,
    opened: Stage.Opened,
    /** The one in front's shape, width over height, and its place on the page, by its address there. */
    ratio: Double?,
    place: String?,
    /** Whether a pull takes it away just now: not while a picture's looked at closer. */
    pullable: Boolean,
    told: Told,
    /** What's done with it held: nothing, and holding it does nothing. */
    holds: List<Hold>,
    media: @Composable (flight: Modifier?, room: Rect, tapped: () -> Unit, held: (Offset) -> Unit) -> Unit,
    above: @Composable () -> Unit,
    below: @Composable () -> Unit,
    /** Which of several pictures this is, and how to go to another: in the bar at the top. */
    among: ViewerPlace? = null,
    /** Why it's covered is said over each by `media` itself. */
    veils: Boolean = false,
    /** The post's conversation, brought up under it from its reply button. */
    conversation: MutableState<ThreadState?> = remember { mutableStateOf(null) },
) {
    val from = opened.from
    val cover = opened.cover
    val veiled = cover != null && !cover.shown.value
    val progress = remember { Animatable(0f) }
    // How far it's pulled down, kept as it's dragged, so it's read as it is when let go.
    var pulled by remember { mutableFloatStateOf(0f) }
    var closing by remember { mutableStateOf(false) }
    // Gone somewhere else from it: faded where it is, rather than back into a page that's now under another.
    var fades by remember { mutableStateOf(false) }
    var chrome by remember { mutableStateOf(true) }
    var thread by conversation
    var holding by remember { mutableStateOf<Offset?>(null) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val placeNow by rememberUpdatedState(place)
    val canPull by rememberUpdatedState(pullable)
    val sheet = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded))
    val scaffold = rememberBottomSheetScaffoldState(sheet)
    LaunchedEffect(told.words) {
        if (told.words != null) {
            delay(2200)
            told.words = null
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screen = Rect(0f, 0f, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val statusTop = WindowInsets.statusBars.getTop(density).toFloat()
        val navBottom = WindowInsets.navigationBars.getBottom(density)
        val peek = screen.height * 0.55f
        // All of it up, its top clear of the clock: what's in it as tall as that, less its handle (Material's, 48 tall).
        val sheetHeight = screen.height - statusTop - with(density) { 48.dp.toPx() }
        // How much of the screen the conversation takes from the foot, up to a little over half: what's open fits in
        // what's left. Pulled up past that, it keeps that room and goes under it.
        val sheetTop = if (thread != null) runCatching { sheet.requireOffset() }.getOrNull() else null
        val covered = sheetTop?.let { (screen.height - it).coerceIn(0f, peek) } ?: 0f
        val room = if (thread != null) Rect(0f, statusTop, screen.width, (screen.height - covered).coerceAtLeast(statusTop + 1f)) else screen

        fun source(): Rect? = placeNow?.takeIf { !fades }?.let { stage.places[it] }?.takeIf { it.width > 1 && it.height > 1 && it.overlaps(screen) }

        fun close() {
            if (closing) return
            closing = true
            stage.away = placeNow.takeIf { !fades }
            scope.launch {
                progress.animateTo(0f, tween(if (fades) 200 else 260, easing = FastOutSlowInEasing))
                stage.away = null
                stage.opened = null
            }
        }

        /** Somewhere else opened at once, under it, which it fades out over. */
        fun leave(open: () -> Unit) {
            fades = true
            open()
            close()
        }

        // Asked of what's in front as it is then: in a gallery, it's another from one swipe to the next.
        fun isVeiled() = opened.cover?.shown?.value == false

        fun reveal(now: Boolean) {
            opened.cover?.shown?.value = now
        }

        /** The conversation up: put away, what's open whole again. Otherwise, everything over it cleared, or back. */
        fun tapped() {
            if (thread != null) {
                scope.launch { sheet.hide() }
                return
            }
            if (isVeiled()) return reveal(true)
            chrome = !chrome
        }

        fun held(at: Offset) {
            if (holds.isEmpty() || isVeiled()) return
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            holding = at
        }

        LaunchedEffect(Unit) {
            stage.away = place
            progress.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
            stage.away = null
        }
        // Up from its reply button: a little over half the screen, to be pulled up to all of it, or put away.
        LaunchedEffect(thread) { if (thread != null) sheet.partialExpand() }
        LaunchedEffect(sheet) { snapshotFlow { sheet.currentValue }.collect { if (it == SheetValue.Hidden) thread = null } }
        // Gone somewhere from the conversation (a reply, someone's profile, writing back): put away at once, where it went
        // in front, as on the web and the iOS app.
        val front = from?.actions?.model?.tabs?.activeTab?.current?.id
        val startedOn = remember { front }
        LaunchedEffect(front) { if (front != startedOn) leave {} }
        BackHandler { if (thread != null) scope.launch { sheet.hide() } else close() }

        // The phone's bars away with everything else over it, as a tap clears it, and back with it.
        val view = LocalView.current
        val bare = !chrome && thread == null
        DisposableEffect(bare) {
            val window = (view.context as? Activity)?.window
            val bars = window?.let { WindowCompat.getInsetsController(it, view) }
            if (bare) {
                bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                bars?.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                bars?.show(WindowInsetsCompat.Type.systemBars())
            }
            onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()) }
        }

        // How far it's pulled of all the way: read as it's drawn, not each time it's moved, so nothing's laid out again for it.
        fun pull() = (abs(pulled) / (screen.height * 0.5f)).coerceIn(0f, 1f)
        fun shrink() = 1f - pull() * 0.35f
        val flying by remember { derivedStateOf { progress.value < 1f || closing } }
        val still by remember(screen) { derivedStateOf { pull() < 0.05f } }

        BottomSheetScaffold(
            sheetContent = {
                Box(Modifier.fillMaxWidth().height(with(density) { sheetHeight.toDp() })) {
                    val state = thread
                    val interactions = from?.interactions
                    if (state != null && from != null && interactions != null) {
                        // What's under the screen's foot while it's only partly up, kept clear for the list to end above.
                        val under = if (sheet.currentValue == SheetValue.Expanded) 0f else screen.height - statusTop - peek
                        ViewerThread(state, from, interactions, with(density) { (under.roundToInt() + navBottom).toDp() }.value.roundToInt(), ::leave)
                    }
                }
            },
            scaffoldState = scaffold,
            sheetPeekHeight = with(density) { peek.toDp() },
            sheetContainerColor = Parfait.colors.paper,
            containerColor = Color.Transparent,
            contentColor = Color.White,
            sheetShadowElevation = 0.dp,
        ) {
            // The pull's taken around it all, so the finger's measured against the screen, not the picture, and it can start on
            // the words over it too.
            Box(
                Modifier
                    .fillMaxSize()
                .pointerInput(Unit) {
                    val tracker = VelocityTracker()
                    var pulling = false
                    detectVerticalDragGestures(
                        onDragStart = {
                            tracker.resetTracking()
                            pulling = canPull && progress.value == 1f && thread == null
                        },
                        onDragEnd = {
                            if (!pulling) return@detectVerticalDragGestures
                            val speed = tracker.calculateVelocity().y
                            if (abs(pulled) > screen.height * 0.12f || abs(speed) > 1600f) close()
                            else scope.launch { animate(pulled, 0f, animationSpec = tween(200)) { now, _ -> pulled = now } }
                        },
                        onDragCancel = { scope.launch { animate(pulled, 0f, animationSpec = tween(200)) { now, _ -> pulled = now } } },
                    ) { change, dy ->
                        if (!pulling) return@detectVerticalDragGestures
                        tracker.addPosition(change.uptimeMillis, change.position)
                        change.consume()
                        pulled += dy
                    }
                },
            ) {
                Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = progress.value * (1f - pull() * 0.85f)) })
                // What's open, flying or at rest, following any pull.
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (!flying) {
                                translationY = pulled
                                scaleX = shrink()
                                scaleY = shrink()
                            }
                        },
                ) {
                    // On its way out of its place or back into it: a frame that moves from its place to where it rests,
                    // what's open filling it, cropped to it as it goes, its corners squaring as it comes.
                    val flight = if (!flying) null else {
                        val at = progress.value
                        val shrink = shrink()
                        val rest = fitted(ratio, room).let { rect ->
                            Rect(
                                Offset(rect.center.x - rect.width * shrink / 2, rect.center.y - rect.height * shrink / 2 + pulled),
                                Size(rect.width * shrink, rect.height * shrink),
                            )
                        }
                        val start = source()
                        Modifier.at(if (start != null) lerp(start, rest, at) else rest)
                            .clip(RoundedCornerShape(((1f - at) * 12f).dp))
                            .graphicsLayer { alpha = if (start != null) 1f else at }
                    }
                    CompositionLocalProvider(LocalMediaVeiled provides veiled) {
                        media(flight, room, ::tapped, ::held)
                    }
                }
                // Blurred past making out, why over it, as a post covers it: a tap on what's open shows it.
                if (veiled && !flying && !veils) Veil(cover.label, Modifier.at(room))
                // Held: what can be done with it, by the finger.
                holding?.let { spot ->
                    Box(Modifier.offset { (room.topLeft + spot).round() }.size(1.dp)) {
                        OnDark {
                            Menu(true, { holding = null }) {
                                for (hold in holds) MenuRow(hold.icon, hold.name) { holding = null; hold.act() }
                            }
                        }
                    }
                }
                AnimatedVisibility(chrome && thread == null && !flying && still, Modifier.fillMaxSize(), enter = fadeIn(), exit = fadeOut()) {
                    OnDark {
                        Box(Modifier.fillMaxSize()) {
                            // Centred on the screen, whichever buttons are beside it.
                            if (among != null) {
                                Box(Modifier.fillMaxWidth().statusBarsPadding().padding(vertical = 8.dp).height(44.dp), contentAlignment = Alignment.Center) {
                                    ViewerPills(among)
                                }
                            }
                            Row(
                                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ViewerButton(Icons.Close, "Close", ::close)
                                Spacer(Modifier.weight(1f))
                                // Shown from under its cover: covered again, as a post's is.
                                if (cover != null && !veiled) {
                                    Row(
                                        Modifier.heightIn(min = 44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
                                            .clickable(onClickLabel = "Hide again") { reveal(false) }.padding(horizontal = 14.dp),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Hide, null, Modifier.size(14.dp), tint = Color.White)
                                        Text("Hide", style = MaterialTheme.typography.labelLarge, color = Color.White)
                                    }
                                }
                            }
                            Column(
                                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                    // The words over what's open still read where it reaches them: darkened under them, more the
                                    // lower they are, nearly black by the first of them: over a screenshot, it's words on words.
                                    .drawBehind {
                                        val reach = 64.dp.toPx()
                                        drawRect(
                                            Brush.verticalGradient(
                                                0f to Color.Black.copy(alpha = 0f), 0.25f to Color.Black.copy(alpha = 0.8f), 1f to Color.Black.copy(alpha = 0.9f),
                                                startY = -reach, endY = size.height,
                                            ),
                                            topLeft = Offset(0f, -reach), size = Size(size.width, size.height + reach),
                                        )
                                    }
                                    .navigationBarsPadding().padding(bottom = 4.dp),
                            ) {
                                // Not while it's covered: what's said of it may say what's covered.
                                // A tap on it is one on what's open: words that can be held to copy them would keep it.
                                if (!veiled) Box(Modifier.pointerInput(Unit) { detectTapGestures(onTap = { tapped() }) }) { above() }
                                // Another post's, none of it taken for a change to the last one's.
                                if (from != null) key(from.uri) {
                                    ViewerPost(
                                        from, Modifier.padding(top = 8.dp),
                                        // Opened from its own page: back to it.
                                        open = { if (from.here) close() else leave { from.open() } },
                                        openProfile = { leave { from.actions.openProfile(from.author) } },
                                        reply = {
                                            val post = from.post
                                            if (post != null && from.interactions != null) thread = ThreadState(post.uri, preview = post) else leave { from.open() }
                                        },
                                        quote = { post -> leave { from.actions.onQuote(post) } },
                                    )
                                }
                                // Last, at the foot, so they stay put however long the words above run.
                                below()
                            }
                        }
                    }
                }
                told.words?.let {
                    Text(
                        it,
                        Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyMedium, color = Color.White,
                    )
                }
            }
        }
    }
}

/** Why what's open is covered, in the middle of its room, and that a tap shows it. */
@Composable
private fun Veil(why: String, modifier: Modifier) {
    Row(
        modifier.wrapContentSize().background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Hide, null, Modifier.size(14.dp), tint = Color.White.copy(alpha = 0.8f))
        Text(why, style = MaterialTheme.typography.bodyMedium, color = Color.White)
        Text("Show", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = Color.White)
    }
}

/** Which of a post's pictures is open, how many there are, and how to go to another. */
private class ViewerPlace(val at: Int, val of: Int, val go: (Int) -> Unit)

/**
 * Which of a post's pictures is open, in the viewer's top bar, as a strip of them in a post says it and as the iOS app
 * has it: a pill each, the one shown lit and longer, a tap on one to go there. On the shade its buttons are on, so they
 * read over a bright picture.
 */
@Composable
private fun ViewerPills(place: ViewerPlace) {
    Row(
        Modifier.height(28.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(place.of) { index ->
            Pill(index == place.at, Color.White, Color.White.copy(alpha = 0.3f), "Image ${index + 1} of ${place.of}", Modifier.fillMaxHeight()) {
                place.go(index)
            }
        }
    }
}

/** A round button over what's open. */
@Composable
private fun ViewerButton(icon: ImageVector, label: String, act: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)).clickable(onClickLabel = label, onClick = act),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(22.dp), tint = Color.White) }
}

/**
 * The post a picture or video is from, at the foot of the viewer, as the web and the iOS app have it: who, a couple of
 * lines of what they said, and its buttons. Who they are opens their profile; the rest of it, the post.
 */
@Composable
private fun ViewerPost(
    from: MediaPost, modifier: Modifier, open: () -> Unit, openProfile: () -> Unit, reply: () -> Unit, quote: (PostView) -> Unit,
) {
    val type = MaterialTheme.typography
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(
            Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null, onClickLabel = "Open post", onClick = open),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // On one line, as in a post's row: the picture keeps the room. The name first, the handle in what's left.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Open their profile", onClick = openProfile),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(from.author.avatar, 26, from.hidesAvatar, name = from.author.name)
                    Spacer(Modifier.width(8.dp))
                    Text(from.author.called, style = type.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (from.author.givenName != null) Text(
                    "@${from.author.handle}", Modifier.weight(1f, fill = false).padding(start = 5.dp), style = type.bodyMedium, color = Color.White.copy(alpha = 0.65f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (from.text.isNotEmpty()) Text(from.text, style = type.bodyMedium, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        val post = from.post
        val interactions = from.interactions
        if (post != null && interactions != null) ViewerCounts(post, from.actions, interactions, reply, quote, Modifier.padding(top = 4.dp))
    }
}

/**
 * The post's buttons over its pictures or video, as under it: replies, reposts and likes with their counts, then saving it
 * and sharing its link; what's open itself is shared by holding it.
 */
@Composable
private fun ViewerCounts(post: PostView, actions: PostActions, interactions: Interactions, reply: () -> Unit, quote: (PostView) -> Unit, modifier: Modifier) {
    val colors = Parfait.colors
    val account = actions.account
    val context = LocalContext.current
    val done = interactions.of(post)
    val guest = account.isGuest
    val haptics = LocalHapticFeedback.current
    fun felt(on: Boolean) = haptics.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
    val closed = post.viewer?.replyDisabled == true
    Row(modifier.fillMaxWidth().bleed(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Row(Modifier.widthIn(max = (3 * 92).dp).fillMaxWidth()) {
                Count(Icons.Comment, interactions.replyCount(post), Modifier.weight(1f).alpha(if (closed) 0.4f else 1f), enabled = !closed, label = "Reply") { reply() }
                var choosing by remember { mutableStateOf(false) }
                Box(Modifier.weight(1f)) {
                    Count(Icons.Repost, done.repostCount, Modifier, on = done.repost != null, enabled = !guest, label = "Repost or quote", lit = "Reposted") { choosing = true }
                    Menu(choosing, { choosing = false }) {
                        DropdownMenuItem(
                            { MenuText(if (done.repost != null) "Undo repost" else "Repost") },
                            {
                                choosing = false
                                felt(done.repost == null)
                                actions.model.act { interactions.toggleRepost(post, account) }
                            },
                            leadingIcon = { Icon(Icons.Repost, null, Modifier.size(20.dp), tint = colors.muted) },
                        )
                        DropdownMenuItem(
                            { MenuText(if (post.viewer?.embeddingDisabled == true) "Quotes are off" else "Quote") },
                            { choosing = false; quote(post) },
                            enabled = post.viewer?.embeddingDisabled != true,
                            leadingIcon = { Icon(Icons.Quote, null, Modifier.size(20.dp), tint = colors.muted) },
                        )
                    }
                }
                Count(
                    Icons.Like, done.likeCount + OthersLikes.change(post, account.did), Modifier.weight(1f),
                    on = done.like != null, enabled = !guest, label = "Like", lit = "Liked", filled = Icons.LikeFilled, flourish = Flourish.LIKE,
                ) {
                    felt(done.like == null)
                    actions.model.act { interactions.toggleLike(post, account) }
                }
            }
        }
        // At the far end, as under a post.
        if (!guest) {
            val saved = done.bookmarked
            Box(
                Modifier.clip(CircleShape).clickable(onClickLabel = if (saved) "Remove from Saved" else "Save post") {
                    felt(!saved)
                    actions.model.act { interactions.toggleBookmark(post, account, actions.say) }
                }.padding(8.dp),
            ) {
                PouredSign(
                    Icons.Bookmark, Icons.BookmarkFilled, saved, if (saved) "Saved" else "Save post", tint = if (saved) colors.gold else colors.faint,
                    modifier = Modifier.size(18.dp).flourish(Flourish.BOOKMARK, saved), fromTop = true,
                )
            }
        }
        WebLink.post(post.uri)?.let { link ->
            Box(
                Modifier.clip(CircleShape).clickable(onClickLabel = "Share post") {
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), null))
                }.padding(8.dp),
            ) { Icon(Icons.Share, "Share post", Modifier.size(18.dp), tint = colors.faint) }
        }
    }
}

/**
 * A post's conversation in a sheet under its pictures or video, as its page shows it but for them, right above it. What's
 * opened from it (a reply, someone's profile) opens over the page in front, the viewer put away; replying or quoting opens
 * the post's page to write it.
 */
@Composable
private fun ViewerThread(state: ThreadState, from: MediaPost, interactions: Interactions, bottom: Int, leave: (() -> Unit) -> Unit) {
    val base = from.actions
    val actions = remember(base) {
        PostActions(
            base.model, base.account,
            onReply = { post -> leave { base.openThread(post); base.onReply(post) } },
            onQuote = { post -> leave { base.onQuote(post) } },
            onMenu = base.onMenu, say = base.say, outside = base.outside, likeAs = base.likeAs, twoShown = base.twoShown,
        )
    }
    // No bar under it for its sections' row to stand over, nor a new post's button beside that.
    CompositionLocalProvider(LocalPageTop provides 0.dp, LocalOpenPostHidesEmbed provides true, LocalBarAside provides true) {
        ThreadScreen(state, actions, interactions, bottom)
    }
}

/**
 * A post's pictures, opened, as the web and the iOS app open them (see [MediaViewer]): swiped between, pinched or double
 * tapped to look closer. What its author said one shows is over its post, or one written for whoever's looking; which of
 * them it is, under it. Held, it's saved or shared.
 */
@Composable
private fun PictureViewer(stage: Stage, opened: Stage.Opened.Pictures) {
    val images = opened.images
    val pager = rememberPagerState(initialPage = opened.start) { images.size }
    val closeness = remember { images.map { Closeness() } }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val told = remember { Told() }
    val say = remember(opened) { stage.sayer(opened, told) }
    val current = pager.currentPage
    val zoomed by remember { derivedStateOf { closeness[pager.currentPage].isZoomed } }
    // Gone from, one looked at closer is its own size again when it's next come to.
    LaunchedEffect(pager.settledPage) { closeness.forEachIndexed { index, it -> if (index != pager.settledPage) it.reset() } }
    MediaViewer(
        stage, opened, images[current].aspectRatio?.ratio, opened.places.getOrNull(current), pullable = !zoomed, told,
        holds = listOf(
            Hold(Icons.Download, "Save image") { images[pager.currentPage].fullsize.let { url -> opened.act(scope) { savePicture(context.applicationContext, url, say) } } },
            Hold(Icons.Share, "Share image") { scope.launch { sharePicture(context, images[pager.currentPage].fullsize, say) } },
        ),
        media = { flight, room, tapped, held ->
            // At rest: the pictures, swiped between. Made ready behind the one flying, so the whole of it's there sooner.
            HorizontalPager(
                state = pager,
                modifier = Modifier.at(room).graphicsLayer { alpha = if (flight != null) 0f else 1f },
                userScrollEnabled = !zoomed,
                beyondViewportPageCount = 1,
            ) { index ->
                ZoomablePicture(images[index], closeness[index], room.size, onTap = tapped, onHold = held)
            }
            if (flight != null) {
                val veiled = LocalMediaVeiled.current
                AsyncImage(images[current].thumb, null, flight.then(if (veiled) Modifier.unseen(40.dp) else Modifier), contentScale = ContentScale.Crop)
            }
        },
        above = {
            // Swiped between from here too, as over the pictures themselves.
            Box(
                Modifier.fillMaxWidth().scrollable(
                    pager, Orientation.Horizontal, enabled = !zoomed && images.size > 1,
                    reverseDirection = LocalLayoutDirection.current == LayoutDirection.Ltr, flingBehavior = PagerDefaults.flingBehavior(pager),
                ),
            ) {
                PictureCaption(images, current, opened.post, stage.generatedAlt) { work -> opened.act(scope, work) }
            }
        },
        below = {},
        // Which of them this is, at the top, a pill tapped sliding along to it.
        among = if (images.size < 2) null else ViewerPlace(current, images.size) { to ->
            scope.launch { pager.animateScrollToPage(to, animationSpec = tween(340, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))) }
        },
    )
}

/** What the picture in front shows, in words: its own, or one written for whoever's looking, quietly in its place. */
@Composable
private fun PictureCaption(images: List<Embed.Image>, current: Int, post: String?, generated: GeneratedAlt?, act: (suspend () -> Unit) -> Unit) {
    val alt = images[current].alt
    val written = generated?.text(post, current)
    if (alt.isBlank() && written == null && (post == null || generated == null)) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when {
            alt.isNotBlank() -> key(current) { Description(alt) }
            written != null -> {
                key(current) { Description(written) }
                Text("Generated by parfait", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.6f))
            }
            post != null && generated != null -> {
                val asking = generated.isAsking(post, current)
                Text(
                    when {
                        asking -> "Generating…"
                        generated.hasFailed(post, current) -> "Couldn't generate alt text. Try again"
                        else -> "Generate alt text"
                    },
                    Modifier.clickable(enabled = !asking) { act { generated.describe(post, current) } }.padding(vertical = 4.dp),
                    style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = if (asking) 0.4f else 0.7f),
                )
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
        Copyable {
            Text(
                text,
                Modifier.heightIn(max = 240.dp).then(if (open) Modifier.verticalScroll(rememberScrollState()) else Modifier),
                // A shade dimmer than what the post says, under it: the picture's words, not theirs.
                style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f),
                maxLines = if (open) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!open) more = it.hasVisualOverflow },
            )
        }
        if (more || open) {
            Text(
                if (open) "Less" else "More", Modifier.clickable { open = !open }.padding(vertical = 2.dp),
                style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.8f),
            )
        }
    }
}

/**
 * How closely a picture's looked at. Said in this one place, so what's drawn and whether it's swiped past or pulled away
 * can't come to differ.
 */
@Stable
private class Closeness {
    var scale by mutableFloatStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)

    /** The size a double tap's taking it to, until it's there. */
    var heading by mutableStateOf<Float?>(null)
        private set
    private var going: Job? = null

    /** Bigger than its own size, or about to be: at its own size as soon as it's on its way back there. */
    val isZoomed: Boolean get() = (heading ?: scale) > 1.01f

    fun goTo(target: Float, end: Offset, scope: CoroutineScope) {
        stop()
        heading = target
        val from = scale
        val start = offset
        going = scope.launch {
            animate(0f, 1f, animationSpec = tween(220, easing = FastOutSlowInEasing)) { t, _ ->
                scale = from + (target - from) * t
                offset = start + (end - start) * t
            }
            heading = null
        }
    }

    /** Left where it is, for fingers to take it from there. */
    fun stop() {
        going?.cancel()
        heading = null
    }

    fun reset() {
        stop()
        scale = 1f
        offset = Offset.Zero
    }
}

/**
 * One picture to look at closely: pinched, or double tapped, to look closer, and moved about while it's bigger than the
 * screen. At its own size, it takes no drag of one finger: that's for swiping to the next, or pulling it away.
 */
@Composable
private fun ZoomablePicture(image: Embed.Image, near: Closeness, screen: Size, onTap: () -> Unit, onHold: (Offset) -> Unit) {
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    // Under its cover: blurred past making out, and not looked at closer.
    val veiled = LocalMediaVeiled.current
    val veiledNow by rememberUpdatedState(veiled)
    val scope = rememberCoroutineScope()
    // As it is now, for the fingers below: turned sideways, or with the conversation up, it's another shape.
    val room by rememberUpdatedState(screen)

    fun middle() = Offset(room.width / 2, room.height / 2)

    fun clamped(at: Offset, size: Float): Offset {
        val fit = fitted(image.aspectRatio?.ratio, Rect(Offset.Zero, room))
        val x = max(0f, (fit.width * size - room.width) / 2)
        val y = max(0f, (fit.height * size - room.height) / 2)
        return Offset(at.x.coerceIn(-x, x), at.y.coerceIn(-y, y))
    }

    LaunchedEffect(screen) { near.offset = clamped(near.offset, near.scale) }

    Box(
        Modifier
            .fillMaxSize()
            // None of it over the one beside it.
            .clipToBounds()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        // One finger moves it about, but not while a double tap's taking it somewhere; two take over from that.
                        if (!veiledNow && (fingers > 1 || (fingers == 1 && near.heading == null && near.isZoomed))) {
                            near.stop()
                            val now = near.scale
                            val next = (now * event.calculateZoom()).coerceIn(1f, 5f)
                            val change = next / now
                            val centroid = event.calculateCentroid(useCurrent = false)
                            var moved = near.offset
                            if (centroid.isSpecified) moved = (centroid - middle()) * (1 - change) + moved * change
                            moved += event.calculatePan()
                            near.scale = next
                            near.offset = clamped(moved, next)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { at ->
                        when {
                            veiledNow -> tap()
                            near.isZoomed -> near.goTo(1f, Offset.Zero, scope)
                            else -> near.goTo(2.5f, clamped((at - middle()) * (1 - 2.5f), 2.5f), scope)
                        }
                    },
                    onTap = { tap() },
                    onLongPress = { hold(it) },
                )
            },
    ) {
        val context = LocalContext.current
        AsyncImage(
            // Whole, not made as small as the screen: zoomed in on, there's more of it to see.
            remember(image.fullsize) { ImageRequest.Builder(context).data(image.fullsize).size(coil3.size.Size.ORIGINAL).build() },
            image.alt.ifBlank { "Image" },
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = near.scale
                scaleY = near.scale
                translationX = near.offset.x
                translationY = near.offset.y
            }.then(if (veiled) Modifier.unseen(40.dp) { fitted(image.aspectRatio?.ratio, Rect(Offset.Zero, it)) } else Modifier),
            // The picture already shown small, until the whole of it's here.
            placeholder = rememberAsyncImagePainter(image.thumb),
            contentScale = ContentScale.Fit,
        )
    }
}

/** A picture's file, as it was posted: fetched for sharing or saving, rather than what's drawn on the screen. */
private suspend fun pictureBytes(url: String): ByteArray = LinkCard.picture(url) ?: error("Couldn't read it")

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
        say("Couldn't share the image")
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
        say("Image saved")
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        say("Couldn't save the image")
    }
}

/**
 * A post's video as it was posted, the file and not its stream, from its author's own server: into the phone's Movies, in
 * a folder of parfait's own, as the web downloads it and the iOS app saves it. Named as the web names it. Said as it
 * starts, as a large one takes a while, and once it's there.
 */
suspend fun saveVideo(context: Context, video: Embed.VideoView, say: (String) -> Unit) {
    say("Saving video…")
    var saved: Uri? = null
    val resolver = context.contentResolver
    try {
        val address = video.fileAddress()
        withContext(Dispatchers.IO) {
            Http.client.newCall(Request.Builder().url(address).build()).execute().use { response ->
                if (!response.isSuccessful) error("${response.code}")
                val kind = response.header("Content-Type")?.substringBefore(';')?.trim()?.takeIf { it.startsWith("video/") } ?: "video/mp4"
                val ending = MimeTypeMap.getSingleton().getExtensionFromMimeType(kind) ?: "mp4"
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
        say("Video saved")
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
 * A post's video, full screen, as the web and the iOS app have it (see [MediaViewer]): grown out of its place on the page,
 * playing on from where it was, sound on, with its own controls at the foot, under its post; put away, back into its place,
 * where it plays on silently. Covered where its post covers it: still, blurred, until it's shown. Held, it's saved.
 */
@OptIn(UnstableApi::class)
@Composable
private fun VideoFull(stage: Stage, opened: Stage.Opened.Video) {
    val held = opened.held
    val player = held.player
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val told = remember { Told() }
    val veiled = opened.cover?.shown?.value == false
    DisposableEffect(held) {
        held.full = true
        val wasOn = player.volume > 0f
        player.sound(true)
        onDispose {
            player.sound(wasOn)
            held.putDown()
        }
    }
    Watched(player, veiled)
    val video = opened.video
    fun save() = opened.act(scope) { saveVideo(context.applicationContext, video, stage.sayer(opened, told)) }
    val ratio = video.aspectRatio?.ratio ?: player.videoSize.takeIf { it.height > 0 }?.let { it.width.toDouble() / it.height }
    MediaViewer(
        stage, opened, ratio, opened.place, pullable = true, told,
        holds = listOf(Hold(Icons.Download, "Save video", ::save)),
        media = { flight, room, tapped, hold ->
            val rest = fitted(ratio, Rect(Offset.Zero, room.size)).translate(room.topLeft)
            // The one frame, flying or at rest, so what plays in it never starts again.
            VideoFrame(video, player, LocalMediaVeiled.current, (flight ?: Modifier.at(rest)).then(if (veiled) Modifier else Modifier.keepScreenOn()))
            if (flight == null) Touched(Modifier.at(room), tapped, hold)
        },
        above = { video.alt?.trim()?.takeIf { it.isNotEmpty() }?.let { Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { Description(it) } } },
        below = { VideoControls(player) },
    )
}

/**
 * Plays a video while it's looked at, full screen: still under its cover, and while the app's away; come back to, on from
 * there, unless it had been paused.
 */
@Composable
private fun Watched(player: Player, veiled: Boolean) {
    val resumed by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val here = resumed.isAtLeast(Lifecycle.State.RESUMED)
    var plays by remember { mutableStateOf(true) }
    LaunchedEffect(veiled, here) {
        when {
            veiled -> player.pause()
            here -> if (plays) player.start()
            else -> {
                plays = player.playWhenReady
                player.pause()
            }
        }
    }
}

/** What a video shows, filling its frame: its still, until there's more of it; blurred past making out under its cover. */
@OptIn(UnstableApi::class)
@Composable
private fun VideoFrame(video: Embed.VideoView, player: Player?, veiled: Boolean, modifier: Modifier) {
    Box(modifier) {
        if (veiled || player == null) {
            AsyncImage(video.thumbnail, null, Modifier.fillMaxSize().then(if (veiled) Modifier.unseen(40.dp) else Modifier), contentScale = ContentScale.Crop)
        } else {
            ContentFrame(
                player, Modifier.fillMaxSize(), surfaceType = SURFACE_TYPE_TEXTURE_VIEW, contentScale = ContentScale.Crop, keepContentOnReset = true,
            ) { AsyncImage(video.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
    }
}

/** Where a tap or a hold on a video is taken, over the whole of its room. */
@Composable
private fun Touched(modifier: Modifier, tapped: () -> Unit, held: (Offset) -> Unit) {
    val tap by rememberUpdatedState(tapped)
    val press by rememberUpdatedState(held)
    Box(modifier.pointerInput(Unit) { detectTapGestures(onTap = { tap() }, onLongPress = { press(it) }) })
}

/**
 * What's open of a gallery (see [Stage.Opened.Gallery]): each as it opens from a post, swiped between, its post, its words
 * and its controls changing with the one in front. A video plays once it's stayed on, not passed by; one looked at closer,
 * or with its post's conversation up, isn't swiped from.
 */
@Composable
private fun GalleryViewer(stage: Stage, opened: Stage.Opened.Gallery) {
    val items = opened.items
    val pager = rememberPagerState(initialPage = opened.at) { items.size }
    val closeness = remember { mutableMapOf<String, Closeness>() }
    fun near(item: Stage.Opened.Gallery.Item) = closeness.getOrPut(item.id) { Closeness() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val metered = remember { context.isMetered() }
    val told = remember { Told() }
    val say = remember(opened) { stage.sayer(opened, told) }
    val conversation = remember { mutableStateOf<ThreadState?>(null) }
    val front = opened.front
    val shows = front.shows
    val zoomed by remember { derivedStateOf { near(opened.front).isZoomed } }
    val swipes = !zoomed && conversation.value == null && items.size > 1
    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.collect { opened.at = it } }
    LaunchedEffect(pager.settledPage) {
        val at = pager.settledPage
        // Gone from, one looked at closer is its own size again when it's next come to.
        for ((id, it) in closeness) if (id != items[at].id) it.reset()
        fun ready(index: Int) {
            val item = items.getOrNull(index) ?: return
            val video = (item.shows as? MediaTile.Shows.Video)?.video ?: return
            opened.players.getOrPut(item.id) { viewerVideo(context, video).apply { full = true } }.player
        }
        // Those further off than either side of it let go of.
        val beside = (at - 1..at + 1).mapNotNullTo(mutableSetOf()) { items.getOrNull(it)?.id }
        for (id in opened.players.keys - beside) opened.players.remove(id)?.putDown()
        ready(at)
        // Those either side made ready after it, a few seconds of each: not where what's loaded is paid for.
        if (metered) return@LaunchedEffect
        delay(400)
        ready(at + 1)
        ready(at - 1)
    }
    DisposableEffect(Unit) { onDispose { opened.players.values.forEach { it.putDown() } } }
    val held = opened.players[front.id]
    if (held != null && pager.settledPage == opened.at) key(front.id) {
        DisposableEffect(Unit) {
            held.ahead.watched = true
            held.player.sound(!opened.silenced)
            onDispose {
                opened.silenced = held.player.volume == 0f
                held.ahead.watched = false
                held.player.pause()
            }
        }
        Watched(held.player, front.isCovered)
    }
    val images = (shows as? MediaTile.Shows.Picture)?.images
    val video = (shows as? MediaTile.Shows.Video)?.video
    MediaViewer(
        stage, opened, shows.ratio(held), front.place, pullable = !zoomed, told,
        holds = when (shows) {
            is MediaTile.Shows.Picture -> listOf(
                Hold(Icons.Download, "Save image") { opened.act(scope) { savePicture(context.applicationContext, shows.image.fullsize, say) } },
                Hold(Icons.Share, "Share image") { scope.launch { sharePicture(context, shows.image.fullsize, say) } },
            )
            is MediaTile.Shows.Video -> listOf(Hold(Icons.Download, "Save video") { opened.act(scope) { saveVideo(context.applicationContext, shows.video, say) } })
        },
        media = { flight, room, tapped, hold ->
            val across = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
            // The videos, under what's swiped and moved along with it: each in its one frame, flying or at rest, so what
            // plays in it never starts again.
            for (index in pager.currentPage - 1..pager.currentPage + 1) {
                val item = items.getOrNull(index) ?: continue
                val shown = item.shows as? MediaTile.Shows.Video ?: continue
                if (flight != null && index != opened.at) continue
                key(item.id) {
                    val player = opened.players[item.id]
                    val rest = fitted(shown.ratio(player), Rect(Offset.Zero, room.size)).translate(room.topLeft)
                    VideoFrame(
                        shown.video, player?.player, item.isCovered,
                        (flight ?: Modifier.at(rest).graphicsLayer {
                            translationX = pager.getOffsetDistanceInPages(index) * room.width * across
                            // None of it over the one beside it: a decoder's picture can be wider than what's to be seen of it.
                            clip = true
                        })
                            .then(if (index == opened.at && !item.isCovered) Modifier.keepScreenOn() else Modifier),
                    )
                }
            }
            HorizontalPager(
                state = pager,
                modifier = Modifier.at(room).graphicsLayer { alpha = if (flight != null) 0f else 1f },
                userScrollEnabled = swipes,
                beyondViewportPageCount = 1,
                key = { items[it].id },
            ) { index ->
                val item = items[index]
                // Each under its own cover: one swiped to is never seen before it's asked for.
                CompositionLocalProvider(LocalMediaVeiled provides item.isCovered) {
                    Box(Modifier.fillMaxSize()) {
                        when (val each = item.shows) {
                            is MediaTile.Shows.Picture -> ZoomablePicture(each.image, near(item), room.size, onTap = tapped, onHold = hold)
                            is MediaTile.Shows.Video -> Touched(Modifier.fillMaxSize(), tapped, hold)
                        }
                        if (item.isCovered) item.cover?.let { Veil(it.label, Modifier.fillMaxSize()) }
                    }
                }
            }
            if (flight != null && shows is MediaTile.Shows.Picture) {
                AsyncImage(
                    shows.image.thumb, null, flight.then(if (LocalMediaVeiled.current) Modifier.unseen(40.dp) else Modifier), contentScale = ContentScale.Crop,
                )
            }
        },
        above = {
            // Swiped between from here too, as over what's open itself.
            Box(
                Modifier.fillMaxWidth().scrollable(
                    pager, Orientation.Horizontal, enabled = swipes,
                    reverseDirection = LocalLayoutDirection.current == LayoutDirection.Ltr, flingBehavior = PagerDefaults.flingBehavior(pager),
                ),
            ) {
                key(front.id) {
                    if (images != null) PictureCaption(images, shows.index, front.from.uri, stage.generatedAlt) { work -> opened.act(scope, work) }
                    video?.alt?.trim()?.takeIf { it.isNotEmpty() }?.let { Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { Description(it) } }
                }
            }
        },
        below = { if (held != null) key(front.id) { VideoControls(held.player) } },
        // Which of its post's this is, where it has several.
        among = if (shows.count < 2) null else ViewerPlace(shows.index, shows.count) { to ->
            val page = opened.at - shows.index + to
            scope.launch { pager.animateScrollToPage(page, animationSpec = tween(340, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))) }
        },
        veils = true,
        conversation = conversation,
    )
}

/** Its shape, width over height: a video that doesn't say, its own once it's known. */
@OptIn(UnstableApi::class)
private fun MediaTile.Shows.ratio(held: HeldPlayer?): Double? = when (this) {
    is MediaTile.Shows.Picture -> image.aspectRatio?.ratio
    is MediaTile.Shows.Video -> video.aspectRatio?.ratio ?: held?.player?.videoSize?.takeIf { it.height > 0 }?.let { it.width.toDouble() / it.height }
}

/**
 * A video's own controls, full screen, as the iOS app has them: a line for how far along it is, dragged to move through it
 * and thicker while it's held; under it, pausing, how long's left, and its sound.
 */
@OptIn(UnstableApi::class)
@Composable
private fun VideoControls(player: ExoPlayer) {
    var paused by remember { mutableStateOf(!player.playWhenReady) }
    var muted by remember { mutableStateOf(player.volume == 0f) }
    var position by remember { mutableLongStateOf(player.currentPosition) }
    var length by remember { mutableLongStateOf(player.duration.coerceAtLeast(0)) }
    // Where it's being dragged to, from 0 to 1, while it is; whether it was playing when the drag began, to play on after.
    var dragging by remember { mutableStateOf<Float?>(null) }
    var wasPlaying by remember { mutableStateOf(false) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                paused = !playWhenReady
            }

            override fun onVolumeChanged(volume: Float) {
                muted = volume == 0f
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    // Read as it plays, a frame at a time while it does.
    LaunchedEffect(player, paused, dragging) {
        while (true) {
            position = player.currentPosition
            player.duration.takeIf { it > 0 }?.let { length = it }
            if (paused && dragging == null) break
            delay(33)
        }
    }
    val at = dragging ?: if (length > 0) (position.toFloat() / length).coerceIn(0f, 1f) else 0f
    val thick by animateDpAsState(if (dragging != null) 6.dp else 3.dp, label = "scrubber")

    fun seek(fraction: Float, exactly: Boolean) {
        player.setSeekParameters(if (exactly) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
        player.seekTo((fraction * length).toLong())
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Box(
            Modifier.fillMaxWidth().height(24.dp)
                .pointerInput(player) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        if (length <= 0) return@awaitEachGesture
                        fun fraction(x: Float) = (x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        wasPlaying = player.playWhenReady
                        player.pause()
                        dragging = fraction(down.position.x)
                        seek(dragging ?: 0f, exactly = false)
                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.positionChanged()) {
                                change.consume()
                                dragging = fraction(change.position.x)
                                seek(dragging ?: 0f, exactly = false)
                            }
                        } while (change.pressed)
                        seek(dragging ?: 0f, exactly = true)
                        dragging = null
                        if (wasPlaying) player.play()
                    }
                }
                .semantics {
                    contentDescription = "Position"
                    stateDescription = clock((at * length).toLong())
                    progressBarRangeInfo = ProgressBarRangeInfo(at, 0f..1f)
                    // Moved through by TalkBack too, a step at a time.
                    setProgress { to ->
                        seek(to.coerceIn(0f, 1f), exactly = true)
                        true
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(thick).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)))
            Box(Modifier.fillMaxWidth(at).height(thick).clip(CircleShape).background(Color.White))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = if (paused) "Play" else "Pause") {
                    if (paused) player.play() else player.pause()
                },
                contentAlignment = Alignment.CenterStart,
            ) { Icon(if (paused) Icons.Play else Icons.Pause, if (paused) "Play" else "Pause", Modifier.size(22.dp), tint = Color.White) }
            // How long's left, or, while it's dragged, from where it's dragged to.
            Text(
                "-" + clock(if (length > 0) (length * (1 - at)).toLong() else 0),
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = Color.White.copy(alpha = 0.8f),
            )
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = if (muted) "Turn sound on" else "Turn sound off") {
                    player.sound(muted)
                },
                contentAlignment = Alignment.CenterEnd,
            ) { Icon(if (muted) Icons.SoundOff else Icons.SoundOn, if (muted) "Sound off" else "Sound on", Modifier.size(22.dp), tint = Color.White) }
        }
    }
}

/**
 * A video opened from somewhere with no player of its own for it (the media wall's tiles): one made for the viewer, let go
 * of with it.
 */
@OptIn(UnstableApi::class)
fun viewerVideo(context: Context, video: Embed.VideoView): HeldPlayer =
    HeldPlayer { videoPlayer(context, video, it) }.apply { inPost = false }

@OptIn(UnstableApi::class)
private fun videoPlayer(context: Context, video: Embed.VideoView, ahead: LoadAhead): ExoPlayer =
    loopingPlayer(context, MediaItem.Builder().setUri(video.playlist).setMimeType(MimeTypes.APPLICATION_M3U8).build(), ahead)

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
    val held = remember(video.playlist) { HeldPlayer { videoPlayer(context, video, it) } }
    DisposableEffect(held) {
        onDispose {
            turns?.leave(me)
            held.inPost = false
            held.letGo()
        }
    }
    val full = (stage?.opened as? Stage.Opened.Video)?.held === held
    val from = LocalMediaPost.current
    val place = "video ${video.playlist}"
    var sound by remember { mutableStateOf(false) }
    val resumed by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val autoplay = playByThemselves()
    val middle = LocalWindowInfo.current.containerSize.height / 2f
    // Its sound turned on, it's to be played, whether or not they play by themselves.
    var asked by remember { mutableStateOf(false) }
    val plays = resumed.isAtLeast(Lifecycle.State.RESUMED) && (full || ((autoplay || asked) && stage?.playing == me))
    // Its page left for another, that one's take over at once.
    val leaving = LocalPageLeaving.current
    LaunchedEffect(leaving) { if (leaving) turns?.leave(me) }
    // Loaded ahead as it comes on the page, where it plays by itself; on mobile data, or where it waits to be played, only
    // once it is.
    val early = autoplay && !remember { context.isMetered() }
    var wanted by remember(held) { mutableStateOf(false) }
    LaunchedEffect(held, early, plays) { if (early || plays) wanted = true }
    val ready = settled(held) && wanted
    LaunchedEffect(plays, sound, ready, full) {
        held.ahead.watched = full || sound
        if (!ready) return@LaunchedEffect
        // Full screen, its sound is its own to turn on and off, and whether it plays (see VideoFull).
        if (full) return@LaunchedEffect
        held.player.sound(sound)
        if (plays) held.player.start() else held.player.pause()
    }
    // Stopped by a call, or the headphones coming out: on, silently, as it was before its sound was turned on.
    DisposableEffect(held, ready) {
        if (!ready) return@DisposableEffect onDispose { }
        val listener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                val stopped = reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS || reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
                if (!playWhenReady && stopped && !held.full) sound = false
            }

            override fun onPlayerError(error: PlaybackException) {
                // Given up on, not being made ready again (see [loopingPlayer]).
                if (held.player.playbackState == Player.STATE_IDLE && !held.full) turns?.cantPlay(me)
            }
        }
        held.player.addListener(listener)
        onDispose { held.player.removeListener(listener) }
    }
    val left by produceState<Long?>(null, held, ready) {
        while (ready) {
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
            // One that waits to be played has no turn to take. Full screen, it keeps its own, whatever the page does.
            .onScreen { fraction, at -> if (!full && !leaving) turns?.place(me, if (autoplay || asked) fraction else 0f, abs(at - middle)) }
            .then(if (plays && sound) Modifier.keepScreenOn() else Modifier)
            .semantics { contentDescription = video.alt?.takeIf { it.isNotBlank() } ?: "Video" }
            .clickable(onClickLabel = "Open full screen") {
                turns?.byHand(me)
                stage?.opened = Stage.Opened.Video(video, held, place = place, from = from)
            },
    ) {
        // Full screen has the picture meanwhile; back, it's drawn here again.
        if (!full && ready) {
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
                    if (sound) {
                        asked = true
                        turns?.byHand(me)
                    }
                },
            contentAlignment = Alignment.Center,
        ) { Icon(if (sound) Icons.SoundOn else Icons.SoundOff, if (sound) "Sound on" else "Sound off", Modifier.size(14.dp), tint = Color.White) }
    }
}

/** A GIF's lighter video version, looping and silent while it `plays`; its still until it's ready, loaded ahead if `early`. */
@OptIn(UnstableApi::class)
@Composable
private fun LoopingMovie(movie: String, plays: Boolean, early: Boolean, contentScale: ContentScale, still: @Composable () -> Unit) {
    val context = LocalContext.current
    val held = remember(movie) { HeldPlayer { loopingPlayer(context, MediaItem.fromUri(movie), it) } }
    DisposableEffect(held) {
        onDispose {
            held.inPost = false
            held.letGo()
        }
    }
    var wanted by remember(held) { mutableStateOf(false) }
    LaunchedEffect(held, early, plays) { if (early || plays) wanted = true }
    val ready = settled(held) && wanted
    LaunchedEffect(plays, ready) { if (ready) { if (plays) held.player.start() else held.player.pause() } }
    if (!ready) still() else ContentFrame(
        held.player, Modifier.fillMaxSize(), surfaceType = SURFACE_TYPE_TEXTURE_VIEW, contentScale = contentScale, keepContentOnReset = true,
    ) { still() }
}

/** A GIF chosen for a post, moving as it will there, as the iOS app has it; its still where things don't play by themselves. */
@Composable
internal fun DraftGif(gif: Draft.Gif, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
    val resumed by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val still = @Composable { AsyncImage(gif.still, null, Modifier.fillMaxSize(), contentScale = contentScale) }
    val movie = gif.video?.takeIf { playByThemselves() }
    Box(modifier.semantics { contentDescription = gif.alt.ifBlank { gif.title } }) {
        if (movie == null) still() else LoopingMovie(movie, plays = resumed.isAtLeast(Lifecycle.State.RESUMED), early = true, contentScale, still)
    }
}

/**
 * A GIF, as the iOS app has it: it plays by itself, looping and silent, while it's on screen, and stops when scrolled
 * away; a tap pauses or plays it. It's the GIF's lighter video version that plays; one with none is shown still.
 */
@Composable
fun GifPost(gif: Gif, ratio: Float, still: @Composable () -> Unit) {
    val movie = gif.video ?: return still()
    val context = LocalContext.current
    var shown by remember { mutableStateOf(false) }
    val byItself = playByThemselves()
    var paused by remember { mutableStateOf(!byItself) }
    val resumed by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val plays = shown && !paused && resumed.isAtLeast(Lifecycle.State.RESUMED)
    // Loaded ahead, or not, as a video is.
    val early = !paused && !remember { context.isMetered() }
    val colors = Parfait.colors
    Box(
        Modifier
            .heightIn(max = 480.dp)
            .aspectRatio(ratio)
            .clip(PostSize.corner)
            .background(colors.raised)
            .border(1.dp, colors.edge, PostSize.corner)
            .onScreen { fraction, _ -> shown = fraction >= 0.5f }
            .semantics { contentDescription = gif.alt.ifBlank { "GIF" } }
            .clickable(onClickLabel = if (plays) "Pause" else "Play") { paused = !paused },
    ) {
        LoopingMovie(movie, plays, early, ContentScale.Crop) {
            AsyncImage(gif.poster ?: gif.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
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
