package social.parfait.kit

import java.util.UUID
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder

/**
 * People around an account: who follows it, who it follows, and, of those who follow it, the ones the account looking
 * follows; the account's own muted and blocked; and who's on a list, or in a starter pack, by the list's address.
 */
@Serializable
enum class PeopleKind {
    @SerialName("followers") FOLLOWERS,
    @SerialName("following") FOLLOWING,
    @SerialName("known") KNOWN,
    @SerialName("muted") MUTED,
    @SerialName("blocked") BLOCKED,
    @SerialName("members") MEMBERS,
}

/** The parts the account's settings are in, each a page of its own, as on the web. */
@Serializable
enum class SettingsSection(val title: String) {
    @SerialName("appearance") APPEARANCE("Appearance"),
    @SerialName("languages") LANGUAGES("Languages"),
    @SerialName("accessibility") ACCESSIBILITY("Accessibility"),
    @SerialName("following") FOLLOWING("Following feed"),
    @SerialName("notifications") NOTIFICATIONS("Notifications"),
    @SerialName("chat") CHAT("Chat"),
    @SerialName("moderation") MODERATION("Moderation"),

    /** Bluesky's word on the account's reports: only listed when the account can read it. */
    @SerialName("reports") REPORTS("Reports and appeals"),

    /** Opened from Moderation. */
    @SerialName("contentFilters") CONTENT_FILTERS("Content filters"),
    @SerialName("labelers") LABELERS("Labelers"),
    @SerialName("mutedWords") MUTED_WORDS("Muted words and tags"),
    @SerialName("moderationLists") MODERATION_LISTS("Moderation lists"),

    /** Opened from Notifications. */
    @SerialName("postSubscriptions") POST_SUBSCRIPTIONS("People you're notified about");

    companion object {
        /** Those listed in Settings itself, in order; the rest are opened from one of them. */
        val listed = listOf(APPEARANCE, LANGUAGES, ACCESSIBILITY, FOLLOWING, NOTIFICATIONS, CHAT, MODERATION)
    }
}

/** What a page shows, as tabs keep it: enough to open it again after a restart. */
@Serializable
sealed interface Route {
    /** The account's Following. */
    @Serializable @SerialName("following") data object Following : Route

    /** A custom feed, by its address. */
    @Serializable @SerialName("feed") data class Feed(val uri: String) : Route

    /** A list's posts, by the list's address. */
    @Serializable @SerialName("list") data class FeedList(val uri: String) : Route

    /** A post and the conversation around it, by the post's address. */
    @Serializable @SerialName("thread") data class Thread(val uri: String) : Route

    /** A thread its author wrote as one, read as one, by its first post's address. */
    @Serializable @SerialName("reader") data class Reader(val uri: String) : Route

    /** A post's versions, once it's been edited, by its address. */
    @Serializable @SerialName("editHistory") data class EditHistory(val uri: String) : Route

    /** Someone's profile, by DID or handle. */
    @Serializable @SerialName("profile") data class Profile(val actor: String) : Route

    /** Retired: kept so tab lists saved by an older version still read (see [TabList.dropRetired]). */
    @Serializable @SerialName("drafts") data object Drafts : Route

    /** What's happened to the account: replies, likes, follows. */
    @Serializable @SerialName("notifications") data object Notifications : Route

    /** The people around someone: who follows them, or who they follow. */
    @Serializable @SerialName("people") data class People(val actor: String, val kind: PeopleKind) : Route

    @Serializable @SerialName("settings") data object Settings : Route
    @Serializable @SerialName("settingsSection") data class SettingsPart(val section: SettingsSection) : Route
    @Serializable @SerialName("chats") data object Chats : Route
    @Serializable @SerialName("conversation") data class Conversation(val id: String) : Route

    /** A search, by what it starts out looking for: nothing, or a tag that was tapped. */
    @Serializable @SerialName("search") data class Search(val query: String) : Route
    @Serializable @SerialName("starterPack") data class StarterPack(val uri: String) : Route

