package social.parfait.android.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import java.io.ByteArrayOutputStream
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import social.parfait.kit.Draft
import social.parfait.kit.ImageFitting
import social.parfait.kit.LinkRow
import social.parfait.kit.Picture
import social.parfait.kit.PreparedImage
import social.parfait.kit.ProfileChangedElsewhere
import social.parfait.kit.ProfileDetailed
import social.parfait.kit.ProfileEdits
import social.parfait.kit.ProfileLimits
import social.parfait.kit.ProfileLinks
import social.parfait.kit.ProfilePicture
import social.parfait.kit.SiteLinks
import social.parfait.kit.StoredProfile
import social.parfait.kit.saveProfile
import social.parfait.kit.storedLinks
import social.parfait.kit.storedProfile

/** A picture as it stands in the editor: as it was, taken away, or a new one, made ready, with how it looks. */
private sealed interface Changing {
    data object Same : Changing
    data object Gone : Changing
    data class New(val image: PreparedImage, val shown: Bitmap) : Changing
}

private val Changing.picture: Picture
    get() = when (this) {
        Changing.Same -> Picture.Unchanged
        Changing.Gone -> Picture.Removed
        is Changing.New -> Picture.New(image)
    }

/**
 * Your own profile, to change, as on the web and the iOS app: its banner and picture, name, pronouns, bio and links. Read
 * as it's stored when it opens, so a save keeps everything else in it (a pinned post) as it was, and never writes over a
 * change made elsewhere meanwhile. A picture picked is cropped to the shape it's shown in first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfile(profile: ProfileDetailed, actions: PostActions, close: (saved: Boolean) -> Unit) {
    val account = actions.account
    val did = account.viewer ?: return
    val client = account.pds ?: account.client
    val colors = Parfait.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var stored by remember { mutableStateOf<StoredProfile?>(null) }
    var failed by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var pronouns by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf("") }
    var linksBefore by remember { mutableStateOf<List<LinkRow>>(emptyList()) }
    var links by remember { mutableStateOf<List<LinkRow>>(emptyList()) }
    var avatar by remember { mutableStateOf<Changing>(Changing.Same) }
    var banner by remember { mutableStateOf<Changing>(Changing.Same) }
    var cropping by remember { mutableStateOf<Pair<ProfilePicture.Kind, Bitmap>?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var leaving by remember { mutableStateOf(false) }

    suspend fun load() {
        failed = false
        try {
            val read = client.storedProfile(did)
            val readLinks = client.storedLinks(did, read)
            stored = read
            name = read.displayName
            pronouns = read.pronouns
            bio = read.description
            linksBefore = readLinks
            links = readLinks
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }
    LaunchedEffect(did) { load() }

    val read = stored
    val changed = read != null && (name != read.displayName || pronouns != read.pronouns || bio != read.description ||
        avatar != Changing.Same || banner != Changing.Same || ProfileLinks.changed(linksBefore, links))
    val linksChanged = ProfileLinks.changed(linksBefore, links)
    val edits = ProfileEdits(name, bio, pronouns, avatar.picture, banner.picture, if (linksChanged) linksBefore to links else null)
    val fits = ProfileLimits.fit(edits)

    var picking by remember { mutableStateOf(ProfilePicture.Kind.AVATAR) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val bitmap = runCatching { decode(context, uri) }.getOrNull()
            if (bitmap == null) error = "Couldn't read that picture." else cropping = picking to bitmap
        }
    }
    fun choose(kind: ProfilePicture.Kind) {
        picking = kind
        pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    fun save() {
        val from = stored ?: return
        saving = true
        error = null
        actions.model.act {
            try {
                client.saveProfile(did, from, edits)
                actions.say("Profile saved")
                close(true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (changedElsewhere: ProfileChangedElsewhere) {
                error = changedElsewhere.message
            } catch (failure: Exception) {
                error = failure.message ?: "Couldn't save your profile."
            } finally {
                saving = false
            }
        }
    }

    fun cancel() {
        if (changed) leaving = true else close(false)
    }

    ModalBottomSheet(
        onDismissRequest = { cancel() },
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
        containerColor = colors.paper,
        dragHandle = null,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false, shouldDismissOnClickOutside = false),
    ) {
        BackHandler { cancel() }
        Column(Modifier.fillMaxHeight().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(::cancel) { Text("Cancel") }
                Text("Edit profile", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = colors.ink, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Button(
                    ::save, enabled = changed && fits && !saving,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.ink, contentColor = colors.paper),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    if (saving) CircularProgressIndicator(Modifier.size(16.dp), color = colors.paper, strokeWidth = 2.dp) else Text("Save")
                }
            }
            HorizontalDivider(color = colors.line)
            if (read == null) {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    if (!failed) Waiting()
                    else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Couldn't read your profile", color = colors.muted)
                        TextButton({ scope.launch { load() } }) { Text("Try again") }
                    }
                }
                return@Column
            }
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                error?.let { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = colors.live, style = MaterialTheme.typography.bodyMedium) }
                // The banner, three wide to one high, and the picture, round, over its foot: each tapped to change, ✕ to take away.
                Box(Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().aspectRatio(3f).background(colors.raised).clickable { choose(ProfilePicture.Kind.BANNER) }) {
                        when (val shown = banner) {
                            is Changing.New -> Image(shown.shown.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            Changing.Same -> profile.banner?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                            Changing.Gone -> Unit
                        }
                        PictureSign(Icons.Camera, "Change banner", Modifier.align(Alignment.Center))
                        val hasBanner = banner is Changing.New || (banner == Changing.Same && profile.banner != null)
                        if (hasBanner) PictureSign(Icons.Close, "Remove banner", Modifier.align(Alignment.TopEnd).padding(8.dp)) { banner = Changing.Gone }
                    }
                    Box(
                        Modifier.padding(start = 16.dp, top = 80.dp).size(88.dp).clip(CircleShape).background(colors.raised)
                            .border(3.dp, colors.paper, CircleShape).clickable { choose(ProfilePicture.Kind.AVATAR) },
                    ) {
                        when (val shown = avatar) {
                            is Changing.New -> Image(shown.shown.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            Changing.Same -> profile.basic.avatar?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                            Changing.Gone -> Unit
                        }
                        PictureSign(Icons.Camera, "Change picture", Modifier.align(Alignment.Center))
                    }
                    val hasAvatar = avatar is Changing.New || (avatar == Changing.Same && profile.basic.avatar != null)
                    if (hasAvatar) {
                        PictureSign(Icons.Close, "Remove picture", Modifier.padding(start = 84.dp, top = 80.dp)) { avatar = Changing.Gone }
                    }
                }
                Spacer(Modifier.size(12.dp))
                Field("Display name", name, ProfileLimits.NAME) { name = it }
                Field("Pronouns", pronouns, ProfileLimits.PRONOUNS) { pronouns = it }
                Field("Bio", bio, ProfileLimits.BIO, lines = 5) { bio = it }
                LinksEditor(links, did) { links = it }
                Spacer(Modifier.size(32.dp))
            }
        }
    }

    cropping?.let { (kind, bitmap) ->
        PictureCropper(bitmap, kind, cancel = { cropping = null }) { image, shown ->
            cropping = null
            if (kind == ProfilePicture.Kind.AVATAR) avatar = Changing.New(image, shown) else banner = Changing.New(image, shown)
        }
    }
    if (leaving) {
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text("Discard your changes?") },
            confirmButton = { TextButton({ leaving = false; close(false) }) { Text("Discard", color = colors.live) } },
            dismissButton = { TextButton({ leaving = false }) { Text("Keep editing") } },
            containerColor = colors.paper,
        )
    }
}

/** A small dark disc with a sign on it, over a picture: what tapping there does. */
@Composable
private fun PictureSign(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier = Modifier, action: (() -> Unit)? = null) {
    Box(
        modifier.size(32.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
            .then(if (action != null) Modifier.clickable(onClickLabel = label, onClick = action) else Modifier),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(18.dp), tint = Color.White) }
}

