package social.parfait.kit

import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Whose handles are, as Bluesky said in suggesting them: one of them mentioned needs no looking up as it's sent. */
object Mentions {
    private val known = ConcurrentHashMap<String, String>()

    fun learn(people: List<ProfileBasic>) {
        for (who in people) if (who.hasHandle) known[who.handle.lowercase()] = who.did
    }

    internal fun whose(handle: String): String? = known[handle.lowercase()]
}

/** A mentioned handle that couldn't be looked up, whoever's it is: sent, its mention would be plain words, and no one told. */
class MentionNotRead(handle: String) : Exception("Couldn't look up @$handle. Try again.")

/** How long a server's given to say whose a handle is. */
private val PATIENCE = Duration.ofSeconds(8)

/**
 * Whose a mentioned handle is: as it's known already, or as this server says, or else Bluesky's public one, each asked
 * twice. Nothing if it's no one's, its mention staying plain words; only Bluesky's word is taken for that, as an account's
 * own server says the same when it couldn't find out. Not found out at all, [MentionNotRead].
 */
internal suspend fun XrpcClient.mentioned(handle: String, anyone: XrpcClient = XrpcClient.guest, patience: Duration = PATIENCE): String? {
    Mentions.whose(handle)?.let { return it }
    repeat(2) { time ->
        if (time > 0) delay(1_000)
        for (server in setOf(this, anyone)) {
            try {
                withContext(Dispatchers.Default) { withTimeoutOrNull(patience.toMillis()) { server.didOf(handle) } }?.let { return it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (server === anyone && failure is XrpcError && failure.status == 400) return null
                // With no way through, nothing else would get there either: that's what's wrong.
                if (failure.neverLeft) throw failure
            }
        }
    }
    throw MentionNotRead(handle)
}
