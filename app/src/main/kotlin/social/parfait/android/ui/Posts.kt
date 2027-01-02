package social.parfait.android.ui

import android.icu.text.CompactDecimalFormat
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.delay
import social.parfait.android.AccountContext
import social.parfait.android.AppModel
import social.parfait.android.ThreadPages
import social.parfait.kit.DisplayContext
import social.parfait.kit.Facet
import social.parfait.kit.FeedEvent
import social.parfait.kit.FeedViewPost
import social.parfait.kit.Links
import social.parfait.kit.LiveStatus
import social.parfait.kit.Moderation
import social.parfait.kit.ModerationCover
import social.parfait.kit.ModerationOptions
import social.parfait.kit.Page
import social.parfait.kit.PeopleKind
import social.parfait.kit.PostEditing
import social.parfait.kit.PostModeration
import social.parfait.kit.PostView
import social.parfait.kit.ProfileBasic
import social.parfait.kit.RichText
import social.parfait.kit.Route
import social.parfait.kit.Translation
import social.parfait.kit.didOf
import social.parfait.kit.like
import social.parfait.kit.quietly
import social.parfait.kit.repost

/** A post's measures, as the iOS app has them: its picture's column, and the gap before its words. */
object PostSize {
    const val AVATAR = 40
    const val GAP = 12

    /** A reply's picture in a thread's tree. */
    const val SMALL_AVATAR = 28

    /** Where a post's words start, from the screen's edge. */
    const val TEXT = 16 + AVATAR + GAP

    /** The rounding of pictures and cards in a post. */
    val corner = RoundedCornerShape(12.dp)
}

/** Where tapping things in a post leads: another page in the tab, a reply being written. */
class PostActions(
    val model: AppModel,
    val account: AccountContext,
    val onReply: (PostView) -> Unit,
    /** Starts a post quoting one. */
    val onQuote: (PostView) -> Unit = {},
    /** Opens what else can be done with a post: where it came from a feed that asks, saying so. */
    val onMenu: (PostView, FeedTell?, PostLight) -> Unit = { _, _, _ -> },
    /** Says something briefly, at the head of the screen. */
    val say: (String) -> Unit = {},
    /** Opens a link in a browser by name: for Bluesky's own links the app can't show, which mustn't come back to it. */
    val outside: (String) -> Unit = {},
    /** Likes a post as another of your accounts, or takes that one's like back: said, with a way to undo it. */
    val likeAs: (PostView, AccountContext) -> Unit = { _, _ -> },
    /** Whether two tabs are shown side by side just now. */
    val twoShown: () -> Boolean = { false },
) {
    /**
     * Your other accounts something can be opened as, as the web and the iOS app offer them: those signed in here besides
     * this one, and the guest too, last, once someone's signed in.
     */
    val openAs: List<AccountContext>
        get() = if (model.accounts.isEmpty()) emptyList() else (model.accounts + model.guest).filter { it.did != account.did }

    /** Your other accounts a post can be liked as: those signed in. */
    val likeAsAccounts: List<AccountContext> get() = openAs.filter { !it.isGuest }

    /** Opens a post's conversation as another of your accounts: in a tab of theirs, brought to the front, to be read, liked or answered as them. */
    fun openAs(post: PostView, other: AccountContext) =
        model.changeTabs { open(Page(Route.Thread(post.uri), post.pageTitle, post.author.avatar), other.did) }

    /** Opens someone's profile as another of your accounts, as a post is. */
    fun openProfileAs(who: ProfileBasic, other: AccountContext) =
        model.changeTabs { open(Page(Route.Profile(who.did), who.name, who.avatar), other.did) }

    /** Looks for something, over the page in front: a tag, or what was typed. */
    fun search(words: String) = model.push(Route.Search(words), words)

    /** Opens a post's conversation; with what it answers, where that's known here, shown above it at once. */
    fun openThread(post: PostView, answering: PostView? = null) {
        // Opened from a feed that asks: told.
        account.telling?.interacted(post.uri, FeedEvent.CLICKTHROUGH)
        model.opening[post.uri] = post
        if (answering != null && answering.uri == post.record.reply?.parent?.uri) model.answering[post.uri] = answering else model.answering.remove(post.uri)
        model.push(Route.Thread(post.uri), post.pageTitle, post.author.avatar)
    }

    /** Asks for a post's conversation ahead of its being opened, a finger come down on it: it opens that much sooner, if it is. */
    fun lookAhead(post: PostView) = account.threadPages.ahead(ThreadPages.Key(post.uri, account.replySort, model.threadTree), account.client)

    /** A post's versions, once it's been edited, over the page in front. */
    fun openEditHistory(post: PostView) = model.push(Route.EditHistory(post.uri), "Edit history: ${post.pageTitle}", post.author.avatar)

    /** A thread its author wrote as one, read as one, from its first post, over the page in front. */
    fun openReader(post: PostView) =
        model.push(Route.Reader(post.record.reply?.root?.uri ?: post.uri), "Thread by ${post.author.name}", post.author.avatar)

    /** Someone's profile, by handle or DID: named in the bar as given, or by its handle, or not at all until it's known. */
    fun openProfile(actor: String, name: String = if (actor.startsWith("did:")) "" else actor, image: String? = null) =
        model.push(Route.Profile(actor), name, image)

    fun openProfile(who: ProfileBasic) {
        // Already on it, as over a repost of theirs there: nothing to open.
        val front = model.tabs.activeTab?.current?.route
        if (front == Route.Profile(who.did) || front == Route.Profile(who.handle)) return
        // Who they are, kept for their page to open with at once.
        model.seen[who.did] = who
        openProfile(who.did, who.name, who.avatar)
    }

    /** Someone's DID, from a handle or a DID, then `then` with it: said if they can't be found. */
    private fun byDid(actor: String, then: (String) -> Unit) {
        if (actor.startsWith("did:")) return then(actor)
        model.act {
            val did = quietly { account.client.didOf(actor) }
            // Another account come to the front meanwhile: it'd open as that one.
            if (did == null) say("Couldn't find @$actor") else if (model.front === account) then(did)
        }
    }

    /**
     * Opens a link where it leads in the app, over the page in front: someone, a post or a thread read as one, a feed, a
     * list. One it can't show goes to `browser`, but for an address of Bluesky's or parfait's own, which goes [outside],
     * as this app may be the one Android opens those with. Whether it was opened here.
     */
    fun open(link: String, browser: (String) -> Unit): Boolean {
        when (val target = Links.target(link)) {
            is Links.Target.Profile -> openProfile(target.actor)
            is Links.Target.Thread -> {
                val uri = "at://${target.actor}/app.bsky.feed.post/${target.rkey}"
                // Named once it's read: until then, nothing, rather than a DID or a stand-in word.
                model.push(if (target.read) Route.Reader(uri) else Route.Thread(uri), "")
            }
            // Bluesky reads a feed's or a list's address by its maker's DID alone: a handle in a link is looked up first.
            is Links.Target.Feed -> byDid(target.actor) { did -> model.openFeed(Route.Feed("at://$did/app.bsky.feed.generator/${target.rkey}"), "") }
            is Links.Target.EditHistory -> byDid(target.actor) { did -> model.push(Route.EditHistory("at://$did/app.bsky.feed.post/${target.rkey}"), "Edit history") }
            is Links.Target.List -> byDid(target.actor) { did -> model.openFeed(Route.FeedList("at://$did/app.bsky.graph.list/${target.rkey}"), "") }
            is Links.Target.StarterPack -> byDid(target.actor) { did ->
                model.push(Route.StarterPack("at://$did/app.bsky.graph.starterpack/${target.rkey}"), "")
            }
            is Links.Target.People -> {
                val kind = when (target.section) {
                    Links.PeopleSection.FOLLOWERS -> PeopleKind.FOLLOWERS
                    Links.PeopleSection.FOLLOWING -> PeopleKind.FOLLOWING
                    Links.PeopleSection.KNOWN_FOLLOWERS -> PeopleKind.KNOWN
                }
                model.push(Route.People(target.actor, kind), kind.title)
            }
            else -> {
                if (Links.isBlueskyAddress(link)) outside(link) else browser(link)
                return false
            }
        }
        return true
    }
}

