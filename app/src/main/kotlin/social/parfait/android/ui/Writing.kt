package social.parfait.android.ui

import android.graphics.Bitmap
import android.graphics.Region
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.inputmethod.InputConnectionWrapper
import android.view.inspector.WindowInspector
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.then
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputSession
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import social.parfait.android.AccountContext
import social.parfait.android.AppModel
import social.parfait.kit.Compose
import social.parfait.kit.Draft
import social.parfait.kit.ImageLimits
import social.parfait.kit.LinkCard
import social.parfait.kit.LinkKind
import social.parfait.kit.Mentions
import social.parfait.kit.Moderation
import social.parfait.kit.PictureLink
import social.parfait.kit.PostInteraction
import social.parfait.kit.PostLanguages
import social.parfait.kit.PostView
import social.parfait.kit.ProfileBasic
import social.parfait.kit.RowOrder
import social.parfait.kit.Span
import social.parfait.kit.Trackers
import social.parfait.kit.VideoCaptions
import social.parfait.kit.of
import social.parfait.kit.quietly
import social.parfait.kit.saveDefaultInteraction
import social.parfait.kit.suggestPeople

/**
 * Web addresses put in at once (pasted, most likely) go in without their trackers, as the web and the iOS app put them in,
 * so the post and its card link to the page itself. Typing, a letter at a time, goes in as it is.
 */
private val untracking = InputTransformation {
    if (length - originalText.length <= 1) return@InputTransformation
    val now = toString()
    val clean = Trackers.untracked(now)
    if (clean == now) return@InputTransformation
    val caret = (selection.end - (now.length - clean.length)).coerceIn(0, clean.length)
    replace(0, length, clean)
    selection = TextRange(caret)
}

/** Words just put in at once, from the clipboard or a keyboard's own, and where: not typed out. */
@OptIn(ExperimentalFoundationApi::class)
private fun TextFieldBuffer.putAtOnce(): Pair<Span, String>? {
    if (changes.changeCount != 1) return null
    val place = changes.getRange(0).let { Span(it.start, it.end) }
    val put = toString().substring(place.start, place.end)
    if (put.length <= 1) return null
    // Typed on, by a keyboard that puts the whole word in again each time.
    val was = originalText.substring(changes.getOriginalRange(0).start, changes.getOriginalRange(0).end)
    if (was.isNotEmpty() && put.startsWith(was)) return null
    return place to put
}

/** A link to a picture put in by itself: not in the middle of a line, where it's meant as a link. */
private fun TextFieldBuffer.pictureLink(put: Pair<Span, String>): String? =
    PictureLink.of(put.second)?.takeUnless { PictureLink.isAmidWords(put.first, toString()) }

/** How a post being written is shown: its marks as the web and the iOS app show them, the words themselves unchanged. */
@Composable
fun rememberMarks(): OutputTransformation {
    val colors = Parfait.colors
    return remember(colors) {
        OutputTransformation {
            for ((span, mark) in Compose.marks(toString())) {
                val style = when (mark) {
                        Compose.Mark.LINKED -> SpanStyle(color = colors.goldInk)
                        Compose.Mark.FAINT -> SpanStyle(color = colors.faint)
                        Compose.Mark.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                        Compose.Mark.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                        Compose.Mark.STRUCK -> SpanStyle(textDecoration = TextDecoration.LineThrough)
                        Compose.Mark.CODE -> SpanStyle(fontFamily = FontFamily.Monospace, background = colors.raised)
                    Compose.Mark.SPOILER -> SpanStyle(background = colors.faint.copy(alpha = 0.35f))
                    // Underlined, dotted, under the field (see [dottedUnderline]): nothing on the words themselves.
                    Compose.Mark.TIME -> continue
                }
                addStyle(style, span.start, span.end)
            }
        }
    }
}

/** What's open over the writing bar, one at a time. */
private sealed interface Pending {
    data object Gif : Pending
    data object Drafts : Pending
    data class Describe(val part: String, val picture: String?) : Pending
    data class DescribeGif(val part: String) : Pending

    companion object {
        /** Describing what in a post has no description yet: its first such picture, else its GIF or its video. */
        fun describe(part: Draft): Pending =
            if (part.gif != null) DescribeGif(part.id) else Describe(part.id, part.undescribedPicture?.id)
    }
}

/**
 * Writing, as the iOS app has it: a card floating over the page in the bar's place, on top of the keyboard, for a new
 * post, a quote and a reply alike. Each of its posts a bubble, the words the bubble's whole width; tapped, a bubble is the
 * one typed in, ringed in gold, and the toolbar under them acts on it: pictures, a GIF, formatting behind Aa, + for the
 * next post (a thread), a warning, who may reply to a new post, and what it's written in. The bubbles grow to half the
 * room above the keyboard, then scroll. Over them, what's answered or quoted, tapped to go back to it; under them,
 * putting it away, as whom it goes, other drafts, and sending all of it. What's written is kept as it's typed: put away,
 * a reply's there when its post is replied to again, a new post in Drafts. Nothing in it, a swipe down puts it away too.
 */
