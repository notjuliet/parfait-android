package social.parfait.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import social.parfait.android.AppModel
import social.parfait.android.Theme
import social.parfait.kit.Accent
import social.parfait.kit.Bluesky
import social.parfait.kit.ChatDeclaration
import social.parfait.kit.HomeView
import social.parfait.kit.Incoming
import social.parfait.kit.LabelPreference
import social.parfait.kit.ListInfo
import social.parfait.kit.MutedWord
import social.parfait.kit.PeopleKind
import social.parfait.kit.PostLanguages
import social.parfait.kit.ProfileBasic
import social.parfait.kit.Route
import social.parfait.kit.SettingsSection
import social.parfait.kit.XrpcClient
import social.parfait.kit.chatDeclaration
import social.parfait.kit.inboxUnread
import social.parfait.kit.labelerCreators
import social.parfait.kit.moderationLists
import social.parfait.kit.mutedWords
import social.parfait.kit.quietly
import social.parfait.kit.reporting
import social.parfait.kit.saveHomeView
import social.parfait.kit.setAdultContent
import social.parfait.kit.setChatDeclaration
import social.parfait.kit.setLabeler
import social.parfait.kit.setMutedWords
import social.parfait.kit.setVisibility

/** Opens one of the settings' parts over the page in front. */
fun PostActions.openSettings(section: SettingsSection) = model.push(Route.SettingsPart(section), section.title)

/**
 * The account's settings, as the web and the iOS app lay them out: whose they are, then each part a page of its own a
 * tap away, and the way out at the foot, apart from the rest and asked about first.
 */
@Composable
fun SettingsScreen(actions: PostActions, bottom: Int) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    val account = actions.account
    val context = LocalContext.current
    var leaving by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = LocalPageTop.current, bottom = (bottom + 24).dp)) {
        // Whose these are: most of what follows is kept with the account, not the phone.
        Row(
            // In line with the rows under it.
            Modifier.fillMaxWidth().clickable { account.profile?.let(actions::openProfile) ?: actions.openProfile(account.did) }
                .padding(start = SETTINGS_INSET.dp, end = SETTINGS_INSET.dp, top = 20.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(account.profile?.avatar, 56)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(account.name, style = type.titleLarge, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                account.profile?.handle?.let { Text("@$it", style = type.bodyMedium, color = colors.faint, maxLines = 1) }
            }
        }
        Line()
        // Bluesky's links opened here: Android asks the person, in its settings, as they aren't this app's to claim.
        val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        val opensLinks = remember(lifecycle) { context.opensBlueskyLinks() }
        // Something new in the moderation inbox, as the iOS app marks it: asked quietly each time Settings shows, as
        // it's only a dot.
        val session = actions.account.session
        val news by produceState(false, session) {
            value = session != null && canReadInbox(actions) && (quietly { XrpcClient.reporting(session).inboxUnread() }?.total ?: 0) > 0
        }
        SettingsGroup {
            // Each a page of its own, by name alone, as the iOS app lists them.
            for (section in SettingsSection.listed) SettingsRow(section.title) { actions.openSettings(section) }
            // Bluesky's word on your reports and what's yours: where the sign-in can read it.
            if (canReadInbox(actions)) SettingsRow(SettingsSection.REPORTS.title, dot = news) { actions.openSettings(SettingsSection.REPORTS) }
            if (!opensLinks) SettingsRow("Open Bluesky links here") { context.openLinkSettings() }
        }
        // Apart from the rest, as the iOS app has it: asked about first.
        Box(Modifier.padding(top = 36.dp)) { WideButton("Sign out", color = colors.live) { leaving = true } }
        // What parfait does with what's yours: small, under the rest.
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.Center) {
            Text(
                "Privacy policy", Modifier.clip(RoundedCornerShape(6.dp)).clickable { context.openInBrowser("https://parfait.social/privacy") }.padding(8.dp),
                style = type.bodyMedium, color = colors.faint,
            )
        }
    }
    if (leaving) {
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text("Sign out of ${account.name}?") },
            text = { Text("Its drafts stay on this phone. Any other accounts stay signed in.", color = colors.muted) },
            confirmButton = { TextButton({ leaving = false; actions.model.signOut(account) }) { Text("Sign out", color = colors.live) } },
            dismissButton = { TextButton({ leaving = false }) { Text("Cancel") } },
            containerColor = colors.paper,
        )
    }
}

