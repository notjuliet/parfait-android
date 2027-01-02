package social.parfait.kit

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.buffer

/** A sign-in server and an account's server, answering as each test sets them to, without the network. */
private class FakeServers(var answer: (Request) -> Triple<Int, String, Map<String, String>>) {
    val asked = mutableListOf<Request>()
    val bodies = mutableListOf<String>()

    val http: OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        synchronized(this) {
            asked += request
            bodies += request.body?.let { body -> okio.Buffer().also(body::writeTo).readUtf8() } ?: ""
        }
        val (status, body, headers) = answer(request)
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("")
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }.build()

    fun form(index: Int): Map<String, String> = OAuthFlow.callbackParameters("?" + bodies[index])
}

class OAuthServerTest {
    private val server = AuthServerMetadata(
        issuer = "https://auth.test", authorizationEndpoint = "https://auth.test/authorize",
        tokenEndpoint = "https://auth.test/token", pushedAuthorizationRequestEndpoint = "https://auth.test/par",
        revocationEndpoint = "https://auth.test/revoke",
    )

    private fun pending() = PendingAuthorization("https://auth.test/authorize", "s1", "v", DPoPKey.software(), server, "did:plc:me")

    private fun token(sub: String = "did:plc:me", scope: String = "atproto transition:generic", access: String = "a") =
        """{ "access_token": "$access", "token_type": "DPoP", "refresh_token": "r", "scope": "$scope", "sub": "$sub", "expires_in": 60 }"""

    private suspend fun failure(work: suspend () -> Unit): String = try {
        work()
        "none"
    } catch (error: OAuthError) {
        error.message ?: ""
    }

    private val callback = "social.parfait:/callback?state=s1&iss=https%3A%2F%2Fauth.test&code=c"

    @Test
    fun anAnswerToAnotherSignInOrFromAnotherServerIsRefused() = runTest {
        val servers = FakeServers { Triple(500, "", emptyMap()) }
        val flow = OAuthFlow(OAuthClient.published(), http = servers.http)
        assertTrue("another sign-in" in failure { flow.finish(pending(), "social.parfait:/callback?state=s2&iss=https://auth.test&code=c") })
        assertTrue("another server" in failure { flow.finish(pending(), "social.parfait:/callback?state=s1&iss=https://evil.test&code=c") })
        assertTrue("another server" in failure { flow.finish(pending(), "social.parfait:/callback?state=s1&code=c") })
        assertTrue("approved" in failure { flow.finish(pending(), "social.parfait:/callback?state=s1&error=access_denied") })
        // In the app's words, not the server's.
        assertEquals(
            "Sign-in wasn't approved.",
            failure { flow.finish(pending(), "social.parfait:/callback?state=s1&error=access_denied&error_description=The+user+rejected+the+request") },
        )
        assertTrue(servers.asked.isEmpty())
    }

    @Test
    fun aSignInAsAnotherAccountOrWithoutAtprotoIsRefused() = runTest {
        val servers = FakeServers { Triple(200, token(sub = "did:plc:someone-else"), emptyMap()) }
        val flow = OAuthFlow(OAuthClient.published(), http = servers.http)
        assertTrue("a different account" in failure { flow.finish(pending(), callback) })
        // And the tokens it was given are handed back: the refresh token, which outlives the other, and the access token.
        val revoked = servers.asked.indices.filter { servers.asked[it].url.encodedPath == "/revoke" }.map { servers.form(it)["token"] }
        assertEquals(listOf("r", "a"), revoked)
        servers.answer = { Triple(200, token(scope = "transition:generic"), emptyMap()) }
        assertTrue("doesn't include atproto" in failure { flow.finish(pending(), callback) })
    }

