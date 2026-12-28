package social.parfait.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import social.parfait.android.AccountContext
import social.parfait.android.trouble
import social.parfait.kit.Embed
import social.parfait.kit.MediaTile
import social.parfait.kit.NotificationFilter
import social.parfait.kit.NotificationRow
import social.parfait.kit.PostModeration
import social.parfait.kit.PostView
import social.parfait.kit.ProfileBasic
import social.parfait.kit.RichText
import social.parfait.kit.notifications

/** The account's notifications, a list for each kind, as they were left; the full one read is seen, and the dot goes out. */
class NotificationsState {
    class Listing {
        var rows by mutableStateOf<List<NotificationRow>>(emptyList())
        var failure by mutableStateOf<String?>(null)
        /** Whether reading on from its end failed: tried again when asked. */
        var stuck by mutableStateOf(false)
        var started by mutableStateOf(false)
        /** Something's come in since it was read: read again when it's next looked at. */
        var behind by mutableStateOf(false)
        /** Being read ahead, before it's shown (see prepare). */
        var preparing by mutableStateOf(false)
        var ended by mutableStateOf(false)
        var cursor: String? = null
        val list = LazyListState()
    }

    var filter by mutableStateOf(NotificationFilter.ALL)
    private val lists = NotificationFilter.entries.associateWith { Listing() }
    val listing: Listing get() = lists.getValue(filter)
    var loading by mutableStateOf(false)
        private set
    var loadingMore by mutableStateOf(false)
        private set

    /**
     * A filter's notifications read ahead, as the section beside the one shown, so it's there when it's swiped to: never
     * marking anything seen, which only the full list does once it's looked at, and not shown as the page loading.
     */
    suspend fun prepare(account: AccountContext, which: NotificationFilter) {
        val did = account.viewer ?: return
        val listing = lists.getValue(which)
        if (listing.started) return
        listing.started = true
        listing.preparing = true
        try {
            val page = account.client.notifications(which, null, did, account.moderation)
            val (rows, keptFurther) = NotificationRow.lay(page.rows, listing.rows)
            listing.rows = rows
            listing.failure = null
            if (!keptFurther) {
                listing.cursor = page.cursor
                listing.ended = page.cursor == null
            }
        } catch (cancelled: CancellationException) {
            listing.started = false
            throw cancelled
        } catch (failure: Exception) {
            listing.failure = trouble(failure, "Couldn't load notifications.")
        } finally {
            listing.preparing = false
        }
    }

    /**
     * From the top again, laid over what's shown. Only the full list marks them seen: Bluesky marks everything up to a
     * moment, not one kind, and that would clear likes and follows not yet looked at.
     */
    suspend fun refresh(account: AccountContext) {
        val did = account.viewer ?: return
        val filter = filter
        val listing = lists.getValue(filter)
        listing.started = true
        listing.behind = false
        loading = true
        try {
            val page = account.client.notifications(filter, null, did, account.moderation)
            val (rows, keptFurther) = NotificationRow.lay(page.rows, listing.rows)
            listing.rows = rows
            listing.failure = null
            // Something new: the other kinds' lists are behind now, not only this one.
            if (page.rows.any { !it.isRead }) lists.forEach { (kind, other) -> if (kind != filter && other.started) other.behind = true }
            if (!keptFurther) {
                listing.cursor = page.cursor
                listing.ended = page.cursor == null
            }
            if (filter != NotificationFilter.ALL) return
            account.readNotifications(page.newest)
        } catch (cancelled: CancellationException) {
            // The page left the screen meanwhile: not a failure, and read again when it's back.
            listing.started = false
            throw cancelled
        } catch (failure: Exception) {
            listing.failure = trouble(failure, "Couldn't load notifications.")
        } finally {
            loading = false
        }
    }