@Composable
fun WritingBar(
    model: AppModel, account: AccountContext,
    /** Whose page it's written on: not always whom it goes as. */
    page: AccountContext,
    writing: Writing, showPost: (PostView) -> Unit, putAway: () -> Unit,
    /** Another draft picked, to carry on with in its place. */
    open: (Writing) -> Unit = {},
    /** Your other accounts it can go as instead, right where it is, what's written going with it. */
    others: List<AccountContext> = emptyList(),
    carryTo: (AccountContext) -> Unit = {},
    /** Why the account it's from can't reply, said where its errors are, with sending off. */
    cantReply: String? = null,
    modifier: Modifier = Modifier,
) {
    val id = remember(writing) { writing.draft ?: writing.replyTo?.let { Draft.replyId(it.uri) } ?: UUID.randomUUID().toString() }
    val post = writing.replyTo
    // Its draft made as its writer is, before anything's shown of it.
    val writer = remember(id, account.did) {
        model.changeDrafts {
            start(id, account.did, post?.let(Compose::replyRefs), writing.quote?.let { Draft.Quoted.of(it) })
            // Words shared with the app: what the new post starts with.
            writing.text?.let { shared -> if (drafts[id]?.text.isNullOrEmpty()) write(Trackers.untracked(shared), id) }
        }
        model.writer(id, account, post).also { if (writing.quote != null) it.quoting = writing.quote }
    }
    // What's typed, kept in the draft as typing rests: there to come back to.
    LaunchedEffect(writer) {
        snapshotFlow { writer.fields.mapValues { it.value.text.toString() } }.collect { writer.keep() }
    }
    DisposableEffect(writer) {
        writer.bars++
        onDispose { writer.bars-- }
    }
    // A link pasted that a picture's been put in for: said, and there to take back.
    val notices = LocalNotices.current
    val fromLink = writer.fromLink?.takeIf { from -> writer.draft(from.part)?.files?.contains(from.media) == true }
    DisposableEffect(fromLink) {
        val notice = fromLink?.let { from ->
            Notice(if (from.gif) "Added as a GIF" else "Added as an image", "Undo" to { writer.linkBack(from) }) {
                if (writer.fromLink == from) writer.fromLink = null
            }
        }
        notice?.let(notices::say)
        onDispose { notices.letGo(notice) }
    }
    val context = LocalContext.current
    val colors = Parfait.colors
    val density = LocalDensity.current
    val leftHanded = LocalLeftHanded.current
    var asking by remember { mutableStateOf<Pending?>(null) }
    var formatting by remember { mutableStateOf(false) }
    val picking = remember { Picking() }
    val pickPictures = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(ImageLimits.MAX_COUNT)) { picked ->
        writer.add(context, picked)
    }
    // Half the room above the keyboard, at most, for the bubbles.
    val room = LocalWindowInfo.current.containerSize.height - WindowInsets.ime.getBottom(density) - WindowInsets.statusBars.getTop(density)
    val most = with(density) { (room / 2).coerceAtLeast(0).toDp() }
    val away by rememberUpdatedState(putAway)
    val shape = RoundedCornerShape(26.dp)

    Column(
        modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 8.dp)
            // Swiped down with nothing in it: put away, as a sheet would be. Watched, not taken, so the fields and the
            // bubbles' scrolling still have it.
            .pointerInput(id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var moved = Offset.Zero
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        moved = change.position - down.position
                        if (!change.pressed) break
                    }
                    if (moved.y > 50.dp.toPx() && abs(moved.x) < moved.y && !model.hasSomething(id)) away()
                }
            }
            .shadow(16.dp, shape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.22f))
            .clip(shape)
            .background(colors.lifted)
            .border(1.dp, colors.rim, shape)
            .padding(top = 4.dp, bottom = 6.dp),
    ) {
        // What's answered or quoted, as the page under it can be anything once you've moved on: whose post, its first words.
        (post ?: writing.quote)?.let { about ->
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = "Show the post") { showPost(about) }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (post != null) Icons.Reply else Icons.Quote, null, Modifier.size(14.dp), tint = colors.faint)
                Spacer(Modifier.width(6.dp))
                PersonPicture(about.author, 16)
                Text("  ${about.author.called}", style = MaterialTheme.typography.labelLarge, color = colors.muted, maxLines = 1)
                Text(
                    about.record.text.replace(Regex("\\s+"), " ").takeIf { it.isNotBlank() }?.let { "  $it" } ?: "",
                    Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        } ?: Spacer(Modifier.height(6.dp))
        // Sent or thrown away, its draft's gone before this is: drawn as it was while it goes.
        val now = writer.parts
        val was = remember(writer) { arrayOf(now) }
        if (now.isNotEmpty()) was[0] = now
        val parts = was[0]
        // On its way, it's as it goes: nothing in it changed.
        LazyColumn(
            // What gives way where there's little room (a phone on its side, its keyboard up), the buttons whole under it.
            Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = maxOf(most, 132.dp)).still(writer.going),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(parts, key = { _, part -> part.id }) { index, part ->
                InterceptPlatformTextInput(picking) {
                    PartEditor(
                        writer, part, index, parts.size, account,
                        describe = { picture -> asking = Pending.Describe(part.id, picture) }, describeGif = { asking = Pending.DescribeGif(part.id) },
                    )
                }
            }
        }
        // On a phone on its side, its keyboard up, there's no room for people as well as the buttons: in their place, till one's picked.
        val tight = most < 110.dp
        var suggested by remember { mutableStateOf(false) }
        Suggestions(writer.field(writer.focused), writer.account, onlyPeople = tight) { suggested = it }
        if (tight && suggested) return@Column
        // The formatting in the tools' place, asked for, or once there are words picked out by hand to have it.
        val typedIn = writer.field(writer.focused)
        val picked = picking.byHand(typedIn)
        Crossfade(formatting || picked, animationSpec = tween(140), label = "tools") { formatted ->
            if (formatted) return@Crossfade FormatRow(typedIn) { formatting = false }
            Toolbar(
                writer, writing, account,
                format = { formatting = true },
                pickMedia = {
                    val draft = writer.draft(writer.focused)
                    val kind = if (draft != null && draft.images.isEmpty() && draft.video == null) ActivityResultContracts.PickVisualMedia.ImageAndVideo
                    else ActivityResultContracts.PickVisualMedia.ImageOnly
                    pickPictures.launch(PickVisualMediaRequest(kind))
                },
                pickGif = { asking = Pending.Gif },
                chooseLangs = { langs -> model.changeDrafts { update(id) { it.copy(langs = langs) } } },
                chooseGates = { interaction -> model.changeDrafts { update(id) { it.copy(interaction = interaction) } } },
                saveDefaultGates = { interaction ->
                    model.changeDrafts { update(id) { it.copy(interaction = interaction) } }
                    model.act {
                        try {
                            account.repo.saveDefaultInteraction(interaction)
                            model.refresh(account)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            writer.error = "Couldn't save your default for new posts"
                        }
                    }
                },
                modifier = Modifier.still(writer.going),
            )
        }
        writer.error?.let {
            Text(it, Modifier.padding(horizontal = 16.dp, vertical = 2.dp), style = MaterialTheme.typography.bodyMedium, color = colors.liveInk)
        } ?: cantReply?.let {
            Text(it, Modifier.padding(horizontal = 16.dp, vertical = 2.dp), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
        // Putting it away, as whom it goes, other drafts, and sending all of it; mirrored for a left hand, sending under the thumb.
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val close: @Composable () -> Unit = {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(colors.ink.copy(alpha = 0.06f))
                        .clickable(onClickLabel = if (post != null) "Close, keeping the reply for this post" else "Close, keeping it in Drafts", onClick = putAway),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Close, "Close", Modifier.size(18.dp), tint = colors.muted) }
            }
            // As whom it goes; with other accounts signed in, a way to write as one of them instead, or as the page's own
            // again, right here, what's written going with it. In what room the buttons leave, however long the handle.
            val who: @Composable () -> Unit = {
                var choosing by remember { mutableStateOf(false) }
                // Not while pictures are being made ready: they're put with it as who it's from now.
                val switchable = others.isNotEmpty() && !writer.going && !writer.preparingAny
                Box(Modifier.weight(1f), contentAlignment = if (leftHanded) Alignment.CenterEnd else Alignment.CenterStart) {
                    Row(
                        Modifier.clip(CircleShape)
                            .clickable(enabled = switchable, onClickLabel = "Switch account") { choosing = true }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(account.profile?.avatar, 22)
                        Text(
                            "  @${account.profile?.handle ?: account.name}", Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.bodySmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        if (switchable) Icon(Icons.Expand, null, Modifier.padding(start = 2.dp).size(13.dp), tint = colors.faint)
                    }
                    MenuOverKeyboard(choosing, { choosing = false }) {
                        for (other in others) {
                            DropdownMenuItem(
                                { MenuText(other.called, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                { choosing = false; writer.keep(); carryTo(other) },
                                leadingIcon = { Avatar(other.profile?.avatar, 24, name = other.name) },
                            )
                        }
                    }
                }
            }
            // A new post's other drafts a tap away, what's written here kept among them when another's picked.
            val drafts: @Composable () -> Unit = {
                val count = model.drafts.listed(account.did).count { it.id != id }
                if (post == null && count > 0) {
                    Box(
                        Modifier.padding(horizontal = 6.dp).size(36.dp).clip(CircleShape).background(colors.ink.copy(alpha = 0.06f))
                            .clickable(onClickLabel = "Open drafts ($count)") { asking = Pending.Drafts },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Drafts, "Drafts", Modifier.size(18.dp), tint = colors.muted) }
                }
            }
            val send: @Composable () -> Unit = {
                Button(
                    {
                        // With descriptions required (see Settings), the first thing without one opens to be described instead.
                        val lacking = if (model.requireAlt) model.drafts.lackingAlt(id) else null
                        if (lacking != null) asking = Pending.describe(lacking) else writer.send(page)
                    },
                    enabled = writer.canSend && cantReply == null,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.ink, contentColor = colors.paper),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    modifier = Modifier.heightIn(min = 36.dp),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    val word = if (post != null) "Reply" else "Post"
                    if (writer.going) CircularProgressIndicator(Modifier.size(16.dp), color = colors.paper, strokeWidth = 2.dp)
                    else Text(if (parts.size > 1) "$word  ${parts.size}" else word, style = MaterialTheme.typography.titleSmall)
                }
            }
            if (leftHanded) {
                send()
                drafts()
                who()
                close()
            } else {
                close()
                who()
                drafts()
                send()
            }
        }
    }

    when (val ask = asking) {
        Pending.Gif -> GifPicker(close = { asking = null }) { gif -> writer.setGif(writer.focused, gif); asking = null }
        Pending.Drafts -> DraftsSheet(model, account, current = id, close = { asking = null }) { picked ->
            asking = null
            // What's written here kept among the drafts, to come back to; an empty one let go.
            writer.keep()
            if (!model.hasSomething(id)) writer.discard()
            open(Writing(draft = picked))
        }
        is Pending.Describe -> Describe(writer, ask.part, ask.picture, close = { asking = null })
        is Pending.DescribeGif -> DescribeGif(writer, ask.part, close = { asking = null })
        null -> Unit
    }
}

