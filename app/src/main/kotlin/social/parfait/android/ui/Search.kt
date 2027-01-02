package social.parfait.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.coroutines.delay
import social.parfait.android.AccountContext
import social.parfait.android.AppModel
import social.parfait.android.RecentPerson
import social.parfait.kit.FeedInfo
import social.parfait.kit.Links
import social.parfait.kit.Page
import social.parfait.kit.PostLanguages
import social.parfait.kit.ProfileBasic
import social.parfait.kit.Route
import social.parfait.kit.SearchAssist
import social.parfait.kit.SearchQuery
import social.parfait.kit.SearchSort
import social.parfait.kit.Trend
import social.parfait.kit.quietly
import social.parfait.kit.searchFeeds
import social.parfait.kit.searchPeople
import social.parfait.kit.suggestPeople

/** A search: what's typed, what was last looked for, and what it found, by kind, each as it was left. */
class SearchState(initial: String) {
    enum class Section(val title: String) {
        TOP("Top"), LATEST("Latest"), PEOPLE("People"), FEEDS("Feeds");

        val icon: ImageVector
            get() = when (this) {
                TOP -> Icons.SectionTop
                LATEST -> Icons.SectionLatest
                PEOPLE -> Icons.SectionPeople
                FEEDS -> Icons.SectionFeeds
            }
    }

    /** What's typed in the box. */
    val box = TextFieldState(initial)
    val text: String get() = box.text.toString()
    var looked by mutableStateOf("")
        private set

    /** Typing: what's been looked for before and the filters there are, in place of what was found. */
    var editing by mutableStateOf(initial.isEmpty())

    /**
     * The filters shown over the box, asked for with their button: in place of what's suggested, until one that takes
     * something after it is picked or the button's tapped again.
     */
    var showingFilters by mutableStateOf(false)
    var section by mutableStateOf(Section.TOP)
    var top by mutableStateOf<FeedState?>(null)
        private set
    var latest by mutableStateOf<FeedState?>(null)
        private set
    var people by mutableStateOf(Fetched<List<ProfileBasic>>())
        private set
    var feeds by mutableStateOf(Fetched<List<FeedInfo>>())
        private set

    init {
        if (initial.isNotEmpty()) look(initial)
    }

    fun look(words: String) {
        looked = words
        box.setTextAndPlaceCursorAtEnd(words)
        editing = false
        showingFilters = false
        top = FeedState.search(words, SearchSort.TOP)
        latest = FeedState.search(words, SearchSort.LATEST)
        people = Fetched()
        feeds = Fetched()
    }

    /** Back to what was found, what's typed since let go. */
    fun stopEditing() {
        if (looked.isEmpty()) return
        box.setTextAndPlaceCursorAtEnd(looked)
        editing = false
        showingFilters = false
    }

    // By its words alone: people and feeds know nothing of its filters.
    private val words: String get() = SearchQuery.parse(looked).plainWords

    suspend fun loadPeople(account: AccountContext) {
        val words = words
        if (people.value == null) people.read { if (words.isEmpty()) emptyList() else account.client.searchPeople(words) }
    }

    suspend fun loadFeeds(account: AccountContext) {
        val words = words
        if (feeds.value == null) feeds.read { if (words.isEmpty()) emptyList() else account.client.searchFeeds(words) }
    }
}

/** Looks for what's typed: found, the page named by it, and kept among the account's recent searches. */
fun submitSearch(state: SearchState, words: String, model: AppModel, account: AccountContext, page: Page) {
    val trimmed = words.trim()
    if (trimmed.isEmpty()) return
    state.look(trimmed)
    model.changeTabs { move(page.id, Route.Search(trimmed), trimmed) }
    model.searched(account.did, trimmed)
}

/**
 * A search's page: what was found, by kind, chosen over the box at the foot of the screen. Something new being typed, the
 * card of filters and what's been looked for floats over it (see [SearchCard]), what was found dimmed under it.
 */