    suspend fun more(account: AccountContext) {
        val did = account.viewer ?: return
        val filter = filter
        val listing = lists.getValue(filter)
        val cursor = listing.cursor ?: return
        if (loading || loadingMore || listing.ended) return
        loadingMore = true
        listing.stuck = false
        try {
            val page = account.client.notifications(filter, cursor, did, account.moderation)
            // Read again from the top meanwhile: this isn't what comes after it.
            if (listing.cursor != cursor) return
            val have = listing.rows.map { it.id }.toSet()
            listing.rows = listing.rows + page.rows.filter { it.id !in have }
            listing.cursor = page.cursor
            listing.ended = page.cursor == null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            listing.stuck = true
        } finally {
            loadingMore = false
        }
    }
}

private val NotificationFilter.icon: ImageVector
    get() = when (this) {
        NotificationFilter.ALL -> Icons.SectionNotifications
        NotificationFilter.CONVERSATIONS -> Icons.SectionReplies
        NotificationFilter.FOLLOWERS -> Icons.SectionFollows
    }

private val NotificationFilter.title: String
    get() = when (this) {
        NotificationFilter.ALL -> "All"
        NotificationFilter.CONVERSATIONS -> "Replies"
        NotificationFilter.FOLLOWERS -> "Follows"
    }

private val NotificationFilter.empty: String
    get() = when (this) {
        NotificationFilter.ALL -> "Nothing yet. Replies, likes and new followers show up here."
        NotificationFilter.CONVERSATIONS -> "No replies, mentions or quotes yet."
        NotificationFilter.FOLLOWERS -> "No new followers yet."
    }

private val NotificationRow.Reason.symbol: ImageVector
    get() = when (this) {
        NotificationRow.Reason.LIKE, NotificationRow.Reason.LIKE_VIA_REPOST, NotificationRow.Reason.MANY_LIKE, NotificationRow.Reason.FEED_LIKE -> Icons.Like
        NotificationRow.Reason.REPOST, NotificationRow.Reason.REPOST_VIA_REPOST, NotificationRow.Reason.MANY_REPOST -> Icons.Repost
        NotificationRow.Reason.FOLLOW, NotificationRow.Reason.FOLLOW_BACK -> Icons.Followed
        NotificationRow.Reason.CONTACT_MATCH -> Icons.Contact
        NotificationRow.Reason.STARTER_PACK_JOINED -> Icons.StarterPack
        NotificationRow.Reason.REPLY, NotificationRow.Reason.THREAD_REPLY -> Icons.Reply
        NotificationRow.Reason.MENTION -> Icons.Mention
        NotificationRow.Reason.QUOTE -> Icons.Quote
        NotificationRow.Reason.SUBSCRIBED_POST, NotificationRow.Reason.MANY_POSTS -> Icons.Bell
        NotificationRow.Reason.VERIFIED -> Icons.Verified
        NotificationRow.Reason.UNVERIFIED -> Icons.Unverified
    }

/** Over someone's post: what they did by posting it. */
private val NotificationRow.Reason.said: String
    get() = when (this) {
        NotificationRow.Reason.THREAD_REPLY -> "Replied in your thread"
        NotificationRow.Reason.MENTION -> "Mentioned you"
        NotificationRow.Reason.QUOTE -> "Quoted your post"
        NotificationRow.Reason.SUBSCRIBED_POST -> "Posted"
        else -> "Replied to your post"
    }

/** After a name: what they did. */
private fun NotificationRow.Reason.did(count: Int): String = when (this) {
    NotificationRow.Reason.LIKE -> "liked your post"
    NotificationRow.Reason.REPOST -> "reposted your post"
    NotificationRow.Reason.LIKE_VIA_REPOST -> "liked your repost"
    NotificationRow.Reason.REPOST_VIA_REPOST -> "reposted your repost"
    NotificationRow.Reason.FOLLOW -> "followed you"
    NotificationRow.Reason.FOLLOW_BACK -> "followed you back"
    NotificationRow.Reason.FEED_LIKE -> "liked your feed"
    NotificationRow.Reason.MANY_LIKE -> "liked $count of your posts"
    NotificationRow.Reason.MANY_REPOST -> "reposted $count of your posts"
    NotificationRow.Reason.MANY_POSTS -> "posted $count times"
    NotificationRow.Reason.STARTER_PACK_JOINED -> "joined via your starter pack"
    NotificationRow.Reason.VERIFIED -> "verified you"
    NotificationRow.Reason.UNVERIFIED -> "removed your verification"
    NotificationRow.Reason.CONTACT_MATCH -> "is in your contacts"
    NotificationRow.Reason.REPLY, NotificationRow.Reason.THREAD_REPLY -> "replied"
    NotificationRow.Reason.MENTION -> "mentioned you"
    NotificationRow.Reason.QUOTE -> "quoted you"
    NotificationRow.Reason.SUBSCRIBED_POST -> "posted"
}

