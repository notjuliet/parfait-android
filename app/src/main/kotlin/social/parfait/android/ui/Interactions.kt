package social.parfait.android.ui

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException
import social.parfait.android.AccountContext
import social.parfait.kit.EditNotTaken
import social.parfait.kit.Embed
import social.parfait.kit.FeedEvent
import social.parfait.kit.PostEditing
import social.parfait.kit.PostInteraction
import social.parfait.kit.PostSubscription
import social.parfait.kit.PostView
import social.parfait.kit.ProfileBasic
import social.parfait.kit.ProfileDetailed
import social.parfait.kit.RecordRef
import social.parfait.kit.accountMade
import social.parfait.kit.block
import social.parfait.kit.deletePost
import social.parfait.kit.deleteRecord
import social.parfait.kit.detach
import social.parfait.kit.edit
import social.parfait.kit.follow
import social.parfait.kit.hidePost
import social.parfait.kit.hideReply
import social.parfait.kit.interaction
import social.parfait.kit.like
import social.parfait.kit.muteThread
import social.parfait.kit.pin
import social.parfait.kit.posts
import social.parfait.kit.quietly
import social.parfait.kit.repost
import social.parfait.kit.setBookmark
import social.parfait.kit.setInteraction
import social.parfait.kit.setMute
import social.parfait.kit.setPostSubscription
import social.parfait.kit.shown

/**
 * Likes made from here as your other accounts (Like as…), counted on the post as each account sees it, ahead of Bluesky's
 * copy catching up: only while the count it was liked against is the one still seen.
 */
object OthersLikes {
    private data class Change(val liked: Boolean, val was: Boolean, val base: Int)

    /** By post, then by account. */
    private val changes = mutableStateMapOf<String, Map<String, Change>>()

    /** An account's like made or taken back, from a post counting `base` likes as seen. */
    fun note(uri: String, by: String, liked: Boolean, was: Boolean, base: Int) {
        val byAccount = changes[uri].orEmpty()
        changes[uri] = byAccount + (by to (byAccount[by]?.copy(liked = liked) ?: Change(liked, was, base)))
    }

    /** What your accounts' likes made from here add to a post's count as `account` sees it. */
    fun change(post: PostView, seenBy: String): Int = changes[post.uri].orEmpty().entries.sumOf { (account, change) ->
        if (account == seenBy || change.base != post.likeCount) 0 else (if (change.liked) 1 else 0) - (if (change.was) 1 else 0)
    }
}

/** What an account has done here, ahead of Bluesky's copy catching up: posts liked, reposted, saved; people followed, muted, blocked. */
class Interactions {
    /**
     * What the account's done with a post, as it shows: where its like and repost are, how many there are (reposts and quotes
     * together, both ways of passing it on, as on the web and the iOS app), whether it's saved.
     */
    data class Done(val like: String?, val repost: String?, val likeCount: Int, val repostCount: Int, val bookmarked: Boolean)

    /** Something made or taken back here: where it is, or none once it's taken back. */
    private class Mark(val uri: String?)

    // By post, only what's been changed here: whatever else is told of a post is as Bluesky last said.
    private val likes = mutableStateMapOf<String, Mark>()
    private val reposts = mutableStateMapOf<String, Mark>()
    private val bookmarks = mutableStateMapOf<String, Boolean>()

    /** A post as the account has left it: the counts as Bluesky last gave them, more or less this one as it's changed since. */
    fun of(post: PostView): Done {
        val seenLike = post.viewer?.like
        val seenRepost = post.viewer?.repost
        val like = likes[post.uri].let { if (it != null) it.uri else seenLike }
        val repost = reposts[post.uri].let { if (it != null) it.uri else seenRepost }
        fun count(counted: Int, seen: String?, now: String?) = maxOf(0, counted + (if (now != null) 1 else 0) - if (seen != null) 1 else 0)
        return Done(
            like, repost, count(post.likeCount, seenLike, like), count(post.repostCount, seenRepost, repost) + quoteCount(post),
            bookmarks[post.uri] ?: (post.viewer?.bookmarked == true),
        )
    }

