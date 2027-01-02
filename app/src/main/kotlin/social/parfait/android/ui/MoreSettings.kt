package social.parfait.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch
import social.parfait.android.Pushing
import social.parfait.android.trouble
import social.parfait.kit.ModInbox
import social.parfait.kit.NotificationPreferences
import social.parfait.kit.PostNotices
import social.parfait.kit.PostView
import social.parfait.kit.Reporting
import social.parfait.kit.SettingsSection
import social.parfait.kit.XrpcClient
import social.parfait.kit.appeal
import social.parfait.kit.inboxActioned
import social.parfait.kit.inboxReports
import social.parfait.kit.inboxStanding
import social.parfait.kit.markInboxSeen
import social.parfait.kit.mayReadInbox
import social.parfait.kit.name
import social.parfait.kit.notificationPreferences
import social.parfait.kit.postNotices
import social.parfait.kit.postSubscriptions
import social.parfait.kit.posts
import social.parfait.kit.push
import social.parfait.kit.quietly
import social.parfait.kit.reporting
import social.parfait.kit.setNotificationPreference
import social.parfait.kit.setPostNotices
import social.parfait.kit.setPostSubscription

// Notifications

/** What each kind of notification is called, as the iOS app and the web name them. */
private val NotificationPreferences.Kind.title: String
    get() = when (this) {
        NotificationPreferences.Kind.REPLY -> "Replies"
        NotificationPreferences.Kind.MENTION -> "Mentions"
        NotificationPreferences.Kind.QUOTE -> "Quotes"
        NotificationPreferences.Kind.LIKE -> "Likes"
        NotificationPreferences.Kind.REPOST -> "Reposts"
        NotificationPreferences.Kind.LIKE_VIA_REPOST -> "Likes on your reposts"
        NotificationPreferences.Kind.REPOST_VIA_REPOST -> "Reposts of your reposts"
        NotificationPreferences.Kind.FOLLOW -> "New followers"
        NotificationPreferences.Kind.STARTERPACK_JOINED -> "Signed up with your starter pack"
        NotificationPreferences.Kind.SUBSCRIBED_POST -> "Posts from people you're notified about"
        NotificationPreferences.Kind.VERIFIED -> "Verified"
        NotificationPreferences.Kind.UNVERIFIED -> "Verification removed"
    }

/** Changed here at once, saved behind, and put back with a word if Bluesky won't take it. */
private fun changing(actions: PostActions, undo: () -> Unit, otherwise: String = "Couldn't change that", save: suspend () -> Unit) {
    actions.model.act {
        try {
            save()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            undo()
            actions.say(otherwise)
        }
    }
}

/** What's to be done before notifications can be pushed to the phone, if anything. */
@Composable
private fun PushStanding(standing: Pushing.Standing, actions: PostActions) {
    val context = LocalContext.current
    when (standing) {
        Pushing.Standing.SIGN_IN_AGAIN ->
            SettingsRow("Sign in again to get push notifications") { actions.model.signInAgain = actions.account }
        Pushing.Standing.NO_CARRIER ->
            SettingsRow("Install a UnifiedPush app to get push notifications") { context.openInBrowser("https://unifiedpush.org/users/distributors/") }
        Pushing.Standing.TURNED_OFF -> SettingsRow("Notifications are off for parfait in Settings") { context.openNotificationSettings() }
        Pushing.Standing.UNKNOWN, Pushing.Standing.READY -> {}
    }
}

/**
 * Which notifications the account gets, as the web and the iOS app lay it out: each kind from everyone, only people you
 * follow, or off; then being told when people post, both ways: who may be told of your posts, and whose you're told of.
 */
