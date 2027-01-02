package social.parfait.kit

import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Keeps what's sent rather than sending it, and answers as it's told to. */
internal class Recorder(private val answer: (XrpcRequest) -> Pair<Int, String> = { 200 to """{"uri":"at://did:plc:me/app.bsky.feed.like/3abc","cid":"c"}""" }) : XrpcTransport {
    val sent = mutableListOf<XrpcRequest>()

    override suspend fun send(request: XrpcRequest): HttpAnswer {
        sent += request
        val (status, body) = answer(request)
        return HttpAnswer(status, okhttp3.Headers.headersOf(), body.encodeToByteArray())
    }

    fun body(index: Int): JsonObject = ParfaitJson.parseToJsonElement(sent[index].body!!.decodeToString()) as JsonObject
}

internal fun post(json: String): PostView = PostView.read(ParfaitJson.parseToJsonElement(json) as JsonObject)

class RichTextTest {
    private fun facet(start: Int, end: Int, feature: Facet.Feature) = Facet(Facet.ByteSlice(start, end), listOf(feature))

    @Test
    fun plainTextIsOneSegment() {
        assertEquals(listOf(RichTextSegment("hello")), RichText.segments("hello", null))
        assertTrue(RichText.segments("", null).isEmpty())
    }

    @Test
    fun facetsAreCountedInBytes() {
        // The emoji is four bytes, the é two: the mention starts at byte 9.
        val text = "🍨 café @juliet.paris hi"
        val start = "🍨 café ".encodeToByteArray().size
        val end = start + "@juliet.paris".length
        assertEquals(
            listOf(
                RichTextSegment("🍨 café "),
                RichTextSegment("@juliet.paris", listOf(Facet.Feature.Mention("did:plc:x"))),
                RichTextSegment(" hi"),
            ),
            RichText.segments(text, listOf(facet(start, end, Facet.Feature.Mention("did:plc:x")))),
        )
    }

    @Test
    fun facetsOutOfOrderOverlappingOrPastTheEnd() {
        val text = "one two three"
        val segments = RichText.segments(
            text,
            listOf(
                facet(8, 99, Facet.Feature.Tag("three")),
                facet(0, 3, Facet.Feature.Link("https://one.example")),
                // Starts inside the first: left out.
                facet(2, 6, Facet.Feature.Tag("overlap")),
                // Backwards: left out.
                facet(6, 4, Facet.Feature.Tag("backwards")),
            ),
        )
        assertEquals(listOf("one", " two ", "three"), segments.map { it.text })
        assertEquals(Facet.Feature.Link("https://one.example"), segments[0].feature)
        assertEquals(Facet.Feature.Tag("three"), segments[2].feature)
    }

    @Test
    fun linksMentionsAndTagsAreFoundInABio() {
        val bio = "🍨 makes parfait.social, see https://example.com/a#b (@juliet.paris) #swift #2026 mail me@example.com."
        val facets = RichText.detect(bio)
        val found = RichText.segments(bio, facets).mapNotNull { segment -> segment.feature?.let { segment.text to it } }
        assertEquals(listOf("parfait.social", "https://example.com/a#b", "@juliet.paris", "#swift"), found.map { it.first })
        assertEquals(Facet.Feature.Link("https://parfait.social"), found[0].second)
        assertEquals(Facet.Feature.Mention("juliet.paris"), found[2].second)
        assertEquals(Facet.Feature.Tag("swift"), found[3].second)
        // And the text comes back whole.
        assertEquals(bio, RichText.segments(bio, facets).joinToString("") { it.text })
    }

    @Test
    fun aFacetEndingInsideACharacterIsPulledIn() {
        // Byte 3 is the middle of the emoji (bytes 1 to 5).
        assertEquals(listOf("a", "🍨b"), RichText.segments("a🍨b", listOf(facet(0, 3, Facet.Feature.Tag("a")))).map { it.text })
    }

    @Test
    fun datesAsAtprotoWritesThem() {
        val whole = assertNotNull(ATProtoDate.parse("2026-11-27T12:00:00Z"))
        assertEquals(whole, ATProtoDate.parse("2026-11-27T12:00:00.000Z"))
        assertEquals(whole, ATProtoDate.parse("2026-11-27T12:00:00.000000Z"))
        assertEquals(whole, ATProtoDate.parse("2026-11-27T13:00:00+01:00"))
        assertEquals(whole.plusMillis(500), ATProtoDate.parse("2026-11-27T12:00:00.5Z"))
        assertEquals(whole.plusMillis(123), ATProtoDate.parse("2026-11-27T12:00:00.123456Z"))
        assertNull(ATProtoDate.parse("yesterday"))
        assertEquals("2026-11-27T12:00:00.500Z", whole.plusMillis(500).atproto)
    }
}

