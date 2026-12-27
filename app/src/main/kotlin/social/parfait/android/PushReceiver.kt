package social.parfait.android

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.unifiedpush.android.connector.FailedReason
import org.unifiedpush.android.connector.PushService
import org.unifiedpush.android.connector.data.PushEndpoint
import org.unifiedpush.android.connector.data.PushMessage
import social.parfait.kit.PushDevice
import social.parfait.kit.PushedNotification

/** What UnifiedPush tells the app, open or not: where it's to be pushed to, and each push as it comes. */
class PushReceiver : PushService() {
    private val model: AppModel get() = (application as ParfaitApplication).model

    override fun onNewEndpoint(endpoint: PushEndpoint, instance: String) {
        val keys = endpoint.pubKeySet ?: return
        model.pushing.received(PushDevice(endpoint.url, keys.pubKey, keys.auth))
    }

    override fun onMessage(message: PushMessage, instance: String) {
        if (message.decrypted) PushedNotification.read(message.content)?.let { PushJob.start(this, it) }
    }

    override fun onRegistrationFailed(reason: FailedReason, instance: String) {
        Log.w("parfait", "no pushes: $reason")
        model.pushing.lost()
    }

    override fun onUnregistered(instance: String) = model.pushing.lost()
}

/**
 * Reads a pushed notification as its account, then shows it. A job, as Android gives a push itself only a few seconds, and
 * Bluesky may take longer than that to have it listed; run at once, even while the phone's asleep.
 */
class PushJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val running = mutableMapOf<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val pushed = PushedNotification.read(params.extras.getString(PUSHED).orEmpty().encodeToByteArray()) ?: return false
        running[params.jobId] = scope.launch {
            (application as ParfaitApplication).model.pushed(pushed)
            running -= params.jobId
            jobFinished(params, false)
        }
        return true
    }

    /** Out of time, or the network's gone: done again later. */
    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.cancel()
        return true
    }

    companion object {
        private const val PUSHED = "pushed"

        fun start(context: Context, pushed: PushedNotification) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            fun job(urgent: Boolean) = JobInfo.Builder((pushed.recipient + pushed.uri).hashCode(), ComponentName(context, PushJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                // Before Android 12, none can be hurried.
                .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setExpedited(urgent) }
                .setExtras(PersistableBundle().apply { putString(PUSHED, pushed.json) }).build()
            try {
                // Too many lately for one more to be hurried: as soon as Android will.
                if (scheduler.schedule(job(urgent = true)) != JobScheduler.RESULT_SUCCESS) scheduler.schedule(job(urgent = false))
            } catch (full: IllegalStateException) {
                // As many waiting as Android lets one app have: this one's only in the list.
                Log.w("parfait", "push not taken", full)
            }
        }
    }
}
