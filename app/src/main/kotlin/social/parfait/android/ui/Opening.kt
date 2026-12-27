package social.parfait.android.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import social.parfait.kit.quietly

/** The kinds of address a link may open from here: the web's, and an email address in the mail app. */
private val openable = setOf("http", "https", "mailto")

/**
 * Opens a link in a browser by name, in a Custom Tab where the browser has them: never back into this app, which may
 * be the one that opens Bluesky's links, so what it can't show itself isn't handed straight back to it. Only the web's
 * addresses, and email ones: a post's link can say anything, and one to another app's own kind of address (`intent:`,
 * `market:`, `content:`) isn't handed to whatever app takes it.
 */
fun Context.openInBrowser(link: String) {
    val uri = Uri.parse(link)
    if (uri.scheme?.lowercase() !in openable) return
    if (uri.scheme.equals("mailto", ignoreCase = true)) {
        quietly { startActivity(Intent(Intent.ACTION_SENDTO, uri)) }
        return
    }
    val browser = CustomTabsClient.getPackageName(this, null) ?: packageManager.resolveActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE),
        PackageManager.MATCH_DEFAULT_ONLY,
    )?.activityInfo?.packageName?.takeIf { it != packageName && it != "android" }
    val tab = CustomTabsIntent.Builder().setShowTitle(true).build()
    if (browser != null) tab.intent.setPackage(browser)
    if (quietly { tab.launchUrl(this, uri) } == null) {
        quietly { startActivity(Intent(Intent.ACTION_VIEW, uri).apply { browser?.let(::setPackage) }) }
    }
}

/** Where Bluesky's own links are: the one Android asks about first when they're to open here. */
private const val BLUESKY = "bsky.app"

/**
 * Whether bsky.app's links open in this app: Android lets an app open another's links only once the person has said
 * so in its settings, as only parfait.social's are the app's own to verify. Android 11 only says which app one opens in.
 */
fun Context.opensBlueskyLinks(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        val link = Intent(Intent.ACTION_VIEW, Uri.parse("https://$BLUESKY/profile/bsky.app")).addCategory(Intent.CATEGORY_BROWSABLE)
        return packageManager.resolveActivity(link, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == packageName
    }
    val manager = getSystemService(DomainVerificationManager::class.java) ?: return false
    val state = runCatching { manager.getDomainVerificationUserState(packageName) }.getOrNull() ?: return false
    if (!state.isLinkHandlingAllowed) return false
    val bsky = state.hostToStateMap[BLUESKY]
    return bsky == DomainVerificationUserState.DOMAIN_STATE_SELECTED || bsky == DomainVerificationUserState.DOMAIN_STATE_VERIFIED
}

/** Android's own page for which links this app opens, where bsky.app's are ticked: before 12, a tap into the app's own. */
fun Context.openLinkSettings() {
    val app = Uri.parse("package:$packageName")
    val links = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS else Settings.ACTION_APPLICATION_DETAILS_SETTINGS
    runCatching { startActivity(Intent(links, app)) }.onFailure { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)) }
}

/** Android's own page for this app's notifications. */
fun Context.openNotificationSettings() =
    startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
