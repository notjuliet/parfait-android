package social.parfait.android

import android.app.UiModeManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject
import social.parfait.android.ui.ChatsState
import social.parfait.android.ui.ConversationState
import social.parfait.android.ui.GeneratedAlt
import social.parfait.android.ui.Interactions
import social.parfait.android.ui.TopAsk
import social.parfait.android.ui.Translations
import social.parfait.android.ui.Writer
import social.parfait.android.ui.feedIn
import social.parfait.kit.Accent
import social.parfait.kit.AccountPreferences
import social.parfait.kit.Bluesky
import social.parfait.kit.Draft
import social.parfait.kit.DraftList
import social.parfait.kit.HomeView
import social.parfait.kit.ModerationOptions
import social.parfait.kit.NotificationFilter
import social.parfait.kit.OAuthClient
import social.parfait.kit.OAuthError
import social.parfait.kit.OAuthFlow
import social.parfait.kit.OAuthSession
import social.parfait.kit.OAuthSessionData
import social.parfait.kit.Page
import social.parfait.kit.ParfaitJson
import social.parfait.kit.PendingAuthorization
import social.parfait.kit.PinnedFeed
import social.parfait.kit.PostView
import social.parfait.kit.ProfileBasic
import social.parfait.kit.PushStory
import social.parfait.kit.PushedNotification
import social.parfait.kit.RecordRef
import social.parfait.kit.ReplySort
import social.parfait.kit.Route
import social.parfait.kit.Tab
import social.parfait.kit.TabList
import social.parfait.kit.Trend
import social.parfait.kit.XrpcClient
import social.parfait.kit.XrpcError
import social.parfait.kit.chat
import social.parfait.kit.markNotificationsSeen
import social.parfait.kit.mayKeepPreferences
import social.parfait.kit.moderation
import social.parfait.kit.moderationAsKept
import social.parfait.kit.notifications
import social.parfait.kit.pinnedFeeds
import social.parfait.kit.preferences
import social.parfait.kit.preferencesAsKept
import social.parfait.kit.profile
import social.parfait.kit.quietly
import social.parfait.kit.saveReplySort
import social.parfait.kit.setPinnedOrder
import social.parfait.kit.trends
import social.parfait.kit.unreadNotifications

/**
 * Someone the app reads Bluesky as: a signed-in account, through its own server, or the guest, through
 * Bluesky's public AppView. Everything in one of its tabs reads and acts as it.
 */
class AccountContext(
    /** Its DID, or [TabList.GUEST]. */
    val did: String,
    /** Reading Bluesky as it. */
    val client: XrpcClient,
    /** Its own server, asked directly: preferences, records. */
    val pds: XrpcClient?,
    val session: OAuthSession?,
    /** Its notifications have been seen, here or elsewhere: those pushed to the phone are done with. */
    private val seen: () -> Unit = {},
) {
    /** Where what's its own is kept and changed: its server. */
    val repo: XrpcClient get() = pds ?: client

    var profile by mutableStateOf<ProfileBasic?>(null)
    var preferences by mutableStateOf<AccountPreferences?>(null)

    /** What's been done here as it, ahead of Bluesky's copy catching up: kept for as long as it's signed in and the app runs. */
    val interactions = Interactions()

    /** Its own work, carried through whatever on screen asked for it goes: a message on its way, what's been seen told. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Telling the custom feeds that ask what's done with their posts, where it's signed in (see [FeedTelling]). */
    val telling: FeedTelling? by lazy { session?.let(::FeedTelling) }

    /**
     * How many times in a row its settings couldn't be read, when they're next asked, and whether they're being read
     * just now (see [AppModel.settleSettings]).
     */
    var settingsFailures by mutableIntStateOf(0)
    var settingsNextTry = 0L
    var readingSettings = false

    /** Asked for again while they were being read: what's coming may be from before what asked. */
    var readSettingsAgain = false

    /** Whether they've been read since the app started: until then, they're as they last were (see [AppModel]'s known). */
    var settingsRead = false

    /** Whether they're still to be read: at all, or what its labelers mean by their labels, last time's standing in meanwhile. */
    val settingsMissing: Boolean get() = !isGuest && (!settingsRead || moderation.definitionsStale || feedsOutdated)

    /** Changed from here, in what its feeds leave out, and not read since: once they are, the feeds go by them (see [AppModel.settingsChanged]). */
    var feedsOutdated = false

    /**
     * Waits for its settings where it has none from last time, for its first posts to be shown as they say (a muted word, what
     * its Following leaves out): not for long, and not once they couldn't be read.
     */
    suspend fun settled() {
        if (isGuest || preferences != null) return
        withTimeoutOrNull(10_000) { snapshotFlow { preferences != null || settingsFailures > 0 }.first { it } }
    }

    /** Its first posts have come since the app started, or couldn't: what waited for them goes on (see [AppModel.postsFirst]). */
    val firstPosts = CompletableDeferred<Unit>()

    /** Its conversations loaded lately and on their way: one opened again shown at once from there. */
    val threadPages = ThreadPages()
    var moderation by mutableStateOf(ModerationOptions.defaults(did.takeIf { it != TabList.GUEST }))

    /**
     * How many new notifications its list would show: a gold dot on the bell while there are any. Not Bluesky's own
     * count, which takes in ones hidden here (a muted word, a covering label, a deleted post, a kind not known yet),
     * and would light the bell over a list with nothing new in it.
     */
    var unread by mutableIntStateOf(0)

    /** The last count Bluesky gave, which [unread] was worked out from: the list's asked for again only when it changes. */
    private var lastCounted = 0

    /** Whether it's been counted since the app was started: till then, what's been read elsewhere isn't known. */
    private var counted = false

    /**
     * How many times the full list's been read here, and whether Bluesky's being told so just now: a count asked for
     * before then still has in it what's been read since.
     */
    private var reads = 0
    private var marking = false

    /** Asks whether there's anything new, counted as the list would show it, as the web and iOS apps do. */
    suspend fun checkUnread() {
        val viewer = viewer ?: return
        if (marking) return
        val read = reads
        val count = client.unreadNotifications()
        if (read != reads || marking) return
        if (count == 0) {
            // Read here or elsewhere: what was pushed for it taken away too.
            if (unread > 0 || !counted) seen()
            unread = 0
            lastCounted = 0
        } else if (count != lastCounted) {
            val page = quietly { client.notifications(NotificationFilter.ALL, null, viewer, moderation) }
            if (read != reads) return
            if (page != null) lastCounted = count
            // Not known better, Bluesky's own count.
            unread = page?.unread ?: count
        }
        counted = true
    }

    /**
     * The list's been read from the top: nothing's new, and Bluesky's told it's been seen. Up to the newest listed, a
     * millisecond past it, and no further: one counted as new a moment before it's in the list would never show as new.
     */
    fun readNotifications(newest: Instant?) {
        reads++
        seen()
        unread = 0
        lastCounted = 0
        newest ?: return
        marking = true
        scope.launch {
            quietly { client.markNotificationsSeen(newest.plusMillis(1)) }
            marking = false
        }
    }

    /** Chat as it, through its own server to Bluesky's chat service; none for a guest. */
    val chat: XrpcClient? = session?.let { XrpcClient.chat(it) }

    /** What's happened in its chats, as Bluesky's chat log tells it: followed while something's looking. */
    val following: ChatFollowing? = chat?.let(::ChatFollowing)

    /** Its conversations; none for a guest. */
    val chats: ChatsState? = chat?.let { ChatsState(it, did) }

    /** How many conversations have something unread: a gold dot on the chats button while there are any. */
    val chatUnread: Int get() = chats?.unread ?: 0

    /** Whether its sign-in has run out: nothing can be asked as it until it's signed in again. */
    var expired by mutableStateOf(false)

    /**
     * Whether its server refused its settings to a sign-in from before parfait asked for them on any server: none of them
     * apply, nor its saved feeds, until it's signed in again.
     */
    var settingsRefused by mutableStateOf(false)

    val isGuest: Boolean get() = session == null
    val homeView: HomeView get() = preferences?.homeView ?: HomeView()
    /** The order chosen here, until its Bluesky preferences have it (or for a guest, who has none). */
    var chosenReplySort by mutableStateOf<ReplySort?>(null)
    val replySort: ReplySort get() = chosenReplySort ?: preferences?.replySort ?: ReplySort.TOP
    val viewer: String? get() = did.takeIf { !isGuest }

    /** What the bar and the list of accounts call it. */
    val name: String get() = profile?.name ?: if (isGuest) "Guest" else did

    /** The same where it stands by itself: with no name of its own, its @handle. */
    val called: String get() = profile?.called ?: name
}