@Composable
fun SearchScreen(state: SearchState, page: Page, model: AppModel, actions: PostActions, interactions: Interactions, bottom: Int) {
    val account = actions.account
    val focus = LocalFocusManager.current
    BackHandler(enabled = state.editing && state.looked.isNotEmpty()) {
        state.stopEditing()
        focus.clearFocus()
    }
    if (state.looked.isEmpty()) return
    // Looked for again in the same words too, what was found let go of.
    LaunchedEffect(state.section, state.people, state.feeds, account.did) {
        when (state.section) {
            SearchState.Section.PEOPLE -> state.loadPeople(account)
            SearchState.Section.FEEDS -> state.loadFeeds(account)
            else -> Unit
        }
    }
    Box(Modifier.fillMaxSize()) {
        when (state.section) {
            SearchState.Section.TOP -> state.top?.let { FeedList(it, actions, interactions, bottom = bottom, empty = "No posts found.") }
            SearchState.Section.LATEST -> state.latest?.let { FeedList(it, actions, interactions, bottom = bottom, empty = "No posts found.") }
            SearchState.Section.PEOPLE -> Found(state.people, "No user found.", bottom, { actions.model.act { state.loadPeople(account) } }) { who ->
                PersonRow(who, actions, interactions)
            }
            SearchState.Section.FEEDS -> Found(state.feeds, "No feeds found.", bottom, { actions.model.act { state.loadFeeds(account) } }) { feed -> FeedRow(feed, actions) }
        }
        Sections(
            SearchState.Section.entries.map { it.title to it.icon }, state.section.ordinal, { state.section = SearchState.Section.entries[it] },
            overBar(bottom, clear = false),
            prepare = { at ->
                when (SearchState.Section.entries[at]) {
                    SearchState.Section.TOP -> state.top?.prepare(account)
                    SearchState.Section.LATEST -> state.latest?.prepare(account)
                    SearchState.Section.PEOPLE -> state.loadPeople(account)
                    SearchState.Section.FEEDS -> state.loadFeeds(account)
                }
            },
        )
    }
}

@Composable
private fun <T> Found(fetched: Fetched<List<T>>, empty: String, bottom: Int, again: () -> Unit, row: @Composable (T) -> Unit) {
    val found = fetched.value
    when {
        found == null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            if (fetched.failed) TryAgain("Couldn't search.", again = again) else Waiting()
        }
        found.isEmpty() -> Message(empty)
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = pagePadding(bottom)) {
            items(found) { row(it) }
        }
    }
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = Parfait.colors.faint, textAlign = TextAlign.Center)
    }
}

/**
 * A search being typed, as the iOS app has it: a card floating over the page, over the box at the foot where the thumb is.
 * What's much talked about and what's been looked for lately, or, as it's typed, what the word could be and people it could
 * be, opened at a tap; or the filters there are, asked for with their button. Looked for, the results open as a page.
 */