/** One part of the settings, under its name. */
@Composable
fun SettingsPartScreen(section: SettingsSection, actions: PostActions, bottom: Int) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = LocalPageTop.current + 8.dp, bottom = (bottom + 24).dp)) {
        SettingsTitle(section.title)
        when (section) {
            SettingsSection.APPEARANCE -> Appearance(actions.model)
            SettingsSection.LANGUAGES -> Languages(actions.model)
            SettingsSection.FOLLOWING -> FollowingSettings(actions)
            SettingsSection.CHAT -> ChatSettings(actions)
            SettingsSection.MODERATION -> ModerationSettings(actions)
            SettingsSection.NOTIFICATIONS -> NotificationSettings(actions)
            SettingsSection.REPORTS -> ReportsAndAppeals(actions)
            SettingsSection.CONTENT_FILTERS -> ContentFilters(actions)
            SettingsSection.LABELERS -> Labelers(actions)
            SettingsSection.MUTED_WORDS -> MutedWords(actions)
            SettingsSection.MODERATION_LISTS -> ModerationLists(actions)
            SettingsSection.POST_SUBSCRIPTIONS -> PostSubscriptions(actions)
        }
    }
}

// Rows

@Composable
private fun Line() = Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(Parfait.colors.line))

/** How far in a settings page's words, rows, fields and buttons start, all of them: as the iOS app and the web have it. */
const val SETTINGS_INSET = 16

/** A page of settings' name, over it, as the iOS app has each: large, so it's plain which part this is. */
@Composable
fun SettingsTitle(text: String) {
    Text(
        text, Modifier.padding(start = SETTINGS_INSET.dp, end = SETTINGS_INSET.dp, top = 12.dp, bottom = 8.dp),
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold), color = Parfait.colors.ink,
    )
}

/** A group's name, quietly over it, as the iOS app has them: grey, not a colour that reads as something to tap. */
@Composable
fun Heading(text: String) {
    Text(
        text, Modifier.padding(start = SETTINGS_INSET.dp, end = SETTINGS_INSET.dp, top = 24.dp, bottom = 6.dp),
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = Parfait.colors.faint,
    )
}

/**
 * Rows of settings one after another, as the iOS app stacks them: each parted from the next by a hairline from its words'
 * start, the last left without one, with nothing under it to be parted from. Whatever's left out (a row only some
 * accounts have) takes no line with it.
 */
@Composable
fun SettingsGroup(content: @Composable () -> Unit) {
    val line = Parfait.colors.line
    val cuts = remember { Cuts() }
    Layout(
        content,
        Modifier.fillMaxWidth().drawWithContent {
            drawContent()
            val start = SETTINGS_INSET.dp.toPx()
            for (y in cuts.at) drawLine(line, Offset(start, y - 0.5f), Offset(size.width, y - 0.5f), 1f)
        },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minHeight = 0)) }
        val at = mutableListOf<Float>()
        var height = 0
        placeables.forEachIndexed { index, placeable ->
            height += placeable.height
            if (index < placeables.lastIndex && placeable.height > 0) at += height.toFloat()
        }
        cuts.at = at
        layout(constraints.maxWidth, height) {
            var top = 0
            for (placeable in placeables) {
                placeable.placeRelative(0, top)
                top += placeable.height
            }
        }
    }
}

/** Where a group's hairlines go, as last laid out: read as it's drawn, just after. */
private class Cuts {
    var at: List<Float> = emptyList()
}

/** What a part of the settings means, or what follows from it, small and faint under it. */
@Composable
fun Note(text: String) {
    Text(
        text, Modifier.padding(start = SETTINGS_INSET.dp, end = SETTINGS_INSET.dp, top = 12.dp, bottom = 4.dp),
        style = MaterialTheme.typography.bodyMedium, color = Parfait.colors.faint,
    )
}

/**
 * One of a few, side by side in a row of their own under what's chosen, as the iOS app's segmented choices: Material's
 * segmented buttons, the one chosen lit, no tick, so the words have the room.
 */
@Composable
fun <T> SegmentedChoice(title: String, about: String?, choices: List<Pair<T, String>>, picked: T?, enabled: Boolean = true, pick: (T) -> Unit) {
    val colors = Parfait.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = SETTINGS_INSET.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = if (enabled) colors.ink else colors.faint)
        SegmentedRow(choices, picked, enabled, pick)
        about?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.faint) }
    }
}