    @Test
    fun anAnswerCutShortFailsRatherThanNeverComing() = runTest {
        // Its headers here, then the connection gone as its body's read.
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val cut = object : okio.Source {
                override fun read(sink: okio.Buffer, byteCount: Long): Long = throw IOException("connection reset")
                override fun timeout() = okio.Timeout.NONE
                override fun close() = Unit
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("")
                .body(cut.buffer().asResponseBody("application/json".toMediaType())).build()
        }.build()
        val failed = withContext(Dispatchers.Default) {
            withTimeout(5_000) { runCatching { http.send(Request.Builder().url("https://pds.test/").build()) } }
        }
        assertTrue(failed.exceptionOrNull() is IOException)
    }

    @Test
    fun onlyADidOfAKnownShapeIsLookedUp() = runTest {
        val servers = FakeServers { Triple(404, "", emptyMap()) }
        val resolver = IdentityResolver(servers.http)
        // A site's own did:web, and a did:plc as PLC makes them, are asked for (and not found, here).
        for (did in listOf("did:web:example.com", "did:plc:ewvi7nxzyoun6zhxrhs64oiz")) {
            assertTrue(runCatching { resolver.resolve(did) }.exceptionOrNull() is IdentityError.NoDocument)
        }
        assertEquals(listOf("example.com", "plc.directory"), servers.asked.map { it.url.host })
        // Anything that could lead elsewhere isn't asked for at all.
        servers.asked.clear()
        for (did in listOf("did:web:evil.test/x", "did:web:me@evil.test", "did:web:evil.test:8080", "did:plc:../../x", "did:plc:short", "did:key:z6Mk")) {
            assertTrue(runCatching { resolver.resolve(did) }.exceptionOrNull() is IdentityError.UnsupportedDid, did)
        }
        assertTrue(servers.asked.isEmpty())
    }

    @Test
    fun theTokenRequestIsProvedAndSaysWhoIsAsking() = runTest {
        // The first refused for want of the server's nonce, as atproto's servers do; asked again with it.
        var calls = 0
        val servers = FakeServers { request ->
            calls += 1
            when {
                calls == 1 -> Triple(400, """{ "error": "use_dpop_nonce" }""", mapOf("DPoP-Nonce" to "n1"))
                request.url.encodedPath == "/token" -> Triple(200, token(sub = "did:plc:someone-else"), emptyMap())
                else -> Triple(200, "{}", emptyMap())
            }
        }
        val flow = OAuthFlow(OAuthClient.published(), http = servers.http)
        failure { flow.finish(pending(), callback) }
        val first = servers.asked[0].header("DPoP")!!
        val second = servers.asked[1].header("DPoP")!!
        assertTrue(OAuthTest.verifies(first) && OAuthTest.verifies(second))
        fun claims(proof: String) = ParfaitJson.parseToJsonElement(base64UrlDecode(proof.split(".")[1]).decodeToString()) as JsonObject
        assertEquals(null, claims(first).str("nonce"))
        assertEquals("n1", claims(second).str("nonce"))
        assertEquals("https://auth.test/token", claims(second).str("htu"))
        val form = servers.form(1)
        assertEquals("authorization_code", form["grant_type"])
        assertEquals(OAuthClient.PUBLISHED_ID, form["client_id"])
        assertEquals(OAuthClient.PUBLISHED_REDIRECT, form["redirect_uri"])
        assertEquals("v", form["code_verifier"])
    }

    private fun described(vararg fields: Pair<String, Any>): String {
        val all = mutableMapOf<String, Any>(
            "issuer" to "https://auth.test", "authorization_endpoint" to "https://auth.test/authorize",
            "token_endpoint" to "https://auth.test/token", "pushed_authorization_request_endpoint" to "https://auth.test/par",
            "client_id_metadata_document_supported" to true, "require_pushed_authorization_requests" to true,
            "authorization_response_iss_parameter_supported" to true, "code_challenge_methods_supported" to listOf("S256"),
            "dpop_signing_alg_values_supported" to listOf("ES256"),
        )
        all.putAll(fields)
        return toJson(all).toString()
    }

