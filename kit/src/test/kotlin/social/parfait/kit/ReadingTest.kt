package social.parfait.kit

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject

class NotificationTest {
    private val page = """
        {
          "cursor": "next",
          "groups": [
            { "id": "g1", "count": 3, "indexedAt": "2026-11-27T10:00:00.000Z", "isRead": false,
              "kind": { "${'$'}type": "app.bsky.notification.getGroupedNotifications#likeGroup",
                        "post": "at://did:plc:me/app.bsky.feed.post/1",
                        "items": [{ "actor": "did:plc:a" }, { "actor": "did:plc:muted" }] } },
            { "id": "g2", "count": 1, "indexedAt": "2026-11-27T09:00:00.000Z", "isRead": true,
              "kind": { "${'$'}type": "app.bsky.notification.getGroupedNotifications#replyNotification",
                        "parent": "at://did:plc:b/app.bsky.feed.post/9",
                        "post": "at://did:plc:a/app.bsky.feed.post/2" } },
            { "id": "g3", "count": 1, "indexedAt": "2026-11-27T08:00:00.000Z", "isRead": false,
              "kind": { "${'$'}type": "app.bsky.notification.getGroupedNotifications#followGroup",
                        "items": [{ "actor": "did:plc:muted" }] } },
            { "id": "g4", "count": 1, "indexedAt": "2026-11-27T07:00:00.000Z", "isRead": false,
              "kind": { "${'$'}type": "app.bsky.notification.getGroupedNotifications#somethingNew" } },
            { "id": "g5", "count": 2, "indexedAt": "2026-11-27T06:00:00.000Z", "isRead": true,
              "kind": { "${'$'}type": "app.bsky.notification.getGroupedNotifications#multiPostLikeGroup",
                        "actor": "did:plc:a",
                        "items": [{ "post": "at://did:plc:me/app.bsky.feed.post/1" }] } }
          ],
          "relatedViews": [
            { "${'$'}type": "app.bsky.actor.defs#profileViewBasic", "did": "did:plc:a", "handle": "a.test" },
            { "${'$'}type": "app.bsky.actor.defs#profileViewBasic", "did": "did:plc:muted", "handle": "m.test",
              "viewer": { "muted": true } },
            { "${'$'}type": "app.bsky.feed.defs#postView",
              "uri": "at://did:plc:me/app.bsky.feed.post/1", "cid": "c1",
              "author": { "did": "did:plc:me", "handle": "me.test" },
              "record": { "${'$'}type": "app.bsky.feed.post", "text": "mine", "createdAt": "2026-11-27T05:00:00.000Z" },
              "indexedAt": "2026-11-27T05:00:00.000Z" },
            { "${'$'}type": "app.bsky.feed.defs#postView",
              "uri": "at://did:plc:a/app.bsky.feed.post/2", "cid": "c2",
              "author": { "did": "did:plc:a", "handle": "a.test" },
              "record": { "${'$'}type": "app.bsky.feed.post", "text": "a reply", "createdAt": "2026-11-27T09:00:00.000Z",
                          "reply": { "root": { "uri": "at://did:plc:me/app.bsky.feed.post/1", "cid": "c1" },
                                     "parent": { "uri": "at://did:plc:b/app.bsky.feed.post/9", "cid": "c9" } } },
              "indexedAt": "2026-11-27T09:00:00.000Z" },
            { "${'$'}type": "app.bsky.graph.defs#starterPackViewBasic", "uri": "at://x" }
          ]
        }
    """

    @Test
    fun aFreshPageIsLaidOverWhatsShown() {
        fun row(id: String, minutes: Long) = NotificationRow(id, NotificationRow.Reason.LIKE, emptyList(), 1, Instant.ofEpochSecond(minutes * 60), true)
        val before = listOf(row("e", 50), row("d", 40), row("c", 30), row("b", 20), row("a", 10))
        val (rows, keptFurther) = NotificationRow.lay(listOf(row("f", 60), row("e", 50), row("c", 30)), before)
        assertTrue(rows.map { it.id } == listOf("f", "e", "c", "b", "a") && keptFurther)
        assertFalse(NotificationRow.lay(listOf(row("f", 60)), emptyList()).second)
    }

