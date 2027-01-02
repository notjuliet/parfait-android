package social.parfait.kit

import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Somewhere small things are kept between launches, by key: the app's own preferences on a phone. */
interface Keeping {
    fun get(key: String): String?
    fun set(key: String, value: String)
}

/** What each labeler an account subscribes to says its own labels mean, as last read: kept, for when it can't be read again. */
@Serializable
internal data class LabelerDescriptions(val byLabeler: Map<String, Policy> = emptyMap()) {
    @Serializable
    data class Policy(val values: List<String>, val described: List<LabelDefinition.Described>, val service: Reporting.Service? = null)

    companion object {
        fun key(account: String) = "labelerDescriptions.$account"

        /** What an account's labelers last said; nothing if they've never been asked. */
        fun last(account: String, kept: Keeping): LabelerDescriptions =
            kept.get(key(account))?.let { runCatching { ParfaitJson.decodeFromString(serializer(), it) }.getOrNull() } ?: LabelerDescriptions()
    }
}

/** An account's Bluesky preferences, as far as parfait reads them. */
data class AccountPreferences(
    /** Every saved feed and list, pinned or not, in order. */
    val savedItems: List<SavedItem>,
    /** The moderation services subscribed to besides Bluesky's, by DID. */
    val labelers: List<String>,
    /** How content is to be shown: label settings, muted words, hidden posts. */
    val moderation: ModerationPreferences,
    /** What the account's Following leaves out, as Bluesky's app keeps it. */
    val homeView: HomeView,
    /** The order a thread's replies come in: Top until chosen. */
    val replySort: ReplySort,
    /** Who may reply to and quote a new post, unless chosen for it. */
    val defaultInteraction: PostInteraction,
) {
    data class SavedItem(val type: String, val value: String?, val pinned: Boolean)

    companion object {
        fun read(body: JsonObject): AccountPreferences {
            var current: List<SavedItem>? = null
            var older: List<SavedItem>? = null
            var subscribed = listOf<String>()
            var adult = false
            val global = mutableMapOf<String, LabelPreference>()
            val byLabeler = mutableMapOf<String, MutableMap<String, LabelPreference>>()
            var words = listOf<KeywordFilter>()
            var hidden = listOf<String>()
            var home = HomeView()
            var replySort = ReplySort.TOP
            var interaction = PostInteraction.ANYONE
            for (element in body.arr("preferences") ?: throw Malformed("preferences")) {
                val fields = element.asObject() ?: continue
                when (fields.lexiconType) {
                    "app.bsky.actor.defs#savedFeedsPrefV2" ->
                        current = fields.arr("items")?.lenient { SavedItem(it.need("type"), it.str("value"), it.bool("pinned") ?: throw Malformed("pinned")) }
                    "app.bsky.actor.defs#savedFeedsPref" -> {
                        // Accounts that never moved to the newer format: lists of feed addresses, plus the timeline.
                        val pinned = fields.strings("pinned") ?: emptyList()
                        val saved = fields.strings("saved") ?: emptyList()
                        older = listOf(SavedItem("timeline", "following", true)) + saved.map { SavedItem("feed", it, it in pinned) }
                    }
                    "app.bsky.actor.defs#feedViewPref" -> if (fields.str("feed") == "home") {
                        home = HomeView(fields.bool("hideReplies") ?: false, fields.bool("hideReposts") ?: false, fields.bool("hideQuotePosts") ?: false)
                    }
                    "app.bsky.actor.defs#postInteractionSettingsPref" -> {
                        val allow = fields.arr("threadgateAllowRules")
                        val embedding = fields.arr("postgateEmbeddingRules")
                        interaction = PostInteraction(
                            allow = allow?.let { PostInteraction.ReplyRule.read(it) },
                            quotes = embedding.lenient { it.str("\$type") }.none { it == PostInteraction.DISABLE_QUOTES },
                        )
                    }
                    "app.bsky.actor.defs#threadViewPref" -> replySort = ReplySort.of(fields.str("sort"))
                    "app.bsky.actor.defs#adultContentPref" -> adult = fields.bool("enabled") ?: false
                    "app.bsky.actor.defs#contentLabelPref" -> {
                        val label = fields.str("label") ?: continue
                        val visibility = fields.str("visibility") ?: continue
                        // Anything but hiding or warning is showing it as it is.
                        val chosen = LabelPreference.of(visibility) ?: LabelPreference.IGNORE
                        val labeler = fields.str("labelerDid")
                        if (labeler != null) byLabeler.getOrPut(labeler) { mutableMapOf() }[label] = chosen else global[label] = chosen
                    }
                    "app.bsky.actor.defs#mutedWordsPref" -> words = fields.arr("items").lenient(KeywordFilter.Preference::read).map(::KeywordFilter)
                    "app.bsky.actor.defs#hiddenPostsPref" -> hidden = fields.strings("items") ?: emptyList()
                    "app.bsky.actor.defs#labelersPref" -> subscribed = fields.arr("labelers").lenient { it.need("did") }
                }
            }
            // Chosen long enough ago to be kept only under its older name.
            for ((label, name) in olderLabels) if (label !in global) global[name]?.let { global[label] = it }
            // Each subscribed service counts, with or without settings for its labels; one no longer subscribed to
            // doesn't, whatever settings are left from before. Bluesky's own always does.
            val counted = (listOf(Bluesky.LABELER) + subscribed).associateWith { byLabeler[it]?.toMap() ?: emptyMap() }
            return AccountPreferences(
                savedItems = current ?: older ?: emptyList(),
                labelers = subscribed,
                moderation = ModerationPreferences(adult, global, counted, words, hidden),
                homeView = home,
                replySort = replySort,
                defaultInteraction = interaction,
            )
        }
    }
}

