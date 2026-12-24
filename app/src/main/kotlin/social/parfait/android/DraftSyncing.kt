package social.parfait.android

import android.util.Log
import java.time.Instant
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import social.parfait.kit.Draft
import social.parfait.kit.DraftList
import social.parfait.kit.DraftSync
import social.parfait.kit.Keeping
import social.parfait.kit.TabList
import social.parfait.kit.XrpcClient
import social.parfait.kit.XrpcError
import social.parfait.kit.createDraft
import social.parfait.kit.deleteDraft
import social.parfait.kit.posts
import social.parfait.kit.quietly
import social.parfait.kit.remoteDrafts
import social.parfait.kit.updateDraft

/**
 * Drafts kept on Bluesky as well as here, as the web and the iOS app keep them (see [DraftSync]), so they follow the
 * account to Bluesky's app and back. Each new post or quote changed here is sent once it rests; one sent or thrown away is
 * taken off Bluesky too; one put back is made there again. Brought together with Bluesky's as the app starts and as the
 * drafts are looked at. Replies stay here alone.
 *
 * Used from the main thread alone.
 */
class DraftSyncing(private val model: AppModel, private val keeping: Keeping, private val scope: CoroutineScope) {
    /** This phone, as Bluesky's drafts name where each was written. */
    val device: String = keeping.get(DEVICE_KEY) ?: UUID.randomUUID().toString().also { keeping.set(DEVICE_KEY, it) }

    /** Each draft's wait for typing to rest, and its sendings, one after another. */
    private val resting = mutableMapOf<String, Job>()
    private val sending = mutableMapOf<String, Mutex>()

    /** Drafts let go here because they'd gone from Bluesky: nothing to take off there. */
    private val droppedThere = mutableSetOf<String>()

    /**
     * Drafts on Bluesky taken off from here, by id, and since when: while Bluesky still lists one, it's catching up, and
     * it's taken off again rather than brought back. Kept a day after that all the same: Bluesky's list can lag behind a
     * draft just made, and a taking off it timed out on may come through later, so one missing from a list once is no
     * sign it's gone for good.
     */
    private fun goneSince(account: String): Map<String, Long> =
        keeping.get("$GONE_KEY.$account")?.split(",")?.filter { it.isNotBlank() }?.associate { entry ->
            // Noted before they had a time: from now.
            entry.substringBefore('@') to (entry.substringAfter('@', "").toLongOrNull() ?: System.currentTimeMillis())
        }.orEmpty()

    private fun gone(account: String): Set<String> = goneSince(account).keys

    private fun keepGone(account: String, ids: Set<String>) {
        val was = goneSince(account)
        val now = System.currentTimeMillis()
        keepGoneSince(account, ids.associateWith { was[it] ?: now })
    }

    private fun keepGoneSince(account: String, since: Map<String, Long>) =
        keeping.set("$GONE_KEY.$account", since.entries.joinToString(",") { "${it.key}@${it.value}" })

    private fun client(account: String): XrpcClient? = model.context(account).takeIf { !it.isGuest }?.client

    /** What changed among the drafts, from one copy to the next: sent once it rests, or taken off Bluesky. */
    fun noticeChanges(old: DraftList, now: DraftList) {
        val roots = (old.drafts.values + now.drafts.values)
            .filter { it.account != TabList.GUEST && !it.isReply && it.partOf == null }
            .map { it.id }.toSet()
        for (id in roots) {
            val was = old.parts(id)
            val then = now.parts(id)
            if (was == then) continue
            // Carried to another of your accounts: taken off the first's Bluesky drafts, made on the other's.
            val carriedFrom = was.firstOrNull()?.account?.takeIf { then.isNotEmpty() && it != then.first().account }
            if (carriedFrom != null) {
                val had = was.first().remoteId
                if (had != null && client(carriedFrom) != null) forget(carriedFrom, had)
                if (client(then.first().account) != null) schedule(id)
                continue
            }
            val account = (then.firstOrNull() ?: was.first()).account
            if (client(account) == null) continue
            if (then.isEmpty()) {
                resting.remove(id)?.cancel()
                val had = was.firstOrNull()?.remoteId
                if (had != null && had !in droppedThere) forget(account, had)
            } else if (now.changedHere(id, device)) {
                schedule(id)
            }
        }
    }

    private fun schedule(id: String) {
        resting.remove(id)?.cancel()
        resting[id] = scope.launch {
            delay(1_500)
            resting.remove(id)
            sending.getOrPut(id) { Mutex() }.withLock { send(id) }
        }
    }

