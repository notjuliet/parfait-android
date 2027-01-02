package social.parfait.kit

import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KeepGeneratedSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.encodeToJsonElement

/**
 * A post being written, kept as it's typed: a new post or a quote, listed among its account's drafts, or a
 * reply, kept on the post it answers.
 */
@OptIn(ExperimentalSerializationApi::class)
@KeepGeneratedSerializer
@Serializable(with = DraftSerializer::class)
data class Draft(
    val id: String,
    /** The account it's being written from. */
    val account: String,
    val text: String,
    @Serializable(with = InstantSerializer::class) val updatedAt: Instant,
    /** For a reply: the post it answers, and the post its thread starts from. */
    val reply: ReplyRefs? = null,
    /** For a quote: the post it quotes, as much of it as shows under what's written. */
    val quote: Quoted? = null,
    /** Its pictures, in order: what's known of each. The pictures themselves are files, kept apart by these ids. */
    val images: List<Attached> = emptyList(),
    /** Its video, in place of pictures: a post has one or the other. */
    val video: Video? = null,
    /** A GIF, in place of pictures or a video. */
    val gif: Gif? = null,
    /** Who may reply to it once posted, and quote it, as chosen for it: the account's default unless said. */
    val interaction: PostInteraction? = null,
    /** What it's written in, as codes, up to three: the phone's language unless said. */
    val langs: List<String>? = null,
    /** Warnings on its pictures, as Bluesky names them ("nudity"). */
    val labels: List<String> = emptyList(),
    /** Whether the card of its first link to a page was taken off. */
    val noCard: Boolean = false,
    /** The same for the post it quotes by its first link to one. */
    val noLinkQuote: Boolean = false,
    /**
     * The link its card was last made for: it keeps it once the link's taken out of the words, as Bluesky's composer and the
     * web do, until it's taken off or another page's takes its place.
     */
    val link: Linked? = null,
    /** The link to a post it quotes by, kept in the same way and beside its card: one of each. */
    val linkedPost: LinkedPost? = null,
    /** For a thread: the posts after this one, in order, each a draft of its own, by these ids. */
    val more: List<String> = emptyList(),
    /** For a post after a thread's first: the draft it belongs to. */
    val partOf: String? = null,
    /** Its copy among the account's drafts on Bluesky: its id there, when it was last the same, and what it was then. */
    val remoteId: String? = null,
    @Serializable(with = InstantSerializer::class) val syncedAt: Instant? = null,
    val syncedAs: String? = null,
    /** Pictures or a video it has on the device it was written on, as Bluesky keeps where to find them. */
    val elsewhere: JsonElement? = null,
    /**
     * What it was last sent as, if that hasn't been known to work: sent again as it was, it's looked for first, so an
     * answer lost on the way doesn't make two of it.
     */
    val attempt: Attempt? = null,
) {
    /** A sending of a draft: the keys its posts were to go under, and what each held. */
    @Serializable
    data class Attempt(val keys: List<String>, val holding: List<String>)

    /** What it holds, all that goes out with it, to tell whether it's changed since it was last sent. */
    internal val holding: String
        get() {
            val held = ParfaitJson.encodeToJsonElement(
                serializer(),
                Draft(
                    id, account, text, Instant.EPOCH, reply, quote, images,
                    // Known once it's been uploaded, not a change to it.
                    video?.copy(uploaded = null), gif, interaction, langs, labels, noCard, noLinkQuote,
                    // Told by its words, unless they're kept without them; read again, they're no change.
                    keptLink?.let { Linked(it) }, keptPost?.let { LinkedPost(it.uri) },
                ),
            ) as JsonObject
            // Said only if so: what was being sent before drafts said it is still told as the same.
            return (if (noLinkQuote) held else JsonObject(held - "noLinkQuote")).toString()
        }

    /** A link a draft has a card for, with the card, once read. */
    @Serializable
    data class Linked(val uri: String, val card: LinkCard? = null)

    /** A link a draft quotes a post by, with the post it leads to, once read. */
    @Serializable
    data class LinkedPost(val uri: String, val ref: RecordRef? = null)

    /** The link it keeps a card for with no page's left in its words. */
    val keptLink: String? get() = link?.uri?.takeIf { Compose.firstLink(text, LinkKind.PAGE) == null }

    /** The one it keeps quoting a post by with no post's left there. */
    val keptPost: LinkedPost? get() = linkedPost?.takeIf { Compose.firstLink(text, LinkKind.POST) == null }

    /** The link of a kind it was last shown with. */
    fun linked(kind: LinkKind): String? = when (kind) {
        LinkKind.PAGE -> link?.uri
        LinkKind.POST -> linkedPost?.uri
    }

    /** Whether what its link of a kind adds was taken off. */
    fun without(kind: LinkKind): Boolean = when (kind) {
        LinkKind.PAGE -> noCard
        LinkKind.POST -> noLinkQuote
    }

    fun setWithout(kind: LinkKind, off: Boolean): Draft = when (kind) {
        LinkKind.PAGE -> copy(noCard = off)
        LinkKind.POST -> copy(noLinkQuote = off)
    }

    /** What its link of a kind adds, no longer kept. */
    fun unlinked(kind: LinkKind): Draft = when (kind) {
        LinkKind.PAGE -> copy(link = null)
        LinkKind.POST -> copy(linkedPost = null)
    }

    /** The files it holds, by id: its pictures (as they were added too, once cropped), its video, and that one's captions. */
    val files: List<String>
        get() = images.flatMap { if (it.crop == null) listOf(it.id) else listOf(it.id, it.original) } +
            video?.let { listOf(it.id) + it.captions.orEmpty().map { caption -> caption.id } }.orEmpty()

    /** A picture in a draft, made ready to send already. */
    @Serializable
    data class Attached(
        val id: String,
        val alt: String = "",
        val width: Int,
        val height: Int,
        val mime: String,
        /** The part kept, as fractions of the picture as it was added, once it's been cropped. */
        val crop: Crop? = null,
    ) {
        /** Where the picture as it was added is kept, once it's been cropped. */
        val original: String get() = "$id.original"
    }

    @Serializable
    data class Crop(val x: Double, val y: Double, val width: Double, val height: Double)

    /** A draft's video, kept as a file like its pictures; once Bluesky has it, what it stored, and for whom. */
    @Serializable
    data class Video(
        val id: String,
        val alt: String = "",
        val width: Int,
        val height: Int,
        val mime: String,
        val uploaded: Uploaded? = null,
        /** Its captions, a WebVTT file for each language, kept as files like it is. */
        val captions: List<Caption>? = null,
    ) {
        @Serializable
        data class Caption(val id: String, val lang: String, val name: String)

        @Serializable
        data class Uploaded(val did: String, val blob: BlobRef)

        /** What Bluesky stored of it for an account, if it has. */
        fun stored(did: String): BlobRef? = if (uploaded?.did == did) uploaded.blob else null

        /** A GIF picked, sent to Bluesky as it is to be made a video, and posted as a GIF. */
        val isGif: Boolean get() = mime == "image/gif"
    }

    /** A GIF chosen for a post, as a draft keeps it: what it'll link to, and how to show it. */
    @Serializable
    data class Gif(
        val uri: String,
        val title: String,
        val alt: String = "",
        val width: Int,
        val height: Int,
        val still: String,
        val video: String? = null,
    ) {
        /** The description its card carries, as Bluesky's app writes it: "Alt: " before one written for it, "ALT: " before the service's. */
        val description: String
            get() {
                val written = Compose.trimmed(alt)
                return if (written.isEmpty()) "ALT: $title" else "Alt: $written"
            }

        val card: LinkCard get() = LinkCard(uri, title, description, still)

        /** Made from what Bluesky's GIF service found: see [Gifs]. */
        companion object
    }

    /** A quoted post as a draft remembers it: enough to post with, and to show. */
    @Serializable
    data class Quoted(val ref: RecordRef, val name: String = "", val handle: String = "", val avatar: String? = null, val text: String = "") {
        companion object {
            fun of(post: PostView) = Quoted(RecordRef(post.uri, post.cid), post.author.name, post.author.handle, post.author.avatar, post.record.text)
        }
    }

    val isReply: Boolean get() = reply != null

    /** Whether there's anything in it to post: words, pictures or a video, a post quoted, or a link's card, which can go out alone. */
    val hasSomethingToPost: Boolean
        get() = Compose.trimmed(text).isNotEmpty() || quote != null || hasMedia || link != null || linkedPost != null

    /** Whether there's anything in it to keep: that, or pictures still on the device it was written on. */
    val worthKeeping: Boolean get() = hasSomethingToPost || elsewhere != null

    /** Whether the pictures it was written with are on another device, and none have been added here: it'd go without them. */
    val leavesPictures: Boolean get() = elsewhere != null && !hasMedia

    /** Whether it has pictures, a video or a GIF: beside them there's no place for a page's card. */
    val hasMedia: Boolean get() = images.isNotEmpty() || video != null || gif != null

    /** The first of its pictures without a description. */
    val undescribedPicture: Attached? get() = images.firstOrNull { Compose.trimmed(it.alt).isEmpty() }

    /** Whether something in it has no description of its own: a picture, its video, or its GIF, whatever the GIF service calls it. */
    val lacksAlt: Boolean
        get() = undescribedPicture != null || listOfNotNull(video?.alt, gif?.alt).any { Compose.trimmed(it).isEmpty() }

    /** Whether it can take a GIF: nothing else of its kind in it yet. */
    val canAddGif: Boolean get() = !hasMedia

    /** How many more pictures it has room for: none beside a video. */
    val roomForImages: Int get() = if (video == null && gif == null) maxOf(0, ImageLimits.MAX_COUNT - images.size) else 0

    /** Whether it could be sent as it is, alone: something in it, and not too long. */
    val canSend: Boolean get() = hasSomethingToPost && Compose.remaining(text) >= 0

    companion object {
        /** Where a reply to a post is kept: one per post, found again from the post. */
        fun replyId(uri: String): String = "reply:$uri"
    }
}

