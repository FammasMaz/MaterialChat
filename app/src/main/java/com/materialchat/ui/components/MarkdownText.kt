package com.materialchat.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import com.materialchat.domain.model.CanvasArtifact
import com.materialchat.ui.theme.CustomShapes
import com.materialchat.ui.theme.ExpressiveShapes
import com.materialchat.ui.screens.canvas.ArtifactDetector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.viewinterop.AndroidView

/** True when Markdown is drawn straight on the chat background instead of inside a bubble. */
internal val LocalMarkdownOnPage = staticCompositionLocalOf { false }

/**
 * A composable that renders Markdown text with proper formatting.
 *
 * Supports:
 * - Bold (**text** or __text__)
 * - Italic (*text* or _text_)
 * - Code inline (`code`)
 * - Code blocks (```language\ncode\n```)
 * - Links ([text](url))
 * - Headers (#, ##, ###, ####)
 * - Bullet lists (- or *)
 * - Numbered lists (1. 2. 3.)
 *
 * @param markdown The markdown text to render
 * @param modifier Modifier for the container
 * @param textColor The base text color
 * @param style The base text style
 */
@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    isStreaming: Boolean = false,
    fillWidth: Boolean = true,
    onOpenCanvas: ((CanvasArtifact) -> Unit)? = null
) {
    // Derive from the live scheme so code blocks follow the active palette
    // instead of static lavender constants.
    val scheme = MaterialTheme.colorScheme
    val codeBlockBackground = when {
        scheme.background.luminance() < 0.5f -> scheme.surfaceContainerHighest
        // The page itself is surfaceContainerLow, so the usual block tone would vanish on it.
        LocalMarkdownOnPage.current -> scheme.surfaceContainerLowest
        else -> scheme.surfaceContainerLow
    }
    val codeTextColor = MaterialTheme.colorScheme.onSurface
    val linkColor = MaterialTheme.colorScheme.primary

    val streamingParser = remember { StreamingMarkdownParser() }
    val parsedContent = remember(markdown, textColor, codeTextColor, linkColor, isStreaming) {
        if (isStreaming) {
            // Never through the shared cache: every step of a growing reply is a new key, so one
            // long stream used to push all finished messages out of it.
            streamingParser.parse(markdown, textColor, codeTextColor, linkColor)
        } else {
            cachedParseMarkdown(
                markdown = markdown,
                baseColor = textColor,
                codeColor = codeTextColor,
                linkColor = linkColor
            )
        }
    }

    MarkdownContent(
        content = parsedContent,
        modifier = modifier,
        style = style,
        codeBlockBackground = codeBlockBackground,
        isStreaming = isStreaming,
        fillWidth = fillWidth,
        onOpenCanvas = onOpenCanvas
    )
}

/**
 * Internal representation of parsed markdown content.
 */
@Stable
internal sealed class MarkdownElement {
    /** One paragraph, list or heading with its text. An empty line separates it from a next one. */
    @Immutable
    data class TextBlock(val source: String, val content: ParsedInlineContent) : MarkdownElement()
    @Immutable
    data class CodeBlock(val code: String, val language: String?) : MarkdownElement()
    @Immutable
    data class Table(
        val headers: List<String>,
        val rows: List<List<String>>,
        val alignments: List<TableAlignment>
    ) : MarkdownElement()
    data object HorizontalRule : MarkdownElement()
    @Immutable
    data class MathBlock(val expression: String, val isDisplay: Boolean) : MarkdownElement()
    @Immutable
    data class Blockquote(val source: String, val content: ParsedInlineContent) : MarkdownElement()
}

internal enum class TableAlignment { LEFT, CENTER, RIGHT }

@Immutable
internal data class ParsedInlineContent(
    val text: AnnotatedString,
    val inlineMath: List<InlineMathContent> = emptyList()
)

@Immutable
internal data class InlineMathContent(
    val id: String,
    val expression: String
)

private data class MarkdownCacheKey(
    val markdown: String,
    val baseColor: Int,
    val codeColor: Int,
    val linkColor: Int
)

/**
 * Budget for the parse cache, in markdown characters rather than entries. Entry-count sizing
 * let a single stream fill all 160 slots with successive prefixes of one reply — megabytes of
 * near-useless trees with almost no hit rate — while a long settled message cost one slot.
 */
private const val MARKDOWN_PARSE_CACHE_MAX_CHARS = 512_000
private const val BATCHED_MATH_BLOCK_THRESHOLD = 2

private val markdownParseCache = object : android.util.LruCache<MarkdownCacheKey, List<MarkdownElement>>(
    MARKDOWN_PARSE_CACHE_MAX_CHARS
) {
    override fun sizeOf(key: MarkdownCacheKey, value: List<MarkdownElement>): Int =
        key.markdown.length.coerceAtLeast(1)
}

/**
 * Parsed lines. While a reply streams, only its last line is new at each step; without this
 * every earlier line went through the inline patterns again about fifty times a second.
 */
private val inlineLineCache = object : android.util.LruCache<MarkdownCacheKey, AnnotatedString>(256_000) {
    override fun sizeOf(key: MarkdownCacheKey, value: AnnotatedString): Int = key.markdown.length + 32
}

// ---- Hoisted patterns/tables (compiled once, reused across every parse) ----
// Previously these were compiled inside hot functions on every call; regex
// compilation is ~10-50us each and these run per line / per block during a
// streaming reparse, so hoisting them removes the bulk of per-frame parse cost.

/** Matches a heading line, levels 1 to 6. */
private val headingPattern = Regex("^(#{1,6}) (.*)")
/** Matches a bullet list item line: "- x" / "* x" (with optional leading indent). */
private val bulletListItemPattern = Regex("^\\s*[-*]\\s+(.*)")
/** Matches a numbered list item line: "1. x" (with optional leading indent). */
private val numberedListItemPattern = Regex("^\\s*(\\d+)\\.\\s+(.*)")
/** Plain numbered-list prefix check (no capture). */
private val numberedListItemPrefixPattern = Regex("\\d+\\.\\s+.*")
/** Matches a horizontal rule: --- / *** / ___ */
private val horizontalRulePattern = Regex("^[-*_]{3,}$")
/** Splits merged numbered list items ("1. a,2. b" -> separate lines). */
private val mergedNumberedItemSplitPattern = Regex(",\\s*(?=\\*{0,2}\\d+\\.\\s)")
/** A single table-separator cell: ":-", "-", "---:" etc. */
private val tableSeparatorCellPattern = Regex(":?-{1,}:?")
/** HTML path: bullet list item. */
private val htmlBulletListItemPattern = Regex("^[-*]\\s+(.+)")
/** HTML path: numbered list item. */
private val htmlNumberedListItemPattern = Regex("^\\d+\\.\\s+(.+)")
/** HTML path: <br> tag (case-insensitive). */
private val brTagPattern = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
/** Streaming: an unclosed opening code fence. */
private val unclosedCodeFencePattern = Regex("(^|\\n)[ \\t]*```([^\\n`]*)\\n?")
/** Streaming: an opening $$, \\[ or \\begin{...} (group 1) whose other half has not arrived. */
private val unclosedMathPattern = Regex(
    "(?:^|\\n)[ \\t]*(?:\\$\\$|\\\\\\[|\\\\begin\\{(equation|align|gather|aligned|gathered)\\})\\n?"
)
/** Streaming: the first half of an equation's end, such as "\\en" or a single "$". */
private val halfMathEndPattern = Regex("""(?:\\(?:e(?:n(?:d(?:\{[a-z]*)?)?)?)?|\$)$""")
/** A LaTeX command, e.g. "\\frac". */
private val latexCommandPattern = Regex("""\\[a-zA-Z]+""")
/** LaTeX text/atom wrappers used by inline-math preview. */
private val latexTextWrapperPreviewPattern = Regex("""\\(text|mathrm|operatorname)\{([^}]*)\}""")

/**
 * Combined inline-formatting pattern, shared by the text and the web page renderer. Hoisted
 * because [parseInlineFormatting] runs once per source line; previously it was recompiled on
 * every call. Groups: 2 bold, 4 emphasis, 5 code, 6 and 7 link text and address, 8 and 9
 * inline math, 10 citation, 11 struck through, 12 bare address, 13 escaped character.
 * Underscores inside a word are part of the word (my_file_name).
 */
private val inlineMarkdownPattern = Regex(
    """(\*\*|(?<!\w)__)(?=\S)(.+?)(?<=\S)\1(?!\*)(?:(?<=\*)|(?!\w))""" +
        """|((?<!\*)\*|(?<!\w)_)(?!\s|\3)(.+?)(?<!\s)\3(?:(?<=\*)|(?!\w))""" +
        """|`([^`]+)`""" +
        """|!?(?<!\\)\[(?!\])([^\[\]]*+(?:\[[^\[\]]*\][^\[\]]*+)*+)\]""" +
        """\((?!\))([^()\s]*+(?:\([^()\s]*\)[^()\s]*+)*+)(?:\s+"[^"]*")?\)""" +
        """|\\\((.+?)\\\)""" +
        "|(?<![\\\\\\$])\\\$(?![\\$\\s])([^\\$\\n]+?)(?<!\\s)\\\$(?![\\$\\d])" +
        """|(?<!\[)\[(\d{1,2})\](?!\()""" +
        """|~~(?=\S)(.+?)(?<=\S)~~""" +
        """|(?<![\w/])(https?://[^\s<>"'`|*\[\]]*[^\s<>"'`|*\[\].,;:!?)_~])""" +
        """|\\([*_$#~`>|+\-.!\\])"""
)

/** A line that holds only the start of its formatting: "##", "-", "2.", "- [ ]", "\\beg". */
private val loneMarkerPattern = Regex(
    """^\s*(?:>\s*)*(?:#{1,6}|-{1,2}|[+*]|\d{1,3}\.|[-+*]\s+\[[ xX]?\]?|\\[a-z]{0,5}(?:\{[a-z]*\}?)?)?$"""
)
/** A link whose address, or the bracket before it, is still being written. */
private val openLinkPattern = Regex("""!?(?<!\\)\[([^\[\]]+)(?:\]\(.*|\])?$""")
private val openDollarMathPattern = Regex("(?<![\\w\\$\\\\])\\$(?=[A-Za-z\\\\(\\{])")
private val openEmphasisPattern = Regex(
    """\*{2,3}(?=[^\s*])|(?<![\w*])\*(?=[^\s*])|(?<!\w)_{1,2}(?=[^\s_])|~~(?=[^\s~])"""
)
/** Task list item: "[ ] open" or "[x] done". */
private val taskItemPattern = Regex("""^\[([ xX])\]\s+""")

/**
 * Combined block pattern (code fences, $$...$$, \[...\], LaTeX environments).
 * Hoisted because [parseMarkdown] runs on every new markdown chunk while
 * streaming; previously recompiled per call.
 */
private val blockPattern = Regex(
    """```(?:([^\n`]*)\n)?([\s\S]*?)```""" +                                                   // Code blocks (groups 1, 2)
    "|\\\$\\\$\\n?([\\s\\S]*?)\\\$\\\$" +                                                      // Display math $$...$$ (group 3)
    """|\\\[\n?([\s\S]*?)\\\]""" +                                                              // Display math \[...\] (group 4)
    """|\\begin\{(equation|align|gather|aligned|gathered)\}\n?([\s\S]*?)\\end\{\5\}""",         // LaTeX environments (groups 5, 6)
    RegexOption.MULTILINE
)

/** Code-token pattern (strings, numbers, words, operators, whitespace). */
private val codeTokenPattern = Regex(
    """("[^"]*"|'[^']*')""" + // Strings
        """|(\b\d+\.?\d*\b)""" + // Numbers
        """|(\b\w+\b)""" + // Words (potential keywords)
        """|([^\s\w"']+)""" + // Operators and punctuation
        """|(\s+)""" // Whitespace
)
/** Number literal check used while highlighting a code segment. */
private val codeNumberLiteralPattern = Regex("""\d+\.?\d*""")


/** LaTeX constructs that require 2D KaTeX layout (vs. Unicode fallback). */
private val katexComplexConstructs = listOf(
    "\\frac", "\\dfrac", "\\tfrac", "\\cfrac",     // fractions
    "\\sqrt",                                        // square roots
    "\\binom", "\\choose",                           // binomials
    "\\begin{", "\\end{",                            // environments (matrix, cases, etc.)
    "\\matrix", "\\pmatrix", "\\bmatrix", "\\vmatrix",
    "\\overline", "\\underline",                     // over/under decorations
    "\\overbrace", "\\underbrace",
    "\\overset", "\\underset", "\\stackrel",         // stacked elements
    "\\hat{", "\\vec{", "\\bar{", "\\dot{",         // accents over expressions
    "\\ddot{", "\\tilde{", "\\widehat{", "\\widetilde{",
    "\\left", "\\right",                             // delimiters that scale
    "\\substack",                                    // stacked subscripts
    "\\xleftarrow", "\\xrightarrow",                 // extensible arrows
    "\\cancelto", "\\cancel", "\\bcancel",           // cancel marks
    "\\boxed"                                        // boxed expressions
)

private fun cachedParseMarkdown(
    markdown: String,
    baseColor: Color,
    codeColor: Color,
    linkColor: Color
): List<MarkdownElement> {
    val key = MarkdownCacheKey(
        markdown = markdown,
        baseColor = baseColor.toArgb(),
        codeColor = codeColor.toArgb(),
        linkColor = linkColor.toArgb()
    )

    synchronized(markdownParseCache) {
        markdownParseCache.get(key)?.let { return it }
    }

    val parsed = parseMarkdown(
        markdown = markdown,
        baseColor = baseColor,
        codeColor = codeColor,
        linkColor = linkColor
    )

    synchronized(markdownParseCache) {
        markdownParseCache.put(key, parsed)
    }
    return parsed
}

/**
 * Parses finished replies before they are scrolled into view, newest first. Without it each one was
 * parsed on the main thread in the frame it first appeared. Call it off the main thread, with the
 * colours [MarkdownText] will use.
 */