/**
 * The account's notifications: someone talking to you as their post, to answer in place; reactions as a line each,
 * with who and what about. New ones marked in gold down the edge. Which kinds, over the bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(state: NotificationsState, actions: PostActions, interactions: Interactions, bottom: Int) {
    val account = actions.account
    val colors = Parfait.colors
    val scope = rememberCoroutineScope()
    val listing = state.listing
    // Read when first looked at, and again when it's come back to with something new.
    LaunchedEffect(state, state.filter, account.did) {
        // After any read of it already under way: made ready ahead, or stopped as the page was drawn again.
        snapshotFlow { state.loading || listing.preparing }.first { !it }
        if (!listing.started || listing.behind || account.unread > 0) state.refresh(account)
    }
    val scrolled = remember(listing) { Scrolled(listing.list) }
    ReadsOn(scrolled, 5, { listing.rows.size.takeIf { !state.loading && !state.loadingMore && !listing.stuck } }) { state.more(account) }
    Box(Modifier.fillMaxSize()) {
        Refreshing(
            state.loading && listing.rows.isNotEmpty(), { state.refresh(account) },
            scrolled = scrolled,
            hasNew = { state.filter == NotificationFilter.ALL && account.unread > 0 },
        ) {
            if (listing.rows.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    val failure = listing.failure
                    when {
                        state.loading || listing.preparing || !listing.started -> Waiting()
                        failure != null -> TryAgain(failure) { scope.launch { state.refresh(account) } }
                        else -> Text(state.filter.empty, style = MaterialTheme.typography.bodyLarge, color = colors.faint, textAlign = TextAlign.Center)
                    }
                }
                return@Refreshing
            }
            LazyColumn(Modifier.fillMaxSize(), state = listing.list, contentPadding = pagePadding(bottom)) {
                items(listing.rows, key = { it.id }) { row ->
                    // New since last looked at: a gold line down the edge. Rows touch, so the new ones read as one run.
                    Box(Modifier.drawWithContent {
                        drawContent()
                        if (!row.isRead) drawRect(colors.gold, size = Size(3.dp.toPx(), size.height))
                    }.semantics { if (!row.isRead) stateDescription = "New" }) {
                        val post = row.post
                        if (row.reason.isConversation && post != null) {
                            PostRow(post, actions, interactions, said = row.reason.symbol to saidOver(row, post))
                        } else {
                            ReactionRow(row, actions, interactions)
                        }
                    }
                }
                if (state.loadingMore) item("more") { OnItsWay() }
                if (listing.stuck) {
                    item("stuck") { TryAgain("Couldn't load more.", Modifier.fillMaxWidth().padding(16.dp)) { scope.launch { state.more(account) } } }
                }
            }
        }
        Sections(
            NotificationFilter.entries.map { it.title to it.icon }, state.filter.ordinal, { state.filter = NotificationFilter.entries[it] },
            overBar(bottom),
            prepare = { state.prepare(account, NotificationFilter.entries[it]) },
        )
    }
}

/** A reply to someone else under your post: to whom, or that it carries on their own. */
private fun saidOver(row: NotificationRow, post: PostView): String {
    val who = row.answers
    if (row.reason != NotificationRow.Reason.THREAD_REPLY || who == null) return row.reason.said
    return if (who.did == post.author.did) "Continued their reply" else "Replied to ${who.called}"
}

