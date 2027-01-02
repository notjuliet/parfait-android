package social.parfait.kit

import java.net.URLDecoder
import java.net.URLEncoder
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonObject
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** Who parfait says it is when asking an account's server for access, and what it asks for. */
data class OAuthClient(
    /** Where its description is published; a server reads it there. */
    val clientId: String,
    /** Where the server sends the person back, approved or not. */
    val redirectUri: String,
    val scope: String,
) {
    companion object {
        /** Where the app is published: parfait.social's description of the Android app. */
        const val PUBLISHED_ID = "https://parfait.social/oauth-android-client-metadata.json"

        /**
         * Where the person is sent back to: the app's own scheme, the client's domain reversed, as atproto has a
         * native app's and as the iOS app is sent back. Any build of the app takes it, whoever signed it.
         */
        const val PUBLISHED_REDIRECT = "social.parfait:/callback"

        /** The app as published: its description at [PUBLISHED_ID]. */
        fun published(
            clientId: String = PUBLISHED_ID,
            redirectUri: String = PUBLISHED_REDIRECT,
            scope: String = OAuthScope.full(),
        ) = OAuthClient(clientId, redirectUri, scope)
    }
}

/**
 * What parfait asks for when signing in, as the web app and the iOS app do (the web's vite.config.ts): full
 * access, in Bluesky's itemised format, Bluesky's AppView alone, as it reads through no other.
 */
object OAuthScope {
    fun full(appView: String = "did:web:api.bsky.app"): String {
        val labeler = "${Bluesky.LABELER}%23atproto_labeler"
        // The moderation inbox, from Bluesky's moderation service: reports made, actions on what's yours,
        // and appealing.
        val inbox = listOf(
            "listReports", "listActionedSubjects", "getAccountStatus", "getUnreadCount", "updateSeen",
            "appealActionedSubject",
        ).map { "rpc:tools.ozone.inbox.$it?aud=$labeler" }
        val scopes = listOf(
            "atproto",
            // Bluesky's published permission sets for a complete app and a complete chat client, each aimed
            // at the service that answers it.
            "include:app.bsky.authFullApp?aud=$appView%23bsky_appview",
            "include:chat.bsky.authFullChatClient?aud=did:web:api.bsky.chat%23bsky_chat",
            // Uploads (images, video), which no permission set may include.
            "blob:*/*",
            // Video goes through Bluesky's video service.
            "rpc:app.bsky.video.getUploadLimits?aud=*",
            "rpc:com.atproto.repo.uploadBlob?aud=*",
            // Telling a custom feed what's done with its posts, when it asks.
            "rpc:app.bsky.feed.sendInteractions?aud=*",
            // Your preferences (saved feeds, muted words, Following settings), which your server keeps and checks against the
            // AppView it's set up with, whichever is read through here: so any, or one set up with another (Blacksky's,
            // Eurosky's) refuses them.
            "rpc:app.bsky.actor.getPreferences?aud=*",
            "rpc:app.bsky.actor.putPreferences?aud=*",
            // Reporting, to whichever moderation service is picked.
            "rpc:com.atproto.moderation.createReport?aud=*",
        )
        return (scopes + inbox + PushServer.scopes).joinToString(" ")
    }
}

/**
 * As a form or a query carries it: everything but letters, digits and `-._~` escaped. UTF-8 by its name, here and in
 * [formDecoded]: Android has the ones that take a `Charset` only from 13.
 */
internal val String.formEncoded: String
    get() = URLEncoder.encode(this, "UTF-8").replace("+", "%20").replace("*", "%2A").replace("%7E", "~")

/** Read back from a form or a query: throws where its escapes are broken. */
internal val String.formDecoded: String
    get() = URLDecoder.decode(this, "UTF-8")

/** An authorization server, as it describes itself: where each step of a sign-in is made. */
@Serializable
data class AuthServerMetadata(
    val issuer: String,
    @SerialName("authorization_endpoint") val authorizationEndpoint: String,
    @SerialName("token_endpoint") val tokenEndpoint: String,
    @SerialName("pushed_authorization_request_endpoint") val pushedAuthorizationRequestEndpoint: String,
    @SerialName("revocation_endpoint") val revocationEndpoint: String? = null,
)

/** Moments kept as atproto writes them. */
object InstantSerializer : KSerializer<Instant> {
    override val descriptor = PrimitiveSerialDescriptor("Instant", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): Instant = Instant.parse(decoder.decodeString())
}