/** A field with its name over it, and, once it's close to running out, how much room is left: over, in red. */
@Composable
private fun Field(label: String, value: String, limit: Int, lines: Int = 1, change: (String) -> Unit) {
    val colors = Parfait.colors
    val left = ProfileLimits.left(value, limit)
    OutlinedTextField(
        value, change, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        label = { Text(label) }, singleLine = lines == 1, minLines = lines, maxLines = if (lines == 1) 1 else 10,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        supportingText = if (left <= limit / 5) ({ Text("$left", color = if (left < 0) colors.live else colors.faint) }) else null,
        isError = left < 0,
    )
}

/**
 * Links, in the order they show, as the web and the iOS app have them: each its icon (tapped, one of your own is chosen, or
 * its site's again), its address and, if you like, a title (its page's, filled in once you pause typing the address,
 * unless you've written one); moved up or down, or taken off, from its menu. Ten at most.
 */
@Composable
private fun LinksEditor(rows: List<LinkRow>, did: String, change: (List<LinkRow>) -> Unit) {
    val colors = Parfait.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The row an icon's being chosen for, and what went wrong making one.
    var choosingFor by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf<Pair<String, String>?>(null) }
    val rowsNow by rememberUpdatedState(rows)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val id = choosingFor ?: return@rememberLauncherForActivityResult
        choosingFor = null
        if (uri != null) scope.launch {
            failed = null
            val icon = runCatching { prepareIcon(decode(context, uri)) }.getOrNull()
            if (icon == null) failed = id to "That picture couldn't be made into an icon"
            else change(rowsNow.map { if (it.id == id) it.copy(icon = LinkRow.LinkIcon.Own(icon)) else it })
        }
    }
    Text("Links", Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = colors.goldInk)
    // Dragged by its handle into a new place, as the iOS app has it: the row held follows the finger, over the rest, and
    // swaps with the one it passes halfway. Move up and Move down stay in its menu, for TalkBack.
    var dragging by remember { mutableStateOf<String?>(null) }
    var shift by remember { mutableFloatStateOf(0f) }
    val heights = remember { mutableStateMapOf<String, Int>() }
    val haptic = LocalHapticFeedback.current
    rows.forEachIndexed { index, row -> key(row.id) {
        // Its page's title, once the address has been left alone a moment, unless one's been written.
        LaunchedEffect(row.id, row.url) {
            if (row.title.isNotBlank() && !row.autoTitle) return@LaunchedEffect
            val address = ProfileLinks.address(row.url) ?: return@LaunchedEffect
            delay(700)
            val title = ProfileLinks.title(address) ?: return@LaunchedEffect
            change(rowsNow.map { if (it.id == row.id && (it.title.isBlank() || it.autoTitle)) it.copy(title = title, autoTitle = true) else it })
        }
        fun moved(by: Int) = change(rows.toMutableList().apply { add(index + by, removeAt(index)) })
        val held = dragging == row.id
        Row(
            Modifier.fillMaxWidth().zIndex(if (held) 1f else 0f).onSizeChanged { heights[row.id] = it.height }
                .graphicsLayer { if (held) translationY = shift }
                .then(if (held) Modifier.background(colors.lifted, RoundedCornerShape(14.dp)) else Modifier)
                .padding(start = 4.dp, end = 4.dp, top = 6.dp),
        ) {
            Box(
                Modifier.size(width = 28.dp, height = 56.dp).pointerInput(row.id) {
                    detectDragGestures(
                        onDragStart = {
                            dragging = row.id
                            shift = 0f
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDragEnd = { dragging = null; shift = 0f },
                        onDragCancel = { dragging = null; shift = 0f },
                    ) { change, amount ->
                        change.consume()
                        shift += amount.y
                        val now = rowsNow
                        val at = now.indexOfFirst { it.id == row.id }
                        if (at < 0) return@detectDragGestures
                        // Past halfway over the next or the one before: the two swap, the row still under the finger.
                        if (shift > 0 && at < now.lastIndex) {
                            val next = heights[now[at + 1].id] ?: return@detectDragGestures
                            if (shift > next / 2f) {
                                change(now.toMutableList().apply { add(at + 1, removeAt(at)) })
                                shift -= next
                                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                        } else if (shift < 0 && at > 0) {
                            val before = heights[now[at - 1].id] ?: return@detectDragGestures
                            if (-shift > before / 2f) {
                                change(now.toMutableList().apply { add(at - 1, removeAt(at)) })
                                shift += before
                                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                        }
                    }
                }.semantics { contentDescription = "Drag to move" },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Reorder, null, Modifier.size(18.dp), tint = colors.faint) }
            LinkIconButton(row, did, choose = {
                choosingFor = row.id
                pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) { change(rows.map { if (it.id == row.id) it.copy(icon = LinkRow.LinkIcon.Site) else it }) }
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                OutlinedTextField(
                    row.url, { typed -> change(rows.map { if (it.id == row.id) it.copy(url = typed) else it }) }, Modifier.fillMaxWidth(),
                    singleLine = true, placeholder = { Text("example.com") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    isError = row.isFilled && ProfileLinks.address(row.url) == null,
                )
                OutlinedTextField(
                    row.title, { typed -> change(rows.map { if (it.id == row.id) it.copy(title = typed, autoTitle = false) else it }) },
                    Modifier.fillMaxWidth().padding(top = 4.dp), singleLine = true, placeholder = { Text("Title") },
                    isError = ProfileLimits.left(row.title, ProfileLinks.TITLE_LIMIT) < 0,
                )
                failed?.takeIf { it.first == row.id }?.let {
                    Text(it.second, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = colors.live)
                }
            }
            Box {
                var menu by remember { mutableStateOf(false) }
                IconButton({ menu = true }) { Icon(Icons.More, "Link options", tint = colors.muted) }
                DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(18.dp), containerColor = colors.lifted) {
                    if (index > 0) DropdownMenuItem({ MenuText("Move up") }, { menu = false; moved(-1) }, leadingIcon = { Icon(Icons.Expand, null, Modifier.size(20.dp).rotate(180f), tint = Parfait.colors.muted) })
                    if (index < rows.lastIndex) DropdownMenuItem({ MenuText("Move down") }, { menu = false; moved(1) }, leadingIcon = { Icon(Icons.Expand, null, Modifier.size(20.dp), tint = Parfait.colors.muted) })
                    DropdownMenuItem(
                        { MenuText("Remove", color = colors.live) }, { menu = false; change(rows.filter { it.id != row.id }) },
                        leadingIcon = { Icon(Icons.Close, null, Modifier.size(20.dp), tint = colors.live) },
                    )
                }
            }
        }
    } }
    if (rows.size < ProfileLinks.MOST) {
        TextButton({ change(rows + LinkRow()) }, Modifier.padding(horizontal = 8.dp)) {
            Icon(Icons.Add, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Add a link")
        }
    }
}

/**
 * A link's icon as it will be: one of your own, chosen just now or before; else its site's. Tapped, one of your own is
 * chosen; with one already, a menu offers the site's again too.
 */
@Composable
private fun LinkIconButton(row: LinkRow, did: String, choose: () -> Unit, useSite: () -> Unit) {
    val colors = Parfait.colors
    val own = (row.icon as? LinkRow.LinkIcon.Own)?.image
    val chosenBefore = row.icon == LinkRow.LinkIcon.Unchanged && row.saved?.icon(did) != null
    val shown: Any? = own?.let { remember(it) { BitmapFactory.decodeByteArray(it.data, 0, it.data.size)?.asImageBitmap() } }
        ?: row.saved?.icon(did)?.takeIf { row.icon == LinkRow.LinkIcon.Unchanged }
        ?: ProfileLinks.address(row.url)?.let { SiteLinks.icon(it) }
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.padding(top = 8.dp)) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(colors.raised)
                .clickable(onClickLabel = "Change icon") { if (own != null || chosenBefore) menu = true else choose() },
            contentAlignment = Alignment.Center,
        ) {
            when (shown) {
                is ImageBitmap -> Image(shown, "Icon", Modifier.size(24.dp).clip(RoundedCornerShape(4.dp)), contentScale = ContentScale.Crop)
                is String -> AsyncImage(shown, "Icon", Modifier.size(24.dp).clip(RoundedCornerShape(4.dp)), contentScale = ContentScale.Crop)
                else -> Icon(Icons.Link, "Choose an icon", Modifier.size(20.dp), tint = colors.faint)
            }
        }
        DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(18.dp), containerColor = colors.lifted) {
            DropdownMenuItem({ MenuText("Choose an image…") }, { menu = false; choose() }, leadingIcon = { Icon(Icons.Picture, null, Modifier.size(20.dp), tint = Parfait.colors.muted) })
            DropdownMenuItem({ MenuText("Use the site's icon") }, { menu = false; useSite() }, leadingIcon = { Icon(Icons.Reset, null, Modifier.size(20.dp), tint = Parfait.colors.muted) })
        }
    }
}