/**
 * A reaction. Down its left, where a post's picture would be, its kind's sign and when, each level with the line it goes
 * with, as the web has them: the sign with the faces, the time with the sentence's first line. Grey, every kind alike:
 * the faces and pictures beside them are what's looked at, not a column of colour. Beside it, who did it, a line saying so, and your post, faintly; at the far end, the post's picture,
 * small. Tapped, it opens the post, or the person where there's no post.
 */
@Composable
private fun ReactionRow(row: NotificationRow, actions: PostActions, interactions: Interactions) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    val post = row.post
    // Left as it was, for the next of them to be opened, by going to one and back.
    var unfolded by rememberSaveable(row.id) { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable {
                if (post != null) actions.openThread(post) else row.authors.firstOrNull()?.let(actions::openProfile)
            }
            .drawBehind { drawLine(colors.line, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The kind, centred on the row of faces, Follow back or not.
                Box(Modifier.width(PostSize.AVATAR.dp), contentAlignment = Alignment.Center) {
                    Icon(row.reason.symbol, null, Modifier.size(20.dp), tint = colors.muted)
                }
                Spacer(Modifier.width(PostSize.GAP.dp))
                Faces(row.authors, actions, Modifier.weight(1f))
                if (row.reason == NotificationRow.Reason.FOLLOW && row.others == 0) {
                    row.authors.firstOrNull()?.let { FollowBack(it, actions, interactions) }
                }
            }
            Row {
                // When, in the sign's column, on the sentence's first line.
                Text(
                    Ago.short(row.indexedAt), Modifier.width(PostSize.AVATAR.dp).alignByBaseline(),
                    style = type.bodySmall, color = colors.faint, textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
                    // Made to fit where the phone's text is large.
                    autoSize = TextAutoSize.StepBased(with(LocalDensity.current) { 8.dp.toSp() }, type.bodySmall.fontSize, 0.5.sp),
                )
                Spacer(Modifier.width(PostSize.GAP.dp))
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = colors.ink, fontWeight = FontWeight.Medium)) { append(row.authors.firstOrNull()?.name ?: "") }
                        append(
                            when (row.others) {
                                0 -> " "
                                1 -> " and 1 other "
                                else -> " and ${row.others} others "
                            }
                        )
                        append(row.reason.did(row.count))
                    },
                    Modifier.weight(1f).alignByBaseline(), style = type.bodyLarge, color = colors.muted,
                )
            }
            // What it's about, under the sentence.
            Column(Modifier.padding(start = (PostSize.AVATAR + PostSize.GAP).dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (row.posts.size > 1) {
                    for (each in if (unfolded) row.posts else row.posts.take(1)) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 22.dp).clickable { actions.openThread(each) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            thumb(each, actions)?.let { (it, covered) ->
                                AsyncImage(it, null, Modifier.size(22.dp).clip(RoundedCornerShape(5.dp)).veiled(covered), contentScale = ContentScale.Crop)
                                Spacer(Modifier.width(8.dp))
                            }
                            // Several people's: whose it is first.
                            val by = each.author.name.takeIf { row.reason == NotificationRow.Reason.MANY_POSTS && row.others > 0 }
                            (shown(each) ?: by?.let { Line(null, "") })?.let { PostLine(it, by) }
                        }
                    }
                    Text(
                        if (unfolded) "Show less" else "Show all ${row.posts.size}",
                        Modifier.clip(RoundedCornerShape(6.dp)).clickable { unfolded = !unfolded }.padding(vertical = 2.dp),
                        style = type.bodyMedium, color = colors.muted,
                    )
                } else {
                    (row.feedName?.let { Line(null, it) } ?: post?.let(::shown))?.let { PostLine(it) }
                }
            }
        }
        row.thumb?.let {
            Spacer(Modifier.width(PostSize.GAP.dp))
            AsyncImage(
                it, null,
                Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(colors.raised).veiled(row.thumbCovered)
                    .border(1.dp, colors.edge, RoundedCornerShape(8.dp)),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

/** A line about a post: its words, or, where it has none, what it has instead after an icon saying what that is. */
private class Line(val icon: ImageVector?, val text: String, val iconAlt: String = "")

/**
 * How a post starts, on one line. With no words of its own: a link by its title, a quote by what it quotes, each after
 * its icon, so it isn't read as the post's own words, as on the web; pictures, a video or a GIF by nothing, their
 * picture beside it saying it.
 */
private fun shown(post: PostView): Line? {
    val words = RichText.plainLine(post.record.text, post.record.facets)
    if (words.isNotEmpty()) return Line(null, words)
    if (MediaTile.of(post) != null) return null
    val link = post.embed?.media as? Embed.Link
    if (link != null) return Line(Icons.Link, link.external.title.ifEmpty { link.external.host ?: link.external.uri }, "Link")
    val quoted = (post.embed?.quote as? Embed.Quote.Post)?.post ?: return null
    val theirs = RichText.plainLine(quoted.record.text, quoted.record.facets)
    return Line(Icons.SectionQuotes, quoted.author.name + if (theirs.isEmpty()) "" else ": $theirs", "Quoted post")
}

/** A post's line, faint, on one line, its icon in the words' size and colour; after who wrote it, where that's to be told. */
@Composable
private fun PostLine(line: Line, by: String? = null) {
    val muted = Parfait.colors.muted
    val faint = Parfait.colors.faint
    val icon = line.icon
    Text(
        buildAnnotatedString {
            if (by != null) withStyle(SpanStyle(color = muted, fontWeight = FontWeight.Medium)) { append("$by ") }
            if (icon != null) {
                appendInlineContent("icon", line.iconAlt)
                append(" ")
            }
            append(line.text)
        },
        style = MaterialTheme.typography.bodyMedium, color = faint, maxLines = 1, overflow = TextOverflow.Ellipsis,
        inlineContent = if (icon == null) emptyMap() else mapOf(
            "icon" to InlineTextContent(Placeholder(1.em, 1.em, PlaceholderVerticalAlign.TextCenter)) {
                Icon(icon, null, Modifier.fillMaxSize(), tint = faint)
            },
        ),
    )
}

/**
 * The small picture standing for a post with no words, and whether it's covered, blurred then; none where its media
 * may not be seen at all.
 */
private fun thumb(post: PostView, actions: PostActions): Pair<String, Boolean>? {
    if (RichText.plainLine(post.record.text, post.record.facets).isNotEmpty()) return null
    val cover = PostModeration.of(post, actions.account.moderation).media
    if (cover?.canUncover == false) return null
    return MediaTile.of(post)?.thumb?.let { it to (cover != null) }
}

/** A small picture the account's settings cover: blurred, too much to make out, as the web shows one. */
private fun Modifier.veiled(covered: Boolean): Modifier = if (covered) unseen(8.dp) else this

/** The faces of who did it, newest first, overlapping a little: as many as fit. */
@Composable
private fun Faces(authors: List<ProfileBasic>, actions: PostActions, modifier: Modifier = Modifier) {
    val paper = Parfait.colors.paper
    Box(modifier.height(31.dp)) {
        authors.take(7).forEachIndexed { index, who ->
            PersonPicture(
                who, 28,
                Modifier.padding(start = (24 * index).dp).border(1.5.dp, paper, CircleShape).semantics { contentDescription = who.called }.roundClickable(28) { actions.openProfile(who) },
                live = who.liveNow() != null,
            )
        }
    }
}

/** Following someone who just followed you, right there; once followed, it says so, and can be undone. */
@Composable
private fun FollowBack(who: ProfileBasic, actions: PostActions, interactions: Interactions) {
    val account = actions.account
    if (account.isGuest) return
    val colors = Parfait.colors
    val already = remember(who.did) { who.viewer?.following != null }
    val following = interactions.viewer(who).following != null
    if (already && following) return
    val felt = LocalHapticFeedback.current
    FollowToggle(
        following,
        { now ->
            felt.performHapticFeedback(if (now) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
            actions.model.act { interactions.toggleFollow(who, account, actions.say) }
        },
        quiet = colors.faint,
    ) { Text(if (following) "Following" else "Follow back", style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false) }
}
