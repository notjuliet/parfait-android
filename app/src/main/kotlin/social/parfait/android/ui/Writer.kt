package social.parfait.android.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.TextRange
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import social.parfait.android.AccountContext
import social.parfait.android.AppModel
import social.parfait.android.PictureFitting
import social.parfait.android.PickedVideo
import social.parfait.android.Sending
import social.parfait.android.gifIn
import social.parfait.android.keepGif
import social.parfait.android.keepVideo
import social.parfait.android.trouble
import social.parfait.kit.AltText
import social.parfait.kit.BlobRef
import social.parfait.kit.Compose
import social.parfait.kit.CropFrame
import social.parfait.kit.Draft
import social.parfait.kit.ImageLimits
import social.parfait.kit.LinkCard
import social.parfait.kit.LinkKind
import social.parfait.kit.PictureLink
import social.parfait.kit.PostCard
import social.parfait.kit.PostImage
import social.parfait.kit.PostInteraction
import social.parfait.kit.PostVideo
import social.parfait.kit.PostView
import social.parfait.kit.ProfileBasic
import social.parfait.kit.RecordRef
import social.parfait.kit.Span
import social.parfait.kit.ThreadPart
import social.parfait.kit.VideoCaptions
import social.parfait.kit.didOf
import social.parfait.kit.post
import social.parfait.kit.postOnce
import social.parfait.kit.posted
import social.parfait.kit.posts
import social.parfait.kit.quietly
import social.parfait.kit.uploadBlob
import social.parfait.kit.uploadVideo

/** What's being written, as it was asked for: a new post, quoting one or not; a reply; or a draft carried on. */
data class Writing(val replyTo: PostView? = null, val quote: PostView? = null, val draft: String? = null, val text: String? = null)

/**
 * A post being written, its thread's posts with it, as the iOS app's Writing keeps one: each post's words as they're
 * typed, with the caret; what each one's links are (a page's card, and a post, which is quoted); a video on its way up; and sending the whole of it. What's written is kept in the draft as it's typed, so it's there to come
 * back to.
 */
@Stable
class Writer(val model: AppModel, val account: AccountContext, val id: String, val replyTo: PostView?) {
    /** What a post's first link of a kind was found to be. */
    sealed interface Found {
        val link: String

        /** `read`, or only its address: a page that couldn't be (or a post), its link no longer in the words to say so. */
        data class Card(val card: LinkCard, override val link: String, val read: Boolean = true) : Found

        data class Quote(val post: PostView, override val link: String) : Found {
            /** Its author has quotes off: its link stays a link. */
            val off: Boolean get() = post.viewer?.embeddingDisabled == true
        }

        /** Nothing to show of it: a page that can't be read, or says nothing. */
        data class Nothing(override val link: String) : Found
    }

    /** Each post's words, with the caret and what's selected, as its field has them. */
    val fields = mutableStateMapOf<String, TextFieldState>()

    /** The post being typed in: what the toolbar acts on. */
    var focused by mutableStateOf(id)

    /** Told each time the post typed in is to have the keyboard back: a menu typed in, say, being put away. */
    var typingOn by mutableIntStateOf(0)
        private set

    fun typeOn() {
        typingOn++
    }

    /** By the post and the kind of link. */
    private val found = mutableStateMapOf<Pair<String, LinkKind>, Found>()

    /** Links put in at once, as written: one backspace takes one out whole (see [erases]). */
    private val put = mutableSetOf<String>()

    /** How far each post's video has got on its way to Bluesky. */
    val uploading = mutableStateMapOf<String, Float>()
    private val uploads = mutableMapOf<String, Deferred<BlobRef>>()

    var sending by mutableStateOf(false)
        private set

    private var sent by mutableStateOf(false)

    /** How many bars it's written in just now: one going away and one coming, for a moment. */
    var bars = 0

    /** On its way, or gone out: not typed in again while it's still seen going away, which would bring the keyboard back up. */
    val going: Boolean get() = sending || sent

    /** What went wrong last, said where it's written. */
    var error by mutableStateOf<String?>(null)

    /** How many pictures (or a video) are being made ready for each post: sending waits for them. */
    private val preparing = mutableStateMapOf<String, Int>()

    fun preparing(part: String): Int = preparing[part] ?: 0