/** What can't be changed for now, faint and taking no touch: a post on its way. */
private fun Modifier.still(on: Boolean): Modifier = if (!on) this else alpha(0.55f).untouched(true)

/**
 * One post of what's being written, a bubble, ringed in gold in a thread while it's the one typed in: its field, its links
 * and mentions in gold as they're typed and its formatting shown as it's meant; and under it what it goes out with, each
 * with its cross.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PartEditor(
    writer: Writer, part: Draft, index: Int, count: Int, account: AccountContext, describe: (picture: String?) -> Unit, describeGif: () -> Unit,
) {
    val colors = Parfait.colors
    val typedIn = writer.focused == part.id
    val focus = remember { FocusRequester() }
    val state = writer.field(part.id)
    val text = state.text.toString()
    val marks = rememberMarks()
    var fieldLayout by remember { mutableStateOf<(() -> TextLayoutResult?)?>(null) }
    val putting = remember(writer, part.id) {
        InputTransformation {
            val put = putAtOnce()
            put?.let(::pictureLink)?.let { writer.takeLink(part.id, it) }
            put?.let { (_, words) -> writer.tookLinks(Trackers.untracked(words)) }
            writer.erases(part.id, originalText.toString(), toString(), originalSelection.end)?.let { replace(it.start, it.end, "") }
        }.then(untracking)
    }
    val times = remember(text) { Compose.marks(text).filter { it.second == Compose.Mark.TIME }.map { it.first } }
    // A post only just added: its field made.
    LaunchedEffect(part.id) { if (part.id !in writer.fields) writer.sync() }
    LaunchedEffect(writer.focused, writer.typingOn) { if (writer.focused == part.id) quietly { focus.requestFocus() } }
    // Its first link to a page and its first to a post, each looked up once typing rests on it.
    val waiting = writer.preparing(part.id) > 0
    val links = remember(text) { LinkKind.entries.associateWith { Compose.firstLink(text, it) } }
    for ((kind, link) in links) {
        LaunchedEffect(kind, link, waiting) {
            // Not while it may be about to be a picture instead.
            if (waiting) return@LaunchedEffect
            delay(600)
            // Another link than the one it was said not to go with, or none: that's over. Just come back to, it's the same one.
            val was = writer.found(part, kind)?.link
            if (was != null && was != link && part.without(kind)) writer.model.changeDrafts { update(part.id) { it.setWithout(kind, false) } }
            writer.lookUp(part.id, kind, link)
        }
    }
    val bubbleShape = RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth().clip(bubbleShape).background(colors.ink.copy(alpha = 0.05f))
            .border(if (typedIn && count > 1) 1.5.dp else 1.dp, if (typedIn && count > 1) colors.gold else colors.line, bubbleShape)
            .padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val context = LocalContext.current
            BasicTextField(
                state,
                Modifier.fillMaxWidth()
                    // A picture pasted, or a keyboard's GIF or sticker, as the iOS app takes them: added to this post, as if
                    // picked; words pasted, typed in as ever.
                    .contentReceiver { content ->
                        if (!content.hasMediaType(MediaType.Image)) return@contentReceiver content
                        val pictures = mutableListOf<Uri>()
                        val rest = content.consume { item -> item.uri?.let { pictures += it } != null }
                        if (pictures.isNotEmpty()) {
                            writer.focused = part.id
                            writer.add(context, pictures)
                        }
                        rest
                    }
                    .heightIn(min = 32.dp)
                    .padding(top = 8.dp)
                    .focusRequester(focus).onFocusChanged { if (it.isFocused) writer.focused = part.id }
                    // Times with their zone, as they'll be shown in each reader's own time once it's posted.
                    .drawBehind {
                        val laid = fieldLayout?.invoke() ?: return@drawBehind
                        for (span in times) dottedUnderline(laid, span.start until span.end, colors.muted)
                    },
                onTextLayout = { fieldLayout = it },
                readOnly = writer.going,
                inputTransformation = putting,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.ink),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                cursorBrush = SolidColor(colors.gold),
                outputTransformation = marks,
                decorator = { inner ->
                    Box {
                        if (text.isEmpty()) {
                            Text(
                                when {
                                    index > 0 -> "Say more"
                                    writer.replyTo != null -> "Write your reply"
                                    else -> "What's on your mind?"
                                },
                                style = MaterialTheme.typography.bodyLarge, color = colors.faint,
                            )
                        }
                        inner()
                    }
                },
            )
            val remaining = Compose.remaining(text)
            if (remaining < 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("-${-remaining}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.liveInk)
                    TextButton({ writer.split(part.id) }) { Text("Split into thread") }
                }
            }
            DraftPictures(writer, part, describe)
            // As the web and the iOS app say it: sent from here, it'd go without them.
            if (part.leavesPictures) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.PictureMissing, null, Modifier.padding(top = 2.dp).size(16.dp), tint = colors.faint)
                    Text(
                        "This draft's media is on another device, so posting from here will leave it out.",
                        style = MaterialTheme.typography.bodySmall, color = colors.muted,
                    )
                }
            }
            part.video?.let { DraftVideo(writer, part, it) { describe(null) } }
            part.gif?.let { gif ->
                // Described for people who can't see it, at a tap, as a picture is; left empty, the GIF service's words go.
                Removable({ writer.setGif(part.id, null) }) {
                    Box(Modifier.clickable(onClickLabel = if (gif.alt.isBlank()) "Add alt text" else "Edit alt text", onClick = describeGif)) {
                        DraftGif(gif, Modifier.draftMedia(gif.width, gif.height))
                        val described = gif.alt.isNotBlank()
                        Text(
                            if (described) "ALT ✓" else "+ ALT",
                            Modifier.align(Alignment.BottomStart).padding(6.dp).background(Color.Black.copy(alpha = if (described) 0.75f else 0.5f), RoundedCornerShape(5.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall, color = Color.White,
                        )
                    }
                }
            }
            // Its link's card, and the post it quotes under it, as they're posted: each with a way not to, as the web and the
            // iOS app have it.
            for (kind in LinkKind.entries) {
                when (val seen = writer.shown(part, kind)) {
                    is Writer.Found.Card -> Removable({ writer.takeOff(part.id, kind) }, "Remove link card") { CardDraft(seen.card) }
                    is Writer.Found.Quote -> Removable({ writer.takeOff(part.id, kind) }, "Remove quote") { QuotedDraft(seen.post) }
                    is Writer.Found.Nothing, null -> Unit
                }
            }
            if (index == 0) part.quote?.let { QuotedDraft(it.name, it.handle, it.avatar, it.text) }
            val linked = writer.found(part, LinkKind.POST)
            // Its author has quotes off: its link stays a link, said where its quote would be, as on the web and the iOS app.
            if (part.quote == null && (linked as? Writer.Found.Quote)?.off == true) {
                Row(Modifier.heightIn(min = 28.dp).padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Link, null, Modifier.size(14.dp), tint = colors.faint)
                    Text("The linked post doesn't allow quote embeds", style = MaterialTheme.typography.bodyMedium, color = colors.faint)
                }
            }
            // Either taken off while its link's still here: a way to have it back.
            if (links[LinkKind.PAGE] != null && part.noCard && !part.hasMedia && writer.found(part, LinkKind.PAGE) is Writer.Found.Card) {
                PutBack(Icons.Link, "Add link card") { writer.putBack(part.id, LinkKind.PAGE) }
            }
            if (links[LinkKind.POST] != null && part.noLinkQuote && part.quote == null && (linked as? Writer.Found.Quote)?.off == false) {
                PutBack(Icons.Quote, "Add quote") { writer.putBack(part.id, LinkKind.POST) }
            }
            if (part.labels.isNotEmpty() && (part.images.isNotEmpty() || part.video != null)) {
                Text("Content warning: ${part.labels.joinToString { warningName(it) }}", style = MaterialTheme.typography.bodyMedium, color = colors.goldInk)
            }
        }
        if (index > 0) {
            IconButton({ writer.removePost(part.id) }, Modifier.size(36.dp)) {
                Icon(Icons.Close, "Remove this post", Modifier.size(18.dp), tint = colors.faint)
            }
        }
    }
}

/** A way to have back what a link adds, once it's been taken off. */
@Composable
private fun PutBack(icon: ImageVector, label: String, action: () -> Unit) {
    val colors = Parfait.colors
    Row(
        Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = action).heightIn(min = 32.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = colors.faint)
        Text(label, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium, color = colors.faint)
    }
}