/** How the app looks: as the phone does, or always light, or always dark. */
enum class Theme(val title: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

/** What's come to the app from outside it, to open once it's ready: a link, words shared with it, or a notification tapped. */
sealed interface Arrival {
    data class Link(val url: String) : Arrival

    data class Words(val text: String) : Arrival

    /** A notification pushed to the phone, tapped. */
    data class Pushed(val notification: PushedNotification) : Arrival
}

/**
 * A post that's been on its way, or a thread: where each of its posts went, in order, or not at all; from what it was
 * written in, seen as `page`; what it quoted, by address, and how many quotes that had then, if that's known.
 */
class Sending(val writer: Writer, val page: AccountContext, val quoted: Pair<String, Int?>?, val refs: List<RecordRef>?)

/** What the activity is asked to open for a sign-in: the server's own page, in Auth Tab (or a Custom Tab, in a browser without it). */
data class SignInPage(val url: String)

/** The app: who's signed in, their tabs and drafts, and signing in and out. */
class AppModel(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val store = SealedSessionStore(context)
    private val keeping = PreferencesKeeping(context)
    private val sealed = SealedFiles(context, "pending")
    private val tabsFile = JsonFile(context, "tabs.json", TabList.serializer())
    private val draftsFile = JsonFile(context, "drafts.json", DraftList.serializer())

    /** Light or dark: the phone's, or chosen for the app. Kept on this phone, not with any account. */
    var theme by mutableStateOf(Theme.entries.firstOrNull { it.name == keeping.get(THEME_KEY) } ?: Theme.SYSTEM)
        private set

    fun chooseTheme(chosen: Theme) {
        theme = chosen
        keeping.set(THEME_KEY, chosen.name)
        tellTheme()
    }

    /** Android told it too, from 12, for what it draws of the app itself: its splash, as it opens. */
    private fun tellTheme() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val mode = when (theme) {
            Theme.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
            Theme.LIGHT -> UiModeManager.MODE_NIGHT_NO
            Theme.DARK -> UiModeManager.MODE_NIGHT_YES
        }
        context.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(mode)
    }

    /** The accent's hue, as chosen on this phone (see [Accent]): parfait's gold to start with. */
    var accentHue by mutableDoubleStateOf(keeping.get(ACCENT_KEY)?.toDoubleOrNull() ?: Accent.GOLD)
        private set

    /**
     * The hue the paper and greys lean toward: the accent's once it's settled. While it's slid, only the accent follows,
     * as it's what's looked at; the paper and greys, which every screen is drawn in, turn once it's let go.
     */
    var greysHue by mutableDoubleStateOf(accentHue)
        private set

    fun chooseAccent(hue: Double, settled: Boolean = true) {
        accentHue = hue
        keeping.set(ACCENT_KEY, hue.toString())
        if (settled) greysHue = hue
    }

    /** A slide of the hue let go: the paper and greys turn to it. */
    fun settleAccent() {
        greysHue = accentHue
    }

    /** Whether it's in the phone's own colours, from Android 12, from its wallpaper or style, rather than parfait's. */
    var systemColours by mutableStateOf(keeping.get(SYSTEM_COLOURS_KEY) == "true")
        private set

    fun chooseSystemColours(on: Boolean) {
        systemColours = on
        keeping.set(SYSTEM_COLOURS_KEY, on.toString())
    }

    /** Whether the app's laid out for a left hand: the round buttons and the new post's at the left. Kept on this phone. */
    var leftHanded by mutableStateOf(keeping.get(LEFT_HANDED_KEY) == "true")
        private set

    fun chooseLeftHanded(on: Boolean) {
        leftHanded = on
        keeping.set(LEFT_HANDED_KEY, on.toString())
    }

    /** Replies as a tree, every reply under the one it answers, rather than a conversation at a time. Kept on this phone. */
    var threadTree by mutableStateOf(keeping.get(THREAD_TREE_KEY) == "true")
        private set

    fun chooseThreadTree(on: Boolean) {
        threadTree = on
        keeping.set(THREAD_TREE_KEY, on.toString())
    }

    /** Quotes the most liked first, rather than the newest. Kept on this phone; Bluesky has no oldest first for quotes. */
    var topQuotes by mutableStateOf(keeping.get(TOP_QUOTES_KEY) == "true")
        private set

    fun chooseTopQuotes(on: Boolean) {
        topQuotes = on
        keeping.set(TOP_QUOTES_KEY, on.toString())
    }

    /**
     * Changes the order a thread's replies come in: at once here, then kept in the account's Bluesky preferences, so
     * Bluesky's app and the web agree; put back if that fails. A guest's is for now only.
     */
    fun chooseReplySort(account: AccountContext, sort: ReplySort, failed: () -> Unit) {
        if (sort == account.replySort) return
        val before = account.chosenReplySort
        account.chosenReplySort = sort
        val pds = account.pds ?: return
        scope.launch {
            try {
                pds.saveReplySort(sort)
                account.preferences = account.preferences?.copy(replySort = sort)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                account.chosenReplySort = before
                failed()
            }
        }
    }

    /** Whether videos and GIFs play by themselves, as they come on screen. Kept on this phone. */
    var autoplay by mutableStateOf(keeping.get(AUTOPLAY_KEY) != "false")
        private set

    fun chooseAutoplay(on: Boolean) {
        autoplay = on
        keeping.set(AUTOPLAY_KEY, on.toString())
    }

    /** Whether a post waits for every picture, GIF and video in it to be described. Kept on this phone. */
    var requireAlt by mutableStateOf(keeping.get(REQUIRE_ALT_KEY) == "true")
        private set

    fun chooseRequireAlt(on: Boolean) {
        requireAlt = on
        keeping.set(REQUIRE_ALT_KEY, on.toString())
    }

    /** Posts translated into your language, and which you read: see [Translations]. */
    val translations = Translations(keeping)

    /**
     * Posts whose covered media has been shown, by address: kept while the app's open, so going into a thread and back,
     * or seeing the post elsewhere, it stays as it was left, as on the web.
     */
    val uncoveredMedia = mutableStateSetOf<String>()

    /** Descriptions written for pictures posted without alt text. */
    val generatedAlt = GeneratedAlt()

    /** The files drafts hold: their pictures and videos. */
    val draftFiles = DraftFiles(context)

    /** Drafts kept on Bluesky too, so they follow the account to Bluesky's app and back. */
    val draftSyncing = DraftSyncing(this, keeping, scope)

    /**
     * An account's own languages for new posts, chosen as its default, as the iOS app has them: what each starts in,
     * whatever the last was written in. None chosen, the last post's are.
     */
    fun startLangs(account: String): List<String>? =
        (startLangsHeld[account] ?: keeping.get("$START_LANGS_KEY.$account")).orEmpty().split(",").filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }

    fun setStartLangs(account: String, langs: List<String>?) {
        val kept = langs.orEmpty().joinToString(",")
        startLangsHeld[account] = kept
        keeping.set("$START_LANGS_KEY.$account", kept)
    }

    private val startLangsHeld = mutableStateMapOf<String, String>()

    /** What the last post was written in: what the next one starts in, as on the web and the iOS app. */
    var lastLangs: List<String>
        get() = keeping.get(LANGS_KEY)?.split(",")?.filter { it.isNotBlank() } ?: emptyList()
        set(value) = keeping.set(LANGS_KEY, value.joinToString(","))
    private val recentFile = JsonFile(context, "recent-searches.json", MapSerializer(String.serializer(), ListSerializer(String.serializer())))
    private val recentPeopleFile = JsonFile(context, "recent-people.json", MapSerializer(String.serializer(), ListSerializer(RecentPerson.serializer())))
    private val seenFile = JsonFile(context, "seen-pages.json", MapSerializer(String.serializer(), ListSerializer(String.serializer())))

    private val knownFile = JsonFile(context, "known.json", MapSerializer(String.serializer(), LastKnown.serializer()))

    /**
     * Each account as it was last known, by DID: shown at once as the app starts, and with no connection, while what's so now
     * is asked for.
     */
    private var known: Map<String, LastKnown> = emptyMap()

    /** The profiles, feeds, lists and starter packs each account has opened, the latest last: as the iOS app's SeenPages. */
    private var seenPages: Map<String, List<String>> = emptyMap()

    /** Signing in as the app published on parfait.social (its oauth-android-client-metadata.json). */
    private val flow = OAuthFlow(OAuthClient.published(), makeKey = { KeystoreKeys.make(context) })

    val guest = AccountContext(TabList.GUEST, XrpcClient.guest, null, null)

    var accounts by mutableStateOf<List<AccountContext>>(emptyList())
        private set
    var ready by mutableStateOf(false)
        private set

    /** The same, to be waited on whether or not there's anything on screen. */
    private val read = CompletableDeferred<Unit>()

    /** Whether the app's been in front since it started, rather than only woken by a notification. */
    private var opened = false

    /** Notifications pushed to the phone. */
    val pushing = Pushing(context, keeping, scope, { pushed, story -> whenTalkedTo(pushed, story) }, ::postsFirst) {
        read.await()
        accounts
    }

    /** The tabs, as an unchanging copy: changed only through [changeTabs], which keeps them. */
    var tabs by mutableStateOf(TabList())
        private set
    var drafts by mutableStateOf(DraftList())
        private set

    /** A sign-in under way, while the person is away approving it. */
    var signingIn by mutableStateOf(false)
        private set
    var signInError by mutableStateOf<String?>(null)

    private val pages = MutableSharedFlow<SignInPage>(extraBufferCapacity = 1)
    val signInPages: SharedFlow<SignInPage> = pages
    private val arrivals = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** Someone's just signed in, by their DID: what was asked of them to sign in is done with. */
    val signedIn: SharedFlow<String> = arrivals

    /** An answer being finished: coming back to the app meanwhile isn't giving up. */
    private var finishing = false

    /** What each account has looked for lately, newest first, by DID. */
    var recentSearches by mutableStateOf<Map<String, List<String>>>(emptyMap())

    /** Each account's people opened from search lately, the latest first, as the iOS app keeps them. */
    var recentPeople by mutableStateOf<Map<String, List<RecentPerson>>>(emptyMap())
        private set

    /** What's much talked about on Bluesky, as last read: there at once as search is opened again. */
    var trends by mutableStateOf<List<Trend>>(emptyList())
        private set
    private var trendsRead = 0L

    /** Reads what's much talked about, unless it was a few minutes ago. */
    suspend fun readTrends(account: AccountContext) {
        if (trends.isNotEmpty() && SystemClock.elapsedRealtime() - trendsRead < 10 * 60_000L) return
        trends = quietly { account.client.trends() } ?: return
        trendsRead = SystemClock.elapsedRealtime()
    }

    /** What the app was opened with, waiting to be opened once the app's ready. */
    var arriving by mutableStateOf<Arrival?>(null)

    /** Each page's state as it was left, by the page's own id: a feed scrolled down stays scrolled down. */
    val pageStates = mutableStateMapOf<String, Any>()

    fun context(did: String?): AccountContext = accounts.firstOrNull { it.did == did } ?: guest

    /** The last ask, from a tap on the tab or place already in front, for its page to go back to its top. */
    var toTop by mutableStateOf(TopAsk())
        private set

    /** Takes the page in view in a tab back to its top; there already, refreshes it. */
    fun scrollToTop(tab: String) {
        toTop = TopAsk(tab, toTop.count + 1)
    }

    /**
     * One of the account's places (its profile, notifications, chats), from its button: opened, or in front already, back
     * to the place's own page, then its top, as on the web and the iOS app. Come back to, its notifications and what it's
     * saved are at their own page again, and its chats at the last conversation looked at, or their list.
     */
    fun openPlace(place: Tab.Place, page: Page, account: String) {
        val open = tabs.place(place, account)
        if (open != null && open.id == tabs.active) {
            if (open.path.isEmpty()) scrollToTop(open.id) else changeTabs { setPath(emptyList(), open.id) }
            return
        }
        changeTabs {
            openPlace(place, page, account)
            if (open == null) return@changeTabs
            when (place) {
                Tab.Place.NOTIFICATIONS, Tab.Place.SAVED -> setPath(emptyList(), open.id)
                Tab.Place.CHATS -> setPath(open.path.take(open.path.indexOfLast { it.route is Route.Conversation } + 1), open.id)
                Tab.Place.PROFILE, Tab.Place.SETTINGS -> Unit
            }
        }
    }

    /**
     * Back a page in a tab; from the first page of one of the account's places, to the tab it was come to from; and from a
     * new tab's, to the tab it was opened from, closing it.
     */
    fun goBack(tab: Tab) = changeTabs {
        val from = openedFrom(tab.id)
        when {
            tab.path.isNotEmpty() -> setPath(tab.path.dropLast(1), tab.id)
            from != null -> {
                activate(from.id)
                close(tab.id)
            }
            else -> cameFrom(tab.id)?.let { activate(it.id) }
        }
    }

    /** Whether there's anywhere back to in a tab. */
    fun canGoBack(tab: Tab): Boolean = tab.path.isNotEmpty() || tab.place != null || tabs.openedFrom(tab.id) != null

    /** The accounts to switch between: the guest among them while it's in use, or no one's signed in. */
    fun switchable(showing: String): List<AccountContext> {
        val guestInUse = showing == TabList.GUEST || tabs.ordered(TabList.GUEST).any { !it.pinned }
        return if (accounts.isEmpty() || guestInUse) accounts + guest else accounts
    }

    /** Switches to another account: its tabs, the one it was last on in front, or its first page if it has none. */
    fun switchAccount(to: String) = changeTabs {
        if (ordered(to).isEmpty()) {
            // A guest has no Following: Discover, as anyone's first.
            val first = if (to == TabList.GUEST) Page(Route.Feed(Bluesky.DISCOVER_FEED), "Discover") else Page(Route.Following, "Following")
            open(first, to)
        } else {
            activateLast(to)
        }
    }

    /** The account a step before or after the one shown, round from either end; none where there's no other. */
    fun account(by: Int, from: String): String? {
        val all = if (accounts.isEmpty()) emptyList() else switchable(from).map { it.did }
        val at = all.indexOf(from)
        if (all.size < 2 || at < 0) return null
        return all[(at + by + all.size) % all.size]
    }

    /** The other accounts signed in with something new: notifications or chats unread. */
    fun withNews(besides: String): List<AccountContext> = accounts.filter { it.did != besides && it.unread + it.chatUnread > 0 }

    /** Whose tabs are in front. */
    val front: AccountContext get() = context(tabs.activeTab?.account)

    fun start() {
        scope.launch {
            tabs = (withContext(Dispatchers.IO) { tabsFile.read() } ?: TabList()).apply { dropRetired() }
            // Those started and left empty let go of: nothing to come back to.
            drafts = (withContext(Dispatchers.IO) { draftsFile.read() } ?: DraftList()).apply { prune() }
            draftsFile.keep(drafts, this)
            // Files of drafts sent or thrown away since: let go of. Not while some couldn't be read: theirs aren't to be
            // taken for left over.
            val held = drafts.files.toSet()
            launch(Dispatchers.IO) { if (!draftsFile.hasUnread) draftFiles.keepOnly(held) }
            recentSearches = withContext(Dispatchers.IO) { recentFile.read() } ?: emptyMap()
            recentPeople = withContext(Dispatchers.IO) { recentPeopleFile.read() } ?: emptyMap()
            seenPages = withContext(Dispatchers.IO) { seenFile.read() } ?: emptyMap()
            known = withContext(Dispatchers.IO) { knownFile.read() } ?: emptyMap()
            val kept = withContext(Dispatchers.IO) { store.accounts().mapNotNull { runCatching { store.load(it) }.getOrNull() } }
            // In the order they were put in, those not yet in it after.
            val order = keeping.get(ACCOUNT_ORDER_KEY).orEmpty().split(",")
            accounts = kept.sortedBy { order.indexOf(it.did).takeIf { at -> at >= 0 } ?: Int.MAX_VALUE }.map(::contextFor)
            changeTabs {
                if (accounts.isEmpty() && ordered(TabList.GUEST).isEmpty()) setPinned(listOf(PinnedFeed.DISCOVER), TabList.GUEST)
                // The one in front was of an account whose sign-in ran out, which isn't here any more: its tabs wait for it to be
                // signed in again, behind another's.
                val front = activeTab?.account
                if (front != TabList.GUEST && accounts.none { it.did == front }) activateLast(accounts.firstOrNull()?.did ?: TabList.GUEST)
            }
            if (theme != Theme.SYSTEM) tellTheme()
            ready = true
            read.complete(Unit)
        }
    }

    /**
     * The app's in front for the first time since it started: every account's brought up to date, and kept so. Woken by a
     * notification alone, it isn't, to spare the phone.
     */
    fun open() {
        if (opened) return
        opened = true
        scope.launch {
            read.await()
            // The settings of who's in front with its posts, which are shown as they say.
            val first = front.takeIf { !it.isGuest }
            if (first != null) scope.launch { readSettings(first) }
            postsFirst()
            for (account in accounts) refresh(account, settings = account !== first)
            watching = true
            watchSettings()
        }
    }

    /**
     * Waits for the posts of a feed in front as the app opens, for a little while: a phone's secure chip signs one request at a
     * time, and what else is asked for then, for every account, would go before them.
     */
    suspend fun postsFirst() {
        if (!opened) return
        val route = tabs.activeTab?.current?.route
        if (route == Route.Following || route is Route.Feed || route is Route.FeedList) withTimeoutOrNull(3_000) { front.firstPosts.await() }
    }

    /** Whether every account's settings have been asked for since the app was opened: those not read are, from then on. */
    private var watching = false

    /** A notification pushed to the phone: shown, and counted at once where the app's been open. */
    suspend fun pushed(notification: PushedNotification) {
        pushing.show(notification)
        if (opened) quietly { context(notification.recipient).checkUnread() }
    }

    private fun contextFor(data: OAuthSessionData): AccountContext {
        val did = data.did
        val session = OAuthSession(data, flow, store, expired = { scope.launch(Dispatchers.Main) { expired(did) } })
        return AccountContext(did, XrpcClient.bluesky(session), XrpcClient.pds(session), session, seen = { pushing.read(did) }).apply {
            val last = known[did] ?: return@apply
            profile = last.who?.basic
            last.preferences?.let { body -> quietly { settle(this, AccountPreferences.read(body)) } }
        }
    }

    /** An account's settings taken up: what's asked for as it, and how what comes is shown, by what its labelers last said. */
    private fun settle(account: AccountContext, preferences: AccountPreferences) {
        account.client.acceptedLabelers?.dids = Bluesky.labelers(preferences.labelers)
        account.preferences = preferences
        account.moderation = preferences.moderationAsKept(account.did, keeping)
    }

    /** Something learned of an account kept for next time. */
    private fun note(account: AccountContext, change: LastKnown.() -> LastKnown) {
        if (accounts.none { it === account }) return
        val next = known + (account.did to (known[account.did] ?: LastKnown()).change())
        if (next == known) return
        known = next
        knownFile.keep(next, scope)
    }

    /**
     * Who someone is as they were last seen here (beside a post, in a list), by DID: their profile opens with their name
     * and picture at once, rather than waiting for the rest, as on the web.
     */
    val seen = ConcurrentHashMap<String, ProfileBasic>()

    /** Posts just tapped to open their thread, by address: shown at once, at the top, while their thread comes. Taken as it opens. */
    val opening = ConcurrentHashMap<String, PostView>()

    /** What a reply opened from a feed answers, as the feed brought it, by the reply's address: shown above it at once too. */
    val answering = ConcurrentHashMap<String, PostView>()

    /** An account whose sign-in has run out, or doesn't cover its settings, while it's asked to be signed in again. */
    var signInAgain by mutableStateOf<AccountContext?>(null)

    /**
     * An account's sign-in has run out, for good: it's asked to be signed in again, once, its handle filled in. Its tabs
     * stay as they are meanwhile; it's gone at the next launch if it isn't signed in again.
     */
    private fun expired(did: String) {
        val account = accounts.firstOrNull { it.did == did } ?: return
        if (account.expired) return
        account.expired = true
        if (signInAgain == null) signInAgain = account
    }

    /** An account's picture and name, its settings, and its pinned feeds as tabs; its drafts brought together with Bluesky's. */
    fun refresh(account: AccountContext, settings: Boolean = true) {
        scope.launch { draftSyncing.refresh(account) }
        scope.launch { readProfile(account) }
        if (settings) scope.launch { readSettings(account) }
    }

    private suspend fun readProfile(account: AccountContext) {
        val who = quietly { account.client.profile(account.did) } ?: return
        account.profile = who
        note(account) { copy(who = RecentPerson(who.did, who.handle, who.displayName, who.avatar)) }
    }

    /**
     * An account's settings (its mutes, muted words, hidden posts, labelers, pinned feeds), and what follows from them.
     * Not read, it's tried again later (see [settleSettings]), as the iOS app does: 45 seconds after the first failure,
     * twice as long after each since, up to half an hour, so a server that keeps refusing isn't asked every minute.
     */
    private suspend fun readSettings(account: AccountContext) {
        if (account.readingSettings) {
            account.readSettingsAgain = true
            return
        }
        account.readingSettings = true
        // Come late, its feeds read without them meanwhile.
        val late = account.settingsFailures > 0
        val first = !account.settingsRead
        var read: Boolean
        try {
            do {
                account.readSettingsAgain = false
                read = false
                val body = preferencesOf(account)
                val preferences = body?.let { quietly { AccountPreferences.read(it) } } ?: continue
                settle(account, preferences)
                note(account) { copy(preferences = body) }
                scope.launch {
                    postsFirst()
                    quietly { showPinned(preferences, account) }
                }
                account.moderation = account.client.moderation(preferences, account.did, keeping)
                account.settingsRead = true
                read = true
            } while (account.readSettingsAgain)
            val byHand = read && account.feedsOutdated
            if (byHand) account.feedsOutdated = false
            // Not at every try while its labelers can't be read.
            if (byHand || (read && late && (first || !account.settingsMissing))) feedsChanged(account, byHand)
            if (account.settingsMissing) {
                account.settingsFailures++
                val wait = (45_000L shl (account.settingsFailures - 1).coerceAtMost(6)).coerceAtMost(30 * 60_000L)
                account.settingsNextTry = SystemClock.elapsedRealtime() + wait
            } else {
                account.settingsFailures = 0
                account.settingsNextTry = 0L
            }
        } finally {
            account.readingSettings = false
        }
    }

    /**
     * An account's preferences as its server has them, or none if they couldn't be read. Refused by one set up with another
     * AppView than Bluesky's (Blacksky's, say), to a sign-in that doesn't cover that: it's asked to be signed in again, once.
     */
    private suspend fun preferencesOf(account: AccountContext): JsonObject? = try {
        account.pds?.preferencesAsKept()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (refusal: Exception) {
        if (refusal is XrpcError && refusal.status == 403 && !mayKeepPreferences(account.session?.allowed) && !account.settingsRefused) {
            Log.w(TAG, "settings refused: $refusal")
            account.settingsRefused = true
            if (signInAgain == null) signInAgain = account
        }
        null
    }

    /** An account's tabs brought in line with the feeds pinned in its preferences: one that can't be read just now stays as it was. */
    private suspend fun showPinned(preferences: AccountPreferences, account: AccountContext) {
        val had = tabs.ordered(account.did).filter { it.pinned }.map { PinnedFeed(it.root.route, it.root.title, it.root.image) }
        val pinned = account.client.pinnedFeeds(preferences, had)
        // Signed out meanwhile: no tabs of its.
        if (accounts.any { it === account }) changeTabs { setPinned(pinned, account.did) }
    }

    /**
     * The same, from its preferences read afresh, once they've been changed from here. The change is made whether or not
     * they can be: tabs that couldn't follow it do the next time.
     */
    suspend fun followPinned(account: AccountContext) {
        val preferences = quietly { account.pds?.preferences() } ?: return
        if (account.preferences != null) account.preferences = preferences
        quietly { showPinned(preferences, account) }
    }

    /** What an account's feeds leave out has been changed from here, in its settings: they go by them once they've been read again. */
    fun settingsChanged(account: AccountContext) {
        account.feedsOutdated = true
        refresh(account)
    }

    /**
     * What an account's feeds leave out has changed (a word or a list muted, what its Following shows): those open let go of,
     * to be read again as they're next looked at. But the page in front, and unless it was changed `byHand` the one beside it,
     * which would go back to its top unasked: what it has is gone over again where it is.
     */
    fun feedsChanged(
        account: AccountContext, byHand: Boolean = true,
        which: (Route) -> Boolean = { it == Route.Following || it is Route.Feed || it is Route.FeedList },
    ) {
        val shown = listOfNotNull(tabs.activeTab, tabs.beside?.takeIf { !byHand && tabs.sideBySide }?.let(tabs::tab)).map { it.current.id }
        for (tab in tabs.tabs.filter { it.account == account.did }) {
            for (page in (listOf(tab.root) + tab.path).filter { which(it.route) }) {
                val key = "${account.did} ${page.id}"
                if (page.id in shown) feedIn(pageStates[key])?.goOver(account) else pageStates.remove(key)
            }
        }
    }

    /** Whether the phone can reach the internet just now: settings that couldn't be read wait for it. */
    private var online = true

    /** Told as the phone's back online, or on another network: what couldn't be loaded is asked for again (see `OnceBackOnline`). */
    val backOnline: SharedFlow<Unit> get() = returns
    private val returns = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /**
     * Reads again the settings of each account whose couldn't be read, once its wait is over and the phone's online; at
     * once (`now`), as it comes back online. Asked every little while, as the app comes to the front, and as the phone's
     * back online.
     */
    fun settleSettings(now: Boolean = false) {
        if (!watching) return
        for (account in accounts) {
            if (!account.settingsMissing || account.readingSettings || account.expired || account.settingsRefused || account.session == null) continue
            if (!now && (!online || SystemClock.elapsedRealtime() < account.settingsNextTry)) continue
            scope.launch { readSettings(account) }
            if (account.profile == null) scope.launch { readProfile(account) }
        }
    }

    /** Watches whether the phone's online, for what couldn't be loaded; and asks after settings that couldn't be read every little while. */
    private fun watchSettings() {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        online = connectivity?.activeNetwork != null
        runCatching {
            connectivity?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                /** The network last found to reach the internet: joined, one may take a moment to. */
                private var proven: Network? = null

                override fun onAvailable(network: Network) {
                    scope.launch {
                        val back = !online
                        online = true
                        if (back) settleSettings(now = true)
                        returns.tryEmit(Unit)
                    }
                }

                override fun onCapabilitiesChanged(network: Network, has: NetworkCapabilities) {
                    if (network == proven || !has.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return
                    proven = network
                    returns.tryEmit(Unit)
                }

                override fun onLost(network: Network) {
                    scope.launch { online = false }
                }
            })
        }.onFailure { Log.w(TAG, "connectivity not watched", it) }
        scope.launch {
            while (true) {
                delay(15_000)
                settleSettings()
            }
        }
    }

    /** The app put away: what's waiting to be told to feeds goes now, not lost. */
    fun putAway() {
        for (account in accounts) account.telling?.flush()
    }

    /**
     * Puts an account's pinned feeds in a new order, by their tabs' ids: here at once, then in its Bluesky preferences, so
     * Bluesky's own app has the same order. One after another, the last order the one kept; not saved, they go back to
     * the order the preferences have, and that's said.
     */
    fun reorderPinned(ids: List<String>, account: AccountContext, say: (String) -> Unit) {
        changeTabs { reorderPinned(ids, account.did) }
        val pds = account.pds ?: return
        val routes = tabs.ordered(account.did).filter { it.pinned }.map { it.root.route }
        scope.launch {
            try {
                savingOrder.withLock { pds.setPinnedOrder(routes) }
                quietly { pds.preferences() }?.let { if (account.preferences != null) account.preferences = it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w(TAG, "feed order not saved", failure)
                say("Couldn't save the order")
                followPinned(account)
            }
        }
    }

    private val savingOrder = Mutex()

    fun changeTabs(change: TabList.() -> Unit) {
        val next = tabs.copy()
        next.change()
        if (next == tabs) return
        tabs = next
        tabsFile.keep(next, scope)
        letGoOfPages()
    }

    /**
     * What pages closed or gone back from had read, let go of: a moment later, as one's still drawn while it leaves. But a
     * conversation with something of yours in it, typed or on its way, there when it's opened again.
     */
    private fun letGoOfPages() {
        leaving?.cancel()
        leaving = scope.launch {
            delay(3_000)
            val open = tabs.tabs.flatMapTo(mutableSetOf()) { tab -> (tab.path + tab.root).map { stateKey(it, tab.account) } }
            pageStates.filter { (key, state) -> key !in open && (state as? ConversationState)?.hasYours != true }.keys.forEach(pageStates::remove)
        }
    }

    private var leaving: Job? = null

    /** What a page's state is kept by: the page, or for a conversation, which conversation, however it was opened. */
    fun stateKey(page: Page, account: String): String =
        "$account " + ((page.route as? Route.Conversation)?.let { "chat ${it.id}" } ?: page.id)

    fun changeDrafts(change: DraftList.() -> Unit) {
        val old = drafts
        val next = old.copy()
        next.change()
        if (next == old) return
        drafts = next
        draftsFile.keep(next, scope)
        draftSyncing.noticeChanges(old, next)
        // Sent, or thrown away: nothing more is done for it.
        letGoOfWriters { next.drafts[it.id] == null }
    }

    /** What's being written lately, by draft and account: kept past its bar, so what's on its way (a post, a video) carries on. */
    private val writers = mutableMapOf<Pair<String, String>, Writer>()

    /** A draft's writer: the one it has already, or a new one; one it had as another account let go of. */
    fun writer(id: String, account: AccountContext, replyTo: PostView?): Writer {
        letGoOfWriters { it.id == id && it.account !== account && !it.sending }
        return writers.getOrPut(id to account.did) { Writer(this, account, id, replyTo) }.apply { sync() }
    }

    private fun letGoOfWriters(which: (Writer) -> Boolean) {
        val gone = writers.filterValues(which)
        writers.keys.removeAll(gone.keys)
        gone.values.forEach(Writer::letGo)
    }

    /** Whether there's something in a draft to keep, pictures still being made ready for it included. */
    fun hasSomething(id: String): Boolean = drafts.worthKeeping(id) || writers.values.any { it.id == id && it.preparingAny }

    /** Whether a draft's on its way out. */
    fun isSending(id: String): Boolean = writers.values.any { it.id == id && it.sending }

    /** Drafts with nothing in them let go of, but for one whose pictures are still being made ready. */
    fun pruneDrafts() {
        if (writers.values.none { it.preparingAny }) changeDrafts { prune() }
    }

    /** Told how a post went, from wherever it was sent: what's on screen (see ParfaitRoot) says so. */
    var whenSent: (Sending) -> Unit = {}

    /** Told when someone replies to, mentions or quotes an account here while the app's on screen: what's there says so. */
    var whenTalkedTo: (PushedNotification, PushStory) -> Unit = { _, _ -> }

    /** A draft's pictures and video let go of: it's gone. */
    fun forgetFiles(draft: Draft) = draft.files.forEach(draftFiles::delete)

    /** Keeps a search among the account's recent ones: at the top, once, the oldest let go past six. */
    fun searched(account: String, words: String) {
        val now = (listOf(words) + recentSearches[account].orEmpty().filter { it != words }).take(MOST_RECENT)
        keepRecent(recentSearches + (account to now))
    }

    fun forgetSearch(account: String, words: String) {
        keepRecent(recentSearches + (account to recentSearches[account].orEmpty().filter { it != words }))
    }

    /** Someone opened from search: first among the people searched for, and only once. */
    fun openedFromSearch(account: String, who: ProfileBasic) {
        val person = RecentPerson(who.did, who.handle, who.displayName, who.avatar)
        keepRecentPeople(recentPeople + (account to (listOf(person) + recentPeople[account].orEmpty().filter { it.did != who.did }).take(MOST_PEOPLE)))
    }

    fun forgetPerson(account: String, did: String) {
        keepRecentPeople(recentPeople + (account to recentPeople[account].orEmpty().filter { it.did != did }))
    }

    /** All of an account's recent searches and people gone, as Clear has it. */
    fun clearRecent(account: String) {
        keepRecent(recentSearches - account)
        keepRecentPeople(recentPeople - account)
    }

    private fun keepRecentPeople(next: Map<String, List<RecentPerson>>) {
        recentPeople = next
        recentPeopleFile.keep(next, scope)
    }

    /**
     * Whether an account has opened this profile, feed, list or starter pack before, as it's opened now, and noted that it
     * has: someone or something new opens with what it is over what's in it; once known, straight on what's in it.
     */
    fun seenBefore(account: String, id: String): Boolean {
        val ids = seenPages[account].orEmpty()
        val next = seenPages + (account to (ids.filter { it != id } + id).takeLast(MOST_SEEN))
        seenPages = next
        seenFile.keep(next, scope)
        return id in ids
    }

    private fun keepRecent(next: Map<String, List<String>>) {
        recentSearches = next
        recentFile.keep(next, scope)
    }

    /**
     * Something done to an account, carried through even when what asked for it goes meanwhile: a menu, which
     * closes as it's chosen, or a row scrolled away.
     */
    fun act(work: suspend () -> Unit) {
        scope.launch { work() }
    }

    /** Work under way that something may wait on later, carried on whatever asked for it goes: a video going up. */
    fun <T> later(work: suspend () -> T): Deferred<T> = scope.async { work() }

    /** Opens a page over the one in front, in its tab. */
    fun push(route: Route, title: String, image: String? = null) = changeTabs { push(Page(route, title, image)) }

    /** Opens a feed or a list over the one in front, or one of the account's pinned ones in its own tab. */
    fun openFeed(route: Route, title: String, image: String? = null) = changeTabs { openFeed(Page(route, title, image)) }

    /** The same, once something's been asked first: not if another account's come to the front meanwhile, as it'd open as that one. */
    fun pushAs(account: AccountContext, route: Route, title: String, image: String? = null) {
        if (front === account) push(route, title, image)
    }

    /** Something thrown away here, a list or a starter pack: each tab back to before its page, or closed if it began there. */
    fun gone(route: Route) = changeTabs {
        for (tab in tabs) {
            val at = tab.path.indexOfFirst { it.route == route }
            if (at >= 0) setPath(tab.path.take(at), tab.id)
            else if (tab.root.route == route && !tab.pinned) close(tab.id)
        }
    }

    // Signing in

    /** Starts a sign-in for an account, by handle: the server's own page is opened for the person to approve it. */
    fun signIn(handle: String) {
        if (signingIn) return
        signingIn = true
        signInError = null
        scope.launch {
            try {
                val pending = flow.begin(handle)
                withContext(Dispatchers.IO) {
                    // One sign-in under way at a time: one begun before and never finished goes, its key with it.
                    dropPending()
                    sealed.write(PENDING, ParfaitJson.encodeToString(PendingAuthorization.serializer(), pending).encodeToByteArray())
                }
                pages.emit(SignInPage(pending.url))
            } catch (error: Exception) {
                Log.w(TAG, "sign-in: $error", error)
                signInError = trouble(error, "Couldn't sign in. Try again in a moment.")
                signingIn = false
            }
        }
    }

    /** Finishes a sign-in with the address the person was sent back to. */
    fun finishSignIn(callback: String) {
        finishing = true
        scope.launch {
            try {
                val pending = withContext(Dispatchers.IO) { sealed.read(PENDING) }
                    ?.let { ParfaitJson.decodeFromString(PendingAuthorization.serializer(), it.decodeToString()) }
                    ?: throw IllegalStateException("Couldn't finish signing in. Try again.")
                val data = flow.finish(pending, callback)
                withContext(Dispatchers.IO) { sealed.delete(PENDING) }
                // The app may have been closed meanwhile, and only be starting again.
                read.await()
                // One already here, its sign-in run out most likely: it carries on as it was, its tabs and settings as they are.
                val here = accounts.firstOrNull { it.did == data.did }
                val session = here?.session
                if (here != null && session != null) {
                    session.resume(data)
                    here.expired = false
                    here.settingsRefused = false
                    if (signInAgain === here) signInAgain = null
                    arrivals.emit(data.did)
                    refresh(here)
                    return@launch
                }
                withContext(Dispatchers.IO) { store.replace(data) }
                val account = contextFor(data)
                accounts = accounts.filter { it.did != data.did } + account
                keepAccountOrder()
                changeTabs {
                    // The guest's tabs go once someone's signed in: Discover is a feed of theirs to pin.
                    if (accounts.size == 1) removeAccount(TabList.GUEST)
                    // Until its own pinned feeds are read; one signed in again keeps the tabs it had.
                    if (ordered(data.did).isEmpty()) setPinned(listOf(PinnedFeed.FOLLOWING), data.did)
                    activateLast(data.did)
                }
                arrivals.emit(data.did)
                refresh(account)
            } catch (error: Exception) {
                Log.w(TAG, "sign-in: $error", error)
                signInError = trouble(error, "Couldn't sign in. Try again in a moment.")
                // Refused, or untrustworthy: that sign-in's over, and its key goes. An answer to another sign-in, or
                // one lost on the way, leaves it to be finished still.
                if (error is OAuthError && error !is OAuthError.OtherSignIn) withContext(NonCancellable + Dispatchers.IO) { dropPending() }
            } finally {
                signingIn = false
                finishing = false
            }
        }
    }

    /** The sign-in under way, if any, let go: its key too, made for it alone. */
    private fun dropPending() {
        val pending = runCatching {
            sealed.read(PENDING)?.let { ParfaitJson.decodeFromString(PendingAuthorization.serializer(), it.decodeToString()) }
        }.getOrNull()
        pending?.let { KeystoreKeys.delete(it.key) }
        sealed.delete(PENDING)
    }

    /** The person came back without approving: closed the page, say. */
    fun signInCancelled() {
        if (!signingIn || finishing) return
        signingIn = false
    }

    /** There's nothing on the phone to open a sign-in's page in. */
    fun noBrowser() {
        signInError = "You need a browser to sign in."
        signingIn = false
    }

    /** Your accounts put in another order, held and slid along their row, as the iOS app has it: kept between launches. */
    fun reorderAccounts(dids: List<String>) {
        accounts = dids.mapNotNull { did -> accounts.firstOrNull { it.did == did } } + accounts.filter { it.did !in dids }
        keepAccountOrder()
    }

    private fun keepAccountOrder() = keeping.set(ACCOUNT_ORDER_KEY, accounts.joinToString(",") { it.did })

    /** Signs an account out: off this phone at once, whatever the network does; then the servers are told, as it. */
    fun signOut(account: AccountContext) {
        account.session?.leave()
        accounts = accounts.filter { it.did != account.did }
        keepAccountOrder()
        pageStates.keys.filter { it.startsWith("${account.did} ") }.forEach(pageStates::remove)
        known = known - account.did
        knownFile.keep(known, scope)
        changeTabs {
            removeAccount(account.did)
            if (accounts.isEmpty()) setPinned(listOf(PinnedFeed.DISCOVER), TabList.GUEST)
        }
        scope.launch {
            // Not held up for long by a push server that's away: the sign-in's ended either way.
            withTimeoutOrNull(15_000) { pushing.unregister(account) }
            quietly { account.session?.signOut() }
        }
    }

    companion object {
        private const val TAG = "parfait"
        private const val PENDING = "pending"
        private const val LANGS_KEY = "lastLangs"
        private const val START_LANGS_KEY = "startLangs"
        private const val ACCOUNT_ORDER_KEY = "accountOrder"
        private const val THEME_KEY = "theme"
        private const val AUTOPLAY_KEY = "autoplay"
        private const val REQUIRE_ALT_KEY = "requireAlt"
        private const val ACCENT_KEY = "accentHue"
        /** By its first name, as it's kept on phones that chose it. */
        private const val SYSTEM_COLOURS_KEY = "systemAccent"
        private const val LEFT_HANDED_KEY = "leftHanded"
        private const val MOST_RECENT = 6
        private const val MOST_PEOPLE = 10
        private const val MOST_SEEN = 500
        private const val THREAD_TREE_KEY = "threadTree"
        private const val TOP_QUOTES_KEY = "topQuotes"
    }
}

/** An account as it was last known: who it is, and its settings, as Bluesky keeps them. */
@Serializable
private data class LastKnown(val who: RecentPerson? = null, val preferences: JsonObject? = null)

/** Someone opened from search, as recent searches keep them: enough to show them again, and open them. */
@Serializable
data class RecentPerson(val did: String, val handle: String, val displayName: String? = null, val avatar: String? = null) {
    val basic: ProfileBasic get() = ProfileBasic(did, handle, displayName, avatar)

    /** With no name, the handle without what most of them end in, which says nothing of who it is: there's little room, as on the web. */
    val name: String get() = basic.givenName ?: handle.removeSuffix(".bsky.social")
}
