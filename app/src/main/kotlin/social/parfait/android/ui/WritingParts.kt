package social.parfait.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import social.parfait.android.AccountContext
import social.parfait.android.AppModel
import social.parfait.android.trouble
import social.parfait.kit.Draft
import social.parfait.kit.Gifs
import social.parfait.kit.ListInfo
import social.parfait.kit.PostInteraction
import social.parfait.kit.PostLanguages
import social.parfait.kit.lists
import social.parfait.kit.of
import social.parfait.kit.post
import social.parfait.kit.posts
import social.parfait.kit.quietly

/**
 * Choosing a GIF, from Bluesky's own GIF service: trending ones to begin with, those matching what's typed after, more as
 * the end nears; two columns, each GIF at its own shape, moving where things play by themselves.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GifPicker(close: () -> Unit, pick: (Draft.Gif) -> Unit) {
    val colors = Parfait.colors
    val field = rememberTextFieldState()
    val query = field.text.toString()
    // Each as a draft would keep it, and as it's shown here.
    val found = remember { mutableStateListOf<Pair<Draft.Gif, Gifs.Result>>() }
    fun List<Gifs.Result>.usable() = mapNotNull { result -> Draft.Gif.of(result)?.let { it to result } }
    val context = LocalContext.current
    val light = remember { context.isMetered() }
    var next by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    // Being looked for: from the start, and as what's typed changes; and asked again, after a failure.
    var looking by remember { mutableStateOf(true) }
    var tries by remember { mutableIntStateOf(0) }
    val grid = rememberLazyStaggeredGridState()
    val region = LocalConfiguration.current.locales[0].country.takeIf { it.isNotEmpty() }
    LaunchedEffect(query, tries) {
        delay(if (query.isEmpty()) 0 else 350)
        failure = null
        looking = true
        try {
            val page = Gifs.find(query, region = region)
            found.clear()
            found += page.results.usable()
            next = page.next
            grid.scrollToItem(0)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure = trouble(error, "Couldn't load GIFs.")
            found.clear()
        }
        looking = false
    }
    LaunchedEffect(grid, query) {
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.distinctUntilChanged().collect { last ->
            val after = next
            if (after != null && last >= found.size - 6) {
                next = null
                val page = quietly { Gifs.find(query, after, region) }
                found += page?.results.orEmpty().usable().filter { (gif) -> found.none { it.first.uri == gif.uri } }
                // Couldn't be had: asked again as the end's next neared.
                next = if (page == null) after else page.next
            }
        }
    }
    ModalBottomSheet(onDismissRequest = close, sheetState = wholeSheet(), containerColor = colors.paper) {
        Column(Modifier.fillMaxHeight().imePadding()) {
            FindField(field, "Search GIFs", Modifier.padding(horizontal = 16.dp))
            if (found.isEmpty()) {
                val failed = failure
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    when {
                        failed != null -> TryAgain(failed) { tries++ }
                        looking -> Waiting()
                        else -> Text("No GIFs found.", style = MaterialTheme.typography.bodyLarge, color = colors.faint)
                    }
                }
            } else LazyVerticalStaggeredGrid(
                StaggeredGridCells.Fixed(2), Modifier.weight(1f).padding(horizontal = 16.dp), state = grid,
                verticalItemSpacing = 6.dp, horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
            ) {
                items(found, key = { it.first.uri }) { (gif, result) ->
                    MovingGif(
                        result.moving(light), gif.still, gif.title,
                        Modifier.fillMaxWidth().aspectRatio(gif.width.toFloat() / gif.height).clip(RoundedCornerShape(8.dp)).background(colors.raised).clickable { pick(gif) },
                    )
                }
            }
        }
    }
}

/**
 * What a post's written in, chosen at its chip in the toolbar, in a popup there as the iOS app's popover: those likely
 * first (chosen, lately used, the phone's), or any found by name; each ticked or not at a tap, up to three, never none.
 */
