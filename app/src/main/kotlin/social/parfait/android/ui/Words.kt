package social.parfait.android.ui

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import java.time.Instant
import social.parfait.kit.Facet
import social.parfait.kit.FormatKind
import social.parfait.kit.Highlight
import social.parfait.kit.RichText
import social.parfait.kit.RichTextChunk
import social.parfait.kit.Times
import social.parfait.kit.block
import social.parfait.kit.like

/** Words to be picked out and copied, as they were written: without the marks put among them to keep a few on one line. */
@Composable
fun Copyable(words: @Composable () -> Unit) {
    val clipboard = LocalClipboard.current
    val plain = remember(clipboard) {
        object : Clipboard by clipboard {
            override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                val copied = clipEntry?.clipData?.takeIf { it.itemCount == 1 }?.getItemAt(0)?.text
                clipboard.setClipEntry(if (copied == null) clipEntry else ClipEntry(ClipData.newPlainText("Post", RichText.rebroken(copied.toString()))))
            }
        }
    }
    CompositionLocalProvider(LocalClipboard provides plain) { SelectionContainer(content = words) }
}

/** A post's words as they're shown: links, mentions and tags tappable, formatting as it's meant, spoilers covered until tapped. */
@Composable
fun RichTextView(
    text: String,
    facets: List<Facet>?,
    actions: PostActions,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
) {
    val context = LocalContext.current
    val colors = Parfait.colors
    var shownSpoilers by remember(text) { mutableStateOf(setOf<Int>()) }
    // The time tapped, by its place among the words' times, its card open.
    var shownTime by remember(text) { mutableStateOf<Int?>(null) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (chunk in RichText.chunks(text, facets)) {
            when (chunk) {
                is RichTextChunk.Code -> Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(colors.code.ground)
                        .horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(highlighted(chunk.code, chunk.language), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp), softWrap = false)
                }
                is RichTextChunk.Words -> {
                    // Times written with their zone, where they are in what's shown: underlined, dotted, and tapped, when
                    // each is on the reader's own clocks.
                    val times = mutableListOf<Pair<IntRange, Instant>>()
                    // As it's shown; or, `aloud`, as TalkBack reads it: a covered spoiler said to be one, not read out.
                    fun words(aloud: Boolean) = buildAnnotatedString {
                        var timed = 0
                        for (piece in chunk.pieces) {
                            val style = SpanStyle(
                                fontWeight = if (FormatKind.BOLD in piece.kinds) FontWeight.SemiBold else null,
                                fontStyle = if (FormatKind.ITALIC in piece.kinds) FontStyle.Italic else null,
                                fontFamily = if (FormatKind.CODE in piece.kinds) FontFamily.Monospace else null,
                                background = when {
                                    FormatKind.CODE in piece.kinds -> colors.code.ground
                                    FormatKind.HIGHLIGHT in piece.kinds -> colors.gold.copy(alpha = 0.3f)
                                    else -> Color.Unspecified
                                },
                                textDecoration = when {
                                    FormatKind.STRIKETHROUGH in piece.kinds -> TextDecoration.LineThrough
                                    FormatKind.UNDERLINE in piece.kinds -> TextDecoration.Underline
                                    else -> null
                                },
                            )
                            val spoiler = piece.spoiler
                            if (spoiler != null && spoiler !in shownSpoilers) {
                                // Covered: its words the colour of what's over them, until tapped.
                                withLink(LinkAnnotation.Clickable("spoiler$spoiler") { shownSpoilers = shownSpoilers + spoiler }) {
                                    withStyle(style.merge(SpanStyle(color = colors.line, background = colors.line))) { append(if (aloud) "Spoiler" else piece.text) }
                                }
                                continue
                            }
                            val feature = piece.feature
                            if (feature == null) {
                                withStyle(style) { append(RichText.unbroken(piece.text)) }
                                continue
                            }
                            if (feature is Facet.Feature.Time) {
                                // In the post's ink, not a link's gold: words like the rest, with more to them.
                                val at = timed++
                                val start = length
                                withLink(LinkAnnotation.Clickable("time$at", TextLinkStyles(SpanStyle(color = colors.ink))) { shownTime = at }) {
                                    withStyle(style) { append(piece.text) }
                                }
                                if (!aloud) times += (start until length) to feature.moment
                                continue
                            }
                            val link = LinkAnnotation.Clickable(feature.toString(), TextLinkStyles(SpanStyle(color = colors.goldInk))) {
                                when (feature) {
                                    is Facet.Feature.Mention -> actions.openProfile(feature.did)
                                    is Facet.Feature.Link -> actions.open(feature.uri) { context.openInBrowser(it) }
                                    is Facet.Feature.Tag -> actions.search("#${feature.tag}")
                                    else -> Unit
                                }
                            }
                            withLink(link) {
                                withStyle(style) {
                                    append(if (feature is Facet.Feature.Link && piece.text.startsWith("http")) RichText.bare(piece.text) else piece.text)
                                }
                            }
                        }
                    }
                    val shown = words(aloud = false)
                    val covered = chunk.pieces.any { piece -> piece.spoiler.let { it != null && it !in shownSpoilers } }
                    val said = if (covered) words(aloud = true).let { spoken -> Modifier.semantics { this.text = spoken } } else Modifier
                    CompositionLocalProvider(LocalViewConfiguration provides closeTaps(style)) {
                        if (times.isEmpty()) {
                            Text(shown, said, style = style, color = style.color.takeOrElse { colors.ink }, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
                        } else {
                            TimedWords(shown, times, shownTime, { shownTime = it }, style, maxLines, said)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Taps on links kept to their own words. Anything smaller than a fingertip (48dp) is given the room around it too, and a
 * link running onto a second line is, just: a tap anywhere on either line would open it. Half a line's room does.
 */
@Composable
private fun closeTaps(style: TextStyle): ViewConfiguration {
    val usual = LocalViewConfiguration.current
    val line = with(LocalDensity.current) { if (style.lineHeight.isSp) style.lineHeight.toDp() else 22.sp.toDp() }
    return remember(usual, line) {
        object : ViewConfiguration by usual {
            override val minimumTouchTargetSize = usual.minimumTouchTargetSize.let { DpSize(it.width, minOf(it.height, line * 1.5f)) }
        }
    }
}

/**
 * Words with times written with their zone in them: each underlined, dotted, to say there's more to it; tapped, a card
 * over it saying when it is on the reader's own clocks and how far off, as a picture's description comes from its ALT.
 * Worked out as it opens, so it's never stale.
 */
@Composable
private fun TimedWords(
    shown: AnnotatedString, times: List<Pair<IntRange, Instant>>, open: Int?, choose: (Int?) -> Unit, style: TextStyle, maxLines: Int,
    modifier: Modifier,
) {
    val colors = Parfait.colors
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Box {
        Text(
            shown,
            modifier.drawBehind {
                val laid = layout ?: return@drawBehind
                for ((range, _) in times) dottedUnderline(laid, range, colors.muted)
            },
            style = style, color = style.color.takeOrElse { colors.ink }, maxLines = maxLines, overflow = TextOverflow.Ellipsis, onTextLayout = { layout = it },
        )
        val at = open?.let(times::getOrNull)
        val laid = layout
        if (at != null && laid != null) {
            val box = laid.getBoundingBox(at.first.first)
            Popup(
                popupPositionProvider = remember(box) { AboveOrBelow(box) },
                onDismissRequest = { choose(null) },
                properties = PopupProperties(focusable = true),
            ) { LocalTimeCard(at.second) }
        }
    }
}

/** A dotted line under some laid-out words, line by line: a time's, saying there's more to it. */
fun DrawScope.dottedUnderline(laid: TextLayoutResult, range: IntRange, color: Color) {
    if (range.isEmpty() || range.last >= laid.layoutInput.text.length) return
    val dot = 1.5.dp.toPx()
    for (line in laid.getLineForOffset(range.first)..laid.getLineForOffset(range.last)) {
        val from = maxOf(range.first, laid.getLineStart(line))
        val to = minOf(range.last + 1, laid.getLineEnd(line, visibleEnd = true))
        if (to <= from) continue
        val y = laid.getLineBaseline(line) + 3.dp.toPx()
        drawLine(
            color, Offset(laid.getHorizontalPosition(from, true), y), Offset(laid.getHorizontalPosition(to, true), y),
            strokeWidth = dot, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.01f, dot * 2.2f)),
        )
    }
}

/** Where a time's card goes: over the words, unless that's too near the top, then under them; kept on the screen. */
private class AboveOrBelow(private val words: Rect) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val gap = 8
        val x = (anchorBounds.left + words.left.toInt()).coerceIn(8, maxOf(8, windowSize.width - popupContentSize.width - 8))
        val above = anchorBounds.top + words.top.toInt() - popupContentSize.height - gap
        val y = if (above > windowSize.height / 6) above else anchorBounds.top + words.bottom.toInt() + gap
        return IntOffset(x, y)
    }
}

/** When a moment is on the reader's own clocks, and how far off it is from now. */
@Composable
private fun LocalTimeCard(moment: Instant) {
    val colors = Parfait.colors
    val (whenItIs, howFar) = remember(moment) { Times.local(moment) }
    Column(
        Modifier.shadow(8.dp, RoundedCornerShape(14.dp)).background(colors.lifted, RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(whenItIs.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = colors.ink)
        Text(howFar.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
    }
}

/** Code in a post's block, coloured as the web colours it. */
@Composable
private fun highlighted(code: String, language: String): AnnotatedString {
    val colors = Parfait.colors.code
    return remember(code, language, colors) {
        buildAnnotatedString {
            for (token in Highlight.tokens(code, language)) {
                val color = when (token.kind) {
                    Highlight.Kind.COMMENT -> colors.comment
                    Highlight.Kind.KEYWORD -> colors.keyword
                    Highlight.Kind.STRING -> colors.string
                    Highlight.Kind.NUMBER -> colors.number
                    Highlight.Kind.FUNCTION -> colors.function
                    Highlight.Kind.TYPE -> colors.type
                    Highlight.Kind.PUNCTUATION -> colors.comment
                    Highlight.Kind.ADDED -> colors.string
                    Highlight.Kind.REMOVED -> colors.keyword
                    else -> Color.Unspecified
                }
                withStyle(SpanStyle(color = color)) { append(token.text) }
            }
        }
    }
}
