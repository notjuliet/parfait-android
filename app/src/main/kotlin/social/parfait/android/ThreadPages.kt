package social.parfait.android

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import social.parfait.kit.ReplySort
import social.parfait.kit.ThreadPage
import social.parfait.kit.XrpcClient
import social.parfait.kit.thread

/**
 * The conversations an account has loaded lately, and the ones on their way, by post and the way they were asked for, as
 * the iOS app's ThreadPages. A post opened again shows at once from here while it's loaded again behind; one already
 * asked for, a finger come down on it, isn't asked for twice. Used on the main thread.
 */
class ThreadPages(private val now: () -> Long = System::currentTimeMillis) {
    /** A post, and the way its conversation was asked for: its replies' order, and as a tree or not, which each bring different replies. */
    data class Key(val uri: String, val sort: ReplySort, val tree: Boolean)

    private class Kept(val page: ThreadPage, val at: Long)

    /** The kept ones, the longest unused first: let go of past [MOST]. */
    private val kept = LinkedHashMap<Key, Kept>(16, 0.75f, true)
    private val coming = HashMap<Key, Deferred<ThreadPage>>()

    /** Asked for ahead, carrying on whatever asked: kept once it comes, if it's opened or not. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** One loaded lately, if it's not been too long. */
    fun kept(key: Key): ThreadPage? {
        val found = kept[key] ?: return null
        if (now() - found.at >= KEEP_FOR) {
            kept.remove(key)
            return null
        }
        return found.page
    }

    /** Asks for one, or waits on it if it's already been asked for; kept once it comes. */
    suspend fun load(key: Key, client: XrpcClient): ThreadPage {
        // Carried through here whoever waits on it goes: kept, and no longer on its way, as it comes.
        val asked = coming[key] ?: scope.async(start = CoroutineStart.LAZY) {
            try {
                client.thread(key.uri, key.sort, key.tree).also { keep(key, it) }
            } finally {
                coming.remove(key)
            }
        }.also {
            coming[key] = it
            it.start()
        }
        return asked.await()
    }

    /** Asks for one ahead of its being opened, unless it's here or on its way already. */
    fun ahead(key: Key, client: XrpcClient) {
        if (kept(key) != null || coming[key] != null) return
        scope.launch {
            try {
                load(key, client)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Not come: asked for again if it's opened.
            }
        }
    }

    private fun keep(key: Key, page: ThreadPage) {
        kept[key] = Kept(page, now())
        while (kept.size > MOST) kept.remove(kept.keys.first())
    }

    private companion object {
        /** How long one's shown at once from here, and how many are kept. */
        const val KEEP_FOR = 15 * 60 * 1000L
        const val MOST = 40
    }
}
