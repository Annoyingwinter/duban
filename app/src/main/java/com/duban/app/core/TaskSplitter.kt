package com.duban.app.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

data class SplitTask(val title: String, val dueAt: Instant?, val note: String)

/**
 * Turns a pasted plan into separate tasks, on the phone and instantly: checklist items become tasks,
 * a "周四晚：部署准备" style heading gives the items under it their deadline and context, and the
 * "验收：/目标：" lines of a section go into the note of each of its items.
 * Works even when the paste lost its line breaks, as happens when copying from chat apps.
 */
object TaskSplitter {
    private const val DAY = "(?:今天|明天|后天|(?:下|这|本)?(?:周|星期|礼拜)[一二三四五六日天])"
    private const val PERIOD = "(?:早上|早晨|上午|中午|白天|下午|傍晚|晚上|今晚|晚|凌晨)"
    private const val CLOCK = "(?:\\s*\\d{1,2}[:：]\\d{2})"

    // A heading: a day and/or part of day (optionally a clock time), then a colon.
    private val headingStart = Regex("(?:$DAY$PERIOD?$CLOCK?|$PERIOD$CLOCK?)\\s*[:：]")
    private val heading = Regex("^($DAY?\\s*$PERIOD?$CLOCK?)\\s*[:：]\\s*(.*)$")
    private val extraStart = Regex("(?:验收|目标|备注|注意|要求)[:：]")

    // A line that is nothing but a time, such as "明天下午", also starts a section.
    private val bareHeading = Regex("^($DAY?\\s*$PERIOD?$CLOCK?)$")

    private val boxMarker = Regex("-?\\s*\\[\\s*([xX✓√ ]?)\\s*]|[□☐]")
    private val lineMarker = Regex("^(?:[-•·*]\\s+|\\d{1,2}[.、)）]\\s*)")
    private val selfPrefix = Regex("^我\\s*[:：]\\s*")

    private class Section(val whenText: String, val title: String) {
        val items = mutableListOf<String>()
        val extras = mutableListOf<String>()
    }

    /** Null when the text is not a list of at least two things to do. */
    fun split(text: String, now: Instant, zone: ZoneId): List<SplitTask>? {
        val lines = breakIntoLines(text)
        val sections = mutableListOf(Section("", ""))
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val box = boxMarker.find(line)?.takeIf { it.range.first == 0 }
            val bullet = if (box == null) lineMarker.find(line) else null
            val heading = if (box == null && bullet == null) heading.matchEntire(line) ?: bareHeading.matchEntire(line) else null
            when {
                box != null -> {
                    val done = box.groupValues.getOrNull(1).orEmpty().isNotBlank()
                    if (!done) addItem(sections.last(), line.substring(box.range.last + 1))
                }
                bullet != null -> addItem(sections.last(), line.substring(bullet.range.last + 1))
                heading != null && heading.groupValues[1].isNotBlank() ->
                    sections += Section(heading.groupValues[1].trim(), heading.groupValues.getOrNull(2).orEmpty().trim())
                extraStart.find(line)?.range?.first == 0 -> sections.last().extras += line
                else -> sections.last().extras += line
            }
        }

        val tasks = sections.flatMap { section ->
            val due = resolve(section.whenText, now, zone)
            val context = listOfNotNull(
                section.whenText.takeIf { it.isNotEmpty() }?.let { w -> if (section.title.isNotEmpty()) "$w：${section.title}" else w },
            ) + section.extras.filter { extraStart.find(it)?.range?.first == 0 }
            section.items.map { SplitTask(it, due, context.joinToString("\n")) }
        }
        return tasks.takeIf { it.size >= 2 }
    }

    /** A long sentence with several clauses, worth asking the model to split even without list markers. */
    fun looksLong(text: String): Boolean =
        text.length >= 30 && text.count { it in "，。；;\n、" } >= 3

    private fun addItem(section: Section, raw: String) {
        val title = TaskTitle.normalize(raw.trim().replace(selfPrefix, "")) ?: return
        section.items += title
    }

    /** Puts every checklist marker, heading and 验收/目标 line at the start of its own line. */
    private fun breakIntoLines(text: String): List<String> {
        var s = text.replace("\r", "")
        s = boxMarker.replace(s) { "\n" + it.value.trimStart() }
        s = headingStart.replace(s) { "\n" + it.value }
        s = extraStart.replace(s) { "\n" + it.value }
        return s.split('\n')
    }

    private val dayWord = Regex(DAY)
    private val periodWord = Regex(PERIOD)
    private val clockWord = Regex("(\\d{1,2})[:：](\\d{2})")
    private val weekdays = "一二三四五六日"

    /** The end of the time span a heading names: "周四白天" means by Thursday 18:00. */
    internal fun resolve(whenText: String, now: Instant, zone: ZoneId): Instant? {
        if (whenText.isBlank()) return null
        val today = now.atZone(zone).toLocalDate()
        val day = dayWord.find(whenText)?.value
        val date: LocalDate = when {
            day == null -> today
            day == "今天" -> today
            day == "明天" -> today.plusDays(1)
            day == "后天" -> today.plusDays(2)
            else -> {
                val idx = weekdays.indexOf(day.last().let { if (it == '天') '日' else it })
                val target = DayOfWeek.of(idx + 1)
                if (day.startsWith("下")) {
                    today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(1).with(TemporalAdjusters.nextOrSame(target))
                } else {
                    today.with(TemporalAdjusters.nextOrSame(target))
                }
            }
        }
        val clock = clockWord.find(whenText)?.let { m ->
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            if (h in 0..23 && min in 0..59) LocalTime.of(h, min) else null
        }
        val time = clock ?: when (periodWord.find(whenText)?.value) {
            "凌晨" -> LocalTime.of(6, 0)
            "早上", "早晨", "上午" -> LocalTime.of(12, 0)
            "中午" -> LocalTime.of(14, 0)
            "白天", "下午" -> LocalTime.of(18, 0)
            "傍晚" -> LocalTime.of(19, 0)
            "晚上", "今晚", "晚" -> LocalTime.of(23, 0)
            else -> LocalTime.of(23, 59)
        }
        return date.atTime(time).atZone(zone).toInstant()
    }
}
