package social.parfait.android.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.coroutines.cancellation.CancellationException
import social.parfait.android.AccountContext
import social.parfait.android.trouble
import social.parfait.kit.Bluesky
import social.parfait.kit.Embed
import social.parfait.kit.FeedEvent
import social.parfait.kit.FeedInteraction
import social.parfait.kit.Page
import social.parfait.kit.PostView
import social.parfait.kit.ProfileBasic
import social.parfait.kit.Reporting
import social.parfait.kit.Route
import social.parfait.kit.WebLink
import social.parfait.kit.XrpcClient
import social.parfait.kit.feedService
import social.parfait.kit.report
import social.parfait.kit.reporting
import social.parfait.kit.sendInteractions
import social.parfait.kit.threadFrom

/** Something to be sure of before it's done: deleting a post, blocking someone. */
private sealed interface Asking {
    data class Delete(val post: PostView) : Asking

    /** A post of the account's and the rest of its thread after it, found first, as the web and the iOS app ask it. */
    data class DeleteThread(val posts: List<PostView>) : Asking
    data class Block(val who: ProfileBasic) : Asking

}

/** How wide a post's menu is at its widest, in dp. */
const val POST_MENU = 300

/**
 * What can be done with a post besides answering it: shared, copied, opened in the browser; for whoever's signed in,
 * its thread muted, the post hidden, pinned or deleted if it's theirs, or its author muted, blocked or reported if not.
 * The same under the post's "…" as when it's held: a menu dropped where the finger came down, as the iOS app's is, over
 * the post rather than in a sheet. Placed by its caller, at that spot.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostMenu(post: PostView, actions: PostActions, interactions: Interactions, tell: FeedTell? = null, close: () -> Unit) {
    val account = actions.account
    val context = LocalContext.current
    val colors = Parfait.colors
    var asking by remember { mutableStateOf<Asking?>(null) }
    var reporting by remember { mutableStateOf<Reporting.Subject?>(null) }
    var listing by remember { mutableStateOf(false) }
    val own = post.author.did == account.viewer
    val link = WebLink.post(post.uri)

    fun later(work: suspend () -> Unit) {
        close()
        actions.model.act(work)
    }

    // Asking first (deleting, blocking), or reporting, in the menu's place.
    Menu(reporting == null && asking == null && !listing, close, Modifier.widthIn(min = 240.dp, max = POST_MENU.dp)) {
        // Which post it's about is plain from the post, lit under it; said to TalkBack.
        Column(Modifier.semantics { paneTitle = "Post by ${post.author.name}" }) {
            MenuRow(Icons.Outward, "Open in new tab") {
                close()
                actions.openInNewTab(post)
            }
            OpenAsRows(actions.openAs) { other ->
                close()
                actions.openAs(post, other)
            }
            // Side by side, as the iOS app has them in rows of three: the menu as short as it can be.
            ShareRow(link, WebLink.post(post.uri, onBsky = true), actions.say, close)
            // Its words; its record as it's stored, on pds.ls, as the web offers; its video, as it was posted.
            val video = (post.embed?.media as? Embed.Video)?.video
            QuickRow {
                if (post.record.text.isNotEmpty()) {
                    Quick(Icons.Copy, "Copy post") {
                        close()
                        copy(context, "Post", post.record.text, actions.say, "Text copied")
                    }
                }
                Quick(Marks.PDSls, "PDSls", "Open in PDSls") {
                    close()
                    actions.outside("https://pds.ls/${post.uri}")
                }
                if (video != null) {
                    Quick(Icons.Download, "Save video") { later { saveVideo(context, video, actions.say) } }
                }
            }
            // A feed that asks to be told: more or fewer like this, sent at once.
            if (tell != null && !account.isGuest) {
                QuickRow {
                    for ((more, words) in listOf(true to "Show more", false to "Show less")) {
                        Quick(if (more) Icons.MoreLikeThis else Icons.LessLikeThis, words, "$words like this") {
                            later {
                                val session = account.session ?: return@later
                                val event = if (more) FeedEvent.MORE else FeedEvent.LESS
                                try {
                                    XrpcClient.feedService(tell.service, session)
                                        .sendInteractions(listOf(FeedInteraction(post.uri, event.rawValue, tell.feedContext, tell.reqId)))
                                    actions.say("Feedback sent")
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    actions.say("Couldn't send feedback")
                                }
                            }
                        }
                    }
                }
            }
            // One section, as the iOS app has it: a divider fewer.
            if (!account.isGuest) {
                Rule()
                val muted = interactions.isThreadMuted(post)
                MenuRow(if (muted) Icons.Bell else Icons.BellOff, if (muted) "Unmute thread" else "Mute thread") {
                    later { interactions.toggleThreadMute(post, account, actions.say) }
                }
                if (interactions.mayHide(post, account)) {
                    val hidden = interactions.isReplyHidden(post)
                    MenuRow(if (hidden) Icons.Show else Icons.Hide, if (hidden) "Unhide reply" else "Hide reply for everyone") {
                        later { interactions.toggleReplyHidden(post, account, actions.say) }
                    }
                }
                if (interactions.ownQuoted(post, account) != null) {
                    val detached = interactions.isDetached(post)
                    MenuRow(if (detached) Icons.Link else Icons.Detach, if (detached) "Reattach quote" else "Detach quote") {
                        later { interactions.toggleDetached(post, account, actions.say) }
                    }
                }
                if (!own) {
                    // Hidden before, and come across again (folded in a thread, or on its own page): the way back.
                    val hidden = interactions.isHidden(post, account)
                    MenuRow(if (hidden) Icons.Show else Icons.Hide, if (hidden) "Show post again" else "Hide post for me") {
                        later { interactions.setHidden(post, !hidden, account, actions.say) }
                    }
                }
                if (own) {
                    // Once, in its first minutes, as Bluesky allows. How long is left is in the editor, counting down: a
                    // menu's would stand still.
                    if (interactions.canEdit(post, account)) {
                        MenuRow(Icons.Edit, "Edit post") {
                            close()
                            interactions.editing = interactions.asEdited(post)
                        }
                    }
                    val pinned = interactions.isPinned(post)
                    MenuRow(Icons.Pin, if (pinned) "Unpin from profile" else "Pin to profile") {
                        later { interactions.togglePin(post, account, actions.say) }
                    }
                    MenuRow(Icons.WhoCanReply, "Who can reply or quote") { later { interactions.askGates(post, account, actions.say) } }
                    MenuRow(Icons.Delete, "Delete post", danger = true) { asking = Asking.Delete(post) }
                    // Carried on by more of the account's own, in a thread of its: all of them from here, as the web
                    // offers. How many is found, then asked about.
                    if (interactions.mayHaveThread(post, account)) {
                        MenuRow(Icons.DeleteThread, "Delete thread", danger = true) {
                            actions.model.act {
                                try {
                                    val thread = account.client.threadFrom(post)
                                    asking = if (thread.size > 1) Asking.DeleteThread(thread) else Asking.Delete(post)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    actions.say("Couldn't load the rest of the thread")
                                }
                            }
                        }
                    }
                } else {
                    MenuRow(Icons.Report, "Report post") { reporting = Reporting.Subject.Post(post.uri, post.cid) }
                    val who = post.author
                    val stands = interactions.viewer(who)
                    MenuRow(if (stands.muted) Icons.Unmute else Icons.Mute, if (stands.muted) "Unmute account" else "Mute account") {
                        later { interactions.toggleMute(who, account, actions.say) }
                    }
                    MenuRow(Icons.ModerationLists, "Add to lists") { listing = true }
                    MenuRow(Icons.Report, "Report account") { reporting = Reporting.Subject.Account(who.did) }
                    if (stands.blocking != null) {
                        MenuRow(Icons.Unblock, "Unblock account") { later { interactions.toggleBlock(who, account, actions.say) } }
                    } else {
                        MenuRow(Icons.Block, "Block account", danger = true) { asking = Asking.Block(who) }
                    }
                }
            }
        }
    }

    when (val ask = asking) {
        is Asking.Delete -> Confirm(
            "Delete this post?", "This can't be undone.", "Delete",
            dismiss = { asking = null; close() },
        ) { later { interactions.delete(ask.post, account, actions.say) } }
        is Asking.DeleteThread -> Confirm(
            "Delete ${ask.posts.size} posts?",
            // From its first post, all of it goes; from further down, from there on.
            if (ask.posts.first().record.reply == null) "Other people's replies will remain. This can't be undone."
            else "Your earlier posts and other people's replies will remain. This can't be undone.",
            "Delete ${ask.posts.size} posts",
            dismiss = { asking = null; close() },
        ) { later { interactions.deleteThread(ask.posts, account, actions.say) } }
        is Asking.Block -> Confirm(
            "Block @${ask.who.handle}?",
            "Neither of you will see the other's posts, and they won't be able to follow, mention, or reply to you. Blocks are public.",
            "Block", dismiss = { asking = null; close() },
        ) { later { interactions.toggleBlock(ask.who, account, actions.say) } }
        null -> Unit
    }
    reporting?.let { subject ->
        ReportSheet(subject, actions, close = { reporting = null; close() })
    }
    if (listing) AddToLists(post.author, actions) { listing = false; close() }
}

/** Onto the clipboard, said so where Android doesn't say it itself: it does from Android 13. */
fun copy(context: Context, label: String, text: String, say: ((String) -> Unit)? = null, said: String? = null) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, text))
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && said != null) say?.invoke(said)
}

