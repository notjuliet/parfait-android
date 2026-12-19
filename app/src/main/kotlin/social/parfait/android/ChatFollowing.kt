package social.parfait.android

import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import social.parfait.kit.ChatLog
import social.parfait.kit.XrpcClient
import social.parfait.kit.chatLog

/**
 * Keeping chats up to date as Bluesky's own app, the web and the iOS app do: by asking the chat service what's happened
 * since last time (its log), not for everything again. One question covers every conversation the account has, and
 * nothing new is a near-empty answer. Bluesky's chat can't tell apps as it happens, so it's asked every so often, as
 * often as whatever's following it wants: an open conversation every few seconds, the list less, the dot least.
 *
 * Used from the main thread alone.
 */
class ChatFollowing(private val chat: XrpcClient) {
    private class Follower(val pace: Long, val onStart: (() -> Unit)?, val onLogs: (List<ChatLog>) -> Unit)

    private val followers = mutableMapOf<Any, Follower>()

    /** How far the log's been read; none until it's first asked. */
    private var cursor: String? = null
    private var looking: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * Follows the account's chat log for as long as the calling coroutine runs, handing over what happened as it comes,
     * looked at least every `pace` milliseconds. `onStart` is told once the log is being followed (at once, if it already
     * was): the moment to catch up on anything from between a first load and now.
     */
    suspend fun follow(pace: Long, onStart: (() -> Unit)? = null, onLogs: (List<ChatLog>) -> Unit) {
        val key = Any()
        followers[key] = Follower(pace, onStart, onLogs)
        if (cursor != null) onStart?.invoke()
        // Looked at straight away: it may want to hear sooner than those before it.
        lookNowAndAgain()
        try {
            awaitCancellation()
        } finally {
            followers.remove(key)
            if (followers.isEmpty()) {
                looking?.cancel()
                looking = null
            }
        }
    }

    /** Whatever changes how conversations are listed, or whether they're unread: all but reactions. */
    fun changesList(logs: List<ChatLog>): Boolean =
        logs.any { it.kind != null && it.kind != ChatLog.Kind.ADD_REACTION && it.kind != ChatLog.Kind.REMOVE_REACTION }

    /** Looks at once, then again at the pace of whichever follower wants to hear soonest. */
    private fun lookNowAndAgain() {
        looking?.cancel()
        looking = scope.launch {
            while (followers.isNotEmpty()) {
                look()
                val pace = followers.values.minOfOrNull { it.pace } ?: return@launch
                delay(pace)
            }
        }
    }

    private suspend fun look() {
        val starting = cursor == null
        val (logs, next) = try {
            chat.chatLog(cursor)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w("parfait", "chat log not read", failure)
            return
        }
        if (next != null) cursor = next
        if (!starting && logs.isNotEmpty()) Log.i("parfait", "chat log: " + logs.joinToString(" ") { it.kind?.rawValue ?: "?" })
        // The first look only finds where the log is: what's in it came before.
        for (follower in followers.values.toList()) {
            if (starting) follower.onStart?.invoke() else if (logs.isNotEmpty()) follower.onLogs(logs)
        }
    }
}