/** The choices themselves, across: one look wherever one of a few is picked this way, a label's as a setting's. */
@Composable
fun <T> SegmentedRow(choices: List<Pair<T, String>>, picked: T?, enabled: Boolean = true, pick: (T) -> Unit) {
    val colors = Parfait.colors
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        choices.forEachIndexed { index, (value, word) ->
            SegmentedButton(
                selected = value == picked, onClick = { if (value != picked) pick(value) },
                shape = SegmentedButtonDefaults.itemShape(index, choices.size), enabled = enabled, icon = {},
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = colors.ink.copy(alpha = 0.1f), activeContentColor = colors.ink, activeBorderColor = colors.line,
                    inactiveContainerColor = Color.Transparent, inactiveContentColor = colors.muted, inactiveBorderColor = colors.line,
                    disabledActiveContainerColor = colors.ink.copy(alpha = 0.05f), disabledActiveContentColor = colors.faint,
                    disabledActiveBorderColor = colors.line, disabledInactiveContentColor = colors.faint, disabledInactiveBorderColor = colors.line,
                ),
            ) { Text(word, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

/** One of a list, ticked or not, as the iOS app has its languages: its name, and a gold tick at the end of those that are. */
@Composable
fun TickRow(title: String, on: Boolean, enabled: Boolean = true, toggle: () -> Unit) {
    val colors = Parfait.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(on, enabled, Role.Checkbox) { toggle() }.padding(horizontal = SETTINGS_INSET.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = if (enabled || on) colors.ink else colors.faint)
        if (on) Icon(Icons.Done, null, Modifier.size(20.dp), tint = colors.gold)
    }
}

/** A field to find or write something in, as the iOS app has them in settings: plain, its line under it lit while typing. */
@Composable
fun SettingsField(value: String, change: (String) -> Unit, placeholder: String, done: () -> Unit = {}) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    var typing by remember { mutableStateOf(false) }
    // What's typed, told as it changes; and set again from outside, cleared once something's been picked.
    val state = rememberTextFieldState(value)
    val changing by rememberUpdatedState(change)
    LaunchedEffect(state) { snapshotFlow { state.text.toString() }.collect { changing(it) } }
    LaunchedEffect(value) { if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value) }
    BasicTextField(
        state,
        Modifier.fillMaxWidth().padding(horizontal = SETTINGS_INSET.dp).height(48.dp).onFocusChanged { typing = it.isFocused }
            .drawBehind {
                val thick = (if (typing) 2.dp else 1.dp).toPx()
                drawLine(if (typing) colors.gold else colors.line, Offset(0f, size.height - thick / 2), Offset(size.width, size.height - thick / 2), thick)
            },
        lineLimits = TextFieldLineLimits.SingleLine, textStyle = type.bodyLarge.copy(color = colors.ink), cursorBrush = SolidColor(colors.gold),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), onKeyboardAction = { done() },
        decorator = { field ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                if (state.text.isEmpty()) Text(placeholder, style = type.bodyLarge, color = colors.faint)
                field()
            }
        },
    )
}

/** Doing what a page is for, across it, as the iOS app's: a soft block, not a word that could be missed. */
@Composable
fun WideButton(label: String, enabled: Boolean = true, color: Color = Parfait.colors.ink, action: () -> Unit) {
    val colors = Parfait.colors
    Box(
        Modifier.padding(horizontal = SETTINGS_INSET.dp).fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp))
            .background(colors.raised).clickable(enabled = enabled, role = Role.Button, onClick = action)
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f },
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.titleMedium, color = color) }
}

/** A part of the settings, or a page within one, a tap away: by name, a chevron saying it opens. */
@Composable
fun SettingsRow(title: String, about: String? = null, dot: Boolean = false, open: () -> Unit) {
    val colors = Parfait.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = open).padding(horizontal = SETTINGS_INSET.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
            about?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.faint) }
        }
        if (dot) Box(Modifier.padding(end = 10.dp).size(8.dp).background(colors.gold, CircleShape).semantics { contentDescription = "New" })
        Icon(Icons.Forward, null, Modifier.size(16.dp), tint = colors.faint)
    }
}

/**
 * One of a few, picked from a menu at the row's end, its pick said there in words, as the iOS app has its notification
 * kinds: a row of its own rather than a row of buttons under it.
 */