internal suspend fun warmMarkdownCache(replies: Sequence<String>, textColor: Color, linkColor: Color) {
    // Half the cache at most, so this never pushes out what is on screen.
    var budget = MARKDOWN_PARSE_CACHE_MAX_CHARS / 2
    for (reply in replies) {
        budget -= reply.length
        if (budget < 0) return
        currentCoroutineContext().ensureActive()
        cachedParseMarkdown(reply, baseColor = textColor, codeColor = textColor, linkColor = linkColor)
    }
}

/**
 * Parses a reply that is still growing without starting over at every step.
 *
 * Everything up to the end of the last finished block (code fence, display equation, paragraph)
 * can no longer change, so its elements are kept and only the text after it is parsed again. The kept
 * elements are also the same instances, which lets Compose skip drawing them again. The result
 * always equals [parseMarkdown] on the whole text (StreamingMarkdownParserTest).
 */
internal class StreamingMarkdownParser {
    private var settledSource = ""
    private var settled: List<MarkdownElement> = emptyList()
    private var colors: List<Color> = emptyList()

    fun parse(
        markdown: String,
        baseColor: Color,
        codeColor: Color,
        linkColor: Color
    ): List<MarkdownElement> {
        val currentColors = listOf(baseColor, codeColor, linkColor)
        if (currentColors != colors || !markdown.startsWith(settledSource)) {
            settledSource = ""
            settled = emptyList()
            colors = currentColors
        }

        var end = settledSource.length
        for (match in blockPattern.findAll(markdown, end)) {
            // An opener that is still waiting for its other half may later swallow this block.
            val before = markdown.substring(end, match.range.first)
            if (blockOpeners.any { it in before }) break
            end = match.range.last + 1
        }
        end += finishedParagraphsLength(markdown.substring(end))
        if (end > settledSource.length) {
            settled = settled + parseMarkdown(
                markdown.substring(settledSource.length, end), baseColor, codeColor, linkColor, true
            )
            settledSource = markdown.substring(0, end)
        }

        val tail = markdown.substring(settledSource.length)
        if (tail.isBlank()) return settled
        return settled + parseMarkdown(tail, baseColor, codeColor, linkColor, true)
    }

    /** Length of the part of [text] that ends with the empty line after its last finished paragraph. */
    private fun finishedParagraphsLength(text: String): Int {
        var length = 0
        for (gap in emptyLinePattern.findAll(text)) {
            val paragraph = text.substring(length, gap.range.first)
            if (blockOpeners.any { it in paragraph }) break
            // A heading takes the text after its empty line into the same block.
            val lastLine = paragraph.substringAfterLast('\n').trimStart()
            if (lastLine.isEmpty() || headingPattern.matches(lastLine)) continue
            length = gap.range.last + 1
        }
        return length
    }

    private companion object {
        val blockOpeners = listOf("```", "\$\$", "\\[", "\\begin{")
        val emptyLinePattern = Regex("\n[ \t]*\n")
    }
}

/**
 * Renders the parsed markdown content with proper layout for code blocks.
 */