/** Something a draft goes out with, and its cross to take it out, over its corner. */
@Composable
internal fun Removable(remove: () -> Unit, label: String = "Remove", content: @Composable () -> Unit) {
    Box {
        content()
        Box(
            Modifier.align(Alignment.TopEnd).padding(6.dp).size(28.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).clickable(onClick = remove),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Close, label, Modifier.size(16.dp), tint = Color.White) }
    }
}

/**
 * A draft's pictures in a row, each as it will be sent: taken out with its cross, described by tapping it, and marked
 * once it has been, as the iOS app has them. Held, then slid along, one goes to another place among them, as on the web.
 */
@Composable
private fun DraftPictures(writer: Writer, part: Draft, describe: (String) -> Unit) {
    if (part.images.isEmpty() && writer.preparing(part.id) == 0) return
    val colors = Parfait.colors
    var cropping by remember { mutableStateOf<Draft.Attached?>(null) }
    cropping?.let { picture ->
        val files = writer.model.draftFiles
        DraftCropper(files.file(if (picture.crop == null) picture.id else picture.original), picture, cancel = { cropping = null }) { kept ->
            cropping = null
            writer.model.act { writer.crop(part.id, picture.id, kept) }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PictureRow(part.images, writer.preparing(part.id) > 0, { order -> writer.reorderPictures(part.id, order) }) { picture, place ->
            Removable({ writer.removePicture(part.id, picture.id) }) {
                Box(
                    Modifier.fillMaxSize().clip(PostSize.corner).background(colors.raised).border(1.dp, colors.edge, PostSize.corner)
                        .clickable(onClickLabel = if (picture.alt.isBlank()) "Add alt text" else "Edit alt text") { describe(picture.id) },
                ) {
                    DraftThumb(writer, picture, picture.alt.ifEmpty { null }, Modifier.fillMaxSize().then(place))
                    FlowRow(Modifier.align(Alignment.BottomStart).padding(6.dp), Arrangement.spacedBy(5.dp), Arrangement.spacedBy(5.dp)) {
                        Text(
                            if (picture.alt.isBlank()) "+ ALT" else "ALT ✓",
                            Modifier.background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall, color = Color.White,
                        )
                        Text(
                            if (picture.crop == null) "Crop" else "Crop ✓",
                            Modifier.clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = 0.6f))
                                .clickable(onClickLabel = "Crop image") { cropping = picture }.padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall, color = Color.White,
                        )
                    }
                }
            }
        }
        // Pictures still without a description: theirs written for you, each then a tap away from being checked.
        if (part.images.any { Compose.trimmed(it.alt).isEmpty() }) {
            val asking = part.id in writer.describing
            Text(
                when {
                    asking -> "Generating…"
                    part.id in writer.describeFailed -> "Couldn't generate alt text for every image. Try again"
                    else -> "Generate alt text"
                },
                Modifier.clickable(enabled = !asking) { writer.generateAlt(part.id) }.padding(vertical = 4.dp),
                style = MaterialTheme.typography.bodyMedium, color = if (asking) colors.faint else colors.goldInk,
            )
        }
    }
}

/**
 * The row they're in, slid along where there are more than fit. Each set at its place, going there when it changes: held, one
 * follows the finger, the others making way, the row sliding on as it reaches an end; let go, it goes into the place left for
 * it. `picture` is given what it's held by, under anything it does when tapped, so the press that moved it isn't a tap.
 */
@Composable
private fun PictureRow(
    images: List<Draft.Attached>, preparing: Boolean, reorder: (List<String>) -> Unit, picture: @Composable (Draft.Attached, held: Modifier) -> Unit,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val strip = rememberScrollState()
    val gap = with(density) { 8.dp.toPx() }
    val tall = with(density) { DRAFT_MEDIA.dp.toPx() }
    // One alone is as wide as a video would be; several, a little less, so more are in view.
    val widths = images.associate { it.id to tall * if (images.size == 1) draftShape(it.width, it.height) else draftShape(it.width, it.height, 0.66f, 1.5f) }
    val ids = images.map { it.id }
    // As they are now, for a hold begun before the last change.
    val idsNow by rememberUpdatedState(ids)
    val widthsNow by rememberUpdatedState(widths)
    var lifted by remember { mutableStateOf<String?>(null) }
    // The order they're shown in while one's held, and where that one is.
    var order by remember { mutableStateOf<List<String>?>(null) }
    var slid by remember { mutableFloatStateOf(0f) }
    fun startsOf(row: List<String>): Map<String, Float> {
        var start = 0f
        return row.associateWith { id -> start.also { start += widthsNow.getValue(id) + gap } }
    }

    /** The others making way for the one held, where it is now. */
    fun makeWay() {
        val held = lifted ?: return
        val width = widthsNow[held] ?: return
        val others = (order ?: idsNow).filter { it != held && it in widthsNow }
        val at = RowOrder.place(others.map(widthsNow::getValue), width, gap, slid + width / 2)
        val now = others.toMutableList().apply { add(at, held) }
        if (now == order) return
        if (order != null) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        order = now
    }
    LaunchedEffect(lifted) {
        val width = widthsNow[lifted ?: return@LaunchedEffect] ?: return@LaunchedEffect
        // Past an end of what's in view, the row slides on under it, the further past the faster.
        while (true) {
            withFrameNanos { }
            val before = slid - strip.value
            val after = before + width - strip.viewportSize
            val by = if (before < 0) before else if (after > 0) after else continue
            slid += strip.scrollBy(by * 0.1f)
            makeWay()
        }
    }
    val starts = startsOf(order?.filter { it in widths } ?: ids)
    val end = starts.entries.lastOrNull()?.let { it.value + widths.getValue(it.key) + gap } ?: 0f
    val waiting = with(density) { 100.dp.toPx() }
    Box(Modifier.horizontalScroll(strip).size(with(density) { (if (preparing) end + waiting else end - gap).toDp() }, DRAFT_MEDIA.dp)) {
        for (each in images) key(each.id) {
            val goal = starts[each.id] ?: 0f
            val held = lifted == each.id
            val x = remember { Animatable(goal) }
            LaunchedEffect(goal, held) { if (!held) x.animateTo(goal, spring(stiffness = Spring.StiffnessMediumLow)) }
            val lift by animateFloatAsState(if (held) 1f else 0f, spring(stiffness = Spring.StiffnessMedium), label = "lift")
            Box(
                Modifier
                    .offset { IntOffset((if (held) slid else x.value).roundToInt(), 0) }
                    .zIndex(if (held) 1f else 0f)
                    .graphicsLayer {
                        scaleX = 1f + 0.05f * lift
                        scaleY = 1f + 0.05f * lift
                    }
                    .size(with(density) { widths.getValue(each.id).toDp() }, DRAFT_MEDIA.dp)
                    .semantics {
                        val at = ids.indexOf(each.id)
                        fun move(to: Int): Boolean {
                            reorder(ids.toMutableList().apply { add(to, removeAt(at)) })
                            return true
                        }
                        customActions = listOfNotNull(
                            CustomAccessibilityAction("Move left") { move(at - 1) }.takeIf { at > 0 },
                            CustomAccessibilityAction("Move right") { move(at + 1) }.takeIf { at < ids.lastIndex },
                        )
                    },
            ) {
                picture(
                    each,
                    if (images.size < 2) Modifier else Modifier.pointerInput(each.id) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val hold = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                            slid = startsOf(idsNow)[each.id] ?: return@awaitEachGesture
                            order = idsNow
                            lifted = each.id
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            drag(hold.id) { change ->
                                slid += change.positionChange().x
                                change.consume()
                                makeWay()
                            }
                            // Let go: the press that began it isn't a tap. Into its new place, from where it was left.
                            currentEvent.changes.forEach { it.consume() }
                            val left = slid
                            scope.launch {
                                x.snapTo(left)
                                order?.takeIf { it != idsNow }?.let(reorder)
                                order = null
                                lifted = null
                            }
                        }
                    },
                )
            }
        }
        if (preparing) {
            Box(
                Modifier.offset { IntOffset(end.roundToInt(), 0) }.size(100.dp, DRAFT_MEDIA.dp).clip(PostSize.corner).background(Parfait.colors.raised),
                contentAlignment = Alignment.Center,
            ) { Waiting(size = 32.dp) }
        }
    }
}