@Composable
fun <T> MenuRow(title: String, choices: List<Pair<T, String>>, picked: T, enabled: Boolean = true, pick: (T) -> Unit) {
    val colors = Parfait.colors
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(enabled = enabled, onClickLabel = "Change") { open = true }
            .padding(horizontal = SETTINGS_INSET.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = if (enabled) colors.ink else colors.faint)
        // The menu opens from what it changes, at the row's end.
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // In the iOS app's grey, a step darker than a note's.
                Text(choices.firstOrNull { it.first == picked }?.second ?: "", style = MaterialTheme.typography.bodyLarge, color = colors.muted)
                Icon(Icons.Expand, null, Modifier.padding(start = 4.dp).size(16.dp), tint = colors.muted)
            }
            DropdownMenu(open, { open = false }, shape = RoundedCornerShape(18.dp), containerColor = colors.lifted) {
                for ((value, word) in choices) {
                    DropdownMenuItem(
                        { MenuText(word) }, { open = false; if (value != picked) pick(value) },
                        trailingIcon = { if (value == picked) Icon(Icons.Done, null, Modifier.size(18.dp), tint = colors.gold) },
                    )
                }
            }
        }
    }
}

/** Something switched on or off, with what it means under it where that needs saying. */
@Composable
fun Toggle(title: String, about: String?, on: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) {
    val colors = Parfait.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(on, enabled, Role.Switch) { change(it) }
            .padding(horizontal = SETTINGS_INSET.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (enabled) colors.ink else colors.faint)
            about?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.faint) }
        }
        Spacer(Modifier.width(12.dp))
        // The row's to tap, as one: the switch shows it.
        Switch(
            on, null, enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = colors.gold, checkedThumbColor = Color.White),
        )
    }
}

/** Changed at once here, saved behind, and put back with a word if Bluesky won't take it. */
private fun saving(actions: PostActions, undo: () -> Unit, save: suspend () -> Unit) {
    actions.model.act {
        try {
            save()
            actions.model.refresh(actions.account)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            undo()
            actions.say("Couldn't save that")
        }
    }
}

// Appearance

/** How the app looks and moves: this phone's, not the account's. */
@Composable
private fun Appearance(model: AppModel) {
    // As the iOS app has it: one group, each a row of its own.
    SettingsGroup {
        SegmentedChoice("Theme", null, listOf(Theme.SYSTEM to "System", Theme.LIGHT to "Light", Theme.DARK to "Dark"), model.theme) { model.chooseTheme(it) }
        // Android's own: the hue of the phone's colours, the rest parfait's paper and ink.
        Toggle("Android's colour", null, model.systemAccent) { model.chooseSystemAccent(it) }
        if (!model.systemAccent) AccentHue(model)
        // Said only while the phone's own setting holds them still, as the iOS app does, when this being on would
        // otherwise seem not to work.
        val context = LocalContext.current
        val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        val phoneAutoplays = remember(lifecycle) { autoplays(context) }
        Toggle("Autoplay videos and GIFs", if (phoneAutoplays) null else "Off while Android's Remove animations is on.", model.autoplay) { model.chooseAutoplay(it) }
        Toggle("Left-handed", null, model.leftHanded) { model.chooseLeftHanded(it) }
    }
}

/**
 * The accent's hue, slid along a band of every hue as the accent would be in it, its number (as people say it, 307°)
 * shown while sliding, and a reset to the gold. As the iOS app's.
 */
