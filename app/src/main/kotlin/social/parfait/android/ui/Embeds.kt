package social.parfait.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.text.NumberFormat
import social.parfait.kit.Embed
import social.parfait.kit.LinkPlayer
import social.parfait.kit.ModerationCover
import social.parfait.kit.PostModeration
import social.parfait.kit.RichText
import social.parfait.kit.Route
import social.parfait.kit.StripLayout
import social.parfait.kit.gif

/**
 * What's attached to a post: its pictures, a video, a link's card, a post quoted. Media the account's settings cover is
 * covered as the web covers it (see [Covering]); `post` is the post it's on, for that to be remembered, and `quoted`,
 * whether it's inside a quote.
 */
@Composable
fun EmbedView(embed: Embed, actions: PostActions, cover: ModerationCover? = null, modifier: Modifier = Modifier, post: String? = null, quoted: Boolean = false) {
    val context = LocalContext.current
    Box(modifier) {
        when (embed) {
            is Embed.Images -> Covering(cover, post, quoted, actions) { veiled ->
                CompositionLocalProvider(LocalMediaVeiled provides veiled) { Pictures(embed.images, post) }
            }
            is Embed.Video -> Covering(cover, post, quoted, actions) { veiled ->
                // Sent as a GIF: played as one, looping and silent, no sound button or full screen.
                val gif = embed.video.gif
                when {
                    // Covered, only its still, blurred: nothing plays, or is heard, under the cover.
                    veiled -> CoveredStill(embed.video.thumbnail, embed.video.aspectRatio?.ratio ?: (16.0 / 9), if (gif == null) 480 else 360)
                    gif != null -> GifPost(gif, clamped(gif.ratio)) { Still(gif.poster ?: gif.image, gif.alt, gif.ratio, badge = "GIF") }
                    else -> VideoPost(embed.video, clamped(embed.video.aspectRatio?.ratio ?: (16.0 / 9)))
                }
            }
            is Embed.Link -> {
                val gif = embed.external.gif
                if (gif != null) {
                    Covering(cover, post, quoted, actions) { veiled ->
                        if (veiled) CoveredStill(gif.poster ?: gif.image, gif.ratio, 360)
                        else GifPost(gif, clamped(gif.ratio)) { Still(gif.poster ?: gif.image, gif.alt, gif.ratio, badge = "GIF") }
                    }
                } else {
                    // A link's card isn't covered, as on the web: its picture is the site's, not the post's. One to
                    // something its site plays, its player a tap away in the card's place.
                    val dark = Parfait.colors.dark
                    val player = remember(embed.external.uri, dark) { LinkPlayer.of(embed.external.uri, dark) }
                    val openIt: () -> Unit = { actions.open(embed.external.uri) { context.openInBrowser(it) } }
                    if (player != null) PlayerCard(embed.external, player, openIt) else LinkCard(embed.external, openIt)
                }
            }
            is Embed.Record -> QuoteCard(embed.record, actions)
            is Embed.RecordWithMedia -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EmbedView(embed.withMedia, actions, cover, post = post, quoted = quoted)
                QuoteCard(embed.record, actions)
            }
            is Embed.Unknown -> Unit
        }
    }
}

/** Whether the pictures drawn here are under a cover: each blurred in its own frame. */
val LocalMediaVeiled = staticCompositionLocalOf { false }

/**
 * Media as the web covers it: in its place and at its shape, blurred past making out, with why over it and the way to
 * see it, so nothing moves when it's shown; seen, a small way to cover it again in its corner. Where it may not be seen
 * at all, or in a quote (its own post is where it's shown), only why.
 */
