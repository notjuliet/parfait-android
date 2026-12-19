package social.parfait.android

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import social.parfait.android.ui.FeedTell
import social.parfait.kit.FeedEvent
import social.parfait.kit.FeedInteraction
import social.parfait.kit.OAuthSession
import social.parfait.kit.XrpcClient
import social.parfait.kit.feedService
import social.parfait.kit.mayTellFeeds
import social.parfait.kit.sendInteractions

/**
 * Telling the custom feeds that ask what's done with their posts, as the web and the iOS app do: which were seen (the
 * first time one's shown) and opened, liked, reposted, answered or quoted, gathered and sent a batch at a time, a minute
 * after the first of a batch and when the app's put away. Show more and Show less go at once, from the post's menu.
 * Never for Following, lists, or feeds that don't ask; nor where the account's sign-in doesn't let it. One for each
 * signed-in account.
 */
class FeedTelling(private val session: OAuthSession) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** The feed each post was last shown from, while it asks to be told. */
    private val shown = HashMap<String, FeedTell>()

    /** What's been told as seen, by the service told and the post: each once. */
    private val seen = HashSet<String>()

    /** What's waiting to go, by the service it goes to. */
    private val waiting = LinkedHashMap<String, MutableList<FeedInteraction>>()
    private var timer: Job? = null

    private val allowed: Boolean get() = mayTellFeeds(session.data.scope)

    /** A post a feed sent, shown: remembered, so what's then done with it is told to that feed; and, the first time, seen. */
    fun showed(post: String, from: FeedTell) {
        if (!allowed) return
        shown[post] = from
        if (seen.add("${from.service} $post")) queue(post, from, FeedEvent.SEEN)
    }

    /** Something done with a post: told to the feed it was last shown from, if that asks. */
    fun interacted(post: String, event: FeedEvent) {
        val from = shown[post] ?: return
        queue(post, from, event)
    }

    private fun queue(post: String, from: FeedTell, event: FeedEvent) {
        waiting.getOrPut(from.service) { mutableListOf() } += FeedInteraction(post, event, from.feedContext, from.reqId)
        if (timer == null) {
            timer = scope.launch {
                delay(60_000)
                timer = null
                flush()
            }
        }
    }

    /**
     * Sends what's waiting, a request for each feed's service. What isn't taken is let go: it only helps the feed, and
     * isn't worth asking again for.
     */
    fun flush() {
        timer?.cancel()
        timer = null
        val batches = waiting.toMap()
        waiting.clear()
        for ((service, items) in batches) {
            if (items.isEmpty()) continue
            scope.launch {
                try {
                    XrpcClient.feedService(service, session).sendInteractions(items)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Log.w("parfait", "feed not told", failure)
                }
            }
        }
    }
}