    /** Sends a draft as it is now: made on Bluesky, changed there, or taken off once there's nothing in it. */
    private suspend fun send(id: String) {
        val drafts = model.drafts
        val draft = drafts[id] ?: return
        val client = client(draft.account) ?: return
        val remote = DraftSync.remote(id, drafts, device) ?: return
        val sent = DraftSync.fingerprint(remote)
        if (sent == draft.syncedAs) return
        try {
            if (!drafts.worthKeeping(id)) {
                val remoteId = draft.remoteId ?: return
                keepGone(draft.account, gone(draft.account) + remoteId)
                client.deleteDraft(remoteId)
                model.changeDrafts { update(id) { it.copy(remoteId = null, syncedAs = null) } }
                Log.d(TAG, "empty draft taken off Bluesky")
                return
            }
            var remoteId = draft.remoteId
            if (remoteId != null) {
                try {
                    client.updateDraft(remoteId, remote)
                } catch (refused: XrpcError) {
                    // Refused: made anew only once Bluesky's list says it's gone from there, not for any refusal (being
                    // asked to slow down, say), which would leave the same draft there twice.
                    if (refused.status !in 400..499 || refused.status == 429) throw refused
                    val listed = quietly { client.remoteDrafts() } ?: throw refused
                    if (listed.any { it.id == remoteId }) throw refused
                    remoteId = null
                }
            }
            if (remoteId == null) {
                val asked = Instant.now()
                remoteId = try {
                    client.createDraft(remote)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (unanswered: Exception) {
                    // No answer (a connection dropped after the asking, say): it may have been made all the same, so it's
                    // looked for before being made again.
                    madeJustNow(client, remote, asked) ?: throw unanswered
                }
            }
            // Sent, thrown away, or carried to another of your accounts while it went: taken off there too.
            if (model.drafts[id]?.account != draft.account) {
                keepGone(draft.account, gone(draft.account) + remoteId)
                quietly { client.deleteDraft(remoteId) }
                return
            }
            // Thrown away and put back while it went: that copy's been taken off, so another's made.
            if (remoteId in gone(draft.account)) {
                model.changeDrafts { update(id) { it.copy(remoteId = null, syncedAt = null, syncedAs = null) } }
                return schedule(id)
            }
            model.changeDrafts { update(id) { it.copy(remoteId = remoteId, syncedAt = Instant.now(), syncedAs = sent) } }
            Log.d(TAG, "draft kept on Bluesky: $remoteId")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w(TAG, "draft not kept on Bluesky", failure)
        }
    }

    /** The draft just made on Bluesky when its answer didn't come back: this phone's, with these words, made since. */
    private suspend fun madeJustNow(client: XrpcClient, remote: JsonObject, asked: Instant): String? {
        val text = ((remote["posts"] as? JsonArray)?.firstOrNull() as? JsonObject)?.get("text")?.let { (it as? JsonPrimitive)?.content } ?: return null
        val listed = quietly { client.remoteDrafts() } ?: return null
        val known = model.drafts.drafts.values.mapNotNull { it.remoteId }.toSet()
        return listed
            .filter {
                it.id !in known && it.draft.deviceId == device && it.draft.posts.firstOrNull()?.text == text &&
                    !it.updatedAt.isBefore(asked.minusMillis(DraftSync.SKEW_MILLIS))
            }
            .maxByOrNull { it.updatedAt }?.id
    }

    private fun forget(account: String, remoteId: String) {
        val client = client(account) ?: return
        keepGone(account, gone(account) + remoteId)
        scope.launch {
            try {
                client.deleteDraft(remoteId)
                Log.d(TAG, "draft taken off Bluesky: $remoteId")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w(TAG, "draft not taken off Bluesky", failure)
            }
        }
    }

    /** Brings the account's drafts on Bluesky together with those here (see [DraftList.merge]); quietly nothing if Bluesky can't be reached. */
    suspend fun refresh(account: AccountContext) {
        if (account.isGuest) return
        val client = account.client
        // Those there already: one that gets there while it's asked won't be in the answer.
        val before = model.drafts.drafts.values.filter { it.account == account.did }.mapNotNull { it.remoteId }.toSet()
        val views = try {
            client.remoteDrafts(known = before)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w(TAG, "drafts not read from Bluesky", failure)
            return
        }
        // No longer listed, and a day on: done with.
        val listed = views.map { it.id }.toSet()
        val now = System.currentTimeMillis()
        val since = goneSince(account.did).filter { (id, at) -> id in listed || now - at < KEEP_GONE_MILLIS }
        keepGoneSince(account.did, since)
        val gone = since.keys
        val uris = views.mapNotNull { it.draft.posts.firstOrNull()?.quote?.uri }.distinct()
        val quotes = if (uris.isEmpty()) emptyMap() else uris.chunked(25).flatMap { some -> quietly { client.posts(some) } ?: emptyList() }.associate { it.uri to Draft.Quoted.of(it) }
        var outcome = DraftSync.Outcome()
        model.changeDrafts {
            outcome = merge(views, account.did, gone, device, before, quotes)
            // Gone from Bluesky already: nothing to take off there as they go here.
            droppedThere += outcome.dropped.mapNotNull { it.remoteId }
        }
        for (dropped in outcome.dropped) model.forgetFiles(dropped)
        for (id in outcome.push) schedule(id)
        for (remoteId in outcome.delete) forget(account.did, remoteId)
        Log.d(TAG, "drafts on Bluesky: ${views.size}, ${outcome.push.size} to send, ${outcome.dropped.size} gone")
    }

    private companion object {
        const val TAG = "parfait"
        const val DEVICE_KEY = "draftDevice"
        const val GONE_KEY = "draftsGone"
        const val KEEP_GONE_MILLIS = 24 * 60 * 60 * 1000L
    }
}