@Composable
private fun Covering(cover: ModerationCover?, post: String?, quoted: Boolean, actions: PostActions, media: @Composable (veiled: Boolean) -> Unit) {
    if (cover == null) return media(false)
    if (!cover.canUncover || quoted) return CoverNote(cover.label)
    val kept = actions.model.uncoveredMedia
    var shownHere by remember { mutableStateOf(false) }
    val shown = if (post != null) post in kept else shownHere
    fun show(now: Boolean) {
        if (post == null) shownHere = now else if (now) kept.add(post) else kept.remove(post)
    }
    Box {
        media(!shown)
        if (!shown) {
            Box(
                Modifier.matchParentSize().clickable(onClickLabel = "Show") { show(true) }
                    .semantics(mergeDescendants = true) { contentDescription = "${cover.label}: show" },
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    Modifier.background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Hide, null, Modifier.size(14.dp), tint = Color.White.copy(alpha = 0.8f))
                    Text(cover.label, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                    Text("Show", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = Color.White)
                }
            }
        } else {
            Row(
                Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.6f))
                    .clickable(onClickLabel = "Hide again") { show(false) }.padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Hide, null, Modifier.size(12.dp), tint = Color.White)
                Text("Hide", style = MaterialTheme.typography.labelMedium, color = Color.White)
            }
        }
    }
}

/** Why a post's media isn't shown, in its place: where it may not be seen at all, or in a quote. Nothing of it fetched. */
@Composable
private fun CoverNote(label: String) {
    val colors = Parfait.colors
    Row(
        Modifier.fillMaxWidth().border(1.dp, colors.line, PostSize.corner).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Hide, null, Modifier.size(14.dp), tint = colors.faint)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
    }
}

/** A video's or a GIF's still, blurred under its cover, at the shape the player would take. */
@Composable
private fun CoveredStill(url: String?, ratio: Double, most: Int) {
    CompositionLocalProvider(LocalMediaVeiled provides true) {
        Tile(url, "", Modifier.heightIn(max = most.dp).aspectRatio(clamped(ratio)))
    }
}

/** A picture alone keeps its shape, short of a very tall one taking the whole screen, as the iOS app has it. */
private fun clamped(ratio: Double?): Float {
    val shape = ratio?.takeIf { it.isFinite() && it > 0 } ?: 1.5
    return shape.coerceIn(0.75, 10.0).toFloat()
}

/**
 * A post's pictures. One, at its own shape. Several, as a strip that slides sideways: each at its own shape, all the
 * same height, the next one peeking in at the edge, and dots under it for how many and which is in view. Tapped, a
 * picture opens to be looked at properly, growing out of its place in the post (see [Stage]).
 */
@Composable
private fun Pictures(images: List<Embed.Image>, post: String?) {
    val stage = LocalStage.current
    val from = LocalMediaPost.current
    val open = { index: Int -> stage?.opened = Stage.Opened.Pictures(images, index, post, from = from) }
    val single = images.singleOrNull()
    if (single != null) {
        Still(single.thumb, single.alt, single.aspectRatio?.ratio, place = single.thumb) { open(0) }
        return
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val room = maxWidth.value.toDouble()
        val layout = remember(images, room) { StripLayout.of(images.map { it.aspectRatio?.ratio ?: 1.0 }, room) }
        val list = rememberLazyListState()
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LazyRow(
                state = list,
                modifier = Modifier.fillMaxWidth().height(layout.height.dp),
                horizontalArrangement = Arrangement.spacedBy(StripLayout.GAP.dp),
                userScrollEnabled = layout.scrolls,
                flingBehavior = rememberSnapFlingBehavior(list),
                contentPadding = PaddingValues(0.dp),
            ) {
                itemsIndexed(images) { index, image ->
                    Tile(image.thumb, image.alt, Modifier.width(layout.widths[index].dp).height(layout.height.dp), place = image.thumb) { open(index) }
                }
            }
            if (layout.scrolls) {
                val shown by remember(list) {
                    derivedStateOf { if (!list.canScrollForward) images.lastIndex else list.firstVisibleItemIndex }
                }
                Dots(images.size, shown)
            }
        }
    }
}

/** How many pictures a strip has, and which is in view, lit in gold. */
@Composable
private fun Dots(count: Int, at: Int) {
    val colors = Parfait.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
        repeat(count) { index ->
            Box(Modifier.size(6.dp).clip(CircleShape).background(if (index == at) colors.gold else colors.line))
        }
    }
}

