package social.parfait.android.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color as AndroidColor
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import social.parfait.kit.Embed
import social.parfait.kit.LinkPlayer

/**
 * A link to something a site plays (a YouTube or Vimeo video, a SoundCloud, Spotify or Apple Music track, a Twitch
 * stream), as the web shows it: its picture, with a play button, until tapped, then the site's own player in its place,
 * at the same size, already playing. Nothing of the site's loads before that. The words below still open the site
 * itself. Its page put away (another app, the screen off), the player goes rather than playing on unheard of; back, it's
 * its picture again, a tap from playing.
 */
@Composable
fun PlayerCard(external: Embed.External, player: LinkPlayer, open: () -> Unit) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    var playing by remember(player.src) { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val watching = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) playing = false }
        lifecycle.addObserver(watching)
        onDispose { lifecycle.removeObserver(watching) }
    }
    Column(Modifier.fillMaxWidth().clip(PostSize.corner).border(1.dp, colors.line, PostSize.corner)) {
        // Where it plays: black around a video, at the player's own shape before it plays too, so nothing moves.
        val stage = when (val shape = player.shape) {
            LinkPlayer.Shape.Wide -> Modifier.fillMaxWidth().aspectRatio(16 / 9f).background(Color.Black)
            LinkPlayer.Shape.Card -> Modifier.fillMaxWidth().aspectRatio(1.91f).background(Color.Black)
            LinkPlayer.Shape.Upright -> Modifier.fillMaxWidth().height(480.dp).background(Color.Black)
            is LinkPlayer.Shape.Strip -> Modifier.fillMaxWidth().height(shape.height.dp)
        }
        Box(stage, contentAlignment = Alignment.Center) {
            val screen = if (player.shape == LinkPlayer.Shape.Upright) Modifier.aspectRatio(9 / 16f, matchHeightConstraintsFirst = true) else Modifier.fillMaxSize()
            if (playing) {
                PlayerWeb(player.src, screen)
            } else {
                Box(
                    screen.clickable(role = Role.Button, onClickLabel = external.title.ifEmpty { "Play on ${player.site}" }) { playing = true },
                    contentAlignment = Alignment.Center,
                ) {
                    external.thumb?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    Box(Modifier.size(56.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Play, "Play", Modifier.padding(start = 2.dp).size(26.dp), tint = Color.White)
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
        Column(Modifier.fillMaxWidth().clickable(onClick = open).padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(external.title.ifEmpty { external.uri }, style = type.titleSmall, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (external.description.isNotEmpty()) {
                Text(external.description, style = type.bodyMedium, color = colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            external.host?.let { Text(it, Modifier.padding(top = 2.dp), style = type.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/**
 * A site's player, in a page of its own that holds only it, as the web holds it: in a frame, on parfait.social, which
 * Twitch asks for and YouTube wants to know. Anything it opens (the video's page, the channel's) opens in the browser,
 * not in its place. Gone as it leaves the screen, its sound with it.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun PlayerWeb(src: String, modifier: Modifier) {
    val context = LocalContext.current
    // Full screen when the player asks, as the iOS app lets it be: over the whole app, Back bringing it back.
    val chrome = remember { FullScreenChrome(context as? Activity) }
    BackHandler(chrome.full) { chrome.onHideCustomView() }
    AndroidView(
        factory = {
            WebView(it).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setBackgroundColor(AndroidColor.TRANSPARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                // A site's player, and nothing of the phone's: no files, no other apps' content.
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                // Tapped to play: it starts at once, sound and all.
                settings.mediaPlaybackRequiresUserGesture = false
                // Nothing a site sets follows you about.
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                webChromeClient = chrome
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val url = request.url
                        // The page itself only ever holds the player: a link that would take it elsewhere opens outside.
                        if (!request.isForMainFrame || url.toString() == PAGE) return false
                        if (url.scheme == "http" || url.scheme == "https") context.openInBrowser(url.toString())
                        return true
                    }
                }
                loadDataWithBaseURL(PAGE, page(src), "text/html", "utf-8", null)
            }
        },
        modifier = modifier,
        onRelease = { view ->
            // Out of full screen first, then stopped as it goes, rather than heard a moment longer.
            chrome.onHideCustomView()
            view.loadUrl("about:blank")
            view.destroy()
        },
    )
}

/**
 * A player's full screen: the view it hands over, laid over the whole window, the phone's bars put away, until it's
 * given back (by the player's own button, or Back).
 */
private class FullScreenChrome(private val activity: Activity?) : WebChromeClient() {
    private var shown: View? = null
    private var handBack: CustomViewCallback? = null
    var full by mutableStateOf(false)
        private set

    override fun onShowCustomView(view: View, callback: CustomViewCallback) {
        val window = activity?.window
        if (window == null || shown != null) return callback.onCustomViewHidden()
        shown = view
        handBack = callback
        view.setBackgroundColor(AndroidColor.BLACK)
        (window.decorView as ViewGroup).addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        full = true
    }

    override fun onHideCustomView() {
        val view = shown ?: return
        val window = activity?.window ?: return
        (window.decorView as ViewGroup).removeView(view)
        WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
        shown = null
        full = false
        handBack?.onCustomViewHidden()
        handBack = null
    }
}

private const val PAGE = "https://${LinkPlayer.HOST}/"

private fun page(src: String): String {
    val address = src.replace("&", "&amp;").replace("\"", "&quot;")
    return """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<style>html,body{margin:0;height:100%;background:transparent;overflow:hidden}
iframe{border:0;display:block;width:100%;height:100%;color-scheme:light}</style></head>
<body><iframe src="$address" allow="autoplay; encrypted-media; picture-in-picture; fullscreen"
allowfullscreen referrerpolicy="strict-origin-when-cross-origin"></iframe></body></html>"""
}