/** Reads a draft from when it had one link, for its card or the post it quoted, as what it was. */
@OptIn(ExperimentalSerializationApi::class)
internal object DraftSerializer : JsonTransformingSerializer<Draft>(Draft.generatedSerializer()) {
    override fun transformDeserialize(element: JsonElement): JsonElement {
        val kept = element as? JsonObject ?: return element
        if ("noLinkQuote" in kept) return element
        fun isPost(uri: String?) = uri != null && LinkKind.of(uri) == LinkKind.POST
        val fields = kept.toMutableMap()
        val uri = kept.obj("link")?.str("uri")
        if (isPost(uri)) {
            fields.remove("link")
            fields["linkedPost"] = json("uri" to uri)
        }
        if (kept["noCard"] == JsonPrimitive(true) && isPost(Compose.firstLink(kept.str("text").orEmpty()))) {
            fields["noCard"] = JsonPrimitive(false)
            fields["noLinkQuote"] = JsonPrimitive(true)
        }
        return JsonObject(fields)
    }
}

/** Every post being written, by draft id. */
@Serializable
class DraftList(private val held: MutableMap<String, Draft> = mutableMapOf()) {
    val drafts: Map<String, Draft> get() = held

    operator fun get(id: String): Draft? = held[id]

    fun copy(): DraftList = DraftList(held.toMutableMap())