/**
 * A picture in a post: rounded, its edge drawn where it'd melt into the paper, and its description noted. Where it
 * opens, it tells the stage where it is, by `place`, to grow out of it.
 */
@Composable
private fun Tile(url: String?, alt: String, modifier: Modifier, badge: String? = null, place: String? = null, open: (() -> Unit)? = null) {
    val colors = Parfait.colors
    val stage = LocalStage.current
    // Under a cover: blurred past making out, and not opened.
    val veiled = LocalMediaVeiled.current
    // On a shade only until it's here, as the iOS app has it: under it, the shade showed through what's clear in one.
    var arrived by remember(url) { mutableStateOf(false) }
    Box(
        modifier
            .then(if (place != null) Modifier.picturePlace(stage, place) else Modifier)
            .clip(PostSize.corner).then(if (arrived) Modifier else Modifier.background(colors.raised)).border(1.dp, colors.edge, PostSize.corner)
            .then(if (open != null && !veiled) Modifier.clickable(onClickLabel = "Open picture", onClick = open) else Modifier),
    ) {
        AsyncImage(
            url, if (veiled) null else alt.ifEmpty { null }, Modifier.matchParentSize().then(if (veiled) Modifier.blur(28.dp) else Modifier),
            contentScale = ContentScale.Crop,
            onSuccess = { arrived = true },
        )
        if (veiled) return@Box
        val mark = badge ?: "ALT".takeIf { alt.isNotBlank() }
        if (mark != null) {
            // Its description, a tap on ALT away, in a popup at the badge, as the iOS app's: not only once it's opened.
            val readable = badge == null
            var reading by remember { mutableStateOf(false) }
            Box(Modifier.align(Alignment.BottomStart)) {
                Text(
                    mark,
                    Modifier.then(if (readable) Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Read the description") { reading = true } else Modifier)
                        .padding(8.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    style = MaterialTheme.typography.labelSmall, color = Color.White,
                )
                if (readable) {
                    DropdownMenu(reading, { reading = false }, Modifier.widthIn(max = 320.dp), shape = RoundedCornerShape(16.dp), containerColor = colors.lifted) {
                        Text(alt, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                    }
                }
            }
        }
    }
}

/** One picture at its own shape, no taller than 480. */
@Composable
private fun Still(url: String?, alt: String, ratio: Double?, badge: String? = null, place: String? = null, open: (() -> Unit)? = null) {
    Tile(url, alt, Modifier.heightIn(max = 480.dp).aspectRatio(clamped(ratio)), badge, place, open)
}

/** A link as a card: its picture, its title, how the page describes itself, and the site it's on, last. */
@Composable
private fun LinkCard(external: Embed.External, open: () -> Unit) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    Column(Modifier.fillMaxWidth().clip(PostSize.corner).border(1.dp, colors.line, PostSize.corner).clickable(onClick = open)) {
        if (external.thumb != null) {
            AsyncImage(external.thumb, null, Modifier.fillMaxWidth().aspectRatio(1.91f).background(colors.raised), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(external.title.ifEmpty { external.uri }, style = type.titleSmall, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (external.description.isNotEmpty()) {
                Text(external.description, style = type.bodyMedium, color = colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            external.host?.let {
                Text(it, Modifier.padding(top = 2.dp), style = type.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The version of the post it quotes a post points to, for the quote's card: another may be shown now, edited since. */
val LocalQuotedVersion = compositionLocalOf<String?> { null }

/** A post quoted, framed inside the one quoting it, smaller, its words cut short; or what stands in its place. */
@Composable
fun QuoteCard(quote: Embed.Quote, actions: PostActions) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    val frame = Modifier.fillMaxWidth().clip(PostSize.corner).border(1.dp, colors.line, PostSize.corner)
    when (quote) {
        is Embed.Quote.Post -> {
            val quoted = quote.post
            val moderation = remember(quoted, actions.account.moderation) { PostModeration.of(quoted, actions.account.moderation) }
            var uncovered by remember(quoted.uri) { mutableStateOf(false) }
            val fold = moderation.fold
            if (fold != null && !uncovered) {
                Folded(fold) { uncovered = true }
                return
            }
            Column(
                frame.clickable { actions.model.push(Route.Thread(quoted.uri), titled(quoted.author.name, quoted.record.text, quoted.record.facets), quoted.author.avatar) }.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(quoted.author.avatar, 18, moderation.hidesAvatar)
                    Spacer(Modifier.width(6.dp))
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text(quoted.author.name, style = type.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Spacer(Modifier.width(5.dp))
                        Text("@${quoted.author.handle}", style = type.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    }
                    // The time at the far end, as on a post of its own; edited, the pencil before it.
                    if (quoted.editedAt != null) {
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Edit, "Edited", Modifier.size(12.dp), tint = colors.faint)
                    }
                    quoted.indexedAt?.let {
                        Spacer(Modifier.width(4.dp))
                        Text(Ago.short(it), style = type.bodyMedium, color = colors.faint, maxLines = 1)
                    }
                }
                // The post quoting it points to the version it quoted: another is shown now.
                val version = LocalQuotedVersion.current
                if (quoted.editedAt != null && version != null && quoted.cid != null && version != quoted.cid) {
                    Text("Edited after it was quoted", style = type.bodyMedium, color = colors.faint)
                }
                if (quoted.record.text.isNotEmpty()) {
                    // With its formatting only: its links are plain words here, where the whole card leads to the post.
                    RichTextView(quoted.record.text, RichText.formattingOnly(quoted.record.facets), actions, maxLines = 6, style = type.bodyMedium)
                }
                quoted.embeds.firstOrNull()?.media?.let { media ->
                    // Under its pictures once they're opened: the quoted post's own, opened by its address.
                    val from = remember(quoted, moderation.hidesAvatar) { MediaPost.of(quoted, moderation.hidesAvatar, actions) }
                    CompositionLocalProvider(LocalMediaPost provides from) {
                        EmbedView(media, actions, moderation.media, Modifier.padding(top = 4.dp), post = quoted.uri, quoted = true)
                    }
                }
            }
        }
        is Embed.Quote.Blocked -> Note(frame, "Post blocked")
        is Embed.Quote.Unavailable -> Note(frame, "Post ${quote.why}")
        is Embed.Quote.Feed -> Shared(frame, quote.feed.avatar, Icons.Feed, quote.feed.displayName, "Feed by @${quote.feed.creator.handle}") {
            actions.model.push(Route.Feed(quote.feed.uri), quote.feed.displayName, quote.feed.avatar)
        }
        is Embed.Quote.List -> Shared(
            frame, quote.list.avatar, Icons.List, quote.list.name, "${if (quote.list.isModeration) "Moderation list" else "List"} by @${quote.list.creator.handle}",
        ) { actions.model.push(Route.FeedList(quote.list.uri), quote.list.name, quote.list.avatar) }
        is Embed.Quote.StarterPack -> Shared(
            frame, null, Icons.StarterPack, quote.pack.name,
            listOfNotNull("Starter pack by @${quote.pack.creator.handle}", quote.pack.people?.let { if (it == 1) "1 person" else "${NumberFormat.getIntegerInstance().format(it)} people" }).joinToString(" · "),
        ) { actions.model.push(Route.StarterPack(quote.pack.uri), quote.pack.name) }
        is Embed.Quote.Other -> Note(frame, "Something this version can't show yet")
    }
}

@Composable
private fun Note(frame: Modifier, text: String) {
    val colors = Parfait.colors
    Row(frame.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Hide, null, Modifier.size(16.dp), tint = colors.faint)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
    }
}

/** A feed, list or starter pack shared in a post: its picture, or its kind's sign, its name, and whose it is. */
@Composable
private fun Shared(frame: Modifier, image: String?, sign: ImageVector, title: String, byline: String, open: () -> Unit) {
    val colors = Parfait.colors
    Row(frame.clickable(onClick = open).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)).background(colors.raised), contentAlignment = Alignment.Center) {
            if (image != null) AsyncImage(image, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            else Icon(sign, null, Modifier.size(18.dp), tint = colors.muted)
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(byline, style = MaterialTheme.typography.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
