package social.parfait.android

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.setValue
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import social.parfait.android.ui.GeneratedAlt
import social.parfait.android.ui.Translations
import social.parfait.kit.Accent
import social.parfait.kit.AccountPreferences
import social.parfait.kit.Bluesky
import social.parfait.kit.DraftList
import social.parfait.kit.HomeView
import social.parfait.kit.ModerationOptions
import social.parfait.kit.NotificationFilter
import social.parfait.kit.OAuthClient
import social.parfait.kit.OAuthError
import social.parfait.kit.OAuthFlow
import social.parfait.kit.OAuthSession
import social.parfait.kit.Page
import social.parfait.kit.ParfaitJson
import social.parfait.kit.PendingAuthorization
import social.parfait.kit.PinnedFeed
import social.parfait.kit.PostView
import social.parfait.kit.ProfileBasic
import social.parfait.kit.ReplySort
import social.parfait.kit.Route
import social.parfait.kit.Tab
import social.parfait.kit.TabList
import social.parfait.kit.XrpcClient
import social.parfait.kit.chat
import social.parfait.kit.moderation
import social.parfait.kit.notifications
import social.parfait.kit.pinnedFeeds
import social.parfait.kit.preferences
import social.parfait.kit.profile
import social.parfait.kit.quietly
import social.parfait.kit.saveReplySort
import social.parfait.kit.setPinnedOrder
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
) {
    var profile by mutableStateOf<ProfileBasic?>(null)
    var preferences by mutableStateOf<AccountPreferences?>(null)

    /** Telling the custom feeds that ask what's done with their posts, where it's signed in (see [FeedTelling]). */
    val telling: FeedTelling? by lazy { session?.let(::FeedTelling) }

    /**
     * How many times in a row its settings couldn't be read, when they're next asked, and whether they're being read
     * just now (see [AppModel.settleSettings]).
     */
    var settingsFailures = 0
    var settingsNextTry = 0L
    var readingSettings = false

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

    /** Asks whether there's anything new, counted as the list would show it, as the web and iOS apps do. */
    suspend fun checkUnread() {
        val viewer = viewer ?: return
        val count = client.unreadNotifications()
        if (count == 0) {
            unread = 0
            lastCounted = 0
        } else if (count != lastCounted) {
            lastCounted = count
            // Not known better, Bluesky's own count.
            unread = try {
                client.notifications(NotificationFilter.ALL, null, viewer, moderation).unread
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                count
            }
        }
    }

    /** The list's been read from the top and marked seen: nothing's new. */
    fun readNotifications() {
        unread = 0
        lastCounted = 0
    }

    /** Chat as it, through its own server to Bluesky's chat service; none for a guest. */
    val chat: XrpcClient? = session?.let { XrpcClient.chat(it) }

    /** What's happened in its chats, as Bluesky's chat log tells it: followed while something's looking. */
    val following: ChatFollowing? = chat?.let(::ChatFollowing)

    /** How many conversations have something unread: a gold dot on the chats button while there are any. */
    var chatUnread by mutableIntStateOf(0)

    /** Whether its sign-in has run out: nothing can be asked as it until it's signed in again. */
    var expired by mutableStateOf(false)

    val isGuest: Boolean get() = session == null
    val homeView: HomeView get() = preferences?.homeView ?: HomeView()
    /** The order chosen here, until its Bluesky preferences have it (or for a guest, who has none). */
    var chosenReplySort by mutableStateOf<ReplySort?>(null)
    val replySort: ReplySort get() = chosenReplySort ?: preferences?.replySort ?: ReplySort.TOP
    val viewer: String? get() = did.takeIf { !isGuest }

    /** What the bar and the list of accounts call it. */
    val name: String get() = profile?.name ?: if (isGuest) "Guest" else did
}

/** How the app looks: as the phone does, or always light, or always dark. */
enum class Theme(val title: String) { SYSTEM("As the phone is"), LIGHT("Light"), DARK("Dark") }

/** What's come to the app from outside it, to open once it's ready: a link, or words shared with it. */
sealed interface Arrival {
    data class Link(val url: String) : Arrival

