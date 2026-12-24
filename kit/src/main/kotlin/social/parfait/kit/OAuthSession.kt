package social.parfait.kit

import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.Dispatchers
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

    /** Forgets the sign-in kept for an account. */
    fun delete(did: String)

    /** Lets a sign-in's key go, once nothing's asked with it any more: it was made for that sign-in alone. */
    fun letGo(session: OAuthSessionData) = Unit

    /**
     * Keeps a new sign-in in place of the last to its account, whose key goes. One that can't be read any more is replaced
     * all the same, or there'd be no signing in again.
     */
    fun replace(session: OAuthSessionData) {
        val last = quietly { load(session.did) }
        save(session)
        if (last != null && last.key.stored != session.key.stored) letGo(last)
    }

    /** Every account with a sign-in kept. */
    fun accounts(): List<String>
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

    /**
     * Signed out on this phone (see [leave]): used once more to tell the servers, and nothing of it kept again, nor anything
     * of a sign-in made since to the same account touched.
     */
    @Volatile
    private var left = false

    /** The sign-in has run out, its key gone with it: nothing more is asked until it's signed in again (see [resume]). */
    @Volatile
    private var over = false

    override suspend fun send(request: XrpcRequest): HttpAnswer {
        if (over) throw OAuthError.Expired()
        if (unkept && withContext(Dispatchers.IO) { runCatching { store.save(data) }.isSuccess }) unkept = false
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
        return sender.send(signed, accessToken = token, server = DPoPSender.Server.RESOURCE, once = request.once)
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
                // Not if it was signed in again while this was on its way, nor once it's signed out.
                if (!left && data.accessToken == current.accessToken) {
                    over = true
                    quietly { store.delete(did) }
                    store.letGo(current)
                    expired?.invoke()
                }
                throw ranOut
            }
            data = renewed
            // Used from here on even if it can't be kept: the old ones are spent. Kept at the next request.
            if (!left) unkept = withContext(Dispatchers.IO) { runCatching { store.save(renewed) }.isFailure }
            // Signed out while this was on its way: not kept after all.
            if (left) {
                unkept = false
                quietly { if (store.load(did)?.refreshToken == renewed.refreshToken) store.delete(did) }
            }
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
     * Carries on as a new sign-in to the same account, kept in place of this one: everything asking through this session
     * asks through it from now on. After a renewal under way, which would otherwise be kept over it.
     */
    suspend fun resume(signedIn: OAuthSessionData) {
        if (signedIn.did != did) return
        renewing.withLock {
            withContext(Dispatchers.IO) { store.replace(signedIn) }
            data = signedIn
            sender = DPoPSender(signedIn.key, http)
            unkept = false
            over = false
        }
    }

    /**
     * Signs out here, for certain and at once: nothing of it kept from now on, by a request still on its way either. It can
     * still ask as the account, to tell the servers (see [signOut]).
     */
    fun leave() {
        if (left) return
        left = true
        unkept = false
        quietly { store.delete(did) }
    }

    /** Signs out: here for certain, and at the server as far as it can be. */
    suspend fun signOut() {
        leave()
        flow.revoke(data)
        store.letGo(data)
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
