package social.parfait.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import social.parfait.android.AccountContext
import social.parfait.kit.Bluesky
import social.parfait.kit.LabelDefinition
import social.parfait.kit.LabelPreference
import social.parfait.kit.LabelerDetails
import social.parfait.kit.Labelers
import social.parfait.kit.labeler
import social.parfait.kit.setLabeler
import social.parfait.kit.setVisibility

/*
 * Labelers: accounts that label posts and people for those who subscribe to them, as the web and the iOS app have them.
 * On a labeler's profile, a way to subscribe, and its labels, each shown as chosen; in Settings, those subscribed to.
 */

/** Whether the account subscribes to a labeler: Bluesky's own, always. */
fun AccountContext.subscribes(to: String): Boolean = to == Bluesky.LABELER || preferences?.labelers?.contains(to) == true

/**
 * Subscribing to a labeler, in the shape of a page's buttons: shown at once, saved behind, and put back with a word if
 * Bluesky won't take it. Bluesky's own is always on, as in Bluesky's app: nothing to press.
 */
@Composable
fun SubscribeButton(labeler: String, actions: PostActions) {
    val account = actions.account
    if (account.isGuest || labeler == Bluesky.LABELER) return
    var here by remember(labeler) { mutableStateOf<Boolean?>(null) }
    var busy by remember(labeler) { mutableStateOf(false) }
    val subscribed = here ?: account.subscribes(labeler)
    val felt = LocalHapticFeedback.current
    // Beside Follow, in a row with the profile's other buttons: a little tighter than a page's own.
    PageButton(if (subscribed) "Subscribed" else "Subscribe", done = subscribed, enabled = !busy, padding = 14.dp) {
        // As many as Bluesky's app allows besides its own.
        val others = account.preferences?.labelers?.count { it != Bluesky.LABELER } ?: 0
        if (!subscribed && others >= Labelers.MOST) {
            actions.say("You can't subscribe to more than ${Labelers.MOST} labelers")
            return@PageButton
        }
        busy = true
        here = !subscribed
        actions.model.act {
            try {
                account.repo.setLabeler(labeler, !subscribed)
                // Subscribed: felt, as the iOS app has it.
                if (!subscribed) felt.performHapticFeedback(HapticFeedbackType.Confirm)
                actions.model.settingsChanged(account)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                here = subscribed
                actions.say(if (subscribed) "Couldn't unsubscribe" else "Couldn't subscribe")
            } finally {
                busy = false
            }
        }
    }
}

/** A label's name and what it's for, in the phone's language where its service gives one, else English, else the first. */
private fun LabelDefinition.Described.words(): LabelDefinition.Locale? {
    val phone = Translations.phoneLang
    return locales.firstOrNull { it.lang.substringBefore('-') == phone } ?: locales.firstOrNull { it.lang.startsWith("en") } ?: locales.firstOrNull()
}

/**
 * A labeler's labels, under its profile: each with what it's for and, subscribed, how it's shown. Those only for adults
 * read Hide, greyed, while adult content is off, as in Content filters.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabelerLabels(labeler: String, actions: PostActions, header: @Composable () -> Unit, bottom: Int) {
    val account = actions.account
    val colors = Parfait.colors
    var details by remember(labeler) { mutableStateOf<LabelerDetails?>(null) }
    var failed by remember(labeler) { mutableStateOf(false) }
    val chosen = remember(labeler) { mutableStateMapOf<String, LabelPreference>() }
    var tries by remember(labeler) { mutableIntStateOf(0) }
    LaunchedEffect(labeler, account.did, tries) {
        failed = false
        try {
            details = account.client.labeler(labeler)
            failed = details == null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }
    val subscribed = !account.isGuest && account.subscribes(labeler)
    val preferences = account.moderation.preferences

    fun visibility(label: LabelDefinition.Described): LabelPreference =
        chosen[label.identifier] ?: preferences.preferencesByLabeler[labeler]?.get(label.identifier)
            ?: LabelPreference.of(label.defaultSetting) ?: LabelPreference.WARN

    fun choose(label: LabelDefinition.Described, preference: LabelPreference) {
        val was = chosen[label.identifier]
        chosen[label.identifier] = preference
        actions.model.act {
            try {
                account.repo.setVisibility(preference, label.identifier, labeler)
                actions.model.settingsChanged(account)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (was == null) chosen.remove(label.identifier) else chosen[label.identifier] = was
                actions.say("Couldn't save that setting")
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = pagePadding(bottom)) {
        item("header") { header() }
        val shown = details
        when {
            shown == null && failed -> item("failed") {
                TryAgain("Couldn't load labels.", Modifier.fillMaxWidth().padding(24.dp)) { tries++ }
            }
            shown == null -> item("loading") {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Waiting()
                }
            }
            else -> {
                if (!account.isGuest && !subscribed) item("subscribe") {
                    Text(
                        "Subscribe to use its labels.", Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp),
                        style = MaterialTheme.typography.bodyMedium, color = colors.faint,
                    )
                }
                if (shown.labels.isEmpty()) item("none") {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text("No labels.", style = MaterialTheme.typography.bodyMedium, color = colors.faint)
                    }
                }
                items(shown.labels, key = { it.identifier }) { label ->
                    val words = label.words()
                    val adultOff = label.adultOnly == true && !preferences.adultContentEnabled
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(words?.name ?: label.identifier, style = MaterialTheme.typography.titleSmall, color = colors.ink)
                            words?.description?.takeIf { it.isNotBlank() }?.let {
                                Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                            }
                        }
                        if (subscribed) {
                            // Off, as it's meant to be shown, or what has it left out, in Bluesky's words.
                            val shownAs = LabelDefinition.of(label).shownAs
                            val now = when {
                                adultOff -> LabelPreference.HIDE
                                shownAs == null && visibility(label) == LabelPreference.WARN -> LabelPreference.IGNORE
                                else -> visibility(label)
                            }
                            SegmentedRow(
                                listOfNotNull(LabelPreference.IGNORE to "Off", shownAs?.let { LabelPreference.WARN to it }, LabelPreference.HIDE to "Hide"),
                                now, enabled = !adultOff,
                            ) { choose(label, it) }
                        }
                    }
                    // Parted as a settings group's rows are: from the words' start.
                    Hairline(Modifier.padding(start = SETTINGS_INSET.dp))
                }
            }
        }
    }
}