/**
 * A picture made into a link's icon, as the iOS app makes one: its middle, square, drawn small enough to be light for
 * Bluesky (128 across, else 96 or 64) as a PNG; a JPEG at the largest if even the smallest isn't.
 */
private suspend fun prepareIcon(bitmap: Bitmap): PreparedImage = withContext(Dispatchers.Default) {
    val side = min(bitmap.width, bitmap.height)
    val square = Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
    fun drawn(size: Int, format: Bitmap.CompressFormat, quality: Int): ByteArray = ByteArrayOutputStream().use { out ->
        Bitmap.createScaledBitmap(square, size, size, true).compress(format, quality, out)
        out.toByteArray()
    }
    for (size in listOf(128, 96, 64)) {
        val png = drawn(size, Bitmap.CompressFormat.PNG, 100)
        if (png.size <= ProfileLinks.ICON_BYTES) return@withContext PreparedImage(png, "image/png", size, size)
    }
    PreparedImage(drawn(128, Bitmap.CompressFormat.JPEG, 85), "image/jpeg", 128, 128)
}

/** A picture picked from the phone, the right way up, at most 4,000 across: what the cropper works on. */
internal suspend fun decode(context: Context, uri: Uri): Bitmap = withContext(Dispatchers.IO) {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val longest = max(info.size.width, info.size.height)
        if (longest > 4000) {
            val scale = 4000f / longest
            decoder.setTargetSize((info.size.width * scale).roundToInt(), (info.size.height * scale).roundToInt())
        }
    }
}