@Composable
fun NotificationSettings(actions: PostActions) {
    val account = actions.account
    val did = account.viewer ?: return
    val preferences = rememberFetched(did) { account.client.notificationPreferences() }
    val notices = rememberFetched(did) { account.repo.postNotices(did) }

    preferences.Shown("Couldn't load your notification settings.") { shown ->
        val pushing = actions.model.pushing
        val standing = pushing.standing(account)
        val wanted = pushing.kinds(did)
        SettingsGroup {
            PushStanding(standing, actions)
            for (kind in NotificationPreferences.Kind.entries) {
                val setting = shown.settings[kind] ?: NotificationPreferences.Setting(include = "all", list = true)
                // Put back by itself if it can't be saved, any other changed meanwhile left as it is; `then`, only once it is.
                fun save(next: NotificationPreferences.Setting, then: () -> Unit = {}) {
                    val now = shown.copy(settings = shown.settings + (kind to next))
                    preferences.value = now
                    changing(actions, { preferences.value = preferences.value?.let { it.copy(settings = it.settings + (kind to setting)) } }) {
                        account.client.setNotificationPreference(kind, next)
                        pushing.changed(now, account)
                        then()
                    }
                }
                if (kind.filterable) {
                    val push = kind.push
                    val off = setting.from == NotificationPreferences.From.OFF
                    val pushed = standing == Pushing.Standing.READY && !off && push in wanted
                    // Each kind a row of its own, who it's from said at its end and changed from its menu, as the iOS app has it.
                    MenuRow(
                        kind.title,
                        listOf(
                            NotificationPreferences.From.EVERYONE to "Everyone", NotificationPreferences.From.FOLLOWS to "People you follow",
                            NotificationPreferences.From.OFF to "Off",
                        ),
                        setting.from,
                        also = "Push".takeIf { pushed },
                        more = push?.takeIf { standing == Pushing.Standing.READY && !off }?.let {
                            {
                                DropdownMenuItem(
                                    { MenuText("Push notifications") }, { pushing.choose(it, !pushed, account) },
                                    trailingIcon = { if (pushed) Tick("On") },
                                )
                            }
                        },
                    ) { from ->
                        save(setting.from(from)) {
                            // Turned off, it isn't pushed either; turned on again, it is.
                            if (push != null && off != (from == NotificationPreferences.From.OFF)) pushing.choose(push, off, account)
                        }
                    }
                } else {
                    Toggle(kind.title, setting.list != false) { on -> save(setting.copy(list = on)) }
                }
            }
        }
    }

    // Being told when people post, both ways, as the iOS app has it: who may be told of yours, and whose you're told of.
    Heading("When people post")
    SettingsGroup {
        notices.Shown("Couldn't load who can get notified when you post.") { now ->
            SegmentedChoice(
                "Who can get notified when you post", null,
                listOf(PostNotices.FOLLOWERS to "Followers", PostNotices.MUTUALS to "Mutuals", PostNotices.NONE to "No one"), now,
            ) { choice ->
                notices.value = choice
                changing(actions, { notices.value = now }, "Couldn't change who can get notified") { account.repo.setPostNotices(choice, did) }
            }
        }
        // Whose posts you're told of: a page of its own.
        SettingsRow(SettingsSection.POST_SUBSCRIPTIONS.title) { actions.openSettings(SettingsSection.POST_SUBSCRIPTIONS) }
    }
}