    data class Words(val text: String) : Arrival
}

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

    /** Whether the accent follows Android's own, from Android 12: the hue of the phone's colours, from its wallpaper or style. */
    var systemAccent by mutableStateOf(keeping.get(SYSTEM_ACCENT_KEY) == "true")
        private set

    fun chooseSystemAccent(on: Boolean) {
        systemAccent = on
        keeping.set(SYSTEM_ACCENT_KEY, on.toString())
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

    /** The profiles, feeds, lists and starter packs each account has opened, the latest last: as the iOS app's SeenPages. */
    private var seenPages: Map<String, List<String>> = emptyMap()

    /** Signing in as the app published on parfait.social (its oauth-android-client-metadata.json). */
    private val flow = OAuthFlow(OAuthClient.published(), makeKey = { KeystoreKeys.make(context) })

    val guest = AccountContext(TabList.GUEST, XrpcClient.guest, null, null)

    var accounts by mutableStateOf<List<AccountContext>>(emptyList())
        private set
    var ready by mutableStateOf(false)
        private set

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

    /** A link opened with the app, or words shared with it, waiting to be opened once the app's ready. */
    var arriving by mutableStateOf<Arrival?>(null)

    /** Each page's state as it was left, by the page's own id: a feed scrolled down stays scrolled down. */
    val pageStates = mutableStateMapOf<String, Any>()

    fun context(did: String?): AccountContext = accounts.firstOrNull { it.did == did } ?: guest

    /** The last ask, from a tap on the tab or place already in front, for its page to go back to its top. */
    var toTop by mutableStateOf(social.parfait.android.ui.TopAsk())
        private set

    /** Takes the page in view in a tab back to its top; there already, refreshes it. */
    fun scrollToTop(tab: String) {
        toTop = social.parfait.android.ui.TopAsk(tab, toTop.count + 1)
    }

    /**
     * One of the account's places (its profile, notifications, chats), from its button: opened, or in front already, back
     * to the place's own page, then its top, as on the web and the iOS app.
     */
    fun openPlace(place: Tab.Place, page: Page, account: String) {
        val open = tabs.place(place, account)
        if (open != null && open.id == tabs.active) {
            if (open.path.isEmpty()) scrollToTop(open.id) else changeTabs { setPath(emptyList(), open.id) }
            return
        }
        changeTabs { openPlace(place, page, account) }
    }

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
            val pruned = drafts
            launch(Dispatchers.IO) { draftsFile.write(pruned) }
            // Files of drafts sent or thrown away since: let go of.
            val held = drafts.pictures.toSet()
            launch(Dispatchers.IO) { draftFiles.keepOnly(held) }
            recentSearches = withContext(Dispatchers.IO) { recentFile.read() } ?: emptyMap()
            recentPeople = withContext(Dispatchers.IO) { recentPeopleFile.read() } ?: emptyMap()
            seenPages = withContext(Dispatchers.IO) { seenFile.read() } ?: emptyMap()
            val kept = withContext(Dispatchers.IO) { store.accounts().mapNotNull { runCatching { store.load(it) }.getOrNull() } }
            // In the order they were put in, those not yet in it after.
            val order = keeping.get(ACCOUNT_ORDER_KEY).orEmpty().split(",")
            accounts = kept.sortedBy { order.indexOf(it.did).takeIf { at -> at >= 0 } ?: Int.MAX_VALUE }.map(::contextFor)
            if (accounts.isEmpty()) {
                changeTabs { if (tabs.isEmpty()) setPinned(listOf(PinnedFeed.DISCOVER), TabList.GUEST) }
            }
            ready = true
            accounts.forEach(::refresh)
            watchSettings()
        }
    }

    private fun contextFor(data: social.parfait.kit.OAuthSessionData): AccountContext {
        val did = data.did
        val session = OAuthSession(data, flow, store, expired = { scope.launch(Dispatchers.Main) { expired(did) } })
        return AccountContext(did, XrpcClient.bluesky(session), XrpcClient.pds(session), session)
    }

    /**
     * Who someone is as they were last seen here (beside a post, in a list), by DID: their profile opens with their name
     * and picture at once, rather than waiting for the rest, as on the web.
     */
    val seen = java.util.concurrent.ConcurrentHashMap<String, ProfileBasic>()

    /** Posts just tapped to open their thread, by address: shown at once, at the top, while their thread comes. Taken as it opens. */
    val opening = java.util.concurrent.ConcurrentHashMap<String, PostView>()

    /** What a reply opened from a feed answers, as the feed brought it, by the reply's address: shown above it at once too. */
    val answering = java.util.concurrent.ConcurrentHashMap<String, PostView>()

    /** An account whose sign-in has run out, while it's asked to be signed in again. */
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
    fun refresh(account: AccountContext) {
        scope.launch { draftSyncing.refresh(account) }
        scope.launch {
            quietly { account.profile = account.client.profile(account.did) }
            readSettings(account)
        }
    }

    /**
     * An account's settings (its mutes, muted words, hidden posts, labelers, pinned feeds), and what follows from them.
     * Not read, it's tried again later (see [settleSettings]), as the iOS app does: 45 seconds after the first failure,
     * twice as long after each since, up to half an hour, so a server that keeps refusing isn't asked every minute.
     */
    private suspend fun readSettings(account: AccountContext) {
        if (account.readingSettings) return
        account.readingSettings = true
        try {
            val preferences = runCatching { account.pds!!.preferences() }.onFailure { Log.w(TAG, "preferences", it) }.getOrNull()
            if (preferences == null) {
                account.settingsFailures++
                val wait = (45_000L shl (account.settingsFailures - 1).coerceAtMost(6)).coerceAtMost(30 * 60_000L)
                account.settingsNextTry = SystemClock.elapsedRealtime() + wait
                return
            }
            account.settingsFailures = 0
            account.settingsNextTry = 0L
            account.preferences = preferences
            val pinned = scope.async { runCatching { account.client.pinnedFeeds(preferences) }.getOrNull() }
            val moderation = scope.async { account.client.moderation(preferences, account.did, keeping) }
            account.moderation = moderation.await()
            account.client.acceptedLabelers?.dids = social.parfait.kit.Bluesky.labelers(preferences.labelers)
            pinned.await()?.let { feeds -> changeTabs { setPinned(feeds, account.did) } }
        } finally {
            account.readingSettings = false
        }
    }

    /** Whether the phone can reach the internet just now: settings that couldn't be read wait for it. */
    private var online = true

    /**
     * Reads again the settings of each account whose couldn't be read, once its wait is over and the phone's online; at
     * once (`now`), as it comes back online. Asked every little while, as the app comes to the front, and as the phone's
     * back online.
     */
    fun settleSettings(now: Boolean = false) {
        if (!ready) return
        for (account in accounts) {
            if (account.preferences != null || account.readingSettings || account.expired || account.session == null) continue
            if (!now && (!online || SystemClock.elapsedRealtime() < account.settingsNextTry)) continue
            scope.launch { readSettings(account) }
        }
    }

    /** Watches whether the phone's online, for settings that couldn't be read; and asks after them every little while. */
    private fun watchSettings() {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        online = connectivity?.activeNetwork != null
        runCatching {
            connectivity?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    scope.launch {
                        val back = !online
                        online = true
                        if (back) settleSettings(now = true)
                    }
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
            runCatching { savingOrder.withLock { pds.setPinnedOrder(routes) } }.onFailure {
                Log.w(TAG, "feed order not saved", it)
                say("Couldn't save the order")
                refresh(account)
            }
        }
    }

    private val savingOrder = Mutex()

    fun changeTabs(change: TabList.() -> Unit) {
        val next = tabs.copy()
        next.change()
        if (next == tabs) return
        tabs = next
        scope.launch(Dispatchers.IO) { tabsFile.write(next) }
    }

    fun changeDrafts(change: DraftList.() -> Unit) {
        val old = drafts
        val next = old.copy()
        next.change()
        if (next == old) return
        drafts = next
        scope.launch(Dispatchers.IO) { draftsFile.write(next) }
        draftSyncing.noticeChanges(old, next)
    }

    /** A draft's pictures and video let go of: it's gone. */
    fun forgetFiles(draft: social.parfait.kit.Draft) {
        for (image in draft.images) {
            draftFiles.delete(image.id)
            draftFiles.delete(image.original)
        }
        draft.video?.let { draftFiles.delete(it.id) }
    }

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
        scope.launch(Dispatchers.IO) { recentPeopleFile.write(next) }
    }

    /**
     * Whether an account has opened this profile, feed, list or starter pack before, as it's opened now, and noted that it
     * has: someone or something new opens with what it is over what's in it; once known, straight on what's in it.
     */
    fun seenBefore(account: String, id: String): Boolean {
        val ids = seenPages[account].orEmpty()
        val next = seenPages + (account to (ids.filter { it != id } + id).takeLast(MOST_SEEN))
        seenPages = next
        scope.launch(Dispatchers.IO) { seenFile.write(next) }
        return id in ids
    }

    private fun keepRecent(next: Map<String, List<String>>) {
        recentSearches = next
        scope.launch(Dispatchers.IO) { recentFile.write(next) }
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
                signInError = trouble(error)
                signingIn = false
            }
        }
    }

    /** What went wrong signing in, in words: the network's own errors name hosts and sockets. */
    private fun trouble(error: Exception): String = when (error) {
        is IOException -> "Couldn't reach the server. Check the connection and try again."
        else -> error.message ?: "Couldn't sign in."
    }

    /** Finishes a sign-in with the address the person was sent back to. */
    fun finishSignIn(callback: String) {
        finishing = true
        scope.launch {
            try {
                val pending = withContext(Dispatchers.IO) { sealed.read(PENDING) }
                    ?.let { ParfaitJson.decodeFromString(PendingAuthorization.serializer(), it.decodeToString()) }
                    ?: throw IllegalStateException("No sign-in was under way.")
                val data = flow.finish(pending, callback)
                withContext(Dispatchers.IO) {
                    sealed.delete(PENDING)
                    // Signed in again as an account already here: the old sign-in's key goes.
                    store.load(data.did)?.let { old -> if (old.key.stored != data.key.stored) KeystoreKeys.delete(old.key) }
                    store.save(data)
                }
                // One already here whose sign-in ran out: it carries on as it was, its tabs and settings as they are.
                val here = accounts.firstOrNull { it.did == data.did }
                val session = here?.session
                if (here != null && session != null && here.expired) {
                    session.resume(data)
                    here.expired = false
                    if (signInAgain === here) signInAgain = null
                    arrivals.emit(data.did)
                    refresh(here)
                    return@launch
                }
                val account = contextFor(data)
                accounts = accounts.filter { it.did != data.did } + account
                keepAccountOrder()
                changeTabs {
                    // The guest's tabs go once someone's signed in: Discover is a feed of theirs to pin.
                    if (accounts.size == 1) removeAccount(TabList.GUEST)
                    setPinned(listOf(PinnedFeed.FOLLOWING), data.did)
                    activateLast(data.did)
                }
                arrivals.emit(data.did)
                refresh(account)
            } catch (error: Exception) {
                Log.w(TAG, "sign-in: $error", error)
                signInError = trouble(error)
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

    /** Your accounts put in another order, held and slid along their row, as the iOS app has it: kept between launches. */
    fun reorderAccounts(dids: List<String>) {
        accounts = dids.mapNotNull { did -> accounts.firstOrNull { it.did == did } } + accounts.filter { it.did !in dids }
        keepAccountOrder()
    }

    private fun keepAccountOrder() = keeping.set(ACCOUNT_ORDER_KEY, accounts.joinToString(",") { it.did })

    fun signOut(account: AccountContext) {
        scope.launch {
            account.session?.signOut()
            accounts = accounts.filter { it.did != account.did }
            keepAccountOrder()
            changeTabs {
                removeAccount(account.did)
                if (accounts.isEmpty()) setPinned(listOf(PinnedFeed.DISCOVER), TabList.GUEST)
            }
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
        private const val ACCENT_KEY = "accentHue"
        private const val SYSTEM_ACCENT_KEY = "systemAccent"
        private const val LEFT_HANDED_KEY = "leftHanded"
        private const val MOST_RECENT = 6
        private const val MOST_PEOPLE = 10
        private const val MOST_SEEN = 500
        private const val THREAD_TREE_KEY = "threadTree"
        private const val TOP_QUOTES_KEY = "topQuotes"
    }
}

private fun TabList.isEmpty(): Boolean = tabs.isEmpty()

/** Someone opened from search, as recent searches keep them: enough to show them again, and open them. */
@Serializable
data class RecentPerson(val did: String, val handle: String, val displayName: String? = null, val avatar: String? = null) {
    val basic: ProfileBasic get() = ProfileBasic(did, handle, displayName, avatar)
    val name: String get() = displayName?.takeIf { it.isNotBlank() } ?: handle
}