    @Test
    fun groupsBecomeRowsAndWhatCantBeShownIsLeftOut() {
        val page = NotificationPage.read(ParfaitJson.parseToJsonElement(page) as JsonObject, "did:plc:me", ModerationOptions.defaults("did:plc:me"))
        // The follow from someone muted and the kind not known are left out.
        assertEquals(listOf("g1", "g2", "g5"), page.rows.map { it.id })
        assertEquals("next", page.cursor)
        val likes = page.rows[0]
        assertTrue(likes.reason == NotificationRow.Reason.LIKE && likes.post?.record?.text == "mine")
        // Whoever's muted isn't named, though still counted, as Bluesky counts them.
        assertTrue(likes.authors.map { it.did } == listOf("did:plc:a") && likes.others == 2)
        // Under your post, but answering someone else.
        val reply = page.rows[1]
        assertTrue(reply.reason == NotificationRow.Reason.THREAD_REPLY && reply.reason.isConversation)
        assertEquals("a reply", reply.post?.record?.text)
        assertEquals(listOf("did:plc:b"), page.unanswered)
        val many = page.rows[2]
        assertTrue(many.reason == NotificationRow.Reason.MANY_LIKE && many.count == 2 && many.others == 0)
        // New and shown: the three likes. Seen up to the newest listed.
        assertEquals(3, page.unread)
        assertEquals(ATProtoDate.parse("2026-11-27T10:00:00.000Z"), page.newest)
    }

    @Test
    fun whoAThreadReplyAnswersIsAskedForAfter() = runTest {
        val server = Recorder { request ->
            when (request.nsid) {
                "app.bsky.notification.getGroupedNotifications" -> 200 to page
                "app.bsky.actor.getProfiles" -> 200 to """{ "profiles": [ { "did": "did:plc:b", "handle": "b.test", "displayName": "Bee" } ] }"""
                else -> 404 to "{}"
            }
        }
        val page = XrpcClient(server).notifications(viewer = "did:plc:me", moderation = ModerationOptions.defaults("did:plc:me"))
        assertEquals("Bee", page.rows[1].answers?.name)
        assertEquals(listOf("did:plc:b"), server.sent[1].query.filter { it.first == "actors" }.map { it.second })
    }

    /** Several new posts in one group, by who wrote each ("a1" is a's first), those in `came` sent with it. */
    private fun alerts(named: List<String>, came: List<String>, kind: String = "subscribedPostGroup") = """
        { "groups": [ { "id": "g", "count": ${named.size}, "indexedAt": "2026-12-28T10:00:00.000Z", "isRead": false,
            "kind": { "${'$'}type": "app.bsky.notification.getGroupedNotifications#$kind", "actor": "did:plc:a",
                      "items": [${named.joinToString { """{ "actor": "did:plc:${it[0]}", "post": "${at(it)}" }""" }}] } } ],
          "relatedViews": [${(came.map(::view) + """{ "${'$'}type": "app.bsky.actor.defs#profileViewBasic", "did": "did:plc:a", "handle": "a.test" }""").joinToString()}] }
    """

    private fun at(name: String) = "at://did:plc:${name[0]}/app.bsky.feed.post/$name"

    private fun view(name: String) = """
        { "${'$'}type": "app.bsky.feed.defs#postView", "uri": "${at(name)}", "cid": "c",
          "author": { "did": "did:plc:${name[0]}", "handle": "${name[0]}.test", "viewer": { "muted": ${name[0] == 'm'} } },
          "record": { "${'$'}type": "app.bsky.feed.post", "text": "$name", "createdAt": "2026-12-28T10:00:00.000Z" },
          "indexedAt": "2026-12-28T10:00:00.000Z" }
    """

