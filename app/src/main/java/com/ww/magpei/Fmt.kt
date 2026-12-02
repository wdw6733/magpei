package com.ww.magpei

import java.time.Duration
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object Fmt {
    private val f = DateTimeFormatter.ofPattern("MM-dd HH:mm")
    private val full = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun time(s: String, withSeconds: Boolean = false): String = try {
        val t = OffsetDateTime.parse(s).atZoneSameInstant(ZoneId.systemDefault())
        if (t.year < 2000) "—" else t.format(if (withSeconds) full else f)
    } catch (e: Exception) { s }

    fun ago(s: String): String = try {
        val t = OffsetDateTime.parse(s)
        val d = Duration.between(t.toInstant(), java.time.Instant.now())
        when {
            d.isNegative -> time(s)
            d.seconds < 60 -> "${d.seconds} 秒前"
            d.toMinutes() < 60 -> "${d.toMinutes()} 分钟前"
            d.toHours() < 24 -> "${d.toHours()} 小时前"
            else -> "${d.toDays()} 天前"
        }
    } catch (e: Exception) { s }

    fun ms(v: Long): String = if (v >= 1000) String.format("%.1fs", v / 1000.0) else "${v}ms"
}
