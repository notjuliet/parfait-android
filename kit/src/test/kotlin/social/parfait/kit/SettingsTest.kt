package social.parfait.kit

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** An account's own repository and preferences, kept as they're written and answered back. */
internal class FakeRepo(var preferences: List<JsonObject> = emptyList()) {
    val records = mutableMapOf<String, JsonObject>()
    val asked = mutableListOf<XrpcRequest>()
    private var version = 0

    private fun key(collection: String, rkey: String) = "$collection/$rkey"

    val transport = XrpcTransport { request ->
        asked += request
        val body = request.body?.let { ParfaitJson.parseToJsonElement(it.decodeToString()) as JsonObject }
        val query = request.query.toMap()
        val (status, answer) = when (request.nsid) {
            "app.bsky.actor.getPreferences" -> 200 to json("preferences" to preferences)
            // As Tranquil has it: anyone's to read, but written only by a request that names the service sign-in was for.
            "app.bsky.actor.putPreferences" -> if (request.headers["atproto-proxy"] == Bluesky.APP_VIEW_PROXY) {
                preferences = body!!.arr("preferences")!!.objects
                200 to json()
            } else {
                403 to json("error" to "InsufficientScope")
            }
            "com.atproto.repo.getRecord" -> records[key(query.getValue("collection"), query.getValue("rkey"))]
                ?.let { 200 to json("value" to it, "cid" to "v$version") }
                ?: (400 to json("error" to "RecordNotFound"))
            "com.atproto.repo.putRecord" -> {
                version += 1
                records[key(body!!.need("collection"), body.need("rkey"))] = body.needObject("record")
                200 to json("uri" to "at://x", "cid" to "v$version")
            }
            "com.atproto.repo.deleteRecord" -> {
                records.remove(key(body!!.need("collection"), body.need("rkey")))
                200 to json()
            }
            else -> 200 to json("uri" to "at://did:plc:me/x/1", "cid" to "c")
        }
        HttpAnswer(status, okhttp3.Headers.headersOf(), answer.toString().encodeToByteArray())
    }

    val client = XrpcClient(transport)

    fun record(collection: String, rkey: String) = records[key(collection, rkey)]
}

class PostSettingsTest {
    private fun repo() = Recorder { request ->
        // Made where it was asked to be: under the key the write gave it.
        if (request.nsid.endsWith("applyWrites")) {
            val key = ParfaitJson.parseToJsonElement(request.body!!.decodeToString()).asObject()!!.arr("writes")!!.objects.first().need("rkey")
            200 to """{"results":[{"uri":"at://did:plc:me/app.bsky.feed.post/$key","cid":"c"},{},{}]}"""
        } else if (request.nsid.endsWith("resolveHandle")) {
            400 to "{}"
        } else {
            200 to """{"uri":"at://did:plc:me/app.bsky.feed.post/k","cid":"c"}"""
        }
    }

    @Test
    fun aPostGoesOutWithItsRulesInOneWrite() = runTest {
        val repo = repo()
        val client = XrpcClient(repo)
        val made = client.post(
            ThreadPart(
                "hello **there**", interaction = PostInteraction(listOf(PostInteraction.ReplyRule.Following), quotes = false),
                labels = listOf("nudity"), langs = listOf("fr", "en"),
            ),
            did = "did:plc:me", resolver = client,
        )
        val asked = repo.sent.last()
        assertEquals("com.atproto.repo.applyWrites", asked.nsid)
        val writes = repo.body(repo.sent.size - 1).arr("writes")!!.objects
        assertEquals("at://did:plc:me/app.bsky.feed.post/${writes[0].need("rkey")}", made.uri)
        assertEquals(listOf("app.bsky.feed.post", "app.bsky.feed.threadgate", "app.bsky.feed.postgate"), writes.map { it.str("collection") })
        // All under one key, the gates pointing at the post.
        val key = writes[0].need("rkey")
        assertTrue(key.length == 13 && writes.all { it.str("rkey") == key })
        val post = writes[0].needObject("value")
        assertEquals(listOf("fr", "en"), post.strings("langs"))
        assertEquals(listOf(json("val" to "nudity")), post.needObject("labels").arr("values")!!.objects)
        assertEquals(1, post.arr("facets")?.size)
        val gate = writes[1].needObject("value")
        assertEquals("at://did:plc:me/app.bsky.feed.post/$key", gate.str("post"))
        assertEquals(listOf(json("\$type" to "app.bsky.feed.threadgate#followingRule")), gate.arr("allow")!!.objects)

        // With nothing asked of it, it's written as ever.
        client.post(ThreadPart("plain", interaction = PostInteraction.ANYONE), did = "did:plc:me", resolver = client)
        assertEquals("com.atproto.repo.createRecord", repo.sent.last().nsid)
    }