    /** Makes something about a post, or takes it back if it's there: shown at once, and put back as it was if that fails. */
    private suspend fun toggle(marks: MutableMap<String, Mark>, uri: String, was: String?, make: suspend () -> String, takeBack: suspend (String) -> Unit) {
        // Still on its way.
        if (was == PENDING) return
        val shown = Mark(if (was == null) PENDING else null)
        marks[uri] = shown
        try {
            if (was == null) marks[uri] = Mark(make()) else takeBack(was)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w("parfait", "not done: $failure", failure)
            // Unless it's been changed again since.
            if (marks[uri] === shown) marks[uri] = Mark(was)
        }
    }

    /** A post bookmarked or liked here, and when. */
    data class Kept(val post: PostView, val at: Instant)

    /** Posts bookmarked and liked here, the newest first: at the top of what's saved, where that was read before (see SavedScreen). */
    var bookmarkedHere by mutableStateOf<List<Kept>>(emptyList())
        private set
    var likedHere by mutableStateOf<List<Kept>>(emptyList())
        private set

    /** Let go of here since: gone from what's saved, or liked, at once. */
    fun isUnsaved(post: PostView): Boolean = bookmarks[post.uri] == false

    fun isUnliked(post: PostView): Boolean = likes[post.uri].let { it != null && it.uri == null }

    private fun List<Kept>.with(post: PostView) = listOf(Kept(post, Instant.now())) + filter { it.post.uri != post.uri }

    // Edits, as the iOS app and the web keep them: once, in a post's first five minutes, as Bluesky allows.

    /** One of the account's posts being edited, in its sheet. */
    var editing by mutableStateOf<PostView?>(null)

    /** Posts edited here, by address, as Bluesky shows them since: every feed and thread showing one shows it edited at once, not when it's next loaded. */
    private val edits = mutableStateMapOf<String, PostView>()

    /**
     * Posts whose edit the account's server took but Bluesky didn't show in time: it may have refused it. The server now
     * has a version Bluesky may not, so another edit could only fail.
     */
    private val editsUnsure = mutableStateMapOf<String, Boolean>()

    /** When the account was made, asked once: a week old, it can edit its posts. */
    private var made: Instant? = null

    /** A post as it is now: edited here since it was loaded, or as Bluesky sent it. */
    fun asEdited(post: PostView): PostView {
        // Bluesky's view already has it, or one newer.
        if (post.editedAt != null) return post
        return edits[post.uri]?.let(post::showing) ?: post
    }

    /** Whether a post of the account's can still be edited: never edited, and in time. */
    fun canEdit(post: PostView, account: AccountContext, now: Instant = Instant.now()): Boolean {
        val shown = asEdited(post)
        return account.pds != null && shown.author.did == account.viewer && shown.editedAt == null && editsUnsure[post.uri] != true &&
            !PostEditing.timeLeft(shown, now).isZero
    }

    /** How many days the account has before it can edit its posts: nothing once it can, or when its age isn't known (Bluesky's own app lets it try then too). */
    suspend fun daysTillEditing(account: AccountContext): Int? {
        val did = account.viewer ?: return null
        if (made == null) made = quietly { account.client.accountMade(did) }
        return made?.let { PostEditing.daysTillEditing(it) }
    }

    /**
     * Edits a post of the account's: its words (the same with `null`), its languages (the same with `null`) and its
     * pictures' descriptions. Shown edited everywhere once Bluesky has it. Where Bluesky's slow to show it, it's looked for
     * a while longer by `later`, and shown edited once it does.
     */
    suspend fun edit(
        post: PostView, text: String?, alts: List<String>, langs: List<String>?, account: AccountContext, later: (suspend () -> Unit) -> Unit,
    ) {
        val pds = account.pds ?: error("Sign in again to edit your post.")
        val did = account.viewer ?: error("Sign in to edit your post.")
        try {
            edits[post.uri] = pds.edit(post, text, alts, langs, did, reader = account.client)
        } catch (unsure: EditNotTaken) {
            editsUnsure[post.uri] = true
            later {
                val seen = account.client.shown(post.uri, unsure.cid, seconds = 120) ?: return@later
                edits[post.uri] = seen
                editsUnsure.remove(post.uri)
            }
            throw unsure
        }
    }