class OAuthTest {
    @Test
    fun pkceChallengeMatchesTheRfc() {
        // RFC 7636, appendix B.
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", OAuthFlow.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }

    @Test
    fun proofIsSignedAndSaysWhatItIsFor() {
        val key = DPoPKey.software()
        val url = "https://pds.example/xrpc/app.bsky.feed.getTimeline?limit=30#top".toHttpUrl()
        val proof = key.proof("GET", url, "n-1", "token")
        val parts = proof.split(".")
        assertEquals(3, parts.size)
        fun part(text: String) = ParfaitJson.parseToJsonElement(base64UrlDecode(text).decodeToString()) as JsonObject
        val header = part(parts[0])
        assertEquals("dpop+jwt", header.str("typ"))
        assertEquals("ES256", header.str("alg"))
        val jwk = header.needObject("jwk")
        assertEquals("EC", jwk.str("kty"))
        assertEquals("P-256", jwk.str("crv"))

        val claims = part(parts[1])
        assertEquals("GET", claims.str("htm"))
        assertEquals("https://pds.example/xrpc/app.bsky.feed.getTimeline", claims.str("htu"))
        assertEquals("n-1", claims.str("nonce"))
        assertEquals(sha256("token".encodeToByteArray()).base64Url, claims.str("ath"))
        assertTrue(verifies(proof))
    }

    @Test
    fun keySurvivesBeingKept() {
        val key = DPoPKey.software()
        val kept = ParfaitJson.decodeFromString(DPoPKey.serializer(), ParfaitJson.encodeToString(DPoPKey.serializer(), key))
        assertEquals(key.jwk, kept.jwk)
        assertTrue(verifies(kept.proof("GET", "https://pds.test/".toHttpUrl(), null, null)))
    }

    @Test
    fun theAnswerIsReadFromTheQueryOrTheFragment() {
        val query = OAuthFlow.callbackParameters("social.parfait:/callback?state=s&iss=https%3A%2F%2Fbsky.social&code=c")
        assertEquals(mapOf("state" to "s", "iss" to "https://bsky.social", "code" to "c"), query)
        val fragment = OAuthFlow.callbackParameters("social.parfait:/callback#state=s&code=c")
        assertEquals("c", fragment["code"])
    }

    @Test
    fun thePublishedClientIsSentBackToItsOwnScheme() {
        val client = OAuthClient.published()
        assertEquals("https://parfait.social/oauth-android-client-metadata.json", client.clientId)
        // The client's domain reversed, as atproto has a native app's scheme, and one slash.
        val scheme = client.clientId.toHttpUrl().host.split(".").reversed().joinToString(".")
        assertEquals("$scheme:/callback", client.redirectUri)
        assertTrue(client.scope.startsWith("atproto "))
    }

    companion object {
        /** Whether a proof is signed by the key it names. */
        fun verifies(proof: String): Boolean {
            val parts = proof.split(".")
            val header = ParfaitJson.parseToJsonElement(base64UrlDecode(parts[0]).decodeToString()) as JsonObject
            val jwk = header.needObject("jwk")
            val parameters = AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }
            val point = ECPoint(BigInteger(1, base64UrlDecode(jwk.need("x"))), BigInteger(1, base64UrlDecode(jwk.need("y"))))
            val public = KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(point, parameters.getParameterSpec(ECParameterSpec::class.java)))
            val raw = base64UrlDecode(parts[2])
            fun integer(bytes: ByteArray): ByteArray {
                val trimmed = bytes.dropWhile { it == 0.toByte() }.toByteArray()
                val value = if (trimmed.isNotEmpty() && trimmed[0] < 0) byteArrayOf(0) + trimmed else trimmed
                return byteArrayOf(0x02, value.size.toByte()) + value
            }
            val sequence = integer(raw.copyOfRange(0, 32)) + integer(raw.copyOfRange(32, 64))
            val der = byteArrayOf(0x30, sequence.size.toByte()) + sequence
            return Signature.getInstance("SHA256withECDSA").run {
                initVerify(public)
                update("${parts[0]}.${parts[1]}".encodeToByteArray())
                verify(der)
            }
        }
    }
}

class RecordTest {
    @Test
    fun anAddressIsTakenApart() {
        val address = RecordAddress.parse("at://did:plc:me/app.bsky.feed.like/3abc")
        assertEquals(RecordAddress("did:plc:me", "app.bsky.feed.like", "3abc"), address)
        assertNull(RecordAddress.parse("https://example.com/a/b/c"))
        assertNull(RecordAddress.parse("at://did:plc:me/app.bsky.feed.like"))
    }