/** The people whose posts the account's told of, each a way to their profile, and to stop being told. */
@Composable
fun PostSubscriptions(actions: PostActions) {
    val account = actions.account
    val colors = Parfait.colors
    val subscribed = rememberFetched(account.did) { account.client.postSubscriptions().first }
    subscribed.Shown("Couldn't load the people you're notified about.") { people ->
        if (people.isEmpty()) Note("You can get notified when people post from the Following button on their profile.")
        SettingsGroup { for (who in people) {
            Row(Modifier.fillMaxWidth().clickable { actions.openProfile(who) }.padding(start = SETTINGS_INSET.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                PersonPicture(who, PostSize.AVATAR)
                Spacer(Modifier.width(PostSize.GAP.dp))
                Column(Modifier.weight(1f)) {
                    NameAndHandle(who)
                }
                TextButton({
                    subscribed.value = people.filter { it.did != who.did }
                    changing(actions, { subscribed.value = subscribed.value.orEmpty() + who }, "Couldn't turn that off") { account.client.setPostSubscription(who.did, posts = false, replies = false) }
                }) { Text("Turn off", color = colors.muted) }
            }
        } }
    }
}

// Reports and appeals

/** Whether the account's sign-in can read Bluesky's moderation inbox. */
fun canReadInbox(actions: PostActions): Boolean = actions.account.session?.data?.scope?.let(::mayReadInbox) == true

/**
 * Bluesky's word on the account, as its moderation inbox has it, and as the iOS app shows it: the account's standing, the
 * reports it's made and what came of each, and what of its own moderators acted on, with a way to appeal.
 */
@Composable
fun ReportsAndAppeals(actions: PostActions) {
    val account = actions.account
    val session = account.session ?: return
    val colors = Parfait.colors
    val inbox = remember(session) { XrpcClient.reporting(session) }
    var appealing by remember { mutableStateOf<ModInbox.Actioned?>(null) }
    if (!canReadInbox(actions)) {
        Note("parfait needs one more permission to show your reports and appeals. Sign out of this account and back in to allow it.")
        return
    }
    val standing = rememberFetched(session) { inbox.inboxStanding() }
    val reports = rememberFetched(session) { inbox.inboxReports().let { (items, more) -> Read(items, more) } }
    val actioned = rememberFetched(session) { inbox.inboxActioned().let { (items, more) -> Read(items, more) } }
    // The posts themselves, to tell which they are, where they can still be seen.
    val posts = remember(session) { mutableStateMapOf<String, PostView>() }
    LaunchedEffect(actioned.value) {
        val missing = actioned.value?.items.orEmpty().mapNotNull { (it.subject as? ModInbox.Subject.Post)?.uri }.filter { it !in posts }
        for (some in missing.chunked(25)) quietly { account.client.posts(some) }?.forEach { posts[it.uri] = it }
    }
    // Looked at: what's new no longer is, once it's been read.
    val looked = reports.value != null && actioned.value != null
    LaunchedEffect(session, looked) { if (looked) quietly { inbox.markInboxSeen(ModInbox.Section.entries) } }
    // Only when something's wrong, as the iOS app has it: all's well needs no saying.
    standing.value?.takeIf { !it.isGood || it.detail != null }?.let { now ->
        Column(
            Modifier.fillMaxWidth().padding(horizontal = SETTINGS_INSET.dp, vertical = 12.dp).clip(RoundedCornerShape(12.dp))
                .background(if (now.isGood) colors.raised else colors.gold.copy(alpha = 0.15f)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(now.words, style = MaterialTheme.typography.titleMedium, color = colors.ink)
            now.detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.muted) }
        }
    }

    Heading("Your reports")
    reports.Shown("Couldn't load your reports.") { made ->
        if (made.items.isEmpty()) Note("No reports yet.")
        for (report in made.items) InboxRow(
            new = !report.isRead,
            title = Reporting.name(report.reasonType),
            time = Ago.short(report.updatedAt),
            // What was reported, then what came of it, as the web and the iOS app say it; then what was said with it.
            about = "${report.subject.what.replaceFirstChar { it.uppercase() }} · ${report.outcome}",
            note = report.reason?.takeIf { it.isNotBlank() }?.let { "“$it”" },
        )
        if (made.more != null) MoreRow {
            quietly { inbox.inboxReports(made.more) }?.let { (items, more) -> reports.value = Read((made.items + items).distinctBy { it.id }, more) }
        }
    }

    Heading("Your content")
    actioned.Shown("Couldn't load what's been moderated.") { done ->
        if (done.items.isEmpty()) Note("None of your content has been moderated.")
        for (item in done.items) key(item.id) {
            Column {
                InboxRow(
                    new = !item.isRead,
                    title = "Your ${item.subject.what}",
                    time = Ago.short(item.updatedAt),
                    // What was done, and whether it's been taken back since.
                    about = item.done + if (item.action?.reversedAt != null) ", then reversed" else "",
                    note = item.appeal?.words,
                    // The post itself, to tell which it is: a tap opens it.
                    post = (item.subject as? ModInbox.Subject.Post)?.let { posts[it.uri] }, open = actions::openThread,
                )
                item.action?.policies?.takeIf { it.isNotEmpty() }?.let { policies ->
                    Text(
                        policies.joinToString { it.name }, Modifier.padding(start = 40.dp, end = SETTINGS_INSET.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.bodyMedium, color = colors.faint,
                    )
                }
                if (item.canAppeal && item.appeal == null) {
                    TextButton({ appealing = item }, Modifier.padding(start = 28.dp)) { Text("Appeal") }
                }
            }
        }
        if (done.more != null) MoreRow {
            quietly { inbox.inboxActioned(done.more) }?.let { (items, more) -> actioned.value = Read((done.items + items).distinctBy { it.id }, more) }
        }
    }

    appealing?.let { item ->
        var reason by remember(item) { mutableStateOf("") }
        var sending by remember(item) { mutableStateOf(false) }
        var failure by remember(item) { mutableStateOf<String?>(null) }
        AskDialog(
            "Appeal", { if (!sending) appealing = null },
            stays = reason.isNotBlank(),
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Bluesky's moderators will review this again, along with anything you add.")
                    OutlinedTextField(
                        reason, { reason = it }, Modifier.weight(1f, fill = false).fillMaxWidth(), minLines = 3, placeholder = { Text("Reason (optional)") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    )
                    failure?.let { Text(it, color = colors.liveInk) }
                }
            },
            confirm = {
                TextButton({
                    sending = true
                    actions.model.act {
                        try {
                            inbox.appeal(item, reason)
                            actioned.value = actioned.value?.let { now ->
                                now.copy(items = now.items.map { if (it.id == item.id) it.copy(appeal = ModInbox.Actioned.Appeal("pending", null, null)) else it })
                            }
                            appealing = null
                            actions.say("Appeal sent")
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            failure = trouble(error, "Couldn't send your appeal.")
                        } finally {
                            sending = false
                        }
                    }
                }, enabled = !sending) { Text("Send appeal") }
            },
            cancel = { TextButton({ appealing = null }, enabled = !sending) { Text("Cancel", color = colors.ink) } },
        )
    }
}