    // Replies sent from here, as the iOS app keeps them: counted on the post they answer as soon as they go, shown
    // under it once Bluesky has them, and taken back off both if they're deleted.

    /** How many replies have gone from here to each post, by the post answered. */
    private val repliesSent = mutableStateMapOf<String, Int>()

    /**
     * What each post answered counted when the first reply went, where that's known: loaded again since, it counts
     * them already, and isn't counted on.
     */
    private val repliesFrom = mutableMapOf<String, Int>()

    /** Replies sent from here and deleted since, by the post answered. */
    private val repliesGone = mutableStateMapOf<String, Int>()

    /** Each reply sent from here, by its address: the post it answers. */
    private val sentAnswering = mutableMapOf<String, String>()

    /** Replies sent from here, once Bluesky has them, by the post answered: shown under it without loading it again. */
    private val sentReplies = mutableStateMapOf<String, List<PostView>>()

    /** A reply went out, `reply` answering `uri`, which counted `had` when it went: counted on it at once. */
    fun noteReply(reply: String, to: String, had: Int) {
        if (to !in repliesFrom && to !in repliesSent) repliesFrom[to] = had
        repliesSent[to] = (repliesSent[to] ?: 0) + 1
        sentAnswering[reply] = to
    }

    // Quotes sent from here, counted as replies are.
    private val quotesSent = mutableStateMapOf<String, Int>()
    private val quotesFrom = mutableMapOf<String, Int>()
    private val quotesGone = mutableStateMapOf<String, Int>()
    private val sentQuoting = mutableMapOf<String, String>()

    /** A quote went out, `quote` quoting `uri`, which counted `had` when it went, if that's known: counted on it at once. */
    fun noteQuote(quote: String, of: String, had: Int?) {
        if (had != null && of !in quotesFrom && of !in quotesSent) quotesFrom[of] = had
        quotesSent[of] = (quotesSent[of] ?: 0) + 1
        sentQuoting[quote] = of
    }

    /** How many quotes a post has: as loaded, and those sent from here since, less those of them deleted. */
    fun quoteCount(post: PostView): Int {
        val sent = quotesSent[post.uri] ?: 0
        val gone = quotesGone[post.uri] ?: 0
        val from = quotesFrom[post.uri] ?: return maxOf(0, post.quoteCount + sent - gone)
        return maxOf(0, maxOf(post.quoteCount, from + sent) - gone)
    }

    /** A reply sent from here has arrived: shown under the post it answers, wherever that is. */
    fun noteSent(reply: PostView, under: String) {
        if (sentReplies[under].orEmpty().any { it.uri == reply.uri }) return
        sentReplies[under] = sentReplies[under].orEmpty() + reply
    }

    /** The replies sent from here to a post that have arrived, oldest first. */
    fun sentUnder(uri: String): List<PostView> = sentReplies[uri].orEmpty()

    /** How many replies a post has: as loaded, and those sent from here since, less those of them deleted. */
    fun replyCount(post: PostView): Int {
        val sent = repliesSent[post.uri] ?: 0
        val gone = repliesGone[post.uri] ?: 0
        val from = repliesFrom[post.uri] ?: return maxOf(0, post.replyCount + sent - gone)
        return maxOf(0, maxOf(post.replyCount, from + sent) - gone)
    }

    suspend fun toggleLike(post: PostView, account: AccountContext) {
        val did = account.viewer ?: return
        val was = of(post).like
        if (was == null) {
            account.telling?.interacted(post.uri, FeedEvent.LIKE)
            likedHere = likedHere.with(post)
        }
        toggle(likes, post.uri, was, { account.client.like(post, did).uri }, account.client::deleteRecord)
    }

