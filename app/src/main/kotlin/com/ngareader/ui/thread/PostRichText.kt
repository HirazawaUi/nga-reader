package com.ngareader.ui.thread

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import com.ngareader.core.model.ThreadTarget
import com.ngareader.data.nga.NgaAcEmoticons
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

@Composable
internal fun PostRichText(
    source: String,
    tid: Long,
    onOpenReference: (ThreadTarget) -> Unit,
    onOpenAuthor: (Long, String) -> Unit,
    imageLoader: ImageLoader,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
) {
    if (source.isBlank()) return
    val plainText = remember(source) {
        source.takeUnless { it.any { char -> char == '<' || char == '[' || char == '&' } }
            ?.replace('\u00a0', ' ')
            ?.trim()
    }
    if (plainText != null) {
        Text(plainText, style = style)
        return
    }
    val document = remember(source) { PostMarkup.parse(source) }
    var expanded by remember(source) { mutableStateOf(emptySet<Element>()) }
    var failedEmoticons by remember(source) { mutableStateOf(emptySet<String>()) }
    val links = MaterialTheme.colorScheme.primary
    val quotes = MaterialTheme.colorScheme.onSurfaceVariant
    val codeBackground = MaterialTheme.colorScheme.surfaceContainerHighest
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val inlineContent = mutableMapOf<String, InlineTextContent>()
    val text = buildAnnotatedString {
        fun open(href: String) {
            val target = PostMarkup.target(href, tid)
            val author = PostMarkup.author(href)
            when {
                target != null -> onOpenReference(target)
                author != null -> onOpenAuthor(author, "")
                else -> PostMarkup.address(href)?.let { address ->
                    try {
                        uriHandler.openUri(address.toString())
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(context, "无法打开链接", Toast.LENGTH_SHORT).show()
                    } catch (_: IllegalArgumentException) {
                        Toast.makeText(context, "无法打开链接", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        val linkStyle = TextLinkStyles(SpanStyle(color = links, textDecoration = TextDecoration.Underline))
        var atLineStart = true
        fun write(value: String) {
            if (value.isEmpty()) return
            append(value)
            atLineStart = value.endsWith('\n')
        }
        fun writeEmoticon(emoticon: NgaAcEmoticons.Emoticon) {
            val label = "[表情：${emoticon.name}]"
            val url = emoticon.url
            if (url in failedEmoticons) {
                write(label)
                return
            }
            inlineContent.getOrPut(url) {
                InlineTextContent(Placeholder(46.sp, 40.sp, PlaceholderVerticalAlign.TextCenter)) {
                    AsyncImage(
                        model = url,
                        contentDescription = null,
                        imageLoader = imageLoader,
                        modifier = Modifier.fillMaxSize(),
                        onError = { failedEmoticons = failedEmoticons + url },
                    )
                }
            }
            appendInlineContent(url, label)
            atLineStart = false
        }
        fun draw(node: Node, inLink: Boolean = false, inCode: Boolean = false, depth: Int = 0) {
            if (depth > 80) return
            if (node is TextNode) {
                val value = node.wholeText.replace('\u00a0', ' ')
                if (value.isBlank() && length == 0) return
                var end = 0
                if (!inCode) {
                    for ((range, emoticon) in NgaAcEmoticons.findIn(value)) {
                        write(value.substring(end, range.first))
                        writeEmoticon(emoticon)
                        end = range.last + 1
                    }
                }
                write(value.substring(end))
                return
            }
            if (node !is Element) return
            fun children(link: Boolean = inLink, code: Boolean = inCode) {
                node.childNodes().forEach { draw(it, link, code, depth + 1) }
            }
            fun line() {
                if (!atLineStart) write("\n")
            }
            when (node.normalName()) {
                "strong", "b", "h1", "h2", "h3", "th" ->
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { children() }
                "i", "em" -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { children() }
                "u" -> withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { children() }
                "s", "del", "strike" -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { children() }
                "br" -> write("\n")
                "p", "div", "ul", "ol", "tr" -> { line(); children(); line() }
                "li" -> { line(); write("• "); children(); line() }
                "blockquote" -> {
                    line()
                    withStyle(SpanStyle(color = links)) { write("│ ") }
                    withStyle(SpanStyle(color = quotes)) { children() }
                    line()
                }
                "pre", "code" -> {
                    if (node.normalName() == "pre") line()
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground)) {
                        children(code = true)
                    }
                    if (node.normalName() == "pre") line()
                }
                "a" -> {
                    val href = node.attr("href").ifBlank {
                        if (node.hasAttr("data-nga-bare-link")) node.text() else ""
                    }
                    if (!inLink && (PostMarkup.address(href) != null || PostMarkup.target(href, tid) != null)) {
                        val hasLabel = node.text().isNotBlank() || (!inCode && node.select("img[src]").any {
                            NgaAcEmoticons.fromImageUrl(it.attr("src")) != null
                        })
                        withLink(LinkAnnotation.Clickable(href, linkStyle) { open(href) }) {
                            if (hasLabel) children(true)
                            else write(if (PostMarkup.target(href, tid) != null) "查看引用" else href)
                        }
                    } else children()
                }
                "nga-spoiler", "details" -> {
                    line()
                    val label = node.attr("title").ifBlank { node.selectFirst("summary")?.text().orEmpty() }
                    val spoilerTitle = PostMarkup.spoilerTitle(label)
                    val isOpen = node in expanded
                    if (inLink) write(spoilerTitle) else {
                        withLink(LinkAnnotation.Clickable(spoilerTitle, linkStyle) {
                            expanded = if (isOpen) expanded - node else expanded + node
                        }) { write(if (isOpen) "▾ $spoilerTitle" else "▸ $spoilerTitle") }
                    }
                    line()
                    if (isOpen) children()
                }
                "img" -> {
                    if (!inCode) NgaAcEmoticons.fromImageUrl(node.attr("src"))?.let(::writeEmoticon)
                }
                "summary" -> Unit
                else -> children()
            }
        }
        document.childNodes().forEach { draw(it) }
    }.trimRichText()
    if (text.isNotEmpty()) {
        // Let the text layout reserve the full height of each inline image.
        val textStyle = if (inlineContent.isEmpty()) style else style.copy(lineHeight = TextUnit.Unspecified)
        Text(text, style = textStyle, inlineContent = inlineContent)
    }
}

private fun AnnotatedString.trimRichText(): AnnotatedString {
    val start = indexOfFirst { !it.isWhitespace() }
    if (start < 0) return AnnotatedString("")
    return subSequence(start, indexOfLast { !it.isWhitespace() } + 1)
}
