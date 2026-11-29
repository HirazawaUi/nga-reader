package com.ngareader.ui.thread

import com.ngareader.core.model.ThreadTarget
import com.ngareader.data.auth.NgaHostPolicy
import com.ngareader.data.nga.PagePolicy
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

internal object PostMarkup {
    private val tags = Regex("""\[(/?)(b|i|u|s|del|quote|code|url|pid|tid|uid|collapse|list|\*|img|h|size|color)(?:=([^\]]{0,512}))?\]""", RegexOption.IGNORE_CASE)
    private val image = Regex("""\[img(?:=[^\]]*)?\].*?\[/img\]""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val code = Regex("""\[code(?:=[^\]]*)?\](.*?)\[/code\]""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    fun parse(source: String): Element {
        val html = buildString {
            var end = 0
            for (block in code.findAll(source)) {
                append(toHtml(source.substring(end, block.range.first)))
                append("<pre>")
                val text = Parser.unescapeEntities(block.groupValues[1], false)
                append(escapeAttribute(text))
                append("</pre>")
                end = block.range.last + 1
            }
            append(toHtml(source.substring(end)))
        }
        return Jsoup.parseBodyFragment(html).body().also {
            it.select("script, style, iframe, object, embed, noscript, template, svg, form").remove()
        }
    }

    private fun toHtml(source: String): String =
        tags.replace(image.replace(source, "")) { tag ->
            val name = tag.groupValues[2].lowercase()
            val argument = tag.groupValues[3].trim()
            val element = when (name) {
                "quote" -> "blockquote"
                "code" -> "pre"
                "collapse" -> "nga-spoiler"
                "list" -> "ul"
                "*" -> "li"
                "h" -> "strong"
                "size", "color" -> "span"
                "url", "pid", "tid", "uid" -> "a"
                else -> name
            }
            if (tag.groupValues[1].isNotEmpty()) {
                "</$element>"
            } else {
                val link = when (name) {
                    "pid" -> {
                        val values = argument.split(',')
                        val pid = values.getOrNull(0)?.trim()?.toLongOrNull()
                        val tid = values.getOrNull(1)?.trim()?.toLongOrNull()
                        val page = values.getOrNull(2)?.trim()?.toIntOrNull()
                        if (tid != null && tid > 0 && pid != null && pid >= 0) {
                            "https://bbs.nga.cn/read.php?tid=$tid&pid=$pid" + if (page != null && page > 0) "&page=$page" else ""
                        } else ""
                    }
                    "tid" -> argument.substringBefore(',').toLongOrNull()?.let { "https://bbs.nga.cn/read.php?tid=$it" }.orEmpty()
                    "uid" -> argument.toLongOrNull()?.let { "https://bbs.nga.cn/nuke.php?__lib=ucp&__act=get&uid=$it" }.orEmpty()
                    "url" -> argument
                    else -> ""
                }
                when {
                    link.isNotBlank() -> "<$element href=\"${escapeAttribute(link)}\">"
                    name == "url" -> "<a data-nga-bare-link>"
                    name == "collapse" -> "<$element title=\"${escapeAttribute(argument)}\">"
                    else -> "<$element>"
                }
            }
        }
    fun target(link: String, currentTid: Long): ThreadTarget? {
        if (link.startsWith("#pid")) {
            val pid = link.removePrefix("#pid").removeSuffix("Anchor").toLongOrNull() ?: return null
            return ThreadTarget(currentTid, pid, 1.takeIf { pid == 0L }).takeIf { currentTid > 0 && pid >= 0 }
        }
        val address = address(link) ?: return null
        if (!isForumHost(address.host) || address.encodedPath != "/read.php") return null
        val pid = address.queryParameter("pid")?.toLongOrNull()
            ?: address.fragment?.removePrefix("pid")?.removeSuffix("Anchor")?.toLongOrNull() ?: 0L
        val tid = address.queryParameter("tid")?.toLongOrNull() ?: 0L
        val page = address.queryParameter("page")?.toIntOrNull()?.takeIf { it in 1..PagePolicy.MAX_PAGE }
            ?: 1.takeIf { pid == 0L && (address.queryParameter("pid") == "0" || address.fragment == "pid0Anchor") }
        return ThreadTarget(tid, pid, page).takeIf { tid >= 0 && pid >= 0 && (tid > 0 || pid > 0) }
    }

    fun author(link: String): Long? {
        val address = address(link) ?: return null
        return address.queryParameter("uid")?.toLongOrNull()?.takeIf {
            it > 0 && isForumHost(address.host) && address.encodedPath == "/nuke.php" &&
                (address.queryParameter("__lib") == "ucp" || address.queryParameter("func") == "ucp")
        }
    }

    private fun isForumHost(host: String): Boolean =
        NgaHostPolicy.isAllowedHost(host) || host == "nga.178.com" || host == "bbs.ngacn.cc"

    fun address(input: String): okhttp3.HttpUrl? {
        val link = input.trim()
        val normalized = when {
            link.startsWith("//") -> "https:$link"
            link.startsWith("/") -> "https://bbs.nga.cn$link"
            link.startsWith("./") -> "https://bbs.nga.cn/${link.removePrefix("./")}"
            link.startsWith("read.php?") || link.startsWith("nuke.php?") -> "https://bbs.nga.cn/$link"
            else -> link
        }
        return normalized.toHttpUrlOrNull()?.takeIf { it.username.isEmpty() && it.password.isEmpty() }
    }

    private fun escapeAttribute(value: String) = value.replace("&amp;", "&").replace("&", "&amp;")
        .replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")

    fun spoilerTitle(value: String): String = Parser.unescapeEntities(value, true).ifBlank { "折叠内容" }
}