/**
 * The part of a picture kept, made ready to send: cut out, made no wider than its kind is kept at, then a JPEG light
 * enough for Bluesky, at the best quality that fits (see [ImageFitting]).
 */
private suspend fun prepare(bitmap: Bitmap, crop: Draft.Crop, kind: ProfilePicture.Kind): Pair<PreparedImage, Bitmap> = withContext(Dispatchers.Default) {
    val rect = ProfilePicture.pixels(crop, bitmap.width, bitmap.height)
    val cut = Bitmap.createBitmap(bitmap, rect.x, rect.y, max(1, rect.width), max(1, rect.height))
    var side = min(kind.widest, cut.width)
    var made: Pair<PreparedImage, Bitmap>? = null
    while (made == null) {
        val scaled = if (side == cut.width) cut else Bitmap.createScaledBitmap(cut, side, max(1, (side / kind.shape).roundToInt()), true)
        val (_, data) = ImageFitting.best(ProfileLimits.PICTURE_BYTES) { quality ->
            ByteArrayOutputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                out.toByteArray()
            }
        }
        // Light enough, or as small as it goes: smaller still while it isn't.
        if (data.size <= ProfileLimits.PICTURE_BYTES || side <= 200) made = PreparedImage(data, "image/jpeg", scaled.width, scaled.height) to scaled
        else side = ImageFitting.nextSide(side, data.size, ProfileLimits.PICTURE_BYTES)
    }
    made
}