/** A draft's picture as it is now: drawn again once cropped, the same file with other pixels. */
@Composable
private fun DraftThumb(writer: Writer, picture: Draft.Attached, description: String?, modifier: Modifier, scale: ContentScale = ContentScale.Crop) {
    val context = LocalContext.current
    val file = writer.model.draftFiles.file(picture.id)
    val version = "${picture.id} ${picture.width}x${picture.height} ${picture.crop}"
    val request = remember(version) {
        coil3.request.ImageRequest.Builder(context).data(file).memoryCacheKey(version).diskCachePolicy(coil3.request.CachePolicy.DISABLED).build()
    }
    AsyncImage(request, description, modifier, contentScale = scale)
}

/** The size a draft's picture, video or GIF is seen at: small, as the iOS app has them, as wide as its shape makes it, within reason. */
private fun Modifier.draftMedia(width: Int, height: Int): Modifier = height(DRAFT_MEDIA.dp).aspectRatio(draftShape(width, height)).clip(PostSize.corner)

private const val DRAFT_MEDIA = 140

/** Its width over its height, within reason. */
private fun draftShape(width: Int, height: Int, narrowest: Float = 0.75f, widest: Float = 1.8f): Float = (width.toFloat() / height).coerceIn(narrowest, widest)

/** A frame of a draft's video, filling what it's in; a GIF, moving. */
@Composable
private fun DraftFrame(writer: Writer, video: Draft.Video) {
    val frame by produceState<Bitmap?>(null, video.id) {
        // A GIF's shown by its picture instead.
        if (video.isGif) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                MediaMetadataRetriever().run {
                    try {
                        setDataSource(writer.model.draftFiles.file(video.id).path)
                        // A little in: a video's very first frame is often black.
                        getFrameAtTime(500_000)
                    } finally {
                        release()
                    }
                }
            }.getOrNull()
        }
    }
    if (video.isGif) writer.model.draftFiles.file(video.id).let { MovingGif(it, still = it, description = null, Modifier.fillMaxSize()) }
    frame?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}

/** A draft's video: a frame of it, how far it's got on its way to Bluesky, its cross, and whether it's been described. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DraftVideo(writer: Writer, part: Draft, video: Draft.Video, describe: () -> Unit) {
    Removable({ writer.removeVideo(part.id) }) {
        Box(
            Modifier.draftMedia(video.width, video.height).background(Color.Black).clickable(onClickLabel = if (video.alt.isBlank()) "Add alt text" else "Edit alt text", onClick = describe),
            contentAlignment = Alignment.Center,
        ) {
            DraftFrame(writer, video)
            if (video.isGif) {
                Text(
                    "GIF",
                    Modifier.align(Alignment.TopStart).padding(6.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall, color = Color.White,
                )
            }
            // On its way up, a wave going round, as Android's own apps show it.
            writer.uploading[part.id]?.let { progress ->
                CircularWavyProgressIndicator({ progress }, Modifier.size(44.dp), color = Color.White, trackColor = Color.White.copy(alpha = 0.3f))
            }
            // At either end, or the one over the other where there's no room for both: a tall video, larger words.
            FlowRow(Modifier.align(Alignment.BottomStart).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    if (video.alt.isBlank()) "+ ALT" else "ALT ✓",
                    Modifier.padding(6.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall, color = Color.White,
                )
                // Its captions, a WebVTT file for each language: not a GIF's, which has no sound to caption.
                if (!video.isGif) {
                    var captioning by remember { mutableStateOf(false) }
                    val count = video.captions.orEmpty().size
                    Text(
                        if (count == 0) "+ CC" else "CC $count",
                        Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Captions") { captioning = true }
                            .padding(6.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(5.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall, color = Color.White,
                    )
                    if (captioning) CaptionsSheet(writer, part.id) { captioning = false }
                }
            }
        }
    }
}

/**
 * A draft video's captions, as the iOS app has them: each file and its language, changed or taken out; another file
 * added, a WebVTT for each language, as many as Bluesky takes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CaptionsSheet(writer: Writer, part: String, close: () -> Unit) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val captions = writer.draft(part)?.video?.captions.orEmpty()
    val picking = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { picked ->
        if (picked.isNotEmpty()) scope.launch { writer.addCaptions(context, part, picked) }
    }
    // Every language, by name.
    val languages = remember { PostLanguages.all.map { it.first }.sortedBy { PostLanguages.name(it) } }
    ModalBottomSheet(close, containerColor = colors.paper) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("Captions", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = type.titleLarge, color = colors.ink)
            for (caption in captions) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Captions, null, Modifier.size(20.dp), tint = colors.faint)
                    Text(caption.name, Modifier.weight(1f).padding(horizontal = 12.dp), style = type.bodyLarge, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Box {
                        var choosing by remember { mutableStateOf(false) }
                        TextButton({ choosing = true }) { Text(PostLanguages.name(caption.lang), color = colors.goldInk) }
                        Menu(choosing, { choosing = false }, Modifier.heightIn(max = 360.dp)) {
                            for (code in (if (caption.lang in languages) languages else listOf(caption.lang) + languages)) {
                                DropdownMenuItem(
                                    { MenuText(PostLanguages.name(code)) },
                                    {
                                        choosing = false
                                        writer.setCaptionLanguage(part, caption.id, code)
                                    },
                                    trailingIcon = { if (code == caption.lang) Tick("Selected") },
                                )
                            }
                        }
                    }
                    IconButton({ writer.removeCaption(part, caption.id) }) { Icon(Icons.Delete, "Remove ${caption.name}", tint = colors.faint) }
                }
            }
            if (captions.size < VideoCaptions.MOST) {
                Row(
                    Modifier.fillMaxWidth().clickable {
                        // Shown as these by one file manager or another: the name says if it's one.
                        picking.launch(arrayOf("text/vtt", "text/plain", "application/octet-stream"))
                    }.padding(horizontal = 20.dp).heightIn(min = 52.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Add, null, Modifier.size(20.dp), tint = colors.goldInk)
                    Spacer(Modifier.width(12.dp))
                    Text(if (captions.isEmpty()) "Add captions (.vtt)" else "Add another language", style = type.bodyLarge, color = colors.goldInk)
                }
            }
            Text(
                writer.error ?: "One WebVTT file per language, up to ${VideoCaptions.MAX_BYTES / 1000} KB each.",
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = type.bodyMedium, color = if (writer.error != null) colors.liveInk else colors.faint,
            )
        }
    }
}

/** A post quoted, as a card under what's written. */
@Composable
internal fun QuotedDraft(post: PostView) {
    val options = LocalModeration.current
    val hidden = remember(post.author, options) { Moderation.hidesPicture(post.author, options) }
    QuotedDraft(post.author.name, post.author.handle, post.author.avatar.takeIf { !hidden }, post.record.text)
}

