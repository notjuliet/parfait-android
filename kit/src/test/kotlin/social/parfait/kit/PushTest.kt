package social.parfait.kit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

private const val ME = "did:plc:me"
private const val DAVE = "did:plc:dave"

class PushTest {
    private val asked = mutableListOf<Request>()

    /** A push server that answers each request so. */
    private fun server(status: Int = 200, body: String = "") = PushServer(
        "https://push.test".toHttpUrl(),
        OkHttpClient.Builder().addInterceptor { chain ->
            asked += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status).message("")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build(),
    )

    private fun said(request: Request): JsonObject =
        ParfaitJson.parseToJsonElement(okio.Buffer().also { request.body!!.writeTo(it) }.readUtf8()) as JsonObject

    @Test
    fun aSignInAsksToRegister() {
        assertTrue(PushServer.mayRegister(OAuthScope.full()))
        assertTrue("rpc:social.parfait.push.unregister?aud=did:web:push.parfait.social%23parfait_push" in OAuthScope.full().split(" "))
        assertFalse(PushServer.mayRegister("atproto transition:generic"))
    }

    @Test
    fun theServersKeyIsInItsDocument() = runTest {
        assertEquals("BKey", server(body = """{"service":[{"id":"#parfait_push","webPushKey":"BKey"}]}""").key())
        // One that pushes to iPhones alone.
        assertNull(server(body = """{"service":[{"id":"#parfait_push"}]}""").key())
        assertEquals("https://push.test/.well-known/did.json", asked.first().url.toString())
    }

    @Test
    fun registersAsTheAccountWithAPassForThat() = runTest {
        val pds = Recorder { 200 to """{"token":"pass"}""" }
        val device = PushDevice("https://fcm.test/send/AbC", "BPhone", "secret")
        server().register(XrpcClient(pds), device, setOf(PushKind.REPLY, PushKind.LIKE), mapOf("like" to "follows"))

        val pass = pds.sent.single()
        assertEquals("com.atproto.server.getServiceAuth", pass.nsid)
        assertEquals(
            listOf("aud" to "did:web:push.parfait.social#parfait_push", "lxm" to "social.parfait.push.register"), pass.query,
        )
        val request = asked.single()
        assertEquals("/xrpc/social.parfait.push.register", request.url.encodedPath)
        assertEquals("Bearer pass", request.header("authorization"))
        assertEquals(
            ParfaitJson.parseToJsonElement(
                """{"platform":"android","appId":"social.parfait.android","token":"https://fcm.test/send/AbC",
                    "keys":{"p256dh":"BPhone","auth":"secret"},"kinds":["reply","like"],"from":{"like":"follows"}}""",
            ),
            said(request),
        )
    }

    @Test
    fun theServersToldWhoToLeaveOut() {
        val settings = NotificationPreferences.read(
            ParfaitJson.parseToJsonElement(
                """{"like":{"include":"follows","list":true,"push":true},"repost":{"include":"all","list":true},
                    "follow":{"include":"all","list":false},"likeViaRepost":{"include":"all","list":false},
                    "verified":{"list":false}}""",
            ) as JsonObject,
        )
        assertEquals(mapOf("like" to "follows", "follow" to "off", "like-via-repost" to "off"), settings.pushedFrom)
    }

    @Test
    fun aPushIsReadAndSentOn() {
        val push = """{"recipient":"$ME","reason":"like-via-repost","uri":"at://$DAVE/app.bsky.feed.like/1","actor":"$DAVE"}"""
        val read = PushedNotification.read(push.encodeToByteArray())!!
        assertEquals(PushKind.LIKE, read.kind)
        assertEquals("New like", read.plainly)
        assertEquals(read, PushedNotification.read(read.json.encodeToByteArray()))
        assertNull(PushedNotification.read("hello".encodeToByteArray()))
        assertNull(PushedNotification.read("""{"recipient":"$ME"}""".encodeToByteArray()))
    }

    private fun pushed(reason: String, collection: String = "app.bsky.feed.like") = PushedNotification(ME, reason, "at://$DAVE/$collection/1", DAVE)

    /** Bluesky, listing a notification only from the `from`th time it's asked. */
    private fun bluesky(pushed: PushedNotification, words: String, from: Int = 1, viewer: String = "{}"): XrpcClient {
        var times = 0
        val dave = """{"did":"$DAVE","handle":"dave.test","displayName":"Dave","viewer":$viewer}"""
        return XrpcClient(Recorder { request ->
            200 to when (request.nsid) {
                "app.bsky.notification.listNotifications" -> {
                    assertEquals(listOf("reasons" to pushed.reason, "limit" to "100"), request.query)
                    val one = """{"uri":"${pushed.uri}","reason":"${pushed.reason}","author":$dave,"reasonSubject":"at://$ME/app.bsky.feed.post/mine"}"""
                    """{"notifications":[${if (++times >= from) one else ""}]}"""
                }
                else -> {
                    val uri = request.query.single().second
                    val author = if (ME in uri) """{"did":"$ME","handle":"me.test"}""" else dave
                    """{"posts":[{"uri":"$uri","cid":"c","author":$author,"indexedAt":"2026-12-01T00:00:00Z",
                        "record":{"text":"$words","createdAt":"2026-12-01T00:00:00Z"}}]}"""
                }
            }
        })
    }

    @Test
    fun aLikeIsOfTheAccountsPostAndAReplyIsItsOwn() = runTest {
        val like = pushed("like")
        val liked = bluesky(like, "hello").story(like) { ModerationOptions.defaults(ME) }!!
        assertEquals("Dave liked your post" to "hello", liked.title("me.test") to liked.words)
        assertEquals("at://$ME/app.bsky.feed.post/mine", liked.post?.uri)

        val reply = pushed("reply", "app.bsky.feed.post")
        val replied = bluesky(reply, "hi back").story(reply) { ModerationOptions.defaults(ME) }!!
        assertEquals("Dave replied" to "hi back", replied.title() to replied.words)
        assertEquals(reply.uri, replied.post?.uri)
        // With another account here to tell it from.
        assertEquals("Dave replied to @me.test", replied.title("me.test"))
        assertEquals("Dave mentioned @me.test", replied.copy(reason = "mention").title("me.test"))
        assertEquals("Dave quoted you", replied.copy(reason = "quote").title())
        // A picture with no words: who it was.
        assertEquals("@dave.test", bluesky(reply, "").story(reply) { ModerationOptions.defaults(ME) }!!.words)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun oneNotListedYetIsWaitedFor() = runTest {
        val like = pushed("like")
        assertEquals("hello", bluesky(like, "hello", from = 3).story(like) { ModerationOptions.defaults(ME) }?.words)
        assertEquals(3_000, currentTime)
        // Never listed, as someone muted's isn't.
        assertNull(bluesky(like, "hello", from = 100).story(like) { ModerationOptions.defaults(ME) })
    }

    @Test
    fun whatTheAccountWouldNotSeeIsNotShown() = runTest {
        val reply = pushed("reply", "app.bsky.feed.post")
        assertNull(bluesky(reply, "hi", viewer = """{"muted":true}""").story(reply) { ModerationOptions.defaults(ME) })
        val muting = ModerationOptions(ME, ModerationPreferences(keywordFilters = listOf(KeywordFilter(KeywordFilter.Preference(value = "spoilers", targets = listOf("content"))))))
        assertNull(bluesky(reply, "the spoilers").story(reply) { muting })
        assertEquals("the rest", bluesky(reply, "the rest").story(reply) { muting }?.words)
    }
}
