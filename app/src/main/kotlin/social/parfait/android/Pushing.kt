package social.parfait.android

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.unifiedpush.android.connector.UnifiedPush
import social.parfait.kit.Keeping
import social.parfait.kit.NotificationPreferences
import social.parfait.kit.PushDevice
import social.parfait.kit.PushKind
import social.parfait.kit.PushServer
import social.parfait.kit.PushStory
import social.parfait.kit.PushedNotification
import social.parfait.kit.XrpcError
import social.parfait.kit.moderationAsKept
import social.parfait.kit.notificationPreferences
import social.parfait.kit.preferences
import social.parfait.kit.pushedFrom
import social.parfait.kit.quietly
import social.parfait.kit.story

/**
 * Notifications pushed to this phone, through parfait's own push server: each account signed in here is registered with
 * it, again each time the app starts, and when the phone's address, what the account wants pushed or who from changes;
 * unregistered as it signs out.
 *
 * What carries them to the phone is UnifiedPush: an app the person has chosen for it, or Google Play services.
 */
class Pushing(
    private val context: Context,
    private val keeping: Keeping,
    private val scope: CoroutineScope,
    private val whenTalkedTo: (PushedNotification, PushStory) -> Unit,
    /** Waits while the app's opening, for what's on screen to go first. */
    private val postsFirst: suspend () -> Unit,
    /** The accounts signed in here, once they've been read. */
    private val accounts: suspend () -> List<AccountContext>,
) {
    /** Whether an account's notifications can be pushed here, or what's to be done first. */
    enum class Standing {
        /** Not known yet, or the server doesn't push to Android: nothing to say. */
        UNKNOWN,

        /** Nothing on the phone to carry them. */
        NO_CARRIER,

        /** Signed in before parfait asked to push: only a new sign-in brings it. */
        SIGN_IN_AGAIN,

        /** The phone has notifications turned off for parfait. */
        TURNED_OFF,
        READY,
    }

    private val server = PushServer(BuildConfig.PUSH_SERVER.toHttpUrl())
    private val notices = PushedNotices(context)

    /**
     * Whether the app's on screen: what comes then is its own to say, not Android's over it. Someone talking to an account
     * here, quietly, by [whenTalkedTo]; the rest, by its bell alone.
     */
    var onScreen = false

    /** The key the push server signs with, once it's been read. */
    private var key by mutableStateOf<String?>(null)
    private var allowed by mutableStateOf(false)
    private var carried by mutableStateOf(false)

    /** Accounts whose sign-in wasn't granted pushes, by what it says or their server does. */
    private var unpermitted by mutableStateOf<Set<String>>(emptySet())

    /** What each account wants pushed, as changed here. */
    private var chosen by mutableStateOf<Map<String, Set<PushKind>>>(emptyMap())

    /** Where the phone's pushed to, once its push service has said. */
    private var device: PushDevice? = null

    /** The phone's address has been asked for, and not lost since. */
    private var asked = false
    private var starting = false

    /** Asked to start again while it was: someone signed in meanwhile, say. */
    private var startAgain = false

    /** What each account was last registered with since the app started: not asked again unless that changes. */
    private val registered = ConcurrentHashMap<String, Registration>()

    /**
     * Who each account wants each kind from, by its Bluesky settings, once they've been read: the server can't read them,
     * and can't tell who to leave out without.
     */
    private val from = ConcurrentHashMap<String, Map<String, String>>()

    /** Held for each account while the server's told something of it, so that it hears the last change last. */
    private val telling = ConcurrentHashMap<String, Mutex>()

    private data class Registration(val device: PushDevice, val kinds: Set<PushKind>, val from: Map<String, String>?)

    fun standing(account: AccountContext): Standing = when {
        key == null || account.isGuest -> Standing.UNKNOWN
        !carried -> Standing.NO_CARRIER
        account.did in unpermitted -> Standing.SIGN_IN_AGAIN
        !allowed -> Standing.TURNED_OFF
        else -> Standing.READY
    }

    /**
     * Sets pushes up, or carries on with what's left of it: as the app comes to the front, and as someone signs in. The
     * person's asked once whether they may be shown (`ask`), when there's someone here they can come for.
     */
    fun start(activity: Activity, ask: () -> Unit) {
        if (starting) {
            startAgain = true
            return
        }
        starting = true
        scope.launch {
            try {
                val here = accounts().ifEmpty { return@launch }
                unpermitted = here.filterNot { PushServer.mayRegister(it.session?.data?.scope.orEmpty()) }.map { it.did }.toSet()
                val signedWith = key ?: quietly { server.key() } ?: return@launch
                carried = withContext(Dispatchers.IO) { UnifiedPush.getDistributors(context).isNotEmpty() }
                allowed = notices.allowed
                key = signedWith
                if (!carried || here.all { it.did in unpermitted }) return@launch
                if (!allowed) {
                    // Turned off since: the phone isn't woken for what won't be shown.
                    if (UnifiedPush.getSavedDistributor(context) != null) stop()
                    if (keeping.get(ASKED) == null) {
                        keeping.set(ASKED, "true")
                        ask()
                    }
                    return@launch
                }
                if (asked) return@launch registerAll()
                // Not asked twice while the app's running, should the person choose nothing.
                asked = true
                notices.prepare()
                UnifiedPush.tryUseCurrentOrDefaultDistributor(activity) { found -> if (found) UnifiedPush.register(context, vapid = signedWith) }
            } finally {
                starting = false
                if (startAgain) {
                    startAgain = false
                    start(activity, ask)
                }
            }
        }
    }

    /** Lets go of the phone's address: what's still sent there goes nowhere, and the server drops it. */
    private fun stop() {
        UnifiedPush.unregister(context)
        lost()
    }

    /** The phone's push service has given it an address: every account is registered with it. */
    fun received(at: PushDevice) {
        device = at
        keeping.set(ADDRESS, at.address)
        scope.launch { registerAll() }
    }

    /** The phone has no address any more, or couldn't be given one: asked for again as the app next comes to the front. */
    fun lost() {
        device = null
        asked = false
        registered.clear()
    }

    private suspend fun registerAll() {
        postsFirst()
        for (account in accounts()) scope.launch { register(account) }
    }

    /** Registers an account, unless it's been registered as it is already. */
    private suspend fun register(account: AccountContext) {
        val pds = account.pds ?: return
        val did = account.did
        telling.getOrPut(did, ::Mutex).withLock {
            val device = device ?: return
            if (account.expired || did in unpermitted) return
            if (from[did] == null) {
                // Not over a change made here while it was being read.
                quietly { account.client.notificationPreferences() }?.let { from.putIfAbsent(did, it.pushedFrom) }
            }
            val wanted = Registration(device, kinds(did), from[did])
            if (registered[did] == wanted) return
            try {
                server.register(pds, wanted.device, wanted.kinds, wanted.from)
                registered[did] = wanted
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (error is XrpcError && error.status == 403 && error.error == "ScopeMissingError") unpermitted += did
                Log.w(TAG, "not registered for pushes: $error")
            }
        }
    }

    /**
     * Stops an account's notifications coming here as it signs out: as it, while it can. Tried a few times, as there's no
     * asking later; after a registration still on its way.
     */
    suspend fun unregister(account: AccountContext) {
        val did = account.did
        notices.clear(did)
        chosen -= did
        keeping.set(KINDS + did, "")
        // The last one here: nothing's to come at all.
        if (accounts().isEmpty()) stop()
        telling.getOrPut(did, ::Mutex).withLock {
            registered -= did
            from -= did
            val address = keeping.get(ADDRESS) ?: return
            val pds = account.pds?.takeIf { did !in unpermitted } ?: return
            for (wait in listOf(0, 2, 6)) {
                delay(wait * 1000L)
                if (quietly { server.unregister(pds, address) } != null) return
            }
        }
    }

    /** What an account wants pushed: everything until it's chosen otherwise. */
    fun kinds(did: String): Set<PushKind> = chosen[did] ?: keeping.get(KINDS + did)?.takeIf { it.isNotEmpty() }
        ?.split(",")?.let { kept -> PushKind.entries.filter { it.rawValue in kept }.toSet() } ?: PushKind.entries.toSet()

    /** Chooses whether an account wants a kind pushed here, and tells the server. */
    fun choose(kind: PushKind, on: Boolean, account: AccountContext) {
        val now = if (on) kinds(account.did) + kind else kinds(account.did) - kind
        chosen += account.did to now
        // None of them, kept as that rather than as nothing chosen.
        keeping.set(KINDS + account.did, now.joinToString(",") { it.rawValue }.ifEmpty { "none" })
        scope.launch { register(account) }
    }

    /** An account's notification settings, changed here: the server's told who each kind is from now. */
    fun changed(preferences: NotificationPreferences, account: AccountContext) {
        from[account.did] = preferences.pushedFrom
        scope.launch { register(account) }
    }

    /** Reads a pushed notification as its account, and shows it: not at all where the account's settings would hide it. */
    suspend fun show(pushed: PushedNotification) {
        if (!notices.allowed) return
        // Signed out of since it was sent, it's no one's here.
        val account = accounts().firstOrNull { it.did == pushed.recipient } ?: return
        val story = try {
            account.client.story(pushed) {
                quietly { account.pds?.preferences() }?.moderationAsKept(account.did, keeping) ?: account.moderation
            } ?: return
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "push not read: $error")
            null
        }
        // Signed out of while it was read.
        if (accounts().none { it.did == pushed.recipient }) return
        if (!onScreen) notices.show(pushed, story, account.profile?.handle?.takeIf { accounts().size > 1 })
        else if (story != null && pushed.kind?.isTalking == true) whenTalkedTo(pushed, story)
    }

    /** Takes away what was pushed for an account, once it's been read in the app. */
    fun read(did: String) = notices.clear(did)

    private companion object {
        const val TAG = "parfait"
        const val ASKED = "pushAsked"
        const val ADDRESS = "pushAddress"
        const val KINDS = "pushKinds."
    }
}
