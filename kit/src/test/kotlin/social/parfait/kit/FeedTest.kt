package social.parfait.kit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject

class FeedTest {
    companion object {
        const val PAGE = """
        {
          "cursor": "next",
          "feed": [
            {
              "post": {
                "uri": "at://did:plc:a/app.bsky.feed.post/1", "cid": "c1",
                "author": { "did": "did:plc:a", "handle": "a.example", "displayName": " " },
                "record": {
                  "${'$'}type": "app.bsky.feed.post", "text": "hi #tag", "createdAt": "2026-11-27T12:00:00.000Z",
                  "facets": [
                    { "index": { "byteStart": 3, "byteEnd": 7 },
                      "features": [{ "${'$'}type": "app.bsky.richtext.facet#tag", "tag": "tag" }] },
                    { "index": "nonsense" }
                  ]
                },
                "embed": {
                  "${'$'}type": "app.bsky.embed.recordWithMedia#view",
                  "media": {
                    "${'$'}type": "app.bsky.embed.images#view",
                    "images": [{ "thumb": "https://cdn.example/t.jpg", "fullsize": "https://cdn.example/f.jpg",
                                 "alt": "a cat", "aspectRatio": { "width": 4, "height": 3 } }]
                  },
                  "record": { "record": {
                    "${'$'}type": "app.bsky.embed.record#viewRecord",
                    "uri": "at://did:plc:b/app.bsky.feed.post/9", "cid": "c9",
                    "author": { "did": "did:plc:b", "handle": "b.example" },
                    "value": { "text": "quoted", "createdAt": "not a date" },
                    "indexedAt": "2026-11-26T10:00:00Z"
                  } }
                },
                "likeCount": 3, "indexedAt": "2026-11-27T12:00:01.123456Z",
                "viewer": { "like": "at://did:plc:me/app.bsky.feed.like/1" }
              },
              "reason": {
                "${'$'}type": "app.bsky.feed.defs#reasonRepost",
                "by": { "did": "did:plc:r", "handle": "r.example", "displayName": "R" },
                "indexedAt": "2026-11-27T12:30:00Z"
              }
            },
            { "post": { "uri": "missing everything else" } },
            {
              "post": {
                "uri": "at://did:plc:c/app.bsky.feed.post/2", "cid": "c2",
                "author": { "did": "did:plc:c", "handle": "c.example" },
                "record": { "text": "newer than this app" },
                "embed": { "${'$'}type": "app.bsky.embed.somethingNew#view" },
                "labels": [{ "src": "did:plc:c", "uri": "at://did:plc:c/app.bsky.feed.post/2", "val": "nudity" }],
                "indexedAt": "2026-11-27T11:00:00Z"
              },
              "reply": { "parent": { "${'$'}type": "app.bsky.feed.defs#notFoundPost", "uri": "at://x", "notFound": true } }
            }
          ]
        }
        """

        fun page(json: String = PAGE) = FeedPage.read(ParfaitJson.parseToJsonElement(json) as JsonObject)
    }

    @Test
    fun aPageIsReadPostByPost() {
        val page = page()
        assertEquals("next", page.cursor)
        // The one that can't be read is left out; the others are there.
        assertEquals(2, page.feed.size)

        val first = page.feed[0]
        assertEquals("a.example", first.post.author.name)
        assertEquals("@a.example", first.post.author.called)
        assertEquals(1, first.post.record.facets?.size)
        assertTrue(first.post.likeCount == 3 && first.post.replyCount == 0)
        assertNotNull(first.post.viewer?.like)
        assertEquals("1", first.post.rkey)
        val reason = assertIs<FeedViewPost.Reason.Repost>(first.reason)
        assertEquals("R", reason.by.name)
        assertEquals("R", reason.by.called)
        assertNotEquals(first.post.uri, first.id)

        val embed = assertIs<Embed.RecordWithMedia>(first.post.embed)
        val quoted = assertIs<Embed.Quote.Post>(embed.record).post
        assertTrue(quoted.record.text == "quoted" && quoted.record.createdAt == null)
        assertEquals(4.0 / 3.0, assertIs<Embed.Images>(embed.withMedia).images.first().aspectRatio?.ratio)

        val second = page.feed[1]
        assertEquals(Embed.Unknown("app.bsky.embed.somethingNew#view"), second.post.embed)
        assertNull(second.replyingTo)
        assertEquals(listOf("nudity"), second.post.labels.map { it.`val` })
    }