@Composable
private fun AccentHue(model: AppModel) {
    val colors = Parfait.colors
    val haptics = LocalHapticFeedback.current
    // The band, every ten degrees round: the mark in each hue, light or dark as the page is.
    val band = remember(colors.dark) {
        (0..360 step 10).map { hue ->
            val both = Accent.made(hue.toDouble(), 0xE79D00, 0xDFB956)
            Color(0xFF000000.toInt() or if (colors.dark) both.dark else both.light)
        }
    }
    var sliding by remember { mutableStateOf(false) }
    val hue = model.accentHue
    val degrees = hue.roundToInt()
    val atGold = hue == Accent.GOLD
    // Felt as it lands on the gold, as a slider's stop is.
    LaunchedEffect(atGold) { if (atGold && sliding) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }

    /** The hue under a finger: near enough to the gold to land on it. */
    fun at(x: Float, width: Float, thumb: Float) {
        val place = ((x - thumb / 2) / (width - thumb).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val chosen = (place * 360).roundToInt().toDouble()
        model.chooseAccent(if (kotlin.math.abs(chosen - Accent.GOLD) <= 4) Accent.GOLD else minOf(chosen, 359.0), settled = false)
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = SETTINGS_INSET.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // As tall as Reset, so nothing moves as it comes and goes.
        Row(Modifier.height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Accent", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = colors.ink)
            // While sliding, the number in Reset's place, so nothing moves.
            if (sliding) Text("$degrees°", style = MaterialTheme.typography.bodyMedium, color = colors.faint)
            else if (!atGold) TextButton({ model.chooseAccent(Accent.GOLD) }) { Text("Reset", color = colors.muted) }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().height(28.dp)) {
            val density = LocalDensity.current
            val width = constraints.maxWidth.toFloat()
            val thumb = with(density) { 28.dp.toPx() }
            Canvas(
                Modifier.fillMaxSize()
                    .semantics {
                        contentDescription = "Accent hue"
                        stateDescription = if (atGold) "$degrees degrees, gold" else "$degrees degrees"
                        progressBarRangeInfo = ProgressBarRangeInfo(hue.toFloat(), 0f..359f, steps = 0)
                        setProgress { value ->
                            model.chooseAccent(value.roundToInt().coerceIn(0, 359).toDouble())
                            true
                        }
                    }
                    .pointerInput(width) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            sliding = true
                            at(down.position.x, width, thumb)
                            drag(down.id) { finger ->
                                finger.consume()
                                at(finger.position.x, width, thumb)
                            }
                            sliding = false
                            model.settleAccent()
                        }
                    },
            ) {
                // Each hue under the thumb's middle where it stands for it.
                drawRoundRect(
                    Brush.horizontalGradient(band, startX = thumb / 2, endX = size.width - thumb / 2),
                    cornerRadius = CornerRadius(size.height / 2),
                )
                val center = Offset(thumb / 2 + (size.width - thumb) * (hue / 360).toFloat(), size.height / 2)
                drawCircle(Color.Black.copy(alpha = 0.2f), radius = thumb / 2, center = center + Offset(0f, 1.dp.toPx()))
                drawCircle(Color.White, radius = thumb / 2, center = center)
                drawCircle(colors.gold, radius = thumb / 2 - 3.dp.toPx(), center = center)
            }
        }
        // What it colours, under it, as the iOS app shows it.
        AccentPreview()
    }
}

/** What the accent colours: a like, links and mentions, your messages. */
@Composable
private fun AccentPreview() {
    val colors = Parfait.colors
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.LikeFilled, null, Modifier.size(20.dp), tint = colors.gold)
        Text("Links and @mentions", Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium, color = colors.goldInk, maxLines = 1)
        Text(
            "Your messages",
            Modifier.clip(CircleShape).background(colors.bubble).padding(horizontal = 10.dp, vertical = 5.dp),
            style = MaterialTheme.typography.bodyMedium, color = colors.ink,
        )
    }
}

// Languages

/** Languages found by name or code: the first few; with nothing typed, those given. */
private fun found(query: String, otherwise: List<String>): List<String> =
    if (query.isBlank()) otherwise.distinct()
    else PostLanguages.all.filter { (code, name) -> name.contains(query, true) || PostLanguages.name(code).contains(query, true) || code.equals(query, true) }
        .map { it.first }.take(12)

/**
 * Your languages, as the iOS app has them: those you read, which posts aren't offered to translate from, found in by name
 * and ticked at the end, and the one posts in others are translated into, said under them with a menu to change it. What
 * new posts are written in is set from the composer's language menu.
 */
@Composable
private fun Languages(model: AppModel) {
    val colors = Parfait.colors
    val translations = model.translations
    var reading by remember { mutableStateOf(translations.readLangs) }
    var readQuery by remember { mutableStateOf("") }
    Heading("Your languages")
    val readFound = found(readQuery, reading + Translations.phoneLangs + "en")
    SettingsField(readQuery, { readQuery = it }, "Find a language") { readFound.firstOrNull()?.let { if (it !in reading) { reading = reading + it; translations.chooseReads(reading) }; readQuery = "" } }
    for (code in readFound) {
        val on = code in reading
        // The last one stays: there's always a language to translate into.
        TickRow(PostLanguages.name(code), on, enabled = !(on && reading.size == 1)) {
            reading = if (on) reading - code else reading + code
            translations.chooseReads(reading)
            readQuery = ""
        }
    }
    if (readFound.isEmpty()) Note("No language by that name.")
    // Which they're translated into, among yours: in a line under them, changed from its menu, as the iOS app has it.
    val target = Translations.base(translations.target)
    var choosing by remember { mutableStateOf(false) }
    Row(Modifier.padding(start = SETTINGS_INSET.dp, end = SETTINGS_INSET.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Posts in other languages are translated into ", style = MaterialTheme.typography.bodyMedium, color = colors.faint)
        Box {
            Text(
                PostLanguages.name(target), Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClickLabel = "Change") { choosing = true },
                style = MaterialTheme.typography.bodyMedium, color = colors.goldInk,
            )
            DropdownMenu(choosing, { choosing = false }, shape = RoundedCornerShape(18.dp), containerColor = colors.lifted) {
                for (code in reading) {
                    DropdownMenuItem(
                        { MenuText(PostLanguages.name(code)) },
                        {
                            choosing = false
                            // The phone's own needs no choosing: none chosen is it.
                            translations.chooseInto(if (Translations.base(code) == Translations.base(Locale.getDefault().language)) null else code)
                        },
                        trailingIcon = { if (Translations.base(code) == target) Icon(Icons.Done, null, Modifier.size(18.dp), tint = colors.gold) },
                    )
                }
            }
        }
    }
}