/** Shared, or its link copied, parfait's or bsky.app's: side by side, as the iOS app has them for a post and a profile. */
@Composable
internal fun ShareRow(link: String?, bsky: String?, say: (String) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    if (link == null) return
    QuickRow {
        Quick(Icons.Share, "Share") {
            close()
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), null))
        }
        Quick(Marks.Parfait, "parfait", "Copy parfait link") {
            close()
            copy(context, "Link", link, say, "Link copied")
        }
        if (bsky != null) {
            Quick(Marks.Bluesky, "bsky.app", "Copy bsky.app link") {
                close()
                copy(context, "Link", bsky, say, "bsky.app link copied")
            }
        }
    }
}

/** Things done at once, side by side, as the iOS app has them in rows of three: each a sign over a word, on a tile of its own. */
@Composable
internal fun QuickRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), content = content)
}

@Composable
internal fun RowScope.Quick(icon: ImageVector, word: String, label: String = word, action: () -> Unit) {
    val colors = Parfait.colors
    Column(
        Modifier.weight(1f).pressSpring(0.94f).clip(RoundedCornerShape(14.dp)).background(colors.ink.copy(alpha = 0.05f))
            .clickable(onClickLabel = label, role = Role.Button, onClick = action)
            .semantics(mergeDescendants = true) { contentDescription = label }
            .padding(top = 10.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = colors.muted)
        Text(word, style = MaterialTheme.typography.labelMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A menu item's words, as the iOS app's: at 16, where Material's are 14 and medium. In the item's own colour unless one's
 * given, so one that's off still looks it.
 */
@Composable
fun MenuText(text: String, color: Color = Color.Unspecified, maxLines: Int = Int.MAX_VALUE, overflow: TextOverflow = TextOverflow.Clip) =
    Text(text, style = MaterialTheme.typography.bodyLarge, color = color, maxLines = maxLines, overflow = overflow)

/** One thing in a menu, as the iOS app's: its sign at 20, muted, beside its words. */
@Composable
fun MenuRow(icon: ImageVector, label: String, danger: Boolean = false, action: () -> Unit) {
    val colors = Parfait.colors
    DropdownMenuItem(
        { Text(label, style = MaterialTheme.typography.bodyLarge, color = if (danger) colors.liveInk else colors.ink) }, action,
        leadingIcon = { Icon(icon, null, Modifier.size(20.dp), tint = if (danger) colors.liveInk else colors.muted) },
    )
}

/**
 * Your other accounts, to open something as one of them, as the web and the iOS app have it: one row, "Open as"; tapped,
 * the accounts under it, each by name with its picture.
 */
@Composable
private fun OpenAsRows(others: List<AccountContext>, open: (AccountContext) -> Unit) {
    if (others.isEmpty()) return
    val colors = Parfait.colors
    var showing by remember { mutableStateOf(false) }
    MenuRow(Icons.Account, "Open as") { showing = !showing }
    if (showing) {
        for (other in others) {
            DropdownMenuItem(
                {
                    Text(
                        if (other.isGuest) "Guest" else other.called, style = MaterialTheme.typography.bodyLarge, color = colors.ink,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                },
                { open(other) },
                Modifier.padding(start = 24.dp),
                leadingIcon = { Avatar(other.profile?.avatar, 24) },
            )
        }
    }
}

@Composable
private fun Rule() {
    MenuLine(Modifier.padding(vertical = 4.dp))
}

/** Asking before something that can't be taken back, the doing of it in red. */
@Composable
fun Confirm(title: String, text: String?, act: String, dismiss: () -> Unit, cancel: String = "Cancel", confirm: () -> Unit) = AskDialog(
    title, dismiss,
    confirm = { TextButton({ dismiss(); confirm() }) { Text(act, color = Parfait.colors.liveInk) } },
    cancel = { TextButton(dismiss) { Text(cancel, color = Parfait.colors.ink) } },
    text = text?.let { words -> { Text(words) } },
)

/**
 * A report to Bluesky's moderators, as the web makes one: what kind of thing it is, then which exactly, then anything
 * to add.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportSheet(subject: Reporting.Subject, actions: PostActions, close: () -> Unit) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    var group by remember { mutableStateOf<Reporting.Group?>(null) }
    var reason by remember { mutableStateOf<Reporting.Reason?>(null) }
    var note by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // Where it goes, when another moderation service subscribed to takes it too: Bluesky's, until another's chosen.
    var to by remember { mutableStateOf<String?>(null) }
    val session = actions.account.session ?: return

    ModalBottomSheet(
        onDismissRequest = close, sheetState = wholeSheet(held = sending), containerColor = colors.paper,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = group == null),
    ) {
        // Back a step at a time, as its own arrow goes.
        BackHandler(group != null) { if (!sending) { if (reason != null) reason = null else group = null } }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
            Row(Modifier.padding(start = 8.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                if (group != null) {
                    IconButton({ if (reason != null) reason = null else group = null }, enabled = !sending) {
                        Icon(Icons.Back, "Back", tint = colors.ink)
                    }
                } else {
                    Spacer(Modifier.width(12.dp))
                }
                Text(
                    when {
                        reason != null -> reason!!.label
                        group != null -> group!!.label
                        subject is Reporting.Subject.Post -> "Report post"
                        else -> "Report account"
                    },
                    Modifier.semantics { heading() }, style = type.titleLarge, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            val chosenGroup = group
            val chosenReason = reason
            when {
                chosenGroup == null -> {
                    Text("What's the problem?", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = type.bodyMedium, color = colors.faint)
                    LazyColumn {
                        items(Reporting.groups, key = { it.id }) { each ->
                            Column(Modifier.fillMaxWidth().clickable { group = each }.padding(horizontal = 20.dp, vertical = 12.dp)) {
                                Text(each.label, style = type.titleMedium, color = colors.ink)
                                Text(each.about, style = type.bodyMedium, color = colors.faint)
                            }
                        }
                    }
                }
                chosenReason == null -> LazyColumn {
                    items(chosenGroup.reasons, key = { it.value }) { each ->
                        Text(
                            each.label, Modifier.fillMaxWidth().clickable { reason = each }.padding(horizontal = 20.dp, vertical = 16.dp),
                            style = type.bodyLarge, color = colors.ink,
                        )
                    }
                }
                // Where there's hardly any room (a phone on its side, its keyboard up), all of it scrolled.
                else -> BoxWithConstraints {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()).heightIn(max = maxOf(maxHeight, 300.dp)).padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Where it can go, for the reason picked: Bluesky first, then others that take it.
                        val targets = remember(chosenReason) { Reporting.targets(actions.account.moderation.services, subject, chosenReason.value) }
                        val chosen = targets.firstOrNull { it.did == to } ?: targets.firstOrNull()
                        // However many there are, scrolled, with where it's going and sending it staying under them.
                        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (targets.size > 1) {
                                Column {
                                    Text("Send to", Modifier.padding(bottom = 4.dp), style = type.titleSmall, color = colors.faint)
                                    for (each in targets) {
                                        Row(
                                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                                .selectable(chosen?.did == each.did, enabled = !sending, role = Role.RadioButton) { to = each.did }
                                                .heightIn(min = 48.dp).padding(horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(each.name, Modifier.weight(1f), style = type.bodyLarge, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (chosen?.did == each.did) Tick(size = 20.dp)
                                        }
                                    }
                                }
                            }
                            OutlinedTextField(
                                note, { if (it.length <= Reporting.MAX_NOTE) note = it }, Modifier.fillMaxWidth().heightIn(min = 120.dp),
                                placeholder = { Text("Anything moderators should know (optional)") }, enabled = !sending,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            )
                        }
                        Text(
                            if (chosen == null || chosen.did == Bluesky.LABELER) "Your report will be sent to Bluesky's moderators." else "Your report will be sent to ${chosen.name}.",
                            style = type.bodyMedium, color = colors.faint,
                        )
                        error?.let { Text(it, style = type.bodyMedium, color = colors.liveInk) }
                        Button(
                            {
                                sending = true
                                error = null
                                actions.model.act {
                                    try {
                                        val other = chosen?.takeIf { it.did != Bluesky.LABELER }
                                        if (other != null) {
                                            XrpcClient.reporting(session, other.did).report(subject, other.reasonType, note)
                                            actions.say("Reported to ${other.name}.")
                                        } else {
                                            XrpcClient.reporting(session).report(subject, chosenReason.value, note)
                                            actions.say("Reported to Bluesky's moderators.")
                                        }
                                        close()
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        error = trouble(failure, "Couldn't send your report.")
                                    } finally {
                                        sending = false
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(), enabled = !sending,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.ink, contentColor = colors.paper),
                            shapes = ButtonDefaults.shapes(),
                        ) { Text(if (sending) "Sending…" else "Send report") }
                    }
                }
            }
        }
    }
}

/** A post opened in a tab of its own, and gone to, as the web's menu does; beside the one in front, where two are shown. */
fun PostActions.openInNewTab(post: PostView) {
    account.telling?.interacted(post.uri, FeedEvent.CLICKTHROUGH)
    // Shown at once, while the rest of its conversation is read.
    model.opening[post.uri] = post
    val page = Page(Route.Thread(post.uri), post.pageTitle, post.author.avatar)
    model.changeTabs {
        if (twoShown()) showBeside(open(page, account.did, inBackground = true)) else openNew(page, account.did)
    }
}
