package social.parfait.android.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import social.parfait.android.AccountContext
import social.parfait.kit.quietly

/** Something a page reads as it opens: on its way, here, or not to be had just now. What isn't had is never taken for empty. */
@Stable
class Fetched<T : Any> {
    var value by mutableStateOf<T?>(null)
    var failed by mutableStateOf(false)
        internal set
    internal var tries by mutableIntStateOf(0)

    fun again() {
        tries++
    }

    /** Reads it. What's already here stays while it's read again, and if it can't be. */
    suspend fun read(read: suspend () -> T?) {
        failed = false
        val found = quietly { read() }
        if (found != null) value = found
        failed = found == null
    }
}

/** Things read a page at a time, as the end of their list nears: what someone's made. */
@Stable
class Paged<T : Any>(private val id: (T) -> String, private val fetch: suspend (AccountContext, String?) -> Pair<List<T>, String?>) {
    /** Those read so far; none till the first of them are. */
    var items by mutableStateOf<List<T>?>(null)
        private set
    var loading by mutableStateOf(false)
        private set

    /** Whether they couldn't be read, or read on: tried again when asked. */
    var failed by mutableStateOf(false)
        private set
    private var cursor: String? = null

    /** Which reading of them from the top this is: what one before it finds, coming in late, isn't put under it. */
    private var reading = 0
    val list = LazyListState()

    /** Reads them, once whatever's being read is, if they aren't here yet: before they're shown, or as they are. */
    suspend fun start(account: AccountContext) {
        snapshotFlow { loading }.first { !it }
        if (items == null) refresh(account)
    }

    /** From the top again: those here stay while they're read, and if they can't be. */
    suspend fun refresh(account: AccountContext) {
        val mine = ++reading
        read(mine) {
            val (found, next) = fetch(account, null)
            if (mine == reading) {
                items = found
                cursor = next
            }
        }
    }

    suspend fun more(account: AccountContext) {
        val at = cursor ?: return
        if (loading) return
        val mine = reading
        read(mine) {
            val (found, next) = fetch(account, at)
            if (mine == reading) {
                val have = items.orEmpty().map(id).toSet()
                items = items.orEmpty() + found.filter { id(it) !in have }
                cursor = next.takeIf { found.isNotEmpty() }
            }
        }
    }

    private suspend fun read(mine: Int, read: suspend () -> Unit) {
        loading = true
        failed = false
        try {
            if (quietly { read() } == null && mine == reading) failed = true
        } finally {
            if (mine == reading) loading = false
        }
    }
}

/** Reads something as it's come to, and again for other `keys` or when it's asked to be. */
@Composable
fun <T : Any> rememberFetched(vararg keys: Any?, read: suspend () -> T?): Fetched<T> {
    val fetched = remember(*keys) { Fetched<T>() }
    LaunchedEffect(fetched, fetched.tries) {
        fetched.read(read)
    }
    return fetched
}

/** What's been read, by `content`; till then, that it's on its way, or that it can't be had, with a way to try again. */
@Composable
fun <T : Any> Fetched<T>.Shown(failed: String, content: @Composable (T) -> Unit) {
    val now = value
    when {
        now != null -> content(now)
        this.failed -> TryAgain(failed, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp)) { again() }
        else -> OnItsWay()
    }
}

/** Waiting for part of a page. */
@Composable
fun OnItsWay() {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { Waiting(size = 32.dp) }
}

/** Told as the phone's back online (see `AppModel.backOnline`). */
val LocalBackOnline = staticCompositionLocalOf<Flow<Unit>> { emptyFlow() }

/** While something that couldn't be loaded is on screen: loaded as the phone's back online, rather than left for a tap. */
@Composable
fun OnceBackOnline(again: () -> Unit) {
    val back = LocalBackOnline.current
    val now by rememberUpdatedState(again)
    LaunchedEffect(back) { back.collect { now() } }
}

/** What couldn't be loaded, in the middle of its room, and a way to try it again; tried by itself once back online. */
@Composable
fun TryAgain(what: String, modifier: Modifier = Modifier, again: () -> Unit) {
    OnceBackOnline(again)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(what, style = MaterialTheme.typography.bodyMedium, color = Parfait.colors.muted, textAlign = TextAlign.Center)
        TextButton(again) { Text("Try again") }
    }
}