    @Test
    fun linksLeadToParfaitByDid() {
        assertEquals("https://parfait.social/did:plc:me/post/3abc", WebLink.post("at://did:plc:me/app.bsky.feed.post/3abc"))
        assertNull(WebLink.post("at://did:plc:me/app.bsky.feed.like/3abc"))
        assertEquals("https://parfait.social/did:plc:me", WebLink.profile("did:plc:me"))
    }

    @Test
    fun someoneIsMutedBlockedAndUnmuted() = runTest {
        val recorder = Recorder()
        val client = XrpcClient(recorder)
        client.setMute(true, "did:plc:them")
        client.setMute(false, "did:plc:them")
        assertEquals(listOf("app.bsky.graph.muteActor", "app.bsky.graph.unmuteActor"), recorder.sent.map { it.nsid })
        assertEquals(json("actor" to "did:plc:them"), recorder.body(0))
        client.block("did:plc:them", "did:plc:me")
        assertEquals("app.bsky.graph.block", recorder.body(2).str("collection"))
        assertEquals("did:plc:them", recorder.body(2).needObject("record").str("subject"))
    }

    @Test
    fun aLikeIsWrittenAndTakenBack() = runTest {
        val post = FeedPage.read(ParfaitJson.parseToJsonElement(FeedTest.PAGE) as JsonObject).feed[0].post
        val recorder = Recorder()
        val client = XrpcClient(recorder)
        val like = client.like(post, "did:plc:me")
        assertEquals("at://did:plc:me/app.bsky.feed.like/3abc", like.uri)
        val written = recorder.sent[0]
        assertEquals(XrpcRequest.Method.POST, written.method)
        assertEquals("com.atproto.repo.createRecord", written.nsid)
        val body = recorder.body(0)
        assertEquals("did:plc:me", body.str("repo"))
        assertEquals("app.bsky.feed.like", body.str("collection"))
        val record = body.needObject("record")
        assertEquals("app.bsky.feed.like", record.str("\$type"))
        assertEquals(json("uri" to post.uri, "cid" to post.cid), record.obj("subject"))
        assertNotNull(record.date("createdAt"))

        client.deleteRecord(like.uri)
        assertEquals("com.atproto.repo.deleteRecord", recorder.sent[1].nsid)
        assertEquals(json("repo" to "did:plc:me", "collection" to "app.bsky.feed.like", "rkey" to "3abc"), recorder.body(1))
    }

    /** Answers a handle with a DID, and keeps what else is sent. */
    private fun server() = Recorder { request ->
        val known = request.query.firstOrNull()?.second == "juliet.paris"
        when {
            request.nsid.endsWith("resolveHandle") -> (if (known) 200 else 400) to """{"did":"did:plc:juliet"}"""
            else -> 200 to """{"uri":"at://did:plc:me/app.bsky.feed.post/3new","cid":"n"}"""
        }
    }

    @Test
    fun aReplyAnswersItsParentAndKeepsTheThreadsRoot() = runTest {
        // Itself a reply: what answers it shares its root.
        val parent = post(
            """
            { "uri": "at://did:plc:a/app.bsky.feed.post/2", "cid": "c2",
              "author": { "did": "did:plc:a", "handle": "a.example" }, "indexedAt": "2026-11-27T12:00:00Z",
              "record": { "text": "a reply", "reply": {
                "root": { "uri": "at://did:plc:r/app.bsky.feed.post/1", "cid": "c1" },
                "parent": { "uri": "at://did:plc:r/app.bsky.feed.post/1", "cid": "c1" } } } }
            """
        )
        val server = server()
        val client = XrpcClient(server)
        client.post(
            ThreadPart("  hi @juliet.paris and @nobody.example, see example.com #swift \n", langs = listOf("en")),
            Compose.replyRefs(parent), "did:plc:me", resolver = client, anyone = client,
        )
        val written = server.body(server.sent.size - 1)
        assertEquals("app.bsky.feed.post", written.str("collection"))
        val record = written.needObject("record")
        val text = record.need("text")
        assertEquals("hi @juliet.paris and @nobody.example, see example.com #swift", text)
        assertEquals(listOf("en"), record.strings("langs"))
        assertEquals("parfait android", record.str("via"))
        val reply = record.needObject("reply")
        assertEquals("at://did:plc:r/app.bsky.feed.post/1", reply.needObject("root").str("uri"))
        assertEquals(json("uri" to parent.uri, "cid" to "c2"), reply.obj("parent"))

        // The handle that's someone's is a mention, by DID; the one that isn't stays words.
        val facets = record.arr("facets")!!.objects
        val features = facets.map { it.arr("features")!!.objects.first() }
        assertEquals(listOf("mention", "link", "tag"), features.map { it.need("\$type").substringAfter('#') })
        assertEquals("did:plc:juliet", features[0].str("did"))
        assertEquals("https://example.com", features[1].str("uri"))
        // Each where its words are, counted in bytes.
        val index = facets[0].needObject("index")
        val bytes = text.encodeToByteArray().copyOfRange(index.int("byteStart")!!, index.int("byteEnd")!!)
        assertEquals("@juliet.paris", bytes.decodeToString())
    }