    /** What the account has kept: bookmarks, likes, and its saved feeds. */
    @Serializable @SerialName("saved") data object Saved : Route
}

/** A page in a tab: where it is, and what it's called in the bar and the list of tabs. */
@Serializable
data class Page(
    /** Its own, so the same place can be in a tab's history twice. */
    val id: String,
    /** Where it is. It can move on in place: a search, to what it's now looking for. */
    val route: Route,
    val title: String,
    /** A picture that stands for it: a feed's, or a post's author's. */
    val image: String? = null,
) {
    constructor(route: Route, title: String, image: String? = null) : this(UUID.randomUUID().toString(), route, title, image)

    /** Itself by its name now, if it's one parfait names. */
    internal val named: Page
        get() = when (route) {
            Route.Chats -> copy(title = "Chat")
            is Route.SettingsPart -> copy(title = route.section.title)
            else -> this
        }
}

/**
 * How a feed or list that can be pinned is named among an account's saved ones: its kind ("timeline", "feed" or "list")
 * and its address, Following having none.
 */
val Route.savedAs: Pair<String, String?>?
    get() = when (this) {
        Route.Following -> "timeline" to null
        is Route.Feed -> "feed" to uri
        is Route.FeedList -> "list" to uri
        else -> null
    }

/** A feed an account keeps pinned, as its preferences have it: a tab that's always there. */
data class PinnedFeed(val route: Route, val title: String, val image: String? = null) {
    companion object {
        val FOLLOWING = PinnedFeed(Route.Following, "Following")
        val DISCOVER = PinnedFeed(Route.Feed(Bluesky.DISCOVER_FEED), "Discover")
    }
}

/** A place with its own history: a first page, and the pages opened over it. It belongs to one account. */
@Serializable
data class Tab(
    val id: String,
    /** The account it's seen as, by DID, or [TabList.GUEST]. */
    val account: String,
    /** One of the account's pinned feeds: never closed, kept in its preferences' order. */
    val pinned: Boolean,
    val root: Page,
    /** The pages opened over the first, oldest first. */
    val path: List<Page> = emptyList(),
    /** Which of the account's places it is, if it's one. */
    val place: Place? = null,
    /** The tab it was opened from, where that's gone back to (see [TabList.openedFrom]). */
    val from: String? = null,
) {
    /**
     * One of an account's places, as on the web: opened from its own button (its picture, the bell, chats, Saved,
     * the gear), never listed among the tabs nor opened inside one, kept as it was left.
     */
    @Serializable
    enum class Place { @SerialName("profile") PROFILE, @SerialName("notifications") NOTIFICATIONS, @SerialName("chats") CHATS, @SerialName("saved") SAVED, @SerialName("settings") SETTINGS }

    /** The page in front. */
    val current: Page get() = path.lastOrNull() ?: root
}

/**
 * Navigation is built on tabs, as on the web and on iOS: each account's pinned feeds, always there, then the tabs
 * opened as it, which can be closed. One is in front.
 */
