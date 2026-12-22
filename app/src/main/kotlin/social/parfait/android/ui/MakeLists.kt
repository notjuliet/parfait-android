package social.parfait.android.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import social.parfait.android.trouble
import social.parfait.kit.FeedInfo
import social.parfait.kit.ListDraft
import social.parfait.kit.ListInfo
import social.parfait.kit.ListLimits
import social.parfait.kit.PackDraft
import social.parfait.kit.PackLimits
import social.parfait.kit.Picture
import social.parfait.kit.PreparedImage
import social.parfait.kit.ProfileBasic
import social.parfait.kit.ProfilePicture
import social.parfait.kit.Route
import social.parfait.kit.SavedFeed
import social.parfait.kit.StarterPack
import social.parfait.kit.addToList
import social.parfait.kit.createList
import social.parfait.kit.createStarterPack
import social.parfait.kit.deleteList
import social.parfait.kit.deleteRecord
import social.parfait.kit.deleteStarterPack
import social.parfait.kit.listInfo
import social.parfait.kit.quietly
import social.parfait.kit.savedFeeds
import social.parfait.kit.searchPeople
import social.parfait.kit.starterPack
import social.parfait.kit.updateList
import social.parfait.kit.updateStarterPack

/** A sheet the height of the screen: Cancel, its title, and what it saves with, over what's in it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditorSheet(
    title: String, action: String, enabled: Boolean, busy: Boolean, close: () -> Unit, act: () -> Unit,
    /** Whether there's anything to cancel: not where each change is saved as it's made. */
    cancellable: Boolean = true,
    /** Whether something's been changed that isn't saved: left only once that's been asked about. */
    changed: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Parfait.colors
    var leaving by remember { mutableStateOf(false) }
    val leave = { if (changed) leaving = true else close() }
    val held = changed || busy
    if (leaving) AskToDiscard({ leaving = false }, close)
    ModalBottomSheet(
        close, sheetState = wholeSheet(held),
        containerColor = colors.paper, dragHandle = null, sheetGesturesEnabled = !held,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !held, shouldDismissOnClickOutside = !held),
    ) {
        BackHandler(held) { if (!busy) leave() }
        Column(Modifier.fillMaxHeight().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (cancellable) TextButton(leave, enabled = !busy) { Text("Cancel") } else Spacer(Modifier.width(72.dp))
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = colors.ink, textAlign = TextAlign.Center)
                Button(act, enabled = enabled && !busy, colors = ButtonDefaults.buttonColors(containerColor = colors.ink, contentColor = colors.paper), shapes = ButtonDefaults.shapes()) {
                    if (busy) CircularProgressIndicator(Modifier.size(16.dp), color = colors.paper, strokeWidth = 2.dp) else Text(action)
                }
            }
            Hairline()
            content()
        }
    }
}

/**
 * Something just made, once Bluesky has it to show: it takes a moment to get there, so it's asked for again, a little
 * longer apart each time, as a new post is. Null if it hasn't come in about eleven seconds.
 */
private suspend fun <T : Any> arrived(read: suspend () -> T): T? {
    repeat(8) { attempt ->
        quietly { read() }?.let { return it }
        delay(400L + attempt * 300L)
    }
    return null
}

/** Something changed: read again now, and again a moment later, once Bluesky has caught up everywhere. */
fun reread(scope: CoroutineScope, load: suspend () -> Unit) {
    scope.launch {
        load()
        delay(2000)
        load()
    }
}

/** What's been changed and not saved, asked about before it's let go of. */
@Composable
internal fun AskToDiscard(dismiss: () -> Unit, discard: () -> Unit) =
    Confirm("Discard your changes?", null, "Discard", dismiss, cancel = "Keep editing", confirm = discard)

/** Throwing away, asked first: it can't be undone. */
@Composable
private fun AskToDelete(what: String, said: String, dismiss: () -> Unit, delete: () -> Unit) = Confirm("Delete $what?", said, "Delete", dismiss, confirm = delete)

/**
 * Making a list, or changing one of yours, as on the web and the iOS app: its picture, name and words, and for a new one,
 * its kind: to read, or to mute or block everyone on it. One of yours can be thrown away from here, asked first. A new one
 * opens once made, with `adding` on it if it was made for someone.
 */