    val preparingAny: Boolean get() = preparing.values.any { it > 0 }

    /** Something made ready for a post, its place held meanwhile. */
    private inline fun <T> readying(part: String, work: () -> T): T {
        preparing[part] = preparing(part) + 1
        try {
            return work()
        } finally {
            preparing[part] = preparing(part) - 1
        }
    }

    val parts: List<Draft> get() = model.drafts.parts(id)
    val first: Draft? get() = model.drafts.drafts[id]

    fun draft(part: String): Draft? = model.drafts.drafts[part]

    /** A post's field; one not made yet (its post only just added), as its draft has it, until [sync] makes it. */
    fun field(part: String): TextFieldState = fields[part] ?: TextFieldState(draft(part)?.text ?: "")

    /** A post's words as they are now. */
    fun text(part: String): String = field(part).text.toString()

    /** Fields for posts the draft has that aren't here yet, and words changed from outside (a post split). */
    fun sync() {
        for (part in parts) {
            val now = fields[part.id]
            if (now == null) fields[part.id] = TextFieldState(part.text, TextRange(part.text.length))
            else if (now.text.toString() != part.text) now.setTextAndPlaceCursorAtEnd(part.text)
        }
        for (gone in fields.keys - parts.map { it.id }.toSet()) fields.remove(gone)
    }

    /**
     * What's typed, kept in the drafts: those whose words have changed since. Done as typing rests, and before anything
     * that works from the drafts (a post added, split or taken out), so none of it goes back to older words.
     */
    fun keep() {
        val changed = fields.mapValues { it.value.text.toString() }.filter { (part, text) -> draft(part)?.text != text }
        if (changed.isEmpty()) return
        model.changeDrafts { for ((part, text) in changed) write(text, part) }
    }

    /** Puts a formatting's markers around what's selected in the post being typed in, or takes them off. */
    fun format(kind: Compose.FormatButton) = field(focused).format(kind)

    /** The time with its zone the caret's in, in the post being typed in, if it's in one. */
    fun timeTyped(): Compose.WrittenTime? {
        val state = field(focused)
        if (!state.selection.collapsed) return null
        return Compose.time(state.text.toString(), state.selection.start)
    }

    /**
     * The time the caret's in shown in each reader's own time, or kept as written: a backslash before it, typed in for
     * you, or taken away, the caret staying where it was in the words.
     */
    fun toggleTime() {
        val state = field(focused)
        val time = timeTyped() ?: return
        val caret = state.selection.start
        state.edit {
            if (time.kept) {
                replace(time.at - 1, time.at, "")
                selection = TextRange(maxOf(caret - 1, time.at - 1))
            } else {
                replace(time.at, time.at, "\\")
                selection = TextRange(if (caret >= time.at) caret + 1 else caret)
            }
        }
    }

    /** The @handle being typed just before the caret, if any: what to suggest people for. */
    fun mentionTyped(): Pair<String, Int>? = field(focused).mentionTyped()

    /** Finishes the mention being typed with someone's handle. */
    fun mention(who: ProfileBasic) = field(focused).mention(who)

    /** Done with, sent or not: what's still going up for it is stopped. */
    fun letGo() {
        uploads.values.forEach { it.cancel() }
        uploads.clear()
    }

    /** A post after the one being typed in, making it a thread: typed in next. */
    fun addPost() {
        keep()
        var made: String? = null
        model.changeDrafts { made = addPost(id, after = focused) }
        sync()
        made?.let { focused = it }
    }

    fun removePost(part: String) {
        keep()
        val all = parts.map { it.id }
        val before = all.getOrNull(all.indexOf(part) - 1) ?: id
        uploads.remove(part)?.cancel()
        draft(part)?.let(model::forgetFiles)
        model.changeDrafts { removePost(part) }
        for (kind in LinkKind.entries) found.remove(part to kind)
        sync()
        if (focused == part) focused = before
    }

    /** A post too long for one, made a thread: as few posts as it takes. */
    fun split(part: String) {
        keep()
        model.changeDrafts { split(part) }
        sync()
    }

    /** Throws the draft away, its files with it. */
    fun discard() {
        parts.forEach(model::forgetFiles)
        model.changeDrafts { discard(id) }
    }

    // What it goes out with