    @Test
    fun aQuoteCarriesThePostAndAPostAloneCarriesNothing() = runTest {
        val quoted = post(
            """
            { "uri": "at://did:plc:a/app.bsky.feed.post/9", "cid": "c9",
              "author": { "did": "did:plc:a", "handle": "a.example" }, "indexedAt": "2026-11-27T12:00:00Z",
              "record": { "text": "worth quoting" } }
            """
        )
        val server = server()
        val client = XrpcClient(server)
        client.post(ThreadPart("look", quote = RecordRef(quoted.uri, quoted.cid)), did = "did:plc:me", resolver = client)
        var record = server.body(server.sent.size - 1).needObject("record")
        val embed = record.needObject("embed")
        assertEquals("app.bsky.embed.record", embed.str("\$type"))
        assertEquals(json("uri" to quoted.uri, "cid" to "c9"), embed.obj("record"))
        assertTrue(record["reply"] == null && record["facets"] == null && record["langs"] == null)
        // Replying to a post that started its thread: it's the root too.
        assertEquals(quoted.uri, Compose.replyRefs(quoted).root.uri)

        client.post(ThreadPart("alone"), did = "did:plc:me", resolver = client)
        record = server.body(server.sent.size - 1).needObject("record")
        assertNull(record["embed"])
    }

    @Test
    fun aPostsLengthIsCountedAsAReaderWould() {
        assertEquals(300, Compose.remaining(""))
        // A family is one character, and space at the ends doesn't count.
        assertEquals(297, Compose.remaining("  👨‍👩‍👧 é \n"))
        assertEquals(-1, Compose.remaining("a".repeat(301)))
    }

    @Test
    fun aFollowPointsAtWhoIsFollowed() = runTest {
        val recorder = Recorder()
        XrpcClient(recorder).follow("did:plc:them", "did:plc:me")
        assertEquals("app.bsky.graph.follow", recorder.body(0).str("collection"))
        assertEquals("did:plc:them", recorder.body(0).needObject("record").str("subject"))
    }
}

class DraftTest {
    private val me = "did:plc:me"
    private val refs = ReplyRefs(RecordRef("at://a/app.bsky.feed.post/1", "c1"), RecordRef("at://a/app.bsky.feed.post/2", "c2"))

    @Test
    fun draftsAreKeptAsTypedAndListedNewestFirst() {
        val list = DraftList()
        val early = Instant.ofEpochSecond(1000)
        list.start("a", me, now = early)
        list.write("first", "a", now = early)
        list.start("b", me, now = early)
        list.write("second", "b", now = early.plusSeconds(60))
        list.start("empty", me)
        list.start("theirs", "did:plc:other")
        list.write("not mine", "theirs")
        // A reply waits on its post, not in the list.
        val reply = Draft.replyId(refs.parent.uri)
        list.start(reply, me, reply = refs)
        list.write("a reply", reply)

        assertEquals(listOf("second", "first"), list.listed(me).map { it.text })
        assertEquals("a reply", list[reply]?.text)
        // Started again, it's found as it was left.
        list.start(reply, me, reply = refs)
        assertEquals("a reply", list[reply]?.text)

        // What was left empty goes, but for one still open.
        list.start("open", me)
        list.prune(setOf("open"))
        assertTrue(list["empty"] == null && list["open"] != null && list["a"] != null)

        val kept = ParfaitJson.decodeFromString(DraftList.serializer(), ParfaitJson.encodeToString(DraftList.serializer(), list))
        assertEquals(list, kept)
        list.discard("a")
        assertEquals(listOf("second"), list.listed(me).map { it.text })
    }

    @Test
    fun aDraftCanBeSentOnceItHasSomethingThatFits() {
        val list = DraftList()
        list.start("a", me)
        assertFalse(list["a"]!!.canSend)
        list.write("  \n", "a")
        assertFalse(list["a"]!!.canSend)
        list.write("a".repeat(301), "a")
        assertTrue(!list["a"]!!.canSend && list["a"]!!.worthKeeping)
        list.write("hello", "a")
        assertTrue(list["a"]!!.canSend)
    }
}