    override fun equals(other: Any?) = other is DraftList && held == other.held
    override fun hashCode() = held.hashCode()

    private fun change(id: String, change: Draft.() -> Draft) {
        held[id]?.let { held[id] = it.change() }
    }

    /** An account's new posts and quotes being written, the most recently touched first. Replies aren't listed. */
    fun listed(account: String): List<Draft> = held.values
        .filter { it.account == account && !it.isReply && it.partOf == null && worthKeeping(it.id) }
        .sortedByDescending { it.updatedAt }

    /** Starts a draft, or finds the one already there under that id, as it was left. */
    fun start(id: String, account: String, reply: ReplyRefs? = null, quote: Draft.Quoted? = null, now: Instant = Instant.now()) {
        if (held[id] != null) return
        held[id] = Draft(id, account, "", now, reply, quote)
    }

    fun write(text: String, id: String, now: Instant = Instant.now()) {
        if (held[id] == null || held[id]?.text == text) return
        change(id) { copy(text = text, updatedAt = now) }
    }

    /** Adds a picture to a draft, if it has room for one. Whether it was added. */
    fun attach(image: Draft.Attached, id: String, now: Instant = Instant.now()): Boolean {
        val draft = held[id] ?: return false
        if (draft.roomForImages <= 0) return false
        held[id] = draft.copy(images = draft.images + image, updatedAt = now)
        return true
    }

    fun detach(image: String, id: String) = change(id) { copy(images = images.filter { it.id != image }) }

