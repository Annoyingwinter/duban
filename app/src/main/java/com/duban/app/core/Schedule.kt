package com.duban.app.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

data class Period(val index: Int, val start: LocalTime, val end: LocalTime)

/** What it takes to turn "周三第 3-4 节，第 5 周" into a real time. */
data class Semester(val firstMonday: LocalDate, val periods: List<Period>) {
    /** 1-based teaching week of [date]; 0 or negative before the semester starts. */
    fun weekOf(date: LocalDate): Int = Math.floorDiv(ChronoUnit.DAYS.between(firstMonday, date), 7L).toInt() + 1

    fun period(index: Int): Period? = periods.firstOrNull { it.index == index }

    companion object {
        /** The Monday of week 1, given that [today] falls in teaching week [currentWeek]. */
        fun firstMondayFor(today: LocalDate, currentWeek: Int): LocalDate =
            today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks((currentWeek - 1).toLong())
    }
}

data class Course(
    val id: Long = 0,
    val name: String,
    val teacher: String = "",
    val location: String = "",
    /** 1 = Monday … 7 = Sunday. */
    val weekday: Int,
    val startPeriod: Int,
    val endPeriod: Int,
    val weeks: Set<Int>,
)

data class Exam(
    val id: Long = 0,
    val name: String,
    val start: Instant,
    val end: Instant? = null,
    /** False when only the date is known; [start] is then that day's midnight. */
    val hasTime: Boolean = true,
    val location: String = "",
    val seat: String = "",
)

data class ClassOccurrence(val course: Course, val start: Instant, val end: Instant)

enum class Parity { ALL, ODD, EVEN }

/** Teaching weeks as written on timetables: "1-16", "1-8,10-16", "3,5,7", "第1-16周", with odd/even. */
object WeekSpec {
    private val range = Regex("(\\d{1,2})\\s*[-–~至到]\\s*(\\d{1,2})")
    private val single = Regex("\\d{1,2}")

    fun parse(text: String, parity: Parity = Parity.ALL): Set<Int> {
        val weeks = sortedSetOf<Int>()
        val effectiveParity = when {
            parity != Parity.ALL -> parity
            text.contains("单") -> Parity.ODD
            text.contains("双") -> Parity.EVEN
            else -> Parity.ALL
        }
        var rest = text
        range.findAll(text).forEach { m ->
            val (a, b) = m.destructured
            val from = a.toInt()
            val to = b.toInt()
            if (from in 1..30 && to in from..30) weeks += from..to
            rest = rest.replace(m.value, " ")
        }
        single.findAll(rest).forEach { m -> m.value.toInt().takeIf { it in 1..30 }?.let(weeks::add) }
        return when (effectiveParity) {
            Parity.ALL -> weeks
            Parity.ODD -> weeks.filter { it % 2 == 1 }.toSortedSet()
            Parity.EVEN -> weeks.filter { it % 2 == 0 }.toSortedSet()
        }
    }

    /** Compact form for display and editing: {1,2,3,5,7} -> "1-3,5,7". */
    fun format(weeks: Set<Int>): String {
        val sorted = weeks.sorted()
        if (sorted.isEmpty()) return ""
        val parts = mutableListOf<String>()
        var start = sorted.first()
        var prev = start
        for (w in sorted.drop(1) + Int.MIN_VALUE) {
            if (w == prev + 1) {
                prev = w
                continue
            }
            parts += if (start == prev) "$start" else "$start-$prev"
            start = w
            prev = w
        }
        return parts.joinToString(",")
    }
}

object Schedule {
    /** Every class meeting between [from] and [to] inclusive, in time order. Courses with unknown periods are skipped. */
    fun occurrences(courses: List<Course>, semester: Semester, from: LocalDate, to: LocalDate, zone: ZoneId): List<ClassOccurrence> {
        val out = mutableListOf<ClassOccurrence>()
        var day = from
        while (!day.isAfter(to)) {
            val week = semester.weekOf(day)
            courses.filter { it.weekday == day.dayOfWeek.value && week in it.weeks }.forEach { course ->
                val first = semester.period(course.startPeriod)
                val last = semester.period(course.endPeriod)
                if (first != null && last != null) {
                    out += ClassOccurrence(
                        course,
                        day.atTime(first.start).atZone(zone).toInstant(),
                        day.atTime(last.end).atZone(zone).toInstant(),
                    )
                }
            }
            day = day.plusDays(1)
        }
        return out.sortedBy { it.start }
    }
}