@Composable
private fun MarkdownContent(
    content: List<MarkdownElement>,
    modifier: Modifier = Modifier,
    style: TextStyle,
    codeBlockBackground: Color,
    isStreaming: Boolean = false,
    fillWidth: Boolean = true,
    onOpenCanvas: ((CanvasArtifact) -> Unit)? = null
) {
    // A reply that streamed in here keeps the views it streamed with. Swapping the finished
    // reply for a web page blanked the whole message at the moment it completed.
    val streamedHere by rememberSaveable { mutableStateOf(isStreaming) }
    if (!streamedHere && shouldUseBatchedMathDocument(content, isStreaming)) {
        MathDocumentWebView(
            content = content,
            modifier = modifier,
            style = style,
            codeBlockBackground = codeBlockBackground
        )
        return
    }

    androidx.compose.foundation.layout.Column(modifier = modifier) {
        content.forEachIndexed { index, element ->
            when (element) {
                is MarkdownElement.TextBlock -> {
                    // Paragraphs in a row are drawn together, so a selection can run across them.
                    if (content.getOrNull(index - 1) !is MarkdownElement.TextBlock) {
                        val next = (index until content.size).firstOrNull { content[it] !is MarkdownElement.TextBlock }
                        MarkdownParagraphs(
                            paragraphs = content.subList(index, next ?: content.size),
                            style = style,
                            fillWidth = fillWidth
                        )
                    }
                }
                is MarkdownElement.CodeBlock -> {
                    CodeBlockView(
                        code = element.code,
                        language = element.language,
                        backgroundColor = codeBlockBackground,
                        onOpenCanvas = onOpenCanvas
                    )
                }
                is MarkdownElement.Table -> {
                    TableView(
                        headers = element.headers,
                        rows = element.rows,
                        alignments = element.alignments,
                        baseColor = style.color.takeIf { it != Color.Unspecified }
                            ?: MaterialTheme.colorScheme.onSurface,
                        codeColor = MaterialTheme.colorScheme.onSurface,
                        linkColor = MaterialTheme.colorScheme.primary,
                        bodyTextStyle = style
                    )
                }
                is MarkdownElement.HorizontalRule -> {
                    androidx.compose.material3.HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                }
                is MarkdownElement.MathBlock -> {
                    MathBlockView(
                        expression = element.expression,
                        backgroundColor = codeBlockBackground,
                        isGrowing = isStreaming && element === content.last()
                    )
                }
                is MarkdownElement.Blockquote -> {
                    Row(
                        modifier = (if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                            .padding(vertical = 8.dp)
                            .height(IntrinsicSize.Min)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .clip(CustomShapes.Pill)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        SelectionContainer(modifier = Modifier.weight(1f)) {
                            MarkdownInlineText(
                                content = element.content,
                                // Upright: the accent bar carries the quote, no italic anywhere in chat.
                                style = style,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Paragraphs with one empty line between them, exactly as one [Text] with all of them would look.
 * Each has its own [Text]: while a reply is written only its last paragraph is laid out again,
 * not the whole reply about fifty times a second.
 */
@Composable
private fun MarkdownParagraphs(paragraphs: List<MarkdownElement>, style: TextStyle, fillWidth: Boolean) {
    val widthModifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier
    SelectionContainer(modifier = widthModifier) {
        androidx.compose.foundation.layout.Column {
            paragraphs.forEachIndexed { index, paragraph ->
                MarkdownParagraph(
                    content = (paragraph as MarkdownElement.TextBlock).content,
                    style = style,
                    isFirst = index == 0,
                    isLast = index == paragraphs.lastIndex,
                    modifier = widthModifier
                )
            }
        }
    }
}

@Composable
private fun MarkdownParagraph(
    content: ParsedInlineContent,
    style: TextStyle,
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier
) {
    // The empty line belongs to the text, so copied text has it too.
    val shown = remember(content, isLast) {
        if (isLast) content else content.copy(text = content.text + AnnotatedString("\n"))
    }
    // Only the outer edges are trimmed. Trimmed in between, the lines would sit closer together.
    val shownStyle = remember(style, isFirst, isLast) {
        val trim = when {
            isFirst && isLast -> LineHeightStyle.Trim.Both
            isFirst -> LineHeightStyle.Trim.FirstLineTop
            isLast -> LineHeightStyle.Trim.LastLineBottom
            else -> LineHeightStyle.Trim.None
        }
        style.copy(lineHeightStyle = (style.lineHeightStyle ?: LineHeightStyle.Default).copy(trim = trim))
    }
    MarkdownInlineText(content = shown, style = shownStyle, modifier = modifier)
}

private fun shouldUseBatchedMathDocument(
    content: List<MarkdownElement>,
    isStreaming: Boolean
): Boolean {
    if (isStreaming) return false
    val complexMathBlocks = content.count { element ->
        element is MarkdownElement.MathBlock && needsKatexRendering(element.expression)
    }
    if (complexMathBlocks < BATCHED_MATH_BLOCK_THRESHOLD) return false

    // Never let the perf path replace M3 Compose components with HTML approximations.
    if (content.any { it is MarkdownElement.Table || it is MarkdownElement.CodeBlock }) return false

    return true
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun MathDocumentWebView(
    content: List<MarkdownElement>,
    modifier: Modifier,
    style: TextStyle,
    codeBlockBackground: Color
) {
    val density = LocalDensity.current
    val textColor = style.color.takeIf { it != Color.Unspecified }
        ?: MaterialTheme.colorScheme.onSurface
    val backgroundColor = "transparent"
    // Same tiers as the native table below (and ChatSurfacePalette.tableBody / tableAlternate /
    // tableHeader): body rows on surfaceContainerLow, zebra rows one tier up, header two up.
    // Previously the WebView path had body and zebra swapped relative to the native path.
    val surfaceContainer = MaterialTheme.colorScheme.surfaceContainerLow
    val headerBackground = MaterialTheme.colorScheme.surfaceContainerHigh
    val alternateRowColor = MaterialTheme.colorScheme.surfaceContainer
    val outlineColor = MaterialTheme.colorScheme.outlineVariant
    val linkColor = MaterialTheme.colorScheme.primary
    val fontSize = style.fontSize.takeIf { it != TextUnit.Unspecified } ?: 16.sp
    val lineHeight = style.lineHeight.takeIf { it != TextUnit.Unspecified } ?: (fontSize * 1.45f)
    val fontSizePx = fontSize.toCssPx(density)
    val lineHeightPx = lineHeight.toCssPx(density)

    val html = remember(
        content,
        textColor,
        backgroundColor,
        surfaceContainer,
        headerBackground,
        alternateRowColor,
        outlineColor,
        linkColor,
        codeBlockBackground,
        fontSizePx,
        lineHeightPx
    ) {
        buildMarkdownMathDocumentHtml(
            content = content,
            textColor = textColor.toCssColor(),
            backgroundColor = backgroundColor,
            mathBackgroundColor = codeBlockBackground.copy(alpha = 0.5f).toCssRgbaColor(),
            codeBackgroundColor = codeBlockBackground.toCssColor(),
            tableBackgroundColor = surfaceContainer.toCssColor(),
            tableHeaderColor = headerBackground.toCssColor(),
            tableAlternateRowColor = alternateRowColor.toCssColor(),
            outlineColor = outlineColor.toCssColor(),
            linkColor = linkColor.toCssColor(),
            fontSizePx = fontSizePx,
            lineHeightPx = lineHeightPx
        )
    }

    val fallbackHeightPx = remember(content, density) {
        estimateMarkdownDocumentHeightPx(content, density)
    }
    // Unkeyed, like MathBlockView: the page keeps its last height until it is measured again.
    // Saveable, so scrolling back does not jump from estimate to height.
    var webViewHeight by rememberSaveable { mutableIntStateOf(fallbackHeightPx) }
    var hasMeasuredHeight by rememberSaveable { mutableStateOf(false) }

    AndroidView(
        factory = { context -> createMathDocumentWebView(context) },
        update = { webView ->
            if (!hasMeasuredHeight && webViewHeight < fallbackHeightPx) {
                webViewHeight = fallbackHeightPx
            }
            val measure: (WebView) -> Unit = { view ->
                measureDocumentHeight(view) { measuredHeight ->
                    if (measuredHeight > 0) {
                        hasMeasuredHeight = true
                        val heightBufferPx = (12 * view.context.resources.displayMetrics.density).toInt()
                        webViewHeight = measuredHeight + heightBufferPx
                    }
                }
            }
            webView.onPageReady = measure
            webView.show(html)
            if (webView.isPageReady && !hasMeasuredHeight) measure(webView)
        },
        onReset = MathWebView::leaveMessage,
        onRelease = WebView::destroy,
        modifier = modifier
            .fillMaxWidth()
            .height(with(density) { webViewHeight.toDp() })
            .clipToBounds()
    )
}

@Composable
private fun MarkdownInlineText(
    content: ParsedInlineContent,
    style: TextStyle,
    modifier: Modifier = Modifier,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE
) {
    if (content.inlineMath.isEmpty()) {
        Text(
            text = content.text,
            style = style,
            modifier = modifier,
            softWrap = softWrap,
            maxLines = maxLines
        )
        return
    }

    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val resolvedColor = style.color.takeIf { it != Color.Unspecified }
        ?: MaterialTheme.colorScheme.onSurface

    val inlineContent = remember(content.inlineMath, style, resolvedColor, density) {
        content.inlineMath.associate { math ->
            math.id to InlineTextContent(
                placeholder = estimateInlineMathPlaceholder(
                    expression = math.expression,
                    style = style,
                    textMeasurer = textMeasurer,
                    density = density
                )
            ) {
                InlineMathView(
                    expression = math.expression,
                    textColor = resolvedColor,
                    style = style
                )
            }
        }
    }

    Text(
        text = content.text,
        style = style,
        inlineContent = inlineContent,
        modifier = modifier,
        softWrap = softWrap,
        maxLines = maxLines
    )
}

private fun estimateInlineMathPlaceholder(
    expression: String,
    style: TextStyle,
    textMeasurer: androidx.compose.ui.text.TextMeasurer,
    density: androidx.compose.ui.unit.Density
): Placeholder {
    val sample = inlineMathPreview(expression)
    val measuredWidthPx = textMeasurer.measure(
        text = sample,
        style = style.copy(color = Color.Unspecified)
    ).size.width
    val fontSize = style.fontSize.takeIf { it != TextUnit.Unspecified } ?: 16.sp
    val widthPx = measuredWidthPx.toFloat() * inlineMathWidthFactor(expression)

    val placeholderWidth = with(density) { (widthPx.toDp() + 2.dp).toSp() }
    val lineHeight = style.lineHeight.takeIf { it != TextUnit.Unspecified } ?: (fontSize * 1.35f)
    val heightMultiplier = inlineMathHeightMultiplier(expression)

    return Placeholder(
        width = if (placeholderWidth.value > 0f) placeholderWidth else 1.sp,
        height = lineHeight * heightMultiplier,
        placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
    )
}

private fun inlineMathPreview(expression: String): String {
    return expression
        .replace(latexTextWrapperPreviewPattern, "$2")
        .replace(latexCommandPattern, "x")
        .replace("{", "")
        .replace("}", "")
        .replace("^", "")
        .replace("_", "")
        .ifBlank { "x" }
}

private fun inlineMathHeightMultiplier(expression: String): Float {
    return when {
        expression.contains("\\frac") || expression.contains("\\dfrac") -> 1.35f
        expression.contains("\\sum") || expression.contains("\\int") || expression.contains("\\prod") -> 1.25f
        expression.contains("\\sqrt") || expression.contains("\\binom") -> 1.15f
        else -> 1.0f
    }
}

private fun inlineMathWidthFactor(expression: String): Float {
    return when {
        expression.contains("\\frac") || expression.contains("\\dfrac") -> 1.1f
        expression.contains("\\text") || expression.contains("\\mathrm") || expression.contains("\\operatorname") -> 1.0f
        expression.contains("\\sum") || expression.contains("\\int") || expression.contains("\\prod") -> 1.15f
        else -> 1.05f
    }
}

/**
 * M3 Expressive container shapes for markdown blocks: the shared in-bubble content block
 * ([ExpressiveShapes.ContentBlock], 16dp squircle) outside, 8dp inner elements.
 */
private val MarkdownBlockOuterShape: Shape get() = ExpressiveShapes.ContentBlock
private val MarkdownBlockInnerShape = ExpressiveShapes.Badge

/** Width of the fade drawn over a horizontally scrolling block's clipped edge. */
private val MarkdownScrollEdgeFade = 20.dp

/**
 * Fades the start/end edge of a horizontally scrolling block into [color] while there is
 * content hidden on that side. Draws plain gradient rects over the content (no BlendMode,
 * no offscreen layer), so it renders the same on API 26 and above.
 */
private fun Modifier.horizontalEdgeFade(
    scrollState: ScrollState,
    color: Color,
    width: Dp = MarkdownScrollEdgeFade
): Modifier = drawWithContent {
    drawContent()
    val fadePx = width.toPx()
    if (fadePx <= 0f || size.width <= fadePx * 2) return@drawWithContent
    if (scrollState.value > 0) {
        drawRect(
            brush = Brush.horizontalGradient(
                0f to color,
                1f to color.copy(alpha = 0f),
                startX = 0f,
                endX = fadePx
            ),
            size = Size(fadePx, size.height)
        )
    }
    if (scrollState.value < scrollState.maxValue) {
        drawRect(
            brush = Brush.horizontalGradient(
                0f to color.copy(alpha = 0f),
                1f to color,
                startX = size.width - fadePx,
                endX = size.width
            ),
            topLeft = Offset(size.width - fadePx, 0f),
            size = Size(fadePx, size.height)
        )
    }
}

/**
 * Expressive icon button for the code-block header: the M3E default icon-button shape pair
 * (round at rest, morphing to the small rounded square while pressed, on the spatial
 * spring) via [IconButtonDefaults.shapes].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CodeBlockActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    androidx.compose.material3.IconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = MaterialTheme.colorScheme.primary
        )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(18.dp)
        )
    }
}

/** How long the copy button shows its check mark. */
private const val CODE_COPIED_FEEDBACK_MS = 1_500L

/**
 * Renders a code block with syntax highlighting styling.
 *
 * M3 Expressive container: 16dp outer shape, an 8dp inner language chip in the header strip,
 * a copy button (and "Open in Canvas" for renderable artifacts) as expressive icon buttons
 * with the press morph, and an edge fade over the horizontal scroll so clipped code reads as
 * scrollable instead of cut off.
 */
@Composable
private fun CodeBlockView(
    code: String,
    language: String?,
    backgroundColor: Color,
    onOpenCanvas: ((CanvasArtifact) -> Unit)? = null
) {
    val textColor = MaterialTheme.colorScheme.onSurface
    val keywordColor = MaterialTheme.colorScheme.primary
    val stringColor = MaterialTheme.colorScheme.tertiary
    val commentColor = MaterialTheme.colorScheme.onSurfaceVariant
    val numberColor = MaterialTheme.colorScheme.secondary
    val chipTone = MaterialTheme.colorScheme.surfaceContainerHigh
    val chipContent = MaterialTheme.colorScheme.onSurfaceVariant

    // Detect if this code block is a renderable artifact
    val artifact = remember(code, language) {
        ArtifactDetector.detect(code, language)
    }
    val clipboard = LocalClipboardManager.current
    val scrollState = rememberScrollState()

    androidx.compose.foundation.layout.Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            // Draw-only clip: a long block must keep receiving touches all the way down.
            .drawClip(MarkdownBlockOuterShape)
            .background(backgroundColor)
    ) {
        // Keyed on the colours too: switching light/dark with the chat open kept the old ones.
        // Finished lines are kept, so a growing block only highlights its last line again.
        val lineCache = remember(language, textColor, keywordColor, stringColor, commentColor, numberColor) {
            HashMap<String, AnnotatedString>()
        }
        val highlightedCode = remember(code, lineCache) {
            highlightCode(
                code = code,
                language = language,
                baseColor = textColor,
                keywordColor = keywordColor,
                stringColor = stringColor,
                commentColor = commentColor,
                numberColor = numberColor,
                lineCache = lineCache
            )
        }

        // Header strip: language chip (inner 8dp container) + actions.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 2.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // The chip owns the slack of the row (weighted), so a long info string such as
            // "typescript title=App.tsx" ellipsises inside the chip instead of pushing the
            // copy / open buttons past the block edge (an unweighted chip measured first
            // against the full row width).
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                Box(
                    modifier = Modifier
                        .clip(MarkdownBlockInnerShape)
                        .background(chipTone)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = language?.trim()?.takeIf { it.isNotEmpty() }?.lowercase() ?: "code",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = chipContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            var copied by remember { mutableStateOf(false) }
            LaunchedEffect(copied) {
                if (copied) {
                    delay(CODE_COPIED_FEEDBACK_MS)
                    copied = false
                }
            }
            CodeBlockActionButton(
                icon = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                contentDescription = if (copied) "Code copied" else "Copy code",
                onClick = {
                    clipboard.setText(AnnotatedString(code))
                    copied = true
                }
            )
            // "Open in Canvas" button for eligible code blocks
            if (artifact != null && onOpenCanvas != null) {
                CodeBlockActionButton(
                    icon = Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = "Open in Canvas",
                    onClick = { onOpenCanvas(artifact) }
                )
            }
        }

        Text(
            text = highlightedCode,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 20.sp
            ),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalEdgeFade(scrollState, backgroundColor)
                .horizontalScroll(scrollState)
                .padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 12.dp)
        )
    }
}

/**
 * Renders a display math expression using a compact KaTeX WebView.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun InlineMathView(
    expression: String,
    textColor: Color,
    style: TextStyle
) {
    val fontSizePx = style.fontSize.toCssPx(LocalDensity.current)
    val html = remember(expression, textColor, fontSizePx) {
        buildInlineMathHtml(
            expression = expression,
            fgColor = textColor.toCssColor(),
            fontSizePx = fontSizePx
        )
    }

    AndroidView(
        factory = { context -> createMathWebView(context) },
        update = { webView -> webView.show(html) },
        onReset = MathWebView::leaveMessage,
        onRelease = WebView::destroy,
        modifier = Modifier.fillMaxSize()
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun MathBlockView(
    expression: String,
    backgroundColor: Color,
    isGrowing: Boolean
) {
    // Keep the same renderer for streaming and settled messages so equations do not
    // jump from monospace/Unicode fallback into KaTeX after the stream ends.
    if (!needsKatexRendering(expression)) {
        NativeMathBlockView(
            expression = expression,
            backgroundColor = backgroundColor
        )
        return
    }

    val foreground = MaterialTheme.colorScheme.onSurface
    val fgHex = String.format(java.util.Locale.ROOT, "#%06X", foreground.toArgb() and 0xFFFFFF)

    val density = LocalDensity.current
    val fontSizePx = MaterialTheme.typography.bodyLarge.fontSize.toCssPx(density)
    val html = remember(expression, fgHex, fontSizePx) {
        buildMathHtml(
            expression = expression,
            fgColor = fgHex,
            isDisplay = true,
            fontSizePx = fontSizePx,
            fontScale = 1.2f,
            horizontalPaddingPx = 12,
            verticalPaddingPx = 8
        )
    }

    // The estimates are for 16px text.
    val fallbackHeightPx = remember(expression, density, fontSizePx) {
        (estimateBlockMathFallbackHeightPx(expression, density) * fontSizePx / 16f).toInt()
    }
    val settledMinHeightPx = remember(expression, density, fontSizePx) {
        (estimateBlockMathSettledMinHeightPx(expression, density) * fontSizePx / 16f).toInt()
    }
    // Unkeyed: a growing equation keeps its last height until the next one is measured. Saveable,
    // so an equation scrolled back into view keeps its height.
    var measuredHeightPx by rememberSaveable { mutableIntStateOf(0) }
    // The same rule before and after the stream ends, so finishing never changes the height.
    val webViewHeight = if (measuredHeightPx > 0) {
        maxOf(measuredHeightPx, settledMinHeightPx)
    } else {
        fallbackHeightPx
    }
    // While it is being written the equation changes many times a second. Loading each step
    // flickered and flashed parse errors, so the page waits until the text holds still.
    var shownHtml by remember { mutableStateOf(html.takeUnless { isGrowing }) }
    LaunchedEffect(html, isGrowing) {
        if (isGrowing) delay(EQUATION_SETTLE_MS)
        shownHtml = html
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .clipToBounds()
            // Same outer container as code blocks and tables: one shape language per block.
            .clip(MarkdownBlockOuterShape)
            .background(backgroundColor.copy(alpha = 0.5f))
    ) {
        AndroidView(
            factory = { context -> createMathWebView(context) },
            update = { webView ->
                val measure: (WebView) -> Unit = { view ->
                    measureMathHeight(view) { height -> if (height > 0) measuredHeightPx = height }
                }
                webView.onPageReady = measure
                shownHtml?.let(webView::show)
                // Finished while its row was off the screen: nothing else reports its height.
                if (webView.isPageReady && measuredHeightPx == 0) measure(webView)
            },
            onReset = MathWebView::leaveMessage,
            onRelease = WebView::destroy,
            modifier = Modifier
                .fillMaxWidth()
                .height(with(density) { webViewHeight.toDp() })
                .clipToBounds()
        )
    }
}

@Composable
private fun NativeMathBlockView(
    expression: String,
    backgroundColor: Color
) {
    val textColor = MaterialTheme.colorScheme.onSurface
    val rendered = remember(expression) {
        if (needsKatexRendering(expression)) {
            buildAnnotatedString { append(expression) }
        } else {
            renderInlineMathForTesting(expression)
        }
    }
    val scrollState = rememberScrollState()
    // Match bodyLarge (not monospace) so simple math never changes typeface mid-chat.
    val mathStyle = MaterialTheme.typography.bodyLarge.copy(
        color = textColor,
        textAlign = TextAlign.Center
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .clip(MarkdownBlockOuterShape)
            .background(backgroundColor.copy(alpha = 0.5f))
    ) {
        SelectionContainer(modifier = Modifier.align(Alignment.Center)) {
            Text(
                text = rendered,
                style = mathStyle,
                modifier = Modifier
                    .horizontalScroll(scrollState)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                softWrap = false
            )
        }
    }
}

/** How long a streaming equation must stay unchanged before it is drawn. */
private const val EQUATION_SETTLE_MS = 200L

private fun estimateBlockMathFallbackHeightPx(
    expression: String,
    density: androidx.compose.ui.unit.Density
): Int {
    val baseHeight = when {
        expression.contains("\\begin{align") || expression.contains("\\begin{gather") -> 76.dp
        expression.contains("\\frac") || expression.contains("\\dfrac") -> 60.dp
        expression.contains("\\sum") || expression.contains("\\int") || expression.contains("\\prod") -> 54.dp
        expression.contains("\\sqrt") || expression.contains("\\binom") -> 48.dp
        expression.contains('\n') -> 64.dp
        else -> 40.dp
    }

    return with(density) { baseHeight.roundToPx() }
}

private fun estimateBlockMathSettledMinHeightPx(
    expression: String,
    density: androidx.compose.ui.unit.Density
): Int {
    val minHeight = when {
        expression.contains("\\begin{align") || expression.contains("\\begin{gather") -> 56.dp
        expression.contains("\\frac") || expression.contains("\\dfrac") -> 46.dp
        expression.contains("\\sum") || expression.contains("\\int") || expression.contains("\\prod") -> 40.dp
        expression.contains('\n') -> 50.dp
        else -> 32.dp
    }

    return with(density) { minHeight.roundToPx() }
}

/**
 * A web page with equations. The message list keeps the rows that just left the screen, and hands
 * their pages back to the same message, or to another one. Each used to start a new web page and
 * run the equation library again.
 */
@SuppressLint("ViewConstructor")
internal class MathWebView(context: android.content.Context) : WebView(context) {
    /** Called each time a page has finished loading. */
    var onPageReady: ((WebView) -> Unit)? = null
    var isPageReady = false
        private set
    private var inUse = true

    /** The row left the screen. Hidden, so the next message never shows this one's equation. */
    fun leaveMessage() {
        inUse = false
        onPageReady = null
        alpha = 0f
    }

    fun show(html: String) {
        inUse = true
        if (tag != html) {
            tag = html
            isPageReady = false
            loadDataWithBaseURL("https://cdn.jsdelivr.net", html, "text/html", "UTF-8", null)
        }
        if (isPageReady) alpha = 1f
    }

    fun pageFinished() {
        isPageReady = true
        if (inUse) alpha = 1f
        onPageReady?.invoke(this)
    }
}

@SuppressLint("SetJavaScriptEnabled")
internal fun createMathWebView(
    context: android.content.Context,
    onPageFinished: ((WebView) -> Unit)? = null
): MathWebView {
    return MathWebView(context).apply {
        onPageReady = onPageFinished
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? =
                katexAssetPath(request?.url?.toString())?.let { path ->
                    runCatching {
                        WebResourceResponse(katexMimeType(path), null, context.assets.open(path))
                    }.getOrNull()
                }

            override fun onPageFinished(view: WebView?, url: String?) {
                (view as? MathWebView)?.pageFinished()
            }
        }
        webChromeClient = WebChromeClient()
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            // Pages are given the final text size. Android's own zoom enlarges the letters but not
            // the room KaTeX leaves around them, so large text overlapped and was cut off.
            textZoom = 100
            loadWithOverviewMode = true
            useWideViewPort = true
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = true
        overScrollMode = android.view.View.OVER_SCROLL_IF_CONTENT_SCROLLS

        // Through Compose view interop, requestDisallowInterceptTouchEvent(true) makes the
        // interop holder consume every later pointer change of the gesture before any Compose
        // scrollable sees it. Claiming on the first move with dx > dy (the old behaviour)
        // therefore froze the Markdown table a fitting inline equation sat in: a drag that
        // began on that cell never reached the table's horizontalScroll. Claim only a real
        // horizontal drag the WebView can actually scroll (shouldMathWebViewClaimHorizontalDrag).
        val touchSlop = android.view.ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        var downX = 0f
        var downY = 0f
        var claimedDrag = false
        @Suppress("ClickableViewAccessibility")
        setOnTouchListener { view, event ->
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    claimedDrag = false
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    if (!claimedDrag &&
                        shouldMathWebViewClaimHorizontalDrag(
                            dx = event.x - downX,
                            dy = event.y - downY,
                            touchSlop = touchSlop,
                            canScrollLeft = view.canScrollHorizontally(-1),
                            canScrollRight = view.canScrollHorizontally(1)
                        )
                    ) {
                        claimedDrag = true
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_CANCEL -> {
                    claimedDrag = false
                    view.parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            false
        }
        isFocusable = false
        isFocusableInTouchMode = false
    }
}

/**
 * KaTeX ships inside the app (assets/katex, same 0.16.9 build the pages name), so equations
 * appear without a download and without a connection. Null for any other address.
 */
internal fun katexAssetPath(url: String?): String? =
    url?.substringAfter("https://cdn.jsdelivr.net/npm/katex@0.16.9/dist/", "")
        ?.takeIf { it.isNotEmpty() && ".." !in it }
        ?.let { "katex/$it" }

private fun katexMimeType(path: String): String = when {
    path.endsWith(".js") -> "application/javascript"
    path.endsWith(".css") -> "text/css"
    else -> "font/woff2"
}

/** This text size in CSS pixels, with the system's text-size setting applied. */
private fun TextUnit.toCssPx(density: androidx.compose.ui.unit.Density): Float =
    with(density) { (if (isSp) this@toCssPx else 16.sp).toDp().value }

private fun Color.toCssColor(): String {
    return String.format("#%06X", 0xFFFFFF and toArgb())
}

private fun Color.toCssRgbaColor(): String {
    val argb = toArgb()
    val red = (argb shr 16) and 0xFF
    val green = (argb shr 8) and 0xFF
    val blue = argb and 0xFF
    val alpha = ((argb ushr 24) and 0xFF) / 255f
    return "rgba($red, $green, $blue, $alpha)"
}

private fun measureMathHeight(webView: WebView, onMeasured: (Int) -> Unit) {
    webView.evaluateJavascript(
        """(function() {
            var node = document.getElementById('math');
            if (!node) return 0;
            var rect = node.getBoundingClientRect();
            var bodyStyle = window.getComputedStyle(document.body);
            var padTop = parseFloat(bodyStyle.paddingTop || '0') || 0;
            var padBottom = parseFloat(bodyStyle.paddingBottom || '0') || 0;
            return Math.ceil(rect.height + padTop + padBottom);
        })()"""
    ) { heightStr ->
        val h = heightStr
            ?.removePrefix("\"")
            ?.removeSuffix("\"")
            ?.toFloatOrNull()
        if (h != null && h > 0f) {
            onMeasured((h * webView.context.resources.displayMetrics.density).toInt())
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createMathDocumentWebView(context: android.content.Context): MathWebView {
    return createMathWebView(context).apply {
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = android.view.View.OVER_SCROLL_NEVER
        settings.apply {
            loadWithOverviewMode = false
            useWideViewPort = false
        }
    }
}

private fun measureDocumentHeight(webView: WebView, onMeasured: (Int) -> Unit) {
    webView.evaluateJavascript(
        """(function() {
            var documentNode = document.querySelector('.markdown-document');
            if (!documentNode) return 0;
            var rect = documentNode.getBoundingClientRect();
            var bodyStyle = window.getComputedStyle(document.body);
            var padTop = parseFloat(bodyStyle.paddingTop || '0') || 0;
            var padBottom = parseFloat(bodyStyle.paddingBottom || '0') || 0;
            return Math.ceil(rect.height + padTop + padBottom);
        })()"""
    ) { heightStr ->
        val h = heightStr
            ?.removePrefix("\"")
            ?.removeSuffix("\"")
            ?.toFloatOrNull()
        if (h != null && h > 0f) {
            onMeasured((h * webView.context.resources.displayMetrics.density).toInt())
        }
    }
}

private fun buildMarkdownMathDocumentHtml(
    content: List<MarkdownElement>,
    textColor: String,
    backgroundColor: String,
    mathBackgroundColor: String,
    codeBackgroundColor: String,
    tableBackgroundColor: String,
    tableHeaderColor: String,
    tableAlternateRowColor: String,
    outlineColor: String,
    linkColor: String,
    fontSizePx: Float,
    lineHeightPx: Float
): String {
    val bodyHtml = content.joinToString("\n") { element ->
        when (element) {
            is MarkdownElement.TextBlock -> markdownTextBlockToHtml(element.source)
            is MarkdownElement.CodeBlock -> buildString {
                append("<pre><code")
                element.language?.takeIf { it.isNotBlank() }?.let { language ->
                    append(" class=\"language-")
                    append(escapeHtmlAttribute(language))
                    append("\"")
                }
                append(">")
                append(escapeHtml(element.code))
                append("</code></pre>")
            }
            is MarkdownElement.Table -> markdownTableToHtml(element)
            is MarkdownElement.HorizontalRule -> "<hr>"
            is MarkdownElement.MathBlock -> {
                "<div class=\"math-display\">${escapeHtml(element.expression)}</div>"
            }
            is MarkdownElement.Blockquote -> {
                "<blockquote>${markdownTextBlockToHtml(element.source)}</blockquote>"
            }
        }
    }

    return """
        <!DOCTYPE html>
        <html>
        <head>
        <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0">
        <link rel="stylesheet" href="https://cdn.jsdelivr.net/npm/katex@0.16.9/dist/katex.min.css">
        <style>
            * { box-sizing: border-box; }
            html, body {
                margin: 0;
                padding: 0;
                width: 100%;
                background: $backgroundColor;
                color: $textColor;
                overflow-x: hidden;
                overflow-y: hidden;
                font-family: -apple-system, BlinkMacSystemFont, 'Roboto', 'Noto Sans', sans-serif;
                font-size: ${fontSizePx}px;
                line-height: ${lineHeightPx / fontSizePx};
            }
            body { padding: 0; }
            .markdown-document { width: 100%; }
            p { margin: 0 0 10px; }
            p:last-child { margin-bottom: 0; }
            h1, h2, h3, h4 {
                margin: 14px 0 8px;
                line-height: 1.18;
                font-weight: 700;
            }
            h1 { font-size: 1.55em; }
            h2 { font-size: 1.35em; }
            h3 { font-size: 1.16em; }
            h4 { font-size: 1.02em; }
            ul, ol { margin: 0 0 10px 1.4em; padding: 0; }
            li { margin: 2px 0; }
            a { color: $linkColor; text-decoration: underline; }
            code {
                font-family: monospace;
                background: $codeBackgroundColor;
                border-radius: 5px;
                padding: 0.08em 0.35em;
            }
            pre {
                margin: 8px 0;
                padding: 12px;
                overflow-x: auto;
                background: $codeBackgroundColor;
                border-radius: 16px;
                white-space: pre;
            }
            pre code { background: transparent; padding: 0; }
            blockquote {
                margin: 6px 0;
                padding: 2px 0 2px 10px;
                border-left: 3px solid $linkColor;
            }
            hr {
                border: 0;
                border-top: 1px solid $outlineColor;
                margin: 12px 0;
            }
            .math-display {
                width: 100%;
                margin: 8px 0;
                padding: 8px 12px;
                border-radius: 16px;
                background: $mathBackgroundColor;
                overflow-x: auto;
                overflow-y: hidden;
                text-align: center;
                -webkit-overflow-scrolling: touch;
            }
            .math-display .katex-display {
                margin: 0;
                width: max-content;
                min-width: 100%;
            }
            .math-inline { white-space: nowrap; }
            .table-wrap {
                width: max-content;
                max-width: 100%;
                overflow-x: auto;
                margin: 8px 0;
                border-radius: 16px;
                background: $tableBackgroundColor;
                -webkit-overflow-scrolling: touch;
            }
            table {
                border-collapse: collapse;
                width: max-content;
                min-width: 100%;
                color: $textColor;
            }
            th, td {
                padding: 8px 12px;
                text-align: left;
                vertical-align: top;
                border-bottom: 1px solid $outlineColor;
                max-width: 360px;
                overflow-wrap: anywhere;
            }
            th { background: $tableHeaderColor; font-weight: 700; }
            tr:nth-child(even) td { background: $tableAlternateRowColor; }
            tr:last-child td { border-bottom: 0; }
        </style>
        </head>
        <body>
        <main class="markdown-document">
        $bodyHtml
        </main>
        <script src="https://cdn.jsdelivr.net/npm/katex@0.16.9/dist/katex.min.js"></script>
        <script>
            function renderMathNode(node, displayMode) {
                var tex = node.textContent;
                try {
                    katex.render(tex, node, {
                        displayMode: displayMode,
                        throwOnError: false,
                        errorColor: "inherit",
                        trust: true,
                        strict: false
                    });
                } catch (e) {
                    node.textContent = tex;
                }
            }
            document.querySelectorAll('.math-display').forEach(function(node) {
                renderMathNode(node, true);
            });
            document.querySelectorAll('.math-inline').forEach(function(node) {
                renderMathNode(node, false);
            });
        </script>
        </body>
        </html>
    """.trimIndent()
}

private fun markdownTableToHtml(table: MarkdownElement.Table): String {
    val numCols = maxOf(
        table.headers.size,
        table.alignments.size,
        table.rows.maxOfOrNull { it.size } ?: 0
    )
    if (numCols == 0) return ""

    return buildString {
        append("<div class=\"table-wrap\"><table><thead><tr>")
        repeat(numCols) { index ->
            append("<th style=\"text-align:")
            append(tableCssTextAlign(table.alignments.getOrElse(index) { TableAlignment.LEFT }))
            append("\">")
            append(markdownInlineToHtml(table.headers.getOrElse(index) { "" }))
            append("</th>")
        }
        append("</tr></thead><tbody>")
        table.rows.forEach { row ->
            append("<tr>")
            repeat(numCols) { index ->
                append("<td style=\"text-align:")
                append(tableCssTextAlign(table.alignments.getOrElse(index) { TableAlignment.LEFT }))
                append("\">")
                append(markdownInlineToHtml(row.getOrElse(index) { "" }.toTableCellText()))
                append("</td>")
            }
            append("</tr>")
        }
        append("</tbody></table></div>")
    }
}

private fun markdownTextBlockToHtml(source: String): String {
    val html = StringBuilder()
    val paragraph = mutableListOf<String>()
    var listTag: String? = null

    fun flushParagraph() {
        if (paragraph.isNotEmpty()) {
            html.append("<p>")
            html.append(paragraph.joinToString("<br>") { markdownInlineToHtml(it.trim()) })
            html.append("</p>")
            paragraph.clear()
        }
    }

    fun closeList() {
        listTag?.let { html.append("</").append(it).append(">") }
        listTag = null
    }

    fun ensureList(tag: String) {
        flushParagraph()
        if (listTag != tag) {
            closeList()
            html.append("<").append(tag).append(">")
            listTag = tag
        }
    }

    source.lines().forEach { line ->
        val trimmed = line.trim()
        when {
            trimmed.isBlank() -> {
                flushParagraph()
                closeList()
            }
            headingPattern.matches(trimmed) -> {
                flushParagraph()
                closeList()
                val (marks, title) = headingPattern.matchEntire(trimmed)!!.destructured
                html.append("<h${marks.length}>").append(markdownInlineToHtml(title)).append("</h${marks.length}>")
            }
            htmlBulletListItemPattern.matches(trimmed) -> {
                ensureList("ul")
                val item = htmlBulletListItemPattern.find(trimmed)?.groupValues?.getOrNull(1).orEmpty()
                    .replace(taskItemPattern) { if (it.groupValues[1] == " ") "☐ " else "☑ " }
                html.append(listItemTag(line)).append(markdownInlineToHtml(item)).append("</li>")
            }
            htmlNumberedListItemPattern.matches(trimmed) -> {
                ensureList("ol")
                val item = htmlNumberedListItemPattern.find(trimmed)?.groupValues?.getOrNull(1).orEmpty()
                html.append(listItemTag(line)).append(markdownInlineToHtml(item)).append("</li>")
            }
            else -> {
                closeList()
                paragraph.add(line)
            }
        }
    }

    flushParagraph()
    closeList()
    return html.toString()
}

private fun listItemTag(line: String): String {
    val level = nestedListLevel(line)
    return if (level == 0) "<li>" else "<li style=\"margin-left:${level}em\">"
}

private fun markdownInlineToHtml(text: String): String {
    val output = StringBuilder()
    var currentIndex = 0
    inlineMarkdownPattern.findAll(text).forEach { match ->
        if (match.range.first > currentIndex) {
            output.append(escapeHtml(text.substring(currentIndex, match.range.first)))
        }

        val fullMatch = match.value
        when {
            match.groupValues[2].isNotEmpty() -> {
                output.append("<strong>")
                output.append(markdownInlineToHtml(match.groupValues[2]))
                output.append("</strong>")
            }
            match.groupValues.getOrNull(4)?.isNotEmpty() == true -> {
                output.append("<em>")
                output.append(markdownInlineToHtml(match.groupValues[4]))
                output.append("</em>")
            }
            match.groupValues.getOrNull(5)?.isNotEmpty() == true -> {
                output.append("<code>")
                output.append(escapeHtml(match.groupValues[5]))
                output.append("</code>")
            }
            match.groupValues.getOrNull(6)?.isNotEmpty() == true -> {
                val href = sanitizeHtmlHref(match.groupValues[7])
                output.append("<a href=\"")
                output.append(escapeHtmlAttribute(href))
                output.append("\">")
                output.append(markdownInlineToHtml(match.groupValues[6]))
                output.append("</a>")
            }
            match.groupValues[11].isNotEmpty() -> {
                output.append("<s>")
                output.append(markdownInlineToHtml(match.groupValues[11]))
                output.append("</s>")
            }
            match.groupValues[12].isNotEmpty() -> {
                output.append("<a href=\"")
                output.append(escapeHtmlAttribute(sanitizeHtmlHref(match.groupValues[12])))
                output.append("\">")
                output.append(escapeHtml(match.groupValues[12]))
                output.append("</a>")
            }
            match.groupValues[13].isNotEmpty() -> output.append(escapeHtml(match.groupValues[13]))
            match.groupValues.getOrNull(8)?.isNotEmpty() == true -> {
                output.append("<span class=\"math-inline\">")
                output.append(escapeHtml(match.groupValues[8]))
                output.append("</span>")
            }
            match.groupValues.getOrNull(9)?.isNotEmpty() == true && looksLikeInlineMath(match.groupValues[9]) -> {
                output.append("<span class=\"math-inline\">")
                output.append(escapeHtml(match.groupValues[9]))
                output.append("</span>")
            }
            match.groupValues.getOrNull(10)?.isNotEmpty() == true -> {
                output.append("<span class=\"citation\">")
                output.append(escapeHtml(match.groupValues[10]))
                output.append("</span>")
            }
            else -> output.append(escapeHtml(fullMatch))
        }
        currentIndex = match.range.last + 1
    }

    if (currentIndex < text.length) {
        output.append(escapeHtml(text.substring(currentIndex)))
    }
    return output.toString()
}

private fun tableCssTextAlign(alignment: TableAlignment): String {
    return when (alignment) {
        TableAlignment.LEFT -> "left"
        TableAlignment.CENTER -> "center"
        TableAlignment.RIGHT -> "right"
    }
}

private fun sanitizeHtmlHref(url: String): String {
    val trimmed = url.trim()
    return if (
        trimmed.startsWith("https://") ||
        trimmed.startsWith("http://") ||
        trimmed.startsWith("mailto:")
    ) {
        trimmed
    } else {
        "#"
    }
}

private fun escapeHtml(value: String): String {
    return value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}

private fun escapeHtmlAttribute(value: String): String {
    return escapeHtml(value).replace("\"", "&quot;")
}

private fun estimateMarkdownDocumentHeightPx(
    content: List<MarkdownElement>,
    density: androidx.compose.ui.unit.Density
): Int {
    val heightDp = content.fold(0.dp) { total, element ->
        total + when (element) {
            is MarkdownElement.TextBlock -> ((element.source.lines().size + 1) * 24).dp
            is MarkdownElement.CodeBlock -> maxOf(56.dp, (element.code.lines().size * 20 + 24).dp)
            is MarkdownElement.Table -> ((element.rows.size + 1) * 42).dp + 16.dp
            is MarkdownElement.HorizontalRule -> 25.dp
            is MarkdownElement.MathBlock -> estimateMathBlockHeightDp(element.expression)
            is MarkdownElement.Blockquote -> maxOf(32.dp, (element.source.lines().size * 24).dp)
        }
    }
    return with(density) { (heightDp + 24.dp).roundToPx() }
}

private fun estimateMathBlockHeightDp(expression: String): androidx.compose.ui.unit.Dp {
    return when {
        expression.contains("\\begin{align") || expression.contains("\\begin{gather") -> 84.dp
        expression.contains("\\begin{") -> 96.dp
        expression.contains("\\frac") || expression.contains("\\dfrac") -> 68.dp
        expression.contains("\\sum") || expression.contains("\\int") || expression.contains("\\prod") -> 58.dp
        expression.contains("\\sqrt") || expression.contains("\\binom") -> 52.dp
        expression.contains('\n') -> 72.dp
        else -> 44.dp
    }
}

internal fun buildMathHtml(
    expression: String,
    fgColor: String,
    isDisplay: Boolean,
    fontSizePx: Float,
    fontScale: Float,
    horizontalPaddingPx: Int,
    verticalPaddingPx: Int
): String {
    val escaped = escapeForScript(expression)

    return """
        <!DOCTYPE html>
        <html><head>
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <link rel="stylesheet" href="https://cdn.jsdelivr.net/npm/katex@0.16.9/dist/katex.min.css">
        <style>
            * { margin: 0; padding: 0; box-sizing: border-box; }
            html, body { width: 100%; ${if (!isDisplay) "height: 100%;" else ""} }
            body {
                background: transparent;
                color: $fgColor;
                font-size: ${fontSizePx}px;
                padding: ${verticalPaddingPx}px ${horizontalPaddingPx}px;
                overflow-x: ${if (isDisplay) "auto" else "hidden"};
                overflow-y: hidden;
                -webkit-overflow-scrolling: touch;
                display: flex;
                ${if (isDisplay) "text-align: center; min-height: 100vh; flex-direction: column; justify-content: center;" else "align-items: flex-end;"}
            }
            body, .katex {
                color: $fgColor;
                font-family: -apple-system, BlinkMacSystemFont, 'Roboto', 'Noto Sans', sans-serif;
            }
            .katex { font-size: ${fontScale}em; }
            .katex-display {
                margin: 0;
                overflow: visible;
                white-space: nowrap;
                ${if (isDisplay) "width: max-content; min-width: 100%;" else ""}
            }
            #math {
                opacity: 0;
                transition: opacity 150ms linear;
                display: ${if (isDisplay) "block" else "inline-block"};
                width: ${if (isDisplay) "max-content" else "auto"};
                min-width: ${if (isDisplay) "100%" else "0"};
                ${if (isDisplay) "text-align: center;" else "align-self: flex-end;"}
            }
        </style>
        </head><body>
        <div id="math"></div>
        <script src="https://cdn.jsdelivr.net/npm/katex@0.16.9/dist/katex.min.js"></script>
        <script>
            try {
                katex.render("$escaped", document.getElementById('math'), {
                    displayMode: $isDisplay,
                    throwOnError: false,
                    errorColor: "inherit",
                    trust: true,
                    strict: false
                });
            } catch(e) {
                document.getElementById('math').textContent = "$escaped";
            }
            $SHOW_MATH_WHEN_COMPLETE
        </script>
        </body></html>
    """.trimIndent()
}

/**
 * Shows the equation in one go. Its letters come from separate font files, and the ones that
 * loaded last left holes in the equation until they arrived. The timer is only a safety net.
 */
private const val SHOW_MATH_WHEN_COMPLETE = """
            (function() {
                var math = document.getElementById('math');
                function show() { math.style.opacity = 1; }
                math.offsetHeight; // Lays the text out, which starts loading its fonts.
                document.fonts.ready.then(show);
                setTimeout(show, 3000);
            })();"""

/** Makes [value] safe inside a double-quoted string in a script tag. */
private fun escapeForScript(value: String): String = value
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")
    .replace("\n", "\\n")
    .replace("\r", "")
    .replace("</", "<\\/")

private fun buildInlineMathHtml(
    expression: String,
    fgColor: String,
    fontSizePx: Float
): String {
    val escaped = escapeForScript(expression)

    return """
        <!DOCTYPE html>
        <html>
        <head>
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <link rel="stylesheet" href="https://cdn.jsdelivr.net/npm/katex@0.16.9/dist/katex.min.css">
        <style>
            html, body {
                margin: 0;
                padding: 0;
                background: transparent;
                overflow: hidden;
            }
            body {
                color: $fgColor;
                font-size: ${fontSizePx}px;
                display: inline-block;
            }
            body, .katex {
                color: $fgColor;
                font-family: -apple-system, BlinkMacSystemFont, 'Roboto', 'Noto Sans', sans-serif;
            }
            .katex {
                font-size: 1em;
                line-height: 1;
            }
            #math {
                opacity: 0;
                transition: opacity 150ms linear;
                display: inline-block;
                white-space: nowrap;
            }
        </style>
        </head>
        <body>
        <span id="math"></span>
        <script src="https://cdn.jsdelivr.net/npm/katex@0.16.9/dist/katex.min.js"></script>
        <script>
            try {
                katex.render("$escaped", document.getElementById('math'), {
                    displayMode: false,
                    throwOnError: false,
                    errorColor: "inherit",
                    trust: true,
                    strict: false
                });
            } catch (e) {
                document.getElementById('math').textContent = "$escaped";
            }
            $SHOW_MATH_WHEN_COMPLETE
        </script>
        </body>
        </html>
    """.trimIndent()
}

/**
 * Renders a markdown table with M3 Expressive styling.
 */
@Composable
private fun TableView(
    headers: List<String>,
    rows: List<List<String>>,
    alignments: List<TableAlignment>,
    baseColor: Color = Color.Unspecified,
    codeColor: Color = Color.Unspecified,
    linkColor: Color = Color.Unspecified,
    bodyTextStyle: TextStyle = MaterialTheme.typography.bodyMedium
) {
    val outlineColor = MaterialTheme.colorScheme.outlineVariant
    val tableContainer = MaterialTheme.colorScheme.surfaceContainerLow
    val headerBackground = MaterialTheme.colorScheme.surfaceContainerHigh
    val alternateRowColor = MaterialTheme.colorScheme.surfaceContainer
    // M3E: 16dp outer container; the header strip is its own tonal container whose bottom
    // edge carries the 8dp inner radius (ExpressiveShapes.ContentBlockHeader, W8 theme C4).
    val tableShape = MarkdownBlockOuterShape
    val headerShape = ExpressiveShapes.ContentBlockHeader

    val numCols = maxOf(
        headers.size,
        alignments.size,
        rows.maxOfOrNull { it.size } ?: 0
    )
    if (numCols == 0) return

    val textMeasurer = rememberTextMeasurer()
    val bodyStyle = bodyTextStyle.copy(textAlign = TextAlign.Start)
    val headerStyle = bodyStyle.copy(fontWeight = FontWeight.Bold)
    val density = LocalDensity.current
    val horizontalCellPadding = 12.dp
    val verticalCellPadding = 8.dp

    // A streaming table grows cell by cell; only new cells are measured.
    val cellWidths = remember(density, bodyStyle) { HashMap<String, Int>() }
    val columnWidths = remember(headers, rows, density, headerStyle, bodyStyle) {
        val widths = IntArray(numCols)
        headers.forEachIndexed { index, header ->
            if (index < numCols) {
                widths[index] = maxOf(widths[index], textMeasurer.measure(header, headerStyle).size.width)
            }
        }
        rows.forEach { row ->
            row.forEachIndexed { index, cell ->
                if (index < numCols) {
                    widths[index] = maxOf(
                        widths[index],
                        cellWidths.getOrPut(cell) {
                            textMeasurer.measure(cell.toTableCellText(), bodyStyle).size.width
                        }
                    )
                }
            }
        }
        widths.map { width ->
            with(density) {
                (width.toDp() + horizontalCellPadding * 2).coerceIn(104.dp, 360.dp)
            }
        }
    }
    val tableWidth = columnWidths.fold(0.dp) { total, width -> total + width }
    val scrollState = rememberScrollState()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        val viewportWidth = minOf(maxWidth, tableWidth)

        TallSurface(
            modifier = Modifier.width(viewportWidth),
            shape = tableShape,
            color = tableContainer,
            border = BorderStroke(1.dp, outlineColor.copy(alpha = 0.62f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    // Edge fade over the clipped side so a wide table reads as scrollable.
                    .horizontalEdgeFade(scrollState, tableContainer)
                    .horizontalScroll(scrollState)
            ) {
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier.width(tableWidth)
                ) {
                    Row(
                        modifier = Modifier
                            .width(tableWidth)
                            .clip(headerShape)
                            .background(headerBackground)
                    ) {
                        repeat(numCols) { index ->
                            TableCell(
                                text = headers.getOrElse(index) { "" },
                                style = headerStyle.copy(
                                    textAlign = tableTextAlign(alignments.getOrElse(index) { TableAlignment.LEFT })
                                ),
                                width = columnWidths.getOrElse(index) { 104.dp },
                                horizontalPadding = horizontalCellPadding,
                                verticalPadding = verticalCellPadding,
                                baseColor = baseColor,
                                codeColor = codeColor,
                                linkColor = linkColor
                            )
                        }
                    }

                    // The header's rounded bottom edge separates it from the body; a 2dp
                    // breath instead of a hairline so the inner radius stays readable.
                    Spacer(
                        modifier = Modifier
                            .width(tableWidth)
                            .height(2.dp)
                    )

                    rows.forEachIndexed { rowIndex, row ->
                        val rowColor = if (rowIndex % 2 == 0) tableContainer else alternateRowColor
                        Row(
                            modifier = Modifier
                                .width(tableWidth)
                                .background(rowColor)
                        ) {
                            repeat(numCols) { colIndex ->
                                TableCell(
                                    text = row.getOrElse(colIndex) { "" },
                                    style = bodyStyle.copy(
                                        textAlign = tableTextAlign(
                                            alignments.getOrElse(colIndex) { TableAlignment.LEFT }
                                        )
                                    ),
                                    width = columnWidths.getOrElse(colIndex) { 104.dp },
                                    horizontalPadding = horizontalCellPadding,
                                    verticalPadding = verticalCellPadding,
                                    baseColor = baseColor,
                                    codeColor = codeColor,
                                    linkColor = linkColor
                                )
                            }
                        }
                        if (rowIndex < rows.lastIndex) {
                            Spacer(
                                modifier = Modifier
                                    .width(tableWidth)
                                    .height(1.dp)
                                    .background(outlineColor.copy(alpha = 0.44f))
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TableCell(
    text: String,
    style: TextStyle,
    width: androidx.compose.ui.unit.Dp,
    horizontalPadding: androidx.compose.ui.unit.Dp,
    verticalPadding: androidx.compose.ui.unit.Dp,
    baseColor: Color,
    codeColor: Color,
    linkColor: Color
) {
    val parsed = remember(text, baseColor, codeColor, linkColor) {
        val cellText = text.toTableCellText()
        parseInlineMarkdown(cellText, baseColor, codeColor, linkColor)
    }
    MarkdownInlineText(
        content = parsed,
        style = style,
        modifier = Modifier
            .width(width)
            .heightIn(min = 40.dp)
            .padding(horizontal = horizontalPadding, vertical = verticalPadding),
        softWrap = true
    )
}

private fun tableTextAlign(alignment: TableAlignment): androidx.compose.ui.text.style.TextAlign {
    return when (alignment) {
        TableAlignment.LEFT -> androidx.compose.ui.text.style.TextAlign.Start
        TableAlignment.CENTER -> androidx.compose.ui.text.style.TextAlign.Center
        TableAlignment.RIGHT -> androidx.compose.ui.text.style.TextAlign.End
    }
}

/**
 * Parse markdown string into a list of MarkdownElements.
 */
internal fun parseMarkdown(
    markdown: String,
    baseColor: Color,
    codeColor: Color,
    linkColor: Color,
    isStreaming: Boolean = false
): List<MarkdownElement> {
    val elements = mutableListOf<MarkdownElement>()

    // Combined pattern for code blocks AND display math blocks (hoisted to top-level `blockPattern`).
    var lastIndex = 0

    blockPattern.findAll(markdown).forEach { match ->
        // Add text before this block (with table detection)
        if (match.range.first > lastIndex) {
            val textBefore = markdown.substring(lastIndex, match.range.first)
            if (textBefore.isNotBlank()) {
                elements.addAll(parseTextWithTables(textBefore, baseColor, codeColor, linkColor))
            }
        }

        when {
            // Code block
            match.value.startsWith("```") -> {
                val language = codeFenceLanguage(match.groupValues[1])
                val code = match.groupValues[2].trimEnd()
                elements.add(MarkdownElement.CodeBlock(code, language))
            }
            // Display math $$...$$
            match.value.startsWith("\$\$") -> {
                elements.add(MarkdownElement.MathBlock(match.groupValues[3].trim(), isDisplay = true))
            }
            // Display math \[...\]
            match.value.startsWith("\\[") -> {
                elements.add(MarkdownElement.MathBlock(match.groupValues[4].trim(), isDisplay = true))
            }
            // LaTeX environment \begin{...}...\end{...}
            match.value.startsWith("\\begin") -> {
                val env = match.groupValues[5]
                val content = match.groupValues[6].trim()
                elements.add(MarkdownElement.MathBlock(
                    "\\begin{$env}\n$content\n\\end{$env}",
                    isDisplay = true
                ))
            }
        }

        lastIndex = match.range.last + 1
    }

    // Add remaining text after last block (with table detection)
    if (lastIndex < markdown.length) {
        val remainingText = markdown.substring(lastIndex)
        if (remainingText.isNotBlank()) {
            // Check for unclosed code block (streaming — opening ``` without closing)
            val unclosedCodeMatch = unclosedCodeFencePattern.find(remainingText)
            // Check for unclosed display math (streaming — an opener without its end). Only
            // while streaming: in a finished reply an unpaired line-start "$$" is literal text,
            // and treating it as math swallowed everything after it into one unwrapped,
            // horizontally scrolling equation line, so the rest of the reply looked cut off.
            val unclosedMathMatch = if (isStreaming) unclosedMathPattern.find(remainingText) else null
            val codeOpensFirst = unclosedCodeMatch != null &&
                (unclosedMathMatch == null || unclosedCodeMatch.range.first < unclosedMathMatch.range.first)

            when {
                unclosedCodeMatch != null && codeOpensFirst -> {
                    val textBefore = remainingText.substring(0, unclosedCodeMatch.range.first)
                    if (textBefore.isNotBlank()) {
                        elements.addAll(parseTextWithTables(textBefore, baseColor, codeColor, linkColor))
                    }
                    val afterFence = remainingText.substring(unclosedCodeMatch.range.last + 1)
                    val language = codeFenceLanguage(unclosedCodeMatch.groupValues[2])
                    elements.add(MarkdownElement.CodeBlock(afterFence.trimEnd(), language))
                }
                unclosedMathMatch != null -> {
                    val textBefore = remainingText.substring(0, unclosedMathMatch.range.first)
                    if (textBefore.isNotBlank()) {
                        elements.addAll(parseTextWithTables(textBefore, baseColor, codeColor, linkColor))
                    }
                    val afterDelimiter = remainingText.substring(unclosedMathMatch.range.last + 1)
                    val written = afterDelimiter.trimEnd().replace(halfMathEndPattern, "").trimEnd()
                    val env = unclosedMathMatch.groupValues[1]
                    // No box before the equation has its first character.
                    if (written.isNotBlank()) {
                        elements.add(
                            MarkdownElement.MathBlock(
                                if (env.isEmpty()) written else "\\begin{$env}\n${written.trim()}\n\\end{$env}",
                                isDisplay = true
                            )
                        )
                    }
                }
                else -> {
                    elements.addAll(parseTextWithTables(remainingText, baseColor, codeColor, linkColor, isStreaming))
                }
            }
        }
    }

    return elements
}

/** Language of a fence's info string: "c++" stays whole, "tsx title=App.tsx" is "tsx". */
private fun codeFenceLanguage(info: String): String? =
    info.trim().substringBefore(' ').ifEmpty { null }

/**
 * [text] of a reply that is still being written, with its last line made whole: formatting whose
 * second half has not arrived is closed early, and a marker without text yet is left out. The
 * symbols used to flash on screen ("**Not", "[docs](https://", "$c") and vanish a moment later.
 */
internal fun completeOpenMarkup(text: String): String {
    val start = text.lastIndexOf('\n') + 1
    var line = text.substring(start)
    // Finished formatting is blanked out, so whatever marker is left has no end yet.
    var masked = inlineMarkdownPattern.replace(line) { "\u0000".repeat(it.value.length) }
        .trimEnd('*', '_', '~', '`', '\\', '[', '$', ' ')
    line = line.take(masked.length)
    if (loneMarkerPattern.matches(line)) return text.substring(0, start)

    openLinkPattern.find(masked)?.let { link ->
        val label = link.groups[1]!!.range
        if (line[label.first].isLetter() || masked[label.first] == '\u0000') {
            line = line.take(link.range.first) + line.substring(label)
            masked = masked.take(link.range.first) + masked.substring(label)
        }
    }

    // Code and math come last: nothing inside them is formatting.
    var end = line.length
    val code = masked.indexOf('`')
    val math = masked.indexOf("\\(")
    val dollar = openDollarMathPattern.find(masked)?.range?.first
    when {
        code >= 0 -> {
            end = code
            line += "`"
        }
        math >= 0 -> {
            end = math
            line = if (line.length > math + 2) "$line\\)" else line.take(math).trimEnd()
        }
        dollar != null && looksLikeInlineMath(line.substring(dollar + 1)) -> {
            end = dollar
            line += "$"
        }
    }
    val closers = openEmphasisPattern.findAll(masked)
        .filter { it.range.first < end }
        .map { it.value }
        .distinct()
        .toList()
        .asReversed()
    return text.substring(0, start) + line + closers.joinToString("")
}

/**
 * Parses a text segment for tables, splitting into text blocks and table elements.
 */
private fun parseTextWithTables(
    text: String,
    baseColor: Color,
    codeColor: Color,
    linkColor: Color,
    isStreaming: Boolean = false
): List<MarkdownElement> {
    val elements = mutableListOf<MarkdownElement>()
    val lines = (if (isStreaming) completeOpenMarkup(text) else text).lines()
    var i = 0
    val textBuffer = mutableListOf<String>()

    fun flushTextBuffer() {
        if (textBuffer.isNotEmpty()) {
            // Blank lines next to a table, code block or quote only separate the two in Markdown;
            // the block brings its own spacing. Kept, they drew an empty line above every block.
            // The one after a heading goes too: it pushed the text away from its own heading.
            val paragraph = mutableListOf<String>()
            fun flushParagraph() {
                if (paragraph.isEmpty()) return
                val source = paragraph.joinToString("\n")
                val content = parseInlineMarkdown(source, baseColor, codeColor, linkColor)
                if (content.text.isNotEmpty()) elements.add(MarkdownElement.TextBlock(source, content))
                paragraph.clear()
            }
            for (line in textBuffer) {
                if (line.isNotBlank()) {
                    paragraph += line
                } else if (paragraph.isNotEmpty() && !headingPattern.matches(paragraph.last().trimStart())) {
                    flushParagraph()
                }
            }
            flushParagraph()
            textBuffer.clear()
        }
    }

    while (i < lines.size) {
        val trimmedLine = lines[i].trim()

        // Detect horizontal rule (---, ***, ___)
        if (trimmedLine.matches(horizontalRulePattern)) {
            flushTextBuffer()
            elements.add(MarkdownElement.HorizontalRule)
            i++
            continue
        }

        // Detect blockquote (lines starting with >)
        if (trimmedLine.startsWith(">")) {
            flushTextBuffer()
            val quoteLines = mutableListOf<String>()
            while (i < lines.size) {
                val qLine = lines[i].trim()
                if (qLine.startsWith(">")) {
                    quoteLines.add(qLine.removePrefix(">").removePrefix(" "))
                    i++
                } else {
                    break
                }
            }
            val quoteText = quoteLines.joinToString("\n")
            if (quoteText.isNotBlank()) {
                elements.add(
                    MarkdownElement.Blockquote(
                        source = quoteText,
                        content = parseInlineMarkdown(quoteText, baseColor, codeColor, linkColor)
                    )
                )
            }
            continue
        }

        // Check if this line starts a table (has | and next line is separator)
        if (i + 1 < lines.size && isTableRow(lines[i]) && isTableSeparator(lines[i + 1])) {
            flushTextBuffer()

            val headers = parseTableRow(lines[i])
            val alignments = parseTableAlignments(lines[i + 1])
            val rows = mutableListOf<List<String>>()

            i += 2 // Skip header and separator
            while (i < lines.size) {
                // The row being written has no second cell yet; it still belongs to the table.
                val unfinishedRow = isStreaming && i == lines.lastIndex && lines[i].trimStart().startsWith("|")
                if (!unfinishedRow && !isTableRow(lines[i])) break
                parseTableRow(lines[i]).takeIf { it.isNotEmpty() }?.let(rows::add)
                i++
            }

            elements.add(MarkdownElement.Table(headers, rows, alignments))
        } else if (isStreaming && isUnfinishedTableStart(lines, i)) {
            break
        } else {
            val currentTrimmed = lines[i].trimStart()
            // Split merged numbered list items (e.g., "1. a,2. b" → separate lines)
            if (currentTrimmed.matches(numberedListItemPrefixPattern)) {
                lines[i].replace(mergedNumberedItemSplitPattern, ",\n")
                    .lines().forEach { textBuffer.add(it) }
            } else if (textBuffer.isNotEmpty() && currentTrimmed.isNotEmpty()
                && isListContinuation(currentTrimmed, textBuffer.last())) {
                // Join continuation line with the preceding list item
                val prev = textBuffer.removeAt(textBuffer.lastIndex)
                textBuffer.add("$prev $currentTrimmed")
            } else {
                textBuffer.add(lines[i])
            }
            i++
        }
    }

    flushTextBuffer()
    return elements
}

/**
 * True when the lines from [index] on can still become a table: a header row whose separator has
 * not arrived. Shown right away it flashed as "| Name | Price |" before turning into the table.
 */
private fun isUnfinishedTableStart(lines: List<String>, index: Int): Boolean {
    val header = lines[index].trim()
    if (!header.startsWith("|") || header.length > MAX_HELD_TABLE_HEADER) return false
    return when (lines.lastIndex - index) {
        0 -> true
        1 -> lines[index + 1].all { it in "|:- \t" }
        else -> false
    }
}

/** A longer line that starts with "|" is more likely text, and must not stay hidden. */
private const val MAX_HELD_TABLE_HEADER = 200

internal fun isTableRow(line: String): Boolean {
    val trimmed = line.trim()
    return !trimmed.startsWith(">") && tableCells(trimmed).size >= 2
}

internal fun isTableSeparator(line: String): Boolean {
    val cells = tableCells(line)
    return cells.size >= 2 && cells.all { cell ->
        cell.trim().matches(tableSeparatorCellPattern)
    }
}

internal fun parseTableRow(line: String): List<String> {
    return tableCells(line).map { it.trim() }
}

private fun parseTableAlignments(line: String): List<TableAlignment> {
    return tableCells(line).map { cell ->
        val trimmed = cell.trim()
        when {
            trimmed.startsWith(":") && trimmed.endsWith(":") -> TableAlignment.CENTER
            trimmed.endsWith(":") -> TableAlignment.RIGHT
            else -> TableAlignment.LEFT
        }
    }
}

internal fun tableCells(line: String): List<String> {
    val trimmed = line.trim()
    if ('|' !in trimmed) return emptyList()

    val cells = mutableListOf<String>()
    val current = StringBuilder()
    var inCodeSpan = false
    var index = 0

    while (index < trimmed.length) {
        val char = trimmed[index]
        val next = trimmed.getOrNull(index + 1)
        when {
            char == '\\' && next == '|' -> {
                current.append('|')
                index += 2
            }
            char == '`' -> {
                inCodeSpan = !inCodeSpan
                current.append(char)
                index++
            }
            char == '|' && !inCodeSpan -> {
                cells.add(current.toString())
                current.clear()
                index++
            }
            else -> {
                current.append(char)
                index++
            }
        }
    }
    cells.add(current.toString())

    if (trimmed.startsWith("|") && cells.firstOrNull()?.isEmpty() == true) {
        cells.removeAt(0)
    }
    if (trimmed.endsWith("|") && cells.lastOrNull()?.isEmpty() == true) {
        cells.removeAt(cells.lastIndex)
    }

    return cells
}

private fun String.toTableCellText(): String {
    return replace(brTagPattern, "\n")
}

/**
 * Checks whether a non-list, non-header line should be joined to a preceding list item
 * as a continuation (e.g., a long list item that wraps across source lines).
 */
private fun isListContinuation(currentTrimmed: String, previousLine: String): Boolean {
    val prevTrimmed = previousLine.trimStart()
    val prevIsList = prevTrimmed.startsWith("- ") || prevTrimmed.startsWith("* ")
        || prevTrimmed.matches(numberedListItemPrefixPattern)
    val currentIsList = currentTrimmed.startsWith("- ") || currentTrimmed.startsWith("* ")
        || currentTrimmed.matches(numberedListItemPrefixPattern)
    val currentIsSpecial = currentTrimmed.startsWith("#") || currentTrimmed.matches(horizontalRulePattern)
    return prevIsList && !currentIsList && !currentIsSpecial
}

/**
 * Parse inline markdown formatting (bold, italic, code, links, headers, lists).
 */
private fun parseInlineMarkdown(
    text: String,
    baseColor: Color,
    codeColor: Color,
    linkColor: Color
): ParsedInlineContent {
    val inlineMath = mutableListOf<InlineMathContent>()

    val annotatedText = buildAnnotatedString {
        val lines = text.lines()

        lines.forEachIndexed { index, line ->
            val key = MarkdownCacheKey(line, baseColor.toArgb(), codeColor.toArgb(), linkColor.toArgb())
            val cached = inlineLineCache.get(key)
            if (cached != null) {
                append(cached)
            } else {
                val mathBefore = inlineMath.size
                val parsed = buildAnnotatedString {
                    parseLine(line, baseColor, codeColor, linkColor, inlineMath)
                }
                append(parsed)
                // Equations are numbered within their block, so those lines are parsed each time.
                if (inlineMath.size == mathBefore) inlineLineCache.put(key, parsed)
            }
            if (index < lines.size - 1) {
                append("\n")
            }
        }
    }

    return ParsedInlineContent(
        text = annotatedText,
        inlineMath = inlineMath
    )
}

/** Space in front of an item of a list inside a list; without it every level looked the same. */
private fun nestedListIndent(line: String): String = "    ".repeat(nestedListLevel(line))

private fun nestedListLevel(line: String): Int {
    val width = line.takeWhile(Char::isWhitespace).sumOf { if (it == '\t') 4L else 1L }
    return (width / 2).toInt().coerceAtMost(4)
}

/**
 * Parse a single line of markdown.
 */
private fun AnnotatedString.Builder.parseLine(
    line: String,
    baseColor: Color,
    codeColor: Color,
    linkColor: Color,
    inlineMath: MutableList<InlineMathContent>
) {
    val trimmedLine = line.trimStart()

    // Handle headers. Sizes are relative so they follow the app's text-size setting, never drop
    // below the body text, and still fit the line height when a heading wraps.
    val heading = headingPattern.find(trimmedLine)
    if (heading != null) {
        val (size, weight) = when (heading.groupValues[1].length) {
            1 -> 1.375.em to FontWeight.Bold
            2 -> 1.25.em to FontWeight.Bold
            3 -> 1.125.em to FontWeight.SemiBold
            else -> 1.em to FontWeight.SemiBold
        }
        withStyle(SpanStyle(fontWeight = weight, fontSize = size, color = baseColor)) {
            parseInlineFormatting(heading.groupValues[2], baseColor, codeColor, linkColor, inlineMath)
        }
        return
    }

    // Handle bullet lists
    val bulletMatch = bulletListItemPattern.find(line)
    if (bulletMatch != null) {
        val item = bulletMatch.groupValues[1]
        val task = taskItemPattern.find(item)
        val marker = when (task?.groupValues?.get(1)) {
            null -> "•"
            " " -> "☐"
            else -> "☑"
        }
        append("${nestedListIndent(line)}  $marker ")
        parseInlineFormatting(item.removePrefix(task?.value.orEmpty()), baseColor, codeColor, linkColor, inlineMath)
        return
    }

    // Handle numbered lists
    val numberedMatch = numberedListItemPattern.find(line)
    if (numberedMatch != null) {
        append("${nestedListIndent(line)}  ${numberedMatch.groupValues[1]}. ")
        parseInlineFormatting(numberedMatch.groupValues[2], baseColor, codeColor, linkColor, inlineMath)
        return
    }

    // Regular text
    parseInlineFormatting(line, baseColor, codeColor, linkColor, inlineMath)
}

/**
 * Parse inline formatting (bold, italic, code, links) within text.
 */
private fun AnnotatedString.Builder.parseInlineFormatting(
    text: String,
    baseColor: Color,
    codeColor: Color,
    linkColor: Color,
    inlineMath: MutableList<InlineMathContent>
) {
    var currentIndex = 0

    // Combined pattern for all inline elements
    // Order matters: ** before *, __ before _, math before other $
    val matches = inlineMarkdownPattern.findAll(text).toList()

    if (matches.isEmpty()) {
        withStyle(SpanStyle(color = baseColor)) {
            append(text)
        }
        return
    }

    matches.forEach { match ->
        // Add text before match
        if (match.range.first > currentIndex) {
            withStyle(SpanStyle(color = baseColor)) {
                append(text.substring(currentIndex, match.range.first))
            }
        }

        val fullMatch = match.value

        when {
            // Bold (**text** or __text__). What it holds is formatted too: **`code`**, **[a](b)**.
            match.groupValues[2].isNotEmpty() -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = baseColor)) {
                    parseInlineFormatting(match.groupValues[2], baseColor, codeColor, linkColor, inlineMath)
                }
            }
            // Italic (*text* or _text_) - group 4
            match.groupValues.getOrNull(4)?.isNotEmpty() == true -> {
                val content = match.groupValues[4]
                // Emphasis renders as a weight step, never italic (banned app-wide).
                withStyle(SpanStyle(fontWeight = FontWeight.Medium, color = baseColor)) {
                    parseInlineFormatting(content, baseColor, codeColor, linkColor, inlineMath)
                }
            }
            // Inline code (`code`) - group 5
            match.groupValues.getOrNull(5)?.isNotEmpty() == true -> {
                val content = match.groupValues[5]
                withStyle(SpanStyle(
                    fontFamily = FontFamily.Monospace,
                    background = codeColor.copy(alpha = 0.15f),
                    color = codeColor
                )) {
                    append(" $content ")
                }
            }
            // Links [text](url) - groups 6 and 7
            match.groupValues.getOrNull(6)?.isNotEmpty() == true -> {
                val linkText = match.groupValues[6]
                val url = match.groupValues[7]
                pushStringAnnotation(tag = "URL", annotation = url)
                withStyle(SpanStyle(
                    color = linkColor,
                    textDecoration = TextDecoration.Underline
                )) {
                    parseInlineFormatting(linkText, linkColor, linkColor, linkColor, inlineMath)
                }
                pop()
            }
            // Struck through (~~text~~) - group 11
            match.groupValues[11].isNotEmpty() -> {
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    parseInlineFormatting(match.groupValues[11], baseColor, codeColor, linkColor, inlineMath)
                }
            }
            // Address without a label - group 12
            match.groupValues[12].isNotEmpty() -> {
                pushStringAnnotation(tag = "URL", annotation = match.groupValues[12])
                withStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)) {
                    append(match.groupValues[12])
                }
                pop()
            }
            // Escaped character (\*, \$) - group 13
            match.groupValues[13].isNotEmpty() -> {
                withStyle(SpanStyle(color = baseColor)) { append(match.groupValues[13]) }
            }
            // Inline math \(...\) - group 8
            match.groupValues.getOrNull(8)?.isNotEmpty() == true -> {
                val content = match.groupValues[8]
                // Keep inline math in the Text layout instead of replacing it with
                // InlineTextContent + WebView. Embedded AndroidViews can reserve
                // space but fail to paint while streaming/recomposing, which looks
                // like words vanished in the middle of a sentence.
                appendInlineMathFallback(content, baseColor, linkColor)
            }
            // Inline math $...$ - group 9
            match.groupValues.getOrNull(9)?.isNotEmpty() == true -> {
                val content = match.groupValues[9]
                if (looksLikeInlineMath(content)) {
                    appendInlineMathFallback(content, baseColor, linkColor)
                } else {
                    // Not math, render as literal $content$
                    withStyle(SpanStyle(color = baseColor)) {
                        append("\$${content}\$")
                    }
                }
            }
            // Citation pill [N] - group 10
            match.groupValues.getOrNull(10)?.isNotEmpty() == true -> {
                val citationNum = match.groupValues[10]
                withStyle(SpanStyle(
                    background = linkColor.copy(alpha = 0.15f),
                    color = linkColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )) {
                    append(" $citationNum ")
                }
            }
            else -> {
                // Fallback - just add the text
                withStyle(SpanStyle(color = baseColor)) {
                    append(fullMatch)
                }
            }
        }

        currentIndex = match.range.last + 1
    }

    // Add remaining text
    if (currentIndex < text.length) {
        withStyle(SpanStyle(color = baseColor)) {
            append(text.substring(currentIndex))
        }
    }
}

private fun AnnotatedString.Builder.appendInlineMathFallback(
    content: String,
    baseColor: Color,
    linkColor: Color
) {
    withStyle(SpanStyle(
        fontFamily = FontFamily.Monospace,
        background = linkColor.copy(alpha = 0.10f),
        color = baseColor
    )) {
        appendInlineMathExpression(content.trim())
    }
}

internal fun renderInlineMathForTesting(expression: String): AnnotatedString {
    return buildAnnotatedString {
        appendInlineMathExpression(expression.trim())
    }
}

private fun AnnotatedString.Builder.appendInlineMathExpression(expression: String) {
    var index = 0
    while (index < expression.length) {
        when (val char = expression[index]) {
            '\\' -> {
                val command = readLatexCommand(expression, index)
                index = appendLatexCommand(command.value, expression, command.nextIndex)
            }
            '^', '_' -> {
                val script = readMathScriptContent(expression, index + 1)
                if (script.value.isNotEmpty()) {
                    appendMathScript(script.value, superscript = char == '^')
                }
                index = script.nextIndex
            }
            '{', '}' -> index++
            '~' -> {
                append(' ')
                index++
            }
            else -> {
                append(char)
                index++
            }
        }
    }
}

private fun AnnotatedString.Builder.appendLatexCommand(
    command: String,
    expression: String,
    afterCommandIndex: Int
): Int {
    if (command in latexTextWrapperCommands && expression.getOrNull(afterCommandIndex) == '{') {
        val group = readBraceGroup(expression, afterCommandIndex)
        appendInlineMathExpression(group.value)
        return group.nextIndex
    }

    val replacement = latexSymbolReplacement(command)
    if (replacement != null) {
        append(replacement)
        return afterCommandIndex
    }

    append(command.removePrefix("\\"))
    return afterCommandIndex
}

private fun AnnotatedString.Builder.appendMathScript(content: String, superscript: Boolean) {
    withStyle(SpanStyle(
        baselineShift = if (superscript) BaselineShift.Superscript else BaselineShift.Subscript,
        fontSize = 0.82.em
    )) {
        appendInlineMathExpression(content)
    }
}

private data class LatexCommand(
    val value: String,
    val nextIndex: Int,
    val consumedUntil: Int
)

private data class MathToken(
    val value: String,
    val nextIndex: Int
)

private fun readLatexCommand(expression: String, startIndex: Int): LatexCommand {
    var index = startIndex + 1
    while (index < expression.length && expression[index].isLetter()) index++
    if (index == startIndex + 1 && index < expression.length) index++
    val command = expression.substring(startIndex, index)
    return LatexCommand(command, index, index)
}

private fun readMathScriptContent(expression: String, startIndex: Int): MathToken {
    if (startIndex >= expression.length) return MathToken("", startIndex)
    return when (expression[startIndex]) {
        '{' -> readBraceGroup(expression, startIndex)
        '\\' -> {
            val command = readLatexCommand(expression, startIndex)
            MathToken(command.value, command.consumedUntil)
        }
        else -> MathToken(expression[startIndex].toString(), startIndex + 1)
    }
}

private fun readBraceGroup(expression: String, openBraceIndex: Int): MathToken {
    var depth = 0
    var index = openBraceIndex
    while (index < expression.length) {
        when (expression[index]) {
            '{' -> depth++
            '}' -> {
                depth--
                if (depth == 0) {
                    return MathToken(
                        value = expression.substring(openBraceIndex + 1, index),
                        nextIndex = index + 1
                    )
                }
            }
        }
        index++
    }
    return MathToken(expression.substring(openBraceIndex + 1), expression.length)
}

private val latexTextWrapperCommands = setOf(
    "\\mathbb",
    "\\mathcal",
    "\\mathrm",
    "\\mathbf",
    "\\text",
    "\\textrm",
    "\\operatorname"
)

private fun latexSymbolReplacement(command: String): String? {
    return latexSymbolReplacements[command]
}

private val latexSymbolReplacements = mapOf(
    "\\rightarrow" to "→",
    "\\leftarrow" to "←",
    "\\Rightarrow" to "⇒",
    "\\Leftarrow" to "⇐",
    "\\Leftrightarrow" to "⇔",
    "\\subseteq" to "⊆",
    "\\supseteq" to "⊇",
    "\\operatorname" to "",
    "\\alpha" to "α",
    "\\beta" to "β",
    "\\gamma" to "γ",
    "\\delta" to "δ",
    "\\epsilon" to "ε",
    "\\zeta" to "ζ",
    "\\eta" to "η",
    "\\theta" to "θ",
    "\\iota" to "ι",
    "\\kappa" to "κ",
    "\\lambda" to "λ",
    "\\mu" to "μ",
    "\\nu" to "ν",
    "\\xi" to "ξ",
    "\\pi" to "π",
    "\\rho" to "ρ",
    "\\sigma" to "σ",
    "\\tau" to "τ",
    "\\upsilon" to "υ",
    "\\phi" to "φ",
    "\\chi" to "χ",
    "\\psi" to "ψ",
    "\\omega" to "ω",
    "\\Gamma" to "Γ",
    "\\Delta" to "Δ",
    "\\Theta" to "Θ",
    "\\Lambda" to "Λ",
    "\\Pi" to "Π",
    "\\Sigma" to "Σ",
    "\\Phi" to "Φ",
    "\\Psi" to "Ψ",
    "\\Omega" to "Ω",
    "\\times" to "×",
    "\\cdot" to "·",
    "\\div" to "÷",
    "\\pm" to "±",
    "\\mp" to "∓",
    "\\leq" to "≤",
    "\\geq" to "≥",
    "\\neq" to "≠",
    "\\le" to "≤",
    "\\ge" to "≥",
    "\\ne" to "≠",
    "\\approx" to "≈",
    "\\equiv" to "≡",
    "\\sim" to "∼",
    "\\propto" to "∝",
    "\\notin" to "∉",
    "\\in" to "∈",
    "\\subset" to "⊂",
    "\\supset" to "⊃",
    "\\cup" to "∪",
    "\\cap" to "∩",
    "\\forall" to "∀",
    "\\exists" to "∃",
    "\\infty" to "∞",
    "\\nabla" to "∇",
    "\\partial" to "∂",
    "\\to" to "→",
    "\\iff" to "⇔",
    "\\sqrt" to "√",
    "\\sum" to "∑",
    "\\prod" to "∏",
    "\\int" to "∫",
    "\\ldots" to "…",
    "\\cdots" to "⋯",
    "\\dots" to "…",
    "\\langle" to "⟨",
    "\\rangle" to "⟩"
)

private fun looksLikeInlineMath(content: String): Boolean {
    val trimmed = content.trim()
    if (trimmed.isEmpty()) return false
    if (trimmed.all { it.isDigit() || it == '.' || it == ',' }) return false

    val hasMathSyntax = trimmed.any { it in "\\^_{}=+-*/<>[]()" }
    val hasLatexCommand = latexCommandPattern.containsMatchIn(trimmed)
    val hasMathSymbol = trimmed.any { it in "≤≥≠≈∞∑∏√∫π÷×±" }
    val compactVariable = !trimmed.any { it.isWhitespace() } &&
        trimmed.length <= 3 &&
        trimmed.any { it.isLetter() }

    return hasMathSyntax || hasLatexCommand || hasMathSymbol || compactVariable
}

/**
 * Detect expressions that require 2D layout — these need KaTeX WebView.
 * Simple expressions (Greek letters, superscripts, basic operators) can
 * render as Unicode text for dramatically better performance.
 */
private fun needsKatexRendering(expression: String): Boolean {
    return katexComplexConstructs.any { expression.contains(it) }
}

/**
 * Render inline math expression as readable text using Unicode substitutions.
 * Avoids WebView overhead for simple inline expressions.
 */
private fun renderInlineMathText(expression: String): String {
    var result = expression.trim()

    // Strip LaTeX command wrappers
    result = result
        .replace("\\mathbb{", "").replace("\\mathcal{", "")
        .replace("\\mathrm{", "").replace("\\mathbf{", "")
        .replace("\\text{", "").replace("\\textrm{", "")
        .replace("\\operatorname{", "")

    // Common LaTeX symbols
    result = result
        .replace("\\alpha", "\u03B1").replace("\\beta", "\u03B2").replace("\\gamma", "\u03B3")
        .replace("\\delta", "\u03B4").replace("\\epsilon", "\u03B5").replace("\\zeta", "\u03B6")
        .replace("\\eta", "\u03B7").replace("\\theta", "\u03B8").replace("\\iota", "\u03B9")
        .replace("\\kappa", "\u03BA").replace("\\lambda", "\u03BB").replace("\\mu", "\u03BC")
        .replace("\\nu", "\u03BD").replace("\\xi", "\u03BE").replace("\\pi", "\u03C0")
        .replace("\\rho", "\u03C1").replace("\\sigma", "\u03C3").replace("\\tau", "\u03C4")
        .replace("\\upsilon", "\u03C5").replace("\\phi", "\u03C6").replace("\\chi", "\u03C7")
        .replace("\\psi", "\u03C8").replace("\\omega", "\u03C9")
        .replace("\\Gamma", "\u0393").replace("\\Delta", "\u0394").replace("\\Theta", "\u0398")
        .replace("\\Lambda", "\u039B").replace("\\Pi", "\u03A0").replace("\\Sigma", "\u03A3")
        .replace("\\Phi", "\u03A6").replace("\\Psi", "\u03A8").replace("\\Omega", "\u03A9")

    // Operators and relations
    result = result
        .replace("\\times", "\u00D7").replace("\\cdot", "\u00B7").replace("\\div", "\u00F7")
        .replace("\\pm", "\u00B1").replace("\\mp", "\u2213")
        .replace("\\leq", "\u2264").replace("\\geq", "\u2265").replace("\\neq", "\u2260")
        .replace("\\le", "\u2264").replace("\\ge", "\u2265").replace("\\ne", "\u2260")
        .replace("\\approx", "\u2248").replace("\\equiv", "\u2261").replace("\\sim", "\u223C")
        .replace("\\propto", "\u221D")
        .replace("\\in", "\u2208").replace("\\notin", "\u2209")
        .replace("\\subset", "\u2282").replace("\\supset", "\u2283")
        .replace("\\subseteq", "\u2286").replace("\\supseteq", "\u2287")
        .replace("\\cup", "\u222A").replace("\\cap", "\u2229")
        .replace("\\forall", "\u2200").replace("\\exists", "\u2203")
        .replace("\\infty", "\u221E").replace("\\nabla", "\u2207").replace("\\partial", "\u2202")
        .replace("\\to", "\u2192").replace("\\rightarrow", "\u2192").replace("\\leftarrow", "\u2190")
        .replace("\\Rightarrow", "\u21D2").replace("\\Leftarrow", "\u21D0")
        .replace("\\iff", "\u21D4").replace("\\Leftrightarrow", "\u21D4")
        .replace("\\sqrt", "\u221A").replace("\\sum", "\u2211").replace("\\prod", "\u220F")
        .replace("\\int", "\u222B")
        .replace("\\ldots", "\u2026").replace("\\cdots", "\u22EF").replace("\\dots", "\u2026")
        .replace("\\langle", "\u27E8").replace("\\rangle", "\u27E9")

    // Superscripts and subscripts
    val superscriptMap = mapOf(
        '0' to '\u2070', '1' to '\u00B9', '2' to '\u00B2', '3' to '\u00B3',
        '4' to '\u2074', '5' to '\u2075', '6' to '\u2076', '7' to '\u2077',
        '8' to '\u2078', '9' to '\u2079', '+' to '\u207A', '-' to '\u207B',
        'n' to '\u207F', 'i' to '\u2071'
    )
    val subscriptMap = mapOf(
        '0' to '\u2080', '1' to '\u2081', '2' to '\u2082', '3' to '\u2083',
        '4' to '\u2084', '5' to '\u2085', '6' to '\u2086', '7' to '\u2087',
        '8' to '\u2088', '9' to '\u2089', '+' to '\u208A', '-' to '\u208B'
    )

    // Handle ^{...} and ^x
    result = Regex("""\^(?:\{([^}]*)\}|([\w]))""").replace(result) { m ->
        val content = m.groupValues[1].ifEmpty { m.groupValues[2] }
        content.map { superscriptMap[it] ?: it }.joinToString("")
    }

    // Handle _{...} and _x
    result = Regex("""_(?:\{([^}]*)\}|([\w]))""").replace(result) { m ->
        val content = m.groupValues[1].ifEmpty { m.groupValues[2] }
        content.map { subscriptMap[it] ?: it }.joinToString("")
    }

    // Clean up remaining braces and backslashes from unhandled commands
    result = Regex("""\\[a-zA-Z]+""").replace(result) { m ->
        m.value.removePrefix("\\")
    }
    result = result.replace("{", "").replace("}", "")

    return result
}

/**
 * Apply basic syntax highlighting to code.
 */
private fun highlightCode(
    code: String,
    language: String?,
    baseColor: Color,
    keywordColor: Color,
    stringColor: Color,
    commentColor: Color,
    numberColor: Color,
    lineCache: MutableMap<String, AnnotatedString>
): AnnotatedString {
    return buildAnnotatedString {
        val keywords = when (language?.lowercase()) {
            "kotlin", "kt" -> listOf(
                "fun", "val", "var", "class", "object", "interface", "enum", "data",
                "sealed", "abstract", "open", "private", "public", "protected", "internal",
                "override", "suspend", "inline", "infix", "operator", "tailrec",
                "if", "else", "when", "for", "while", "do", "return", "break", "continue",
                "try", "catch", "finally", "throw", "import", "package", "is", "as", "in",
                "null", "true", "false", "this", "super", "companion", "init", "by", "lazy"
            )
            "java" -> listOf(
                "public", "private", "protected", "static", "final", "abstract", "synchronized",
                "class", "interface", "enum", "extends", "implements", "new", "this", "super",
                "if", "else", "switch", "case", "default", "for", "while", "do", "break", "continue",
                "return", "try", "catch", "finally", "throw", "throws", "import", "package",
                "void", "int", "long", "double", "float", "boolean", "char", "byte", "short",
                "null", "true", "false", "instanceof"
            )
            "python", "py" -> listOf(
                "def", "class", "import", "from", "as", "if", "elif", "else", "for", "while",
                "try", "except", "finally", "with", "return", "yield", "break", "continue",
                "pass", "raise", "lambda", "and", "or", "not", "in", "is", "None", "True", "False",
                "self", "async", "await", "global", "nonlocal"
            )
            "javascript", "js", "typescript", "ts" -> listOf(
                "function", "const", "let", "var", "class", "extends", "new", "this", "super",
                "if", "else", "switch", "case", "default", "for", "while", "do", "break", "continue",
                "return", "try", "catch", "finally", "throw", "import", "export", "from", "as",
                "async", "await", "null", "undefined", "true", "false", "typeof", "instanceof",
                "interface", "type", "enum", "implements", "private", "public", "protected"
            )
            "rust", "rs" -> listOf(
                "fn", "let", "mut", "const", "static", "struct", "enum", "trait", "impl", "type",
                "pub", "mod", "use", "crate", "self", "super", "as", "where",
                "if", "else", "match", "loop", "while", "for", "in", "break", "continue", "return",
                "async", "await", "move", "dyn", "ref", "true", "false", "Some", "None", "Ok", "Err"
            )
            "go", "golang" -> listOf(
                "func", "var", "const", "type", "struct", "interface", "map", "chan",
                "package", "import", "if", "else", "switch", "case", "default", "select",
                "for", "range", "break", "continue", "return", "go", "defer", "fallthrough",
                "true", "false", "nil", "iota", "make", "new", "append", "len", "cap"
            )
            "swift" -> listOf(
                "func", "let", "var", "class", "struct", "enum", "protocol", "extension",
                "import", "if", "else", "switch", "case", "default", "guard", "for", "while",
                "repeat", "break", "continue", "return", "throw", "try", "catch", "defer",
                "true", "false", "nil", "self", "super", "init", "deinit", "override",
                "private", "public", "internal", "fileprivate", "open", "static", "final"
            )
            "bash", "sh", "shell" -> listOf(
                "if", "then", "else", "elif", "fi", "for", "do", "done", "while", "until",
                "case", "esac", "function", "return", "exit", "break", "continue",
                "export", "local", "readonly", "declare", "typeset", "set", "unset",
                "true", "false", "in", "source"
            )
            else -> emptyList()
        }

        val lines = code.lines()
        lines.forEachIndexed { lineIndex, line ->
            fun highlight() = buildAnnotatedString {
                highlightLine(line, keywords, baseColor, keywordColor, stringColor, commentColor, numberColor, language)
            }
            if (lineIndex < lines.size - 1) {
                append(lineCache.getOrPut(line) { highlight() })
                append("\n")
            } else {
                // The last line may still be growing; caching it would keep every step of it.
                append(highlight())
            }
        }
    }
}

/**
 * Highlight a single line of code.
 */
private fun AnnotatedString.Builder.highlightLine(
    line: String,
    keywords: List<String>,
    baseColor: Color,
    keywordColor: Color,
    stringColor: Color,
    commentColor: Color,
    numberColor: Color,
    language: String?
) {
    val commentStart = when (language?.lowercase()) {
        "python", "py", "bash", "sh", "shell" -> "#"
        else -> "//"
    }

    // Check for comment
    val commentIndex = commentStartIndex(line, commentStart)
    val beforeComment = if (commentIndex >= 0) line.substring(0, commentIndex) else line
    val comment = if (commentIndex >= 0) line.substring(commentIndex) else ""

    // Highlight before comment
    highlightCodeSegment(beforeComment, keywords, baseColor, keywordColor, stringColor, numberColor)

    // Highlight comment
    if (comment.isNotEmpty()) {
        withStyle(SpanStyle(color = commentColor)) {
            append(comment)
        }
    }
}

/** Index where a comment starts, ignoring markers inside quotes ("https://..."), or -1. */
internal fun commentStartIndex(line: String, marker: String): Int {
    var quote: Char? = null
    var index = 0
    while (index < line.length) {
        val char = line[index]
        when {
            quote != null && char == '\\' -> index++
            quote != null -> if (char == quote) quote = null
            char == '"' || char == '\'' || char == '`' -> quote = char
            // "://" is an address, not a comment.
            line.startsWith(marker, index) && line.getOrNull(index - 1) != ':' -> return index
        }
        index++
    }
    // An apostrophe in plain text opens a "string" that never closes; fall back to the marker.
    return if (quote != null) line.indexOf(marker) else -1
}

/**
 * Highlight a segment of code (excluding comments).
 */
private fun AnnotatedString.Builder.highlightCodeSegment(
    segment: String,
    keywords: List<String>,
    baseColor: Color,
    keywordColor: Color,
    stringColor: Color,
    numberColor: Color
) {
    if (segment.isEmpty()) return

    codeTokenPattern.findAll(segment).forEach { match ->
        val token = match.value

        when {
            // String literal
            token.startsWith("\"") || token.startsWith("'") -> {
                withStyle(SpanStyle(color = stringColor)) {
                    append(token)
                }
            }
            // Number
            token.matches(codeNumberLiteralPattern) -> {
                withStyle(SpanStyle(color = numberColor)) {
                    append(token)
                }
            }
            // Keyword
            token in keywords -> {
                withStyle(SpanStyle(color = keywordColor, fontWeight = FontWeight.Medium)) {
                    append(token)
                }
            }
            // Other (base color)
            else -> {
                withStyle(SpanStyle(color = baseColor)) {
                    append(token)
                }
            }
        }
    }
}