    private fun readAlerts(named: List<String>, came: List<String> = named) =
        NotificationPage.read(ParfaitJson.parseToJsonElement(alerts(named, came)) as JsonObject, "did:plc:me", ModerationOptions.defaults("did:plc:me"))

    @Test
    fun severalNewPostsAreAllThere() {
        // From several people, one of them muted, and one post deleted since.
        val page = readAlerts(listOf("a1", "m1", "b1", "a2", "c1"), came = listOf("a1", "m1", "b1", "a2"))
        val row = page.rows.single()
        assertEquals(NotificationRow.Reason.MANY_POSTS, row.reason)
        assertEquals(listOf("a1", "b1", "a2"), row.posts.map { it.record.text })
        // Each person once, newest first; the count's of posts, the others' of people.
        assertEquals(listOf("did:plc:a", "did:plc:b"), row.authors.map { it.did })
        assertTrue(row.count == 3 && row.others == 1 && page.unread == 3)
        assertEquals("a1", row.post?.record?.text)
        // One person's.
        assertTrue(readAlerts(listOf("a1", "a2")).rows.single().run { others == 0 && count == 2 })
        // One left to read: shown whole, as one alone is.
        val left = readAlerts(listOf("m1", "a1"))
        assertTrue(left.rows.single().run { reason == NotificationRow.Reason.SUBSCRIBED_POST && reason.isConversation && count == 1 && posts.isEmpty() })
        assertEquals(1, left.unread)
        assertTrue(readAlerts(listOf("m1", "m2")).rows.isEmpty())
    }

    @Test
    fun postsAGroupNamesThatDidntComeAreAskedFor() = runTest {
        for (kind in listOf("subscribedPostGroup", "multiPostLikeGroup")) {
            val server = Recorder { request ->
                if (request.nsid == "app.bsky.feed.getPosts") 200 to """{ "posts": [${view("a3")}] }"""
                else 200 to alerts(listOf("a1", "a2", "a3"), came = listOf("a1"), kind)
            }
            val page = XrpcClient(server).notifications(viewer = "did:plc:me", moderation = ModerationOptions.defaults("did:plc:me"))
            // Together, and in their order, without the one that's gone.
            assertEquals(listOf(at("a2"), at("a3")), server.sent[1].query.map { it.second })
            assertEquals(listOf("a1", "a3"), page.rows.single().posts.map { it.record.text })
        }
        // All of them there, nothing more's asked.
        val whole = Recorder { 200 to alerts(listOf("a1", "a2"), came = listOf("a1", "a2")) }
        XrpcClient(whole).notifications(viewer = "did:plc:me", moderation = ModerationOptions.defaults("did:plc:me"))
        assertEquals(1, whole.sent.size)
        // Nor does it matter when they can't be had: what came is shown.
        val failing = Recorder { if (it.nsid == "app.bsky.feed.getPosts") 500 to "{}" else 200 to alerts(listOf("a1", "a2"), came = listOf("a1")) }
        val page = XrpcClient(failing).notifications(viewer = "did:plc:me", moderation = ModerationOptions.defaults("did:plc:me"))
        assertEquals(1, page.rows.single().count)
    }
}

class SearchTest {
    @Test
    fun filtersAreReadOutOfAQuery() {
        val read = SearchQuery.parse(
            "cats \"big dogs\" from:me -from:@spam.test has:media -is:reply since:2026-11-01 #art -#ai lang:fr -word", me = "did:plc:me",
        )
        assertEquals("cats \"big dogs\" -word", read.query)
        assertTrue(read.authors == listOf("did:plc:me") && read.excludeAuthors == listOf("spam.test"))
        assertTrue(read.hasMedia && !read.hasVideo && read.excludeReplies && !read.repliesOnly)
        assertTrue(read.since == "2026-11-01" && read.until == null)
        assertTrue(read.hashtags == listOf("art") && read.excludeHashtags == listOf("ai") && read.languages == listOf("fr"))
    }

