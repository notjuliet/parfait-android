package social.parfait.android.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.os.LocaleList
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import social.parfait.kit.AltText
import social.parfait.kit.Keeping
import social.parfait.kit.PostLanguages
import social.parfait.kit.PostView
import social.parfait.kit.Translation

/**
 * Posts translated into your language, for as long as the app's open, as the iOS app keeps them: by parfait, with Claude,
 * through its Worker on parfait.social, as on the web. A post chosen to be read translated is shown so wherever it appears
 * (a feed, its own page) until Show original, anywhere. Which languages you read, and the one posts are translated into,
 * are kept on this phone.
 */
@Stable
class Translations(private val keeping: Keeping) {
    /** What each post says in your language, by its address, once translated. */
    private val texts = mutableStateMapOf<String, String>()

    /** Those chosen to be read translated; those being asked for; those that couldn't be. */
    private val showing = mutableStateMapOf<String, Boolean>()
    private val asking = mutableStateMapOf<String, Boolean>()
    private val failed = mutableStateMapOf<String, Boolean>()

    /** The languages you read, as chosen: posts in them aren't offered to translate. The phone's own until chosen. */
    var reads by mutableStateOf(keeping.get(READS)?.split(",")?.filter { it.isNotBlank() } ?: emptyList())
        private set

    /** The language posts are translated into, as chosen; none for the phone's own. */
    var into by mutableStateOf(keeping.get(INTO)?.takeIf { it.isNotBlank() })
        private set

    val readLangs: List<String> get() = reads.ifEmpty { phoneLangs }

    /** The language posts are translated into: as chosen, or the phone's own, as it names it ("fr", "pt-BR"). */
    val target: String get() = into ?: Locale.getDefault().toLanguageTag()

    fun chooseReads(langs: List<String>) {
        reads = langs
        keeping.set(READS, langs.joinToString(","))
        // Translated into no longer, the first left is.
        if (into != null && langs.none { base(it) == base(into!!) }) chooseInto(langs.firstOrNull())
    }

    /** Changed, what was translated before is let go, being in the other. */
    fun chooseInto(lang: String?) {
        if (lang == into) return
        into = lang
        keeping.set(INTO, lang ?: "")
        texts.clear()
        showing.clear()
        failed.clear()
    }

    /** Whether a post is worth offering to translate: it says what it's written in, and none of those is a language you read. */
    fun offered(text: String, langs: List<String>?): Boolean {
        if (langs.isNullOrEmpty() || text.isBlank()) return false
        val read = (readLangs + target).map(::base).toSet()
        return langs.none { base(it) in read }
    }

    /** A post's words as they're shown: translated, if it's chosen to be read so and it has been. */
    fun shown(uri: String): String? = texts[uri]?.takeIf { showing[uri] == true }

    fun isShowing(uri: String) = showing[uri] == true && texts[uri] != null
    fun isAsking(uri: String) = asking[uri] == true
    fun hasFailed(uri: String) = failed[uri] == true

    fun showOriginal(uri: String) {
        showing.remove(uri)
    }

    /** Whether a post's translation's here, shown or not. */
    fun has(uri: String) = texts[uri] != null

    /** Posts read translated, or as written again, all at once: a thread read as one. */
    fun show(uris: List<String>, translated: Boolean) {
        for (uri in uris) if (translated && texts[uri] != null) showing[uri] = true else if (!translated) showing.remove(uri)
    }

    /** A thread its author wrote as one, translated whole, from its first post: each post that came back, kept, not yet shown. */
    suspend fun fetchThread(from: String) {
        val found = try {
            Translation.thread(from, target)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return
        }
        texts.putAll(found)
    }