    private fun serving(server: String, issuer: String = "https://auth.test") = FakeServers { request ->
        when (request.url.encodedPath) {
            "/.well-known/oauth-protected-resource" -> Triple(200, """{ "resource": "https://pds.test", "authorization_servers": ["$issuer"] }""", emptyMap())
            "/.well-known/oauth-authorization-server" -> Triple(200, server, emptyMap())
            else -> Triple(404, "", emptyMap())
        }
    }

    @Test
    fun aSignInServerIsTakenOnlyAsAtprotoHasIt() = runTest {
        val pds = "https://pds.test".toHttpUrl()
        suspend fun check(servers: FakeServers) = failure { OAuthFlow(OAuthClient.published(), http = servers.http).authServer(pds) }
        assertEquals("none", check(serving(described())))
        assertTrue("exactly one HTTPS authorization server" in check(serving(described(), issuer = "http://auth.test")))
        assertTrue("don't all use HTTPS" in check(serving(described("token_endpoint" to "http://auth.test/token"))))
        assertTrue("atproto's OAuth requirements" in check(serving(described("require_pushed_authorization_requests" to false))))
        assertTrue("atproto's OAuth requirements" in check(serving(described("code_challenge_methods_supported" to listOf("plain")))))
        assertTrue("atproto's OAuth requirements" in check(serving(described("dpop_signing_alg_values_supported" to listOf("RS256")))))
        assertTrue("client ID metadata documents" in check(serving(described("client_id_metadata_document_supported" to false))))
        assertTrue("OAuth metadata points to another server" in check(serving(described("issuer" to "https://other.test"))))
    }

    private fun session(clientId: String?, expired: Boolean = false) = OAuthSessionData(
        did = "did:plc:me", pds = "https://pds.test", server = server, key = DPoPKey.software(),
        accessToken = "old", refreshToken = "r1", scope = "atproto", clientId = clientId,
        expiresAt = if (expired) java.time.Instant.now().minusSeconds(60) else null,
    )

    @Test
    fun aSignInIsRenewedAsTheClientItWasMadeAs() = runTest {
        val servers = FakeServers { Triple(200, token(access = "new"), emptyMap()) }
        // One made as another client, as a debug build once did (a loopback one): renewed as that one still.
        val earlier = "http://localhost?redirect_uri=http%3A%2F%2F127.0.0.1%3A13215%2F&scope=atproto"
        val flow = OAuthFlow(OAuthClient.published(), http = servers.http)
        val published = flow.refresh(session(OAuthClient.PUBLISHED_ID))
        val older = flow.refresh(session(earlier))
        assertEquals(listOf(OAuthClient.PUBLISHED_ID, earlier), listOf(servers.form(0)["client_id"], servers.form(1)["client_id"]))
        assertEquals(OAuthClient.PUBLISHED_ID, published.clientId)
        assertEquals(earlier, older.clientId)
        assertEquals("new", published.accessToken)
        // Only replaced when a new one is issued.
        assertEquals("r", published.refreshToken)
    }