    private fun preferences(json: String) = AccountPreferences.read(ParfaitJson.parseToJsonElement(json) as JsonObject)

    @Test
    fun newPostsStartFromTheAccountsDefaultAndLabelsSayTimeLeft() {
        val read = preferences(
            """{"preferences":[{"${'$'}type":"app.bsky.actor.defs#postInteractionSettingsPref","threadgateAllowRules":[{"${'$'}type":"app.bsky.feed.threadgate#followerRule"},{"${'$'}type":"app.bsky.feed.threadgate#listRule","list":"at://x/app.bsky.graph.list/1"}],"postgateEmbeddingRules":[{"${'$'}type":"app.bsky.feed.postgate#disableRule"}]}]}"""
        )
        assertEquals(
            PostInteraction(listOf(PostInteraction.ReplyRule.Follower, PostInteraction.ReplyRule.OnList("at://x/app.bsky.graph.list/1")), quotes = false),
            read.defaultInteraction,
        )
        assertEquals(PostInteraction.ANYONE, preferences("""{"preferences":[]}""").defaultInteraction)
        // The same people, in another order, is the same choice.
        val mention = PostInteraction.ReplyRule.Mention
        val follower = PostInteraction.ReplyRule.Follower
        assertTrue(PostInteraction(listOf(mention, follower), true).same(PostInteraction(listOf(follower, mention), true)))
        assertFalse(PostInteraction(emptyList(), true).same(PostInteraction.ANYONE))

        val now = Instant.ofEpochSecond(1_000_000)
        fun badge(seconds: Long?) = LabelBadge("x", "X", alert = false, onAccount = false, expires = seconds?.let { now.plusSeconds(it) })
        assertNull(badge(null).left(now))
        assertEquals("1 hour left", badge(3600).left(now))
        assertEquals("6 hours left", badge(5 * 3600 + 1).left(now))
        assertEquals("26 days left", badge(26 * 86400 - 60).left(now))
        assertEquals("ended", badge(-1).left(now))
    }

    @Test
    fun replyRulesNameListsAndAreKeptWithDrafts() {
        val list = "at://did:plc:me/app.bsky.graph.list/3abc"
        val both = PostInteraction(listOf(PostInteraction.ReplyRule.Mention, PostInteraction.ReplyRule.OnList(list)), quotes = true)
        val again = ParfaitJson.decodeFromString(PostInteraction.serializer(), ParfaitJson.encodeToString(PostInteraction.serializer(), both))
        assertEquals(both, again)
        assertEquals(json("\$type" to "app.bsky.feed.threadgate#listRule", "list" to list), PostInteraction.ReplyRule.OnList(list).record)
        assertNull(PostInteraction.ReplyRule.of("app.bsky.feed.threadgate#listRule"))
        assertEquals("People on a list can reply", PostInteraction(listOf(PostInteraction.ReplyRule.OnList(list)), true).label)

        // As Bluesky gives it with a post: and said as the web says it.
        val gate = Threadgate.read(
            ParfaitJson.parseToJsonElement(
                """{"record":{"allow":[{"${'$'}type":"app.bsky.feed.threadgate#followerRule"},{"${'$'}type":"app.bsky.feed.threadgate#listRule","list":"at://x/app.bsky.graph.list/1"},{"${'$'}type":"app.bsky.feed.threadgate#listRule","list":"at://x/app.bsky.graph.list/2"}]},"lists":[{"uri":"at://x/app.bsky.graph.list/1","name":"Pals"}]}"""
            ) as JsonObject
        )
        assertEquals("Some people can reply", gate.label)
        assertEquals("Only @alex.test's followers, people on Pals, or people on a list can reply.", gate.why("alex.test"))
    }

