package social.parfait.android

import android.Manifest
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.auth.AuthTabIntent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import social.parfait.android.ui.ParfaitRoot
import social.parfait.android.ui.ParfaitTheme
import social.parfait.kit.Accent
import social.parfait.kit.Links

/** The app, kept for as long as it runs: who's signed in, and their tabs. */
class ParfaitApplication : Application() {
    val model: AppModel by lazy { AppModel(this) }

    override fun onCreate() {
        super.onCreate()
        model.start()
    }
}

class MainActivity : ComponentActivity() {
    private val model: AppModel get() = (application as ParfaitApplication).model

    /**
     * Where a sign-in's page is opened: Auth Tab, which hands back the address the server sends the person to (the
     * app's own scheme). A browser without it opens a Custom Tab instead, and the address comes back as a link (see
     * [onNewIntent]).
     */
    private lateinit var authTab: ActivityResultLauncher<Intent>

    /** Asking whether pushed notifications may be shown: once, as Android itself asks. */
    private lateinit var askToNotify: ActivityResultLauncher<String>

    /** A sign-in's page is open over the app: coming back with no answer is giving up on it. */
    private var awaitingReturn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        authTab = AuthTabIntent.registerActivityResultLauncher(this) { result ->
            when (result.resultCode) {
                AuthTabIntent.RESULT_OK -> result.resultUri?.let { model.finishSignIn(it.toString()) }
                else -> model.signInCancelled()
            }
        }
        askToNotify = registerForActivityResult(ActivityResultContracts.RequestPermission()) { startPushing() }
        lifecycleScope.launch { model.signedIn.collect { startPushing() } }
        lifecycleScope.launch {
            model.signInPages.collect { page ->
                awaitingReturn = true
                try {
                    AuthTabIntent.Builder().build().launch(authTab, Uri.parse(page.url), CALLBACK_SCHEME)
                } catch (_: ActivityNotFoundException) {
                    awaitingReturn = false
                    model.noBrowser()
                }
            }
        }
        model.open()
        // Made again (turned, say), it's the same intent it was opened with: acted on already.
        if (savedInstanceState == null && !startedAgain) handle(intent)
        setContent {
            val dark = when (model.theme) {
                Theme.SYSTEM -> isSystemInDarkTheme()
                Theme.LIGHT -> false
                Theme.DARK -> true
            }
            // The bars' marks dark on light, light on dark, as the app is rather than as the phone is.
            LaunchedEffect(dark) {
                WindowCompat.getInsetsController(window, window.decorView).run {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            // The accent: its hue as chosen here, or Android's own.
            val accent = if (model.systemAccent && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Accent.hueOf(getColor(android.R.color.system_accent1_500))
            } else {
                model.accentHue
            }
            // The paper and greys lean toward it too, once a slide of it is let go.
            val greys = if (model.systemAccent) accent else model.greysHue
            ParfaitTheme(dark, accent, greys) {
                ParfaitRoot(model)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        model.pushing.onScreen = true
    }

    override fun onResume() {
        super.onResume()
        // Settings that couldn't be read, asked after again as the app comes back.
        model.settleSettings()
        startPushing()
        if (!awaitingReturn) return
        awaitingReturn = false
        // An answer comes just before the app does (Auth Tab's result, or an App Link): given a
        // moment to arrive, then nothing came.
        window.decorView.postDelayed({ model.signInCancelled() }, 750)
    }

    private fun startPushing() = model.pushing.start(this) {
        // Before Android 13, they're shown unless turned off in its settings.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) askToNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onStop() {
        super.onStop()
        model.pushing.onScreen = false
        model.putAway()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /**
     * Started again by Android itself, once an update's in: with what it was opened with before that, a link or a
     * notification it went to long since, which would be gone to again.
     */
    private val startedAgain: Boolean
        get() = intent.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK != 0 && referrer?.host == "com.android.systemui"

    /**
     * What the app was opened with: a sign-in's answer, opened as a link where Auth Tab wasn't there to take it; a
     * link to something on Bluesky or parfait.social; words shared with it, a link among them perhaps; or a notification
     * tapped.
     */
    private fun handle(intent: Intent?) {
        intent ?: return
        // Opened again from the recent apps, it's given the intent it was first opened with: done with long since.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        when (intent.action) {
            PushedNotices.OPEN -> PushedNotices.opened(intent)?.let { model.arriving = Arrival.Pushed(it) }
            Intent.ACTION_VIEW -> {
                val data = intent.data ?: return
                if (data.scheme == CALLBACK_SCHEME) return model.finishSignIn(data.toString())
                // Only the web's: anything else another app sends here isn't a link of Bluesky's or parfait's.
                if (data.scheme != "https" && data.scheme != "http") return
                model.arriving = Arrival.Link(data.toString())
            }
            Intent.ACTION_SEND -> {
                val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() } ?: return
                // A link to something here, shared from a browser: opened. Anything else: a post to write with it.
                val link = Regex("""https?://\S+""").findAll(text).map { it.value }.firstOrNull { Links.target(it) != null }
                model.arriving = if (link != null) Arrival.Link(link) else Arrival.Words(text)
            }
        }
    }

    private companion object {
        const val CALLBACK_SCHEME = "social.parfait"
    }
}
