package social.parfait.kit

import kotlin.math.abs
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject

class MediaWritingTest {
    private fun picture(n: Int) = PostImage(BlobRef("cid$n", "image/jpeg", 10), " a cat ", 4, 3)

    @Test
    fun upToFourArePicturesAndMoreAreAGallery() {
        val four = NewEmbed.of((1..4).map(::picture), quote = null)!!.json
        assertEquals("app.bsky.embed.images", four.str("\$type"))
        val first = four.arr("images")!!.objects.first()
        assertEquals("a cat", first.str("alt"))
        assertEquals(json("width" to 4, "height" to 3), first.obj("aspectRatio"))
        val blob = first.needObject("image")
        assertTrue(blob.str("\$type") == "blob" && blob.obj("ref") == json("\$link" to "cid1"))
        val five = NewEmbed.of((1..5).map(::picture), quote = null)!!.json
        assertEquals("app.bsky.embed.gallery", five.str("\$type"))
        val items = five.arr("items")!!.objects
        assertTrue(items.size == 5 && items[0].str("\$type") == "app.bsky.embed.gallery#image")
    }

    @Test
    fun picturesOverAQuoteCarryBoth() {
        val quote = RecordRef("at://did:plc:a/app.bsky.feed.post/1", "c")
        val both = NewEmbed.of(listOf(picture(1)), quote = quote)!!.json
        assertEquals("app.bsky.embed.recordWithMedia", both.str("\$type"))
        assertEquals("app.bsky.embed.images", both.needObject("media").str("\$type"))
        val record = both.needObject("record")
        assertEquals("app.bsky.embed.record", record.str("\$type"))
        assertEquals(quote.uri, record.needObject("record").str("uri"))
        assertNull(NewEmbed.of(emptyList(), quote = null))
    }

    @Test
    fun theBestQualityThatFitsIsFound() {
        // Size doubling every ten points of quality: 100 weighs 1024 times what 0 does.
        fun weigh(quality: Int) = ByteArray((1000 * 2.0.pow(quality / 10.0)).toInt())
        val tried = mutableListOf<Int>()
        val roomy = ImageFitting.best(10_000_000) { tried += it; weigh(it) }
        assertTrue(tried == listOf(90, 100) && roomy.first == 100)
        val tight = ImageFitting.best(100_000, ::weigh)
        assertTrue(tight.second.size in 60_000..100_000)
        assertEquals(25, ImageFitting.best(10, ::weigh).first)
        assertTrue(ImageFitting.nextSide(4000, 4_000_000) < 3200)
        assertEquals(ImageLimits.MIN_SIDE, ImageFitting.nextSide(400, 40_000_000))
    }

    @Test
    fun aDraftHoldsTenPicturesAtMostAndACropKeepsItsOriginal() {
        val list = DraftList()
        list.start("d", "did:plc:me")
        assertEquals(false, list["d"]?.worthKeeping)
        for (n in 0 until 12) list.attach(Draft.Attached("$n", width = 1, height = 1, mime = "image/jpeg"), "d")
        assertTrue(list["d"]?.images?.size == ImageLimits.MAX_COUNT && list["d"]?.canSend == true)
        list.describe("3", "d", "a cat")
        list.detach("0", "d")
        assertTrue(list["d"]?.images?.first()?.id == "1" && list["d"]?.images?.get(2)?.alt == "a cat")

        val cropped = DraftList()
        cropped.start("d", "did:plc:me")
        cropped.attach(Draft.Attached("p", width = 1000, height = 500, mime = "image/jpeg"), "d")
        assertEquals(listOf("p"), cropped.files)
        cropped.recrop("p", "d", 500, 500, "image/jpeg", Draft.Crop(0.5, 0.0, 0.5, 1.0))
        assertEquals(setOf("p", "p.original"), cropped.files.toSet())
        assertEquals(500, cropped["d"]?.images?.first()?.width)
        // The right half's middle square, in pixels.
        assertEquals(PixelRect(500, 0, 500, 500), ProfilePicture.pixels(Draft.Crop(0.5, 0.0, 0.5, 1.0), 1000, 500))
    }

    @Test
    fun aJobIsReadHoweverItComes() {
        assertEquals("j1", VideoJob.read("""{ "jobId": "j1", "did": "did:plc:a", "state": "JOB_STATE_CREATED" }""")?.jobId)
        val done = assertNotNull(
            VideoJob.read(
                """{ "jobStatus": { "jobId": "j1", "did": "did:plc:a", "state": "JOB_STATE_COMPLETED", "progress": 100,
                  "blob": { "${'$'}type": "blob", "ref": { "${'$'}link": "bafyvideo" }, "mimeType": "video/mp4", "size": 1234 } } }"""
            )
        )
        assertEquals(BlobRef("bafyvideo", "video/mp4", 1234), done.blob)
        assertFalse(done.failed)
        // Sent before: a refusal that still names the job Bluesky already has.
        assertEquals("j1", VideoJob.read("""{ "error": "already_exists", "message": "Video already processed", "jobId": "j1", "state": "JOB_STATE_COMPLETED" }""")?.jobId)
        assertEquals(true, VideoJob.read("""{ "jobStatus": { "jobId": "j2", "did": "did:plc:a", "state": "JOB_STATE_FAILED", "message": "Video too long" } }""")?.failed)
        assertNull(VideoJob.read("""{ "error": "Unauthorized", "message": "no" }"""))
        assertEquals("x.mov", VideoService.fileName("video/quicktime", "x"))
        assertEquals("x.mp4", VideoService.fileName("video/mp4", "x"))
        assertEquals(1.0, VideoProgress(VideoProgress.Stage.UPLOADING, 1.5).fraction)
    }