    @Test
    fun aTokenRunOutIsRenewedOnceHoweverManyAsk() = runTest {
        var renewals = 0
        val servers = FakeServers { request ->
            when {
                request.url.host == "auth.test" -> {
                    renewals += 1
                    Triple(200, token(access = "new"), emptyMap())
                }
                request.header("Authorization") == "DPoP old" ->
                    Triple(401, """{ "error": "InvalidToken" }""", mapOf("WWW-Authenticate" to """DPoP error="invalid_token""""))
                else -> Triple(200, """{ "ok": true }""", emptyMap())
            }
        }
        val store = MemorySessionStore()
        val flow = OAuthFlow(OAuthClient.published(), http = servers.http)
        val session = OAuthSession(session(OAuthClient.PUBLISHED_ID), flow, store, servers.http)
        val client = XrpcClient(session)
        val answers = (1..5).map { async { client.query("app.bsky.actor.getPreferences") } }.awaitAll()
        assertTrue(answers.all { it["ok"] == JsonPrimitive(true) })
        assertEquals(1, renewals)
        assertEquals("new", session.data.accessToken)
        // Kept at once: a renewal spends the old tokens.
        assertEquals("new", store.load("did:plc:me")?.accessToken)
    }

    @Test
    fun aRenewalWhoseAnswerIsLostIsAskedForAgain() = runTest {
        var renewals = 0
        val servers = FakeServers { request ->
            when {
                // The first renewal arrives, but its answer never comes back; asked again, it's answered.
                request.url.host == "auth.test" -> if (++renewals == 1) throw java.net.SocketTimeoutException("timeout")
                else Triple(200, token(access = "new"), emptyMap())
                else -> Triple(200, """{ "ok": true }""", emptyMap())
            }
        }
        val store = MemorySessionStore()
        val data = session(OAuthClient.PUBLISHED_ID, expired = true)
        val session = OAuthSession(data, OAuthFlow(OAuthClient.published(), http = servers.http), store, servers.http, retries = listOf(1))
        XrpcClient(session).query("app.bsky.actor.getPreferences")
        assertEquals(2, renewals)
        assertEquals("new", store.load("did:plc:me")?.accessToken)
    }

    @Test
    fun aRenewalThatNeverLeftIsntAskedForAgain() = runTest {
        var renewals = 0
        val servers = FakeServers { request ->
            if (request.url.host == "auth.test") {
                renewals += 1
                throw java.net.UnknownHostException("auth.test")
            }
            Triple(200, """{ "ok": true }""", emptyMap())
        }
        val data = session(OAuthClient.PUBLISHED_ID, expired = true)
        val session = OAuthSession(data, OAuthFlow(OAuthClient.published(), http = servers.http), MemorySessionStore(), servers.http, retries = listOf(1))
        // Tried with the old token all the same: the server decides.
        XrpcClient(session).query("app.bsky.actor.getPreferences")
        assertEquals(1, renewals)
    }

    @Test
    fun aSignInThatCantBeRenewedIsLetGo() = runTest {
        val servers = FakeServers { request ->
            if (request.url.host == "auth.test") Triple(400, """{ "error": "invalid_grant" }""", emptyMap())
            else Triple(401, "{}", mapOf("WWW-Authenticate" to """DPoP error="invalid_token""""))
        }
        val store = MemorySessionStore()
        val data = session(OAuthClient.PUBLISHED_ID, expired = true)
        store.save(data)
        var told = 0
        val session = OAuthSession(data, OAuthFlow(OAuthClient.published(), http = servers.http), store, servers.http, expired = { told += 1 })
        try {
            XrpcClient(session).query("app.bsky.actor.getPreferences")
            fail("signed in still")
        } catch (_: OAuthError.Expired) {
        }
        assertEquals(null, store.load("did:plc:me"))
        // Said, for the person to be asked to sign in again.
        assertEquals(1, told)
        // Signed in again as the same account: the session carries on as the new sign-in, its key and tokens.
        servers.answer = { request -> if (request.header("Authorization") == "DPoP fresh") Triple(200, """{ "ok": true }""", emptyMap()) else Triple(401, "{}", emptyMap()) }
        session.resume(data.copy(accessToken = "fresh", expiresAt = null, key = DPoPKey.software()))
        assertEquals(JsonPrimitive(true), XrpcClient(session).query("app.bsky.actor.getPreferences")["ok"])
        // Another account's sign-in isn't taken up.
        session.resume(data.copy(did = "did:plc:other", accessToken = "other"))
        assertEquals("fresh", session.data.accessToken)
    }

    @Test
    fun aRenewalUnderWayDoesntReplaceANewSignIn() = runTest {
        val arrived = CountDownLatch(1)
        val answered = CountDownLatch(1)
        val servers = FakeServers { request ->
            if (request.url.host == "auth.test") {
                arrived.countDown()
                answered.await(5, TimeUnit.SECONDS)
                Triple(200, token(access = "renewed"), emptyMap())
            } else Triple(200, """{ "ok": true }""", emptyMap())
        }
        val store = MemorySessionStore()
        val data = session(OAuthClient.PUBLISHED_ID, expired = true)
        store.save(data)
        val session = OAuthSession(data, OAuthFlow(OAuthClient.published(), http = servers.http), store, servers.http)
        val asking = async(Dispatchers.IO) { XrpcClient(session).query("app.bsky.actor.getPreferences") }
        withContext(Dispatchers.IO) { arrived.await() }
        // Signed in again while the old sign-in's being renewed, whose answer comes last.
        val again = data.copy(accessToken = "again", expiresAt = null, key = DPoPKey.software())
        val resuming = async(Dispatchers.IO) { session.resume(again) }
        withContext(Dispatchers.IO) { withTimeoutOrNull(100) { resuming.join() } }
        answered.countDown()
        listOf(asking, resuming).awaitAll()
        assertEquals("again", session.data.accessToken)
        assertEquals(again.key.stored, store.load(data.did)?.key?.stored)
    }

    @Test
    fun aSignInThatCantBeReadIsReplaced() {
        val kept = MemorySessionStore()
        val gone = mutableListOf<String>()
        var lost = true
        val store = object : SessionStore {
            override fun load(did: String) = if (lost) throw Malformed("no key in the Keystore") else kept.load(did)
            override fun save(session: OAuthSessionData) = kept.save(session)
            override fun delete(did: String) = kept.delete(did)
            override fun letGo(session: OAuthSessionData) { gone += session.accessToken }
            override fun accounts() = kept.accounts()
        }
        val data = session(OAuthClient.PUBLISHED_ID)
        store.replace(data)
        lost = false
        assertEquals("old", store.load(data.did)?.accessToken)
        // One that can be: its key goes, but not when it's the same.
        store.replace(data.copy(accessToken = "same"))
        assertEquals(emptyList(), gone)
        store.replace(data.copy(accessToken = "again", key = DPoPKey.software()))
        assertEquals("again", store.load(data.did)?.accessToken)
        assertEquals(listOf("same"), gone)
    }

    @Test
    fun signedOutNothingOfItIsKeptAgain() = runTest {
        val servers = FakeServers { request ->
            if (request.url.encodedPath == "/token") Triple(200, token(access = "new"), emptyMap()) else Triple(200, """{ "ok": true }""", emptyMap())
        }
        val store = MemorySessionStore()
        val data = session(OAuthClient.PUBLISHED_ID, expired = true)
        store.save(data)
        val session = OAuthSession(data, OAuthFlow(OAuthClient.published(), http = servers.http), store, servers.http)
        session.leave()
        assertEquals(null, store.load(data.did))
        // Signed in again to the same account, while the servers are still being told of the first.
        store.save(data.copy(refreshToken = "r9"))
        XrpcClient(session).query("app.bsky.actor.getPreferences")
        assertEquals("new", session.data.accessToken)
        assertEquals("r9", store.load(data.did)?.refreshToken)
        session.signOut()
        assertTrue(servers.asked.any { it.url.encodedPath == "/revoke" })
        assertEquals("r9", store.load(data.did)?.refreshToken)
    }

    @Test
    fun aPendingSignInSurvivesBeingKept() {
        val pending = pending()
        val kept = ParfaitJson.decodeFromString(PendingAuthorization.serializer(), ParfaitJson.encodeToString(PendingAuthorization.serializer(), pending))
        assertEquals(pending.state, kept.state)
        assertEquals(pending.key.jwk, kept.key.jwk)
        val data = session("x")
        val back = ParfaitJson.decodeFromString(OAuthSessionData.serializer(), ParfaitJson.encodeToString(OAuthSessionData.serializer(), data))
        assertEquals(data.copy(key = back.key), back)
    }
}
