package com.ngareader.data.nga

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal object NgaAcEmoticons {
    private const val HOST = "img4.nga.cn"
    private const val PATH = "/ngabbs/post/smile/"
    private val imageHosts = setOf(HOST, "img4.nga.178.com")

    data class Emoticon(val name: String, val url: String)

    // NGA's ac and a2 groups in https://img4.nga.cn/common_res/js_bbscode_core.js.
    private val ac = mapOf(
        "blink" to 0,
        "goodjob" to 1,
        "上" to 2,
        "中枪" to 3,
        "偷笑" to 4,
        "冷" to 5,
        "凌乱" to 6,
        "反对" to 7,
        "吓" to 8,
        "吻" to 9,
        "呆" to 10,
        "咦" to 11,
        "哦" to 12,
        "哭" to 13,
        "哭1" to 14,
        "哭笑" to 15,
        "哼" to 16,
        "喘" to 17,
        "喷" to 18,
        "嘲笑" to 19,
        "嘲笑1" to 20,
        "囧" to 21,
        "委屈" to 22,
        "心" to 23,
        "忧伤" to 24,
        "怒" to 25,
        "怕" to 26,
        "惊" to 27,
        "愁" to 28,
        "抓狂" to 29,
        "抠鼻" to 30,
        "擦汗" to 31,
        "无语" to 32,
        "晕" to 33,
        "汗" to 34,
        "瞎" to 35,
        "羞" to 36,
        "羡慕" to 37,
        "花痴" to 38,
        "茶" to 39,
        "衰" to 40,
        "计划通" to 41,
        "赞同" to 42,
        "闪光" to 43,
        "黑枪" to 44,
    ).mapValues { (_, number) -> "ac${number}.png" }

    private val a2 = mapOf(
        "goodjob" to 2,
        "偷笑" to 3,
        "怒" to 4,
        "诶嘿" to 5,
        "笑" to 7,
        "那个…" to 8,
        "哦嗬嗬嗬" to 9,
        "舔" to 10,
        "有何贵干" to 11,
        "病娇" to 12,
        "lucky" to 13,
        "鬼脸" to 14,
        "大哭" to 15,
        "冷" to 16,
        "哭" to 17,
        "妮可妮可妮" to 18,
        "惊" to 19,
        "poi" to 20,
        "恨" to 21,
        "囧2" to 22,
        "中枪" to 23,
        "囧" to 24,
        "你看看你" to 25,
        "yes" to 26,
        "doge" to 27,
        "自戳双目" to 28,
        "偷吃" to 30,
        "冷笑" to 31,
        "壁咚" to 32,
        "不活了" to 33,
        "不明觉厉" to 36,
        "jojo立" to 37,
        "jojo立2" to 38,
        "jojo立3" to 39,
        "jojo立5" to 40,
        "jojo立4" to 41,
        "威吓" to 42,
        "你已经死了" to 45,
        "异议" to 47,
        "认真" to 48,
        "你这种人…" to 49,
        "是在下输了" to 51,
        "抢镜头" to 52,
        "你为猴这么" to 53,
        "干杯" to 54,
        "干杯2" to 55,
    ).mapValues { (_, number) -> "a2_${number.toString().padStart(2, '0')}.png" }

    private val groups = mapOf("ac" to ac, "a2" to a2)
    private val byFilename = groups.values.flatMap { group ->
        group.map { (name, filename) -> filename to Emoticon(name, "https://$HOST$PATH$filename") }
    }.toMap()

    private val tokens = Regex("""\[[sS]:(ac|a2):([^\[\]\r\n]{1,16})\]""")

    fun findIn(text: String): Sequence<Pair<IntRange, Emoticon>> =
        tokens.findAll(text).mapNotNull { match ->
            val (_, group, name) = match.groupValues
            val filename = groups[group]?.get(name) ?: return@mapNotNull null
            byFilename[filename]?.let { match.range to it }
        }

    fun fromImageUrl(source: String): Emoticon? {
        val url = when {
            source.startsWith("//") -> "https:$source"
            source.startsWith(PATH) -> "https://$HOST$source"
            else -> source
        }.toHttpUrlOrNull() ?: return null
        if (url.host !in imageHosts || url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        if (!url.encodedPath.startsWith(PATH)) return null
        return byFilename[url.encodedPath.removePrefix(PATH)]
    }
}