    /** Puts a draft's pictures in another order, by id; any not among them, added meanwhile, after the rest. */
    fun reorder(images: List<String>, id: String, now: Instant = Instant.now()) = change(id) {
        val place = images.withIndex().associate { (at, image) -> image to at }
        copy(images = this.images.sortedBy { place[it.id] ?: Int.MAX_VALUE }, updatedAt = now)
    }

    /** Says what a picture shows, in words, for whoever can't see it. */
    fun describe(image: String, id: String, alt: String) =
        change(id) { copy(images = images.map { if (it.id == image) it.copy(alt = alt.take(ImageLimits.MAX_ALT)) else it }) }

    /** Changes something a draft holds besides its words: who may reply, its languages. */
    fun update(id: String, change: (Draft) -> Draft) {
        held[id]?.let { held[id] = change(it) }
    }

    /**
     * Puts a draft thrown away back as it was, but for its copy on Bluesky, which went with it: one of its own is made for
     * it again, rather than its being taken for sent elsewhere.
     */
    fun restore(draft: Draft) {
        held[draft.id] = draft.copy(remoteId = null, syncedAt = null, syncedAs = null)
    }

    /** Throws a draft away, its thread's later posts with it. */
    fun discard(id: String) {
        for (part in held[id]?.more ?: emptyList()) held.remove(part)
        held.remove(id)
    }

    // Threads

    /**
     * A draft carried over to another of your accounts, all its posts, as the web and the iOS app carry one: theirs to send
     * now, and to keep on their Bluesky drafts, no longer the first's.
     */
    fun carry(id: String, account: String) {
        for (part in parts(id)) update(part.id) { it.copy(account = account, remoteId = null, syncedAt = null, syncedAs = null) }
    }

    /** A draft's posts in order: itself, then its thread's later posts. */
    fun parts(id: String): List<Draft> {
        val first = held[id] ?: return emptyList()
        return listOf(first) + first.more.mapNotNull { held[it] }
    }

    /** What goes out: the first post, and those after it with anything in them. */
    fun outgoing(id: String): List<Draft> = parts(id).filterIndexed { index, draft -> index == 0 || draft.hasSomethingToPost }

    /** The first post going out with something undescribed in it, for when descriptions are asked for. */
    fun lackingAlt(id: String): Draft? = outgoing(id).firstOrNull { it.lacksAlt }

    /** Whether there's anything in a draft to keep, in any of its posts. */
    fun worthKeeping(id: String): Boolean = parts(id).any { it.worthKeeping }

    /** Whether a draft could be sent as it is: something in its first post, and none of those going out too long. */
    fun canSend(id: String): Boolean {
        val going = outgoing(id)
        val first = going.firstOrNull() ?: return false
        if (!first.hasSomethingToPost) return false
        return going.all { Compose.remaining(it.text) >= 0 }
    }

    /**
     * The keys a draft's posts go out under, noted before they do: the same as the last time if nothing in them has changed
     * since, to be looked for first (true), else new ones.
     */
    fun attempt(id: String, going: List<Draft>): Pair<List<String>, Boolean> {
        val holding = going.map { it.holding }
        held[id]?.attempt?.takeIf { it.holding == holding }?.let { return it.keys to true }
        val keys = going.map { RecordKey.new() }
        change(id) { copy(attempt = Draft.Attempt(keys, holding)) }
        return keys to false
    }

    /** Adds a post to a draft's thread, after one of its posts (the last, unless said). Its id, or nothing if the thread is full. */
    fun addPost(id: String, after: String? = null, text: String = "", partId: String = UUID.randomUUID().toString(), now: Instant = Instant.now()): String? {
        val first = held[id] ?: return null
        if (first.partOf != null || first.more.size + 1 >= MAX_POSTS) return null
        val key = "$id~$partId"
        held[key] = Draft(key, first.account, text, now, partOf = id)
        val found = after?.let { first.more.indexOf(it) }?.takeIf { it >= 0 }
        val at = when {
            found != null -> found + 1
            after == id -> 0
            else -> first.more.size
        }
        held[id] = first.copy(more = first.more.toMutableList().apply { add(at, key) }, updatedAt = now)
        return key
    }

    /** Takes a post out of its thread. The first can't be: it's the draft itself. */
    fun removePost(part: String) {
        val owner = held[part]?.partOf ?: return
        change(owner) { copy(more = more.filter { it != part }) }
        held.remove(part)
    }