    /**
     * Likes a post as this account, or takes its like back, from where it was seen as another: read as this one first,
     * unless it's been liked or not from here already, to know which. Whether it was liked, and whether it is; none where
     * it couldn't be read or changed.
     */
    suspend fun toggleLikeSeenElsewhere(post: PostView, account: AccountContext): Pair<Boolean, Boolean>? {
        val seen = if (post.uri in likes) post else quietly { account.client.posts(listOf(post.uri)).firstOrNull() } ?: return null
        val was = of(seen).like
        if (was == PENDING) return null
        toggleLike(seen, account)
        val now = of(seen).like
        // Put back as it was: refused.
        if ((now != null) == (was != null)) return null
        return (was != null) to (now != null)
    }

    suspend fun toggleRepost(post: PostView, account: AccountContext) {
        val did = account.viewer ?: return
        val was = of(post).repost
        if (was == null) account.telling?.interacted(post.uri, FeedEvent.REPOST)
        toggle(reposts, post.uri, was, { account.client.repost(post, did).uri }, account.client::deleteRecord)
    }

    /** A post taken out of sight here: hidden for the account, or deleted. */
    enum class Gone { HIDDEN, DELETED }

    private val gone = mutableStateMapOf<String, Gone>()
    private val threadMuted = mutableStateMapOf<String, Boolean>()

    /** A pin changed here, ahead of the profile's own: the post now at its top, or none. */
    class PinChange(val post: PostView?)

    var pinChange by mutableStateOf<PinChange?>(null)
        private set
    private val people = mutableStateMapOf<String, ProfileBasic.Viewer>()

    fun gone(post: PostView): Gone? = gone[post.uri]

    /** By its first post, so every post of a thread muted here says so, not only the one it was muted from. */
    fun isThreadMuted(post: PostView): Boolean = threadMuted[post.threadRoot] ?: (post.viewer?.threadMuted == true)

    private val PostView.threadRoot: String get() = record.reply?.root?.uri ?: uri

    fun isPinned(post: PostView): Boolean = pinChange?.let { it.post?.uri == post.uri } ?: (post.viewer?.pinned == true)

    /** How the account stands with someone: as last known here, else as Bluesky said. */
    fun viewer(who: ProfileBasic): ProfileBasic.Viewer = people[who.did] ?: who.viewer ?: ProfileBasic.Viewer()

    /** How the account stands with someone, where that's been changed here since Bluesky said: null where it hasn't. */
    fun changed(did: String): ProfileBasic.Viewer? = people[did]

    /** Someone as they stand now, muted or blocked here meanwhile: what their posts and profile are folded by. */
    fun asSeen(who: ProfileBasic): ProfileBasic = changed(who.did)?.let { who.copy(viewer = it) } ?: who

    fun asSeen(post: PostView): PostView = changed(post.author.did)?.let { post.copy(author = post.author.copy(viewer = it)) } ?: post

    fun asSeen(quoted: Embed.QuotedPost): Embed.QuotedPost =
        changed(quoted.author.did)?.let { quoted.copy(author = quoted.author.copy(viewer = it)) } ?: quoted

    private suspend fun trying(undo: () -> Unit, say: (String) -> Unit, what: String, act: suspend () -> Unit) {
        try {
            act()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w("parfait", "couldn't $what: $failure", failure)
            undo()
            say("Couldn't $what")
        }
    }

    // Who may reply to a post of the account's and quote it, after it's posted.

    /** As just chosen here, by post: the page's copy of it doesn't know yet. */
    private val gates = mutableStateMapOf<String, PostInteraction>()

    /** Who may reply to a post and quote it, where that's been chosen here since it was loaded. */
    fun gates(post: PostView): PostInteraction? = gates[post.uri]

    /** One of the account's posts having that changed, with how it is now. */
    var gating by mutableStateOf<Pair<PostView, PostInteraction>?>(null)

