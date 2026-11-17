package com.duban.app.core

import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.DayOfWeek

object DueText {
    private val time = DateTimeFormatter.ofPattern("HH:mm")
    private val weekdays = arrayOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    fun format(dueAt: Instant, now: Instant, zone: ZoneId): String {
        if (!dueAt.isAfter(now)) {
            val minutes = Duration.between(dueAt, now).toMinutes()
            return when {
                minutes < 1 -> "刚过期"
                minutes < 60 -> "已过期 $minutes 分钟"
                minutes < 60 * 24 -> "已过期 ${minutes / 60} 小时"
                else -> "已过期 ${minutes / (60 * 24)} 天"
            }
        }
        val due = dueAt.atZone(zone)
        // Day words follow the calendar, not elapsed hours: 00:30 tonight is already "明天".
        val days = ChronoUnit.DAYS.between(now.atZone(zone).toLocalDate(), due.toLocalDate())
        val clock = time.format(due)
        return when {
            days == 0L -> "今天 $clock 截止"
            days == 1L -> "明天 $clock 截止"
            days <= 6L -> "${weekdays[due.dayOfWeek.value - 1]} $clock 截止"
            else -> "${due.monthValue}月${due.dayOfMonth}日截止"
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