/** Times as a post shows them: short in a list, whole where it's opened. */
object Ago {
    fun short(at: Instant, now: Instant = Instant.now()): String {
        val seconds = maxOf(0, Duration.between(at, now).seconds)
        return when {
            seconds < 60 -> "now"
            seconds < 3600 -> "${seconds / 60}m"
            seconds < 86_400 -> "${seconds / 3600}h"
            seconds < 7 * 86_400 -> "${seconds / 86_400}d"
            else -> {
                val zone = ZoneId.systemDefault()
                val date = at.atZone(zone)
                val skeleton = if (date.year == now.atZone(zone).year) "MMMd" else "MMMdy"
                DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(Locale.getDefault(), skeleton)).format(date)
            }
        }
    }

    fun full(at: Instant): String =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withZone(ZoneId.systemDefault()).format(at)
}

/** What a post's page is called, as the iOS app calls it: who, and how it starts ("aly: I do however…"). */
val PostView.pageTitle: String get() = titled(author.name, record.text, record.facets)

/** A post's page title from its author's name and its words: the name alone where it has none. */
fun titled(name: String, text: String, facets: List<Facet>?): String {
    val words = RichText.plainLine(text, facets)
    return if (words.isEmpty()) name else "$name: ${words.take(80)}"
}

/** When a post was made: when its author says, unless that's later than Bluesky first saw it. */
val PostView.madeAt: Instant get() = record.createdAt?.takeIf { it.isBefore(indexedAt.plusSeconds(60)) } ?: indexedAt

fun ago(post: PostView): String = Ago.short(post.madeAt)

private val compactFormat = ThreadLocal.withInitial { CompactDecimalFormat.getInstance(Locale.getDefault(), CompactDecimalFormat.CompactStyle.SHORT) }

/** A count as it fits under a post: 12, 1.2K, 34K. */
fun compact(count: Int): String = if (count < 1000) count.toString() else compactFormat.get()!!.format(count)

/** A person's, a feed's or a list's picture at the size it's kept at for rows and signs: whole, it's ten times as much to load. */
private fun small(url: String) = url.replace("/img/avatar/plain/", "/img/avatar_thumbnail/plain/")

/** A feed's, a list's or a page's picture drawn small, filling the room it's given. */
@Composable
fun SmallPicture(url: String?, modifier: Modifier = Modifier) = AsyncImage(url?.let(::small), null, modifier, contentScale = ContentScale.Crop)

/**
 * Someone's picture, round; a grey disc until it's there, or if they have none, the name's initial on it where there's
 * room and a name's given. Streaming now (`live`): ringed in red, and with room for it, tagged LIVE, as Bluesky marks
 * them. The modifier's the whole of it, ring and tag too: a tap's made round with [roundClickable], not a clip, which
 * would cut them off.
 */