    @Test
    fun keysComeInOrderAndACardIsCarried() {
        val keys = (0 until 50).map { RecordKey.new() }
        assertTrue(keys == keys.sorted() && keys.toSet().size == 50)
        assertEquals("Anyone can reply", PostInteraction.ANYONE.label)
        assertEquals("No one can reply", PostInteraction(emptyList(), true).label)

        val card = PostCard("https://a.test", "A", "about", null)
        val quote = RecordRef("at://did:plc:a/app.bsky.feed.post/1", "c")
        val both = NewEmbed.of(emptyList(), card = card, quote = quote)!!.json
        assertEquals("app.bsky.embed.recordWithMedia", both.str("\$type"))
        val media = both.needObject("media")
        assertEquals("app.bsky.embed.external", media.str("\$type"))
        assertEquals("A", media.needObject("external").str("title"))
    }
}

class GatesTest {
    private val me = "did:plc:me"
    private val post = "at://did:plc:me/app.bsky.feed.post/3abc"

    @Test
    fun aPinIsLaidOverTheProfileAsItWas() = runTest {
        val repo = FakeRepo()
        repo.records["app.bsky.actor.profile/self"] = json("\$type" to "app.bsky.actor.profile", "displayName" to "Me")
        repo.client.pin(RecordRef(post, "c"), me)
        val profile = assertNotNull(repo.record("app.bsky.actor.profile", "self"))
        assertEquals("Me", profile.str("displayName"))
        assertEquals(json("uri" to post, "cid" to "c"), profile.obj("pinnedPost"))
        // Written over the version read, no other.
        assertEquals("v0", repo.asked.last { it.nsid == "com.atproto.repo.putRecord" }.body!!.decodeToString().let { (ParfaitJson.parseToJsonElement(it) as JsonObject).str("swapRecord") })
        repo.client.pin(null, me)
        assertNull(repo.record("app.bsky.actor.profile", "self")!!["pinnedPost"])
    }

    @Test
    fun aReplyHiddenKeepsWhoMayReplyAndNothingLeftGoes() = runTest {
        val repo = FakeRepo()
        val reply = "at://did:plc:them/app.bsky.feed.post/1"
        repo.client.hideReply(reply, post, hidden = true, me)
        assertEquals(listOf(reply), repo.record("app.bsky.feed.threadgate", "3abc")!!.strings("hiddenReplies"))
        // Rules set since: kept when the reply's shown again.
        repo.client.setInteraction(PostInteraction(listOf(PostInteraction.ReplyRule.Following), true), post, me)
        repo.client.hideReply(reply, post, hidden = false, me)
        val gate = assertNotNull(repo.record("app.bsky.feed.threadgate", "3abc"))
        assertEquals(emptyList(), gate.strings("hiddenReplies"))
        assertEquals(listOf(json("\$type" to Threadgate.FOLLOWING)), gate.arr("allow")!!.objects)
        assertEquals(PostInteraction(listOf(PostInteraction.ReplyRule.Following), true), repo.client.interaction(post, me))
        // Anyone again, nothing hidden: the gate goes.
        repo.client.setInteraction(PostInteraction.ANYONE, post, me)
        assertNull(repo.record("app.bsky.feed.threadgate", "3abc"))
        assertEquals(PostInteraction.ANYONE, repo.client.interaction(post, me))
    }

    @Test
    fun aQuoteDetachedKeepsWhetherItMayBeQuoted() = runTest {
        val repo = FakeRepo()
        val quote = "at://did:plc:them/app.bsky.feed.post/9"
        repo.client.setInteraction(PostInteraction(null, quotes = false), post, me)
        repo.client.detach(quote, post, detached = true, me)
        val gate = assertNotNull(repo.record("app.bsky.feed.postgate", "3abc"))
        assertEquals(listOf(quote), gate.strings("detachedEmbeddingUris"))
        assertEquals(PostInteraction.DISABLE_QUOTES, gate.arr("embeddingRules")!!.objects.single().lexiconType)
        assertFalse(repo.client.interaction(post, me).quotes)
        // Quotes allowed again: the one detached stays out.
        repo.client.setInteraction(PostInteraction.ANYONE, post, me)
        assertEquals(listOf(quote), repo.record("app.bsky.feed.postgate", "3abc")!!.strings("detachedEmbeddingUris"))
        repo.client.detach(quote, post, detached = false, me)
        assertNull(repo.record("app.bsky.feed.postgate", "3abc"))
    }
}