    /** Turns a post too long for one into a thread: as few posts as it takes, the rest put right after it. Whether anything was split. */
    fun split(part: String, now: Instant = Instant.now()): Boolean {
        val draft = held[part] ?: return false
        val owner = draft.partOf ?: part
        val pieces = Compose.splitIntoPosts(draft.text)
        if (pieces.size <= 1 || (held[owner]?.more?.size ?: 0) + pieces.size > MAX_POSTS) return false
        // A link gone to a later post with the words split off has its card there: kept here too, both would post it. One
        // taken out of the words before stays, as it's meant to.
        val gone = LinkKind.entries.filter { kind ->
            draft.linked(kind)?.let { Compose.firstLink(draft.text, kind) == it && Compose.firstLink(pieces[0], kind) != it } == true
        }
        change(part) { gone.fold(copy(text = pieces[0], updatedAt = now)) { left, kind -> left.unlinked(kind) } }
        var after = part
        for (piece in pieces.drop(1)) {
            after = addPost(owner, after, piece, now = now) ?: break
        }
        return true
    }

    /** Only an account's own: what's left when drafts once kept together are kept apart. */
    fun only(account: String): DraftList = DraftList(held.filterValues { it.account == account }.toMutableMap())

    /** Every file its drafts hold, by id. */
    val files: List<String> get() = held.values.flatMap { it.files }

    /** A picture cropped, or put back whole: its size and kind as it now is, and the part kept. */
    fun recrop(image: String, id: String, width: Int, height: Int, mime: String, crop: Draft.Crop?) = change(id) {
        copy(
            images = images.map { if (it.id == image) it.copy(width = width, height = height, mime = mime, crop = crop) else it },
            updatedAt = Instant.now(),
        )
    }

    /** Drops what was started and left empty, but for one still being written in. */
    fun prune(open: Set<String> = emptySet()) {
        // A thread's posts go by the draft they belong to: kept while it's open; otherwise an empty one is taken out
        // of its thread, and a whole thread goes when none has anything.
        for ((key, draft) in held.toMap()) {
            val owner = draft.partOf ?: continue
            if (!draft.worthKeeping && (owner !in open || held[owner] == null)) removePost(key)
            if (held[owner] == null) held.remove(key)
        }
        for ((key, draft) in held.toMap()) {
            if (draft.partOf == null && key !in open && !worthKeeping(key)) discard(key)
        }
    }

    // Kept on Bluesky too (see DraftSync)

    /**
     * Brings an account's drafts on Bluesky together with those here: one written elsewhere joins them, one changed
     * elsewhere (and not here since) takes the change, one gone from Bluesky goes here too, and one here Bluesky
     * doesn't have yet, or not as it now is, is to be sent.
     * @param gone Drafts on Bluesky taken away from here, by id: still listed, it's Bluesky catching up.
     * @param before The drafts here known to be on Bluesky when it was asked, by id there: one that got there since isn't
     *   among `views`, but isn't gone for that. All of them if not given.
     * @param quotes What the drafts there quote, as far as it could be read.
     */
    fun merge(
        views: List<DraftSync.View>, account: String, gone: Set<String>, device: String, before: Set<String>? = null,
        quotes: Map<String, Draft.Quoted> = emptyMap(), newId: () -> String = { UUID.randomUUID().toString() },
    ): DraftSync.Outcome {
        val push = mutableListOf<String>()
        val delete = mutableListOf<String>()
        val dropped = mutableListOf<Draft>()
        val local = held.values.filter { it.account == account && !it.isReply && it.partOf == null }
        val seen = mutableSetOf<String>()
        for (view in views) {
            if (view.id in gone) {
                delete += view.id
                continue
            }
            seen += view.id
            val first = view.draft.posts.firstOrNull() ?: continue
            val quote = first.quote?.let { quotes[it.uri] ?: Draft.Quoted(it) }
            val here = local.firstOrNull { it.remoteId == view.id }
            if (here != null) {
                val changedThere = here.syncedAt?.let { Duration.between(it, view.updatedAt).toMillis() > DraftSync.SKEW_MILLIS } ?: true
                if (changedHere(here.id, device)) {
                    // Changed only here, and not sent there at the time (no network, say): sent now.
                    if (!changedThere) push += here.id
                    continue
                }
                if (!changedThere) continue
                take(view, here.id, quote)
                settle(here.id, view.id, view.updatedAt, device)
                continue
            }
            val id = newId()
            held[id] = Draft(id, account, "", view.updatedAt)
            take(view, id, quote)
            settle(id, view.id, view.updatedAt, device)
        }
        for (draft in local) {
            val remoteId = draft.remoteId
            if (remoteId != null && remoteId !in seen) {
                // Sent or thrown away elsewhere, and unchanged here since: gone here too.
                if (before != null && remoteId !in before || changedHere(draft.id, device)) continue
                // Only just kept there: Bluesky's list takes a while to have it.
                if (draft.syncedAt?.let { Duration.between(it, Instant.now()) < DraftSync.LAG } == true) continue
                dropped += parts(draft.id)
                discard(draft.id)
            } else if (remoteId == null && worthKeeping(draft.id)) {
                push += draft.id
            }
        }
        return DraftSync.Outcome(push, delete, dropped)
    }