    /** Asks who may reply to one of the account's posts and quote it, once how it is now is read. */
    suspend fun askGates(post: PostView, account: AccountContext, say: (String) -> Unit) {
        val did = account.viewer ?: return
        trying({}, say, "read who can reply") { gating = post to account.repo.interaction(post.uri, did) }
    }

    suspend fun setGates(post: PostView, chosen: PostInteraction, account: AccountContext, say: (String) -> Unit) {
        val did = account.viewer ?: return
        val was = gates[post.uri]
        gates[post.uri] = chosen
        trying({ if (was == null) gates.remove(post.uri) else gates[post.uri] = was }, say, "change who can reply") {
            account.repo.setInteraction(chosen, post.uri, did)
            say(chosen.label)
        }
    }

    /** What the account's told of when someone posts, changed here since their profile was read. */
    private val notified = mutableStateMapOf<String, PostSubscription>()

    fun notices(profile: ProfileDetailed): PostSubscription = notified[profile.basic.did] ?: profile.postNotices

    suspend fun setNotices(value: PostSubscription, profile: ProfileDetailed, account: AccountContext, say: (String) -> Unit) {
        val did = profile.basic.did
        val was = notices(profile)
        if (value == was) return
        notified[did] = value
        trying({ notified[did] = was }, say, "change that") { account.client.setPostSubscription(did, value.post, value.reply) }
    }

    suspend fun toggleThreadMute(post: PostView, account: AccountContext, say: (String) -> Unit) {
        val now = isThreadMuted(post)
        val root = post.threadRoot
        threadMuted[root] = !now
        trying({ threadMuted[root] = now }, say, if (now) "unmute the thread" else "mute the thread") { account.client.muteThread(root, !now) }
        if (threadMuted[root] == !now) say(if (now) "Thread unmuted" else "Thread muted")
    }

    /** Posts hidden or shown again from here, by address: over what the account's preferences said as they were read. */
    private val hiddenHere = mutableStateMapOf<String, Boolean>()

    /** Whether the account's hidden a post for itself: from here, or before, in its preferences. */
    fun isHidden(post: PostView, account: AccountContext): Boolean =
        hiddenHere[post.uri] ?: (post.uri in account.moderation.preferences.hiddenPosts)

    /**
     * Hides a post for the account, or shows it again: gone from here at once with a way to undo, or, shown again, out
     * from under its fold wherever it's folded, the account's preferences changed to match at once rather than once
     * they're next read.
     */
    suspend fun setHidden(post: PostView, hidden: Boolean, account: AccountContext, say: (String) -> Unit) {
        val wasHere = hiddenHere[post.uri]
        val wasModeration = account.moderation
        hiddenHere[post.uri] = hidden
        if (hidden) {
            gone[post.uri] = Gone.HIDDEN
        } else {
            gone.remove(post.uri)
            account.moderation = wasModeration.copy(
                preferences = wasModeration.preferences.copy(hiddenPosts = wasModeration.preferences.hiddenPosts - post.uri),
            )
        }
        var failed = false
        trying({
            failed = true
            if (wasHere == null) hiddenHere.remove(post.uri) else hiddenHere[post.uri] = wasHere
            if (hidden) gone.remove(post.uri) else gone[post.uri] = Gone.HIDDEN
            account.moderation = wasModeration
        }, say, if (hidden) "hide the post" else "show the post") {
            account.pds!!.hidePost(post.uri, hidden)
        }
        if (!hidden && !failed) say("Post shown again")
    }

    suspend fun delete(post: PostView, account: AccountContext, say: (String) -> Unit) {
        gone[post.uri] = Gone.DELETED
        trying({ gone.remove(post.uri) }, say, "delete the post") { account.repo.deletePost(post.uri) }
        if (gone[post.uri] == Gone.DELETED) letGo(post)
    }