    @Test
    fun aVideoGoesOutInPlaceOfPicturesWithItsCaptions() {
        val blob = BlobRef("bafyvideo", "video/mp4", 9)
        val video = PostVideo(blob, " a cat ", 1080, 1920)
        val embed = NewEmbed.of(emptyList(), video = video, quote = null)!!.json
        assertEquals("app.bsky.embed.video", embed.str("\$type"))
        assertEquals("a cat", embed.str("alt"))
        assertEquals(json("width" to 1080, "height" to 1920), embed.obj("aspectRatio"))
        assertEquals("bafyvideo", embed.needObject("video").needObject("ref").str("\$link"))
        assertNull(embed["captions"])
        val quoting = NewEmbed.of(emptyList(), video = video, quote = RecordRef("at://x", "c"))!!.json
        assertEquals("app.bsky.embed.recordWithMedia", quoting.str("\$type"))
        assertEquals("app.bsky.embed.video", quoting.needObject("media").str("\$type"))
        val file = BlobRef("bafkfile", "text/vtt", 2)
        val captioned = NewEmbed.of(emptyList(), video = video.copy(captions = listOf(PostVideo.Caption("fr", file))), quote = null)!!.json
        val captions = captioned.arr("captions")!!.objects
        assertTrue(captions.size == 1 && captions[0].str("lang") == "fr" && captions[0].needObject("file").str("mimeType") == "text/vtt")
    }

    @Test
    fun aCaptionsFilesLanguageIsReadFromItsNameAsOnTheWeb() {
        assertEquals("fr", VideoCaptions.language("film.fr.vtt", emptySet(), listOf("en")))
        assertEquals("pt", VideoCaptions.language("Subs_PT.vtt", emptySet(), listOf("en")))
        assertEquals("de", VideoCaptions.language("film.fr.vtt", setOf("fr"), listOf("fr", "de")))
        assertEquals("ja", VideoCaptions.language("captions.vtt", emptySet(), listOf("ja")))
        assertEquals("en", VideoCaptions.language("captions.vtt", setOf("en"), emptyList()))
        assertEquals("French", PostLanguages.name("fr", java.util.Locale.ENGLISH))
        assertEquals("tok", PostLanguages.all.first { it.second == "Toki Pona" }.first)
    }

    @Test
    fun aDraftWithAVideoHasNoRoomForPictures() {
        val list = DraftList()
        list.start("d", "did:plc:me")
        assertEquals(false, list["d"]?.worthKeeping)
        list.update("d") { it.copy(video = Draft.Video("v", width = 16, height = 9, mime = "video/mp4")) }
        assertTrue(list["d"]!!.worthKeeping && list["d"]!!.roomForImages == 0)
        assertEquals(listOf("v"), list.files)
        list.update("d") { it.copy(video = it.video!!.copy(captions = listOf(Draft.Video.Caption("c.vtt", "fr", "film.fr.vtt")))) }
        assertEquals(listOf("v", "c.vtt"), list.files)
        list.update("d") { it.copy(video = it.video!!.copy(uploaded = Draft.Video.Uploaded("did:plc:me", BlobRef("b", "video/mp4", 1)))) }
        assertNotNull(list["d"]?.video?.stored("did:plc:me"))
        assertNull(list["d"]?.video?.stored("did:plc:other"))
    }

    @Test
    fun postLinksAreFoundOnAnyClient() {
        assertEquals("pds.ls" to "3abc", LinkCard.postLink("https://bsky.app/profile/pds.ls/post/3abc"))
        assertEquals("did:plc:xyz" to "3abc", LinkCard.postLink("https://parfait.social/did:plc:xyz/post/3abc"))
        assertNull(LinkCard.postLink("https://bsky.app/profile/pds.ls"))
        assertNull(LinkCard.postLink("https://example.com/a/post"))
        // Another site's page of the same shape is its own: it gets a card.
        assertNull(LinkCard.postLink("https://www.threads.com/@someone/post/ABC123"))
        assertNull(LinkCard.postLink("https://example.com/blog.name/post/title"))
    }