// Following

/**
 * What the account's Following shows, as Bluesky keeps it: switches say what's shown, where Bluesky keeps what's
 * hidden. Saved to the account, so they apply in every app it's used with.
 */
@Composable
private fun FollowingSettings(actions: PostActions) {
    val account = actions.account
    val view = account.homeView
    fun change(next: HomeView) {
        val was = account.preferences
        account.preferences = was?.copy(homeView = next)
        // Its Following read again by what's now shown.
        for (key in actions.model.pageStates.keys.filter { it.startsWith(account.did) }) {
            (actions.model.pageStates[key] as? FeedState)?.let { feed -> actions.model.act { feed.refresh(account) } }
        }
        saving(actions, { account.preferences = was }) { (account.pds ?: account.client).saveHomeView(next) }
    }
    // What it shows, each named for what's kept, as on the web.
    SettingsGroup {
        Toggle("Replies", null, !view.hideReplies) { change(view.copy(hideReplies = !it)) }
        Toggle("Reposts", null, !view.hideReposts) { change(view.copy(hideReposts = !it)) }
        Toggle("Quote posts", null, !view.hideQuotePosts) { change(view.copy(hideQuotePosts = !it)) }
    }
}

// Chats

/** Who may start a conversation with the account, as its chat declaration says. */
@Composable
private fun ChatSettings(actions: PostActions) {
    val account = actions.account
    val did = account.viewer ?: return
    var declaration by remember { mutableStateOf<ChatDeclaration?>(null) }
    LaunchedEffect(did) { declaration = runCatching { (account.pds ?: account.client).chatDeclaration(did) }.getOrNull() }
    val now = declaration ?: return Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        Waiting(size = 32.dp)
    }
    // Written back whole, so changing one keeps the other.
    fun change(next: ChatDeclaration) {
        val was = now
        declaration = next
        saving(actions, { declaration = was }) { (account.pds ?: account.client).setChatDeclaration(next, did) }
    }
    // Each a choice of three, side by side, as the iOS app has them.
    val choices = listOf(Incoming.ALL to "Everyone", Incoming.FOLLOWING to "Following", Incoming.NONE to "No one")
    SettingsGroup {
        SegmentedChoice("Who can message you", "Chats you already have stay open.", choices, now.messages) { change(now.copy(messages = it)) }
        SegmentedChoice("Who can add you to group chats", null, choices, now.groups) { change(now.copy(groups = it)) }
    }
}

// Moderation

/** What you see, then whom: as the web and the iOS app lay moderation out. */
@Composable
private fun ModerationSettings(actions: PostActions) {
    val account = actions.account
    // What you see, then whom: each a settings page of its own, opened over this one.
    Heading("Content")
    SettingsGroup {
        SettingsRow("Content filters") { actions.openSettings(SettingsSection.CONTENT_FILTERS) }
        SettingsRow("Labelers") { actions.openSettings(SettingsSection.LABELERS) }
        SettingsRow("Muted words and tags") { actions.openSettings(SettingsSection.MUTED_WORDS) }
    }
    Heading("Accounts")
    SettingsGroup {
        SettingsRow("Muted accounts") { actions.model.push(Route.People(account.did, PeopleKind.MUTED), PeopleKind.MUTED.title) }
        SettingsRow("Blocked accounts") { actions.model.push(Route.People(account.did, PeopleKind.BLOCKED), PeopleKind.BLOCKED.title) }
        SettingsRow("Moderation lists") { actions.openSettings(SettingsSection.MODERATION_LISTS) }
    }
}

/** Waiting for something to be read, in a page's settings. */
@Composable
private fun Loading() {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        Waiting(size = 32.dp)
    }
}

/** Bluesky's own kinds of label that can be shown, warned of or hidden, as the web lists them: those for adults first. */
private val filtered = listOf(
    Triple("porn", "Adult content", true), Triple("sexual", "Sexually suggestive", true), Triple("graphic-media", "Graphic media", false),
    Triple("nudity", "Non-sexual nudity", true),
)