@Composable
private fun QuotedDraft(name: String, handle: String, avatar: String?, text: String) {
    val colors = Parfait.colors
    Column(Modifier.fillMaxWidth().clip(PostSize.corner).border(1.dp, colors.line, PostSize.corner).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Avatar(avatar, 18)
            // With no name, it was kept as the handle.
            val named = name != handle
            Text(if (named) name else "@$handle", style = MaterialTheme.typography.titleSmall, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (named && handle.isNotEmpty()) Text("@$handle", style = MaterialTheme.typography.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.ink, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

/** The card a draft's link will go out with: its picture, title and site, in a row, as the iOS app has it, with room for its cross. */
@Composable
private fun CardDraft(card: LinkCard) {
    val colors = Parfait.colors
    Row(
        Modifier.fillMaxWidth().border(1.dp, colors.line, PostSize.corner).padding(start = 10.dp, top = 10.dp, end = 44.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        card.image?.let { AsyncImage(it, null, Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)).background(colors.raised), contentScale = ContentScale.Crop) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(card.title, style = MaterialTheme.typography.titleSmall, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                Uri.parse(card.uri).host?.removePrefix("www.") ?: card.uri,
                style = MaterialTheme.typography.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** What stands over the toolbar while someone's being mentioned: people, that they're slow in coming, or that there are none to be had. */
private enum class Suggesting { NOTHING, PEOPLE, SLOWLY, NO_ONE, FAILED }

/**
 * People to mention, over the toolbar, as an @handle's typed: looked for a moment after the last letter, not at every one,
 * those already here staying meanwhile. With none here, it's said that they're looked for once that takes a while, that
 * there's no one, or that they couldn't be had: nothing at all reads as if there were no mentioning anyone. With no room to
 * spare, `onlyPeople`; and told of whether there are some.
 */
@Composable
internal fun Suggestions(field: TextFieldState, account: AccountContext, onlyPeople: Boolean = false, shown: (Boolean) -> Unit = {}) {
    val colors = Parfait.colors
    val style = MaterialTheme.typography.bodyMedium
    var people by remember { mutableStateOf<List<ProfileBasic>>(emptyList()) }
    var standing by remember { mutableStateOf(Suggesting.NOTHING) }
    var tries by remember { mutableIntStateOf(0) }
    val list = rememberLazyListState()
    val typed = field.mentionTyped()?.first
    LaunchedEffect(typed, tries) {
        if (typed.isNullOrEmpty()) {
            standing = Suggesting.NOTHING
            return@LaunchedEffect
        }
        val slow = launch {
            delay(800)
            if (standing != Suggesting.PEOPLE) standing = Suggesting.SLOWLY
        }
        delay(200)
        // Those with no handle that works can't be mentioned by it.
        val found = quietly { account.client.suggestPeople(typed) }?.distinctBy { it.did }?.filter { it.hasHandle }?.also(Mentions::learn)
        slow.cancel()
        if (!found.isNullOrEmpty()) {
            people = found
            list.requestScrollToItem(0)
        }
        standing = when {
            !found.isNullOrEmpty() -> Suggesting.PEOPLE
            found == null -> if (standing == Suggesting.PEOPLE) standing else Suggesting.FAILED
            // A whole handle, written out, is mentioned found here or not.
            '.' in typed -> Suggesting.NOTHING
            else -> Suggesting.NO_ONE
        }
    }
    // Gone as soon as there's no one being mentioned, the last of them drawn as they go.
    val stands = if (typed.isNullOrEmpty() || onlyPeople && standing != Suggesting.PEOPLE) Suggesting.NOTHING else standing
    val tell by rememberUpdatedState(shown)
    LaunchedEffect(stands) { tell(stands == Suggesting.PEOPLE) }
    AnimatedContent(
        stands,
        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(110)) using SizeTransform { _, _ -> tween(180) } },
        contentAlignment = Alignment.CenterStart, label = "people",
    ) { now ->
        // The words where the field's are, all as tall as the people, so nothing moves from one to another.
        val row = Modifier.fillMaxWidth().heightIn(min = 60.dp)
        val words = Modifier.padding(horizontal = 22.dp)
        when (now) {
            Suggesting.NOTHING -> Spacer(Modifier.fillMaxWidth())
            Suggesting.SLOWLY -> Row(row.then(words), verticalAlignment = Alignment.CenterVertically) { Waiting(size = 26.dp) }
            Suggesting.NO_ONE -> Row(row.then(words), verticalAlignment = Alignment.CenterVertically) { Text("No user found.", style = style, color = colors.faint) }
            Suggesting.FAILED -> Row(row.clickable { tries++ }.then(words), verticalAlignment = Alignment.CenterVertically) {
                Text("Couldn't search people. ", style = style, color = colors.faint)
                Text("Try again", style = style, color = colors.goldInk)
            }
            Suggesting.PEOPLE -> LazyRow(
                row.fadedEnds(list), state = list, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                items(people, key = { it.did }) { who -> Mentionable(who, Modifier.animateItem()) { field.mention(who) } }
            }
        }
    }
}

/** Someone to mention, tapped: their picture, name and handle, as a post has them. */
@Composable
private fun Mentionable(who: ProfileBasic, modifier: Modifier, pick: () -> Unit) {
    val type = MaterialTheme.typography
    Row(
        modifier.heightIn(min = 48.dp).clip(CircleShape).background(Parfait.colors.ink.copy(alpha = 0.06f)).clickable(onClickLabel = "Mention", onClick = pick)
            .padding(start = 7.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        PersonPicture(who, 34)
        Column(Modifier.widthIn(max = 190.dp)) {
            NameAndHandle(who, type.titleMedium.copy(fontSize = 15.sp, lineHeight = 19.sp), type.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp))
        }
    }
}

/** A row that slides, fading at an end there's more past, rather than cut short there. */
private fun Modifier.fadedEnds(list: LazyListState): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val soft = 28.dp.toPx()
    if (list.canScrollBackward) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), 0f, soft), size = Size(soft, size.height), blendMode = BlendMode.DstIn)
    if (list.canScrollForward) drawRect(
        Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - soft, size.width),
        Offset(size.width - soft, 0f), Size(soft, size.height), blendMode = BlendMode.DstIn,
    )
}

/**
 * Words picked out by hand, told from those a keyboard picks out itself, as Gboard does while a finger slides left from
 * its delete key: those are on their way out once it's lifted, not to be formatted. Between a field and its keyboard.
 */
internal class Picking : PlatformTextInputInterceptor {
    private var byKeyboard by mutableStateOf(false)