    @Test
    fun whatIsntAFilterIsSearchedForAsWritten() {
        val read = SearchQuery.parse("from: -has:media has:cheese is:pinned http://a.test from:following")
        assertEquals("from: -has:media has:cheese is:pinned http://a.test", read.query)
        // Signed out, there's nobody you follow.
        assertTrue(!read.following && read.authors.isEmpty())
        assertTrue(SearchQuery.parse("from:following", me = "did:plc:me").following)
        assertEquals("cats tea", SearchQuery.parse("from:alice.test cats has:video #tea since:2026-01-01").plainWords)
        assertNull(SearchQuery.parse("  ").query)
    }

    @Test
    fun aSearchIsAskedWithItsOptionsAndFallsBackToTheOlderOne() = runTest {
        val old = Recorder { request ->
            if (request.nsid.endsWith("V2")) 501 to """{"error":"MethodNotImplemented"}""" else 200 to """{"posts":[],"cursor":"c"}"""
        }
        val page = XrpcClient(old).searchPosts("cats from:a.test has:video", SearchSort.LATEST)
        assertTrue(page.cursor == "c" && page.feed.isEmpty())
        val asked = old.sent[0].query.toMap()
        assertTrue(asked["query"] == "cats" && asked["authors"] == "a.test" && asked["hasVideo"] == "true")
        assertTrue(asked["sort"] == "recent" && asked["allTime"] == "true")
        assertEquals("app.bsky.feed.searchPosts", old.sent[1].nsid)
        assertEquals("cats from:a.test has:video", old.sent[1].query.toMap()["q"])
    }

    @Test
    fun theWordBeingTypedIsSuggestedFor() {
        assertTrue(SearchAssist.word("cats fr") == "fr" && SearchAssist.word("cats ") == "")
        assertEquals(listOf("from:"), SearchAssist.filters("fr").map { it.insert })
        assertEquals(listOf("has:media", "has:video"), SearchAssist.filters("has").map { it.insert })
        assertTrue(SearchAssist.filters("has:media").isEmpty() && SearchAssist.filters("").isEmpty())
        assertEquals("cats from:", SearchAssist.replacingWord("cats fr", "from:"))
        assertEquals("cats from:juliet.paris ", SearchAssist.replacingWord("cats from:ju", "from:juliet.paris"))
        assertEquals("-from:" to "ju", SearchAssist.person("-from:@ju"))
        assertTrue(SearchAssist.person("has:ju") == null && SearchAssist.date("since:") == "since:")
    }

    @Test
    fun filtersAreSwitchedAndAdded() {
        fun toggle(token: String) = SearchAssist.toggles.first { it.token == token }
        assertEquals("cats has:media ", SearchAssist.toggling(toggle("has:media"), "cats"))
        assertEquals("cats ", SearchAssist.toggling(toggle("has:media"), "cats has:media "))
        assertEquals("", SearchAssist.toggling(toggle("has:media"), "has:media"))
        assertEquals("cats -is:reply ", SearchAssist.toggling(toggle("-is:reply"), "is:reply cats"))
        assertTrue(SearchAssist.has(toggle("from:me"), "cats from:me") && !SearchAssist.has(toggle("from:me"), "from:metal"))
        assertEquals("\"big cats\" has:video ", SearchAssist.toggling(toggle("has:video"), "\"big cats\""))
        assertTrue(SearchAssist.adding("from:", "cats ") == "cats from:" && SearchAssist.adding("lang:", "") == "lang:")
        // Each one from the button is one that's suggested as it's typed, waiting for its value.
        assertTrue(SearchAssist.fills.all { fill -> fill.insert.endsWith(":") && SearchAssist.filters.any { it.insert == fill.insert } })
    }

    @Test
    fun aSearchPageMovesOnInPlace() {
        val list = TabList()
        val page = Page(Route.Search(""), "Search")
        list.open(page, "did:plc:me")
        list.move(page.id, Route.Search("cats"), "cats")
        assertTrue(list.activeTab?.root?.route == Route.Search("cats") && list.activeTab?.root?.title == "cats")
    }