    @Test
    fun picturesThatFitSitSideBySideAndTheRestScroll() {
        val two = StripLayout.of(listOf(0.5, 0.5), 300.0)
        assertTrue(!two.scrolls && two.height == 210.0 && two.widths == listOf(105.0, 105.0))
        val four = StripLayout.of(listOf(1.0, 1.0, 1.0, 1.0), 300.0)
        assertTrue(four.scrolls && four.widths.all { it == 210.0 })
        val near = StripLayout.of(listOf(0.75, 0.75), 400.0)
        assertTrue(!near.scrolls && near.height < 280)
        assertTrue(abs(near.widths.sum() + StripLayout.GAP - 400) < 0.01)
        val wide = StripLayout.of(listOf(4.0, 1.0), 300.0)
        assertTrue(wide.height == 126.0 && wide.widths[0] == 255.0 && wide.scrolls)
    }

    private val result = """
        { "id": "1", "title": "cat", "content_description": "A cat waving",
          "media_formats": {
            "gif": { "url": "https://static.klipy.com/ii/abc/cat-gif.gif", "dims": [480, 270] },
            "preview": { "url": "https://static.klipy.com/ii/abc/cat-still.jpg", "dims": [480, 270] },
            "mp4": { "url": "https://static.klipy.com/ii/abc/cat-video.mp4", "dims": [480, 270] },
            "webm": { "url": "https://static.klipy.com/ii/abc/cat-web.webm", "dims": [480, 270] },
            "tinygif": { "url": "https://static.klipy.com/ii/abc/cat-tiny.gif", "dims": [220, 124] },
            "nanogif": { "url": "https://static.klipy.com/ii/abc/cat-nano.gif", "dims": [120, 68] } } }
    """

    @Test
    fun aChosenGifLinksAsBlueskysAppMakesItAndReadsBackAsAGif() {
        val found = Gifs.Result.read(ParfaitJson.parseToJsonElement(result) as JsonObject)
        assertTrue(found.moving(light = false)!!.endsWith("cat-tiny.gif") && found.moving(light = true)!!.endsWith("cat-nano.gif"))
        val gif = assertNotNull(Draft.Gif.of(found))
        assertEquals("https://static.klipy.com/ii/abc/cat-gif.gif?hh=270&ww=480&mp4=cat-video&webm=cat-web", gif.uri)
        assertEquals("A cat waving", gif.title)
        val shown = Embed.External(gif.uri, gif.title, gif.description, null).gif
        assertTrue(shown?.width == 480.0 && shown.height == 270.0 && shown.alt == "A cat waving")
        assertEquals("ALT: A cat waving", gif.description)
        assertEquals("Alt: my cat says hi", gif.copy(alt = " my cat says hi ").description)
        // A GIF in a draft: no room for pictures, and worth keeping.
        val draft = Draft("d", "did:plc:me", "", java.time.Instant.now())
        assertTrue(draft.canAddGif && !draft.worthKeeping)
        val with = draft.copy(gif = gif)
        assertTrue(with.worthKeeping && !with.canAddGif && with.roomForImages == 0)
        assertEquals(with, ParfaitJson.decodeFromString(Draft.serializer(), ParfaitJson.encodeToString(Draft.serializer(), with)))
    }

    @Test
    fun aGifSentAsAVideoIsPostedAndReadBackAsOne() {
        val blob = BlobRef("cid", "video/mp4", 10)
        val posted = NewEmbed.Video(PostVideo(blob, "", 400, 300, gif = true)).json
        assertEquals("gif", posted.str("presentation"))
        assertNull(NewEmbed.Video(PostVideo(blob, "", 400, 300)).json.str("presentation"))
        assertTrue(Draft.Video("v", width = 4, height = 3, mime = "image/gif").isGif)
        val view = Embed.VideoView.read(
            ParfaitJson.parseToJsonElement(
                """{ "cid": "c", "playlist": "https://video.test/p.m3u8", "thumbnail": "https://video.test/t.jpg", "alt": "a cat",
                     "aspectRatio": { "width": 400, "height": 300 }, "presentation": "gif" }"""
            ) as JsonObject
        )
        val gif = assertNotNull(view.gif)
        assertTrue(gif.width == 400.0 && gif.height == 300.0 && gif.alt == "a cat")
        assertEquals("https://video.test/p.m3u8", gif.video)
        assertNull(view.copy(presentation = null).gif)
    }

    @Test
    fun aGifIsReadFromItsLink() {
        val link = Embed.External.read(
            ParfaitJson.parseToJsonElement(
                """{ "uri": "https://static.klipy.com/ii/abc/12/34/cat.gif?hh=300&ww=400&mp4=cat-small&webm=x", "title": "A cat", "description": "ALT: a cat jumping", "thumb": "https://cdn.test/t.jpg" }"""
            ) as JsonObject
        )
        val gif = assertNotNull(link.gif)
        assertTrue(gif.width == 400.0 && gif.height == 300.0 && gif.alt == "a cat jumping")
        assertEquals("https://static.klipy.com/ii/abc/12/34/cat-small.mp4", gif.video)
        assertNull(Embed.External("https://example.com/page", "t", "d", null).gif)
    }
}