@Composable
fun Avatar(url: String?, size: Int, hidden: Boolean = false, modifier: Modifier = Modifier, live: Boolean = false, name: String? = null) {
    val colors = Parfait.colors
    Box(modifier.size(size.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.matchParentSize().clip(CircleShape).background(colors.raised).border(1.dp, colors.edge, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            val initial = name?.firstOrNull { it.isLetterOrDigit() }?.uppercase()
            when {
                // The small one Bluesky's CDN already keeps, below the large sizes, as the web shows it.
                url != null && !hidden -> AsyncImage(
                    if (size < 64) small(url) else url, null,
                    Modifier.matchParentSize(), contentScale = ContentScale.Crop,
                )
                initial != null && size >= 26 -> Text(initial, fontSize = (size * 0.4f).sp, fontWeight = FontWeight.Medium, color = colors.faint)
                else -> Icon(Icons.Person, null, Modifier.size((size * 0.62f).dp), tint = colors.faint.copy(alpha = 0.6f))
            }
        }
        if (live) {
            val big = size >= 64
            Box(
                Modifier.requiredSize((size + if (big) 6 else 4).dp)
                    .border((if (big) 3.0 else if (size >= 24) 2.0 else 1.5).dp, colors.live, CircleShape)
                    .semantics { contentDescription = "Live now" },
            )
            // Only where there's room for the word.
            if (size >= 36) {
                Text(
                    "LIVE",
                    Modifier.align(Alignment.BottomCenter).offset(y = (if (big) 8 else 6).dp)
                        .background(colors.live, RoundedCornerShape(4.dp)).padding(horizontal = (if (big) 6 else 4).dp),
                    fontSize = (if (big) 12 else 9).sp, fontWeight = FontWeight.Bold, letterSpacing = (if (big) 0.5 else 0.8).sp,
                    color = Color.White, lineHeight = (if (big) 15 else 12).sp,
                )
            }
        }
    }
}

/**
 * Someone's name with their handle under it, in a column; with no name, the handle alone, written as the name would be, as
 * the web has it. `note` is said after the handle, or in its place.
 */
@Composable
internal fun NameAndHandle(
    who: ProfileBasic, name: TextStyle = MaterialTheme.typography.titleMedium, handle: TextStyle = MaterialTheme.typography.bodyMedium, note: String? = null,
) {
    val colors = Parfait.colors
    Text(who.called, style = name, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    val under = listOfNotNull("@${who.handle}".takeIf { who.givenName != null }, note)
    if (under.isNotEmpty()) Text(under.joinToString(" · "), style = handle, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** What the account whose page this is has hidden or covered: whose pictures aren't shown to it. */
val LocalModeration = compositionLocalOf { ModerationOptions.defaults(null) }

/** Someone's picture (see [Avatar]), withheld where the account's settings withhold it: beside a name, in a list, on a pill. */
@Composable
fun PersonPicture(who: ProfileBasic, size: Int, modifier: Modifier = Modifier, live: Boolean = false) {
    val options = LocalModeration.current
    val hidden = remember(who, options) { Moderation.hidesPicture(who, options) }
    Avatar(who.avatar, size, hidden, modifier, live, who.name)
}

/** The time, as the app last told it, a minute at a time (see ParfaitRoot). */
val LocalNow = compositionLocalOf { Instant.now() }

/** Their stream, while they're live: gone once its time is up, without anything reloading. */
@Composable
fun ProfileBasic.liveNow(): LiveStatus.Stream? = live(LocalNow.current)

/** Tapped, with its ripple a circle the picture's size, rather than a clip that would cut its LIVE tag off. */
@Composable
fun Modifier.roundClickable(size: Int, onClick: () -> Unit): Modifier =
    clickable(remember { MutableInteractionSource() }, ripple(bounded = false, radius = (size / 2).dp), onClick = onClick)

/**
 * Someone streaming now, as the iOS app shows it on their profile right under who they are: a frame of it, what it's
 * called and where; tapped, it's watched there.
 */
@Composable
fun LiveCard(stream: LiveStatus.Stream) {
    val colors = Parfait.colors
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clip(PostSize.corner).border(1.dp, colors.line, PostSize.corner)
            .clickable(enabled = stream.url != null, onClickLabel = "Watch") { stream.url?.let(context::openInBrowser) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(112.dp).aspectRatio(16 / 9f).background(colors.raised)) {
            stream.thumb?.let { AsyncImage(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stream.title ?: "Live now", style = MaterialTheme.typography.titleSmall, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            stream.host?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        // It leaves the app: said as links that open elsewhere say it.
        if (stream.url != null) Icon(Icons.Outward, null, Modifier.padding(end = 12.dp).size(16.dp), tint = colors.faint)
    }
}

/**
 * A post in a feed or a thread: why it's here, who, when, what it says and carries, and what can be done with it.
 * `above` and `below` draw the thread's line through it, joining it to the post it answers and the one answering it;
 * a post with nothing under it in its thread ends with a hairline.
 */
@Composable
fun PostRow(
    given: PostView,
    actions: PostActions,
    interactions: Interactions,
    reason: FeedViewPost.Reason? = null,
    replyingTo: String? = null,
    above: Boolean = false,
    below: Boolean = false,
    /** Why it's here, said over it, where the caller knows better than the feed: a notification's. */
    said: Pair<ImageVector, String>? = null,
    /** In a thread's tree of replies: its picture smaller, and no line under it, the tree's own lines joining it. */
    small: Boolean = false,
    /** What it answers, where it's known here: shown above it at once, opened. */
    answers: PostView? = null,
    /** Kept for what's said under it, though a label on it is set to hide: folded, then. */
    foldsHidden: Boolean = false,
) {
    // As it is now: edited here since it was loaded, if it was.
    val post = interactions.asEdited(given)
    interactions.gone(post)?.let { gone ->
        GoneRow(post, gone, actions, interactions, above, below, small)
        return
    }
    val stands = interactions.changed(post.author.did)
    val asked = LocalAskedFor.current
    val moderation = remember(post, stands, actions.account.moderation, foldsHidden, asked) {
        val by = actions.account.moderation
        PostModeration.of(interactions.asSeen(post), by, asked = asked).let { if (foldsHidden && it.fold == null) it.copy(fold = PostModeration.hiding(post, by)) else it }
    }
    // Folded away, its author with it, until it's asked for.
    var uncovered by remember(post.uri) { mutableStateOf(false) }
    moderation.fold?.takeIf { !uncovered }?.let { fold ->
        FoldedRow(fold, above, below, small) { uncovered = true }
        return
    }
    // Replies sent from here, under it at once, joined by the thread's line, as the iOS app has them. Not under a post
    // the line carries on from (the conversation goes on under it there already, and its count says it's been
    // answered), nor where the page shows them already, nor in notifications, which are what others have done.
    val shows = LocalShownHere.current
    val sent = if (below || said != null) emptyList() else interactions.sentUnder(post.uri).filter { it.uri !in shows }
    if (sent.isEmpty()) {
        PostItself(post, moderation, actions, interactions, reason, replyingTo, above, below, said, small, answers)
        return
    }
    Column {
        PostItself(post, moderation, actions, interactions, reason, replyingTo, above, below = true, said, small, answers)
        sent.forEachIndexed { index, reply ->
            PostRow(reply, actions, interactions, above = true, below = index < sent.lastIndex, small = small)
        }
    }
}

/**
 * Where a post came from a custom feed that asks to be told what's done with its posts (its `acceptsInteractions`): the
 * service that makes it, and what it said about the post, to be given back. Its menu then offers Show more or less.
 */
data class FeedTell(val service: String, val feedContext: String?, val reqId: String?)

val LocalFeedTell = compositionLocalOf<FeedTell?> { null }

/**
 * The post a reply's being written to in the bar under the page: rows showing it keep it in sight right above the bar,
 * however tall the bar and the keyboard under it come to be (`bar`, in pixels). Asked again (`bring`) when what's answered
 * is tapped; `rows` counts those showing it, none meaning it's elsewhere, to be opened instead.
 */
class ReplyingHere(val uri: String, val bar: Int, val bring: Int, val rows: MutableIntState)

val LocalReplying = compositionLocalOf<ReplyingHere?> { null }

/** Kept in sight right above the reply bar, where it's the post being replied to (see [ReplyingHere]). */
@Composable
fun Modifier.keptInSight(uri: String): Modifier {
    val replying = LocalReplying.current
    if (replying == null || replying.uri != uri) return this
    val requester = remember { BringIntoViewRequester() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    DisposableEffect(replying.rows) {
        replying.rows.intValue++
        onDispose { replying.rows.intValue-- }
    }
    LaunchedEffect(replying.bring, replying.bar, size) {
        if (size == IntSize.Zero) return@LaunchedEffect
        // Once the keyboard's settled a moment: the post, and under it room for the bar.
        delay(80)
        requester.bringIntoView(Rect(0f, 0f, size.width.toFloat(), size.height.toFloat() + replying.bar))
    }
    return bringIntoViewRequester(requester).onSizeChanged { size = it }
}

/**
 * Whether the posts here were asked for: on their author's own profile, or the replies kept apart, once asked for. What the
 * account's own choices would fold (a mute, a muted word, a post it hid) is then shown at once, as on the web and the iOS app.
 */
val LocalAskedFor = staticCompositionLocalOf { false }

/** What the page shows already: a reply sent from here that it has isn't shown again under the post it answers. */
val LocalShownHere = compositionLocalOf<Set<String>> { emptySet() }

/** Whether the open post leaves out its pictures, link or quote: shown over its pictures, which are right above it. */
val LocalOpenPostHidesEmbed = staticCompositionLocalOf { false }

/**
 * Whether one of a post's menus is open, wherever it dropped: the post's lit while it is, so it's plain which one it's about.
 * Its row's own, as the same post can be on a page twice.
 */
@Stable
class PostLight {
    var on by mutableStateOf(false)
}

/** Lit softly, a rounded card of it, while one of its menus is open, as the iOS app lifts a post that's held. */
@Composable
private fun Modifier.lit(light: PostLight): Modifier {
    val ink = Parfait.colors.ink
    val lit by animateFloatAsState(if (light.on) 1f else 0f, tween(160), label = "lit")
    return drawBehind {
        if (lit == 0f) return@drawBehind
        val aside = 6.dp.toPx()
        val over = 3.dp.toPx()
        drawRoundRect(ink, Offset(aside, over), Size(size.width - aside * 2, size.height - over * 2), CornerRadius(18.dp.toPx()), alpha = 0.08f * lit)
    }
}

/** The post lit for as long as this is here: beside a menu of its that's open. */
@Composable
fun Lights(light: PostLight) = DisposableEffect(light) {
    light.on = true
    onDispose { light.on = false }
}

/** Whether a finger just put down goes on to scroll, rather than rest or tap: told as soon as it's one or the other. */
private suspend fun AwaitPointerEventScope.scrolls(down: PointerInputChange): Boolean {
    fun far(finger: PointerInputChange) = (finger.position - down.position).getDistance() > viewConfiguration.touchSlop
    return withTimeoutOrNull(80) {
        var finger = down
        while (finger.pressed && !far(finger)) finger = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
        far(finger)
    } ?: false
}

/** A post's own row, without the replies sent to it from here. */
@Composable
private fun PostItself(
    post: PostView,
    moderation: PostModeration,
    actions: PostActions,
    interactions: Interactions,
    reason: FeedViewPost.Reason?,
    replyingTo: String?,
    above: Boolean,
    below: Boolean,
    said: Pair<ImageVector, String>?,
    small: Boolean = false,
    answers: PostView? = null,
) {
    val colors = Parfait.colors
    val tell = LocalFeedTell.current
    val light = remember { PostLight() }
    val picture = if (small) PostSize.SMALL_AVATAR else PostSize.AVATAR
    // How tall the note over it is, for the thread's line to meet its picture under it.
    var noteHeight by remember { mutableIntStateOf(0) }
    val note = said ?: when {
        reason is FeedViewPost.Reason.Repost -> Icons.Repost to "Reposted by ${reason.by.name}"
        reason == FeedViewPost.Reason.Pin -> Icons.Pin to "Pinned"
        else -> null
    }
    // Its picture made smaller, while pictures scrolled under its column would come near it.
    var shrunk by remember { mutableStateOf(false) }
    val shrink by animateFloatAsState(if (shrunk) 0.8f else 1f, tween(200, easing = LinearOutSlowInEasing))
    val face = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val near = with(LocalDensity.current) { 8.dp.toPx() }
    // The room its pictures' strip runs on into: to the page's edges, under the picture column too, over a thread's
    // line, which goes on under them. Not in a tree, whose lines fold it. As on the web.
    val room = remember(small, near) {
        StripRoom(lead = if (small) 0.dp else PostSize.TEXT.dp, trail = 16.dp) { strip ->
            val at = face[0]
            shrunk = strip != null && at != null && at.isAttached && strip.isAttached &&
                at.size.height > at.localPositionOf(strip, Offset.Zero).y - near
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .keptInSight(post.uri)
            // Its conversation asked for as a finger rests on it or taps it, before it's opened: it's that much nearer. Not as
            // one comes down to scroll.
            .pointerInput(post.uri) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (!scrolls(down)) actions.lookAhead(post)
                }
            }
            .lit(light)
            .combinedClickable(onLongClickLabel = "Show options", onLongClick = { actions.onMenu(post, tell, light) }) { actions.openThread(post, answers) }
            .drawBehind {
                val x = (16 + picture / 2).dp.toPx()
                val top = 12.dp.toPx() + if (note != null) noteHeight + 6.dp.toPx() else 0f
                val width = 2.dp.toPx()
                // Unbroken from one picture to the next, as on the web and the iOS app: just under each picture's edge, and
                // after its foot as it's made smaller for a strip coming under it.
                val under = 1.dp.toPx()
                if (above) drawLine(colors.line, Offset(x, 0f), Offset(x, top + under), width)
                if (below) drawLine(colors.line, Offset(x, top + picture.dp.toPx() * shrink - under), Offset(x, size.height), width)
                else if (!small) drawLine(colors.line, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f)
            }
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
    ) {
        if (note != null) {
            val by = (reason as? FeedViewPost.Reason.Repost)?.by.takeIf { said == null }
            RowNote(note.first, note.second, Modifier.padding(bottom = 6.dp).onSizeChanged { noteHeight = it.height }, by?.let { { actions.openProfile(it) } })
        }
        Row {
            Box(
                Modifier.onPlaced { face[0] = it }.graphicsLayer {
                    scaleX = shrink
                    scaleY = shrink
                    transformOrigin = TransformOrigin(0.5f, 0f)
                },
            ) {
                val live = post.author.liveNow() != null
                Avatar(
                    post.author.avatar, picture, moderation.hidesAvatar,
                    // Passed over by TalkBack, their name beside it opening the same, but for saying they're live.
                    Modifier.semantics { if (!live) hideFromAccessibility() }.roundClickable(picture) { actions.openProfile(post.author) },
                    live = live, name = post.author.name,
                )
                // What's noted about their account, on their picture, clear of a live tag at its foot.
                LabelMark(
                    moderation.authorBadges, actions,
                    Modifier.align(if (live) Alignment.TopEnd else Alignment.BottomEnd).offset(x = 8.dp, y = if (live) (-8).dp else 8.dp),
                )
            }
            Spacer(Modifier.width(if (small) 10.dp else PostSize.GAP.dp))
            Column(Modifier.weight(1f)) {
                Byline(post.author, ago(post), edited = if (post.editedAt != null) ({ actions.openEditHistory(post) }) else null) { actions.openProfile(post.author) }
                Badges(moderation.badges, actions)
                if (replyingTo != null) {
                    Text(
                        "Replying to $replyingTo", Modifier.padding(top = 1.dp), style = MaterialTheme.typography.bodyMedium,
                        color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                CompositionLocalProvider(LocalStripRoom provides room) {
                    PostBody(post, moderation, actions, interactions, MaterialTheme.typography.bodyLarge, textTop = 3, embedTop = 8)
                }
                Counts(post, actions, interactions, light, Modifier.padding(top = 2.dp))
            }
        }
    }
}

/**
 * The post a thread is open on: its author over it, its words a size up, when it was made in full, and what can be
 * be done with it. A line from the post it answers, where there's one.
 */
@Composable
fun OpenPost(
    given: PostView, actions: PostActions, interactions: Interactions, above: Boolean,
    /** Where its thread's rules for replying are: a reply's are its thread's first post's. */
    gates: PostView? = null,
    /** Whether it's part of a long thread its author wrote as one, to be read as one. */
    readable: Boolean = false,
) {
    val colors = Parfait.colors
    // As it is now: edited here since it was loaded, if it was.
    val post = interactions.asEdited(given)
    val stands = interactions.changed(post.author.did)
    val moderation = remember(post, stands, actions.account.moderation) {
        PostModeration.of(interactions.asSeen(post), actions.account.moderation, DisplayContext.CONTENT_VIEW)
    }
    var uncovered by remember(post.uri) { mutableStateOf(false) }
    moderation.fold?.takeIf { !uncovered }?.let { fold ->
        FoldedRow(fold, above, below = false, small = false) { uncovered = true }
        return
    }
    val light = remember { PostLight() }
    Column(
        Modifier
            .fillMaxWidth()
            .keptInSight(post.uri)
            .lit(light)
            .drawBehind {
                val x = (16 + PostSize.AVATAR / 2).dp.toPx()
                // On behind its picture, which sits lower beside a name and handle taller than it, at a larger text size.
                if (above) drawLine(colors.line, Offset(x, 0f), Offset(x, (14 + PostSize.AVATAR - 4).dp.toPx()), 2.dp.toPx())
                drawLine(colors.line, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f)
            }
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(8.dp)).clickable { actions.openProfile(post.author) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                Avatar(post.author.avatar, PostSize.AVATAR, moderation.hidesAvatar, live = post.author.liveNow() != null, name = post.author.name)
                val live = post.author.liveNow() != null
                LabelMark(
                    moderation.authorBadges, actions,
                    Modifier.align(if (live) Alignment.TopEnd else Alignment.BottomEnd).offset(x = 8.dp, y = if (live) (-8).dp else 8.dp),
                )
            }
            Spacer(Modifier.width(PostSize.GAP.dp))
            Column {
                NameAndHandle(post.author)
            }
        }
        Badges(moderation.badges, actions, top = 6)
        // Shown over its own pictures, which are right above it, without them. Its strip on to the page's edges, as in a
        // feed: nothing's beside it here.
        CompositionLocalProvider(LocalStripRoom provides remember { StripRoom(16.dp, 16.dp) }) {
            PostBody(
                post, moderation, actions, interactions, MaterialTheme.typography.openPost, textTop = 12, embedTop = 12, selectable = true,
                here = true, embed = !LocalOpenPostHidesEmbed.current,
            )
        }
        // On as many lines as it takes, as the web wraps it.
        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(Ago.full(post.record.createdAt ?: post.indexedAt), Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.bodyMedium, color = colors.faint)
            // The app it was posted from, where it says: anyone's own words, so only as text.
            post.record.via?.let { Text(it, Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.bodyMedium, color = colors.faint) }
            // Edited, its versions a tap away, as on the web and the iOS app.
            if (post.editedAt != null) {
                Row(
                    Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Open the edit history") { actions.openEditHistory(post) }.padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Edit, null, Modifier.size(15.dp), tint = colors.faint)
                    Text("Edited", style = MaterialTheme.typography.bodyMedium, color = colors.faint)
                }
            }
            // Who can reply and quote, only when it's limited.
            InteractionLine(post, gates, actions, interactions)
            // Its author's thread, read as one, from its first post: beside when, a thing to do.
            if (readable) {
                Row(
                    Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Read thread") { actions.openReader(post) }.padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Read, null, Modifier.size(14.dp), tint = colors.faint)
                    Text("Read thread", style = MaterialTheme.typography.bodyMedium, color = colors.faint)
                }
            }
        }
        Counts(post, actions, interactions, light, Modifier.padding(top = 4.dp))
    }
}

/**
 * Who may reply to a post and quote it, beside its date on its own page, only when it's limited, as on the web and the iOS
 * app: on anyone else's, tapped, said in full; on your own, a reminder, and a way to change it (one that's open to all is
 * changed from the post's menu).
 */
@Composable
private fun InteractionLine(post: PostView, gates: PostView?, actions: PostActions, interactions: Interactions) {
    val account = actions.account
    val colors = Parfait.colors
    val own = post.author.did == account.viewer
    var explaining by remember { mutableStateOf(false) }
    // As just chosen here, which the page's copy of it doesn't know yet; for a reply, who may reply is its thread's to say.
    val chosen = if (own) interactions.gates(post) else null
    val gate = (gates ?: post).threadgate
    val limited = post.viewer?.replyDisabled == true
    // Who may reply, and whether that's nobody.
    val replies: Pair<String, Boolean>? = when {
        chosen != null && post.record.reply == null -> chosen.allow?.let { chosen.label to it.isEmpty() }
        gate?.allow != null -> gate.label to gate.allow.orEmpty().isEmpty()
        chosen == null && limited -> "Replies are limited" to true
        else -> null
    }
    val noQuotes = chosen?.let { !it.quotes } ?: (post.viewer?.embeddingDisabled == true)
    if (replies == null && !noQuotes) return
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = if (own) "Change who can reply or quote" else "Show who can reply or quote") {
                    if (own) actions.model.act { interactions.askGates(post, account, actions.say) } else explaining = true
                }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Only quoting off: the quote marks, the words saying it's off.
            Icon(if (replies == null) Icons.Quote else if (replies.second) Icons.Nobody else Icons.People, null, Modifier.size(14.dp), tint = colors.faint)
            Text(
                replies?.let { (words) -> words + if (noQuotes) ", quotes are off" else "" } ?: "Quotes are off",
                Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (own) Icon(Icons.Expand, null, Modifier.padding(start = 4.dp).size(12.dp), tint = colors.faint)
        }
        // What the line says in short, in full: who may reply, by name, and whether it can be quoted.
        Menu(explaining, { explaining = false }) {
            val thread = gates ?: post
            val details = listOfNotNull(
                thread.threadgate?.why(thread.author.handle) ?: "Replies to this post are limited.".takeIf { limited },
                "Quotes are off.".takeIf { post.viewer?.embeddingDisabled == true },
            )
            for (each in details) {
                Text(each, Modifier.widthIn(max = 280.dp).padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            }
        }
    }
}

/**
 * A post not shown, in one slim row, as on the web and the iOS app: a sign where its picture would be, the thread's line
 * on through it, and why.
 */
@Composable
internal fun AwayRow(
    why: String, above: Boolean, below: Boolean, small: Boolean, modifier: Modifier = Modifier, end: (@Composable () -> Unit)? = null,
) {
    val colors = Parfait.colors
    val picture = if (small) PostSize.SMALL_AVATAR else PostSize.AVATAR
    val sign = if (small) PostSize.SMALL_AVATAR else 32
    Row(
        modifier
            .fillMaxWidth()
            .drawBehind {
                val x = (16 + picture / 2).dp.toPx()
                val middle = size.height / 2
                if (above) drawLine(colors.line, Offset(x, 0f), Offset(x, middle), 2.dp.toPx())
                if (below) drawLine(colors.line, Offset(x, middle), Offset(x, size.height), 2.dp.toPx())
                else if (!small) drawLine(colors.line, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f)
            }
            // In a tree, its sign level with where the branch's line curves in to it.
            .heightIn(min = if (small) 52.dp else 56.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(picture.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(sign.dp).background(colors.raised, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Hide, null, Modifier.size(16.dp), tint = colors.faint)
            }
        }
        Spacer(Modifier.width(if (small) 10.dp else PostSize.GAP.dp))
        Text(why, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        end?.invoke()
    }
}

/** A post hidden or deleted here: said so, in its place, a hidden one with the way to show it again. */
@Composable
private fun GoneRow(post: PostView, gone: Interactions.Gone, actions: PostActions, interactions: Interactions, above: Boolean, below: Boolean, small: Boolean) {
    val hidden = gone == Interactions.Gone.HIDDEN
    AwayRow(if (hidden) "Post hidden" else "Post deleted", above, below, small) {
        if (hidden) {
            TextButton({ actions.model.act { interactions.setHidden(post, false, actions.account, actions.say) } }, Modifier.offset(x = 12.dp)) { Text("Undo") }
        }
    }
}

/** A post folded away, by a mute, a block or a label: why, and, where that's allowed, anywhere on it shows it. */
@Composable
private fun FoldedRow(cover: ModerationCover, above: Boolean, below: Boolean, small: Boolean, show: () -> Unit) {
    AwayRow(cover.label, above, below, small, Modifier.clickable(enabled = cover.canUncover, onClickLabel = "Show", onClick = show)) {
        if (cover.canUncover) Text("Show", style = MaterialTheme.typography.bodyMedium, color = Parfait.colors.muted)
    }
}

/** What a post says and carries. */
@Composable
private fun PostBody(
    post: PostView, moderation: PostModeration, actions: PostActions, interactions: Interactions, style: TextStyle, textTop: Int, embedTop: Int,
    selectable: Boolean = false,
    /** The post a page is of: its pictures opened, opening it goes back here. */
    here: Boolean = false,
    /** Whether what's attached is shown. */
    embed: Boolean = true,
) {
    if (post.record.text.isNotEmpty()) {
        // As written, or, chosen to be read translated, its translation, its mentions, links and hashtags still the post's.
        val translations = actions.model.translations
        val translated = translations.shown(post.uri)
        val words = @Composable {
            if (translated != null) {
                RichTextView(translated, Translation.facets(translated, post.record.text, post.record.facets), actions, Modifier.padding(top = textTop.dp), style = style)
            } else {
                RichTextView(post.record.text, post.record.facets, actions, Modifier.padding(top = textTop.dp), style = style)
            }
        }
        // An open post's words to be picked out and copied, as only the open post's are: a row's are a tap to open it.
        if (selectable) Copyable { words() } else words()
        TranslateLink(post, translations, actions)
    }
    if (!embed) return
    post.embed?.let { attached ->
        // Under its pictures once they're opened, with its buttons: a big picture leaves little of its post to tap.
        val from = remember(post, moderation.hidesAvatar, interactions, here) { MediaPost.of(post, moderation.hidesAvatar, actions, interactions, here) }
        CompositionLocalProvider(LocalQuotedVersion provides post.record.quotedCid, LocalMediaPost provides from) {
            EmbedView(attached, actions, moderation.media, Modifier.padding(top = embedTop.dp), post = post.uri)
        }
    }
}

/** Why a post sits here: a sign under the picture's right edge, its words lined up with the name; tapped, to whoever reposted it. */
@Composable
private fun RowNote(icon: ImageVector, text: String, modifier: Modifier = Modifier, open: (() -> Unit)? = null) {
    val faint = Parfait.colors.faint
    val sign = 15.dp
    Row(
        modifier.padding(start = PostSize.AVATAR.dp - sign).then(
            // A thin line: room around it for a finger. Past its words, the row is the post's.
            if (open != null) Modifier.overhang(6.dp, 6.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = open).padding(6.dp) else Modifier,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(sign), tint = faint)
        Spacer(Modifier.width(PostSize.GAP.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Who wrote it, then when, on one line: the name first, as much of it as fits; the handle in what's left; the time
 * always whole, at the end.
 */
@Composable
internal fun Byline(
    author: ProfileBasic, time: String,
    /** The post's been edited: the pencil before its time, smaller than it, to its versions. */
    edited: (() -> Unit)? = null,
    /** Edited, but its versions not opened from here: the pencil alone, as on a quote's card. */
    wasEdited: Boolean = false,
    openProfile: (() -> Unit)? = null,
) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    val handle = "@${author.handle}".takeIf { author.givenName != null }
    Layout(
        content = {
            Text(
                author.called, if (openProfile != null) Modifier.clickable(onClick = openProfile) else Modifier,
                style = type.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(handle ?: "", style = type.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (edited != null) {
                    Icon(
                        Icons.Edit, "Edited", Modifier.clip(CircleShape).clickable(onClickLabel = "Open the edit history", onClick = edited).padding(4.dp).size(12.dp),
                        tint = colors.faint,
                    )
                    Spacer(Modifier.width(2.dp))
                } else if (wasEdited) {
                    Icon(Icons.Edit, "Edited", Modifier.padding(end = 4.dp).size(12.dp), tint = colors.faint)
                }
                Text(time, style = type.bodyMedium, color = colors.faint, maxLines = 1)
            }
        },
    ) { (name, handleText, timeText), constraints ->
        val gap = 5.dp.roundToPx()
        val loose = Constraints(maxWidth = constraints.maxWidth)
        val timePlaced = timeText.measure(loose)
        val room = (constraints.maxWidth - timePlaced.width - 2 * gap).coerceAtLeast(0)
        val namePlaced = name.measure(Constraints(maxWidth = room))
        val left = room - namePlaced.width - gap
        // A handle cut to a few letters says nothing: left out.
        val handlePlaced = if (handle != null && left > 36.dp.roundToPx()) handleText.measure(Constraints(maxWidth = left)) else null
        val placed = listOfNotNull(namePlaced, handlePlaced, timePlaced)
        val baseline = placed.maxOf { it[FirstBaseline] }
        val height = placed.maxOf { baseline - it[FirstBaseline] + it.height }
        layout(constraints.maxWidth, height) {
            namePlaced.place(0, baseline - namePlaced[FirstBaseline])
            handlePlaced?.place(namePlaced.width + gap, baseline - handlePlaced[FirstBaseline])
            timePlaced.place(constraints.maxWidth - timePlaced.width, baseline - timePlaced[FirstBaseline])
        }
    }
}

/** A post folded away where it's a card (quoted) or read: the reason, and, where that's allowed, anywhere on it shows it. */
@Composable
fun Folded(cover: ModerationCover, modifier: Modifier = Modifier, show: () -> Unit) {
    val colors = Parfait.colors
    Row(
        modifier.fillMaxWidth().clip(PostSize.corner).background(colors.raised).clickable(enabled = cover.canUncover, onClick = show)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Hide, null, Modifier.size(18.dp), tint = colors.faint)
        Spacer(Modifier.width(8.dp))
        Text(cover.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (cover.canUncover) Text("Show", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
    }
}

/**
 * How a post's been taken, and the account's own part in it: replies, reposts, likes, each a fixed step from the last
 * where there's room; at the end, saving it for later and sharing it. Lit in gold when it's the account's own doing.
 */
@Composable
private fun Counts(post: PostView, actions: PostActions, interactions: Interactions, light: PostLight, modifier: Modifier = Modifier) {
    val colors = Parfait.colors
    val account = actions.account
    val tell = LocalFeedTell.current
    val done = interactions.of(post)
    val guest = account.isGuest
    // Felt as each is lit or taken back, as the iOS app has it.
    val haptics = LocalHapticFeedback.current
    fun felt(on: Boolean) = haptics.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
    Row(modifier.fillMaxWidth().bleed(8.dp), verticalAlignment = Alignment.CenterVertically) {
        CountSteps(Modifier.weight(1f)) {
            Count(Icons.Comment, interactions.replyCount(post), Modifier, enabled = !guest && post.viewer?.replyDisabled != true, label = "Reply") {
                actions.onReply(post)
            }
            // Reposted, or quoted: asked which, as on the web and the iOS app.
            var choosing by remember { mutableStateOf(false) }
            Box {
                Count(Icons.Repost, done.repostCount, Modifier, on = done.repost != null, enabled = !guest, label = "Repost or quote", lit = "Reposted") {
                    choosing = true
                }
                if (choosing) Lights(light)
                Menu(choosing, { choosing = false }) {
                    DropdownMenuItem(
                        { MenuText(if (done.repost != null) "Undo repost" else "Repost") },
                        {
                            choosing = false
                            felt(done.repost == null)
                            actions.model.act { interactions.toggleRepost(post, account) }
                        },
                        leadingIcon = { Icon(Icons.Repost, null, Modifier.size(20.dp), tint = Parfait.colors.muted) },
                    )
                    DropdownMenuItem(
                        { MenuText(if (post.viewer?.embeddingDisabled == true) "Quotes are off" else "Quote") },
                        { choosing = false; actions.onQuote(post) },
                        enabled = post.viewer?.embeddingDisabled != true,
                        leadingIcon = { Icon(Icons.Quote, null, Modifier.size(20.dp), tint = Parfait.colors.muted) },
                    )
                }
            }
            // Held, liked as another of your accounts instead: tapped, as this one.
            var likingAs by remember { mutableStateOf(false) }
            val others = actions.likeAsAccounts
            Box {
                Count(
                    Icons.Like, done.likeCount + OthersLikes.change(post, account.did), Modifier,
                    on = done.like != null, enabled = !guest, label = "Like", lit = "Liked",
                    hold = if (others.isNotEmpty()) ({ likingAs = true }) else null, holdLabel = "Like as another account",
                    filled = Icons.LikeFilled, flourish = Flourish.LIKE,
                ) {
                    felt(done.like == null)
                    actions.model.act { interactions.toggleLike(post, account) }
                }
                if (likingAs) Lights(light)
                Menu(likingAs, { likingAs = false }) {
                    MenuHeading("Like as")
                    for (other in others) {
                        DropdownMenuItem(
                            { MenuText(other.called, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            { likingAs = false; actions.likeAs(post, other) },
                            leadingIcon = { Avatar(other.profile?.avatar, 24) },
                        )
                    }
                }
            }
            // A pencil while a post of yours can still be edited, gone once the time's up: counting only for a post of
            // yours not edited yet, for anyone else's nothing runs.
            if (post.author.did == account.viewer && post.editedAt == null) EditPencil(post, actions, interactions)
        }
        // At the far end, as on the web and the iOS app: the post's menu, for a guest too, who can still share it; then the
        // bookmark, last so it's in the same place on every post.
        Plain(Icons.More, "More", clickLabel = "Show options") { actions.onMenu(post, tell, light) }
        if (!guest) {
            // Filled from its top as it's saved, its ribbon tugged and swinging, as the iOS app and the web have it.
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
    }
}

/**
 * A post's three counts, each a step from the last, and after them, at the far end, its pencil when it has one. The pencil
 * stands in the room the last count leaves, so the counts are in the same place on every post, with it or without, as on
 * the iOS app. Only where it would be over that count (a reply deep in a tree) do they close up to make room for it.
 */
@Composable
private fun CountSteps(modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val width = constraints.maxWidth
        val pencil = measurables.getOrNull(3)?.measure(Constraints())
        val most = 92.dp.roundToPx()
        var step = minOf(most, width / 3)
        // How far into the pencil's room for a finger the last count can come, clear of its sign.
        if (pencil != null && step * 2 + measurables[2].maxIntrinsicWidth(Constraints.Infinity) > width - pencil.width + 10.dp.roundToPx()) {
            step = minOf(most, (width - pencil.width) / 3)
        }
        val counts = measurables.take(3).map { it.measure(Constraints(maxWidth = step.coerceAtLeast(0))) }
        val height = maxOf(counts.maxOf { it.height }, pencil?.height ?: 0)
        layout(width, height) {
            counts.forEachIndexed { index, count -> count.placeRelative(step * index, (height - count.height) / 2) }
            pencil?.placeRelative(width - pencil.width, (height - pencil.height) / 2)
        }
    }
}

@Composable
internal fun Count(
    icon: ImageVector, count: Int, modifier: Modifier, on: Boolean = false, enabled: Boolean = true, label: String,
    /** What's said of it to TalkBack while it's lit. */
    lit: String? = null,
    /** Held: something else, said by `holdLabel`. */
    hold: (() -> Unit)? = null, holdLabel: String? = null,
    /** Its sign filled once it's lit (a heart), poured in as it's lit here. */
    filled: ImageVector? = null,
    /** How its sign moves as it's lit here and now. */
    flourish: Flourish? = null,
    action: () -> Unit,
) {
    val colors = Parfait.colors
    val tint = if (on) colors.gold else colors.faint
    // Whether the count changes with its being lit or taken back here, just now: rolled to its new number then, as a
    // counter's wheel turns; changed by a refresh, simply shown.
    var litWas by remember { mutableStateOf(on) }
    val rolls = on != litWas
    SideEffect { litWas = on }
    Box(modifier) {
        Row(
            Modifier.clip(CircleShape)
                .combinedClickable(enabled = enabled, onClickLabel = label, onLongClickLabel = holdLabel, onLongClick = hold, onClick = action)
                .semantics { if (on && lit != null) stateDescription = lit }
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (filled != null) {
                PouredSign(icon, filled, on, label, tint = tint, modifier = Modifier.size(18.dp).flourish(flourish, on), wave = flourish == Flourish.LIKE)
            } else {
                Icon(icon, label, Modifier.size(18.dp).flourish(flourish, on), tint = tint)
            }
            Spacer(Modifier.width(6.dp))
            // Nought is said by the sign alone. A new count rolls in: up from below as it grows, down from above as it shrinks.
            AnimatedContent(
                count,
                transitionSpec = {
                    if (!rolls) EnterTransition.None togetherWith ExitTransition.None
                    else {
                        val up = targetState > initialState
                        (slideInVertically(tween(300)) { if (up) it else -it } + fadeIn(tween(300))) togetherWith
                            (slideOutVertically(tween(300)) { if (up) -it else it } + fadeOut(tween(200))) using SizeTransform(clip = false)
                    }
                },
                label = "count",
            ) { shown ->
                Text(
                    if (shown > 0) compact(shown) else "", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    // Its sign's own gold, as on the web and the iOS app, not the one for words: the two read as one.
                    color = tint, maxLines = 1,
                )
            }
        }
    }
}

/** The way to edit a post of yours while there's time, before its menu and bookmark: looked at again each second, so it goes once the time's up. */
@Composable
private fun EditPencil(post: PostView, actions: PostActions, interactions: Interactions) {
    val now by produceState(Instant.now(), post.uri) {
        while (interactions.canEdit(post, actions.account, value)) {
            delay(1_000)
            value = Instant.now()
        }
    }
    if (!interactions.canEdit(post, actions.account, now)) return
    Plain(Icons.Edit, "Edit post, ${PostEditing.clock(PostEditing.timeLeft(interactions.asEdited(post), now))} left") {
        interactions.editing = interactions.asEdited(post)
    }
}

@Composable
private fun Plain(icon: ImageVector, label: String, on: Boolean = false, clickLabel: String = label, action: () -> Unit) {
    val colors = Parfait.colors
    Box(Modifier.clip(CircleShape).clickable(onClickLabel = clickLabel, onClick = action).padding(8.dp)) {
        Icon(icon, label, Modifier.size(18.dp), tint = if (on) colors.gold else colors.faint)
    }
}