class PreferenceWritingTest {
    private fun pref(vararg fields: Pair<String, Any?>) = json(*fields)

    @Test
    fun theOrderIsReadAsBlueskyKeepsIt() {
        fun read(vararg prefs: JsonObject) = AccountPreferences.read(json("preferences" to prefs.toList())).replySort
        assertEquals(ReplySort.TOP, read())
        assertEquals(ReplySort.TOP, read(pref("\$type" to "app.bsky.actor.defs#threadViewPref", "sort" to "hotness")))
        assertEquals(ReplySort.NEWEST, read(pref("\$type" to "app.bsky.actor.defs#threadViewPref", "sort" to "newest")))
        assertEquals(ReplySort.OLDEST, read(pref("\$type" to "app.bsky.actor.defs#threadViewPref", "sort" to "oldest")))
        assertEquals(ReplySort.TOP, read(pref("\$type" to "app.bsky.actor.defs#threadViewPref", "sort" to "most-likes")))
    }

    @Test
    fun savingTheOrderKeepsTheRestOfTheSetting() = runTest {
        val repo = FakeRepo(
            listOf(
                pref("\$type" to "app.bsky.actor.defs#threadViewPref", "sort" to "oldest", "prioritizeFollowedUsers" to true),
                pref("\$type" to "app.bsky.actor.defs#adultContentPref", "enabled" to false),
            )
        )
        repo.client.saveReplySort(ReplySort.TOP)
        val thread = repo.preferences.first { it.lexiconType == "app.bsky.actor.defs#threadViewPref" }
        assertEquals("hotness", thread.str("sort"))
        assertEquals(true, thread.bool("prioritizeFollowedUsers"))
        assertEquals(2, repo.preferences.size)
        val empty = FakeRepo()
        empty.client.saveReplySort(ReplySort.NEWEST)
        assertEquals("newest", empty.preferences.first().str("sort"))
    }

    @Test
    fun aLabelsOlderNameIsChangedWithIt() = runTest {
        fun kept(label: String, visibility: String) = json("\$type" to "app.bsky.actor.defs#contentLabelPref", "label" to label, "visibility" to visibility)
        val repo = FakeRepo(listOf(kept("nsfw", "hide"), kept("gore", "warn")))
        fun now() = AccountPreferences.read(json("preferences" to repo.preferences)).moderation.globalLabelPreferences
        // Chosen under the older name alone, it counts.
        assertEquals(LabelPreference.HIDE, now()["porn"])
        repo.client.setVisibility(LabelPreference.IGNORE, "porn")
        assertEquals(LabelPreference.IGNORE, now()["porn"])
        // As Bluesky's own app goes by the older one; one that isn't there isn't made.
        assertEquals("ignore", repo.preferences.first { it.str("label") == "nsfw" }.str("visibility"))
        assertEquals("warn", repo.preferences.first { it.str("label") == "gore" }.str("visibility"))
        repo.client.setVisibility(LabelPreference.HIDE, "sexual")
        assertTrue(repo.preferences.none { it.str("label") == "suggestive" })
    }

    @Test
    fun aRecordMadeIsRefusedIfTheresOneByThen() = runTest {
        val repo = FakeRepo()
        repo.client.hideReply("at://did:plc:b/app.bsky.feed.post/r", "at://did:plc:me/app.bsky.feed.post/p", hidden = true, "did:plc:me")
        val written = repo.asked.last { it.nsid == "com.atproto.repo.putRecord" }.body!!.decodeToString()
        assertTrue("\"swapRecord\":null" in written)
    }