/**
 * Whether adult content is shown at all, and how posts with each of Bluesky's own labels show: as they are, with a
 * warning over them, or not at all. Those for adults stay hidden while adult content is off.
 */
@Composable
private fun ContentFilters(actions: PostActions) {
    val account = actions.account
    val colors = Parfait.colors
    val moderation = account.preferences?.moderation
    var adult by remember { mutableStateOf(moderation?.adultContentEnabled ?: false) }
    val chosen = remember { mutableStateOf(moderation?.globalLabelPreferences ?: emptyMap()) }
    SettingsGroup {
        Toggle("Allow adult content", null, adult) { on ->
            val was = adult
            adult = on
            saving(actions, { adult = was }) { (account.pds ?: account.client).setAdultContent(on) }
        }
    }
    // Each a choice of three side by side, as the iOS app has them.
    Heading("How each is shown")
    SettingsGroup {
        for ((label, name, adults) in filtered) {
            // Those for adults hidden while adult content is off, and not to be changed.
            val off = adults && !adult
            val now = if (off) LabelPreference.HIDE else chosen.value[label] ?: LabelPreference.WARN
            SegmentedChoice(
                name, null, listOf(LabelPreference.IGNORE to "Show", LabelPreference.WARN to "Warn", LabelPreference.HIDE to "Hide"), now, enabled = !off,
            ) { preference ->
                val was = chosen.value
                chosen.value = was + (label to preference)
                saving(actions, { chosen.value = was }) { (account.pds ?: account.client).setVisibility(preference, label) }
            }
        }
    }
}

/** For how long a word's muted, as the web offers. */
private val durations = listOf<Pair<String, Duration?>>("Forever" to null, "24 hours" to Duration.ofDays(1), "7 days" to Duration.ofDays(7), "30 days" to Duration.ofDays(30))

/**
 * Words and tags muted, as on the web: posts with them leave your feeds, folded where they can't leave. Each can be
 * looked for in tags only, kept to people you don't follow, and muted for a while rather than for good.
 */