    /** One of the replies or quotes sent from here, deleted: no longer under the post it answered, nor counted on it. */
    private fun letGo(post: PostView) {
        sentQuoting.remove(post.uri)?.let { quotesGone[it] = (quotesGone[it] ?: 0) + 1 }
        val parent = sentAnswering.remove(post.uri) ?: return
        sentReplies[parent] = sentReplies[parent].orEmpty().filter { it.uri != post.uri }
        repliesGone[parent] = (repliesGone[parent] ?: 0) + 1
    }

    /**
     * Whether a post of the account's may be carried on by more of its own, in a thread of its: answered, and in a thread
     * it began, or a reply that starts one. Asked as the web and the iOS app do, before the thread's looked for.
     */
    fun mayHaveThread(post: PostView, account: AccountContext): Boolean {
        if (post.author.did != account.viewer || replyCount(post) == 0) return false
        val root = post.record.reply?.root?.uri ?: return true
        return root.startsWith("at://${post.author.did}/")
    }

    /** Deletes a thread's posts, the last first, so none is left answering one gone; said once, with how many went. */
    suspend fun deleteThread(posts: List<PostView>, account: AccountContext, say: (String) -> Unit) {
        val writer = account.repo
        var deleted = 0
        for (post in posts.reversed().filter { it.author.did == account.viewer }) {
            gone[post.uri] = Gone.DELETED
            if (quietly { writer.deletePost(post.uri) } != null) {
                deleted++
                letGo(post)
            } else {
                gone.remove(post.uri)
            }
        }
        say(if (deleted == posts.size) "Thread deleted" else "Deleted $deleted of ${posts.size} posts")
    }

    suspend fun togglePin(post: PostView, account: AccountContext, say: (String) -> Unit) {
        val did = account.viewer ?: return
        val was = pinChange
        val now = isPinned(post)
        val change = PinChange(post.takeIf { !now })
        pinChange = change
        trying({ if (pinChange === change) pinChange = was }, say, if (now) "unpin the post" else "pin the post") {
            account.repo.pin(if (now) null else RecordRef(post.uri, post.cid), did)
            say(if (now) "Unpinned from your profile" else "Pinned to your profile")
        }
    }

    suspend fun toggleMute(who: ProfileBasic, account: AccountContext, say: (String) -> Unit) {
        val now = viewer(who)
        people[who.did] = now.copy(muted = !now.muted)
        trying({ people[who.did] = now }, say, if (now.muted) "unmute them" else "mute them") { account.client.setMute(!now.muted, who.did) }
        if (people[who.did]?.muted == !now.muted) say(if (now.muted) "Unmuted @${who.handle}" else "Muted @${who.handle}")
    }

    /** Replies hidden for everyone from the account's threads, and its posts taken out of quotes, as changed here. */
    private val hiddenReplies = mutableStateMapOf<String, Boolean>()
    private val detached = mutableStateMapOf<String, Boolean>()

    /** Whether a reply can be hidden from here: one by someone else, in a thread the account started. */
    fun mayHide(post: PostView, account: AccountContext): Boolean {
        val did = account.viewer ?: return false
        val root = post.record.reply?.root?.uri ?: return false
        return root.startsWith("at://$did/") && post.author.did != did
    }

    fun isReplyHidden(post: PostView): Boolean = hiddenReplies[post.uri] ?: false

    /** The account's own post that this one quotes, if it quotes one: its address. */
    fun ownQuoted(post: PostView, account: AccountContext): String? {
        val did = account.viewer ?: return null
        return post.record.quotes?.takeIf { it.startsWith("at://$did/app.bsky.feed.post/") }
    }

    /** Whether the account's post has been taken out of this quote: changed here, or as it was loaded. */
    fun isDetached(quote: PostView): Boolean = detached[quote.uri] ?: ((quote.embed?.quote as? Embed.Quote.Unavailable)?.why == "removed")

