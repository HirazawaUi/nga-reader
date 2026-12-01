package com.ngareader.data.nga

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale

internal object NgaPostTime {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val webFormat = DateTimeFormatter.ofPattern("uuuu-M-d H:mm[:ss]", Locale.ROOT)
        .withResolverStyle(ResolverStyle.STRICT)
    private val displayFormat = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm", Locale.ROOT)
        .withZone(zone)

    fun parse(raw: String): Long? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        text.toLongOrNull()?.let { return it.takeIf { time -> time > 0L } }
        return try {
            LocalDateTime.parse(text, webFormat).atZone(zone).toEpochSecond()
        } catch (_: DateTimeParseException) {
            null
        }
    }

    fun format(epochSeconds: Long): String? = epochSeconds
        .takeIf { it in 1..253402300799L }
        ?.let { displayFormat.format(Instant.ofEpochSecond(it)) }
}
