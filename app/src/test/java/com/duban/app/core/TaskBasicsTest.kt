package com.duban.app.core

import com.duban.app.core.QuickDueChoice.NONE
import com.duban.app.core.QuickDueChoice.THIS_SUNDAY
import com.duban.app.core.QuickDueChoice.TODAY
import com.duban.app.core.QuickDueChoice.TOMORROW
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TaskBasicsTest {
    private val now = at("2026-11-17T13:20")

    @Test
    fun statusFollowsTimestamps() {
        assertEquals(TaskStatus.TODO, task(1).status)
        assertEquals(TaskStatus.DOING, task(1, started = "2026-11-17T10:00").status)
        assertEquals(TaskStatus.DONE, task(1, completed = "2026-11-17T11:00").status)
        assertEquals(TaskStatus.DONE, task(1, started = "2026-11-17T10:00", completed = "2026-11-17T11:00").status)
    }

    @Test
    fun blankTitleIsRejected() = assertNull(TaskTitle.normalize("   \n "))

    @Test
    fun titleIsTrimmedAndFlattened() = assertEquals("交 实验报告", TaskTitle.normalize("  交\n实验报告  "))

    @Test
    fun longTitleIsCutAt200() = assertEquals(200, TaskTitle.normalize("字".repeat(300))!!.length)

    @Test
    fun quickDueResolvesToEndOfDay() {
        assertNull(QuickDue.resolve(NONE, now, zone))
        assertEquals(at("2026-11-17T23:59"), QuickDue.resolve(TODAY, now, zone))
        assertEquals(at("2026-11-18T23:59"), QuickDue.resolve(TOMORROW, now, zone))
        assertEquals(at("2026-11-22T23:59"), QuickDue.resolve(THIS_SUNDAY, now, zone))
    }

    @Test
    fun thisSundayOnSundayIsToday() =
        assertEquals(at("2026-11-22T23:59"), QuickDue.resolve(THIS_SUNDAY, at("2026-11-22T10:00"), zone))
}
