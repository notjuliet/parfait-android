package social.parfait.kit

import java.io.File
import java.io.RandomAccessFile

/**
 * What a video says besides its picture and sound: where it was filmed, on what, by whom. The file sent is kept as it is on the
 * account's server, for anyone to fetch, so that's taken out first, as the iOS app does. Android's own picker already
 * leaves the place out, but not the older one it falls back on.
 *
 * An MP4 or MOV is boxes in boxes, each its length, its kind, then what's in it. Those that say such things are blanked
 * where they are and marked as unused room, as the format allows: nothing else in the file moves, and nothing's converted.
 */
object VideoTraces {
    /** Takes them out of a file, there. Whatever isn't an MP4 or MOV is left as it is. */
    fun remove(file: File) = RandomAccessFile(file, "rw").use { film ->
        if (film.length() < 8 || film.kindAt(4) !in STARTS) return@use
        film.clean(0, film.length(), WITHIN)
    }

    private fun RandomAccessFile.clean(from: Long, to: Long, within: Set<String>) {
        var at = from
        while (at + 8 <= to) {
            seek(at)
            var size = readInt().toLong() and 0xFFFFFFFFL
            val kind = kindAt(at + 4)
            var head = 8
            if (size == 1L) {
                if (at + 16 > to) return
                seek(at + 8)
                size = readLong()
                head = 16
            } else if (size == 0L) {
                // On to the end of what it's in.
                size = to - at
            }
            // Not a box after all, or one cut short: no more to read here.
            if (size < head || size > to - at) return
            when {
                kind in TELLING || kind == "uuid" && isXmp(at + head, at + size) -> blank(at, head, size)
                kind in within -> clean(at + head, at + size, within)
            }
            at += size
        }
    }

    private fun RandomAccessFile.blank(at: Long, head: Int, size: Long) {
        seek(at + 4)
        write(UNUSED.toByteArray(Charsets.ISO_8859_1))
        seek(at + head)
        var left = size - head
        val nothing = ByteArray(minOf(left, 64L * 1024).toInt())
        while (left > 0) {
            val now = minOf(left, nothing.size.toLong()).toInt()
            write(nothing, 0, now)
            left -= now
        }
    }

    private fun RandomAccessFile.kindAt(at: Long): String {
        seek(at)
        return String(ByteArray(4).also(::readFully), Charsets.ISO_8859_1)
    }

    private fun RandomAccessFile.isXmp(at: Long, to: Long): Boolean {
        if (to - at < XMP.size) return false
        seek(at)
        return ByteArray(XMP.size).also(::readFully).contentEquals(XMP)
    }

    /** How one begins. */
    private val STARTS = setOf("ftyp", "moov", "mdat", "wide", "free", "skip", "pnot")

    /** What holds other boxes: the film, and each track of it. */
    private val WITHIN = setOf("moov", "trak")

    /** What's said about it: its maker's notes, the place among them, and its descriptions. */
    private val TELLING = setOf("udta", "meta")
    private const val UNUSED = "free"

    /** What marks a box of Adobe's descriptions (XMP), which can hold the place too. */
    private val XMP = "BE7ACFCB97A942E89C71999491E3AFAC".chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
