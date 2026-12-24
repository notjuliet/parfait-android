package social.parfait.android.ui

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.asImage
import coil3.compose.AsyncImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import java.nio.ByteBuffer

/** Reads a GIF as one that moves, over and over, with Android's own decoder: Coil's reads its first picture. */
private val moving = Decoder.Factory { found, _, _ ->
    Decoder {
        val bytes = found.source.source().use { it.readByteArray() }
        val gif = ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes)))
        if (gif is AnimatedImageDrawable) gif.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        DecodeResult(gif.asImage(), isSampled = false)
    }
}

/**
 * A GIF itself (its address, or its file), rather than a video of it, moving where things play by themselves: light enough
 * for a screenful at once, where a phone has decoders for only so many videos. Its still till it's here, and otherwise.
 */
@Composable
internal fun MovingGif(gif: Any?, still: Any?, description: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var here by remember(gif) { mutableStateOf(false) }
    Box(modifier) {
        // Not left under it: one can be see-through.
        if (!here) AsyncImage(still, description, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (gif != null && playByThemselves()) {
            // Kept from the pictures in memory, where its still may be, under the same address.
            val request = remember(gif) { ImageRequest.Builder(context).data(gif).decoderFactory(moving).memoryCachePolicy(CachePolicy.DISABLED).build() }
            AsyncImage(request, description.takeIf { here }, Modifier.fillMaxSize(), onSuccess = { here = true }, contentScale = ContentScale.Crop)
        }
    }
}