    /**
     * Pictures picked, made ready to send; or a video, the one thing added, where there are no pictures yet. Carried on
     * whatever becomes of where they were picked.
     */
    fun add(context: Context, picked: List<Uri>) {
        val part = focused
        if (sending || picked.isEmpty()) return
        val app = context.applicationContext
        model.act { add(app, part, picked) }
    }

    private suspend fun add(context: Context, part: String, picked: List<Uri>) {
        fun isGif(uri: Uri) = context.contentResolver.getType(uri) == "image/gif"
        val (moving, pictures) = picked.partition { isGif(it) || context.contentResolver.getType(it).orEmpty().startsWith("video/") }
        val draft = draft(part) ?: return
        val bare = draft.images.isEmpty() && draft.video == null && draft.gif == null && preparing(part) == 0
        moving.firstOrNull()?.let { moves ->
            // A GIF goes as a video, as Bluesky's own app sends one, so it moves.
            val gif = isGif(moves)
            // Picked with others, or put beside some: the pictures go in, or the first of several.
            if (!bare || picked.size > 1) error = "A post can contain images, one video, or one GIF."
            if (pictures.isEmpty()) {
                if (bare) addVideo(part, gif) { into -> if (gif) context.keepGif(moves, into) else context.keepVideo(moves, into) }
                return
            }
        }
        val room = maxOf(0, draft.roomForImages - preparing(part))
        if (pictures.size > room) error = "A post can have up to ${ImageLimits.MAX_COUNT} images."
        // One at a time: each is held whole while it's made ready.
        for (uri in pictures.take(room)) readying(part) {
            try {
                addPicture(part) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Couldn't read the picture.") }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w("parfait", "picture not made ready", failure)
                error = "Couldn't read one of those files as an image."
            }
        }
    }

    /** A picture made ready and put with a post: its file's id, or nothing where it's been thrown away meanwhile, or is full. */
    private suspend fun addPicture(part: String, read: () -> ByteArray): String? {
        val file = UUID.randomUUID().toString()
        val fitted = withContext(Dispatchers.IO) { PictureFitting.fit(read()).also { model.draftFiles.write(file, it.data) } }
        model.changeDrafts { attach(Draft.Attached(file, "", fitted.width, fitted.height, fitted.mime), part) }
        if (draft(part)?.images?.any { it.id == file } == true) return file
        model.draftFiles.delete(file)
        return null
    }

    /** A picture put with a post in place of a link to it, pasted at `at` in its words: what's needed to have the link back. */
    data class FromLink(val part: String, val media: String, val gif: Boolean, val link: String, val at: Int)

    /** The last one, until it's been said and the time to take it back has gone. */
    var fromLink by mutableStateOf<FromLink?>(null)