    @Test
    fun mutedWordsLabelsAndLabelersAreWrittenWithTheRestKept() = runTest {
        val unknown = pref("\$type" to "app.bsky.actor.defs#somethingNew", "keep" to "me")
        val repo = FakeRepo(listOf(unknown))
        val word = MutedWord(value = "spoilers", excludesFollowing = true)
        val tag = MutedWord(value = "#tag", inText = false)
        repo.client.mute(tag)
        repo.client.mute(word)
        val words = repo.client.mutedWords()
        assertEquals(listOf("spoilers", "#tag"), words.map { it.value })
        assertTrue(words[0].inText && words[0].excludesFollowing && !words[1].inText)
        // Read back as a filter: a word muted in text, and not from people followed.
        val read = AccountPreferences.read(json("preferences" to repo.preferences)).moderation.keywordFilters
        assertTrue(read[0].appliesToContent && read[0].excludesFollowing && !read[1].appliesToContent && read[1].appliesToTags)
        // One taken away leaves the others, by its id, or, kept without one, by what it says.
        repo.client.unmute(tag)
        assertEquals(listOf("spoilers"), repo.client.mutedWords().map { it.value })
        repo.preferences = repo.preferences.map { pref ->
            if (pref.lexiconType != "app.bsky.actor.defs#mutedWordsPref") pref else pref.with("items" to toJson(listOf(json("value" to "old"), word.stored)))
        }
        repo.client.unmute(MutedWord(value = "old"))
        assertEquals(listOf("spoilers"), repo.client.mutedWords().map { it.value })

        repo.client.setAdultContent(true)
        repo.client.setVisibility(LabelPreference.HIDE, "nudity")
        repo.client.setVisibility(LabelPreference.WARN, "spam-ring", labeler = "did:plc:lab")
        repo.client.setVisibility(LabelPreference.IGNORE, "nudity")
        repo.client.setLabeler("did:plc:lab", subscribed = true)
        val now = AccountPreferences.read(json("preferences" to repo.preferences))
        assertTrue(now.moderation.adultContentEnabled)
        assertEquals(LabelPreference.IGNORE, now.moderation.globalLabelPreferences["nudity"])
        assertEquals(LabelPreference.WARN, now.moderation.preferencesByLabeler["did:plc:lab"]?.get("spam-ring"))
        assertEquals(listOf("did:plc:lab"), now.labelers)
        assertEquals(1, repo.preferences.count { it.lexiconType == "app.bsky.actor.defs#contentLabelPref" && it.str("label") == "nudity" })
        repo.client.setLabeler("did:plc:lab", subscribed = false)
        assertEquals(emptyList(), AccountPreferences.read(json("preferences" to repo.preferences)).labelers)
        assertTrue(unknown in repo.preferences)
    }

    @Test
    fun changesToPreferencesMadeTogetherEachStay() = runTest {
        val repo = FakeRepo()
        // Each answer takes a moment, as a server's does: made at once, both would read them before either wrote.
        val slow = XrpcClient(XrpcTransport { request -> repo.transport.send(request).also { delay(10) } })
        listOf(async { slow.setAdultContent(true) }, async { slow.saveReplySort(ReplySort.NEWEST) }, async { slow.mute(MutedWord(value = "a")) }).awaitAll()
        assertEquals(3, repo.preferences.size)
    }

    @Test
    fun aPinnedListThatCantBeReadJustNowStaysAsItWas() = runTest {
        val kept = "at://did:plc:a/app.bsky.graph.list/kept"
        val gone = "at://did:plc:a/app.bsky.graph.list/gone"
        val preferences = AccountPreferences.read(
            json("preferences" to listOf(json("\$type" to "app.bsky.actor.defs#savedFeedsPrefV2", "items" to listOf(kept, gone).map { json("type" to "list", "value" to it, "pinned" to true) }))),
        )
        val had = listOf(PinnedFeed(Route.FeedList(kept), "Kept"), PinnedFeed(Route.FeedList(gone), "Gone"))
        val server = Recorder { request ->
            if (request.query.toMap()["list"] == gone) 400 to """{"error":"InvalidRequest","message":"List not found"}""" else 503 to "{}"
        }
        assertEquals(listOf("Kept"), XrpcClient(server).pinnedFeeds(preferences, had).map { it.title })
    }

