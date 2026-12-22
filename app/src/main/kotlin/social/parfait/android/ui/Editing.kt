package social.parfait.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import social.parfait.android.trouble
import social.parfait.kit.Compose
import social.parfait.kit.ImageLimits
import social.parfait.kit.PostEditing
import social.parfait.kit.PostLanguages
import social.parfait.kit.PostModeration
import social.parfait.kit.PostView
import social.parfait.kit.XrpcClient
import social.parfait.kit.postVersions
import social.parfait.kit.quietly

/**
 * A post of yours, its words, its languages and its pictures' descriptions, to change once while there's time, as the web
 * and the iOS app have it: how long is left counts down beside the title as you write. Written as in the composer, its
 * mentions, links and formatting shown as they're meant, people to mention offered as an @handle's typed, and the
 * formatting's buttons a tap away over the keyboard, beside what it's written in. Saved, it's shown edited everywhere at
 * once; what Bluesky won't let change (its pictures, what it quotes, who can reply) isn't offered. Changed, it's put away
 * only by Cancel, not by a swipe or a tap beside it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditPostSheet(post: PostView, actions: PostActions, interactions: Interactions, close: () -> Unit) {
    val account = actions.account
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    val before = remember(post.uri) { PostEditing.editableText(post.record) }
    val pictures = remember(post.uri) { PostEditing.pictures(post) }
    val langsBefore = remember(post.uri) { post.record.langs.orEmpty() }
    // The caret at its end, where more is written.
    val field = remember(post.uri) { TextFieldState(before, TextRange(before.length)) }
    val text = field.text.toString()
    // Whether the formatting's buttons are out, in place of the row they're asked for from.
    var formatting by remember { mutableStateOf(false) }
    val alts = remember(post.uri) { mutableStateListOf(*pictures.map { it.alt }.toTypedArray()) }
    var langs by remember(post.uri) { mutableStateOf(langsBefore) }
    var saving by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var tooNew by remember { mutableStateOf<Int?>(null) }
    var choosingLangs by remember { mutableStateOf(false) }
    LaunchedEffect(account.did) { tooNew = interactions.daysTillEditing(account) }
    // Written in at once, as it opens, as the iOS app has it.
    val words = remember { FocusRequester() }
    LaunchedEffect(Unit) { quietly { words.requestFocus() } }
    // Looked at each second: the clock beside the title, and Save off once the time's up.
    val now by produceState(Instant.now()) {
        while (true) {
            delay(1_000)
            value = Instant.now()
        }
    }
    val left = PostEditing.timeLeft(post, now)
    val changed = text != before || alts.toList() != pictures.map { it.alt } || langs.toSet() != langsBefore.toSet()
    val empty = Compose.trimmed(text).isEmpty() && post.embed == null
    val remaining = Compose.remaining(text)
    // Not again once Bluesky may have refused it (see Interactions.canEdit).
    val can = changed && !empty && remaining >= 0 && !left.isZero && !saving && tooNew == null && interactions.canEdit(post, account, now)
    // Changed, it's left only once that's been asked about; saving, not at all.
    val held = saving || changed
    var leaving by remember { mutableStateOf(false) }
    if (leaving) AskToDiscard({ leaving = false }, close)

    fun save() {
        if (!can) return
        saving = true
        failure = null
        // Carried through whatever becomes of the sheet: Bluesky takes one edit.
        actions.model.act {
            try {
                interactions.edit(
                    post, text.takeIf { it != before }, alts.toList(), langs.takeIf { it.toSet() != langsBefore.toSet() }, account,
                    later = { work -> actions.model.act(work) },
                )
                actions.say("Post edited")
                close()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failed: Exception) {
                failure = trouble(failed, "Couldn't edit the post.")
            }
            saving = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = close, sheetState = wholeSheet(held), containerColor = colors.paper, dragHandle = null, sheetGesturesEnabled = !held,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !held, shouldDismissOnClickOutside = !held),
    ) {
        BackHandler(held) { if (!saving) leaving = true }
        Column(Modifier.fillMaxWidth().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ if (changed) leaving = true else close() }, enabled = !saving) { Text("Cancel") }
                // Bluesky takes one edit, in its first five minutes: how long is left, counting down beside the title, quietly.
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Text("Edit post", Modifier.semantics { heading() }, style = type.titleMedium, color = colors.ink)
                    Spacer(Modifier.width(8.dp))
                    Text(if (left.isZero) "Too late" else PostEditing.clock(left), style = type.bodyMedium, color = colors.faint)
                }
                if (saving) {
                    Box(Modifier.padding(horizontal = 20.dp)) { CircularProgressIndicator(Modifier.size(20.dp), color = colors.gold, strokeWidth = 2.dp) }
                } else {
                    Button(::save, enabled = can, colors = ButtonDefaults.buttonColors(containerColor = colors.ink, contentColor = colors.paper), shapes = ButtonDefaults.shapes()) { Text("Save") }
                }
            }
            Column(
                Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                tooNew?.let { days ->
                    Text(
                        "Bluesky lets accounts edit their posts once they're a week old: ${if (days == 1) "1 day" else "$days days"} to go.",
                        style = type.bodyMedium, color = colors.muted,
                    )
                }
                // As in the composer: its marks shown as they're meant, the words themselves unchanged.
                BasicTextField(
                    field, Modifier.fillMaxWidth().heightIn(min = 96.dp).focusRequester(words), enabled = !saving,
                    textStyle = type.bodyLarge.copy(color = colors.ink),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    outputTransformation = rememberMarks(),
                    cursorBrush = SolidColor(colors.gold),
                    decorator = { inner ->
                        Box {
                            if (field.text.isEmpty()) Text("Your post", style = type.bodyLarge, color = colors.faint)
                            inner()
                        }
                    },
                )
                if (remaining < 40) {
                    Text(
                        "$remaining", Modifier.fillMaxWidth().padding(top = 0.dp), style = type.bodySmall,
                        color = if (remaining < 0) colors.liveInk else colors.faint, textAlign = TextAlign.End,
                    )
                }
                pictures.forEachIndexed { index, picture ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AsyncImage(picture.thumb, null, Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                        OutlinedTextField(
                            alts[index], { alts[index] = it.take(ImageLimits.MAX_ALT) }, Modifier.weight(1f), enabled = !saving, minLines = 2,
                            placeholder = { Text("Description") },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        )
                    }
                }
                failure?.let { Text(it, style = type.bodyMedium, color = colors.liveInk) }
            }
            // Over the keyboard, as the composer's: people to mention as an @handle's typed; then what it's written in and
            // the formatting, or the formatting's buttons once asked for.
            Suggestions(field, account)
            if (formatting) {
                Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { FormatRow(field) }
                    IconButton({ formatting = false }) { Icon(Icons.TextStyle, "Hide formatting", Modifier.size(19.dp), tint = colors.gold) }
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    // What it's written in, as in the writing card: in a small popup at its button.
                    Box {
                        Row(
                            Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = !saving, onClickLabel = "Choose its languages") { choosingLangs = true }
                                .heightIn(min = 44.dp).padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Language, null, Modifier.size(18.dp), tint = colors.muted)
                            Text(if (langs.isEmpty()) "—" else langs.joinToString(", ") { PostLanguages.name(it) }, style = type.bodyMedium, color = colors.muted)
                        }
                        LanguageMenu(choosingLangs, langs, actions.model.lastLangs, close = { choosingLangs = false }, choose = { langs = it })
                    }
                    IconButton({ formatting = true }, enabled = !saving) { Icon(Icons.TextStyle, "Formatting", Modifier.size(19.dp), tint = colors.muted) }
                }
            }
        }
    }
}

/**
 * A post's versions, at bsky.app's address for them, as the web and the iOS app have them: the one it is now first, then
 * the one before, down to how it was posted. Only the edits Bluesky took are there. Asked of Bluesky as anyone: versions
 * are anyone's to see.
 */
