package com.duban.app.core

import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** A class or exam line for the lock board and the status notification. */
data class ScheduleItem(val title: String, val detail: String, val urgent: Boolean)

/** A notification to show at [at]. [key] tells reminders apart so each fires once. */
data class Reminder(val at: Instant, val title: String, val text: String, val key: String)

object ScheduleBoard {
    private val clock = DateTimeFormatter.ofPattern("HH:mm")
    private val CLASS_LOOKAHEAD: Duration = Duration.ofMinutes(90)
    private const val EXAM_HORIZON_DAYS = 30L

    /** The class going on now, or the next one starting within 90 minutes. */
    fun upcomingClass(occurrences: List<ClassOccurrence>, now: Instant, zone: ZoneId): ScheduleItem? {
        val current = occurrences.firstOrNull { !it.start.isAfter(now) && it.end.isAfter(now) }
        if (current != null) {
            return ScheduleItem(classTitle(current.course), "上课中，${clock.format(current.end.atZone(zone))} 下课", urgent = false)
        }
        val next = occurrences.firstOrNull { it.start.isAfter(now) && Duration.between(now, it.start) <= CLASS_LOOKAHEAD }
            ?: return null
        val minutes = Duration.between(now, next.start).toMinutes()
        return ScheduleItem(
            classTitle(next.course),
            "${clock.format(next.start.atZone(zone))} 开始，还有 $minutes 分钟",
            urgent = minutes <= 15,
        )
    }

    /** The nearest exam that has not finished, if it is within 30 days. */
    fun nearestExam(exams: List<Exam>, now: Instant, zone: ZoneId): ScheduleItem? {
        val exam = exams.filter { examEnd(it).isAfter(now) }.minByOrNull { it.start } ?: return null
        val today = now.atZone(zone).toLocalDate()
        val day = exam.start.atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(today, day)
        if (days > EXAM_HORIZON_DAYS) return null
        val time = if (exam.hasTime) " ${clock.format(exam.start.atZone(zone))}" else ""
        val place = exam.location.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
        val detail = when {
            days <= 0L -> "今天$time$place"
            days == 1L -> "明天$time$place"
            else -> "还有 $days 天"
        }
        return ScheduleItem("${exam.name}考试", detail, urgent = days <= 1L)
    }

    /**
     * The earliest reminder strictly after [after]: 15 minutes before each class,
     * 20:00 on the 7th, 3rd and 1st day before an exam, and an hour before a timed exam.
     */
    fun nextReminder(occurrences: List<ClassOccurrence>, exams: List<Exam>, after: Instant, zone: ZoneId): Reminder? {
        val candidates = mutableListOf<Reminder>()
        occurrences.forEach { o ->
            val place = o.course.location.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
            candidates += Reminder(
                o.start.minus(Duration.ofMinutes(15)),
                "15 分钟后上课：${o.course.name}",
                "${clock.format(o.start.atZone(zone))} 开始$place",
                "class:${o.course.id}:${o.start.toEpochMilli()}",
            )
        }
        exams.forEach { exam ->
            val day = exam.start.atZone(zone).toLocalDate()
            val place = exam.location.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
            val time = if (exam.hasTime) " ${clock.format(exam.start.atZone(zone))}" else ""
            listOf(7L, 3L, 1L).forEach { daysBefore ->
                val at = day.minusDays(daysBefore).atTime(LocalTime.of(20, 0)).atZone(zone).toInstant()
                val title = if (daysBefore == 1L) "明天考${exam.name}" else "${exam.name}考试还有 $daysBefore 天"
                candidates += Reminder(at, title, "${day.monthValue}月${day.dayOfMonth}日$time$place", "exam:${exam.id}:$daysBefore")
            }
            if (exam.hasTime) {
                candidates += Reminder(
                    exam.start.minus(Duration.ofHours(1)),
                    "1 小时后考${exam.name}",
                    "${clock.format(exam.start.atZone(zone))} 开始$place${exam.seat.takeIf { it.isNotBlank() }?.let { " · 座位 $it" }.orEmpty()}",
                    "exam:${exam.id}:1h",
                )
            }
        }
        return candidates.filter { it.at.isAfter(after) }.minByOrNull { it.at }
    }

    private fun classTitle(course: Course): String =
        if (course.location.isBlank()) course.name else "${course.name} · ${course.location}"

    private fun examEnd(exam: Exam): Instant = exam.end ?: if (exam.hasTime) exam.start.plus(Duration.ofHours(2)) else exam.start.plus(Duration.ofDays(1))
}