@Composable
private fun MutedWords(actions: PostActions) {
    val account = actions.account
    val colors = Parfait.colors
    val client = account.pds ?: account.client
    var words by remember { mutableStateOf<List<MutedWord>?>(null) }
    var typed by remember { mutableStateOf("") }
    var tagsOnly by remember { mutableStateOf(false) }
    var notFollowing by remember { mutableStateOf(false) }
    var lasting by remember { mutableStateOf(durations.first()) }
    val locale = LocalConfiguration.current.locales[0]
    LaunchedEffect(Unit) { words = runCatching { client.mutedWords() }.getOrDefault(emptyList()) }
    fun save(next: List<MutedWord>) {
        val was = words
        words = next
        saving(actions, { words = was }) { client.setMutedWords(next) }
    }
    fun mute() {
        val value = typed.trim().removePrefix("#").takeIf { it.isNotEmpty() } ?: return
        val now = words ?: emptyList()
        if (now.none { it.value.equals(value, true) }) {
            save(now + MutedWord(value = value, inText = !tagsOnly, excludesFollowing = notFollowing, expiresAt = lasting.second?.let { Instant.now() + it }))
        }
        typed = ""
    }
    // What to mute, as the iOS app asks it: the word, where it's looked for, for how long, and whether from people you
    // follow too; then muting it.
    SettingsField(typed, { typed = it }, "Word, phrase or #tag") { mute() }
    SettingsGroup {
        SegmentedChoice("Look in", null, listOf(false to "Text and tags", true to "Tags only"), tagsOnly) { tagsOnly = it }
        SegmentedChoice("For", null, durations.map { it to it.first }, lasting) { lasting = it }
        Toggle("From people you follow too", null, !notFollowing) { notFollowing = !it }
    }
    Box(Modifier.padding(top = 4.dp)) { WideButton("Mute", enabled = typed.isNotBlank() && words != null) { mute() } }
    Heading("Muted")
    val shown = words
    if (shown == null) Loading() else if (shown.isEmpty()) Note("Nothing muted yet.")
    SettingsGroup {
    for (word in shown.orEmpty()) key(word.id) {
        Row(Modifier.fillMaxWidth().padding(start = SETTINGS_INSET.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(word.value, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                val about = listOfNotNull(
                    if (word.inText) "Text and tags" else "Tags only",
                    "Not from people you follow".takeIf { word.excludesFollowing },
                    word.expiresAt?.let { ends ->
                        val left = java.time.Duration.between(Instant.now(), ends)
                        when {
                            left.isNegative || left.isZero -> "Ended"
                            left < java.time.Duration.ofDays(1) -> kotlin.math.ceil(left.toMinutes() / 60.0).toInt().let { if (it == 1) "1 hour left" else "$it hours left" }
                            else -> kotlin.math.ceil(left.toHours() / 24.0).toInt().let { if (it == 1) "1 day left" else "$it days left" }
                        }
                    },
                )
                Text(about.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = colors.faint)
            }
            TextButton({ save(shown.orEmpty().filter { it.id != word.id }) }) { Text("Unmute", color = colors.muted) }
        }
    }
    }
}

/**
 * The moderation services the account subscribes to, each a way to their profile, and to stop subscribing. Bluesky's
 * own can't be left: every account has it.
 */
@Composable
private fun Labelers(actions: PostActions) {
    val account = actions.account
    val colors = Parfait.colors
    val subscribed = account.preferences?.labelers ?: emptyList()
    val dids = remember { (listOf(Bluesky.LABELER) + subscribed).distinct() }
    var gone by remember { mutableStateOf(emptySet<String>()) }
    val people by produceState<List<ProfileBasic>?>(null, dids) { value = runCatching { account.client.labelerCreators(dids) }.getOrDefault(emptyList()) }
    val shown = people
    if (shown == null) Loading()
    SettingsGroup {
    for (who in shown.orEmpty().filter { it.did !in gone }) key(who.did) {
        Row(
            Modifier.fillMaxWidth().clickable { actions.openProfile(who) }.padding(start = SETTINGS_INSET.dp, end = SETTINGS_INSET.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // With no picture of its own (Bluesky's has none), its initials, as the iOS app shows it.
            Avatar(who.avatar, PostSize.AVATAR, name = who.name)
            Spacer(Modifier.width(PostSize.GAP.dp))
            Column(Modifier.weight(1f)) {
                Text(who.name, style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("@${who.handle}", style = MaterialTheme.typography.bodyMedium, color = colors.faint, maxLines = 1)
            }
            if (who.did != Bluesky.LABELER) {
                TextButton({
                    gone = gone + who.did
                    saving(actions, { gone = gone - who.did }) { (account.pds ?: account.client).setLabeler(who.did, false) }
                }) { Text("Unsubscribe", color = colors.live) }
            } else {
                Text("Always on", style = MaterialTheme.typography.bodyMedium, color = colors.faint)
            }
        }
    }
    }
    // Only while there's none but Bluesky's, as the iOS app says it.
    if (shown != null && dids.size == 1) Note("Subscribe to other labelers from their profiles.")
}

/** The moderation lists the account mutes or blocks everyone on, each a way to its page, where it can be changed. */
@Composable
private fun ModerationLists(actions: PostActions) {
    val account = actions.account
    val colors = Parfait.colors
    val lists by produceState<Pair<List<ListInfo>, List<ListInfo>>?>(null, account.did) {
        value = runCatching { account.client.moderationLists(blocking = false).first to account.client.moderationLists(blocking = true).first }
            .getOrDefault(emptyList<ListInfo>() to emptyList())
    }
    val shown = lists
    for ((title, group) in listOf("Muting everyone on" to shown?.first, "Blocking everyone on" to shown?.second)) {
        Heading(title)
        when {
            shown == null -> Loading()
            group.isNullOrEmpty() -> Note("No lists.")
        }
        SettingsGroup { for (list in group.orEmpty()) key(title + list.uri) { ModerationListRow(list, actions) } }
    }
}

@Composable
private fun ModerationListRow(list: ListInfo, actions: PostActions) {
    val colors = Parfait.colors
    Row(
        Modifier.fillMaxWidth().clickable { actions.model.push(Route.FeedList(list.uri), list.name, list.avatar) }.padding(horizontal = SETTINGS_INSET.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(colors.raised), contentAlignment = Alignment.Center) {
            if (list.avatar != null) coil3.compose.AsyncImage(list.avatar, null, Modifier.fillMaxSize())
            else Icon(Icons.List, null, Modifier.size(20.dp), tint = colors.muted)
        }
        Spacer(Modifier.width(PostSize.GAP.dp))
        Column(Modifier.weight(1f)) {
            Text(list.name, style = MaterialTheme.typography.titleMedium, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("@${list.creator.handle}", style = MaterialTheme.typography.bodyMedium, color = colors.faint, maxLines = 1)
        }
    }
}


