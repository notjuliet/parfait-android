package social.parfait.kit

import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Your own lists, as records in your repository: a list (its name, words, picture, kind), and one record per person on
 * it. Made, changed and thrown away, and people put on and taken off, as Bluesky's own app and the web do.
 */
object ListLimits {
    const val NAME = 64
    const val DESCRIPTION = 300

    /** What Bluesky holds a name to: 64 bytes, so fewer characters where one takes several (an accent, an emoji, Japanese). */
    private const val NAME_BYTES = 64

    /** Whether a name's short enough for Bluesky to keep. */
    fun takes(name: String): Boolean = Compose.trimmed(name).encodeToByteArray().size <= NAME_BYTES

    /** As much of a name as a list's takes: whole characters. */
    internal fun cut(name: String): String {
        var characters = Text.graphemes(Compose.trimmed(name))
        while (characters.sumOf { it.encodeToByteArray().size } > NAME_BYTES) characters = characters.dropLast(1)
        return Compose.trimmed(characters.joinToString(""))
    }
}

/** A list as it's written: its picture new, taken away, or as it was. */
data class ListDraft(
    val name: String,
    val description: String,
    /** For moderation (muting or blocking everyone on it), rather than reading. */
    val moderation: Boolean,
    val avatar: Picture = Picture.Unchanged,
) {
    /** Whether what's written fits: a name, and neither too long. */
    val fits: Boolean
        get() = Compose.trimmed(name).isNotEmpty() && ListLimits.takes(name) &&
            ProfileLimits.left(description, ListLimits.DESCRIPTION) >= 0
}

/** A picture as an edit leaves it: as it was, taken away, or new. */
sealed interface Picture {
    data object Unchanged : Picture
    data object Removed : Picture
    data class New(val image: PreparedImage) : Picture
}

/** A picture as it will be sent: within Bluesky's limits, and nothing of where or how it was taken, only its pixels. */
data class PreparedImage(val data: ByteArray, val mime: String, val width: Int, val height: Int) {
    override fun equals(other: Any?) = other is PreparedImage && data.contentEquals(other.data) && mime == other.mime && width == other.width && height == other.height
    override fun hashCode() = data.contentHashCode()
}

/** One of your lists, and whether someone's on it: their place on it if they are. */
data class ListMembership(val list: ListInfo, val item: String?) {
    val id: String get() = list.uri
}

/** A list changed somewhere else since it was read here. */
class ListChangedElsewhere : Exception("This list was just updated somewhere else. Saving again will replace that change with yours.")

/** A list deleted somewhere else since it was read here: nothing to save it over. */
class ListDeletedElsewhere : Exception("Couldn't save, because this list was deleted somewhere else.")

/** A starter pack changed somewhere else since it was read here. */
class PackChangedElsewhere : Exception("This starter pack was just updated somewhere else. Saving again will replace that change with yours.")

/** A starter pack deleted somewhere else since it was read here: nothing to save it over. */
class PackDeletedElsewhere : Exception("Couldn't save, because this starter pack was deleted somewhere else.")

/** Someone on a list, with their place on it: what's taken away to take them off. */
data class ListMember(val item: String, val who: ProfileBasic) {
    val id: String get() = item
}

/** Some words with their links, mentions and tags marked, as a post's are, for a record's description. */
internal suspend fun described(description: String, record: JsonObject): JsonObject {
    var kept = JsonObject(record - "description" - "descriptionFacets")
    val trimmed = Compose.trimmed(description)
    if (trimmed.isEmpty()) return kept
    val (text, facets) = Compose.richText(trimmed) { handle ->
        quietly { XrpcClient.guest.didOf(handle) }
    }
    kept = kept.with("description" to JsonPrimitive(text))
    return if (facets.isEmpty()) kept else kept.with("descriptionFacets" to JsonArray(facets.map { it.json }))
}


/** Makes a list; its address. */
suspend fun XrpcClient.createList(draft: ListDraft, did: String): String {
    var record = json(
        "\$type" to "app.bsky.graph.list", "name" to Compose.trimmed(draft.name),
        "purpose" to if (draft.moderation) "app.bsky.graph.defs#modlist" else "app.bsky.graph.defs#curatelist",
        "createdAt" to Instant.now().atproto,
    )
    record = described(draft.description, record)
    (draft.avatar as? Picture.New)?.let { record = record.with("avatar" to uploadBlob(it.image.data, it.image.mime).json) }
    return createRecord(did, "app.bsky.graph.list", record).uri
}