/** A signed-in account's sign-in, as kept: who, where, its tokens, and the key they're bound to. */
@Serializable
data class OAuthSessionData(
    val did: String,
    /** The account's own server, which its requests go to. */
    val pds: String,
    val server: AuthServerMetadata,
    val key: DPoPKey,
    val accessToken: String,
    val refreshToken: String? = null,
    val scope: String,
    @Serializable(with = InstantSerializer::class) val expiresAt: Instant? = null,
    /** The client it was signed in as: its tokens are renewed as that one, no other. */
    val clientId: String? = null,
)

sealed class OAuthError(message: String) : Exception(message) {
    /** The server's own refusal: its name for it, and what it says of it. */
    class Server(val error: String, val description: String?) : OAuthError(description ?: error)

    /**
     * The person said no, or closed the page: said in the app's words. The server's own are kept, but they're
     * written about the person ("The user rejected the request"), not to them.
     */
    class Denied(val description: String?) : OAuthError("Sign-in wasn't approved.")

    /** Something came back that shouldn't have: a step answered for another, or by another. */
    open class Mismatch(what: String) : OAuthError("Sign-in security check failed: $what.")

    /** An answer to a sign-in other than the one under way: that one's still to be finished. */
    class OtherSignIn : Mismatch("the response was for another sign-in")

    /**
     * Approved as another account than the one asked for, on the server's page: theirs to put right, by signing in again
     * as the one they meant. `handle` is that one's, where it has one; its DID stands in for it otherwise.
     */
    class OtherAccount(handle: String?, did: String) :
        OAuthError("You signed in as a different account. Sign in again as ${handle?.let { "@$it" } ?: did}.")

    class Unsupported(what: String) : OAuthError("Couldn't sign in with your hosting provider: $what.")

    /** The sign-in has run out and can't be renewed: signing in again is the way back. */
    class Expired : OAuthError("Your sign-in has expired. Sign in again to continue.")
}

/**
 * A sign-in under way: the page to send the person to, and what's kept to finish it once they're back. Kept
 * whole, as Android may close the app while the person is away approving it.
 */
@Serializable
data class PendingAuthorization(
    /** The account's server's own page, where the person approves or doesn't. */
    val url: String,
    val state: String,
    val verifier: String,
    val key: DPoPKey,
    val server: AuthServerMetadata,
    /** The account it was started for: the one signed in must be it, as atproto has it. */
    val account: String,
    /** That account's handle, to name it by if another's signed in instead. */
    val handle: String? = null,
)

/**
 * Signing in with OAuth as atproto does it: the account's server is found from its handle, asked to expect
 * the person (a pushed request), and, once they've approved on its own page, asked for tokens bound to a key
 * made for this sign-in.
 */
