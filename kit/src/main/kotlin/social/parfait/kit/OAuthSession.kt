package social.parfait.kit

import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient

/** Where sign-ins are kept between launches, by account. */
interface SessionStore {
    fun load(did: String): OAuthSessionData?
    fun save(session: OAuthSessionData)
    fun delete(did: String)

    /** Every account with a sign-in kept. */
    fun accounts(): List<String>
}

/** Sign-ins kept for as long as the app runs, and no longer: for tests. */
class MemorySessionStore : SessionStore {
    private val kept = ConcurrentHashMap<String, OAuthSessionData>()
    override fun load(did: String) = kept[did]
    override fun save(session: OAuthSessionData) { kept[session.did] = session }
    override fun delete(did: String) { kept.remove(did) }
    override fun accounts() = kept.keys().toList()
}

/**
 * A signed-in account, carrying its requests to its own server: each with its token and a proof, and with
 * new tokens fetched when the old run out, once, however many ask at a time.
 */
class OAuthSession(
    initial: OAuthSessionData,
    private val flow: OAuthFlow,
    private val store: SessionStore,
    private val http: OkHttpClient = Http.client,
    /**
     * How long to wait, in milliseconds, before asking again for tokens whose answer was lost on the way. A server
     * that spent the old ones takes them once more only for a little while after (two minutes on some), and treats
     * them as stolen beyond that, ending the sign-in.
     */
    private val retries: List<Long> = listOf(1_000, 3_000, 9_000),
    /** Told when the sign-in has run out for good: only signing in again brings it back. */
    private val expired: (() -> Unit)? = null,
) : XrpcTransport {
    val did: String = initial.did

    @Volatile
    var data: OAuthSessionData = initial
        private set

    @Volatile
    private var sender = DPoPSender(initial.key, http)
    private val renewing = Mutex()

    /** Tokens renewed but not yet kept on the device, its store having refused: kept at the next request. */
    @Volatile
    private var unkept = false

    override suspend fun send(request: XrpcRequest): HttpAnswer {
        if (unkept && runCatching { store.save(data) }.isSuccess) unkept = false
        val expiresAt = data.expiresAt
        if (expiresAt != null && Duration.between(Instant.now(), expiresAt) < MARGIN) {
            // If it can't be renewed now, the old token is still tried: the server decides.
            runCatching { renew(data.accessToken) }.exceptionOrNull()?.let { if (it is OAuthError.Expired) throw it }
        }
        val used = data.accessToken
        val answer = sendOnce(request, used)
        if (!isInvalidToken(answer)) return answer
        val renewed = renew(used)
        return sendOnce(request, renewed.accessToken)
    }

    private suspend fun sendOnce(request: XrpcRequest, token: String): HttpAnswer {
        val signed = request.request(data.pds.toHttpUrl()).newBuilder().header("Authorization", "DPoP $token").build()
        return sender.send(signed, accessToken = token, server = DPoPSender.Server.RESOURCE)
    }

    /**
     * New tokens in place of `stale`, kept at once: a renewal spends the old ones, so losing the new would be losing
     * the sign-in. Seen through even if whatever asked for it is done with meanwhile (a screen left, say): stopped
     * halfway, the old tokens could be spent without the new ever arriving.
     */
    private suspend fun renew(stale: String): OAuthSessionData = withContext(NonCancellable) {
        renewing.withLock {
            // Already renewed by someone else while this was waiting its turn.
            if (data.accessToken != stale) return@withLock data
            val current = data
            val renewed = try {
                refreshed(current)
            } catch (ranOut: OAuthError.Expired) {
                // Not if it was signed in again while this was on its way.
                if (data.accessToken == current.accessToken) {
                    quietly { store.delete(did) }
                    expired?.invoke()
                }
                throw ranOut
            }
            // Used from here on even if it can't be kept: the old ones are spent. Kept at the next request.
            unkept = runCatching { store.save(renewed) }.isFailure
            data = renewed
            renewed
        }
    }

    /**
     * New tokens, asked for again soon when the request may have arrived but no answer came back. One that never left
     * spent nothing, so it waits for the next request instead.
     */
    private suspend fun refreshed(current: OAuthSessionData): OAuthSessionData {
        for (wait in retries) {
            try {
                return flow.refresh(current)
            } catch (lost: IOException) {
                if (neverLeft(lost)) throw lost
                delay(wait)
            }
        }
        return flow.refresh(current)
    }

    /**
     * Carries on as a new sign-in to the same account, made after this one ran out: everything asking through this
     * session asks through it from now on.
     */
    fun resume(signedIn: OAuthSessionData) {
        if (signedIn.did != did) return
        data = signedIn
        sender = DPoPSender(signedIn.key, http)
        unkept = false
    }

    /** Signs out: at the server as far as it can be, and here for certain. */
    suspend fun signOut() {
        unkept = false
        flow.revoke(data)
        quietly { store.delete(did) }
    }

    companion object {
        /** Whether a request failed before reaching its server: no address for it, or no way through to it. */
        private fun neverLeft(error: IOException): Boolean =
            error is UnknownHostException || error is ConnectException || error is NoRouteToHostException

        /** Tokens with less than this left are renewed before use rather than after a refusal. */
        private val MARGIN: Duration = Duration.ofSeconds(30)

        private fun isInvalidToken(answer: HttpAnswer): Boolean {
            if (answer.status != 401) return false
            val challenge = answer.header("WWW-Authenticate") ?: return false
            return (challenge.startsWith("DPoP ") || challenge.startsWith("Bearer ")) && "error=\"invalid_token\"" in challenge
        }
    }
}
