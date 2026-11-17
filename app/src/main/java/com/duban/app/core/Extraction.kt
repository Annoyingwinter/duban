package com.duban.app.core

import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class Extracted(val title: String, val dueAt: Instant?, val estimateMinutes: Int?)

object ExtractionPrompt {
    private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val weekdays = arrayOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    fun system(now: Instant, zone: ZoneId): String {
        val local = now.atZone(zone)
        val date = stamp.format(local).replace(" ", " ${weekdays[local.dayOfWeek.value - 1]} ")
        return """
            你是一个待办提取助手。现在是 $date（时区 $zone）。
            用户会给你一段聊天消息、分享的文字或图片。找出其中需要“我”去做的事。
            只输出 json，格式如下：
            {"items":[{"title":"交实验报告","due":"2026-11-20T18:00","estimate_minutes":120}]}
            规则：
            - title：简短的动宾短语，不超过 30 个字，保留关键对象和地点。
            - due：本地时间，格式 yyyy-MM-ddTHH:mm。只有日期没有时间时用 23:59。没有截止时间用 null。相对日期（明天、周五、下周一）按现在换算。
            - estimate_minutes：完成这件事大约需要的分钟数；无法估计用 null。
            - 闲聊、广告、与我无关的事、只是告知不需要行动的信息，都不算。
            - 同一件事只输出一次。没有待办时输出 {"items":[]}。
        """.trimIndent()
    }

    fun user(origin: String, text: String): String = "来源：$origin\n内容：\n$text"
}

object ExtractionParser {
    private val endOfDay: LocalTime = LocalTime.of(23, 59)

    /**
     * Null means the reply could not be read at all, and the caller should keep the original text.
     * An empty list means the model read it and found nothing to do.
     */
    fun parse(content: String, zone: ZoneId): List<Extracted>? {
        // Tolerates a code fence or stray prose around the object.
        val start = content.indexOf('{')
        val end = content.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val items = try {
            JSONObject(content.substring(start, end + 1)).optJSONArray("items")
        } catch (e: JSONException) {
            null
        } ?: return null

        return (0 until items.length()).mapNotNull { index ->
            val item = items.optJSONObject(index) ?: return@mapNotNull null
            val title = TaskTitle.normalize(item.optString("title")) ?: return@mapNotNull null
            Extracted(
                title = title,
                dueAt = if (item.isNull("due")) null else parseDue(item.optString("due"), zone),
                estimateMinutes = item.optInt("estimate_minutes", 0).takeIf { it > 0 },
            )
        }
    }

    private fun parseDue(raw: String, zone: ZoneId): Instant? {
        val text = raw.trim().replace(' ', 'T')
        val local = runCatching { LocalDateTime.parse(text) }.getOrNull()
            ?: runCatching { LocalDate.parse(text).atTime(endOfDay) }.getOrNull()
            ?: return null
        return local.atZone(zone).toInstant()
    }
}