@Composable
fun ListEditor(list: ListInfo?, actions: PostActions, adding: ProfileBasic? = null, close: (changed: Boolean) -> Unit) {
    val account = actions.account
    val did = account.viewer ?: return
    val client = account.repo
    val colors = Parfait.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(list?.name ?: "") }
    var description by remember { mutableStateOf(list?.description ?: "") }
    var moderation by remember { mutableStateOf(list?.isModeration ?: false) }
    var picture by remember { mutableStateOf<Pair<PreparedImage, Bitmap>?>(null) }
    var removed by remember { mutableStateOf(false) }
    var cropping by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val draft = ListDraft(
        name, description, moderation,
        when {
            picture != null -> Picture.New(picture!!.first)
            removed -> Picture.Removed
            else -> Picture.Unchanged
        },
    )
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            cropping = quietly { decode(context, uri) }
            if (cropping == null) error = "Couldn't read that picture."
        }
    }

    fun save() {
        busy = true
        error = null
        actions.model.act {
            try {
                if (list == null) {
                    val made = client.createList(draft, did)
                    val left = adding?.takeIf { who -> quietly { client.addToList(made, who.did, did) } == null }
                    // Opened once Bluesky has it, not before.
                    arrived { account.client.listInfo(made) }
                    close(true)
                    actions.model.pushAs(account, Route.FeedList(made), name.trim())
                    actions.say(if (left == null) "List made" else "List made, but @${left.handle} couldn't be put on it")
                } else {
                    client.updateList(list.uri, draft, did)
                    close(true)
                    actions.say("List saved")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = trouble(failure, "Couldn't save the list.")
            } finally {
                busy = false
            }
        }
    }

    // Saved only once something's changed.
    val changed = name != list?.name.orEmpty() || description != list?.description.orEmpty() || picture != null || removed
    EditorSheet(
        if (list == null) "New list" else "Edit list", if (list == null) "Make" else "Save", draft.fits && changed, busy, { close(false) }, ::save, changed = changed,
    ) {
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            error?.let { Text(it, color = colors.liveInk, style = MaterialTheme.typography.bodyMedium) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(72.dp).clip(RoundedCornerShape(14.dp)).background(colors.raised)
                        .clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    contentAlignment = Alignment.Center,
                ) {
                    val shown = picture
                    when {
                        shown != null -> Image(shown.second.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        !removed && list?.avatar != null -> AsyncImage(list.avatar, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else -> Icon(Icons.Picture, "Choose a picture", Modifier.size(26.dp), tint = colors.muted)
                    }
                }
                Spacer(Modifier.width(12.dp))
                if (picture != null || (!removed && list?.avatar != null)) {
                    TextButton({ picture = null; removed = true }) { Text("Remove picture") }
                } else {
                    Text("A picture, if you like", style = MaterialTheme.typography.bodyMedium, color = colors.faint)
                }
            }
            OutlinedTextField(
                name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            OutlinedTextField(
                description, { description = it }, Modifier.fillMaxWidth(), label = { Text("What it's for (optional)") }, minLines = 3, maxLines = 8,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            if (!draft.fits && name.isNotBlank()) {
                Text(
                    if (!ListLimits.takes(name)) "That name's too long." else "What it's for takes ${ListLimits.DESCRIPTION} characters.",
                    style = MaterialTheme.typography.bodyMedium, color = colors.goldInk,
                )
            }
            // Its kind, for a new one: a list's kind is kept once it's made.
            if (list == null) {
                Text("Kind", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = colors.faint)
                for ((value, word, about) in listOf(
                    Triple(false, "To read", "Its posts can be read as a feed."),
                    Triple(true, "To mute or block", "Everyone on it can be muted or blocked at once."),
                )) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(moderation == value, role = Role.RadioButton) { moderation = value },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(moderation == value, null)
                        Column(Modifier.padding(start = 8.dp)) {
                            Text(word, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                            Text(about, style = MaterialTheme.typography.bodyMedium, color = colors.faint)
                        }
                    }
                }
            } else {
                Spacer(Modifier.size(12.dp))
                TextButton({ deleting = true }, enabled = !busy) { Text("Delete list", color = colors.liveInk) }
            }
        }
    }
    cropping?.let { bitmap ->
        PictureCropper(bitmap, ProfilePicture.Kind.AVATAR, cancel = { cropping = null }) { image, shown ->
            cropping = null
            picture = image to shown
            removed = false
        }
    }
    if (deleting && list != null) {
        AskToDelete("this list", "Everyone's taken off it too. This can't be undone.", { deleting = false }) {
            deleting = false
            busy = true
            actions.model.act {
                try {
                    client.deleteList(list.uri, did)
                    close(true)
                    actions.model.gone(Route.FeedList(list.uri))
                    actions.say("List deleted")
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    error = trouble(failure, "Couldn't delete the list.")
                } finally {
                    busy = false
                }
            }
        }
    }
}

/**
 * Putting people on one of your lists, or a starter pack's: looked up by name or handle, then a tap on each to put them
 * on it, or take them back off. At most `most`, where there's a limit.
 */
@Composable
fun AddPeople(list: String, name: String, people: PeopleState, actions: PostActions, most: Int? = null, close: () -> Unit) {
    val account = actions.account
    val did = account.viewer ?: return
    val client = account.repo
    val colors = Parfait.colors
    val field = rememberTextFieldState()
    val words = field.text.toString()
    // Those found for what's typed: none yet, till they've been looked for; and whether they couldn't be.
    var found by remember { mutableStateOf<List<ProfileBasic>?>(null) }
    var failed by remember { mutableStateOf(false) }
    // What couldn't be done, said here: under the sheet, it wouldn't be seen.
    var refused by remember { mutableStateOf<String?>(null) }
    // Everyone on it up front, so whoever is already shows ticked, and none is put on it twice.
    val known = rememberFetched(people) { true.takeIf { people.all(account) } }
    val pending = remember { mutableStateMapOf<String, Boolean>() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { quietly { focus.requestFocus() } }
    LaunchedEffect(words) {
        val typed = words.trim()
        failed = false
        if (typed.isEmpty()) {
            found = null
            return@LaunchedEffect
        }
        // Once typing stops.
        delay(250)
        val matching = quietly { account.client.searchPeople(typed, limit = 25) }
        found = matching
        failed = matching == null
    }
    EditorSheet("Add people to $name", "Done", true, false, close, close, cancellable = false) {
        FindField(field, "Search people", Modifier.padding(horizontal = 16.dp, vertical = 12.dp).focusRequester(focus))
        refused?.let { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium, color = colors.liveInk) }
        if (known.value == null) return@EditorSheet known.Shown("Couldn't load who's on it") {}
        most?.let { Text("${people.places.size} of $it", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = colors.faint) }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (failed || found?.isEmpty() == true) item("none") {
                Text(
                    if (failed) "Couldn't look for them." else "No one found.", Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyLarge, color = colors.faint,
                )
            }
            items(found.orEmpty(), key = { it.did }) { who ->
                val item = people.places[who.did]
                val on = item != null
                val full = most != null && people.places.size >= most
                Row(
                    Modifier.fillMaxWidth().toggleable(on, enabled = pending[who.did] != true && (on || !full), role = Role.Checkbox) {
                        pending[who.did] = true
                        refused = null
                        actions.model.act {
                            try {
                                if (item != null) {
                                    client.deleteRecord(item)
                                    people.removed(who.did)
                                } else {
                                    people.added(who, client.addToList(list, who.did, did))
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                refused = if (on) "Couldn't take ${who.name} off" else "Couldn't add ${who.name}"
                            } finally {
                                pending.remove(who.did)
                            }
                        }
                    }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PersonPicture(who, PostSize.AVATAR)
                    Spacer(Modifier.width(PostSize.GAP.dp))
                    Column(Modifier.weight(1f)) {
                        Text(who.name, style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("@${who.handle}", style = MaterialTheme.typography.bodyMedium, color = colors.faint, maxLines = 1)
                    }
                    if (pending[who.did] == true) CircularProgressIndicator(Modifier.size(20.dp), color = colors.gold, strokeWidth = 2.dp)
                    else Checkbox(on, null)
                }
            }
        }
    }
}

/**
 * Making a starter pack, or changing one of yours, as on the web and the iOS app: its name, words and up to three feeds,
 * picked from those in it and those you've saved. One of yours can be thrown away from here, asked first. A new one opens
 * once made, to put people in it.
 */
@Composable
fun PackEditor(pack: StarterPack?, actions: PostActions, close: (changed: Boolean) -> Unit) {
    val account = actions.account
    val did = account.viewer ?: return
    val client = account.repo
    val colors = Parfait.colors
    var name by remember { mutableStateOf(pack?.info?.name ?: "") }
    var description by remember { mutableStateOf(pack?.info?.description ?: "") }
    var feeds by remember { mutableStateOf(pack?.feeds?.map { it.uri } ?: emptyList()) }
    var choices by remember { mutableStateOf(pack?.feeds ?: emptyList<FeedInfo>()) }
    var busy by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // The feeds to choose from: those already in it, then the ones saved, once each.
    LaunchedEffect(account.did) {
        val saved = account.preferences?.let { quietly { account.client.savedFeeds(it) } }.orEmpty().filterIsInstance<SavedFeed.Feed>().map { it.feed }
        choices = (choices + saved).distinctBy { it.uri }
    }
    val draft = PackDraft(name, description, feeds)

    fun save() {
        busy = true
        error = null
        actions.model.act {
            try {
                if (pack == null) {
                    val made = client.createStarterPack(draft, did)
                    arrived { account.client.starterPack(made) }
                    close(true)
                    actions.model.pushAs(account, Route.StarterPack(made), name.trim())
                } else {
                    client.updateStarterPack(pack.info.uri, draft, did)
                    close(true)
                }
                actions.say(if (pack == null) "Starter pack made" else "Starter pack saved")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = trouble(failure, "Couldn't save the starter pack.")
            } finally {
                busy = false
            }
        }
    }

    val changed = name != pack?.info?.name.orEmpty() || description != pack?.info?.description.orEmpty() || feeds != pack?.feeds?.map { it.uri }.orEmpty()
    EditorSheet(
        if (pack == null) "New starter pack" else "Edit starter pack", if (pack == null) "Make" else "Save", draft.fits && changed, busy, { close(false) }, ::save,
        changed = changed,
    ) {
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            error?.let { Text(it, color = colors.liveInk, style = MaterialTheme.typography.bodyMedium) }
            OutlinedTextField(
                name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true,
                placeholder = { Text("Artists to follow, My friends…") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            OutlinedTextField(
                description, { description = it }, Modifier.fillMaxWidth(), label = { Text("Who it's for (optional)") }, minLines = 3, maxLines = 8,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            if (!draft.fits && name.isNotBlank() && feeds.size <= PackLimits.FEEDS) {
                Text("Too long: a name takes ${PackLimits.NAME} characters, its words ${PackLimits.DESCRIPTION}.", style = MaterialTheme.typography.bodyMedium, color = colors.goldInk)
            }
            Row {
                Text("Feeds", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = colors.faint)
                Text("${feeds.size} of ${PackLimits.FEEDS}", style = MaterialTheme.typography.bodyMedium, color = colors.faint)
            }
            if (choices.isEmpty()) Text("Feeds you save can be added here.", style = MaterialTheme.typography.bodyMedium, color = colors.faint)
            for (feed in choices) {
                val on = feed.uri in feeds
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(on, enabled = on || feeds.size < PackLimits.FEEDS, role = Role.Checkbox) {
                        feeds = if (on) feeds - feed.uri else feeds + feed.uri
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(on, null)
                    Text(feed.displayName, Modifier.padding(start = 4.dp).weight(1f), style = MaterialTheme.typography.bodyLarge, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (pack != null) {
                Spacer(Modifier.size(12.dp))
                TextButton({ deleting = true }, enabled = !busy) { Text("Delete starter pack", color = colors.liveInk) }
            }
        }
    }
    if (deleting && pack != null) {
        AskToDelete("this starter pack", "Its people are taken out of it too. This can't be undone.", { deleting = false }) {
            deleting = false
            busy = true
            actions.model.act {
                try {
                    client.deleteStarterPack(pack.info.uri, pack.info.list, did)
                    close(true)
                    actions.model.gone(Route.StarterPack(pack.info.uri))
                    actions.say("Starter pack deleted")
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    error = trouble(failure, "Couldn't delete the starter pack.")
                } finally {
                    busy = false
                }
            }
        }
    }
}