    @Test
    fun aGalleryIsReadAsItsPictures() {
        val json = """
            { "${'$'}type": "app.bsky.embed.gallery#view", "items": [
              { "${'$'}type": "app.bsky.embed.gallery#viewImage", "thumbnail": "https://cdn.example/t1",
                "fullsize": "https://cdn.example/f1", "alt": "one", "aspectRatio": { "width": 1, "height": 1 } },
              { "${'$'}type": "app.bsky.embed.gallery#viewImage", "thumbnail": "https://cdn.example/t2",
                "fullsize": "https://cdn.example/f2", "alt": "" },
              { "${'$'}type": "app.bsky.embed.gallery#somethingElse" }
            ] }
        """
        val images = assertIs<Embed.Images>(Embed.read(ParfaitJson.parseToJsonElement(json) as JsonObject)).images
        assertEquals(listOf("one", ""), images.map { it.alt })
        assertEquals("https://cdn.example/t1", images[0].thumb)
    }

    @Test
    fun aListOfPicturesWithNoneInItIsNothing() {
        fun read(embed: String) = post(
            """{ "uri": "at://did:plc:a/app.bsky.feed.post/1", "cid": "c", "author": { "did": "did:plc:a", "handle": "a.test" },
                "indexedAt": "2026-11-27T12:00:00Z", "record": { "text": "x" }, "embed": $embed }"""
        ).embed
        fun quoted(embeds: String) = """{ "record": { "${'$'}type": "app.bsky.embed.record#viewRecord", "uri": "at://did:plc:b/app.bsky.feed.post/2",
            "author": { "did": "did:plc:b", "handle": "b.test" }, "value": { "text": "quoted" }, "embeds": [ $embeds ] } }"""
        val picture = """{ "${'$'}type": "app.bsky.embed.images#view", "images": [ { "thumb": "https://cdn.example/t", "fullsize": "https://cdn.example/f", "alt": "" } ] }"""
        for (none in listOf(
            """{ "${'$'}type": "app.bsky.embed.images#view", "images": [] }""",
            """{ "${'$'}type": "app.bsky.embed.gallery#view", "items": [ { "${'$'}type": "app.bsky.embed.gallery#somethingElse" } ] }""",
        )) {
            assertNull(read(none))
            // Beside a quote, the quote alone; and in one, its other pictures still.
            val beside = assertIs<Embed.Record>(read("""{ "${'$'}type": "app.bsky.embed.recordWithMedia#view", "media": $none, "record": ${quoted("$none, $picture")} }"""))
            assertIs<Embed.Images>(assertIs<Embed.Quote.Post>(beside.record).post.embeds.single())
        }
        assertIs<Embed.Images>(read(picture))
        assertIs<Embed.RecordWithMedia>(read("""{ "${'$'}type": "app.bsky.embed.recordWithMedia#view", "media": $picture, "record": ${quoted("")} }"""))
    }

