package social.parfait.kit

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

class PictureLinkTest {
    private val cat = "https://example.com/cat.jpg"

    @Test
    fun aPicturesAddressAlone() {
        assertEquals(cat, PictureLink.of(cat))
        assertEquals(cat, PictureLink.of(" $cat\n"))
        val proxied = "https://p.kagi.com/proxy/V6PCGJ.jpg?c=9jkw-HtdHc_yVp%3D%3D"
        assertEquals(proxied, PictureLink.of(proxied))
        for (ending in listOf("JPEG", "png", "webp", "gif")) assertEquals("https://a.test/x.$ending", PictureLink.of("https://a.test/x.$ending"))
        assertEquals(cat, PictureLink.of("$cat?utm_source=a"))
        assertEquals("http://example.com/cat.jpg", PictureLink.of("http://example.com/cat.jpg"))
    }

    @Test
    fun anythingElseStaysALink() {
        assertNull(PictureLink.of("https://example.com/cats"))
        assertNull(PictureLink.of("https://example.com/"))
        assertNull(PictureLink.of("https://example.com/page?picture=cat.jpg"))
        assertNull(PictureLink.of("https://example.com/cat.mp4"))
        assertNull(PictureLink.of("cat.jpg"))
        assertNull(PictureLink.of("look: $cat"))
        assertNull(PictureLink.of("$cat $cat"))
        assertNull(PictureLink.of(""))
    }

    @Test
    fun foundWhereItStandsByItself() {
        assertEquals(0, PictureLink.find(cat, cat))
        assertEquals(5, PictureLink.find(cat, "look $cat"))
        assertEquals(5, PictureLink.find(cat, "look\n$cat\nthere"))
        assertNull(PictureLink.find(cat, "[a cat]($cat)"))
        assertNull(PictureLink.find(cat, "[a cat]($cat"))
        assertNull(PictureLink.find(cat, "$cat?size=2"))
        assertNull(PictureLink.find(cat, "look"))
        // The last of it; one inside a longer link passed over.
        assertEquals(cat.length + 1, PictureLink.find(cat, "$cat $cat"))
        assertEquals(0, PictureLink.find(cat, "$cat $cat?a"))
    }

    @Test
    fun pastedOneAfterTheOther() {
        val dog = "https://example.com/dog.png"
        assertEquals(0, PictureLink.find(cat, cat + dog))
        assertEquals(cat.length, PictureLink.find(dog, cat + dog))
        assertEquals(cat.length, PictureLink.find(cat, cat + cat))
        assertEquals(5, PictureLink.find(cat, "look $cat$dog"))
        assertEquals(5 + cat.length, PictureLink.find(dog, "look $cat$dog$cat"))
        assertNull(PictureLink.find(cat, "$cat/page"))
    }

    @Test
    fun amidWordsItsPartOfThem() {
        fun amid(text: String) = PictureLink.isAmidWords(PictureLink.find(cat, text)!!.let { Span(it, it + cat.length) }, text)
        assertTrue(amid("see $cat for more"))
        assertFalse(amid(cat))
        assertFalse(amid("look $cat"))
        assertFalse(amid("$cat look"))
        assertFalse(amid("look\n$cat\nthere"))
        assertFalse(amid("look $cat \nthere"))
    }

    @Test
    fun takenOutAndPutBack() {
        fun out(text: String): Pair<Int, String> {
            val at = PictureLink.find(cat, text)!!
            val span = PictureLink.span(cat, at, text)
            return at to text.removeRange(span.start, span.end)
        }
        fun back(at: Int, text: String) = PictureLink.back(cat, at, text).let { (place, put) -> text.substring(0, place) + put + text.substring(place) }

        assertEquals("look ", out("look $cat").second)
        assertEquals("look there", out("look $cat there").second)
        assertEquals("look", out("$cat look").second)
        assertEquals("look\nthere", out("look\n$cat there").second)
        for (text in listOf(cat, "look $cat", "$cat look", "look $cat there", "look\n$cat there", "look\n$cat\nthere")) {
            val (at, left) = out(text)
            assertEquals(text, back(at, left))
        }
        // The words changed meanwhile.
        assertEquals("hi $cat", back(20, "hi"))
        assertEquals("one $cat two", back(4, "one two"))
        assertEquals("on $cat e", back(2, "one"))
    }

    private var asked: String? = null

    /** Bluesky's service, answering so. */
    private fun service(status: Int, body: ByteArray, type: String = "image/jpeg") = OkHttpClient.Builder().addInterceptor { chain ->
        asked = chain.request().url.toString()
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status).message("").header("Content-Type", type)
            .body(body.toResponseBody(type.toMediaType())).build()
    }.build()

    @Test
    fun hadThroughBlueskysService() = runTest {
        assertContentEquals(byteArrayOf(1, 2), PictureLink.fetch("$cat?c=9%3D&d=1", service(200, byteArrayOf(1, 2))))
        assertEquals("https://cardyb.bsky.app/v1/image?url=https%3A%2F%2Fexample.com%2Fcat.jpg%3Fc%3D9%253D%26d%3D1", asked)
        assertNull(PictureLink.fetch(cat, service(400, byteArrayOf(1, 2))))
        assertNull(PictureLink.fetch(cat, service(200, byteArrayOf())))
        assertNull(PictureLink.fetch(cat, service(200, byteArrayOf(1, 2), "text/html")))
    }

    @Test
    fun aGifByHowItStarts() {
        assertTrue(PictureLink.isGif("GIF89a…".encodeToByteArray()))
        assertFalse(PictureLink.isGif(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D)))
        assertFalse(PictureLink.isGif(byteArrayOf()))
    }
}
