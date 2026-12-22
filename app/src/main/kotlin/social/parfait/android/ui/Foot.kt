package social.parfait.android.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.IntOffset
import social.parfait.android.AccountContext
import social.parfait.kit.Page
import social.parfait.kit.PostView

/**
 * What's at the foot of a tab: its bar, or what's risen in the bar's place. Each with what it's of and whose, so what goes is
 * drawn as it was while it does.
 */
internal sealed interface Foot {
    data class Reply(val post: PostView, val account: AccountContext) : Foot
    data class Write(val writing: Writing, val account: AccountContext) : Foot

    /** A search: a page's own, or one being typed over the page. */
    data class Search(val state: SearchState, val page: Page?) : Foot
    data class Chat(val state: ConversationState, val actions: PostActions) : Foot

    /** The bar, or the accounts it stretches into (see [BarOrAccounts]). */
    data object Bar : Foot

    /** Nothing: the bar's down the screen's side. */
    data object None : Foot

    /** Whether it's typed in: what goes gives the keyboard up, unless this is to have it. */
    val typed: Boolean get() = this !is Bar && this !is None
}

/** Settling as Material's own do, a little lively. */
private fun <T> lively() = spring<T>(dampingRatio = 0.82f, stiffness = 500f)

/** One foot giving way to another: a card written in rises from the button that opened it and goes back into it, the rest changing places. */
private fun AnimatedContentTransitionScope<Foot>.footTransition(leftHanded: Boolean): ContentTransform {
    fun writes(foot: Foot) = foot is Foot.Reply || foot is Foot.Write
    val button = TransformOrigin(if (leftHanded) 0.08f else 0.92f, 1f)
    return when {
        writes(targetState) -> (scaleIn(lively(), 0.86f, button) + slideInVertically(lively<IntOffset>()) { it / 6 } + fadeIn(tween(100)))
            .togetherWith(fadeOut(tween(90)))
        writes(initialState) -> (fadeIn(tween(160, delayMillis = 20)) + scaleIn(lively(), 0.96f, TransformOrigin(0.5f, 1f)))
            .togetherWith(scaleOut(tween(150), 0.9f, button) + slideOutVertically(tween<IntOffset>(150)) { it / 6 } + fadeOut(tween(130)))
        else -> (fadeIn(tween(160)) + scaleIn(lively(), 0.96f, TransformOrigin(0.5f, 1f))).togetherWith(fadeOut(tween(90)))
    }.using(null)
}

/** What's at the foot of a tab, moving from one thing to the next as it changes (see [footTransition]). */
@Composable
internal fun FootOf(foot: Foot, content: @Composable (Foot) -> Unit) {
    val leftHanded = LocalLeftHanded.current
    val focus = LocalFocusManager.current
    // As tall as what's coming from the very first, what goes left to stand over it: the page over this is laid out once,
    // for where it'll be, and not for every frame on the way.
    val tall = remember { intArrayOf(0) }
    AnimatedContent(
        foot,
        Modifier.layout { measurable, constraints ->
            val all = measurable.measure(constraints)
            layout(all.width, tall[0]) { all.place(0, tall[0] - all.height) }
        },
        contentAlignment = Alignment.BottomCenter, contentKey = { it::class }, label = "foot",
        transitionSpec = { footTransition(leftHanded) },
    ) { each ->
        val going = transition.targetState == EnterExitState.PostExit
        if (going && !foot.typed) LaunchedEffect(Unit) { focus.clearFocus() }
        Box(
            Modifier.untouched(going).layout { measurable, constraints ->
                val own = measurable.measure(constraints)
                if (!going) tall[0] = own.height
                layout(own.width, own.height) { own.place(0, 0) }
            },
        ) { content(each) }
    }
}

/** Taking no touch: what's on its way out, so a second tap doesn't do again what the first did, or what isn't to be changed for now. */
internal fun Modifier.untouched(on: Boolean): Modifier = if (!on) this else pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
}

/** How the parts of the bar move as it turns into the accounts, and back. */
internal class BarMotion(
    /** The pill itself, stretching from the one's to the other's. */
    val pill: Modifier,
    /** What's in the pill, coming in once it's on its way. */
    val inside: Modifier,
    /** What's beside the bar's pill, which the accounts take the place of. */
    val beside: Modifier,
    /** The account's picture, going from its place in the bar to its place among the others. */
    val picture: Modifier,
)

/** The bar, its pill stretched into the accounts while they're up, as the iOS app has it: the whole bar theirs, grown out of it. */
@Composable
internal fun BarOrAccounts(up: Boolean, accounts: @Composable (BarMotion) -> Unit, bar: @Composable (BarMotion) -> Unit) {
    SharedTransitionLayout {
        AnimatedContent(up, transitionSpec = { EnterTransition.None togetherWith ExitTransition.None using null }, label = "accounts") { theirs ->
            // The one coming over the one going, whole from the start: neither's seen through while they change.
            val over = if (transition.targetState == EnterExitState.Visible) 1f else 0f
            val motion = BarMotion(
                pill = Modifier.sharedBounds(
                    rememberSharedContentState("pill"), this, enter = EnterTransition.None, exit = ExitTransition.None,
                    boundsTransform = { _, _ -> lively<Rect>() }, resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds, zIndexInOverlay = over,
                ),
                inside = Modifier.animateEnterExit(fadeIn(tween(170, delayMillis = 40)), ExitTransition.None),
                beside = Modifier.animateEnterExit(
                    fadeIn(tween(140, delayMillis = 70)) + scaleIn(spring(0.6f, Spring.StiffnessMediumLow), 0.6f),
                    fadeOut(tween(80)) + scaleOut(tween(110), 0.7f),
                ),
                picture = Modifier.sharedElement(
                    rememberSharedContentState("picture"), this, boundsTransform = { _, _ -> lively<Rect>() }, zIndexInOverlay = 2f,
                ),
            )
            Box(Modifier.untouched(over == 0f)) { if (theirs) accounts(motion) else bar(motion) }
        }
    }
}