/** Part of the inbox as far as it's been read, and where to read on from. */
private data class Read<T>(val items: List<T>, val more: String?)

/** More of the inbox, at a tap. */
@Composable
private fun MoreRow(read: suspend () -> Unit) {
    val scope = rememberCoroutineScope()
    var reading by remember { mutableStateOf(false) }
    TextButton({
        reading = true
        scope.launch {
            read()
            reading = false
        }
    }, Modifier.padding(start = 28.dp), enabled = !reading) { Text(if (reading) "Loading…" else "Show more") }
}

/** One thing in the inbox: a gold dot while it's new, what it is, about what and when, and where it stands. */
@Composable
private fun InboxRow(
    new: Boolean, title: String, time: String, about: String, note: String? = null, post: PostView? = null, open: (PostView) -> Unit = {},
) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Box(Modifier.width(24.dp).padding(top = 7.dp)) {
            if (new) Box(Modifier.size(8.dp).clip(CircleShape).background(colors.gold).semantics { contentDescription = "New" })
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // What it is, and when, at the far end, as the web and the iOS app have it.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = type.bodyLarge, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(time, Modifier.padding(start = 8.dp), style = type.bodyMedium, color = colors.faint)
            }
            post?.let {
                Text(
                    it.record.text.ifBlank { "Post with media" },
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, colors.line, RoundedCornerShape(10.dp))
                        .clickable(onClickLabel = "Open the post") { open(it) }.padding(10.dp),
                    style = type.bodyMedium, color = colors.muted, maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
            }
            Text(about, style = type.bodyMedium, color = colors.muted)
            note?.let { Text(it, style = type.bodyMedium, color = colors.faint) }
        }
    }
}