    override suspend fun interceptStartInputMethod(request: PlatformTextInputMethodRequest, nextHandler: PlatformTextInputSession): Nothing =
        nextHandler.startInputMethod { info ->
            object : InputConnectionWrapper(request.createInputConnection(info), false) {
                override fun setSelection(start: Int, end: Int): Boolean {
                    // Words picked by hand already stay so, wherever the keyboard takes them.
                    if (start != end && getSelectedText(0).isNullOrEmpty()) byKeyboard = true
                    return super.setSelection(start, end)
                }
            }
        }

    /** Whether a field has words picked out by hand. */
    @Composable
    fun byHand(field: TextFieldState): Boolean {
        val picked = !field.selection.collapsed
        LaunchedEffect(picked) { if (!picked) byKeyboard = false }
        return picked && !byKeyboard
    }
}

/**
 * Has the handles Android hangs from words picked out take taps only where they're drawn: each is in a window of its own,
 * 40dp square, whose lower part is empty and yet takes those meant for the formatting under it. Not before Android 13.
 */
private fun trimHandles(density: Density, trimmed: MutableSet<View>) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val (whole, drawn) = with(density) { 40.dp.roundToPx() to 25.dp.roundToPx() }
    for (view in WindowInspector.getGlobalWindowViews()) {
        if (abs(view.width - whole) > 1 || abs(view.height - whole) > 1 || !trimmed.add(view)) continue
        view.rootSurfaceControl?.setTouchableRegion(Region(0, 0, view.width, drawn))
    }
}

/** The formatting, in order, by its signs. */
private val formats = listOf(
    Triple(Compose.FormatButton.BOLD, Icons.Bold, "Bold"), Triple(Compose.FormatButton.ITALIC, Icons.Italic, "Italic"),
    Triple(Compose.FormatButton.STRIKETHROUGH, Icons.Strikethrough, "Strikethrough"), Triple(Compose.FormatButton.CODE, Icons.Code, "Code"),
    Triple(Compose.FormatButton.SPOILER, Icons.Hide, "Spoiler"), Triple(Compose.FormatButton.LINK, Icons.Link, "Link"),
)

/**
 * The formatting, as buttons, as the iOS app has them: a phone's keyboard keeps its asterisks and tildes two layers down. In
 * the place of the tools they're asked for from, whose Aa at the end, in gold, puts them away.
 */
@Composable
internal fun FormatRow(field: TextFieldState, hide: () -> Unit) {
    val colors = Parfait.colors
    val density = LocalDensity.current
    // The handles on words picked out hang over it: new ones each time they're hidden and shown again.
    val picked = !field.selection.collapsed
    LaunchedEffect(picked) {
        val trimmed = mutableSetOf<View>()
        while (picked) {
            trimHandles(density, trimmed)
            delay(100)
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        for ((button, sign, name) in formats) {
            IconButton({ field.format(button) }, Modifier.size(40.dp)) { Icon(sign, name, Modifier.size(19.dp), tint = colors.muted) }
        }
        Spacer(Modifier.weight(1f))
        // A circle as the next post's + has, in line with it.
        Box(
            Modifier.padding(end = 6.dp).size(34.dp).clip(CircleShape).background(colors.ink.copy(alpha = 0.07f))
                .clickable(onClickLabel = "Hide formatting", role = Role.Button) {
                    // Out for the words picked out too: let go of.
                    if (!field.selection.collapsed) field.edit { selection = TextRange(selection.max) }
                    hide()
                },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.TextStyle, "Hide formatting", Modifier.size(19.dp), tint = colors.goldInk) }
    }
}

/** Warnings a post's pictures can carry, as Bluesky names them, with what they're called. */
private val warnings = listOf("sexual" to "Suggestive", "nudity" to "Nudity", "porn" to "Adult", "graphic-media" to "Graphic media")

private fun warningName(label: String) = warnings.firstOrNull { it.first == label }?.second ?: label

/**
 * At the foot, in reach over the keyboard: pictures or a video, a GIF, the formatting, the next post; then a warning
 * once there are pictures, who may reply (a new post's, gold once it isn't anyone), what it's written in, and how much
 * room is left.
 */
@Composable
private fun Toolbar(
    writer: Writer, writing: Writing, account: AccountContext, format: () -> Unit,
    pickMedia: () -> Unit, pickGif: () -> Unit, chooseLangs: (List<String>) -> Unit,
    chooseGates: (PostInteraction) -> Unit, saveDefaultGates: (PostInteraction) -> Unit, modifier: Modifier = Modifier,
) {
    val colors = Parfait.colors
    val draft = writer.draft(writer.focused)
    val remaining = Compose.remaining(writer.text(writer.focused))
    var warning by remember { mutableStateOf(false) }
    // Over its end, while the caret's in a time with its zone: taking no room of its own, nothing moves as it comes and goes.
    Box(Modifier.fillMaxWidth().zIndex(1f)) {
        LocalTimeChip(writer, Modifier.align(Alignment.TopEnd).offset(y = (-40).dp).padding(end = 12.dp))
    }
    // As the iOS app has it: its signs in grey, faint where they can't be used now, gold only for what's been set (a
    // warning, who can reply); the next post's + in a circle of its own at the end, before how much room is left.
    Row(modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        val tool = Modifier.size(40.dp)
        val canPictures = draft != null && (draft.roomForImages > 0 || (draft.images.isEmpty() && draft.video == null && draft.gif == null))
        // Sized as the iOS app's, 1.2 times its words: what's added at 20, what's set at 19.
        IconButton(pickMedia, tool, enabled = canPictures) {
            Icon(Icons.Picture, "Add images or a video", Modifier.size(20.dp), tint = if (canPictures) colors.muted else colors.faint)
        }
        // The word in a frame, drawn in the set's own lines, sized as the picture button beside it.
        IconButton(pickGif, tool, enabled = draft?.canAddGif == true) {
            Icon(Icons.Gif, "Add a GIF", Modifier.size(20.dp), tint = if (draft?.canAddGif == true) colors.muted else colors.faint)
        }
        IconButton(format, tool) { Icon(Icons.TextStyle, "Formatting", Modifier.size(19.dp), tint = colors.muted) }
        Spacer(Modifier.weight(1f))
        if (draft != null && (draft.images.isNotEmpty() || draft.video != null)) {
            Box {
                // A shield till there's a warning, its sign once there is, as the iOS app has it.
                IconButton({ warning = true }, tool) {
                    Icon(
                        if (draft.labels.isEmpty()) Icons.Moderation else Icons.ContentWarning, if (draft.labels.isEmpty()) "Add a content warning" else "Content warning: ${warningName(draft.labels.first())}",
                        Modifier.size(19.dp), tint = if (draft.labels.isEmpty()) colors.muted else colors.gold,
                    )
                }
                MenuOverKeyboard(warning, { warning = false }) {
                    DropdownMenuItem({ MenuText("No warning") }, { writer.model.changeDrafts { update(draft.id) { it.copy(labels = emptyList()) } }; warning = false })
                    for ((label, name) in warnings) {
                        DropdownMenuItem({ MenuText(name) }, { writer.model.changeDrafts { update(draft.id) { it.copy(labels = listOf(label)) } }; warning = false })
                    }
                }
            }
        }
        if (writing.replyTo == null) {
            val interaction = writer.interaction()
            val open = interaction != PostInteraction.ANYONE
            // Who can reply, by its sign: anyone, no one, or some people, as the iOS app shows it; tapped, a menu from it,
            // as the iOS app has it, rather than a box over the page.
            val allow = interaction.allow
            var gating by remember { mutableStateOf(false) }
            Box {
                IconButton({ gating = true }, tool) {
                    Icon(
                        when {
                            allow == null -> Icons.Everyone
                            allow.isEmpty() -> Icons.NoOne
                            else -> Icons.People
                        },
                        interaction.label, Modifier.size(19.dp), tint = if (open) colors.gold else colors.muted,
                    )
                }
                GatesMenu(gating, { gating = false }, interaction, account, saveDefault = saveDefaultGates, choose = chooseGates)
            }
        }
        Box {
            var choosing by remember { mutableStateOf(false) }
            val langs = writer.langs()
            // As wide as its words, at least a sign's width, as the iOS app has it: not a button's 58dp, which left a gap.
            Box(
                Modifier.heightIn(min = 40.dp).widthIn(min = 38.dp).clip(CircleShape)
                    .clickable(onClickLabel = "Choose the post's languages", role = Role.Button) { choosing = true }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    langs.first().uppercase() + if (langs.size > 1) " +${langs.size - 1}" else "",
                    style = MaterialTheme.typography.labelLarge, color = if (choosing) colors.ink else colors.muted,
                )
            }
            LanguageMenu(
                choosing, langs, writer.model.lastLangs, close = { choosing = false }, choose = chooseLangs, typeOn = writer::typeOn,
                default = writer.model.startLangs(writer.account.did), setDefault = { writer.model.setStartLangs(writer.account.did, it) },
            )
        }
        // The next post, after the one typed in: a thread. Once every one has something in it, so there's never an empty one
        // to send around: its sign faint till then, its circle as the iOS app's.
        val ready = writer.parts.all { it.worthKeeping }
        // As far from the language as the globe is on its other side, edge to edge: the circle shows where it starts.
        Box(
            Modifier.padding(start = 10.dp, end = 4.dp).size(34.dp).clip(CircleShape).background(colors.ink.copy(alpha = 0.07f))
                .clickable(enabled = ready, onClickLabel = "Add another post", role = Role.Button) { writer.addPost() },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Add, "Add another post", Modifier.size(18.dp), tint = colors.ink.copy(alpha = if (ready) 1f else 0.4f)) }
        // How much room is left: a ring filling, its count once it's nearly full. Its right edge in line with sending's below.
        Box(Modifier.padding(end = 6.dp).size(28.dp), contentAlignment = Alignment.Center) {
            val used = ((Compose.LIMIT - remaining).toFloat() / Compose.LIMIT).coerceIn(0f, 1f)
            CircularProgressIndicator({ used }, Modifier.fillMaxSize(), color = if (remaining < 0) colors.liveInk else if (remaining <= 20) colors.gold else colors.faint, trackColor = colors.ink.copy(alpha = 0.12f), strokeWidth = 2.5.dp)
            if (remaining <= 20) Text("$remaining", style = MaterialTheme.typography.labelSmall, color = if (remaining < 0) colors.liveInk else colors.ink)
        }
    }
}