@Serializable
class TabList(
    @Serializable(with = KeptTabs::class) private var tabsHeld: List<Tab> = emptyList(),
    private var activeHeld: String? = null,
    /** Tab ids, most recently in front first: where closing a tab goes back to. */
    private var recentHeld: List<String> = emptyList(),
    private var besideHeld: String? = null,
    private var frontSideHeld: Side? = null,
    private var splitHeld: Boolean? = null,
) {
    val tabs: List<Tab> get() = tabsHeld
    val active: String? get() = activeHeld
    val recent: List<String> get() = recentHeld

    /** The tab shown beside the one in front, where there's room for two. */
    val beside: String? get() = besideHeld

    /** Which side the tab in front is on when two are shown; the leading one unless said. */
    val frontSide: Side? get() = frontSideHeld

    /** Whether two are shown side by side where there's room: only once asked for. */
    val split: Boolean? get() = splitHeld

    /** One of the two places a tab is shown when there's room for two side by side. */
    @Serializable
    enum class Side {
        @SerialName("leading") LEADING, @SerialName("trailing") TRAILING;

        val other: Side get() = if (this == LEADING) TRAILING else LEADING
    }

    fun copy(): TabList = TabList(tabsHeld, activeHeld, recentHeld, besideHeld, frontSideHeld, splitHeld)

    override fun equals(other: Any?): Boolean = other is TabList && tabsHeld == other.tabsHeld && activeHeld == other.activeHeld &&
        recentHeld == other.recentHeld && besideHeld == other.besideHeld && frontSideHeld == other.frontSideHeld && splitHeld == other.splitHeld

    override fun hashCode(): Int = listOf(tabsHeld, activeHeld, recentHeld, besideHeld, frontSideHeld, splitHeld).hashCode()

    val activeTab: Tab? get() = tab(active)

    fun tab(id: String?): Tab? = tabsHeld.firstOrNull { it.id == id }

    private fun update(id: String, change: (Tab) -> Tab) {
        tabsHeld = tabsHeld.map { if (it.id == id) change(it) else it }
    }

    private fun insertAfterAccount(tab: Tab, account: String) {
        val last = tabsHeld.indexOfLast { it.account == account }
        val at = if (last >= 0) last + 1 else tabsHeld.size
        tabsHeld = tabsHeld.toMutableList().apply { add(at, tab) }
    }

    /** An account's tabs as they're listed and swiped through: its feeds, then those opened as it. Its places aren't among them. */
    fun ordered(account: String): List<Tab> {
        val own = tabsHeld.filter { it.account == account && it.place == null }
        return own.filter { it.pinned } + own.filter { !it.pinned }
    }

    /** One of the account's places, if it's been opened. */
    fun place(place: Tab.Place, account: String): Tab? = tabsHeld.firstOrNull { it.account == account && it.place == place }

    /** Brings one of the account's places to the front, as it was left, made the first time on the page given. */
    fun openPlace(place: Tab.Place, page: Page, account: String): String {
        place(place, account)?.let { open ->
            activate(open.id)
            return open.id
        }
        val tab = Tab(UUID.randomUUID().toString(), account, pinned = false, root = page, place = place)
        insertAfterAccount(tab, account)
        activate(tab.id)
        return tab.id
    }

    /** The tab one of an account's places was come to from, for Back from its first page. */
    fun cameFrom(id: String, besides: String? = null): Tab? {
        val place = tab(id)?.takeIf { it.place != null } ?: return null
        val listed = ordered(place.account).filter { it.id != beside && it.id != besides }
        val lately = recentHeld.firstNotNullOfOrNull { seen -> listed.firstOrNull { it.id == seen } }
        return lately ?: listed.firstOrNull()
    }

    /**
     * The tab one was opened from (see [openNew]), for Back from its first page to close it and return there: only while
     * that's still the tab you were on before it, any of the account's places looked at between aside.
     */
    fun openedFrom(id: String): Tab? {
        val tab = tab(id)?.takeIf { !it.pinned } ?: return null
        val from = tab(tab.from)?.takeIf { it.id != beside } ?: return null
        val before = recentHeld.firstNotNullOfOrNull { seen -> tab(seen)?.takeIf { it.id != id && it.account == tab.account && (it.place == null || it.id == from.id) } }
        return from.takeIf { it.id == before?.id }
    }

    /** The tab a step before or after another among its account's, if there is one. */
    fun neighbour(id: String, offset: Int, skipping: String? = null): Tab? {
        val tab = tab(id) ?: return null
        // From one of the account's places, back is to the tab it was come to from, and there's nothing on.
        if (tab.place != null) return if (offset < 0) cameFrom(id, skipping) else null
        val order = ordered(tab.account).filter { it.id != skipping || it.id == id }
        val at = order.indexOfFirst { it.id == id }
        return order.getOrNull(at + offset)?.takeIf { at >= 0 }
    }

    // Two side by side

    /** The tab shown on a side. Alone, that's the tab in front whichever side is asked for. */
    fun shown(side: Side, alone: Boolean): Tab? = if (alone || side == (frontSideHeld ?: Side.LEADING)) activeTab else tab(beside)

    /** The tab on the other side from `side`, where two are shown. */
    fun across(side: Side, alone: Boolean): Tab? = if (alone) null else shown(side.other, false)

    /** Whether two are to be shown, where there's room: asked for, and both there. */
    val sideBySide: Boolean get() = splitHeld == true && tab(beside) != null

    /** Shows a tab beside the one in front, two side by side from now on where there's room. */
    fun openBeside(id: String) {
        if (tab(id) == null || id == active) return
        if (!sideBySide) frontSideHeld = null
        besideHeld = id
        splitHeld = true
    }

    /** Shows a tab in place of the one beside, where two are already shown. */
    fun showBeside(id: String) {
        if (!sideBySide || tab(id) == null || id == active) return
        besideHeld = id
    }

    /** One tab at a time again, this one. */
    fun showAlone(id: String) {
        if (id == beside) activate(id)
        besideHeld = null
        splitHeld = null
    }

    /** Brings a side's tab to the front, where two are shown. Neither moves. */
    fun focus(side: Side) {
        val other = beside
        if (side == (frontSideHeld ?: Side.LEADING) || other == null || tab(other) == null) return
        besideHeld = active
        frontSideHeld = side
        activeHeld = other
        recentHeld = listOf(other) + recentHeld.filter { it != other }
    }

    /**
     * Sets an account's pinned feeds, as its preferences now have them. A feed still pinned keeps its tab and history; one
     * no longer pinned goes, unless it's on screen, where it stays as an opened tab, as on the web: unpinning what's being
     * read doesn't close it.
     */
    fun setPinned(feeds: List<PinnedFeed>, account: String) {
        val old = tabsHeld.filter { it.account == account && it.pinned }
        // A feed just pinned that's open in a tab of its own: that tab becomes its pinned one, history and all.
        val adopted = mutableSetOf<String>()
        // One pinned twice (another app can leave it so) is one tab.
        val kept = feeds.distinctBy { it.route }.map { feed ->
            old.firstOrNull { it.root.route == feed.route }?.let { tab ->
                return@map tab.copy(root = tab.root.copy(title = feed.title, image = feed.image))
            }
            tabsHeld.firstOrNull { it.account == account && !it.pinned && it.root.route == feed.route }?.let { open ->
                adopted += open.id
                // The same page, its details changed: a new one would load again from nothing.
                return@map open.copy(pinned = true, root = open.root.copy(title = feed.title, image = feed.image))
            }
            Tab(UUID.randomUUID().toString(), account, pinned = true, root = Page(feed.route, feed.title, feed.image))
        }
        val left = old.filter { tab -> (tab.id == active || tab.id == beside) && kept.none { it.id == tab.id } }.map { it.copy(pinned = false) }
        val rest = tabsHeld.filter { !(it.account == account && (it.pinned || it.id in adopted)) }
        // Feeds first in an account's run of tabs, which keeps its place among the accounts.
        val at = rest.indexOfFirst { it.account == account }.takeIf { it >= 0 } ?: rest.size
        tabsHeld = rest.take(at) + kept + rest.drop(at)
        // One left open at the end of it, as any other tab opened.
        for (tab in left) insertAfterAccount(tab, account)
        tidy()
    }

    /**
     * Puts an account's pinned feeds in the order given, by their tabs' ids, each keeping its tab and history: in the
     * places among the tabs its feeds already held. Any left out keep their order after those given.
     */
    fun reorderPinned(ids: List<String>, account: String) {
        val slots = tabsHeld.indices.filter { tabsHeld[it].account == account && tabsHeld[it].pinned }
        val pinned = slots.map { tabsHeld[it] }
        val given = ids.distinct().mapNotNull { id -> pinned.firstOrNull { it.id == id } }
        val rest = pinned.filter { it.id !in ids }
        val next = tabsHeld.toMutableList()
        for ((slot, tab) in slots.zip(given + rest)) next[slot] = tab
        tabsHeld = next
    }

    /** Opens a page in a tab of its own, as an account. A place already open there is gone back to instead. */
    fun open(page: Page, account: String, inBackground: Boolean = false): String {
        val existing = tabsHeld.firstOrNull {
            it.account == account && (if (it.pinned) it.root.route == page.route else it.current.route == page.route)
        }
        if (existing != null) {
            if (!inBackground) activate(existing.id)
            return existing.id
        }
        val tab = insert(page, account)
        if (inBackground) tidy() else activate(tab.id)
        return tab.id
    }

    /**
     * Opens a page in a new tab and goes to it, Back from there closing it again (see [openedFrom]). One that has it already
     * is gone to instead, but for the one in front: asked for from the page itself, it gets a tab of its own.
     */
    fun openNew(page: Page, account: String): String {
        val id = tabsHeld.firstOrNull { it.id != active && it.account == account && it.current.route == page.route }?.id
            ?: insert(page, account, from = active).id
        activate(id)
        return id
    }

    private fun insert(page: Page, account: String, from: String? = null): Tab {
        val tab = Tab(UUID.randomUUID().toString(), account, pinned = false, root = page, from = from)
        // Right after the tab it was opened from, if that's one of the account's opened tabs; else at the end of them.
        val front = activeTab
        val frontAt = tabsHeld.indexOfFirst { it.id == front?.id }
        if (front != null && !front.pinned && front.account == account && frontAt >= 0) {
            tabsHeld = tabsHeld.toMutableList().apply { add(frontAt + 1, tab) }
        } else {
            insertAfterAccount(tab, account)
        }
        return tab
    }

    fun activate(id: String) {
        if (tab(id) == null) return
        // The one beside comes to the front where it is, rather than being shown twice.
        if (id == beside) {
            besideHeld = active
            frontSideHeld = (frontSideHeld ?: Side.LEADING).other
        }
        activeHeld = id
        recentHeld = listOf(id) + recentHeld.filter { it != id }
    }

    /** Closes a tab opened as an account; a pinned feed stays. */
    fun close(id: String) {
        val tab = tab(id) ?: return
        if (tab.pinned) return
        tabsHeld = tabsHeld.filter { it.id != id }
        tidy()
    }

    /** Sets the pages opened over a tab's first, as its navigation now has them. */
    fun setPath(path: List<Page>, id: String) {
        if (tab(id)?.path == path) return
        update(id) { it.copy(path = path) }
    }

    /** Names a page once more is known of it: a profile opened from a mention has only a handle until it loads. */
    fun describe(pageId: String, title: String, image: String?) {
        tabsHeld = tabsHeld.map { tab ->
            tab.copy(
                root = if (tab.root.id == pageId) tab.root.copy(title = title, image = image) else tab.root,
                path = tab.path.map { if (it.id == pageId) it.copy(title = title, image = image) else it },
            )
        }
    }

    /** Moves a page on in place: a search, to what it's now looking for. */
    fun move(pageId: String, route: Route, title: String) {
        tabsHeld = tabsHeld.map { tab ->
            tab.copy(
                root = if (tab.root.id == pageId) tab.root.copy(route = route, title = title) else tab.root,
                path = tab.path.map { if (it.id == pageId) it.copy(route = route, title = title) else it },
            )
        }
    }

    /** Opens a page over the one in front, in the same tab. */
    fun push(page: Page) {
        val id = active ?: return
        update(id) { it.copy(path = it.path + page) }
    }

    /**
     * Opens a feed or a list over the page in front, as a link to it does; one of the account's pinned feeds in its own tab,
     * as on the web and the iOS app, at the feed itself, whatever was opened over it there. Nothing where it's in front
     * already.
     */
    fun openFeed(page: Page) {
        val front = activeTab ?: return
        val pinned = tabsHeld.firstOrNull { it.account == front.account && it.pinned && it.root.route == page.route }
        if (pinned != null) {
            setPath(emptyList(), pinned.id)
            activate(pinned.id)
        } else if (front.current.route != page.route) {
            push(page)
        }
    }

    /** Goes back a page in the tab in front, if there's one to go back to. Whether it went. */
    fun pop(): Boolean {
        val tab = activeTab ?: return false
        if (tab.path.isEmpty()) return false
        update(tab.id) { it.copy(path = it.path.dropLast(1)) }
        return true
    }

    /**
     * Leaves a page there's nothing left of, a post deleted from its own: on to `next` in its place (what it answered,
     * where that's known), or back to the page before; the tab closed if it began there. Only while it's the page its tab
     * shows, with none opened over it.
     */
    fun leave(pageId: String, next: Page? = null) {
        val tab = tabsHeld.firstOrNull { it.current.id == pageId } ?: return
        if (tab.path.isEmpty()) {
            if (next == null) close(tab.id) else update(tab.id) { it.copy(root = next) }
            return
        }
        val before = tab.path.dropLast(1)
        // What it answered is the page before anyway: that one.
        val onward = next?.takeIf { it.route != (before.lastOrNull() ?: tab.root).route }
        setPath(before + listOfNotNull(onward), tab.id)
    }

    /**
     * Tabs an older version kept that this one no longer has: Drafts, now a sheet of the post being written. And those
     * parfait names itself go by what they're called now, not when they were kept.
     */
    fun dropRetired() {
        tabsHeld = tabsHeld.filter { it.root.route != Route.Drafts }.map { tab -> tab.copy(root = tab.root.named, path = tab.path.map { it.named }) }
        tidy()
    }

    /** Brings an account's tabs to the front: the one of them in front most lately, or its first. */
    fun activateLast(account: String) {
        val own = ordered(account) + tabsHeld.filter { it.account == account && it.place != null }
        if (activeTab?.account == account || own.isEmpty()) return
        val lately = recentHeld.firstOrNull { id -> own.any { it.id == id } }
        activate(lately ?: own[0].id)
    }

    /** Closes every tab of an account: it signed out. */
    fun removeAccount(account: String) {
        tabsHeld = tabsHeld.filter { it.account != account }
        tidy()
    }

    /** After tabs have gone: nothing remembered of them, and one still in front if any are left. */
    private fun tidy() {
        recentHeld = recentHeld.filter { id -> tabsHeld.any { it.id == id } }
        if (tab(beside) == null) besideHeld = null
        if (tab(active) == null) {
            activeHeld = null
            (recentHeld.firstOrNull() ?: tabsHeld.firstOrNull()?.id)?.let(::activate)
        }
        if (besideHeld == activeHeld) besideHeld = null
        // Either of two closed: the other's shown alone, rather than another put beside it unasked.
        if (besideHeld == null) splitHeld = null
    }

    companion object {
        /** Seen as nobody: what anyone sees without signing in. */
        const val GUEST = "guest"
    }
}

/**
 * Tabs as they're kept, read one at a time: one that can't be read (a page of a kind since taken out, or from a newer
 * version) is left out, rather than taking the others with it.
 */
internal object KeptTabs : KSerializer<List<Tab>> {
    private val whole = ListSerializer(Tab.serializer())
    override val descriptor = whole.descriptor

    override fun serialize(encoder: Encoder, value: List<Tab>) = whole.serialize(encoder, value)

    override fun deserialize(decoder: Decoder): List<Tab> {
        if (decoder !is JsonDecoder) return whole.deserialize(decoder)
        val kept = decoder.decodeJsonElement() as? JsonArray ?: return emptyList()
        return kept.mapNotNull { tab -> runCatching { decoder.json.decodeFromJsonElement(Tab.serializer(), tab) }.getOrNull() }
    }
}
