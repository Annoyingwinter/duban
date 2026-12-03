package com.duban.app.core

import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

object DueText {
    private val time = DateTimeFormatter.ofPattern("HH:mm")
    private val endOfDay: LocalTime = LocalTime.of(23, 59)
    private val weekdays = arrayOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    fun format(dueAt: Instant, now: Instant, zone: ZoneId): String {
        val due = dueAt.atZone(zone)
        val today = now.atZone(zone).toLocalDate()
        val clock = time.format(due)
        val isDateOnly = due.toLocalTime() == endOfDay

        if (!dueAt.isAfter(now)) {
            val minutes = Duration.between(dueAt, now).toMinutes()
            val elapsed = when {
                minutes < 1 -> "刚过"
                minutes < 60 -> "已过 ${minutes} 分钟"
                minutes < 60 * 24 -> "已过 ${minutes / 60} 小时"
                else -> "已过 ${minutes / (60 * 24)} 天"
            }
            val datePrefix = if (due.toLocalDate() == today) "今天 $clock" else "${due.monthValue}月${due.dayOfMonth}日 $clock"
            return "$datePrefix · $elapsed"
        }

        // Day words follow the calendar, not elapsed hours: 00:30 tonight is already "明天".
        val days = ChronoUnit.DAYS.between(today, due.toLocalDate())
        return when {
            days == 0L -> if (isDateOnly) "今天 23:59 截止" else "今天 $clock"
            days == 1L -> if (isDateOnly) "明天 23:59 截止" else "明天 $clock"
            days <= 6L -> {
                val wd = weekdays[due.dayOfWeek.value - 1]
                if (isDateOnly) "$wd 23:59 截止" else "$wd $clock"
            }
            else -> if (isDateOnly) "${due.monthValue}月${due.dayOfMonth}日截止" else "${due.monthValue}月${due.dayOfMonth}日 $clock"
        }
    }

    fun estimate(minutes: Int): String = when {
        minutes < 60 -> "约${minutes}分钟"
        minutes % 60 == 0 -> "约${minutes / 60}h"
        else -> "约${minutes / 60}h${minutes % 60}分"
    }
}

enum class QuickDueChoice { NONE, TODAY, TOMORROW, THIS_SUNDAY }

object QuickDue {
    private val endOfDay: LocalTime = LocalTime.of(23, 59)

    fun resolve(choice: QuickDueChoice, now: Instant, zone: ZoneId): Instant? {
        val today = now.atZone(zone).toLocalDate()
        val date = when (choice) {
            QuickDueChoice.NONE -> return null
            QuickDueChoice.TODAY -> today
            QuickDueChoice.TOMORROW -> today.plusDays(1)
            QuickDueChoice.THIS_SUNDAY -> today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        }
        return date.atTime(endOfDay).atZone(zone).toInstant()
    }
}
