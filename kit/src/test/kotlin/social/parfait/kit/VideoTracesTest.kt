package social.parfait.kit

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VideoTracesTest {
    private fun box(kind: String, inside: ByteArray, long: Boolean = false): ByteArray = ByteArrayOutputStream().also { bytes ->
        DataOutputStream(bytes).run {
            writeInt(if (long) 1 else 8 + inside.size)
            write(kind.toByteArray(Charsets.ISO_8859_1))
            if (long) writeLong(16L + inside.size)
            write(inside)
        }
    }.toByteArray()

    private fun cleaned(film: ByteArray): ByteArray {
        val file = File.createTempFile("film", null)
        try {
            file.writeBytes(film)
            VideoTraces.remove(file)
            return file.readBytes()
        } finally {
            file.delete()
        }
    }

    private fun ByteArray.says(words: String) = words in String(this, Charsets.ISO_8859_1)

    private val place = "+48.8584+002.2945/".toByteArray()

    @Test
    fun `where it was filmed goes, and nothing else moves`() {
        val start = box("ftyp", "isom".toByteArray())
        val picture = box("mdat", ByteArray(300) { it.toByte() })
        val header = box("mvhd", "header".toByteArray())
        val track = box("tkhd", "turned".toByteArray())
        val film = start + box("moov", header + box("trak", track + box("udta", place)) + box("meta", place) + box("udta", box("\u00A9xyz", place))) + picture
        val now = cleaned(film)
        assertEquals(film.size, now.size)
        assertFalse(now.says("48.8584"))
        assertTrue(now.says("mvhd") && now.says("header") && now.says("tkhd") && now.says("turned"))
        assertContentEquals(picture, now.copyOfRange(now.size - picture.size, now.size))
        // Its words in the picture's own bytes aren't looked through.
        val said = start + box("mdat", box("udta", place))
        assertContentEquals(said, cleaned(said))
    }

    @Test
    fun `long boxes and descriptions beside the film`() {
        val xmp = "BE7ACFCB97A942E89C71999491E3AFAC".chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val other = box("uuid", ByteArray(16) { 7 } + "kept".toByteArray())
        val film = box("ftyp", "qt  ".toByteArray()) + box("mdat", ByteArray(50), long = true) + box("uuid", xmp + place) + other +
            box("moov", box("udta", place, long = true), long = true)
        val now = cleaned(film)
        assertEquals(film.size, now.size)
        assertFalse(now.says("48.8584"))
        assertTrue(now.says("kept"))
    }

    @Test
    fun `what isn't a film, or is cut short, is left as it is`() {
        for (each in listOf("GIF89a, not a film at all".toByteArray(), ByteArray(3), ByteArray(0), byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 1, 2, 3, 4, 5))) {
            assertContentEquals(each, cleaned(each))
        }
        val cut = (box("ftyp", "isom".toByteArray()) + box("moov", box("udta", place))).let { it.copyOf(it.size - 6) }
        assertContentEquals(cut, cleaned(cut))
    }
}