class OAuthFlow(
    val client: OAuthClient,
    /** How a sign-in's key is made: in the Android Keystore on a phone. */
    private val makeKey: () -> DPoPKey = DPoPKey::software,
    private val http: OkHttpClient = Http.client,
    internal val resolver: IdentityResolver = IdentityResolver(http),
) {
    /**
     * For renewing tokens, which everything else waits for: an answer lost on the way is given up on soon, and asked for again
     * while the server still takes the old ones (see [OAuthSession]).
     */
    private val renewing = http.newBuilder().readTimeout(15, TimeUnit.SECONDS).build()

    /** Starts a sign-in for an account, by handle or DID. Throws if it can't be found, or its server can't sign parfait in. */
    suspend fun begin(identifier: String): PendingAuthorization {
        val identity = resolver.resolve(identifier)
        val server = authServer(identity.pds.toHttpUrl())
        val key = withContext(Dispatchers.IO) { makeKey() }
        val state = randomBytes(18).base64Url
        val verifier = randomBytes(32).base64Url
        val pushed = ask(
            server.pushedAuthorizationRequestEndpoint,
            mapOf(
                "response_type" to "code",
                "code_challenge" to challenge(verifier),
                "code_challenge_method" to "S256",
                "state" to state,
                "redirect_uri" to client.redirectUri,
                "scope" to client.scope,
                "login_hint" to (identity.handle ?: identity.did),
            ),
            key,
        )
        val requestUri = pushed.need("request_uri")
        val page = server.authorizationEndpoint.toHttpUrl().newBuilder()
            .encodedQuery("client_id=${client.clientId.formEncoded}&request_uri=${requestUri.formEncoded}")
            .build()
        return PendingAuthorization(page.toString(), state, verifier, key, server, identity.did, identity.handle)
    }

    /** Finishes a sign-in with the address the person was sent back to. */
    suspend fun finish(pending: PendingAuthorization, callback: String): OAuthSessionData {
        val value = callbackParameters(callback)
        if (value["state"] != pending.state) throw OAuthError.OtherSignIn()
        value["error"]?.let { error ->
            if (error == "access_denied") throw OAuthError.Denied(value["error_description"])
            throw OAuthError.Server(error, value["error_description"])
        }
        if (value["iss"] != pending.server.issuer) throw OAuthError.Mismatch("the response came from another server")
        val code = value["code"] ?: throw OAuthError.Mismatch("the response had no authorization code")

        val token = TokenResponse.read(
            ask(
                pending.server.tokenEndpoint,
                mapOf(
                    "grant_type" to "authorization_code",
                    "code" to code,
                    "code_verifier" to pending.verifier,
                    "redirect_uri" to client.redirectUri,
                ),
                pending.key,
            )
        )
        token.check()
        // The account it was started for, no other: a switch of account on the server's page is a sign-in to
        // start again, as the one asked for.
        if (token.sub != pending.account) {
            revoke(token, pending)
            throw OAuthError.OtherAccount(pending.handle, pending.account)
        }
        // The server says which account it signed in: that account must be one it speaks for.
        val identity = resolver.resolve(token.sub)
        val own = authServer(identity.pds.toHttpUrl())
        if (own.issuer != pending.server.issuer) {
            revoke(token, pending)
            throw OAuthError.Mismatch("${token.sub}'s PDS uses a different authorization server")
        }
        return OAuthSessionData(
            did = token.sub,
            pds = identity.pds,
            server = pending.server,
            key = pending.key,
            accessToken = token.accessToken,
            refreshToken = token.refreshToken,
            scope = token.scope,
            expiresAt = token.expiry,
            clientId = client.clientId,
        )
    }

    /** The client a sign-in was made as, which renews and revokes it. */
    private fun clientIdOf(session: OAuthSessionData): String = session.clientId ?: client.clientId

    /** A sign-in with new tokens in place of ones that have run out, or are about to. */
    suspend fun refresh(session: OAuthSessionData): OAuthSessionData {
        val refreshToken = session.refreshToken ?: throw OAuthError.Expired()
        val token = try {
            TokenResponse.read(
                ask(
                    session.server.tokenEndpoint,
                    mapOf("grant_type" to "refresh_token", "refresh_token" to refreshToken),
                    session.key, clientIdOf(session), renewing,
                )
            )
        } catch (error: OAuthError.Server) {
            if (error.error == "invalid_grant") throw OAuthError.Expired()
            throw error
        }
        token.check()
        if (token.sub != session.did) throw OAuthError.Mismatch("the renewed sign-in was for another account")
        return session.copy(
            accessToken = token.accessToken,
            // Only replaced when a new one is issued.
            refreshToken = token.refreshToken ?: refreshToken,
            scope = token.scope,
            expiresAt = token.expiry,
            clientId = clientIdOf(session),
        )
    }

    /** Signs out at the server, as far as it can be: a failure leaves nothing more to do. */
    suspend fun revoke(session: OAuthSessionData) {
        revoke(session.refreshToken ?: session.accessToken, session.server, session.key, clientIdOf(session))
    }

    /** Tokens just given that won't be used: the refresh token, which outlives the other, and the access token. */
    private suspend fun revoke(token: TokenResponse, pending: PendingAuthorization) {
        token.refreshToken?.let { revoke(it, pending.server, pending.key) }
        revoke(token.accessToken, pending.server, pending.key)
    }

    private suspend fun revoke(token: String, server: AuthServerMetadata, key: DPoPKey, clientId: String? = null) {
        val endpoint = server.revocationEndpoint ?: return
        quietly { send(endpoint, mapOf("token" to token), key, clientId) }
    }

    // Asking an authorization server

    private class TokenResponse(
        val accessToken: String,
        val tokenType: String,
        val refreshToken: String?,
        val scope: String,
        val sub: String,
        expiresIn: Double?,
    ) {
        val expiry: Instant? = expiresIn?.let { Instant.now().plusMillis((it * 1000).toLong()) }

        fun check() {
            if (tokenType != "DPoP") throw OAuthError.Mismatch("the token isn't DPoP-bound")
            // An atproto sign-in, as asked: one granted without it isn't one.
            if ("atproto" !in scope.split(" ")) throw OAuthError.Mismatch("the granted scope doesn't include atproto")
        }

        companion object {
            fun read(body: JsonObject) = TokenResponse(
                body.need("access_token"), body.need("token_type"), body.str("refresh_token"), body.need("scope"),
                body.need("sub"), body.double("expires_in"),
            )
        }
    }

    private suspend fun ask(
        endpoint: String, form: Map<String, String>, key: DPoPKey, clientId: String? = null, by: OkHttpClient = http,
    ): JsonObject {
        val answer = send(endpoint, form, key, clientId, by)
        if (!answer.isSuccess) {
            OAuthErrorBody.read(answer)?.let { throw OAuthError.Server(it.error, it.description) }
            throw OAuthError.Server("http_${answer.status}", null)
        }
        return ParfaitJson.parseToJsonElement(answer.text) as? JsonObject ?: throw Malformed("not an object")
    }

    private suspend fun send(
        endpoint: String, form: Map<String, String>, key: DPoPKey, clientId: String? = null, by: OkHttpClient = http,
    ): HttpAnswer {
        val fields = form + ("client_id" to (clientId ?: client.clientId))
        val body = FormBody.Builder().apply {
            for ((name, value) in fields.toSortedMap()) add(name, value)
        }.build()
        val request = Request.Builder().url(endpoint).post(body).build()
        return DPoPSender(key, by).send(request, server = DPoPSender.Server.AUTHORIZATION)
    }

    // Finding an account's authorization server

    /** The server that signs people in for an account's own server, as each says of the other. */
    suspend fun authServer(pds: HttpUrl): AuthServerMetadata {
        val resource = wellKnown("oauth-protected-resource", pds)
        if (resource.str("resource") != pds.origin) throw OAuthError.Mismatch("${pds.host}'s OAuth metadata points to another server")
        val servers = resource.strings("authorization_servers")
        val issuer = servers?.singleOrNull()?.toHttpUrlOrNull()
        if (issuer == null || issuer.scheme != "https") throw OAuthError.Unsupported("it doesn't list exactly one HTTPS authorization server")

        val described = wellKnown("oauth-authorization-server", issuer)
        val metadata = try {
            ParfaitJson.decodeFromJsonElement(AuthServerMetadata.serializer(), described)
        } catch (_: Exception) {
            throw OAuthError.Unsupported("its authorization server metadata couldn't be read")
        }
        if (metadata.issuer != issuer.origin) throw OAuthError.Mismatch("${issuer.host}'s OAuth metadata points to another server")
        if (described.bool("client_id_metadata_document_supported") != true) {
            throw OAuthError.Unsupported("it doesn't support client ID metadata documents")
        }
        // What atproto has every sign-in server do, which a sign-in here relies on: pushed requests, PKCE by
        // hash, ES256 proofs, and saying who answered.
        if (described.bool("require_pushed_authorization_requests") != true ||
            described.bool("authorization_response_iss_parameter_supported") != true ||
            described.strings("code_challenge_methods_supported")?.contains("S256") != true ||
            described.strings("dpop_signing_alg_values_supported")?.contains("ES256") != true
        ) throw OAuthError.Unsupported("it doesn't meet atproto's OAuth requirements")
        // Tokens and codes go only over https.
        val endpoints = listOfNotNull(
            metadata.authorizationEndpoint, metadata.tokenEndpoint, metadata.pushedAuthorizationRequestEndpoint,
            metadata.revocationEndpoint,
        )
        if (!endpoints.all { it.toHttpUrlOrNull()?.scheme == "https" }) throw OAuthError.Unsupported("its OAuth endpoints don't all use HTTPS")
        val theirs = described.strings("protected_resources")
        if (theirs != null && resource.str("resource") !in theirs) {
            throw OAuthError.Mismatch("${pds.host} isn't listed by its authorization server")
        }
        return metadata
    }

    private suspend fun wellKnown(name: String, server: HttpUrl): JsonObject {
        val request = Request.Builder().url("${server.origin}/.well-known/$name").header("accept", "application/json").build()
        val answer = http.send(request)
        if (answer.status == 404) throw OAuthError.Unsupported("${server.host} has no $name metadata")
        if (answer.status != 200) throw OAuthError.Unsupported("${server.host} returned ${answer.status} for its $name metadata")
        return ParfaitJson.parseToJsonElement(answer.text) as? JsonObject ?: throw OAuthError.Unsupported("${server.host} has no $name metadata")
    }

    companion object {
        /** What a verifier is checked against (PKCE, S256): only its hash is sent ahead. */
        fun challenge(verifier: String): String = sha256(verifier.encodeToByteArray()).base64Url

        /** What a sign-in's answer says: in the query, or after a `#` where a server was asked to put it there. */
        fun callbackParameters(callback: String): Map<String, String> {
            val query = callback.substringAfter('?', "").substringBefore('#')
            val fragment = callback.substringAfter('#', "")
            val found = mutableMapOf<String, String>()
            for (part in (query.split('&') + fragment.split('&'))) {
                if (part.isEmpty()) continue
                val name = part.substringBefore('=').formDecoded
                val value = part.substringAfter('=', "").formDecoded
                found.putIfAbsent(name, value)
            }
            return found
        }
    }
}
