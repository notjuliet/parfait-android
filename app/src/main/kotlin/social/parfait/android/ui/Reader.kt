package social.parfait.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import social.parfait.android.AccountContext
import social.parfait.kit.PostLanguages
import social.parfait.kit.PostModeration
import social.parfait.kit.PostView
import social.parfait.kit.Translation
import social.parfait.kit.ownThread

/** A thread its author wrote as one: their posts, a stretch at a time, without anyone else's. */
class ReaderState(val uri: String) {
    var posts by mutableStateOf<List<PostView>?>(null)
        private set
    var failure by mutableStateOf<String?>(null)
        private set
    var refreshing by mutableStateOf(false)
        private set
    val list = LazyListState()

    suspend fun load(account: AccountContext) {
        refreshing = posts != null
        try {
            posts = account.client.ownThread(uri)
            failure = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure = error.message ?: "Couldn't load this thread."
        } finally {
            refreshing = false
        }
    }
}

/**
 * A thread its author wrote as one, read as one, as on the web and the iOS app: their posts one after another, as
 * paragraphs, without the replies in between or each post's picture, name and counts. Who wrote it and when at the top;
 * the thread as posted, to reply or see what others said, a tap away at the end.
 */
@Composable
fun ReaderScreen(state: ReaderState, actions: PostActions, interactions: Interactions, bottom: Int, page: String? = null) {
    val account = actions.account
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    val scope = rememberCoroutineScope()
    LaunchedEffect(state, account.did) { if (state.posts == null) state.load(account) }
    val posts = state.posts
    val first = posts?.firstOrNull()
    // Named by who wrote it once that's known: opened from a link, it was only "Thread".
    LaunchedEffect(first?.author?.did, page) {
        if (first != null && page != null) actions.model.changeTabs { describe(page, "Thread by ${first.author.name}", first.author.avatar) }
    }
    if (posts == null || first == null) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            val failure = state.failure
            when {
                posts?.isEmpty() == true -> Text("This thread was deleted.", style = type.bodyLarge, color = colors.faint)
                failure != null -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Couldn't load this thread", style = type.titleMedium, color = colors.ink)
                    Text(failure, style = type.bodyMedium, color = colors.muted, textAlign = TextAlign.Center)
                    TextButton({ scope.launch { state.load(account) } }) { Text("Try again") }
                }
                else -> Waiting()
            }
        }
        return
    }
    Refreshing(state.refreshing, { state.load(account) }, atTop = { state.list.atTop() }, toTop = { state.list.animateScrollToItem(0) }) {
        LazyColumn(Modifier.fillMaxSize(), state = state.list, contentPadding = pagePadding(bottom, top = 14.dp)) {
            item("who") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    // Who wrote it: a way to their profile.
                    Row(
                        Modifier.clip(RoundedCornerShape(8.dp)).clickable { actions.openProfile(first.author) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(first.author.avatar, PostSize.AVATAR, live = first.author.liveNow() != null, name = first.author.name)
                        Spacer(Modifier.width(PostSize.GAP.dp))
                        Column {
                            Text(first.author.name, style = type.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("@${first.author.handle}", style = type.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Row(Modifier.padding(top = 12.dp, bottom = 22.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(Ago.full(first.record.createdAt ?: first.indexedAt), style = type.bodyMedium, color = colors.faint)
                        // The thread translated as a whole, from one Translate, rather than one under every post: in
                        // place, until Show original.
                        ThreadTranslation(posts, actions.model.translations)
                    }
                }
            }
            // One post from the next by less than a blank line, as an article's paragraphs are: read on as one piece,
            // with where each post ends still seen.
            items(posts, key = { it.uri }) { post ->
                ReadingPost(post, actions, interactions, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp))
            }
            item("whole") {
                // The thread as posted, from its first post, with everyone's replies.
                Text(
                    "View full thread →",
                    Modifier.padding(start = 16.dp, top = 10.dp).clip(RoundedCornerShape(6.dp)).clickable { actions.openThread(first) }
                        .padding(vertical = 4.dp),
                    style = type.bodyMedium, color = colors.muted,
                )
            }
        }
    }
}

/**
 * One post of a thread read as one: its words and what's attached, without its author or counts; folded away behind its
 * reason where the account's settings say so. As large as an open post, with more room between lines: read on, screen
 * after screen. Its words to be picked out and copied, as an open post's are.
 */
@Composable
private fun ReadingPost(given: PostView, actions: PostActions, interactions: Interactions, modifier: Modifier) {
    // As it is now: edited here since it was loaded, if it was.
    val post = interactions.asEdited(given)
    val stands = interactions.changed(post.author.did)
    val moderation = remember(post, stands, actions.account.moderation) { PostModeration.of(interactions.asSeen(post), actions.account.moderation) }
    var uncovered by remember(post.uri) { mutableStateOf(false) }
    val fold = moderation.fold
    Column(modifier.fillMaxWidth()) {
        if (fold != null && !uncovered) {
            Folded(fold) { uncovered = true }
            return@Column
        }
        Badges(moderation.badges, actions, top = 0)
        if (post.record.text.isNotEmpty()) {
            val translations = actions.model.translations
            val translated = translations.shown(post.uri)
            val style = MaterialTheme.typography.openPost.copy(fontSize = 20.sp, lineHeight = 30.sp)
            SelectionContainer {
                if (translated != null) {
                    RichTextView(translated, Translation.facets(translated, post.record.text, post.record.facets), actions, style = style)
                } else {
                    RichTextView(post.record.text, post.record.facets, actions, style = style)
                }
            }
        }
        post.embed?.let { embed ->
            // Under its pictures once they're opened, as anywhere.
            val from = remember(post, moderation.hidesAvatar, interactions) { MediaPost.of(post, moderation.hidesAvatar, actions, interactions) }
            CompositionLocalProvider(LocalMediaPost provides from) {
                EmbedView(embed, actions, moderation.media, Modifier.padding(top = if (post.record.text.isEmpty()) 0.dp else 12.dp), post = post.uri)
            }
        }
    }
}

/**
 * Translate, Translating…, or Translated with the way back: for the thread as a whole. The whole thread asked for in one
 * go, read as one text; whatever didn't come back, a post at a time, a few at once.
 */
@Composable
private fun ThreadTranslation(posts: List<PostView>, translations: Translations) {
    val colors = Parfait.colors
    val style = MaterialTheme.typography.bodyMedium
    val scope = rememberCoroutineScope()
    var translating by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    // Its posts in a language you don't read, with words to translate.
    val foreign = posts.filter { translations.offered(it.record.text, it.record.langs) }
    if (foreign.isEmpty()) return
    val uris = foreign.map { it.uri }
    when {
        foreign.all { translations.isShowing(it.uri) } -> Row {
            // "Translated from French", when its posts share a language.
            val langs = foreign.mapNotNull { post -> post.record.langs?.firstOrNull()?.let(Translations::base) }.toSet()
            val from = langs.singleOrNull()?.let { PostLanguages.name(it) }
            Text(if (from != null) "Translated from $from" else "Translated", style = style, color = colors.faint)
            Text("Show original", Modifier.padding(start = 6.dp).clickable { translations.show(uris, translated = false) }, style = style, color = colors.goldInk)
        }
        translating -> Text("Translating…", style = style, color = colors.faint)
        else -> Text(
            if (failed) "Couldn't translate. Try again" else "Translate",
            Modifier.clickable {
                translating = true
                failed = false
                scope.launch {
                    try {
                        if (foreign.any { !translations.has(it.uri) }) translations.fetchThread(posts.first().uri)
                        val left = foreign.filter { !translations.has(it.uri) }
                        val few = Semaphore(3)
                        coroutineScope { left.map { post -> async { few.withPermit { translations.fetch(post.uri) } } }.awaitAll() }
                        // Shown translated if every post was; else Try again.
                        if (foreign.all { translations.has(it.uri) }) translations.show(uris, translated = true) else failed = true
                    } finally {
                        translating = false
                    }
                }
            },
            style = style, color = colors.faint,
        )
    }
}