    @Test
    fun aLinkThatCantBeReadJustNowIsntTakenForGone() = runTest {
        val profile = StoredProfile(json("links" to listOf("1", "2").map { json("uri" to "at://did:plc:me/app.bsky.actor.link/$it") }), "c")
        fun answer(request: XrpcRequest, second: Pair<Int, String>) =
            if (request.query.toMap()["rkey"] == "1") 200 to """{"uri":"at://did:plc:me/app.bsky.actor.link/1","cid":"c","value":{"url":"https://a.example"}}""" else second
        val gone = XrpcClient(Recorder { answer(it, 400 to """{"error":"RecordNotFound"}""") }).storedLinks("did:plc:me", profile)
        assertEquals(listOf("https://a.example"), gone.map { it.url })
        val failed = runCatching { XrpcClient(Recorder { answer(it, 503 to "{}") }).storedLinks("did:plc:me", profile) }
        assertIs<XrpcError>(failed.exceptionOrNull())
    }

    @Test
    fun aFeedIsPinnedFromTheOlderFormInTheNewer() = runTest {
        val repo = FakeRepo(listOf(pref("\$type" to "app.bsky.actor.defs#savedFeedsPref", "pinned" to listOf("at://f/1"), "saved" to listOf("at://f/1", "at://f/2"))))
        repo.client.setPinned("feed", "at://f/2", pinned = true)
        val items = AccountPreferences.read(json("preferences" to repo.preferences)).savedItems
        assertEquals(listOf("following", "at://f/1", "at://f/2"), items.map { it.value })
        assertTrue(items.all { it.pinned })
        repo.client.unsave("feed", "at://f/1")
        assertEquals(listOf("following", "at://f/2"), AccountPreferences.read(json("preferences" to repo.preferences)).savedItems.map { it.value })
    }

    @Test
    fun someoneWhoseRepostsAreHiddenSaysSoAndHidingThemIsAMuteOfThemAlone() = runTest {
        val who = ProfileBasic.read(ParfaitJson.parseToJsonElement("""{ "did": "did:plc:a", "handle": "a.example", "viewer": { "muted": false, "mutedOnlyReposts": true } }""") as JsonObject)
        val viewer = assertNotNull(who.viewer)
        assertTrue(viewer.mutedOnlyReposts && !viewer.muted)
        val graph = Recorder { 200 to "{}" }
        val client = XrpcClient(graph)
        client.setMute(true, "did:plc:a", onlyReposts = true)
        client.setMute(false, "did:plc:a", onlyReposts = true)
        client.setMute(true, "did:plc:a")
        assertEquals(listOf("app.bsky.graph.muteActor", "app.bsky.graph.unmuteActor", "app.bsky.graph.muteActor"), graph.sent.map { it.nsid })
        assertEquals(JsonPrimitive(true), graph.body(0)["onlyReposts"])
        assertNull(graph.body(1)["onlyReposts"])
        assertNull(graph.body(2)["onlyReposts"])
    }
}

class LabelerDescriptionsTest {
    private val described = """
        { "views": [ { "${'$'}type": "app.bsky.labeler.defs#labelerViewDetailed",
          "uri": "at://did:plc:lab/app.bsky.labeler.service/self", "cid": "c", "indexedAt": "2026-01-01T00:00:00Z",
          "creator": { "did": "did:plc:lab", "handle": "lab.example" },
          "policies": { "labelValues": ["spam-ring"], "labelValueDefinitions": [
            { "identifier": "spam-ring", "severity": "alert", "blurs": "content", "defaultSetting": "hide",
              "locales": [ { "lang": "en", "name": "Spam ring", "description": "Part of one." } ] } ] } } ] }
    """

    private val preferences = AccountPreferences.read(
        ParfaitJson.parseToJsonElement("""{ "preferences": [ { "${'$'}type": "app.bsky.actor.defs#labelersPref", "labelers": [ { "did": "did:plc:lab" } ] } ] }""") as JsonObject
    )

    @Test
    fun aLabelerThatCantBeAskedMeansWhatItDidLastTime() = runTest {
        var answering = true
        val client = XrpcClient(Recorder { if (answering) 200 to described else 503 to """{ "error": "Unavailable" }""" })
        val kept = MemoryKeeping()
        val first = client.moderation(preferences, "did:plc:me", kept)
        assertNotNull(first.definitions["did:plc:lab"]?.get("spam-ring"))
        assertFalse(first.definitionsStale)
        assertEquals(listOf("did:plc:lab"), first.services.map { it.did })
        answering = false
        val later = client.moderation(preferences, "did:plc:me", kept)
        assertNotNull(later.definitions["did:plc:lab"]?.get("spam-ring"))
        assertTrue(later.definitionsStale)
        // The same with nothing asked, as the app starts.
        assertEquals(first, preferences.moderationAsKept("did:plc:me", kept))
    }

