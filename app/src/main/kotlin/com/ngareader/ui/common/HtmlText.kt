package com.ngareader.ui.common

import com.ngareader.data.nga.NgaAcEmoticons
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Converts NGA post HTML/UBB into readable plain text and extracts image URLs.
 *
 * This is intentionally a small, dependency-free formatter. It never renders HTML
 * and never executes scripts; everything is reduced to text before reaching Compose.
 */
object HtmlText {

    private val brTag = Regex("(?i)<br\\s*/?>")
    private val blockCloseTag = Regex("(?i)</(p|div|li|blockquote|tr|h[1-6])\\s*>")
    private val blockOpenTag = Regex("(?i)<(p|div|li|blockquote|tr|h[1-6])(\\s[^>]*)?>")
    private val remainingTag = Regex("<[^>]*>")
    private val ubbImage = Regex("(?is)\\[img[^\\]]*\\].*?\\[/img\\]")
    private val ubbTag = Regex("(?i)\\[/?[a-z][^\\]]*\\]")
    private val entity = Regex("&(#[xX]?[0-9a-fA-F]+|[a-zA-Z]+);")
    private val htmlImage = Regex(
        "(?is)<img\\b[^>]*\\bsrc\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))[^>]*>",
    )
    private val ubbImageUrl = Regex("(?is)\\[img[^\\]]*\\]([^\\[]+?)\\[/img\\]")
    private val blankLines = Regex("\n[ \\t]*\n(?:[ \\t]*\n)+")
    private val trailingSpaces = Regex("[ \\t]+\n")

    /** Strips tags, decodes entities and normalises whitespace for Text(). */
    fun toReadableText(html: String): String {
        if (html.isBlank()) return ""

        var text = brTag.replace(html, "\n")
        text = blockCloseTag.replace(text, "\n\n")
        text = blockOpenTag.replace(text, "")
        // Image markup is shown in the image grid instead of leaking URLs into the body.
        text = ubbImage.replace(text, "")
        text = remainingTag.replace(text, "")
        text = ubbTag.replace(text, "")
        text = decodeEntities(text)

        text = text.replace("\r\n", "\n").replace('\r', '\n')
        text = text.replace('\u00A0', ' ')
        text = trailingSpaces.replace(text, "")
        text = blankLines.replace(text, "\n\n")
        return sanitizeForCompose(text).trim()
    }

    /**
     * Compose/Android text layout is unhappy with lone surrogates and most C0
     * control characters. NGA posts can contain either from malformed entities or
     * copy/paste; normalize them instead of letting one bad post break a page.
     */
    fun sanitizeForCompose(input: String): String {
        val output = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val c = input[i]
            when {
                c == '\n' || c == '\t' -> output.append(c)
                c.code < 0x20 || c.code == 0x7F -> output.append(' ')
                Character.isHighSurrogate(c) -> {
                    if (i + 1 < input.length && Character.isLowSurrogate(input[i + 1])) {
                        output.append(c).append(input[i + 1])
                        i++
                    } else {
                        output.append('\uFFFD')
                    }
                }
                Character.isLowSurrogate(c) -> output.append('\uFFFD')
                else -> output.append(c)
            }
            i++
        }
        return output.toString()
    }

    /** Never let a malformed post body crash Compose composition. */
    fun safeReadableText(html: String): String = try {
        toReadableText(html)
    } catch (_: Throwable) {
        sanitizeForCompose(
            html.replace(Regex("<[^>]*>"), " ")
                .replace(Regex("\\[[^\\]]*\\]"), " "),
        ).trim()
    }

    /** Decodes the common named and numeric HTML entities used by NGA posts. */
    fun decodeEntities(input: String): String {
        if (!input.contains('&')) return input
        return entity.replace(input) { match ->
            val body = match.groupValues[1]
            decodeEntity(body) ?: match.value
        }
    }

    private fun decodeEntity(body: String): String? {
        if (body.startsWith("#x", ignoreCase = true)) {
            return codePoint(body.substring(2), 16)
        }
        if (body.startsWith("#")) {
            return codePoint(body.substring(1), 10)
        }
        return when (body.lowercase()) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos" -> "'"
            "nbsp" -> " "
            "ensp" -> " "
            "emsp" -> " "
            "hellip" -> "…"
            "mdash" -> "—"
            "ndash" -> "–"
            "ldquo" -> "“"
            "rdquo" -> "”"
            "lsquo" -> "‘"
            "rsquo" -> "’"
            "middot" -> "·"
            "times" -> "×"
            else -> null
        }
    }

    private fun codePoint(raw: String, radix: Int): String? {
        val value = raw.toIntOrNull(radix) ?: return null
        if (value <= 0 || value > 0x10FFFF) return null
        return runCatching { String(Character.toChars(value)) }.getOrNull()
    }

    /**
     * Extracts image URLs from both `<img src>` and `[img]...[/img]` markup.
     * Callers should still combine this with the parser-provided image list.
     */
    fun imageUrls(html: String): List<String> {
        if (html.isBlank()) return emptyList()
        val urls = LinkedHashSet<String>()
        htmlImage.findAll(html).forEach { match ->
            val value = match.groupValues.drop(1).firstOrNull { it.isNotBlank() }
            if (!value.isNullOrBlank()) {
                val url = decodeEntities(value.trim())
                if (NgaAcEmoticons.fromImageUrl(url) == null) urls += url
            }
        }
        ubbImageUrl.findAll(html).forEach { match ->
            val value = match.groupValues[1].trim()
            if (value.isNotEmpty()) urls += decodeEntities(value)
        }
        return urls.toList()
    }

    /** The app's cleartext policy also applies to post images. */
    fun isRemoteImageUrl(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        return parsed.isHttps && parsed.username.isEmpty() && parsed.password.isEmpty()
    }
}