/** An account's Bluesky preferences, read once: its pinned feeds and how it wants content shown both come from them. */
suspend fun XrpcClient.preferences(): AccountPreferences = AccountPreferences.read(preferencesAsKept())

/** The same as Bluesky keeps them, to be kept here for the next launch. */
suspend fun XrpcClient.preferencesAsKept(): JsonObject = query("app.bsky.actor.getPreferences")

/**
 * The feeds and lists pinned in an account's preferences, in their order there, with their names and pictures.
 * @param had Those known from before: a list that can't be read just now stays as it was there, rather than going from the
 *   tabs as if it had been deleted.
 */
suspend fun XrpcClient.pinnedFeeds(preferences: AccountPreferences, had: List<PinnedFeed> = emptyList()): List<PinnedFeed> = coroutineScope {
    val pinned = preferences.savedItems.filter { it.pinned }
    val feedUris = pinned.filter { it.type == "feed" }.mapNotNull { it.value }
    val generators = async {
        if (feedUris.isEmpty()) emptyList() else query("app.bsky.feed.getFeedGenerators", "feeds" to feedUris).arr("feeds").lenient(FeedInfo::read)
    }
    // Lists can only be looked up one at a time; one since deleted is left out.
    val lists = pinned.filter { it.type == "list" }.mapNotNull { it.value }.map { uri ->
        async {
            val route = Route.FeedList(uri)
            try {
                listInfo(uri).let { PinnedFeed(route, it.name, it.avatar) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (error is XrpcError && error.isGone) null else had.firstOrNull { it.route == route }
            }
        }
    }.awaitAll().filterNotNull()
    val views = generators.await()
    val feeds = pinned.mapNotNull { item ->
        when (item.type) {
            "timeline" -> PinnedFeed.FOLLOWING
            "feed" -> views.firstOrNull { it.uri == item.value }?.let { PinnedFeed(Route.Feed(it.uri), it.displayName, it.avatar) }
            "list" -> item.value?.let { uri -> lists.firstOrNull { it.route == Route.FeedList(uri) } }
            else -> null
        }
    }
    feeds.ifEmpty { listOf(PinnedFeed.FOLLOWING) }
}

/**
 * How an account wants content shown, with what each moderation service it subscribes to means by its labels. If
 * the services can't be asked, what they said last time stands in, and the options say it's stale.
 */
suspend fun XrpcClient.moderation(preferences: AccountPreferences, viewer: String, kept: Keeping): ModerationOptions {
    var stale = false
    val described = runCatching {
        val services = query("app.bsky.labeler.getServices", "dids" to preferences.moderators, "detailed" to true)
        // Only the detailed view of a service has its policies: any other is left out.
        val read = services.arr("views").lenient { view ->
            val creator = view.needObject("creator")
            val policies = view.needObject("policies")
            creator.need("did") to LabelerDescriptions.Policy(
                values = policies.strings("labelValues") ?: emptyList(),
                described = policies.arr("labelValueDefinitions").lenient(LabelDefinition.Described::read),
                service = Reporting.Service(
                    did = creator.need("did"),
                    name = creator.str("displayName")?.takeIf { it.isNotEmpty() } ?: creator.str("handle") ?: creator.need("did"),
                    avatar = creator.str("avatar"),
                    subjectTypes = view.strings("subjectTypes"),
                    subjectCollections = view.strings("subjectCollections"),
                    reasonTypes = view.strings("reasonTypes"),
                ),
            )
        }.toMap()
        LabelerDescriptions(read).also { kept.set(LabelerDescriptions.key(viewer), ParfaitJson.encodeToString(LabelerDescriptions.serializer(), it)) }
    }.getOrElse {
        stale = true
        LabelerDescriptions.last(viewer, kept)
    }
    return preferences.options(viewer, described, stale)
}

/** The same with nothing asked, by what each service last said: for an account's first posts not to wait on it, nor go without. */
fun AccountPreferences.moderationAsKept(viewer: String, kept: Keeping): ModerationOptions = options(viewer, LabelerDescriptions.last(viewer, kept))

/** The moderation services that count for an account: Bluesky's, and those it subscribes to. */
private val AccountPreferences.moderators: List<String> get() = listOf(Bluesky.LABELER) + labelers.filter { it != Bluesky.LABELER }

private fun AccountPreferences.options(viewer: String, described: LabelerDescriptions, stale: Boolean = false): ModerationOptions {
    val definitions = mutableMapOf<String, Map<String, LabelDefinition>>()
    val services = mutableListOf<Reporting.Service>()
    for (did in moderators) {
        val policy = described.byLabeler[did] ?: continue
        definitions[did] = LabelDefinition.definitions(policy.values, policy.described)
        policy.service?.let(services::add)
    }
    return ModerationOptions(viewer, moderation, definitions, services, stale)
}

/** Whose turn it is to change each account's preferences, by DID. */
private val preferenceTurns = ConcurrentHashMap<String, Mutex>()

/**
 * Changes an account's preferences on its own server: read as they are now, changed, and written back whole, what
 * this app doesn't know of sent back just as it came. One change at a time for an account: two together would each write
 * back what they'd read, and the last undo the other.
 */
suspend fun XrpcClient.changePreferences(change: (MutableList<JsonObject>) -> Unit) {
    val account = (transport as? OAuthSession)?.did ?: ""
    preferenceTurns.getOrPut(account) { Mutex() }.withLock {
        val preferences = readPreferences().toMutableList()
        change(preferences)
        // A sign-in that covers them whoever they're for says nothing of that: they're the server's own to keep, and one set up
        // with another AppView than Bluesky's, told they're Bluesky's, would pass them on there instead. One from before parfait
        // asked for that covers Bluesky's alone, so they're named as such: some servers (Tranquil) take one that doesn't say as
        // meant for themselves, and refuse it.
        XrpcClient(transport, if (mayKeepPreferences(transport.allowed)) null else Bluesky.APP_VIEW_PROXY)
            .procedure("app.bsky.actor.putPreferences", json("preferences" to preferences))
    }
}

/**
 * Whether a sign-in covers an account's preferences on any server: one made with full access, or that asked for them whoever
 * they're for. One from before parfait did can't read them on a server set up with another AppView than Bluesky's.
 */
fun mayKeepPreferences(allowed: String?): Boolean = allowed.orEmpty().split(" ").any {
    it == "transition:generic" || it.startsWith("rpc") && "app.bsky.actor.putPreferences" in it && anyService.containsMatchIn(it)
}

private val anyService = Regex("[?&]aud=(\\*|%2A)(&|$)")

private fun MutableList<JsonObject>.replaceOrAdd(found: (JsonObject) -> Boolean, make: (JsonObject?) -> JsonObject) {
    val at = indexOfFirst(found)
    if (at >= 0) this[at] = make(this[at]) else add(make(null))
}

/** Keeps an account's Following settings among its preferences; the rest sent back as they came. */
suspend fun XrpcClient.saveHomeView(view: HomeView) = changePreferences { preferences ->
    preferences.replaceOrAdd({ it.lexiconType == "app.bsky.actor.defs#feedViewPref" && it.str("feed") == "home" }) { old ->
        (old ?: json("\$type" to "app.bsky.actor.defs#feedViewPref", "feed" to "home")).with(
            "hideReplies" to JsonPrimitive(view.hideReplies), "hideReposts" to JsonPrimitive(view.hideReposts),
            "hideQuotePosts" to JsonPrimitive(view.hideQuotePosts),
        )
    }
}

/** Keeps the order a thread's replies come in, as Bluesky's app keeps it. */
suspend fun XrpcClient.saveReplySort(sort: ReplySort) = changePreferences { preferences ->
    val type = "app.bsky.actor.defs#threadViewPref"
    preferences.replaceOrAdd({ it.lexiconType == type }) { old -> (old ?: json("\$type" to type)).with("sort" to JsonPrimitive(sort.preference)) }
}

/** Hides a post from the account's own view, or shows it again: in its Bluesky preferences. */
suspend fun XrpcClient.hidePost(uri: String, hidden: Boolean) = changePreferences { preferences ->
    val type = "app.bsky.actor.defs#hiddenPostsPref"
    preferences.replaceOrAdd({ it.lexiconType == type }) { old ->
        val items = (old?.strings("items") ?: emptyList()).filter { it != uri } + if (hidden) listOf(uri) else emptyList()
        json("\$type" to type, "items" to items)
    }
}

/**
 * The saved feeds' items, changed: in the newer form, made from the older if that's all there is.
 */
private suspend fun XrpcClient.changeSaved(change: (MutableList<JsonObject>) -> Unit) = changePreferences { preferences ->
    val type = "app.bsky.actor.defs#savedFeedsPrefV2"
    val at = preferences.indexOfFirst { it.lexiconType == type }
    val items: MutableList<JsonObject> = if (at >= 0) {
        preferences[at].arr("items")?.mapNotNull { it.asObject() }?.toMutableList() ?: mutableListOf()
    } else {
        // Never moved to the newer form: Following, then the older one's feeds.
        val older = preferences.firstOrNull { it.lexiconType == "app.bsky.actor.defs#savedFeedsPref" }
        val oldPinned = older?.strings("pinned") ?: emptyList()
        (listOf(json("type" to "timeline", "value" to "following", "pinned" to true, "id" to RecordKey.tid())) +
            (older?.strings("saved") ?: emptyList()).map { json("type" to "feed", "value" to it, "pinned" to (it in oldPinned), "id" to RecordKey.tid()) })
            .toMutableList()
    }
    change(items)
    val pref = json("\$type" to type, "items" to items)
    if (at >= 0) preferences[at] = pref else preferences += pref
}

/** Pins a feed or list among an account's feeds, saving it if it isn't, or unpins it, keeping it saved. `type` is "feed", "list" or "timeline". */
suspend fun XrpcClient.setPinned(type: String, uri: String?, pinned: Boolean) = changeSaved { items ->
    val same = items.indexOfFirst { it.str("type") == type && (type == "timeline" || it.str("value") == uri) }
    if (same >= 0) items[same] = items[same].with("pinned" to JsonPrimitive(pinned))
    else if (pinned) items += json("type" to type, "value" to (uri ?: "following"), "pinned" to true, "id" to RecordKey.tid())
}

/**
 * Puts an account's pinned feeds in the order given, as its tabs now have them, so Bluesky's own app shows the same order.
 * Only the pinned ones move, among the places they already held: what's saved but not pinned stays exactly where it was,
 * as on the web.
 */
suspend fun XrpcClient.setPinnedOrder(routes: List<Route>) = changeSaved { items ->
    val next = SavedOrder.pinned(items, routes)
    items.clear()
    items += next
}

/** Saved feeds' items reordered. */
internal object SavedOrder {
    /**
     * The pinned items among `items` put in the order of `routes`, in the slots pinned items held; one not among `routes`
     * keeps its slot, and the rest stay as they were.
     */
    fun pinned(items: List<JsonObject>, routes: List<Route>): List<JsonObject> {
        val keys = routes.mapNotNull { it.savedAs }
        fun place(item: JsonObject): Int? {
            val type = item.str("type")
            if (item.bool("pinned") != true || type == null) return null
            return keys.indexOfFirst { (kind, value) -> kind == type && (type == "timeline" || value == item.str("value")) }.takeIf { it >= 0 }
        }
        val slots = items.indices.filter { place(items[it]) != null }
        val sorted = slots.map { items[it] }.sortedBy { place(it) }
        val next = items.toMutableList()
        for ((slot, item) in slots.zip(sorted)) next[slot] = item
        return next
    }
}

/** Takes a feed or list out of an account's saved ones, and its pin with it. */
suspend fun XrpcClient.unsave(type: String, uri: String) = changeSaved { items ->
    items.removeAll { it.str("type") == type && it.str("value") == uri }
}

/** A feed or list an account has saved, with whether it's pinned: Following among them. */
sealed interface SavedFeed {
    val pinned: Boolean
    val id: String

    data class Following(override val pinned: Boolean) : SavedFeed {
        override val id get() = "following"
    }

    data class Feed(val feed: FeedInfo, override val pinned: Boolean) : SavedFeed {
        override val id get() = feed.uri
    }

    data class OfList(val list: ListInfo, override val pinned: Boolean) : SavedFeed {
        override val id get() = list.uri
    }
}

/**
 * Every feed and list an account has saved, in its order, each as Bluesky shows it, with Following first if it
 * isn't among them: it can always be pinned back. One since deleted is left out.
 */
suspend fun XrpcClient.savedFeeds(preferences: AccountPreferences): List<SavedFeed> = coroutineScope {
    val items = preferences.savedItems
    val feedUris = items.filter { it.type == "feed" }.mapNotNull { it.value }
    val generators = async {
        if (feedUris.isEmpty()) emptyList() else query("app.bsky.feed.getFeedGenerators", "feeds" to feedUris).arr("feeds").lenient(FeedInfo::read)
    }
    val lists = items.filter { it.type == "list" }.mapNotNull { it.value }.map { uri ->
        async { runCatching { ListInfo.read(query("app.bsky.graph.getList", "list" to uri, "limit" to 1).needObject("list")) }.getOrNull() }
    }.awaitAll().filterNotNull()
    val feeds = generators.await()
    val saved = items.mapNotNull { item ->
        when (item.type) {
            "timeline" -> SavedFeed.Following(item.pinned)
            "feed" -> feeds.firstOrNull { it.uri == item.value }?.let { SavedFeed.Feed(it, item.pinned) }
            "list" -> lists.firstOrNull { it.uri == item.value }?.let { SavedFeed.OfList(it, item.pinned) }
            else -> null
        }
    }
    if (saved.any { it is SavedFeed.Following }) saved else listOf(SavedFeed.Following(false)) + saved
}

// Content settings

/** A word or tag muted, as preferences keep it: where it's looked for, from whom, until when. */
data class MutedWord(
    val id: String = RecordKey.tid(),
    val value: String,
    /** Looked for in text as well as tags, or in tags only. */
    val inText: Boolean = true,
    /** Not looked for in posts by people followed. */
    val excludesFollowing: Boolean = false,
    val expiresAt: Instant? = null,
) {
    val stored: JsonObject
        get() = json(
            "id" to id, "value" to value, "targets" to if (inText) listOf("content", "tag") else listOf("tag"),
            "actorTarget" to if (excludesFollowing) "exclude-following" else "all",
            "expiresAt" to expiresAt?.atproto,
        )

    companion object {
        fun read(stored: JsonObject): MutedWord? {
            val value = stored.str("value") ?: return null
            return MutedWord(
                id = stored.str("id") ?: RecordKey.tid(),
                value = value,
                inText = "content" in (stored.strings("targets") ?: listOf("content")),
                excludesFollowing = stored.str("actorTarget") == "exclude-following",
                expiresAt = stored.date("expiresAt"),
            )
        }
    }
}

/** The preferences as they are, read only. */
suspend fun XrpcClient.readPreferences(): List<JsonObject> =
    query("app.bsky.actor.getPreferences").arr("preferences")?.mapNotNull { it.asObject() }
        ?: throw XrpcError(200, null, "Couldn't load your settings from your hosting provider.")

/** The account's muted words, read fresh from its preferences, as kept. */
suspend fun XrpcClient.mutedWords(): List<MutedWord> =
    readPreferences().firstOrNull { it.lexiconType == "app.bsky.actor.defs#mutedWordsPref" }?.arr("items")
        ?.mapNotNull { it.asObject()?.let(MutedWord::read) } ?: emptyList()

/** Mutes a word, first among those the account has now: any muted elsewhere since they were last read stay. */
suspend fun XrpcClient.mute(word: MutedWord) = changeMutedWords { items -> listOf(word.stored) + items }

/** Takes a muted word away, the others as they are. */
suspend fun XrpcClient.unmute(word: MutedWord) = changeMutedWords { items ->
    items.filterNot { item ->
        // One kept without an id (an older app's) is known by what it says.
        val id = item.asObject()?.str("id")
        if (id != null) id == word.id else item.asObject()?.str("value") == word.value
    }
}

private suspend fun XrpcClient.changeMutedWords(change: (List<JsonElement>) -> List<JsonElement>) = changePreferences { preferences ->
    val type = "app.bsky.actor.defs#mutedWordsPref"
    preferences.replaceOrAdd({ it.lexiconType == type }) { old ->
        val pref = old ?: json("\$type" to type)
        pref.with("items" to JsonArray(change(pref.arr("items") ?: emptyList())))
    }
}

/** Whether adult content may be shown at all. */
suspend fun XrpcClient.setAdultContent(enabled: Boolean) = changePreferences { preferences ->
    val type = "app.bsky.actor.defs#adultContentPref"
    preferences.replaceOrAdd({ it.lexiconType == type }) { json("\$type" to type, "enabled" to enabled) }
}

/** What Bluesky used to call its own kinds of label: an account from then may still have choices kept under these. */
private val olderLabels = mapOf("porn" to "nsfw", "sexual" to "suggestive", "graphic-media" to "gore")

/** How a label is shown: one of Bluesky's own kinds, whoever applies it; or, with a labeler named, that labeler's label. */
suspend fun XrpcClient.setVisibility(visibility: LabelPreference, label: String, labeler: String? = null) = changePreferences { preferences ->
    val type = "app.bsky.actor.defs#contentLabelPref"
    // Kept under its older name too, that's changed with it: Bluesky's own app goes by the older one where there is one.
    val older = olderLabels[label]?.takeIf { labeler == null }
    val at = preferences.indexOfFirst { older != null && it.lexiconType == type && it.str("label") == older && it.str("labelerDid") == null }
    if (at >= 0) preferences[at] = preferences[at].with("visibility" to JsonPrimitive(visibility.rawValue))
    preferences.replaceOrAdd({ it.lexiconType == type && it.str("label") == label && it.str("labelerDid") == labeler }) {
        json("\$type" to type, "label" to label, "visibility" to visibility.rawValue, "labelerDid" to labeler)
    }
}

/** Subscribes to a labeler, so its labels count, or stops. Its labels' settings stay, for subscribing again. */
suspend fun XrpcClient.setLabeler(labeler: String, subscribed: Boolean) = changePreferences { preferences ->
    val type = "app.bsky.actor.defs#labelersPref"
    preferences.replaceOrAdd({ it.lexiconType == type }) { old ->
        val pref = old ?: json("\$type" to type)
        val labelers = (pref.arr("labelers")?.mapNotNull { it.asObject() } ?: emptyList()).filter { it.str("did") != labeler } +
            if (subscribed) listOf(json("did" to labeler)) else emptyList()
        pref.with("labelers" to JsonArray(labelers))
    }
}

/** Makes a choice of who may reply and quote the account's default for new posts, where Bluesky's app reads it too. */
suspend fun XrpcClient.saveDefaultInteraction(interaction: PostInteraction) = changePreferences { preferences ->
    val type = "app.bsky.actor.defs#postInteractionSettingsPref"
    preferences.removeAll { it.lexiconType == type }
    preferences += json(
        "\$type" to type,
        "postgateEmbeddingRules" to if (interaction.quotes) emptyList<JsonElement>() else listOf(json("\$type" to PostInteraction.DISABLE_QUOTES)),
        "threadgateAllowRules" to interaction.allow?.let { allow -> JsonArray(allow.map { it.record }) },
    )
}