    @Test
    fun neverReadIsStaleAndEmpty() = runTest {
        val options = XrpcClient(Recorder { 503 to "{}" }).moderation(preferences, "did:plc:me", MemoryKeeping())
        assertTrue(options.definitions.isEmpty() && options.definitionsStale)
    }
}

class ThreadsReadTest {
    private fun item(n: Int, depth: Int, parent: Int?, by: String = "a", own: Boolean = true): String {
        val reply = parent?.let { """, "reply": { "root": { "uri": "at://did:plc:a/app.bsky.feed.post/1", "cid": "c" }, "parent": { "uri": "at://did:plc:a/app.bsky.feed.post/$it", "cid": "c" } }""" } ?: ""
        return """
            { "uri": "at://did:plc:$by/app.bsky.feed.post/$n", "depth": $depth,
              "value": { "${'$'}type": "app.bsky.unspecced.defs#threadItemPost", "opThread": $own, "moreReplies": 0, "hiddenByThreadgate": false,
                "post": { "uri": "at://did:plc:$by/app.bsky.feed.post/$n", "cid": "c", "indexedAt": "2026-11-27T12:00:00Z",
                  "author": { "did": "did:plc:$by", "handle": "$by.example" }, "record": { "text": "$n"$reply } } } }
        """
    }

    private fun page(vararg items: String) = ThreadPage.read(ParfaitJson.parseToJsonElement("""{ "thread": [${items.joinToString(",")}] }""") as JsonObject)

    @Test
    fun theAuthorsOwnThreadIsReadFromItsStartWithoutOthersReplies() {
        val page = page(item(1, 0, null), item(2, 1, 1), item(9, 1, 1, "b", own = false), item(3, 2, 2), item(4, 3, 3))
        val found = ThreadPage.ownThread(page.thread, emptyList())
        assertEquals(listOf("1", "2", "3", "4"), found.map { it.record.text })
        assertEquals(4, page.ownThreadLength)
        // Carried on from the last found, without repeating it.
        val more = page(item(4, 0, 3), item(5, 1, 4))
        assertEquals(listOf("1", "2", "3", "4", "5"), ThreadPage.ownThread(more.thread, found).map { it.record.text })
    }

    @Test
    fun onlyAReplyToTheirOwnPostInTheirOwnThreadGoesOnIt() {
        fun item(author: String, root: String?, parent: String?): FeedViewPost {
            val reply = root?.let { """, "reply": { "root": { "uri": "at://$it/app.bsky.feed.post/1", "cid": "c" }, "parent": { "uri": "at://$parent/app.bsky.feed.post/2", "cid": "c" } }""" } ?: ""
            return FeedViewPost(post("""{ "uri": "at://$author/app.bsky.feed.post/3", "cid": "c", "indexedAt": "2026-11-27T12:00:00Z", "author": { "did": "$author", "handle": "a.example" }, "record": { "text": "x"$reply } }"""))
        }
        assertTrue(item("did:plc:a", "did:plc:a", "did:plc:a").continuesOwnThread)
        assertFalse(item("did:plc:a", "did:plc:b", "did:plc:a").continuesOwnThread)
        assertFalse(item("did:plc:a", "did:plc:a", "did:plc:b").continuesOwnThread)
        assertFalse(item("did:plc:a", null, null).continuesOwnThread)
    }