/**
 * A picture picked for a profile, cropped to the shape it's shown in, as the iOS app has it: moved and pinched under a
 * frame of that shape, round for a picture, three wide to one high for a banner. What's in the frame is kept; the picture
 * can't be made smaller than the frame, nor moved off it, so the frame is always full.
 */
@Composable
internal fun PictureCropper(bitmap: Bitmap, kind: ProfilePicture.Kind, cancel: () -> Unit, done: (PreparedImage, Bitmap) -> Unit) {
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    BackHandler { cancel() }
    androidx.compose.ui.window.Dialog(cancel, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
            val density = LocalDensity.current
            val screenW = constraints.maxWidth.toFloat()
            val screenH = constraints.maxHeight.toFloat()
            // The frame: as wide as the screen allows, 16 in from its sides, in the middle.
            val inset = with(density) { 16.dp.toPx() }
            val frameW = screenW - inset * 2
            val frameH = (frameW / kind.shape).toFloat()
            val frame = Rect(Offset(inset, (screenH - frameH) / 2), androidx.compose.ui.geometry.Size(frameW, frameH))
            val picW = bitmap.width.toFloat()
            val picH = bitmap.height.toFloat()
            // Never smaller than the frame: the least scale that fills it.
            val least = max(frameW / picW, frameH / picH)
            var scale by remember { mutableFloatStateOf(least) }
            // Where the picture's top left sits, on the screen.
            var offset by remember { mutableStateOf(Offset(frame.center.x - picW * least / 2, frame.center.y - picH * least / 2)) }
            fun kept(at: Offset, size: Float): Offset {
                val w = picW * size
                val h = picH * size
                return Offset(at.x.coerceIn(frame.right - w, frame.left), at.y.coerceIn(frame.bottom - h, frame.top))
            }
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val next = (scale * zoom).coerceIn(least, least * 8)
                        val change = next / scale
                        val moved = (offset - centroid) * change + centroid + pan
                        scale = next
                        offset = kept(moved, next)
                    }
                },
            ) {
                Image(
                    bitmap.asImageBitmap(), null,
                    Modifier.offset { IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) }
                        .size(with(density) { (picW * scale).toDp() }, with(density) { (picH * scale).toDp() }),
                    contentScale = ContentScale.FillBounds,
                )
                // Dark outside the frame: round for a picture, square-cornered for a banner.
                Canvas(Modifier.fillMaxSize()) {
                    val outside = Path().apply {
                        fillType = PathFillType.EvenOdd
                        addRect(Rect(Offset.Zero, size))
                        if (kind == ProfilePicture.Kind.AVATAR) addOval(frame) else addRoundRect(RoundRect(frame, CornerRadius(8f)))
                    }
                    drawPath(outside, Color.Black.copy(alpha = 0.6f))
                    if (kind == ProfilePicture.Kind.AVATAR) drawOval(Color.White.copy(alpha = 0.8f), frame.topLeft, frame.size, style = Stroke(2f))
                    else drawRoundRect(Color.White.copy(alpha = 0.8f), frame.topLeft, frame.size, CornerRadius(8f), style = Stroke(2f))
                }
            }
            Row(
                Modifier.fillMaxWidth().align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 8.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(cancel) { Text("Cancel", color = Color.White) }
                Spacer(Modifier.weight(1f))
                Text(if (kind == ProfilePicture.Kind.AVATAR) "Move and pinch your picture" else "Move and pinch your banner", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.weight(1f))
                TextButton({
                    if (working) return@TextButton
                    working = true
                    // What's in the frame, as fractions of the picture.
                    val crop = Draft.Crop(
                        ((frame.left - offset.x) / (picW * scale)).toDouble(), ((frame.top - offset.y) / (picH * scale)).toDouble(),
                        (frameW / (picW * scale)).toDouble(), (frameH / (picH * scale)).toDouble(),
                    )
                    scope.launch {
                        val (image, shown) = prepare(bitmap, crop, kind)
                        working = false
                        done(image, shown)
                    }
                }) {
                    if (working) CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                    else Text("Choose", color = Color.White)
                }
            }
            Box(Modifier.statusBarsPadding())
        }
    }
}