    @Test
    fun tabsOfEachAccountAreSteppedThroughAndShownSideBySide() {
        val list = TabList()
        list.setPinned(listOf(PinnedFeed.FOLLOWING), "did:plc:a")
        list.setPinned(listOf(PinnedFeed.FOLLOWING, PinnedFeed.DISCOVER), "did:plc:b")
        val order = listOf("did:plc:a", "did:plc:b").flatMap(list::ordered)
        assertEquals(listOf("did:plc:a", "did:plc:b", "did:plc:b"), order.map { it.account })
        assertNull(list.neighbour(order[0].id, 1))
        assertNull(list.neighbour(order[1].id, -1))
        assertEquals(order[2].id, list.neighbour(order[1].id, 1)?.id)
        list.activate(order[0].id)
        list.openBeside(order[1].id)
        assertEquals("did:plc:b", list.tab(list.beside)?.account)
        val drafts = DraftList()
        drafts.start("1", "did:plc:a")
        drafts.start("2", "did:plc:b")
        assertTrue(drafts.only("did:plc:a")["1"] != null && drafts.only("did:plc:a")["2"] == null)
        list.removeAccount("did:plc:a")
        assertTrue(list.tabs.all { it.account == "did:plc:b" } && list.activeTab != null)
    }
}

class FeedInteractionTest {
    @Test
    fun aFeedsWordsAboutEachPostAreKeptToGiveBack() {
        val page = FeedPage.read(
            ParfaitJson.parseToJsonElement(
                """
                { "reqId": "r1", "feed": [
                  { "feedContext": "ctx-a", "post": { "uri": "at://did:plc:a/app.bsky.feed.post/1", "cid": "c1",
                    "author": { "did": "did:plc:a", "handle": "a.example" }, "indexedAt": "2026-11-27T12:00:00Z",
                    "record": { "text": "one" } } },
                  { "post": { "uri": "at://did:plc:a/app.bsky.feed.post/2", "cid": "c2",
                    "author": { "did": "did:plc:a", "handle": "a.example" }, "indexedAt": "2026-11-27T12:00:00Z",
                    "record": { "text": "two" } } } ] }
                """
            ) as JsonObject
        )
        assertEquals(listOf("ctx-a", null), page.feed.map { it.feedContext })
        assertEquals(listOf("r1", "r1"), page.feed.map { it.reqId })
    }

    @Test
    fun anInteractionIsNamedAsBlueskyNamesItAndLeavesOutWhatIsntKnown() {
        val told = FeedInteraction("at://p", FeedEvent.LESS, null, "r1").json
        assertEquals("app.bsky.feed.defs#requestLess", told.str("event"))
        assertEquals("r1", told.str("reqId"))
        assertNull(told["feedContext"])
    }

    @Test
    fun onlyASignInAllowedToTellFeedsDoes() {
        assertTrue(mayTellFeeds("atproto rpc:app.bsky.feed.sendInteractions?aud=*"))
        assertTrue(mayTellFeeds("atproto transition:generic"))
        assertFalse(mayTellFeeds("atproto include:app.bsky.authFullApp?aud=did:web:api.bsky.app%23bsky_appview"))
        // As the app signs in: it asks for this by name.
        assertTrue(mayTellFeeds(OAuthScope.full()))
    }