    /** Whether a draft's changed here since it was last the same as on Bluesky. */
    fun changedHere(id: String, device: String): Boolean =
        DraftSync.fingerprint(DraftSync.remote(id, this, device)) != held[id]?.syncedAs

    /** Marks a draft the same here as on Bluesky, as it now is. */
    fun settle(id: String, remoteId: String, date: Instant, device: String) {
        val now = DraftSync.fingerprint(DraftSync.remote(id, this, device))
        change(id) { copy(remoteId = remoteId, syncedAt = date, syncedAs = now) }
    }

    /** A draft as Bluesky has it: its words, its thread's later posts' words, what it quotes, who may reply, its pictures elsewhere. */
    private fun take(view: DraftSync.View, id: String, quote: Draft.Quoted?) {
        val first = held[id] ?: return
        val post = view.draft.posts.firstOrNull() ?: return
        held[id] = first.copy(
            text = post.text,
            quote = quote,
            interaction = view.draft.interaction,
            langs = view.draft.langs ?: first.langs,
            // Content warnings only as far as it says of any: the web's drafts don't.
            labels = post.labels ?: first.labels,
            updatedAt = view.updatedAt,
        ).bringing(post)
        val rest = view.draft.posts.drop(1)
        val had = first.more
        for ((index, later) in rest.withIndex()) {
            if (index < had.size) {
                change(had[index]) { copy(text = later.text, labels = later.labels ?: labels).bringing(later) }
            } else {
                addPost(id, text = later.text, now = view.updatedAt)?.let { made -> change(made) { copy(labels = later.labels ?: labels).bringing(later) } }
            }
        }
        for (extra in had.drop(rest.size)) removePost(extra)
        change(id) { copy(updatedAt = view.updatedAt) }
    }

    /** What a post on Bluesky has besides its words: its link, with its card if that's been read, and where its pictures are, while it has none of its own. */
    private fun Draft.bringing(post: DraftSync.Post): Draft {
        // Not said there, each is still the one in the words, if it's that one; a card's never is beside pictures, a video or
        // a GIF (see DraftSync.post), and is kept for when they're taken out.
        fun linkOf(kind: LinkKind) = post.link?.takeIf { LinkKind.of(it) == kind }
            ?: linked(kind)?.takeIf { it == Compose.firstLink(post.text, kind) || kind == LinkKind.PAGE && hasMedia }
        val page = linkOf(LinkKind.PAGE)
        val quoted = linkOf(LinkKind.POST)
        return copy(
            link = if (page == link?.uri) link else page?.let { Draft.Linked(it) },
            linkedPost = (if (quoted == linkedPost?.uri) linkedPost else quoted?.let { Draft.LinkedPost(it) })
                // A thread's later post quotes only by a link: one quoted outright there is from both being kept (see DraftSync.post).
                ?: post.quote?.takeIf { partOf != null }?.let { ref -> WebLink.post(ref.uri, onBsky = true)?.let { Draft.LinkedPost(it, ref) } },
            elsewhere = if (hasMedia) elsewhere else post.media,
        )
    }

    companion object {
        /** The most posts a thread written here may have. */
        const val MAX_POSTS = 25
    }
}

/**
 * Drafts kept on Bluesky as well as here, as the web keeps them, so they follow the account to Bluesky's app and
 * back. Replies stay here alone: Bluesky's drafts have no place for what a post answers. Pictures and videos stay
 * on the device they were added on, as Bluesky's drafts only hold where to find them there.
 */
object DraftSync {
    /** How much later than its last sending here a draft on Bluesky must be to count as changed there. */
    const val SKEW_MILLIS = 5_000L