@Composable
internal fun LanguageMenu(
    open: Boolean, chosen: List<String>, recent: List<String>, close: () -> Unit, choose: (List<String>) -> Unit,
    /** The account's own default, if it's chosen one; and, given, a way to make these it, or to have none again. */
    default: List<String>? = null, setDefault: ((List<String>?) -> Unit)? = null,
    /** Back to what was being typed, the keyboard still up, once it's put away having been typed in itself. */
    typeOn: () -> Unit = {},
) {
    val colors = Parfait.colors
    var finding by remember { mutableStateOf(false) }
    val putAway = {
        if (finding) typeOn()
        close()
    }
    MenuOverKeyboard(open, putAway, Modifier.width(260.dp)) {
        // Begun afresh each time it's opened.
        val field = rememberTextFieldState()
        val query = field.text.toString()
        val likely = remember { (chosen + recent + Locale.getDefault().language + "en").distinct() }
        val shown = if (query.isBlank()) likely
        else PostLanguages.all.filter { (code, name) -> name.contains(query, true) || PostLanguages.name(code).contains(query, true) || code.equals(query, true) }.map { it.first }.take(30)
        MenuHeading("Written in")
        FindField(field, "Find a language", Modifier.padding(horizontal = 12.dp, vertical = 4.dp).onFocusChanged { finding = it.isFocused })
        for (code in shown) {
            val on = code in chosen
            DropdownMenuItem(
                { MenuText(PostLanguages.name(code), color = colors.ink) },
                { choose(if (on) chosen - code else chosen + code) },
                enabled = !(on && chosen.size == 1) && (on || chosen.size < PostLanguages.MOST),
                trailingIcon = { if (on) Tick("Chosen") },
            )
        }
        // Why the rest can't be, once they can't.
        if (chosen.size >= PostLanguages.MOST) MenuHeading("Up to ${PostLanguages.MOST}")
        // These, every post's from now on, rather than the last post's, as the iOS app has it.
        if (setDefault != null) {
            MenuLine(Modifier.padding(horizontal = 12.dp))
            val starting = default?.toSet() == chosen.toSet()
            DropdownMenuItem(
                { Text("Use as default", style = MaterialTheme.typography.bodyMedium, color = colors.muted) },
                { setDefault(if (starting) null else chosen) },
                trailingIcon = { if (starting) Tick("Default") },
            )
        }
    }
}

/**
 * Who may reply to a new post and quote it, as the iOS app asks it in the composer: a menu from the sign it's opened by,
 * not a box over the page. Each choice made at once, the menu staying open for another: anyone, nobody, or some kinds of
 * people (those mentioned, those you follow, your followers, the members of your lists), ticked together, the last
 * unticked being nobody; and whether it can be quoted. Changed from your default, a way to make it the default.
 */
@Composable
fun GatesMenu(
    open: Boolean, close: () -> Unit, chosen: PostInteraction, account: AccountContext,
    saveDefault: (PostInteraction) -> Unit, choose: (PostInteraction) -> Unit,
) {
    val colors = Parfait.colors
    val lists by produceState<List<ListInfo>>(emptyList(), account.did, open) {
        if (open) quietly { account.client.lists(account.did).first.filter { !it.isModeration } }?.let { value = it }
    }
    val tick: @Composable (String, Boolean, () -> Unit) -> Unit = { words, on, pick ->
        DropdownMenuItem(
            { MenuText(words, maxLines = 1, overflow = TextOverflow.Ellipsis) }, pick,
            Modifier.semantics { selected = on },
            trailingIcon = { if (on) Tick() },
        )
    }
    fun allowing(allow: List<PostInteraction.ReplyRule>?) = choose(PostInteraction(allow, chosen.quotes))
    // One of the kinds: ticked with the others, as many as a threadgate holds; the last unticked is nobody.
    fun toggle(rule: PostInteraction.ReplyRule) {
        val rest = (chosen.allow ?: emptyList()) - rule
        val on = chosen.allow?.contains(rule) != true
        allowing(if (on && rest.size < PostInteraction.ReplyRule.MOST) rest + rule else rest)
    }
    MenuOverKeyboard(open, close, Modifier.widthIn(min = 240.dp).heightIn(max = 480.dp)) {
        MenuHeading("Who can reply")
        tick("Anyone", chosen.allow == null) { allowing(null) }
        tick("Nobody", chosen.allow?.isEmpty() == true) { allowing(emptyList()) }
        for ((rule, words) in listOf(
            PostInteraction.ReplyRule.Mention to "People you mention",
            PostInteraction.ReplyRule.Following to "People you follow",
            PostInteraction.ReplyRule.Follower to "Your followers",
        )) tick(words, chosen.allow?.contains(rule) == true) { toggle(rule) }
        // The members of your lists, as the web offers them.
        if (lists.isNotEmpty()) {
            MenuLine()
            MenuHeading("Your lists")
            for (list in lists) {
                val rule = PostInteraction.ReplyRule.OnList(list.uri)
                tick("In ${list.name}", chosen.allow?.contains(rule) == true) { toggle(rule) }
            }
        }
        MenuLine()
        tick("Allow quotes", chosen.quotes) { choose(PostInteraction(chosen.allow, !chosen.quotes)) }
        // Changed from your default: a way to make it the default for new posts, here and in other Bluesky apps.
        val standing = account.preferences?.defaultInteraction ?: PostInteraction.ANYONE
        if (!account.isGuest && !chosen.same(standing)) {
            MenuLine()
            MenuRow(Icons.MakeDefault, "Make default") {
                close()
                saveDefault(chosen)
            }
        }
    }
}