@Composable
fun EditHistoryScreen(uri: String, page: String, actions: PostActions, bottom: Int) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    val scope = rememberCoroutineScope()
    var versions by remember(uri) { mutableStateOf<List<PostView>?>(null) }
    var failure by remember(uri) { mutableStateOf<String?>(null) }
    suspend fun load() {
        failure = null
        try {
            val found = XrpcClient.guest.postVersions(uri)
            versions = found
            found.firstOrNull()?.let { now -> actions.model.changeTabs { describe(page, "Edit history: ${now.pageTitle}", now.author.avatar) } }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failed: Exception) {
            if (versions == null) failure = trouble(failed, "Couldn't load this post's versions.")
        }
    }
    LaunchedEffect(uri) { load() }
    val shown = versions
    when {
        shown == null && failure != null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            TryAgain(failure ?: "") { scope.launch { load() } }
        }
        shown == null -> PostsLoading(Modifier.padding(top = LocalPageTop.current), count = 2)
        shown.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("This post was deleted.", style = type.bodyLarge, color = colors.faint)
        }
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = pagePadding(bottom)) {
            // Whose post it is, once, over its versions, as the reader has it.
            item("author") {
                val now = shown.first()
                Row(
                    Modifier.fillMaxWidth().clickable { actions.openProfile(now.author) }.padding(start = 16.dp, end = 16.dp, top = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PersonPicture(now.author, PostSize.AVATAR)
                    Spacer(Modifier.width(PostSize.GAP.dp))
                    Column {
                        Text(now.author.name, style = type.titleMedium, color = colors.ink, maxLines = 1)
                        Text("@${now.author.handle}", style = type.bodyMedium, color = colors.faint, maxLines = 1)
                    }
                }
            }
            items(shown.size) { index ->
                PostVersion(shown[index], shown.getOrNull(index + 1), actions)
                // The last, how it was posted, with no line under it: the page ends there.
                if (index < shown.lastIndex) Hairline()
            }
        }
    }
}

/**
 * A version of a post, among its others: when it was, then its words and what it shows, as they were then, nothing to do
 * with it; whether its pictures' descriptions changed from the version before, which can't be seen.
 */
@Composable
private fun PostVersion(post: PostView, before: PostView?, actions: PostActions) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    val moderation = remember(post, actions.account.moderation) { PostModeration.of(post, actions.account.moderation) }
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (post.editedAt != null) "Edited" else "Original", style = type.titleSmall, color = colors.muted)
            Text(Ago.full(post.editedAt ?: post.indexedAt), style = type.bodyMedium, color = colors.faint)
        }
        if (post.record.text.isNotEmpty()) {
            RichTextView(post.record.text, post.record.facets, actions, Modifier.padding(top = 8.dp), style = type.openPost)
        }
        post.embed?.let {
            // Its pictures' strip on to the page's edges, as on its own page.
            CompositionLocalProvider(LocalStripRoom provides remember { StripRoom(16.dp, 16.dp) }) {
                EmbedView(it, actions, moderation.media, Modifier.padding(top = 12.dp), post = post.uri)
            }
        }
        if (before != null && PostEditing.pictures(post).map { it.alt } != PostEditing.pictures(before).map { it.alt }) {
            Text("Picture descriptions changed", Modifier.padding(top = 8.dp), style = type.bodyMedium, color = colors.faint)
        }
    }
}