    /** How long after a draft's last kept on Bluesky its list may still not have it. */
    val LAG: Duration = Duration.ofMinutes(5)

    /** A draft as Bluesky lists it. */
    data class View(val id: String, val draft: Body, val updatedAt: Instant) {
        companion object {
            fun read(body: JsonObject) = View(
                body.need("id"), Body.read(body.needObject("draft")),
                body.date("updatedAt") ?: body.date("createdAt") ?: Instant.now(),
            )
        }
    }

    data class Body(
        val posts: List<Post>,
        val langs: List<String>?,
        val interaction: PostInteraction?,
        /** The device it was written on, as that device names itself. */
        val deviceId: String?,
    ) {
        companion object {
            fun read(body: JsonObject): Body {
                val allow = body.arr("threadgateAllow")
                val embedding = body.arr("postgateEmbeddingRules")
                val interaction = if (allow == null && embedding == null) null else PostInteraction(
                    allow = allow?.let { PostInteraction.ReplyRule.read(it) },
                    quotes = embedding.lenient { it.str("\$type") }.none { it == PostInteraction.DISABLE_QUOTES },
                )
                return Body(
                    (body.arr("posts") ?: throw Malformed("posts")).map { Post.read(it.asObject() ?: throw Malformed("post")) },
                    body.strings("langs"), interaction, body.str("deviceId"),
                )
            }
        }
    }

    data class Post(
        val text: String,
        /** What it quotes, by address. */
        val quote: RecordRef?,
        /** Its pictures, video or GIF, as Bluesky keeps them: where they are on the device they were added on. */
        val media: JsonElement?,
        /** The link it has a card for, or else quotes a post by: said beside its words, as it may no longer be in them. */
        val link: String? = null,
        /** Its content warnings, if it says of any. */
        val labels: List<String>? = null,
    ) {
        companion object {
            fun read(body: JsonObject): Post {
                val found = listOf("embedImages", "embedGallery", "embedVideos", "embedExternals")
                    .mapNotNull { key -> body[key]?.takeIf { it !is JsonNull }?.let { key to it } }.toMap(mutableMapOf())
                // A link, unless it's a GIF, kept the same way.
                val link = body.arr("embedExternals")?.firstOrNull()?.asObject()?.str("uri")?.takeIf { MediaTile.gifSize(it) == null }
                if (link != null) found.remove("embedExternals")
                return Post(
                    body.str("text") ?: "",
                    body.arr("embedRecords")?.firstOrNull()?.asObject()?.obj("record")?.let { runCatching { RecordRef.read(it) }.getOrNull() },
                    if (found.isEmpty()) null else JsonObject(found),
                    link,
                    body.obj("labels")?.let { labels -> labels.arr("values").lenient { it.need("val") } },
                )
            }
        }
    }

    /** What's left to do once an account's drafts on Bluesky have been brought together with those here. */
    data class Outcome(
        /** Drafts here to send: ones Bluesky doesn't have yet. */
        val push: List<String> = emptyList(),
        /** Drafts on Bluesky taken away from here already, to take away again. */
        val delete: List<String> = emptyList(),
        /** Drafts let go here, gone from Bluesky: their pictures to let go of too. */
        val dropped: List<Draft> = emptyList(),
    )

    /**
     * A draft as Bluesky keeps it: its posts, a thread's all of them, the first with what it quotes; who may reply
     * and quote; and where each post's pictures or video are on this device. Nothing for a reply, or a draft that isn't there.
     */
    fun remote(id: String, list: DraftList, device: String): JsonObject? {
        val parts = list.parts(id)
        val first = parts.firstOrNull() ?: return null
        if (first.isReply || first.partOf != null) return null
        val posts = parts.map(::post).toMutableList()
        first.quote?.let { quote ->
            posts[0] = JsonObject(posts[0] + ("embedRecords" to records(quote.ref)))
        }
        val body = mutableMapOf<String, JsonElement>("posts" to JsonArray(posts), "deviceId" to JsonPrimitive(device), "deviceName" to JsonPrimitive("parfait"))
        first.langs?.takeIf { it.isNotEmpty() }?.let { body["langs"] = toJson(it) }
        first.interaction?.let { interaction ->
            interaction.allow?.let { allow -> body["threadgateAllow"] = JsonArray(allow.map { it.record }) }
            if (!interaction.quotes) body["postgateEmbeddingRules"] = JsonArray(listOf(json("\$type" to PostInteraction.DISABLE_QUOTES)))
        }
        return JsonObject(body)
    }

