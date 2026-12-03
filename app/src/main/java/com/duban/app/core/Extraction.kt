package com.duban.app.core

import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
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
            用户会给你一段聊天消息、自己记的一句话、分享的文字或图片。找出其中需要“我”去做的事。
            只输出 json，格式如下：
            {"items":[{"title":"到体育馆七号门1314房间参加室内测试","due":"2026-11-28T14:08","estimate_minutes":60}]}
            规则：
            - title：简短的动宾短语，不超过 30 个字，保留关键对象和地点。
            - due：这件事的准确时间（包括截止时间，以及活动、测试、开会、集合、出发、预约的准确开始时间），必须用 24 小时制本地时间 yyyy-MM-ddTHH:mm。
            - 只要原文里给出了具体几点几分（例如“14:08”“2点08”“下午3点半”“今晚8点”“明早9点15”），due 必须精确保留到分钟，绝对不要省掉或写成 23:59，也绝对不要输出 null。
            - 口语里只说“2点08”“3点半”未写上午/下午时，结合正常作息和现在时间推断 24 小时制（例如白天通知“2点08参加测试”应为 14:08，而不是凌晨 02:08）。
            - 原文给了时间段（如“14:08-15:30”）时，due 填开始时间（14:08），estimate_minutes 填持续分钟数。
            - 只有日期没有具体时刻时 due 才用 23:59；完全没提任何日期和时间时 due 才用 null。相对日期（今天、明天、周五、下周一）按现在换算。
            - estimate_minutes：完成这件事大约需要的分钟数；无法估计用 null。
            - 闲聊、广告、与我无关的事、只是告知不需要行动的信息，都不算。
            - 同一件事只输出一次。没有待办时输出 {"items":[]}。
        """.trimIndent()
    }

    fun user(origin: String, text: String): String = "来源：$origin\n内容：\n$text"
}

object ExtractionParser {
    private val endOfDay: LocalTime = LocalTime.of(23, 59)
    private val flexibleDateTime = Regex(
        "^(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})[T\\s]+(\\d{1,2})[:：](\\d{1,2})(?:[:：](\\d{1,2}))?",
    )
    private val flexibleDateOnly = Regex("^(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})$")
    private val flexibleTimeOnly = Regex("^(\\d{1,2})[:：](\\d{1,2})(?:[:：](\\d{1,2}))?$")

    /**
     * Null means the reply could not be read at all, and the caller should keep the original text.
     * An empty list means the model read it and found nothing to do.
     */
    fun parse(content: String, zone: ZoneId, now: Instant? = null): List<Extracted>? {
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
                dueAt = if (item.isNull("due")) null else parseDue(item.optString("due"), zone, now),
                estimateMinutes = item.optInt("estimate_minutes", 0).takeIf { it > 0 },
            )
        }
    }

    internal fun parseDue(raw: String, zone: ZoneId, now: Instant? = null): Instant? {
        val cleaned = raw.trim().replace('：', ':')
        if (cleaned.isEmpty() || cleaned.equals("null", ignoreCase = true)) return null

        // Handle explicit ISO offset / UTC timestamps first (e.g. 2026-11-28T14:08:00+08:00 or ...Z).
        if (cleaned.endsWith("Z", ignoreCase = true) || Regex("[+-]\\d{2}:?\\d{2}$").containsMatchIn(cleaned)) {
            runCatching { OffsetDateTime.parse(cleaned).toInstant() }.getOrNull()?.let { return it }
            runCatching { Instant.parse(cleaned) }.getOrNull()?.let { return it }
        }

        val normalized = cleaned.replace(' ', 'T')
        runCatching { LocalDateTime.parse(normalized).atZone(zone).toInstant() }.getOrNull()?.let { return it }
        runCatching { LocalDate.parse(cleaned).atTime(endOfDay).atZone(zone).toInstant() }.getOrNull()?.let { return it }

        // Tolerate single-digit month/day/hour, slashes, or trailing range (e.g. "2026-11-8 9:05-10:00").
        flexibleDateTime.find(cleaned)?.let { m ->
            val year = m.groupValues[1].toIntOrNull() ?: return null
            val month = m.groupValues[2].toIntOrNull() ?: return null
            val day = m.groupValues[3].toIntOrNull() ?: return null
            val hour = m.groupValues[4].toIntOrNull() ?: return null
            val minute = m.groupValues[5].toIntOrNull() ?: return null
            val second = m.groupValues[6].toIntOrNull() ?: 0
            return runCatching {
                LocalDateTime.of(year, month, day, hour, minute, second).atZone(zone).toInstant()
            }.getOrNull()
        }

        flexibleDateOnly.matchEntire(cleaned)?.let { m ->
            val year = m.groupValues[1].toIntOrNull() ?: return null
            val month = m.groupValues[2].toIntOrNull() ?: return null
            val day = m.groupValues[3].toIntOrNull() ?: return null
            return runCatching {
                LocalDate.of(year, month, day).atTime(endOfDay).atZone(zone).toInstant()
            }.getOrNull()
        }

        // Time-only fallback (e.g. "14:08") when caller provided [now].
        if (now != null) {
            flexibleTimeOnly.matchEntire(cleaned)?.let { m ->
                val hour = m.groupValues[1].toIntOrNull() ?: return null
                val minute = m.groupValues[2].toIntOrNull() ?: return null
                val second = m.groupValues[3].toIntOrNull() ?: 0
                val today = now.atZone(zone).toLocalDate()
                return runCatching {
                    today.atTime(hour, minute, second).atZone(zone).toInstant()
                }.getOrNull()
            }
        }
        return null
    }
}

/**
 * Deterministic on-device safety net: if the source text clearly contains an exact clock time
 * (e.g. "2点08", "14:08", "下午3点半", "今晚8点"), never let an LLM summary drop it to null or 23:59.
 */
object ExactTimeFallback {
    private val endOfDay: LocalTime = LocalTime.of(23, 59)

    private val colonTime = Regex(
        "(凌晨|早上|早|清晨|上午|中午|下午|傍晚|晚上|今晚|明早|明晚)?\\s*(\\d{1,2})\\s*[:：]\\s*(\\d{2})(?!\\d)",
    )
    private val dianNumeric = Regex(
        "(凌晨|早上|早|清晨|上午|中午|下午|傍晚|晚上|今晚|明早|明晚)?\\s*(\\d{1,2})\\s*点\\s*(半|一刻|三刻|整|\\d{1,2}\\s*分?)?",
    )
    private val dianChinese = Regex(
        "(凌晨|早上|早|清晨|上午|中午|下午|傍晚|晚上|今晚|明早|明晚)?\\s*([一二两三四五六七八九十]{1,2})\\s*点\\s*(半|一刻|三刻|整|零?[一二三四五六七八九十]{1,3}\\s*分?|\\d{1,2}\\s*分?)?",
    )
    private val monthDay = Regex("(\\d{1,2})\\s*月\\s*(\\d{1,2})\\s*[日号]?")
    private val weekdayHint = Regex("(下|本|这)?\\s*(?:周|星期|礼拜)\\s*([一二三四五六日天])")

    fun hasClockHint(text: String): Boolean = extractLocalTime(text) != null

    /**
     * Repairs a single extracted item if the model dropped the exact clock time (returning null or 23:59)
     * while [rawText] explicitly specifies an hour & minute.
     */
    fun repair(
        items: List<Extracted>,
        rawText: String,
        now: Instant,
        zone: ZoneId,
        preferredDate: LocalDate? = null,
    ): List<Extracted> {
        if (items.size != 1) return items
        val item = items.single()
        val parsed = extractClockAndPeriod(rawText) ?: return items

        val existing = item.dueAt?.atZone(zone)
        // If the model already returned an exact non-23:59 time, trust it.
        if (existing != null && existing.toLocalTime() != endOfDay) return items

        val date = existing?.toLocalDate()
            ?: resolveDateHint(rawText, parsed.period, now, zone)
            ?: preferredDate
            ?: now.atZone(zone).toLocalDate()

        val repairedInstant = date.atTime(parsed.time).atZone(zone).toInstant()
        return listOf(item.copy(dueAt = repairedInstant))
    }

    internal data class ClockMatch(val time: LocalTime, val period: String)

    internal fun extractLocalTime(text: String): LocalTime? = extractClockAndPeriod(text)?.time

    internal fun extractClockAndPeriod(text: String): ClockMatch? {
        colonTime.find(text)?.let { m ->
            val period = m.groupValues[1]
            val rawHour = m.groupValues[2].toIntOrNull() ?: return@let
            val minute = m.groupValues[3].toIntOrNull() ?: return@let
            val hour = normalizeHour(rawHour, period) ?: return@let
            if (minute in 0..59) return ClockMatch(LocalTime.of(hour, minute), period)
        }
        dianNumeric.find(text)?.let { m ->
            val period = m.groupValues[1]
            val rawHour = m.groupValues[2].toIntOrNull() ?: return@let
            val minute = parseMinuteSuffix(m.groupValues[3]) ?: return@let
            val hour = normalizeHour(rawHour, period) ?: return@let
            return ClockMatch(LocalTime.of(hour, minute), period)
        }
        dianChinese.find(text)?.let { m ->
            val period = m.groupValues[1]
            val rawHour = parseChineseNumber(m.groupValues[2]) ?: return@let
            val minute = parseMinuteSuffix(m.groupValues[3]) ?: return@let
            val hour = normalizeHour(rawHour, period) ?: return@let
            return ClockMatch(LocalTime.of(hour, minute), period)
        }
        return null
    }

    private fun resolveDateHint(text: String, period: String, now: Instant, zone: ZoneId): LocalDate? {
        val today = now.atZone(zone).toLocalDate()
        monthDay.find(text)?.let { m ->
            val month = m.groupValues[1].toIntOrNull()
            val day = m.groupValues[2].toIntOrNull()
            if (month != null && day != null) {
                val candidate = runCatching { LocalDate.of(today.year, month, day) }.getOrNull()
                if (candidate != null) {
                    return if (candidate.isBefore(today.minusMonths(6))) candidate.plusYears(1) else candidate
                }
            }
        }
        return when {
            text.contains("后天") -> today.plusDays(2)
            text.contains("明天") || text.contains("明日") || text.contains("明早") || text.contains("明晚") ||
                period == "明早" || period == "明晚" -> today.plusDays(1)
            text.contains("今天") || text.contains("今日") || text.contains("今晚") || period == "今晚" -> today
            else -> resolveWeekday(text, today)
        }
    }

    /** "周五" is the next occurrence of that weekday (today still counts); "下周三" is next week; "本周四" this week. */
    private fun resolveWeekday(text: String, today: LocalDate): LocalDate? {
        val m = weekdayHint.find(text) ?: return null
        val target = when (val c = m.groupValues[2]) {
            "日", "天" -> 7
            else -> "一二三四五六".indexOf(c[0]) + 1
        }
        val todayDow = today.dayOfWeek.value
        return when (m.groupValues[1]) {
            "下" -> today.plusDays((8 - todayDow).toLong()).plusDays((target - 1).toLong())
            "本", "这" -> today.minusDays((todayDow - 1).toLong()).plusDays((target - 1).toLong())
            else -> today.plusDays(((target - todayDow + 7) % 7).toLong())
        }
    }

    private fun normalizeHour(rawHour: Int, period: String): Int? {
        if (rawHour !in 0..23) return null
        return when (period) {
            "下午", "傍晚", "晚上", "今晚", "明晚" -> when {
                rawHour in 1..11 -> rawHour + 12
                rawHour == 12 -> 12
                else -> rawHour
            }
            "中午" -> if (rawHour in 1..2) rawHour + 12 else rawHour
            "凌晨", "早上", "早", "清晨", "上午", "明早" -> if (rawHour == 12) 0 else rawHour
            else -> {
                // Colloquial bare 1..6 (e.g. "2点08测试") in campus/work notices means 13..18, not 02:08 AM.
                if (rawHour in 1..6) rawHour + 12 else rawHour
            }
        }
    }

    private fun parseMinuteSuffix(raw: String): Int? {
        val s = raw.trim().removeSuffix("分")
        if (s.isEmpty() || s == "整") return 0
        return when (s) {
            "半" -> 30
            "一刻" -> 15
            "三刻" -> 45
            else -> {
                val numeric = s.toIntOrNull()
                if (numeric != null) numeric.takeIf { it in 0..59 }
                else parseChineseNumber(s.removePrefix("零"))?.takeIf { it in 0..59 }
            }
        }
    }

    private fun parseChineseNumber(s: String): Int? {
        val digits = mapOf('零' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4, '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9)
        if (s.isEmpty()) return null
        if (s == "十") return 10
        if (s.length == 1) return digits[s[0]]
        val tenIdx = s.indexOf('十')
        if (tenIdx >= 0) {
            val tens = if (tenIdx == 0) 1 else digits[s[0]] ?: return null
            val ones = if (tenIdx == s.lastIndex) 0 else digits[s[tenIdx + 1]] ?: return null
            return tens * 10 + ones
        }
        return null
    }
}