/** Changes a list's name, words or picture: its kind and when it was made kept, written only over the version just read. */
suspend fun XrpcClient.updateList(uri: String, draft: ListDraft, did: String) {
    val rkey = RecordAddress.parse(uri)?.rkey ?: throw IllegalArgumentException("not a record's address: $uri")
    val found = ownRecord("app.bsky.graph.list", rkey, did) ?: throw ListDeletedElsewhere()
    var record = found.value.with("name" to JsonPrimitive(Compose.trimmed(draft.name)))
    record = described(draft.description, record)
    record = when (val avatar = draft.avatar) {
        is Picture.New -> record.with("avatar" to uploadBlob(avatar.image.data, avatar.image.mime).json)
        Picture.Removed -> record.setting("avatar", null)
        Picture.Unchanged -> record
    }
    try {
        putOwnRecord("app.bsky.graph.list", rkey, did, record, found.cid)
    } catch (error: XrpcError) {
        if (error.error == "InvalidSwap") throw ListChangedElsewhere()
        throw error
    }
}

/**
 * Throws a list away: the people on it first (their places on it are records of yours too, and would be left behind),
 * then the list. Asked of the account's own server, which has them all at once.
 */
suspend fun XrpcClient.deleteList(uri: String, did: String) {
    deleteItems(uri, did)
    deleteRecord(uri)
}

/** Takes everyone off one of the account's lists, as many at once as Bluesky takes. */
internal suspend fun XrpcClient.deleteItems(list: String, did: String) {
    val items = mutableListOf<String>()
    var cursor: String? = null
    do {
        val page = query("com.atproto.repo.listRecords", "repo" to did, "collection" to "app.bsky.graph.listitem", "limit" to 100, "cursor" to cursor)
        val records = page.arr("records").lenient { it }
        items += records.filter { it.obj("value")?.str("list") == list }.mapNotNull { it.str("uri") }
        cursor = if (records.isEmpty()) null else page.str("cursor")
    } while (cursor != null)
    for (chunk in items.chunked(200)) {
        val writes = chunk.mapNotNull { RecordAddress.parse(it)?.rkey }.map {
            json("\$type" to "com.atproto.repo.applyWrites#delete", "collection" to "app.bsky.graph.listitem", "rkey" to it)
        }
        applyWrites(writes, did)
    }
}

/** Puts someone on a list; the address of their place on it. */
suspend fun XrpcClient.addToList(list: String, who: String, did: String): String = createRecord(
    did, "app.bsky.graph.listitem",
    json("\$type" to "app.bsky.graph.listitem", "subject" to who, "list" to list, "createdAt" to Instant.now().atproto),
).uri

/** Every list of the account's, each saying whether someone's on it. */
suspend fun XrpcClient.listsWith(who: String): List<ListMembership> {
    val found = mutableListOf<ListMembership>()
    var cursor: String? = null
    repeat(5) {
        val page = query(
            "app.bsky.graph.getListsWithMembership", "actor" to who, "limit" to 100, "cursor" to cursor, "purposes" to listOf("curatelist", "modlist"),
        )
        found += page.arr("listsWithMembership").lenient { ListMembership(ListInfo.read(it.needObject("list")), it.obj("listItem")?.str("uri")) }
        cursor = page.str("cursor") ?: return found
    }
    return found
}

/** A list as Bluesky shows it, by its address. */
suspend fun XrpcClient.listInfo(uri: String): ListInfo = ListInfo.read(query("app.bsky.graph.getList", "list" to uri, "limit" to 1).needObject("list"))

/** A page of who's on a list, each with their place on it, and where the next starts. */
suspend fun XrpcClient.listMembers(uri: String, cursor: String? = null, limit: Int = 50): Pair<List<ListMember>, String?> {
    val page = query("app.bsky.graph.getList", "list" to uri, "limit" to limit, "cursor" to cursor)
    val members = page.arr("items").lenient { ListMember(it.need("uri"), ProfileBasic.read(it.needObject("subject"))) }
    return members to if (members.isEmpty()) null else page.str("cursor")
}

/** Mutes everyone on a moderation list, or stops: kept privately by Bluesky, so asked of the AppView as the account. */
suspend fun XrpcClient.setListMuted(muted: Boolean, list: String) {
    procedure(if (muted) "app.bsky.graph.muteActorList" else "app.bsky.graph.unmuteActorList", json("list" to list))
}