    private fun records(ref: RecordRef) = JsonArray(listOf(json("record" to ref.json)))

    private fun post(part: Draft): JsonObject {
        val fields = mutableMapOf<String, JsonElement>("text" to JsonPrimitive(part.text))
        fun at(item: String) = json("path" to "parfait-android/${part.id}/$item")
        val pictures = part.images.map { image -> json("localRef" to at(image.id), "alt" to image.alt.takeIf { it.isNotEmpty() }) }
        // Up to four as pictures; more, as Bluesky's gallery.
        if (pictures.size > 4) {
            fields["embedGallery"] = json("items" to pictures.map { JsonObject(it + ("\$type" to JsonPrimitive("app.bsky.draft.defs#draftEmbedImage"))) })
        } else if (pictures.isNotEmpty()) {
            fields["embedImages"] = JsonArray(pictures)
        }
        part.video?.let { video -> fields["embedVideos"] = toJson(listOf(json("localRef" to at("video"), "alt" to video.alt.takeIf { it.isNotEmpty() }))) }
        if (part.labels.isNotEmpty()) {
            fields["labels"] = json("\$type" to "com.atproto.label.defs#selfLabels", "values" to part.labels.map { json("val" to it) })
        }
        // A GIF is only a link: Bluesky keeps it whole, for any device to post.
        // So's a card's link, unless pictures or a video have its place, or a quoted post's, as Bluesky's app keeps one: said
        // where it's no longer in the words.
        (part.gif?.uri ?: part.keptLink?.takeUnless { part.hasMedia } ?: part.keptPost?.uri)?.let { uri ->
            fields["embedExternals"] = toJson(listOf(json("uri" to uri)))
            // There's room for one: a post quoted beside it goes as one quoted outright.
            part.keptPost?.takeIf { it.uri != uri }?.ref?.let { fields["embedRecords"] = records(it) }
        }
        // Pictures on the device it was written on, while it has none of its own: as they were.
        val kept = part.elsewhere as? JsonObject
        if (!part.hasMedia && kept != null) {
            for ((key, value) in kept) fields.putIfAbsent(key, value)
        }
        return JsonObject(fields)
    }

    /** What a draft was, in a line to tell whether it's changed since: its form on Bluesky, its keys in order. */
    fun fingerprint(value: JsonElement?): String? = value?.let(::sorted)?.toString()

    private fun sorted(value: JsonElement): JsonElement = when (value) {
        is JsonObject -> JsonObject(value.toSortedMap().mapValues { sorted(it.value) })
        is JsonArray -> JsonArray(value.map(::sorted))
        else -> value
    }
}

/**
 * Every draft the account has on Bluesky, a page at a time.
 * @param known Those thought to be there, for a first page that isn't full, with all of them in it, to be taken as the
 *   last. One missing would be taken as thrown away, so Bluesky's asked on then, as it always is without them.
 */
suspend fun XrpcClient.remoteDrafts(known: Set<String>? = null): List<DraftSync.View> {
    val most = 100
    val found = mutableListOf<DraftSync.View>()
    val seen = mutableSetOf<String>()
    var cursor: String? = null
    repeat(5) {
        val page = query("app.bsky.draft.getDrafts", "limit" to most, "cursor" to cursor)
        // A cursor can come back with the same page again: each draft once, and done once a page brings nothing new.
        val fresh = page.arr("drafts").lenient(DraftSync.View::read).filter { seen.add(it.id) }
        found += fresh
        if (known != null && (page.arr("drafts")?.size ?: 0) < most && seen.containsAll(known)) return found
        val next = page.str("cursor")
        if (next == null || next == cursor || fresh.isEmpty()) return found
        cursor = next
    }
    return found
}

/** Keeps a draft on Bluesky; its id there. */
suspend fun XrpcClient.createDraft(draft: JsonObject): String = procedure("app.bsky.draft.createDraft", json("draft" to draft)).need("id")

suspend fun XrpcClient.updateDraft(id: String, draft: JsonObject) {
    procedure("app.bsky.draft.updateDraft", json("draft" to json("id" to id, "draft" to draft)))
}

suspend fun XrpcClient.deleteDraft(id: String) {
    procedure("app.bsky.draft.deleteDraft", json("id" to id))
}
