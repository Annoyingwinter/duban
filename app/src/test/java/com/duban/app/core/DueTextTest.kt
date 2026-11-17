package com.duban.app.core

import org.junit.Assert.assertEquals
import org.junit.Test

class DueTextTest {
    private val now = at("2026-11-17T13:20")

    private fun f(due: String) = DueText.format(at(due), now, zone)

    @Test
    fun upcomingUsesDayWords() {
        assertEquals("今天 23:59 截止", f("2026-11-17T23:59"))
        assertEquals("明天 08:00 截止", f("2026-11-18T08:00"))
        assertEquals("周五 18:00 截止", f("2026-11-20T18:00"))
        assertEquals("周一 09:00 截止", f("2026-11-23T09:00"))
        assertEquals("11月24日截止", f("2026-11-24T09:00"))
    }

    @Test
    fun overdueCountsDown() {
        assertEquals("刚过期", f("2026-11-17T13:20"))
        assertEquals("已过期 5 分钟", f("2026-11-17T13:15"))
        assertEquals("已过期 3 小时", f("2026-11-17T10:20"))
        assertEquals("已过期 2 天", f("2026-11-15T13:20"))
    }

    @Test
    fun overdueAcrossMidnight() =
        assertEquals("已过期 2 分钟", DueText.format(at("2026-11-17T23:59"), at("2026-11-18T00:01"), zone))

    @Test
    fun tomorrowIsByCalendarDayNotHours() =
        assertEquals("明天 00:30 截止", DueText.format(at("2026-11-18T00:30"), at("2026-11-17T23:50"), zone))

    @Test
    fun estimateText() {
        assertEquals("约30分钟", DueText.estimate(30))
        assertEquals("约2h", DueText.estimate(120))
        assertEquals("约1h30分", DueText.estimate(90))
    }
}