@Composable
fun SearchCard(
    state: SearchState, model: AppModel, account: AccountContext, submit: (String) -> Unit, openPerson: (ProfileBasic) -> Unit,
    /** A Bluesky or parfait link typed or pasted in: gone to, rather than looked for. */
    openLink: (String) -> Unit = {},
    openTrend: (Trend) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    val recent = model.recentSearches[account.did].orEmpty()
    val recentPeople = model.recentPeople[account.did].orEmpty()
    val typed = state.text.trim()
    // The word being typed, as the web and the iOS app read it: a filter that takes a person, a date or a language, or
    // the start of a filter.
    val word = SearchAssist.word(state.text)
    val person = SearchAssist.person(word)
    // Who the words could be: once there's a little typed and it isn't a filter; in a filter that takes a person, who
    // that could be.
    val lookingUp = when {
        person != null -> person.second.removePrefix("@").takeIf { it.isNotEmpty() }
        typed.length >= 2 && ':' !in typed && ' ' !in typed -> typed.removePrefix("@")
        else -> null
    }
    var people by remember { mutableStateOf<List<ProfileBasic>>(emptyList()) }
    LaunchedEffect(lookingUp, account.did) {
        if (lookingUp == null) {
            people = emptyList()
            return@LaunchedEffect
        }
        delay(200)
        people = quietly { account.client.suggestPeople(lookingUp) }.orEmpty()
    }
    LaunchedEffect(account.did) { model.readTrends(account) }
    val trends = remember(model.trends, account.moderation) { model.trends.filter { !it.isMuted(account.moderation) } }
    // Put in for the word being typed.
    fun fill(text: String) = state.box.setTextAndPlaceCursorAtEnd(SearchAssist.replacingWord(state.text, text))
    // Those a filter's value could be: with none of it typed yet, those opened from search lately.
    val those = if (person != null && lookingUp == null) recentPeople.map { it.basic } else people
    // You, where it means something.
    val you = person != null && person.first != "from:" && "me".startsWith(person.second.lowercase()) && !account.isGuest
    // Those whose name or code a language filter's value starts: with none of it typed yet, those you write in and the phone's first.
    val languages = remember(word) {
        val start = Regex("-?lang:(.*)").matchEntire(word)?.groupValues?.get(1)?.lowercase() ?: return@remember emptyList()
        val likely = (model.lastLangs + Translations.phoneLang + "en").distinct()
        PostLanguages.all.map { it.first to PostLanguages.name(it.first) }
            .filter { (code, name) -> code.startsWith(start) || name.lowercase().startsWith(start) }
            .sortedBy { (code, _) -> likely.indexOf(code).let { if (start.isEmpty() && it >= 0) it else likely.size } }.take(5)
    }
    val date = SearchAssist.date(word)
    // Nothing to offer for a filter's value, a site linked to say: no card, rather than an empty one.
    val valued = SearchAssist.fills.any { word.removePrefix("-").startsWith(it.insert) }
    if (valued && !state.showingFilters && !you && languages.isEmpty() && date == null && (person == null || those.isEmpty())) return
    // A link to a post, a feed, a list, a starter pack or someone: gone to, as on the web and the iOS app.
    val linked = remember(typed) { Links.target(typed) }
    // The filters the word could be (from two letters, as on the web), then people.
    val filtersFor = if (word.length >= 2) SearchAssist.filters(word) else emptyList()
    val suggests = filtersFor.isNotEmpty() || people.isNotEmpty() && typed.isNotEmpty()
    val anyRecent = recent.isNotEmpty() || recentPeople.isNotEmpty()
    val showsTrends = typed.isEmpty() && trends.isNotEmpty()
    // Nor where there's nothing else to show.
    if (!state.showingFilters && !valued && linked == null && !suggests && !anyRecent && !showsTrends) return
    val shape = RoundedCornerShape(24.dp)
    AnimatedContent(
        state.showingFilters,
        modifier.fillMaxWidth()
            .shadow(16.dp, shape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.22f))
            .clip(shape).background(colors.lifted).border(1.dp, colors.rim, shape),
        transitionSpec = { fadeIn(tween(160, 40)) togetherWith fadeOut(tween(90)) using SizeTransform(clip = false) { _, _ -> tween(200) } },
        contentAlignment = Alignment.BottomCenter, label = "filters",
    ) { filters ->
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
            if (filters) {
                SearchFilters(state, guest = account.isGuest)
                return@Column
            }
            // At the top, so what's under it stays by the thumb, and still, as it comes.
            AnimatedVisibility(
                showsTrends,
                enter = fadeIn(tween(200, 60)) + expandVertically(tween(200)), exit = fadeOut(tween(90)) + shrinkVertically(tween(160)),
            ) { Trending(trends, alone = !anyRecent, openTrend) }
            when {
                linked != null -> Row(
                    Modifier.fillMaxWidth().inCard().clickable { openLink(typed) }.padding(horizontal = 8.dp).heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { Icon(Icons.Go, null, Modifier.size(20.dp), tint = colors.muted) }
                    Text(
                        when (linked) {
                            is Links.Target.Thread, is Links.Target.EditHistory -> "Go to this post"
                            is Links.Target.Feed -> "Go to this feed"
                            is Links.Target.List -> "Go to this list"
                            is Links.Target.StarterPack -> "Go to this starter pack"
                            is Links.Target.Profile, is Links.Target.People -> "Go to this profile"
                        },
                        Modifier.padding(start = 12.dp), style = type.bodyLarge, color = colors.ink,
                    )
                }
                // In a filter that takes a person: you, then those found.
                person != null -> {
                    val filter = person.first
                    if (you) FillRow(Icons.Person, "You", null) { fill(filter + "me") }
                    for (who in those) FillRow(null, who.called, "@${who.handle}".takeIf { who.givenName != null }, who) { fill(filter + who.handle) }
                }
                // In a date: the spans looked back over most.
                date != null -> {
                    for ((name, days) in listOf("A week ago" to 7L, "A month ago" to 30L, "A year ago" to 365L)) {
                        val day = LocalDate.now().minusDays(days).toString()
                        FillRow(Icons.Date, name, day) { fill(date + day) }
                    }
                }
                languages.isNotEmpty() -> {
                    val filter = if (word.startsWith("-")) "-lang:" else "lang:"
                    for ((code, name) in languages) FillRow(Icons.Language, name, code) { fill(filter + code) }
                }
                suggests -> {
                    for (each in filtersFor) FillRow(Icons.Filter, each.meaning, each.insert) { fill(each.insert) }
                    for (who in people) PersonSuggestion(who) { openPerson(who) }
                }
                anyRecent -> {
                    // Recent, and a way to clear all of it, as the iOS app has it.
                    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 14.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Recent", Modifier.weight(1f), style = type.titleSmall, color = colors.faint)
                        TextButton({ model.clearRecent(account.did) }) { Text("Clear", style = type.bodyMedium, color = colors.faint) }
                    }
                    // The people opened from search, a row of their pictures, each with a way to forget them.
                    if (recentPeople.isNotEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            for (person in recentPeople) RecentPersonTile(person, open = { openPerson(person.basic) }) { model.forgetPerson(account.did, person.did) }
                        }
                    }
                    for (words in recent) {
                        Row(
                            Modifier.fillMaxWidth().inCard().clickable { submit(words) }.padding(start = 10.dp).heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Reset, null, Modifier.size(18.dp), tint = colors.faint)
                            Spacer(Modifier.width(14.dp))
                            Text(words, Modifier.weight(1f), style = type.bodyLarge, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton({ model.forgetSearch(account.did, words) }) {
                                Icon(Icons.Close, "Remove “$words”", Modifier.size(18.dp), tint = colors.faint)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The sign a filter goes by. */
private fun filterSign(symbol: String): ImageVector = when (symbol) {
    "person" -> Icons.Person
    "people" -> Icons.People
    "mention" -> Icons.Mention
    "date" -> Icons.Date
    "language" -> Icons.Language
    "link" -> Icons.Link
    "picture" -> Icons.Picture
    "video" -> Icons.Video
    "reply" -> Icons.Reply
    "no-replies" -> Icons.NoReplies
    else -> Icons.Filter
}

/**
 * The filters, as the web and the iOS app show them from their button, in twos: those that take something after them, put
 * in for it to be typed; then those that apply as they are, ticked while they're in, put in or taken out at a tap.
 */
@Composable
private fun SearchFilters(state: SearchState, guest: Boolean) {
    for (pair in SearchAssist.fills.chunked(2)) Row(Modifier.padding(horizontal = 4.dp)) {
        for (fill in pair) FilterCell(
            fill.label, fill.symbol, false,
            Modifier.weight(1f).inCard(4).clickable(role = Role.Button) {
                // What it could be followed by is suggested in place of these.
                state.box.setTextAndPlaceCursorAtEnd(SearchAssist.adding(fill.insert, state.text))
                state.showingFilters = false
            },
        )
    }
    MenuLine(Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
    for (pair in SearchAssist.toggles.filter { !guest || !it.needsAccount }.chunked(2)) Row(Modifier.padding(horizontal = 4.dp)) {
        for (toggle in pair) {
            val on = SearchAssist.has(toggle, state.text)
            FilterCell(
                toggle.label, toggle.symbol, on,
                Modifier.weight(1f).inCard(4).toggleable(on, role = Role.Checkbox) {
                    state.box.setTextAndPlaceCursorAtEnd(SearchAssist.toggling(toggle, state.text))
                },
            )
        }
    }
}

@Composable
private fun FilterCell(label: String, symbol: String, on: Boolean, modifier: Modifier) {
    val colors = Parfait.colors
    Row(modifier.heightIn(min = 48.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(filterSign(symbol), null, Modifier.size(20.dp), tint = if (on) colors.goldInk else colors.muted)
        Text(
            label, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge, color = if (on) colors.goldInk else colors.ink,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (on) Tick()
    }
}

/** What's much talked about, a row of names, each opening Bluesky's feed of it: one line, as the card has the keyboard under it. */
@Composable
private fun Trending(trends: List<Trend>, alone: Boolean, open: (Trend) -> Unit) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    Column(Modifier.fillMaxWidth()) {
        Text("Trending", Modifier.padding(start = 18.dp, top = 10.dp).semantics { heading() }, style = type.titleSmall, color = colors.faint)
        Row(
            // What's been looked for lately has room of its own over it.
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = if (alone) 10.dp else 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (trend in trends) Text(
                trend.name,
                Modifier.clip(CircleShape).background(colors.raised).clickable(role = Role.Button) { open(trend) }.padding(horizontal = 14.dp, vertical = 8.dp),
                style = type.bodyMedium, color = colors.ink, maxLines = 1,
            )
        }
    }
}

/** Someone opened from search lately, as the iOS app shows them: their picture and name, a small ✕ on its corner. */
@Composable
private fun RecentPersonTile(person: RecentPerson, open: () -> Unit, forget: () -> Unit) {
    val colors = Parfait.colors
    Box {
        Column(
            Modifier.width(64.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = open).padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Avatar(person.avatar, 52, name = person.name)
            Text(
                person.name, style = MaterialTheme.typography.bodySmall, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
        Box(
            Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-2).dp).size(28.dp).clip(CircleShape).clickable(onClickLabel = "Remove ${person.name}", onClick = forget),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(20.dp).clip(CircleShape).background(colors.raised).border(1.5.dp, colors.paper, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Close, null, Modifier.size(10.dp), tint = colors.muted)
            }
        }
    }
}

/** Something to press in the card: in from its sides, and round where the card is, so what lights up under a finger fits it. */
private fun Modifier.inCard(inset: Int = 8) = padding(horizontal = inset.dp).clip(RoundedCornerShape(16.dp))

/** Someone the words could be, opened at a tap: their picture, name and handle. */
@Composable
private fun PersonSuggestion(who: ProfileBasic, open: () -> Unit) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    Row(
        Modifier.fillMaxWidth().inCard().clickable(onClick = open).padding(horizontal = 8.dp).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PersonPicture(who, 32)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            NameAndHandle(who, handle = MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * What the word being typed could become, put in at a tap, as the web and the iOS app suggest it: its sign (or the
 * person's picture), what it means, and what's put in the box, faint, in the app's own type.
 */
@Composable
private fun FillRow(icon: ImageVector?, label: String, detail: String?, who: ProfileBasic? = null, fill: () -> Unit) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    Row(
        Modifier.fillMaxWidth().inCard().clickable(onClick = fill).padding(horizontal = 8.dp).heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
            if (who != null) PersonPicture(who, 32)
            else if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = colors.muted)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(label, style = type.bodyLarge, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            detail?.let { Text(it, style = type.bodySmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/**
 * A search's box, at the foot of the screen in the bar's place, rising with the keyboard. Its cross puts the search
 * away, back to the page it was opened over.
 */
@Composable
fun SearchBar(
    state: SearchState, submit: (String) -> Unit, close: () -> Unit,
    /** Faded into the page over it: not where the page is dimmed under a card, which floats as the box does. */
    fade: Boolean = true,
) {
    val colors = Parfait.colors
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(state) { if (state.editing) focus.requestFocus() }
    BackHandler(state.editing && state.showingFilters) { state.showingFilters = false }
    Row(
        Modifier
            .fillMaxWidth()
            .then(
                if (fade) Modifier.background(Brush.verticalGradient(0f to colors.paper.copy(alpha = 0f), 0.3f to colors.paper.copy(alpha = 0.94f), 0.5f to colors.paper))
                else Modifier,
            )
            .navigationBarsPadding()
            .imePadding()
            .padding(start = 16.dp, end = 16.dp, top = BAR_ROOM.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).height(52.dp).lifted(CircleShape).clickable { focus.requestFocus() }.padding(start = 18.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // As on the Search pill it opened from: only the words change.
            Icon(Icons.Search, null, Modifier.size(20.dp), tint = colors.ink)
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                state.box,
                Modifier.weight(1f).focusRequester(focus).onFocusChanged { if (it.isFocused) state.editing = true },
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.goldInk),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Search, autoCorrectEnabled = false),
                onKeyboardAction = {
                    if (state.text.isNotBlank()) {
                        submit(state.text)
                        focusManager.clearFocus()
                    }
                },
                decorator = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (state.text.isEmpty()) Text("Search posts and people", style = MaterialTheme.typography.bodyLarge, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        inner()
                    }
                },
            )
            if (state.text.isNotEmpty()) {
                IconButton({
                    state.box.clearText()
                    focus.requestFocus()
                }) { Icon(Icons.Clear, "Clear text", Modifier.size(20.dp), tint = colors.muted) }
            } else {
                Spacer(Modifier.width(14.dp))
            }
        }
        // The filters, on a button of their own as the iOS app has it: gold while they're shown, the box kept typed in.
        val filtering = state.editing && state.showingFilters
        Box(
            Modifier.size(52.dp).liftedButton().toggleable(filtering, role = Role.Button) {
                state.showingFilters = it
                state.editing = true
                focus.requestFocus()
            },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filters, "Filters", Modifier.size(22.dp), tint = if (filtering) colors.goldInk else colors.ink) }
        Box(
            Modifier.size(52.dp).liftedButton().clickable(onClickLabel = "Close search") {
                focusManager.clearFocus()
                close()
            },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Close, "Close search", Modifier.size(22.dp), tint = colors.ink) }
    }
}

/**
 * Someone as a row: their picture, name and handle, and at the end how you stand with them, on a button to change it
 * (see [FollowButton]); none where `followable` is off, as beside a way to take them off a list.
 */
@Composable
fun PersonRow(
    who: ProfileBasic, actions: PostActions, interactions: Interactions, followable: Boolean = true,
    /** Said after their handle: their part in a group, say. */
    note: String? = null,
    /** Done as their profile opens: a sheet it's in put away. */
    opening: () -> Unit = {},
) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    Row(
        Modifier.fillMaxWidth().clickable { opening(); actions.openProfile(who) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PersonPicture(who, PostSize.AVATAR, live = who.liveNow() != null)
        Spacer(Modifier.width(PostSize.GAP.dp))
        Column(Modifier.weight(1f)) {
            NameAndHandle(who, note = note)
        }
        if (followable) FollowButton(who, actions, interactions, Modifier.padding(start = 8.dp))
    }
}

/**
 * Following someone, or not, and whether they follow you, all on the one button, as the web's lists of people have it:
 * an outline to Follow, or Follow back if they follow you; a soft grey once you do, Following, or Mutuals when you
 * follow each other. Unfollowing is a step away, in its menu, rather than under a thumb going down a list. Nothing for a
 * guest, yourself, or across a block. As wide as its longest words, so it doesn't move as they change.
 */
@Composable
fun FollowButton(who: ProfileBasic, actions: PostActions, interactions: Interactions, modifier: Modifier = Modifier) {
    val account = actions.account
    if (account.isGuest || who.did == account.did) return
    val stands = interactions.viewer(who)
    if (stands.blocking != null || stands.blockingByList != null || stands.blockedBy) return
    val colors = Parfait.colors
    val haptics = LocalHapticFeedback.current
    val following = stands.following != null
    val followsYou = stands.followedBy != null
    var menu by remember { mutableStateOf(false) }
    fun toggle() {
        haptics.performHapticFeedback(if (following) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
        actions.model.act { interactions.toggleFollow(who, account, actions.say) }
    }
    Box(modifier) {
        FollowToggle(following, { now -> if (now) toggle() else menu = true }, Modifier.widthIn(min = 108.dp)) {
            Text(
                when {
                    following -> if (followsYou) "Mutuals" else "Following"
                    followsYou -> "Follow back"
                    else -> "Follow"
                },
                style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false,
            )
        }
        Menu(menu, { menu = false }) {
            DropdownMenuItem(
                { MenuText("Unfollow", color = colors.liveInk) }, { menu = false; toggle() },
                leadingIcon = { Icon(Icons.RemovePerson, null, Modifier.size(20.dp), tint = colors.liveInk) },
            )
        }
    }
}

/** A feed found: its picture, name and maker, how many like it, and what it says it is. */
@Composable
fun FeedRow(feed: FeedInfo, actions: PostActions) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    Row(
        Modifier.fillMaxWidth().clickable { actions.model.openFeed(Route.Feed(feed.uri), feed.displayName, feed.avatar) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Box(Modifier.size(PostSize.AVATAR.dp).clip(RoundedCornerShape(10.dp)).background(colors.raised), contentAlignment = Alignment.Center) {
            if (feed.avatar != null) SmallPicture(feed.avatar, Modifier.matchParentSize())
            else Icon(Icons.Feed, null, Modifier.size(20.dp), tint = colors.faint)
        }
        Spacer(Modifier.width(PostSize.GAP.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(feed.displayName, style = type.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "Feed by @${feed.creator.handle}",
                style = type.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            feed.description?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = type.bodyMedium, color = colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