    @Test
    fun likesAreReadFromTheAccountsOwnServerAndRepliesAreWhatTheyWrote() = runTest {
        // A section of replies leaves out their reposts.
        val server = Recorder {
            200 to """{ "feed": [
              { "post": { "uri": "at://did:plc:a/app.bsky.feed.post/1", "cid": "c", "author": { "did": "did:plc:a", "handle": "a.test" }, "indexedAt": "2026-11-27T12:00:00Z", "record": { "text": "mine" } } },
              { "post": { "uri": "at://did:plc:b/app.bsky.feed.post/2", "cid": "c", "author": { "did": "did:plc:b", "handle": "b.test" }, "indexedAt": "2026-11-27T12:00:00Z", "record": { "text": "theirs" } },
                "reason": { "${'$'}type": "app.bsky.feed.defs#reasonRepost", "by": { "did": "did:plc:a", "handle": "a.test" }, "indexedAt": "2026-11-27T12:00:00Z" } } ] }"""
        }
        val replies = XrpcClient(server).authorFeed("did:plc:a", AuthorSection.REPLIES)
        assertEquals(listOf("mine"), replies.feed.map { it.post.record.text })
        assertEquals("posts_with_replies", server.sent[0].query.toMap()["filter"])
        assertEquals("false", server.sent[0].query.toMap()["includePins"])
        val posts = XrpcClient(server).authorFeed("did:plc:a", AuthorSection.POSTS)
        assertEquals(2, posts.feed.size)
        assertEquals("true", server.sent[1].query.toMap()["includePins"])
    }
}

class MediaTest {
    private fun withEmbed(embed: String): PostView = post(
        """{ "uri": "at://did:plc:a/app.bsky.feed.post/1", "cid": "c", "author": { "did": "did:plc:a", "handle": "a.test" },
            "indexedAt": "2026-11-27T12:00:00Z", "record": { "text": "x" }, "embed": $embed }"""
    )

    @Test
    fun aPostsFirstMediaIsItsTile() {
        val page = FeedTest.page()
        // A quote with a picture beside it: the picture, at its own shape.
        val tile = assertNotNull(MediaTile.of(page.feed[0].post))
        assertTrue(tile.kind == MediaTile.Kind.IMAGE && tile.alt == "a cat")
        assertEquals(0.75, tile.height)
        assertNull(MediaTile.of(page.feed[1].post))
        // A GIF as Bluesky's picker shares one: its shape from its address.
        val gif = withEmbed(
            """{ "${'$'}type": "app.bsky.embed.external#view", "external": { "uri": "https://static.klipy.com/a/b/cat.gif?hh=100&ww=200&mp4=cat-small",
                 "title": "A cat", "description": "Alt: a cat waving", "thumb": "https://cdn.example/still.jpg" } }"""
        )
        val gifTile = assertNotNull(MediaTile.of(gif))
        assertTrue(gifTile.kind == MediaTile.Kind.GIF && gifTile.ratio == 2.0 && gifTile.alt == "a cat waving")
        val shown = assertNotNull((gif.embed as Embed.Link).external.gif)
        assertEquals("https://static.klipy.com/a/b/cat-small.mp4", shown.video)
        assertEquals("a cat waving", shown.alt)
        assertEquals(2.0, shown.ratio)
    }

    @Test
    fun aTileOpensAllItsPostsPicturesOrItsVideoButNotAGif() {
        fun shows(embed: String) = assertNotNull(MediaTile.of(withEmbed(embed))).shows
        val pictures = shows(
            """{ "${'$'}type": "app.bsky.embed.images#view", "images": [
                 { "thumb": "https://cdn.example/1t", "fullsize": "https://cdn.example/1", "alt": "one" },
                 { "thumb": "https://cdn.example/2t", "fullsize": "https://cdn.example/2", "alt": "two" } ] }"""
        )
        assertEquals(listOf("one", "two"), pictures.map { (it as MediaTile.Shows.Picture).image.alt })
        assertEquals(listOf(0 to 2, 1 to 2), pictures.map { it.index to it.count })
        fun video(more: String = "") = shows(
            """{ "${'$'}type": "app.bsky.embed.video#view", "cid": "v", "playlist": "https://video.example/p.m3u8", "thumbnail": "https://video.example/t.jpg"$more }"""
        )
        assertEquals(0 to 1, video().single().let { it.index to it.count })
        assertTrue(video().single() is MediaTile.Shows.Video)
        // A GIF's its post to open.
        assertTrue(video(""", "presentation": "gif"""").isEmpty())
    }
}