    /** One post's translation, kept, not yet shown; not asked for twice. */
    suspend fun fetch(uri: String) {
        if (texts[uri] != null) return
        try {
            texts[uri] = Translation.post(uri, target)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
    }

    /** Translates a post, or shows the translation it had already: not asked for twice. */
    suspend fun translate(uri: String) {
        if (texts[uri] != null) {
            showing[uri] = true
            return
        }
        asking[uri] = true
        failed.remove(uri)
        try {
            texts[uri] = Translation.post(uri, target)
            showing[uri] = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed[uri] = true
        } finally {
            asking.remove(uri)
        }
    }

    companion object {
        private const val READS = "readLangs"
        private const val INTO = "translateInto"

        /** A language as its code's first part, "pt" for "pt-BR", to tell one from another. */
        fun base(code: String): String = code.substringBefore('-').substringBefore('_').lowercase()

        /** The phone's language. By its tag: Android's own code for a few (Hebrew, Indonesian, Yiddish) is one long out of use. */
        val phoneLang: String get() = base(Locale.getDefault().toLanguageTag())

        /** The phone's languages, as their codes' first parts, each once: "en", "fr". */
        val phoneLangs: List<String>
            get() {
                val all = LocaleList.getDefault()
                return (0 until all.size()).map { base(all[it].toLanguageTag()) }.distinct()
            }
    }
}

/**
 * Under a post that says it's in a language you don't read: a way to read it in yours, in its place, and back. By parfait's
 * Worker; where that can't, it says so, to be tried again.
 */
@Composable
fun TranslateLink(post: PostView, translations: Translations, actions: PostActions) {
    val uri = post.uri
    if (!translations.offered(post.record.text, post.record.langs)) return
    val colors = Parfait.colors
    val style = MaterialTheme.typography.bodyMedium
    Row(Modifier.padding(top = 4.dp)) {
        when {
            translations.isShowing(uri) -> {
                val from = post.record.langs?.firstOrNull()?.let { PostLanguages.name(it) }
                Text(if (from != null) "Translated from $from" else "Translated", style = style, color = colors.faint)
                Text("Show original", Modifier.padding(start = 6.dp).clickable { translations.showOriginal(uri) }, style = style, color = colors.goldInk)
            }
            translations.isAsking(uri) -> Text("Translating…", style = style, color = colors.faint)
            else -> Text(
                if (translations.hasFailed(uri)) "Couldn't translate. Try again" else "Translate",
                Modifier.clickable { actions.model.act { translations.translate(uri) } },
                style = style, color = colors.faint,
            )
        }
    }
}

/**
 * Descriptions written for pictures posted without alt text, by post and picture, as the iOS app has them: shown in the
 * viewer as if they were the pictures' own. Written by parfait's Worker, in the phone's language; asked for once each.
 */
@Stable
class GeneratedAlt {
    private val texts = mutableStateMapOf<String, String>()
    private val asking = mutableStateMapOf<String, Boolean>()
    private val failed = mutableStateMapOf<String, Boolean>()

    private fun key(post: String, index: Int) = "$post $index"

    fun text(post: String?, index: Int): String? = post?.let { texts[key(it, index)] }
    fun isAsking(post: String, index: Int) = asking[key(post, index)] == true
    fun hasFailed(post: String, index: Int) = failed[key(post, index)] == true

    suspend fun describe(post: String, index: Int) {
        val key = key(post, index)
        if (texts[key] != null || asking[key] == true) return
        asking[key] = true
        failed.remove(key)
        try {
            texts[key] = AltText.describePosted(post, index, Translations.phoneLang)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed[key] = true
        } finally {
            asking.remove(key)
        }
    }
}

/** A draft's picture made small to be described: a JPEG, at most [AltText.MAX_SIDE] across, on white, as the web sends one. */
suspend fun smallForDescribing(file: File): ByteArray = withContext(Dispatchers.IO) {
    val picture = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val longest = max(info.size.width, info.size.height)
        if (longest > AltText.MAX_SIDE) {
            val scale = AltText.MAX_SIDE.toFloat() / longest
            decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1), (info.size.height * scale).roundToInt().coerceAtLeast(1))
        }
    }
    val flat = Bitmap.createBitmap(picture.width, picture.height, Bitmap.Config.ARGB_8888)
    Canvas(flat).apply {
        drawColor(android.graphics.Color.WHITE)
        drawBitmap(picture, 0f, 0f, null)
    }
    picture.recycle()
    ByteArrayOutputStream().use { out ->
        flat.compress(Bitmap.CompressFormat.JPEG, 85, out)
        flat.recycle()
        out.toByteArray()
    }
}