    /**
     * A link to a picture, just pasted: the picture itself put with the post, and the link taken out of its words. Left the
     * link it is, with nothing said, if it can't be had, there's no room for it or it's been put away meanwhile; and
     * nothing put in if the link's deleted first.
     */
    fun takeLink(part: String, link: String) {
        if (sending) return
        model.act {
            // Until it's in the field: this is asked for as it's going in.
            yield()
            val draft = draft(part) ?: return@act
            if (draft.roomForImages - preparing(part) <= 0 || PictureLink.find(link, text(part)) == null) return@act
            try {
                readying(part) { fromLink(part, link) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.d("parfait", "not a picture: $failure")
            }
        }
    }

    private suspend fun fromLink(part: String, link: String) {
        val state = field(part)
        val deleted = snapshotFlow { PictureLink.find(link, state.text.toString()) }.filter { it == null }.map { null as ByteArray? }
        val bytes = withTimeoutOrNull(15_000) { merge(flow { emit(PictureLink.fetch(link)) }, deleted).first() } ?: return
        // Put away meanwhile, or gone on with as another account: there'd be no having the link back.
        if (bars == 0) return
        val gif = PictureLink.isGif(bytes)
        val media = when {
            !gif -> addPicture(part) { bytes }
            draft(part)?.canAddGif == true -> addVideo(part, gif = true) { into -> into.writeBytes(bytes); gifIn(into) }
            else -> null
        } ?: return
        val words = state.text.toString()
        val at = PictureLink.find(link, words) ?: return
        val span = PictureLink.span(link, at, words)
        state.edit { replace(span.start, span.end, "") }
        keep()
        fromLink = FromLink(part, media, gif, link, at)
    }

    /** The link pasted, wanted after all: back where it was, and what came of it taken out. */
    fun linkBack(from: FromLink) {
        fromLink = null
        if (draft(from.part) == null) return
        if (from.gif) removeVideo(from.part) else removePicture(from.part, from.media)
        val state = field(from.part)
        val (at, words) = PictureLink.back(from.link, from.at, state.text.toString())
        state.edit { replace(at, at, words) }
        keep()
    }

    private suspend fun addVideo(part: String, gif: Boolean = false, keep: (into: File) -> PickedVideo): String? {
        val file = UUID.randomUUID().toString()
        readying(part) {
            try {
                val picked = withContext(Dispatchers.IO) { keep(model.draftFiles.file(file)) }
                val video = Draft.Video(file, width = picked.width, height = picked.height, mime = picked.mime)
                // Not beside pictures or a GIF put in meanwhile.
                if (draft(part)?.canAddGif == true) model.changeDrafts { update(part) { it.copy(video = video, updatedAt = Instant.now()) } }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                model.draftFiles.delete(file)
                error = trouble(failure, if (gif) "Couldn't read that GIF." else "Couldn't add the video.")
                return null
            }
        }
        // No place for it any more, or thrown away.
        if (draft(part)?.video?.id != file) {
            model.draftFiles.delete(file)
            return null
        }
        // Sent as soon as it's added, as the iOS app does, so it's likely there by the time the post is written.
        upload(part)
        return file
    }

    /** A post's video on its way to Bluesky, started if it isn't yet: what sending waits on. */
    private fun upload(part: String): Deferred<BlobRef> = uploads[part]?.takeIf { !it.isCancelled } ?: model.later {
        val video = draft(part)?.video ?: error("There's no video to upload.")
        video.stored(account.did)?.let { return@later it }
        val pds = account.session?.data?.pds ?: error("Sign in again to upload a video.")
        uploading[part] = 0f
        try {
            val blob = account.client.uploadVideo(model.draftFiles.file(video.id), video.mime, account.did, pds) { progress ->
                uploading[part] = progress.fraction.toFloat()
            }
            model.changeDrafts { update(part) { it.copy(video = it.video?.copy(uploaded = Draft.Video.Uploaded(account.did, blob))) } }
            blob
        } catch (failure: Exception) {
            uploads.remove(part)
            if (failure !is CancellationException) error = trouble(failure, "Couldn't upload the video.")
            throw failure
        } finally {
            uploading.remove(part)
        }
    }.also { uploads[part] = it }

    /** Posts whose pictures are being described by parfait just now, and those where that didn't work. */
    var describing by mutableStateOf<Set<String>>(emptySet())
        private set
    var describeFailed by mutableStateOf<Set<String>>(emptySet())
        private set

    /**
     * Pictures still without a description: theirs written for you by parfait, with Claude, as the web and the iOS app do,
     * all at once, in the post's language, the post's words and what it answers given to help. Each is then a tap away
     * from being checked and changed.
     */
    fun generateAlt(part: String) {
        val missing = draft(part)?.images?.filter { Compose.trimmed(it.alt).isEmpty() }.orEmpty()
        if (missing.isEmpty() || part in describing) return
        describing = describing + part
        describeFailed = describeFailed - part
        model.act {
            var failed = false
            for (picture in missing) {
                try {
                    val small = smallForDescribing(model.draftFiles.file(picture.id))
                    val words = text(part).takeIf { it.isNotBlank() }
                    val written = AltText.describe(small, langs().first(), words, replyTo?.record?.text)
                    // Unless it's been described by hand meanwhile.
                    val now = draft(part)?.images?.firstOrNull { it.id == picture.id }?.alt.orEmpty()
                    if (Compose.trimmed(now).isEmpty()) model.changeDrafts { describe(picture.id, part, written) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    failed = true
                }
            }
            describing = describing - part
            if (failed) describeFailed = describeFailed + part
        }
    }

    /**
     * One picture's description, written by parfait with Claude as all of them are (see [generateAlt]), to be checked and
     * changed before it's kept: from the picture alone, its post's words beside it.
     */
    suspend fun writeAlt(part: String, picture: String): String {
        val small = smallForDescribing(model.draftFiles.file(picture))
        val words = text(part).takeIf { it.isNotBlank() }
        return AltText.describe(small, langs().first(), words, replyTo?.record?.text)
    }

    fun reorderPictures(part: String, order: List<String>) = model.changeDrafts { reorder(order, part) }

    fun removePicture(part: String, picture: String) {
        model.draftFiles.delete(picture)
        model.draftFiles.delete("$picture.original")
        model.changeDrafts { detach(picture, part) }
    }

    /**
     * Crops a picture, from the picture as it was added, which is kept beside it to crop again from; or, with nothing (or
     * the whole of it), puts it back as it was added. As the iOS app does.
     */
    suspend fun crop(part: String, picture: String, to: Draft.Crop?) {
        val about = draft(part)?.images?.firstOrNull { it.id == picture } ?: return
        val files = model.draftFiles
        readying(part) {
            try {
                withContext(Dispatchers.IO) {
                    // The first crop: the picture as it was added, put aside.
                    if (about.crop == null) files.write(about.original, files.read(picture))
                    val whole = files.read(about.original)
                    if (to != null && !CropFrame.isWhole(to)) {
                        val ready = PictureFitting.crop(whole, to)
                        files.write(picture, ready.data)
                        withContext(Dispatchers.Main) { model.changeDrafts { recrop(picture, part, ready.width, ready.height, ready.mime, to) } }
                    } else {
                        // Whole again: as it was added.
                        val (width, height) = quietly { PictureFitting.size(whole) } ?: (about.width to about.height)
                        files.write(picture, whole)
                        files.delete(about.original)
                        withContext(Dispatchers.Main) { model.changeDrafts { recrop(picture, part, width, height, PictureFitting.mime(whole), null) } }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "Couldn't crop that image."
            }
        }
    }

    fun removeVideo(part: String) {
        uploads.remove(part)?.cancel()
        draft(part)?.video?.let { video ->
            model.draftFiles.delete(video.id)
            video.captions.orEmpty().forEach { model.draftFiles.delete(it.id) }
        }
        model.changeDrafts { update(part) { it.copy(video = null) } }
    }

    /**
     * Captions files picked for a post's video, as the iOS app takes them: each a WebVTT, no larger than Bluesky takes, kept
     * as the video is, its language guessed from its name (else what the post's in), as many as Bluesky takes.
     */
    suspend fun addCaptions(context: Context, part: String, picked: List<Uri>) {
        if (draft(part)?.video == null) return
        var list = draft(part)?.video?.captions.orEmpty()
        for (uri in picked) {
            val name = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                }.getOrNull()
            } ?: "captions.vtt"
            if (!name.lowercase().endsWith(".vtt")) {
                error = "Captions need to be a WebVTT (.vtt) file."
                continue
            }
            if (list.size >= VideoCaptions.MOST) {
                error = "A video can have up to ${VideoCaptions.MOST} captions files."
                break
            }
            // Read no further than one too many bytes: a larger file isn't taken.
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val read = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (read.size() <= VideoCaptions.MAX_BYTES) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            read.write(buffer, 0, count)
                        }
                        read.toByteArray()
                    }
                }.getOrNull()
            }
            if (bytes == null) {
                error = "Couldn't read that captions file."
                continue
            }
            if (bytes.size > VideoCaptions.MAX_BYTES) {
                error = "A captions file can be up to ${VideoCaptions.MAX_BYTES / 1000} KB."
                continue
            }
            val lang = VideoCaptions.language(name, list.map { it.lang }.toSet(), langs() + model.lastLangs)
            val caption = Draft.Video.Caption("${UUID.randomUUID()}.vtt", lang, name)
            withContext(Dispatchers.IO) { model.draftFiles.write(caption.id, bytes) }
            list = list + caption
        }
        val kept = list
        model.changeDrafts { update(part) { it.copy(video = it.video?.copy(captions = kept)) } }
    }

    fun setCaptionLanguage(part: String, caption: String, lang: String) = model.changeDrafts {
        update(part) { draft -> draft.copy(video = draft.video?.let { video -> video.copy(captions = video.captions?.map { if (it.id == caption) it.copy(lang = lang) else it }) }) }
    }

    fun removeCaption(part: String, caption: String) {
        model.draftFiles.delete(caption)
        model.changeDrafts { update(part) { draft -> draft.copy(video = draft.video?.let { video -> video.copy(captions = video.captions?.filter { it.id != caption }) }) } }
    }

    fun setGif(part: String, gif: Draft.Gif?) = model.changeDrafts { update(part) { it.copy(gif = gif) } }

    /** What a post's link of a kind was found to be: a page's card as it was kept with the draft, till it's looked up. */
    fun found(part: Draft, kind: LinkKind): Found? =
        found[part.id to kind] ?: part.link?.takeIf { kind == LinkKind.PAGE }?.let { link -> link.card?.let { Found.Card(it, link.uri) } }

    /**
     * What a post goes out with for its link of a kind, if it's not been taken off: a page's card has no place beside
     * pictures, a video or a GIF; a post is quoted beside any of them, where nothing else is and its author lets it be.
     */
    fun shown(part: Draft, kind: LinkKind): Found? = found(part, kind)?.takeIf { seen ->
        !part.without(kind) && when (seen) {
            is Found.Quote -> part.quote == null && !seen.off
            // A post that can't be read, by its address, with no page's card in the way.
            is Found.Card -> !part.hasMedia && (kind == LinkKind.PAGE || shown(part, LinkKind.PAGE) == null)
            is Found.Nothing -> false
        }
    }

    /**
     * Looks up what a post's first link of a kind is, `written` in its words: a Bluesky post, quoted as Bluesky's composer
     * quotes one; or a page's card. With none left there, the one it's kept for since: once there, a card or a quote stays
     * with its link taken out, as on the web, till another link of its kind is there to take its place.
     */
    suspend fun lookUp(part: String, kind: LinkKind, written: String?) {
        val draft = draft(part) ?: return
        // Quoting a post already, it quotes no other.
        val link = (written ?: draft.linked(kind)).takeIf { kind == LinkKind.PAGE || draft.quote == null }
        if (link == null) {
            found.remove(part to kind)
            return
        }
        val seen = found(draft, kind)
        // One that couldn't be read is tried again.
        if (seen == null || seen.link != link || seen is Found.Nothing || seen is Found.Card && !seen.read) {
            val read = when (kind) {
                LinkKind.PAGE -> LinkCard.fetch(link)?.let { Found.Card(it, link) }
                LinkKind.POST -> LinkCard.postLink(link)?.let { (actor, key) ->
                    quietly { account.client.posts(listOf("at://${account.client.didOf(actor)}/app.bsky.feed.post/$key")).firstOrNull() }
                }?.let { Found.Quote(it, link) }
            }
            found[part to kind] = read
                // Not in the words, it'd go without it and nothing said: its address, then.
                ?: if (written == null) Found.Card(LinkCard.address(link), link, read = false)
                else seen?.takeIf { it.link == draft.linked(kind) && it.link != link } ?: Found.Nothing(link)
        } else {
            found[part to kind] = seen
        }
        hold(part, kind)
    }

    /** Keeps what a post's link was found to be with its draft, for once it's no longer in the words. */
    private fun hold(part: String, kind: LinkKind) {
        val draft = draft(part)?.takeIf { !it.without(kind) } ?: return
        val seen = found[part to kind]
        val now = when (kind) {
            LinkKind.PAGE -> draft.copy(link = (seen as? Found.Card)?.let { Draft.Linked(it.link, it.card.takeIf { _ -> it.read }) })
            LinkKind.POST -> draft.copy(
                linkedPost = when (seen) {
                    // Nothing to keep of a post that isn't quoted, its link staying a link.
                    is Found.Quote -> Draft.LinkedPost(seen.link, RecordRef(seen.post.uri, seen.post.cid)).takeIf { !seen.off }
                    is Found.Card -> draft.linkedPost
                    is Found.Nothing, null -> null
                },
            )
        }
        if (now != draft) model.changeDrafts { update(part) { it.copy(link = now.link, linkedPost = now.linkedPost) } }
    }

    /** Takes a post's card off, or what it quotes by a link, the other left: not made again for a link still in its words. */
    fun takeOff(part: String, kind: LinkKind) {
        keep()
        val written = Compose.firstLink(text(part), kind)
        if (found[part to kind]?.link != written) found.remove(part to kind)
        model.changeDrafts { update(part) { it.setWithout(kind, written != null).unlinked(kind) } }
    }

    fun putBack(part: String, kind: LinkKind) {
        model.changeDrafts { update(part) { it.setWithout(kind, false) } }
        hold(part, kind)
    }

    /** Links just put in at once, pasted most likely, remembered as they're written. */
    fun tookLinks(words: String) {
        put += Compose.linksIn(words).map { words.substring(it.start, it.end) }
    }

    /**
     * The rest of a link one backspace has just started on, to go with it: one put in at once, its card there to stay (or the
     * post it quotes). One typed out, or being changed further in, goes a letter at a time.
     */
    fun erases(part: String, was: String, now: String, caret: Int): Span? {
        val span = Compose.linkErased(was, now, caret) ?: return null
        val written = was.substring(span.start, caret).takeIf { it in put } ?: return null
        val link = Compose.firstLink(written) ?: return null
        return span.takeIf { draft(part)?.let { shown(it, LinkKind.of(link)) }?.link == link }
    }

    /**
     * What a post's link of a kind is, as it goes out: looked up now if it hasn't been since it was typed, or pasted and sent
     * at once. None once it's been said not to go with it.
     */
    private suspend fun linked(part: Draft, kind: LinkKind): Found? {
        if (part.without(kind)) return null
        val written = Compose.firstLink(part.text, kind)
        val link = written ?: part.linked(kind) ?: return null
        val seen = found[part.id to kind]
        if (seen?.link != link || seen is Found.Card && !seen.read) lookUp(part.id, kind, written)
        return shown(part, kind)
    }

    /** Who may reply to the thread and quote it: as chosen for it, else the account's own default. */
    fun interaction(): PostInteraction = first?.interaction ?: account.preferences?.defaultInteraction ?: PostInteraction.ANYONE

    /** What it's written in: as chosen for it, else the account's own default, else as the last post was, else the phone's language. */
    fun langs(): List<String> = first?.langs?.takeIf { it.isNotEmpty() } ?: model.startLangs(account.did)
        ?: model.lastLangs.takeIf { it.isNotEmpty() } ?: listOf(Translations.phoneLang)

    // Sending

    /** Whether it can go: something in its first post, none too long, and nothing still being made ready. */
    val canSend: Boolean get() = model.drafts.canSend(id) && !preparingAny && !sending

    /** The post it quotes, where it was started from it: for how many quotes that has. */
    var quoting: PostView? = null

    /** What it went out quoting, by address, and how many quotes that had, if that's known. */
    private var quoted: Pair<String, Int?>? = null

    /**
     * Sends it, seen as `page`: carried through whether or not its bar's still there, and the model told how it went (see
     * [AppModel.whenSent]). Not sent, it's kept as it was, with why.
     */
    fun send(page: AccountContext) {
        keep()
        if (!canSend) return
        sending = true
        error = null
        quoted = first?.quote?.ref?.uri?.let { uri -> uri to quoting?.takeIf { it.uri == uri }?.quoteCount }
        model.act {
            var refs: List<RecordRef>? = null
            try {
                refs = go()
                sent = refs != null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w("parfait", "not sent: $failure", failure)
                error = trouble(failure, "Couldn't post.")
            } finally {
                sending = false
            }
            // Thrown away as it was going: nothing to say.
            if (refs == null && first == null) return@act
            model.whenSent(Sending(this, page, quoted, refs))
            if (refs != null) discard()
        }
    }

    /**
     * Sends the whole of it, as the iOS app does: every post made ready first (pictures, video and cards with Bluesky
     * before any post goes out), then all of them in one write, whole or not at all. Where each went; nothing if it's
     * thrown away before it goes.
     */
    private suspend fun go(): List<RecordRef>? {
        val going = model.drafts.outgoing(id)
        val langs = langs()
        val chosen = interaction()
        val repo = account.repo
        // The keys they go under, kept with the draft before they do: if no answer comes back, they're looked for by them,
        // here and when it's sent again, rather than sent twice.
        lateinit var attempt: Pair<List<String>, Boolean>
        model.changeDrafts { attempt = attempt(id, going) }
        val (keys, again) = attempt
        if (again) quietly { account.client.posted(keys, account.did) }?.let { return it }
        val ready = going.mapIndexed { index, part ->
            // Only the first says who may reply, for the whole thread; whether it can be quoted is said on each.
            val interaction = when {
                chosen == PostInteraction.ANYONE -> null
                index == 0 && !part.isReply -> chosen
                else -> PostInteraction(allow = null, quotes = chosen.quotes)
            }
            // Read at once, where they haven't been yet; a page's first, as it has the card's place.
            val (page, post) = coroutineScope { LinkKind.entries.map { kind -> async { linked(part, kind) } }.awaitAll() }
            val linked = post as? Found.Quote
            val ownQuote = if (index == 0) part.quote?.ref else null
            val quote = ownQuote ?: linked?.post?.let { RecordRef(it.uri, it.cid) }
            if (index == 0 && ownQuote == null) quoted = linked?.post?.let { it.uri to it.quoteCount }
            // A post linked and quoted: its link goes from the words when it opens or closes them.
            val text = if (ownQuote == null && linked != null) withoutEdgeLink(part.text, linked.link) else part.text
            val images = part.images.map { picture ->
                val bytes = withContext(Dispatchers.IO) { model.draftFiles.read(picture.id) }
                PostImage(repo.uploadBlob(bytes, picture.mime), picture.alt, picture.width, picture.height)
            }
            val video = part.video?.let { video ->
                // Its captions, each a file of its own with the account's server, by language.
                val captions = video.captions.orEmpty().map { caption ->
                    val bytes = withContext(Dispatchers.IO) { model.draftFiles.read(caption.id) }
                    PostVideo.Caption(caption.lang, repo.uploadBlob(bytes, VideoCaptions.MIME))
                }
                PostVideo(upload(part.id).await(), video.alt, video.width, video.height, captions, gif = video.isGif)
            }
            val card = (part.gif?.card ?: ((page ?: post) as? Found.Card)?.card)
                ?.let { PostCard(it.uri, it.title, it.description, it.image?.let { picture -> thumb(picture) }) }
            ThreadPart(
                text = text, quote = quote, images = images, video = video, card = card, interaction = interaction,
                // Warnings are about pictures: without any, there's nothing to warn of.
                labels = if (images.isEmpty() && video == null) emptyList() else part.labels,
                langs = langs,
            )
        }
        if (first == null) return null
        val sent = account.client.postOnce(ready, going.first().reply, account.did, keys, again, account.client)
        model.lastLangs = langs
        return sent
    }

    /** A card's picture, fetched and handed to the account's server: none if it can't be. */
    private suspend fun thumb(address: String): BlobRef? = quietly {
        LinkCard.picture(address)?.let { bytes ->
            val fitted = withContext(Dispatchers.IO) { PictureFitting.fit(bytes, maxBytes = 950_000, maxSide = 2000) }
            account.repo.uploadBlob(fitted.data, fitted.mime)
        }
    }

    companion object {
        /** Words without a link that opens or closes them, as written: the post it leads to is quoted, and shows by its quote. */
        fun withoutEdgeLink(text: String, link: String): String {
            val words = text.trim()
            val bare = link.replace(Regex("(?i)^https?://"), "")
            for (written in listOf(link, bare)) {
                if (written.isEmpty()) continue
                if (words.endsWith(written)) return words.dropLast(written.length).trim()
                if (words.startsWith(written)) return words.drop(written.length).trim()
            }
            return text
        }
    }
}

/** Puts a formatting's markers around what's selected in a post's words, or takes them off. */
fun TextFieldState.format(kind: Compose.FormatButton) {
    val selected = selection
    val change = Compose.format(text.toString(), Span(selected.min, selected.max), kind)
    edit {
        replace(change.range.start, change.range.end, change.text)
        selection = TextRange(change.select.start, change.select.end)
    }
}

/** The mention being typed where the caret is in a post's words, if it's in one: what's typed of it, and where it starts. */
fun TextFieldState.mentionTyped(): Pair<String, Int>? {
    if (!selection.collapsed) return null
    return Compose.mentionBeingTyped(text.toString(), selection.start)
}

/** Finishes the mention being typed with someone's handle. */
fun TextFieldState.mention(who: ProfileBasic) {
    val (_, start) = mentionTyped() ?: return
    val handle = "@${who.handle} "
    val caret = selection.start
    edit {
        replace(start, caret, handle)
        selection = TextRange(start + handle.length)
    }
}
