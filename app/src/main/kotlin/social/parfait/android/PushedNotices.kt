package social.parfait.android

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.transformations
import coil3.toBitmap
import coil3.transform.CircleCropTransformation
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import social.parfait.kit.PushKind
import social.parfait.kit.PushStory
import social.parfait.kit.PushedNotification
import social.parfait.kit.quietly

/** Notifications pushed to the phone, as Android shows them: each kind a channel of its own, to be silenced or turned off in its settings. */
class PushedNotices(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    /** Whether the phone lets parfait show any. */
    val allowed: Boolean get() = manager.areNotificationsEnabled()

    /** Someone talking to you comes over what's on screen; the rest only with a sound. */
    private fun channel(kind: PushKind?): String {
        val (id, name) = when (kind) {
            PushKind.REPLY -> "reply" to "Replies"
            PushKind.MENTION -> "mention" to "Mentions"
            PushKind.QUOTE -> "quote" to "Quotes"
            PushKind.LIKE -> "like" to "Likes"
            PushKind.REPOST -> "repost" to "Reposts"
            PushKind.FOLLOW -> "follow" to "New followers"
            null -> "other" to "Others"
        }
        val importance = if (kind?.isTalking == true) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT
        manager.createNotificationChannel(NotificationChannel(id, name, importance))
        return id
    }

    /** Every channel made, for Android's settings to have them before the first of each comes. */
    fun prepare() = PushKind.entries.forEach(::channel)

    /**
     * Shows one, over the same one shown before if the server's sent it twice. Someone talking to you, as a message from
     * them, where their picture can be shown; the rest gathered together for each account.
     *
     * @param story What it says; none where that couldn't be read, and it's only said what kind it is.
     * @param handle Whose it is, where there's more than one account here to tell apart.
     */
    suspend fun show(pushed: PushedNotification, story: PushStory?, handle: String?) {
        if (!allowed) return
        val channel = channel(pushed.kind)
        val picture = story?.takeIf { !it.hidesPicture }?.author?.avatar?.let { avatar(it) }
        fun builder() = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(R.color.deep_gold))
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setSubText(handle?.let { "@$it" })
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
        val one = builder().setContentIntent(opening(pushed))
        if (story != null && picture != null && pushed.kind?.isTalking == true) {
            val sender = message(one, pushed, story, story.title(handle), picture)
            show(pushed.tag, one)
            // Android has its own copy of the sender by now. In the launcher's menu, they'd only be in the way.
            delay(1_000)
            ShortcutManagerCompat.removeDynamicShortcuts(context, listOf(sender))
        } else {
            one.setContentTitle(story?.title() ?: pushed.plainly).setContentText(story?.words).setLargeIcon(picture)
                .setStyle(NotificationCompat.BigTextStyle().bigText(story?.words)).setGroup(pushed.recipient)
            show(pushed.tag, one)
            // What they're gathered under, which Android shows once there are two.
            val all = pushed.copy(reason = "", uri = "")
            show(
                all.tag,
                builder().setGroup(pushed.recipient).setGroupSummary(true).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
                    .setContentIntent(opening(all)),
            )
        }
    }

    /**
     * Someone talking to the account, as Android shows a message: their picture, with parfait's mark small on its corner,
     * which it does only for a sender the app has made known to it. Gives back what they're known by.
     */
    private fun message(one: NotificationCompat.Builder, pushed: PushedNotification, story: PushStory, title: String, picture: Bitmap): String {
        val icon = IconCompat.createWithBitmap(picture)
        val them = Person.Builder().setKey(story.author.did).setName(title).setIcon(icon).build()
        val sender = ShortcutInfoCompat.Builder(context, "${pushed.recipient} ${pushed.reason} ${story.author.did}")
            .setShortLabel(title).setPerson(them).setIcon(icon).setLongLived(true).setIntent(intent(pushed)).build()
        ShortcutManagerCompat.pushDynamicShortcut(context, sender)
        one.setShortcutInfo(sender).setStyle(NotificationCompat.MessagingStyle(them).addMessage(story.words, System.currentTimeMillis(), them))
        return sender.id
    }

    /** Known by whose it is first, for [clear], and so that two accounts here told of the same post each have theirs. */
    private val PushedNotification.tag: String get() = "$recipient $uri"

    private fun show(tag: String, notification: NotificationCompat.Builder) {
        try {
            manager.notify(tag, 0, notification.build())
        } catch (_: SecurityException) {
            // Turned off just now: not shown.
        }
    }

    /** Takes away an account's, and who they were from: read in the app, or signed out. */
    fun clear(did: String) {
        for (shown in manager.activeNotifications) if (shown.tag?.startsWith("$did ") == true) manager.cancel(shown.tag, shown.id)
        val senders = ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_CACHED or ShortcutManagerCompat.FLAG_MATCH_DYNAMIC)
            .map { it.id }.filter { it.startsWith("$did ") }
        if (senders.isNotEmpty()) ShortcutManagerCompat.removeLongLivedShortcuts(context, senders)
    }

    /** Someone's picture, round; none if it doesn't come soon. */
    private suspend fun avatar(url: String): Bitmap? = withTimeoutOrNull(5_000) {
        val request = ImageRequest.Builder(context).data(url.replace("/img/avatar/plain/", "/img/avatar_thumbnail/plain/"))
            .transformations(CircleCropTransformation()).allowHardware(false).build()
        quietly { SingletonImageLoader.get(context).execute(request).image?.toBitmap() }
    }

    private fun intent(pushed: PushedNotification) = Intent(context, MainActivity::class.java).setAction(OPEN)
        .setIdentifier(pushed.tag)
        .putExtra(RECIPIENT, pushed.recipient).putExtra(REASON, pushed.reason).putExtra(URI, pushed.uri).putExtra(ACTOR, pushed.actor)

    private fun opening(pushed: PushedNotification): PendingIntent =
        PendingIntent.getActivity(context, 0, intent(pushed), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    companion object {
        /** What a notification tapped opens the app with. */
        const val OPEN = "social.parfait.android.OPEN_NOTIFICATION"
        private const val RECIPIENT = "recipient"
        private const val REASON = "reason"
        private const val URI = "uri"
        private const val ACTOR = "actor"

        /** Which notification an intent opens, if that's what it's for. */
        fun opened(intent: Intent): PushedNotification? = PushedNotification(
            intent.getStringExtra(RECIPIENT) ?: return null, intent.getStringExtra(REASON) ?: return null,
            intent.getStringExtra(URI) ?: return null, intent.getStringExtra(ACTOR) ?: return null,
        )
    }
}
