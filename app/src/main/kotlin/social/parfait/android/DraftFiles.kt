package social.parfait.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.roundToInt
import social.parfait.kit.Draft
import social.parfait.kit.ImageLimits
import social.parfait.kit.ProfilePicture
import social.parfait.kit.VideoTraces

/**
 * The files drafts hold, pictures and videos, each by the id its draft knows it by: kept apart from the drafts
 * themselves, which only say what's in them, as the iOS app keeps them.
 */
class DraftFiles(context: Context) {
    private val folder = File(context.filesDir, "draft-files").apply { mkdirs() }

    fun file(id: String): File = File(folder, id)

    fun write(id: String, bytes: ByteArray) = file(id).writeBytes(bytes)

    fun read(id: String): ByteArray = file(id).readBytes()

    fun delete(id: String) {
        file(id).delete()
    }

    /** Lets go of every file no draft holds any more. */
    fun keepOnly(held: Set<String>) {
        folder.listFiles()?.forEach { if (it.name !in held) it.delete() }
    }
}

/** A picture made ready to send: within Bluesky's limits, the right way up. */
class FittedPicture(val data: ByteArray, val mime: String, val width: Int, val height: Int)

/**
 * Makes a picture fit what Bluesky takes, as the iOS app's ImageFitting does: turned the way its camera meant, no wider
 * or taller than it allows, and small enough, smaller and more compressed a step at a time until it is. A picture
 * with see-through parts stays a PNG where it fits as one; the rest go as JPEG.
 */
object PictureFitting {
    fun fit(bytes: ByteArray, maxBytes: Int = ImageLimits.MAX_BYTES, maxSide: Int = ImageLimits.MAX_SIDE): FittedPicture {
        var side = maxSide
        while (true) {
            val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = max(info.size.width, info.size.height)
                if (longest > side) {
                    val scale = side.toFloat() / longest
                    decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1), (info.size.height * scale).roundToInt().coerceAtLeast(1))
                }
            }
            val longest = max(bitmap.width, bitmap.height)
            try {
                if (bitmap.hasAlpha()) {
                    val png = encode(bitmap, Bitmap.CompressFormat.PNG, 100)
                    if (png.size <= maxBytes) return FittedPicture(png, "image/png", bitmap.width, bitmap.height)
                }
                for (quality in intArrayOf(90, 80, 70, 60)) {
                    val jpeg = encode(bitmap, Bitmap.CompressFormat.JPEG, quality)
                    if (jpeg.size <= maxBytes) return FittedPicture(jpeg, "image/jpeg", bitmap.width, bitmap.height)
                }
            } finally {
                bitmap.recycle()
            }
            // Still too big at the least quality worth sending: smaller.
            side = (longest * 0.75f).roundToInt()
            if (side < ImageLimits.MIN_SIDE) error("This picture is too big to send.")
        }
    }

    /**
     * Part of a picture made ready to send, as [fit] makes one: the part as fractions of it, kept inside it, cut without
     * loss and then fitted as any picture is. As the iOS app's ImageFitting.crop.
     */
    fun crop(bytes: ByteArray, part: Draft.Crop): FittedPicture {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        try {
            val rect = ProfilePicture.pixels(part, bitmap.width, bitmap.height)
            if (rect.width < 1 || rect.height < 1) error("Couldn't crop that picture.")
            val cut = Bitmap.createBitmap(bitmap, rect.x, rect.y, rect.width, rect.height)
            try {
                return fit(encode(cut, Bitmap.CompressFormat.PNG, 100))
            } finally {
                if (cut !== bitmap) cut.recycle()
            }
        } finally {
            bitmap.recycle()
        }
    }

    /** What a picture's file is, as sent: PNG or JPEG, by how it starts. */
    fun mime(bytes: ByteArray): String =
        if (bytes.size >= 4 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()) "image/png"
        else "image/jpeg"

    /** A picture's size, in pixels, as it's shown: without decoding all of it. */
    fun size(bytes: ByteArray): Pair<Int, Int> {
        var size = 0 to 0
        ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            size = info.size.width to info.size.height
            // Read no further than its size.
            decoder.setTargetSize(1, 1)
        }
        return size
    }

    private fun encode(bitmap: Bitmap, format: Bitmap.CompressFormat, quality: Int): ByteArray =
        ByteArrayOutputStream().use { out ->
            bitmap.compress(format, quality, out)
            out.toByteArray()
        }
}

/** A video picked for a draft, as it's kept: its size, and what kind of file it is. */
class PickedVideo(val width: Int, val height: Int, val mime: String)

/**
 * Copies a picked GIF in among the draft's files, to be sent as it is: Bluesky makes it a video, as its own app sends
 * one, so it moves. It carries nothing of where it was made to take out. Its size is its first frame's.
 */
fun Context.keepGif(uri: Uri, into: File): PickedVideo {
    contentResolver.openInputStream(uri)?.use { input -> into.outputStream().use { input.copyTo(it) } } ?: error("That GIF couldn't be read.")
    return gifIn(into)
}

/** A GIF among the draft's files already: its size read. */
fun gifIn(file: File): PickedVideo {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) error("That GIF couldn't be read.")
    return PickedVideo(bounds.outWidth, bounds.outHeight, "image/gif")
}

/**
 * Copies a picked video in among the draft's files, before the picker takes its copy back, without where it was filmed, and
 * reads its size.
 */
fun Context.keepVideo(uri: Uri, into: File): PickedVideo {
    contentResolver.openInputStream(uri)?.use { input -> into.outputStream().use { input.copyTo(it) } } ?: error("Couldn't read the video.")
    VideoTraces.remove(into)
    val mime = contentResolver.getType(uri) ?: "video/mp4"
    val reader = MediaMetadataRetriever()
    try {
        reader.setDataSource(into.path)
        var width = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        var height = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        // Turned, as a phone held upright records: its shape as it's watched.
        val turned = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        if (turned == 90 || turned == 270) width = height.also { height = width }
        return PickedVideo(width.coerceAtLeast(1), height.coerceAtLeast(1), mime)
    } finally {
        reader.release()
    }
}