    suspend fun toggleReplyHidden(post: PostView, account: AccountContext, say: (String) -> Unit) {
        val did = account.viewer ?: return
        val root = post.record.reply?.root?.uri ?: return
        val hiding = !isReplyHidden(post)
        hiddenReplies[post.uri] = hiding
        trying({ hiddenReplies[post.uri] = !hiding }, say, if (hiding) "hide the reply" else "show the reply") {
            account.repo.hideReply(post.uri, root, hiding, did)
        }
        if (hiddenReplies[post.uri] == hiding) say(if (hiding) "Reply hidden for everyone" else "Reply shown again")
    }

    suspend fun toggleDetached(post: PostView, account: AccountContext, say: (String) -> Unit) {
        val did = account.viewer ?: return
        val quoted = ownQuoted(post, account) ?: return
        val detaching = !isDetached(post)
        detached[post.uri] = detaching
        trying({ detached[post.uri] = !detaching }, say, if (detaching) "detach your post" else "reattach your post") {
            account.repo.detach(post.uri, quoted, detaching, did)
        }
        if (detached[post.uri] == detaching) say(if (detaching) "Your post was taken out of this quote" else "Your post is back in this quote")
    }

    /** Their reposts alone kept out of feeds, or let back in: a mute of their reposts, not of them. */
    suspend fun toggleRepostMute(who: ProfileBasic, account: AccountContext, say: (String) -> Unit) {
        val now = viewer(who)
        val hiding = !now.mutedOnlyReposts
        people[who.did] = now.copy(mutedOnlyReposts = hiding)
        trying({ people[who.did] = now }, say, if (hiding) "hide their reposts" else "show their reposts") {
            account.client.setMute(hiding, who.did, onlyReposts = true)
        }
        if (people[who.did]?.mutedOnlyReposts == hiding) say(if (hiding) "@${who.handle}'s reposts are hidden from your feeds" else "@${who.handle}'s reposts show again")
    }

    suspend fun toggleBlock(who: ProfileBasic, account: AccountContext, say: (String) -> Unit) {
        val did = account.viewer ?: return
        val now = viewer(who)
        val blocking = now.blocking
        if (blocking == null) {
            people[who.did] = now.copy(blocking = PENDING)
            trying({ people[who.did] = now }, say, "block them") {
                val made = account.client.block(who.did, did)
                people[who.did] = viewer(who).copy(blocking = made.uri)
                say("Blocked @${who.handle}")
            }
        } else if (blocking != PENDING) {
            people[who.did] = now.copy(blocking = null)
            trying({ people[who.did] = now }, say, "unblock them") { account.client.deleteRecord(blocking) }
        }
    }

    suspend fun toggleFollow(who: ProfileBasic, account: AccountContext, say: (String) -> Unit) {
        val did = account.viewer ?: return
        val now = viewer(who)
        val following = now.following
        if (following == null) {
            people[who.did] = now.copy(following = PENDING)
            trying({ people[who.did] = now }, say, "follow them") {
                val made = account.client.follow(who.did, did)
                people[who.did] = viewer(who).copy(following = made.uri)
            }
        } else if (following != PENDING) {
            people[who.did] = now.copy(following = null)
            trying({ people[who.did] = now }, say, "unfollow them") { account.client.deleteRecord(following) }
        }
    }

    /** Several people followed at once, and where each follow is: Bluesky's lists take a while to have them. */
    fun followed(everyone: List<ProfileBasic>, made: Map<String, String>) {
        for (who in everyone) made[who.did]?.let { people[who.did] = viewer(who).copy(following = it) }
    }

    /** Saves a post for later, or lets it go: shown at once, and put back, said, if Bluesky refuses. */
    suspend fun toggleBookmark(post: PostView, account: AccountContext, say: (String) -> Unit) {
        if (account.isGuest) return
        val was = of(post).bookmarked
        bookmarks[post.uri] = !was
        if (!was) bookmarkedHere = bookmarkedHere.with(post)
        trying({ bookmarks[post.uri] = was }, say, if (was) "remove the bookmark" else "save the post") { account.client.setBookmark(!was, post) }
    }

    companion object {
        /** What stands for where something is while it's on its way there. */
        const val PENDING = "pending"
    }
}