/**
 * In a time with its zone, in the toolbar: shown in each reader's own time once it's posted, ticked as a menu ticks what's
 * on; tapped, kept as written. There while the caret's in a time, as the iOS app has it.
 */
@Composable
private fun LocalTimeChip(writer: Writer, modifier: Modifier) {
    val colors = Parfait.colors
    val time = writer.timeTyped() ?: return
    Row(
        modifier.heightIn(min = 32.dp).lifted(CircleShape)
            .toggleable(!time.kept, role = Role.Checkbox) { writer.toggleTime() }
            .padding(start = 10.dp, end = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Local time", style = MaterialTheme.typography.labelLarge, color = colors.ink)
        Icon(Icons.Done, null, Modifier.size(14.dp).alpha(if (time.kept) 0f else 1f), tint = colors.gold)
    }
}

/** What a description's field says while it's empty: that it's needed, where descriptions are (see Settings), as Post may be what opened it. */
private fun askingFor(usual: String, model: AppModel) = if (model.requireAlt) "Required before posting" else usual

/**
 * Saying what a picture or the video shows, in words, for whoever can't see it: read out by a screen reader, and shown
 * where a picture doesn't load.
 */
@Composable
private fun Describe(writer: Writer, part: String, picture: String?, close: () -> Unit) {
    val colors = Parfait.colors
    val draft = writer.draft(part) ?: return close()
    val was = if (picture != null) draft.images.firstOrNull { it.id == picture }?.alt else draft.video?.alt
    var text by remember { mutableStateOf(was ?: "") }
    // Written for it meanwhile (see [Writer.generateAlt]), with nothing typed here: to check here.
    LaunchedEffect(was) { if (text.isBlank()) text = was ?: "" }
    AskDialog(
        "Alt text", close,
        // A tap beside it puts it away, but not what's been typed with it.
        stays = text != (was ?: ""),
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val shown = picture?.let { id -> draft.images.firstOrNull { it.id == id } }
                if (shown != null) {
                    // Smaller as more's written, so what's written and the buttons stay over the keyboard.
                    DraftThumb(writer, shown, null, Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = 220.dp).clip(PostSize.corner), ContentScale.Fit)
                    // A description written for this picture alone, to check and change, as the iOS app has it.
                    val scope = rememberCoroutineScope()
                    var generating by remember { mutableStateOf(false) }
                    var failure by remember { mutableStateOf<String?>(null) }
                    Text(
                        if (generating) "Generating…" else "Generate alt text",
                        Modifier.clip(RoundedCornerShape(6.dp)).clickable(enabled = !generating, role = Role.Button) {
                            generating = true
                            failure = null
                            scope.launch {
                                try {
                                    text = writer.writeAlt(part, shown.id).take(ImageLimits.MAX_ALT)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    failure = "Couldn't generate alt text. Try again."
                                } finally {
                                    generating = false
                                }
                            }
                        }.padding(vertical = 4.dp),
                        style = MaterialTheme.typography.titleSmall, color = if (generating) colors.faint else colors.goldInk,
                    )
                    failure?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.liveInk) }
                }
                draft.video?.takeIf { picture == null }?.let { video ->
                    Box(
                        Modifier.weight(1f, fill = false).align(Alignment.CenterHorizontally).heightIn(max = 220.dp)
                            .aspectRatio((video.width.toFloat() / video.height).coerceIn(0.5f, 2.5f)).clip(PostSize.corner).background(Color.Black),
                    ) { DraftFrame(writer, video) }
                }
                OutlinedTextField(
                    text, { text = it.take(ImageLimits.MAX_ALT) }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 8,
                    placeholder = { Text(askingFor("What it shows, for people who can't see it", writer.model)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
            }
        },
        confirm = {
            TextButton({
                if (picture != null) writer.model.changeDrafts { describe(picture, part, text.trim()) }
                else writer.model.changeDrafts { update(part) { it.copy(video = it.video?.copy(alt = text.trim().take(ImageLimits.MAX_ALT))) } }
                close()
            }) { Text("Done") }
        },
        cancel = { TextButton(close) { Text("Cancel", color = colors.ink) } },
    )
}

/** Describing a draft's GIF for people who can't see it, as the iOS app does. Left empty, the GIF service's own words go with it, as in Bluesky's app. */
@Composable
private fun DescribeGif(writer: Writer, part: String, close: () -> Unit) {
    val colors = Parfait.colors
    val gif = writer.draft(part)?.gif ?: return close()
    var text by remember { mutableStateOf(gif.alt) }
    AskDialog(
        "Alt text", close, stays = text != gif.alt,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DraftGif(gif, Modifier.weight(1f, fill = false).fillMaxWidth().height(160.dp).clip(PostSize.corner), ContentScale.Fit)
                OutlinedTextField(
                    text, { text = it.take(ImageLimits.MAX_ALT) }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 8,
                    placeholder = { Text(askingFor("Describe this GIF", writer.model)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                if (!writer.model.requireAlt) Text("Default alt text: “${gif.title}”.", style = MaterialTheme.typography.bodySmall, color = colors.faint)
            }
        },
        confirm = {
            TextButton({
                writer.setGif(part, gif.copy(alt = text.trim()))
                close()
            }) { Text("Save") }
        },
        cancel = { TextButton(close) { Text("Cancel", color = colors.ink) } },
    )
}