    @Test
    fun aStarterPackFeedOrListSharedInAPostIsKnownForWhatItIs() {
        fun quote(record: String) = Embed.read(ParfaitJson.parseToJsonElement("""{ "${'$'}type": "app.bsky.embed.record#view", "record": $record }""") as JsonObject).quote
        val creator = """{ "did": "did:plc:a", "handle": "a.example" }"""
        val pack = assertIs<Embed.Quote.StarterPack>(quote("""{ "${'$'}type": "app.bsky.graph.defs#starterPackViewBasic", "uri": "at://did:plc:a/app.bsky.graph.starterpack/1", "cid": "c", "creator": $creator, "listItemCount": 12, "record": { "name": "Pacific", "list": "at://did:plc:a/app.bsky.graph.list/1" } }""")).pack
        assertTrue(pack.name == "Pacific" && pack.people == 12)
        val feed = assertIs<Embed.Quote.Feed>(quote("""{ "${'$'}type": "app.bsky.feed.defs#generatorView", "uri": "at://did:plc:a/app.bsky.feed.generator/f", "cid": "c", "did": "did:web:f", "creator": $creator, "displayName": "Cats", "indexedAt": "2026-11-27T12:00:00Z" }""")).feed
        assertEquals("Cats", feed.displayName)
        val list = assertIs<Embed.Quote.List>(quote("""{ "${'$'}type": "app.bsky.graph.defs#listView", "uri": "at://did:plc:a/app.bsky.graph.list/1", "cid": "c", "creator": $creator, "name": "Friends", "purpose": "app.bsky.graph.defs#modlist", "indexedAt": "2026-11-27T12:00:00Z" }""")).list
        assertTrue(list.name == "Friends" && list.isModeration)
    }

    /**
     * An account's server that keeps preferences as Bluesky's own does (its getPreferences.ts and putPreferences.ts): meant for
     * the service a request names, or else the AppView it's set up with, which the sign-in has to cover; and passed on, not
     * kept, when that isn't its AppView. Or as Tranquil has it (`tranquil`): anyone signed in may read them, one that names no
     * service is meant for the server itself, and it keeps them whoever's named.
     */
    private class PreferencesServer(val appView: String, override val allowed: String, val tranquil: Boolean = false) : XrpcTransport {
        var kept = 0

        private fun covers(method: String, service: String) = allowed.split(" ").any {
            it == "rpc:$method?aud=*" || it == "include:app.bsky.authFullApp?aud=${service.replace("#", "%23")}"
        }

        override suspend fun send(request: XrpcRequest): HttpAnswer {
            val service = request.headers["atproto-proxy"] ?: if (tranquil) "did:web:pds.example" else "$appView#bsky_appview"
            val reading = request.nsid == "app.bsky.actor.getPreferences"
            val (status, answer) = when {
                !(tranquil && reading) && !covers(request.nsid, service) -> 403 to json("error" to "InsufficientScope")
                !tranquil && service != "$appView#bsky_appview" -> 501 to json("error" to "MethodNotImplemented")
                reading -> 200 to json("preferences" to emptyList<JsonObject>())
                else -> 200 to json().also { kept++ }
            }
            return HttpAnswer(status, okhttp3.Headers.headersOf(), answer.toString().encodeToByteArray())
        }
    }

    @Test
    fun preferencesAreReadAndKeptWhateverAppViewAServerHas() = runTest {
        val bluesky = "did:web:api.bsky.app"
        val blacksky = "did:web:api.blacksky.community"
        val now = OAuthScope.full()
        val before = now.split(" ").filter { "Preferences" !in it }.joinToString(" ")
        assertTrue(mayKeepPreferences(now))
        assertTrue(mayKeepPreferences("atproto transition:generic"))
        for (old in listOf(before, "atproto rpc?lxm=app.bsky.actor.putPreferences&aud=did:web:api.bsky.app%23bsky_appview", "", null)) {
            assertFalse(mayKeepPreferences(old), "$old")
        }

        val servers = listOf(
            PreferencesServer(bluesky, now), PreferencesServer(blacksky, now), PreferencesServer(bluesky, now, tranquil = true),
            // A sign-in from before, on the servers it always worked on.
            PreferencesServer(bluesky, before), PreferencesServer(bluesky, before, tranquil = true),
        )
        for (server in servers) {
            val client = XrpcClient(server)
            client.preferences()
            client.setAdultContent(true)
            assertEquals(1, server.kept)
        }

        // And on one it never did: refused, for the app to ask for another sign-in.
        val refusal = assertFailsWith<XrpcError> { XrpcClient(PreferencesServer(blacksky, before)).preferences() }
        assertEquals(403, refusal.status)
    }
}