    @Test
    fun aPostIsCountedAlikeWhereverItShows() {
        val json = """
        {
          "feed": [
            {
              "post": {
                "uri": "at://did:plc:a/app.bsky.feed.post/1", "cid": "c1",
                "author": { "did": "did:plc:a", "handle": "a.example" },
                "record": { "text": "the post", "createdAt": "2026-12-06T12:00:00Z" },
                "likeCount": 0, "repostCount": 1, "indexedAt": "2026-12-06T12:00:00Z"
              },
              "reason": {
                "${'$'}type": "app.bsky.feed.defs#reasonRepost",
                "by": { "did": "did:plc:r", "handle": "r.example" },
                "indexedAt": "2026-12-06T12:30:00Z"
              }
            },
            {
              "post": {
                "uri": "at://did:plc:b/app.bsky.feed.post/2", "cid": "c2",
                "author": { "did": "did:plc:b", "handle": "b.example" },
                "record": { "text": "a reply", "createdAt": "2026-12-06T12:10:00Z" },
                "indexedAt": "2026-12-06T12:10:00Z"
              },
              "reply": {
                "root": { "${'$'}type": "app.bsky.feed.defs#postView",
                  "uri": "at://did:plc:a/app.bsky.feed.post/1", "cid": "c1",
                  "author": { "did": "did:plc:a", "handle": "a.example" },
                  "record": { "text": "the post", "createdAt": "2026-12-06T12:00:00Z" },
                  "likeCount": 2, "indexedAt": "2026-12-06T12:00:00Z",
                  "viewer": { "like": "at://did:plc:me/app.bsky.feed.like/1" } },
                "parent": { "${'$'}type": "app.bsky.feed.defs#postView",
                  "uri": "at://did:plc:a/app.bsky.feed.post/1", "cid": "c1",
                  "author": { "did": "did:plc:a", "handle": "a.example" },
                  "record": { "text": "the post", "createdAt": "2026-12-06T12:00:00Z" },
                  "likeCount": 2, "indexedAt": "2026-12-06T12:00:00Z",
                  "viewer": { "like": "at://did:plc:me/app.bsky.feed.like/1" } }
              }
            }
          ]
        }
        """
        val page = page(json)
        val feed = FeedViewPost.countedAlike(page.feed)
        val reposted = feed[0].post
        val above = assertNotNull(feed[1].reply?.parent?.post)
        // The most either copy has of each, and the account's like as the later copy has it.
        assertTrue(reposted.likeCount == 2 && above.likeCount == 2)
        assertTrue(reposted.repostCount == 1 && above.repostCount == 1)
        assertNotNull(reposted.viewer?.like)
        // The reply itself, shown once, is left as it came.
        assertEquals(page.feed[1].post, feed[1].post)
    }

    @Test
    fun postsSayTheAppTheyWerePostedFrom() {
        fun record(via: String) = PostRecord.read(ParfaitJson.parseToJsonElement("""{"text":"hi","via":$via}""") as JsonObject)
        assertEquals("parfait web", record("\" parfait web \"").via)
        assertNull(record("\"  \"").via)
        assertNull(record("3").via)
    }

    @Test
    fun reportsGoToBlueskyFirstThenThoseThatTakeThem() {
        val takesAll = Reporting.Service("did:plc:all", "Takes all", subjectTypes = null, subjectCollections = null, reasonTypes = null)
        val accountsOnly = Reporting.Service("did:plc:acc", "Accounts", subjectTypes = listOf("account"), subjectCollections = null, reasonTypes = null)
        val olderSpam = Reporting.Service(
            "did:plc:old", "Older", subjectTypes = listOf("record", "account"), subjectCollections = listOf("app.bsky.feed.post"),
            reasonTypes = listOf("com.atproto.moderation.defs#reasonSpam"),
        )
        val otherCollection = Reporting.Service("did:plc:col", "Lists only", subjectTypes = null, subjectCollections = listOf("app.bsky.graph.list"), reasonTypes = null)
        val post = Reporting.Subject.Post("at://x/app.bsky.feed.post/1", "c")
        val spam = "tools.ozone.report.defs#reasonMisleadingSpam"
        val services = listOf(takesAll, accountsOnly, olderSpam, otherCollection, Reporting.Service(Bluesky.LABELER, "B", subjectTypes = null, subjectCollections = null, reasonTypes = null))
        val found = Reporting.targets(services, post, spam)
        assertEquals(listOf(Bluesky.LABELER, "did:plc:all", "did:plc:old"), found.map { it.did })
        assertEquals("com.atproto.moderation.defs#reasonSpam", found.first { it.did == "did:plc:old" }.reasonType)
        assertEquals("com.atproto.moderation.defs#reasonSpam", found.first { it.did == "did:plc:all" }.reasonType)
        assertEquals(spam, found.first().reasonType)

        val account = Reporting.Subject.Account("did:plc:x")
        val troll = Reporting.targets(listOf(olderSpam, accountsOnly), account, "tools.ozone.report.defs#reasonHarassmentTroll")
        assertEquals(listOf(Bluesky.LABELER, "did:plc:acc"), troll.map { it.did })
    }
}