/** Blocks everyone on a moderation list: a record of the account's, as a block of one person is. Its address, for taking it back. */
suspend fun XrpcClient.blockList(list: String, did: String): String = createRecord(
    did, "app.bsky.graph.listblock", json("\$type" to "app.bsky.graph.listblock", "subject" to list, "createdAt" to Instant.now().atproto),
).uri

// Starter packs

/**
 * Your own starter packs, as records in your repository, as Bluesky's own app makes them: the pack (its name, words and
 * up to three feeds) and the list of people behind it, a list of a kind kept for starter packs alone.
 */
object PackLimits {
    const val NAME = 50
    const val DESCRIPTION = 300
    const val PEOPLE = 150
    const val FEEDS = 3
}

/** A starter pack as it's written. */
data class PackDraft(val name: String, val description: String, val feeds: List<String>) {
    /** Whether what's written fits: a name, and neither too long, and few enough feeds. */
    val fits: Boolean
        get() = Compose.trimmed(name).isNotEmpty() && ProfileLimits.left(name, PackLimits.NAME) >= 0 &&
            ProfileLimits.left(description, PackLimits.DESCRIPTION) >= 0 && feeds.size <= PackLimits.FEEDS
}

private fun create(collection: String, rkey: String, value: JsonObject) = json(
    "\$type" to "com.atproto.repo.applyWrites#create", "collection" to collection, "rkey" to rkey,
    "value" to value.with("\$type" to JsonPrimitive(collection)),
)

/**
 * Makes a starter pack, the account in it to start with, as Bluesky's app does: its list, the account on the list, and
 * the pack, all in one write, so there's never half of one. Its address.
 */
suspend fun XrpcClient.createStarterPack(draft: PackDraft, did: String): String {
    val createdAt = Instant.now().atproto
    val listKey = RecordKey.tid()
    val packKey = RecordKey.tid()
    val list = "at://$did/app.bsky.graph.list/$listKey"
    val name = Compose.trimmed(draft.name)
    val pack = described(
        draft.description,
        json("name" to name, "list" to list, "createdAt" to createdAt, "feeds" to draft.feeds.map { json("uri" to it) }),
    )
    applyWrites(
        listOf(
            create("app.bsky.graph.list", listKey, json("name" to ListLimits.cut(name), "purpose" to "app.bsky.graph.defs#referencelist", "createdAt" to createdAt)),
            create("app.bsky.graph.listitem", RecordKey.tid(), json("subject" to did, "list" to list, "createdAt" to createdAt)),
            create("app.bsky.graph.starterpack", packKey, pack),
        ),
        did,
    )
    return "at://$did/app.bsky.graph.starterpack/$packKey"
}

/** Changes a starter pack's name, words or feeds, and its list's name with it; written over the version just read. */
suspend fun XrpcClient.updateStarterPack(uri: String, draft: PackDraft, did: String) {
    val rkey = RecordAddress.parse(uri)?.rkey ?: throw IllegalArgumentException("not a record's address: $uri")
    val found = ownRecord("app.bsky.graph.starterpack", rkey, did) ?: throw PackDeletedElsewhere()
    val name = Compose.trimmed(draft.name)
    val record = described(
        draft.description,
        found.value.with("name" to JsonPrimitive(name), "feeds" to JsonArray(draft.feeds.map { json("uri" to it) })),
    )
    try {
        putOwnRecord("app.bsky.graph.starterpack", rkey, did, record, found.cid)
    } catch (error: XrpcError) {
        if (error.error == "InvalidSwap") throw PackChangedElsewhere()
        throw error
    }
    // Its list keeps its name, as Bluesky's app does: only the pack shows it, but it's tidier.
    val list = record.str("list") ?: return
    if (!list.startsWith("at://$did/")) return
    val listKey = RecordAddress.parse(list)?.rkey ?: return
    quietly {
        val listRecord = ownRecord("app.bsky.graph.list", listKey, did) ?: return
        putOwnRecord("app.bsky.graph.list", listKey, did, listRecord.value.with("name" to JsonPrimitive(ListLimits.cut(name))), listRecord.cid)
    }
}

/** Throws a starter pack away: the pack first, so nobody's shown one with its people missing, then the people's places on its list, then the list. */
suspend fun XrpcClient.deleteStarterPack(uri: String, list: String?, did: String) {
    deleteRecord(uri)
    if (list == null || !list.startsWith("at://$did/")) return
    // Tried again once if the server stumbles, so a hiccup doesn't leave the list behind.
    try {
        deleteItems(list, did)
        deleteRecord(list)
    } catch (_: Exception) {
        delay(1000)
        deleteItems(list, did)
        deleteRecord(list)
    }
}
