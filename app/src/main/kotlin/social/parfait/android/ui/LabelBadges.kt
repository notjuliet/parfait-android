package social.parfait.android.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import social.parfait.kit.LabelBadge

/** Labels by who put them there, in the order first seen; the author's own together. */
private fun byLabeler(badges: List<LabelBadge>): List<List<LabelBadge>> = badges.groupBy { it.labeler ?: "" }.values.toList()

/**
 * The labels a post carries that are pointed out rather than covering it, as the web and the iOS app show them: small, by
 * who put them there, each labeler's picture and its labels' names, louder in ink with a warning among them. Tapped, what
 * they are.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Badges(badges: List<LabelBadge>, actions: PostActions, top: Int = 4) {
    if (badges.isEmpty()) return
    val colors = Parfait.colors
    var explaining by remember { mutableStateOf(false) }
    Box(Modifier.padding(top = top.dp)) {
        FlowRow(
            Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClickLabel = "What these labels are") { explaining = true },
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (group in byLabeler(badges)) {
                Row(
                    Modifier.height(20.dp).background(colors.raised, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    LabelerPicture(group.first().labeler, actions, 12)
                    Text(
                        group.joinToString(", ") { it.name }, style = MaterialTheme.typography.labelMedium,
                        color = if (group.any { it.alert }) colors.ink else colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        LabelDetails(explaining, badges, onPost = true, actions) { explaining = false }
    }
}

/**
 * Labels on someone's account that only note something about them, on their picture, as the web and the iOS app mark them
 * rather than spelling them out under every post of theirs: the same small tag however many there are, learned once;
 * whose and which, it opens. Easier to hit than to see.
 */
@Composable
fun LabelMark(badges: List<LabelBadge>, actions: PostActions, modifier: Modifier = Modifier) {
    if (badges.isEmpty()) return
    val colors = Parfait.colors
    var explaining by remember { mutableStateOf(false) }
    Box(
        modifier.size(28.dp).clip(CircleShape).clickable(onClickLabel = "What these labels are") { explaining = true }
            .semantics { contentDescription = "Labels: " + badges.joinToString { it.name } },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(20.dp).background(colors.paper, CircleShape).padding(2.dp).background(colors.raised, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Labels, null, Modifier.size(10.dp), tint = colors.muted) }
        LabelDetails(explaining, badges, onPost = false, actions) { explaining = false }
    }
}

/** Who put labels there, small: a labeler's picture; a shield for one without (Bluesky's); the author's own, an i. */
@Composable
private fun LabelerPicture(labeler: String?, actions: PostActions, size: Int) {
    val avatar = labeler?.let { did -> actions.account.moderation.services.firstOrNull { it.did == did }?.avatar }
    if (avatar != null) Avatar(avatar, size)
    else Icon(if (labeler == null) Icons.Info else Icons.Moderation, null, Modifier.size(size.dp), tint = Parfait.colors.muted)
}

/**
 * What labels are, by labeler, in a popup where they were tapped, as the iOS app's popover: who put them there, leading to
 * them; then each one's name, what it's for, and until when; on a post, if it's on the whole account, that too. Not where
 * it's plain they're on the account, on their picture.
 */
@Composable
private fun LabelDetails(open: Boolean, badges: List<LabelBadge>, onPost: Boolean, actions: PostActions, close: () -> Unit) {
    val colors = Parfait.colors
    val type = MaterialTheme.typography
    // Many labels: a line of each description, as on the web and the iOS app, so the names can be run down, each tapped to
    // read all of it; few, all of it.
    val compact = badges.size > 3
    var unfolded by remember(badges) { mutableStateOf(emptySet<String>()) }
    DropdownMenu(open, close, Modifier.width(300.dp).heightIn(max = 420.dp), shape = RoundedCornerShape(18.dp), containerColor = colors.lifted) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            for (group in byLabeler(badges)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val did = group.first().labeler
                    val service = did?.let { actions.account.moderation.services.firstOrNull { it.did == did } }
                    Row(
                        Modifier.clip(RoundedCornerShape(8.dp)).then(
                            if (did == null) Modifier
                            else Modifier.clickable {
                                close()
                                actions.openProfile(did, service?.name ?: "", service?.avatar)
                            },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LabelerPicture(did, actions, 18)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when {
                                did == null -> "From the author"
                                else -> service?.name ?: "A labeler you don't subscribe to"
                            },
                            style = type.bodyMedium, color = colors.faint, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    for (badge in group) {
                        val folds = compact && badge.id !in unfolded
                        val opens = compact && badge.description != null
                        Column(
                            Modifier.fillMaxWidth().then(
                                if (!opens) Modifier
                                else Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = if (folds) "Read all of it" else "Fold it") {
                                    unfolded = if (badge.id in unfolded) unfolded - badge.id else unfolded + badge.id
                                },
                            ).padding(start = 26.dp).animateContentSize(),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                buildAnnotatedString {
                                    withStyle(SpanStyle(fontWeight = FontWeight.Medium, color = colors.ink)) { append(badge.name) }
                                    badge.left()?.let { withStyle(SpanStyle(color = colors.faint, fontSize = type.bodySmall.fontSize)) { append("  $it") } }
                                },
                                style = type.bodyLarge,
                            )
                            badge.description?.let {
                                Text(it, style = type.bodyMedium, color = colors.muted, maxLines = if (folds) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
                            }
                            if (onPost && badge.onAccount) Text("Shown on every post from this account", style = type.bodyMedium, color = colors.faint)
                        }
                    }
                }
            }
        }
    }
}