/**
 * Who may reply to a post already out and quote it, as the web asks: anyone, nobody, or some kinds of people (those
 * mentioned, those you follow, your followers, the members of your lists); and whether it can be quoted.
 */
@Composable
fun GatesPicker(chosen: PostInteraction, account: AccountContext, close: () -> Unit, choose: (PostInteraction) -> Unit) {
    val colors = Parfait.colors
    var allow by remember { mutableStateOf(chosen.allow) }
    var quotes by remember { mutableStateOf(chosen.quotes) }
    val lists by produceState<List<ListInfo>>(emptyList(), account.did) {
        value = quietly { account.client.lists(account.did).first.filter { !it.isModeration } }.orEmpty()
    }
    AskDialog(
        "Who can reply", close,
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Choice("Anyone", allow == null) { allow = null }
                Choice("Nobody", allow?.isEmpty() == true) { allow = emptyList() }
                val kinds = listOf(
                    PostInteraction.ReplyRule.Mention to "People you mention",
                    PostInteraction.ReplyRule.Following to "People you follow",
                    PostInteraction.ReplyRule.Follower to "Your followers",
                ) + lists.map { PostInteraction.ReplyRule.OnList(it.uri) to it.name }
                for ((rule, name) in kinds) {
                    val on = allow?.contains(rule) == true
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(on, role = Role.Checkbox) {
                            val now = allow ?: emptyList()
                            allow = if (on) now - rule else (now + rule).take(PostInteraction.ReplyRule.MOST)
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(on, null)
                        Text(name, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyLarge, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                MenuLine(Modifier.padding(vertical = 8.dp))
                Row(Modifier.toggleable(quotes, role = Role.Switch) { quotes = it }, verticalAlignment = Alignment.CenterVertically) {
                    Text("Allow quotes", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                    Switch(quotes, null, colors = SwitchDefaults.colors(checkedTrackColor = colors.gold, checkedThumbColor = Color.White))
                }
            }
        },
        confirm = { TextButton({ choose(PostInteraction(allow, quotes)); close() }) { Text("Done") } },
        cancel = { TextButton(close) { Text("Cancel", color = colors.ink) } },
    )
}

@Composable
private fun Choice(name: String, on: Boolean, pick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(on, role = Role.RadioButton, onClick = pick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(on, null)
        Text(name, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyLarge, color = Parfait.colors.ink)
    }
}
/** A draft as the list of them calls it, as the web and the iOS app do: its words, on a line, or that it has none yet. */
private fun draftTitle(draft: Draft): String = draft.text.replace(Regex("\\s+"), " ").trim().ifEmpty {
    if (draft.images.isEmpty() && draft.video == null && draft.gif == null && draft.elsewhere == null) "No words yet" else "No words yet, only media"
}

/**
 * What a draft is besides its words, faint under them, as the iOS app has it: what it quotes, how many posts its thread
 * has, its pictures by their sign and number, a video by its sign; then when it was last changed; then, written elsewhere
 * with pictures that stayed on that device, that they did.
 */
@Composable
private fun DraftLine(draft: Draft, posts: Int) {
    val colors = Parfait.colors
    val style = MaterialTheme.typography.bodyMedium
    val dot: @Composable () -> Unit = { Text("·", style = style, color = colors.faint) }
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        draft.quote?.let {
            Text("Quoting ${if (it.name == it.handle) "@" else ""}${it.name}", Modifier.weight(1f, fill = false), style = style, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            dot()
        }
        if (posts > 1) {
            Text("Thread of $posts", style = style, color = colors.faint, maxLines = 1)
            dot()
        }
        if (draft.images.isNotEmpty()) {
            Icon(Icons.Picture, "Pictures", Modifier.size(18.dp), tint = colors.faint)
            Text("${draft.images.size}", style = style, color = colors.faint)
            dot()
        }
        if (draft.video?.isGif == false) {
            Icon(Icons.Video, "A video", Modifier.size(18.dp), tint = colors.faint)
            dot()
        }
        Text(Ago.short(draft.updatedAt, Instant.now()), style = style, color = colors.faint, maxLines = 1)
        // Written elsewhere with pictures, which stayed on that device.
        if (draft.elsewhere != null && draft.images.isEmpty() && draft.video == null && draft.gif == null) {
            dot()
            Text("Pictures on another device", Modifier.weight(1f, fill = false), style = style, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * The account's drafts, the most recently touched first: one picked is carried on in the composer; one thrown away,
 * its files with it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DraftsSheet(model: AppModel, account: AccountContext, current: String, close: () -> Unit, pick: (String) -> Unit) {
    val colors = Parfait.colors
    // Those written in Bluesky's app, or on the web, brought here as Drafts is looked at.
    LaunchedEffect(account.did) { model.draftSyncing.refresh(account) }
    // Thrown away here, each with its parts as they were: back with Undo while this is open; their files let go of once
    // it's closed without them being taken back.
    var thrown by remember { mutableStateOf<List<List<Draft>>>(emptyList()) }
    DisposableEffect(Unit) {
        onDispose { thrown.flatten().forEach(model::forgetFiles) }
    }
    val drafts = model.drafts.listed(account.did).filter { it.id != current }
    var refreshing by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    ModalBottomSheet(onDismissRequest = close, containerColor = colors.paper) {
        Text("Drafts", Modifier.padding(horizontal = 20.dp, vertical = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = colors.ink)
        // Pulled down, those written elsewhere read again, as the iOS app has it.
        Refreshing(
            refreshing, {
                refreshing = true
                try { model.draftSyncing.refresh(account) } finally { refreshing = false }
            },
            Modifier.fillMaxWidth(),
        ) {
            LazyColumn(Modifier.fillMaxWidth().padding(bottom = 24.dp), state = list) {
                // None: said, as the iOS app says it.
                if (drafts.isEmpty() && thrown.isEmpty()) {
                    item("none") {
                        Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Compose, null, Modifier.size(26.dp), tint = colors.faint)
                            Text("No drafts", style = MaterialTheme.typography.bodyLarge, color = colors.faint)
                        }
                    }
                }
                // Those thrown away, at the top under the title, a tap from coming back, as the iOS app has them: the sheet
                // stays open past the last.
                items(thrown, key = { "thrown " + it.first().id }) { parts ->
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Draft discarded: " + draftTitle(parts.first()), Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        TextButton({
                            thrown = thrown - listOf(parts)
                            model.changeDrafts { parts.forEach { restore(it) } }
                        }) { Text("Undo") }
                    }
                }
                items(drafts, key = { it.id }) { draft ->
                    Row(
                        Modifier.fillMaxWidth().clickable { pick(draft.id) }.padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                draftTitle(draft), style = MaterialTheme.typography.bodyLarge,
                                color = if (draft.text.isBlank()) colors.faint else colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                            DraftLine(draft, model.drafts.parts(draft.id).size)
                        }
                        IconButton({
                            val parts = model.drafts.parts(draft.id)
                            thrown = thrown + listOf(parts)
                            model.changeDrafts { discard(draft.id) }
                        }) { Icon(Icons.Delete, "Throw away", tint = colors.faint) }
                    }
                }
            }
        }
    }
}
