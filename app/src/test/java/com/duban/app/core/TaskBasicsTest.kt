package com.duban.app.core

import com.duban.app.core.QuickDueChoice.NONE
import com.duban.app.core.QuickDueChoice.THIS_SUNDAY
import com.duban.app.core.QuickDueChoice.TODAY
import com.duban.app.core.QuickDueChoice.TOMORROW
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskBasicsTest {
    private val now = at("2026-11-17T13:20")

    @Test
    fun statusIsTodoOrDoneDirectly() {
        val open = task(1)
        assertEquals(TaskStatus.TODO, open.status)
        assertFalse(open.isDone)

        val finished = task(1, completed = "2026-11-17T11:00")
        assertEquals(TaskStatus.DONE, finished.status)
        assertTrue(finished.isDone)
    }

    @Test
    fun customSortOrderOverridesDeadline() {
        val draggedFirst = task(1, due = "2026-11-20T18:00", order = 1000L)
        val urgentSecond = task(2, due = "2026-11-17T15:00", order = 2000L)
        val undatedTop = task(3, order = 500L)

        val sorted = listOf(urgentSecond, draggedFirst, undatedTop).sortedWith(TaskOrder.openComparator)
        assertEquals(listOf(3L, 1L, 2L), sorted.map { it.id })
        assertFalse(TaskOrder.isSortedByDeadline(sorted))

        val byDue = sorted.sortedWith(TaskOrder.deadlineComparator)
        assertEquals(listOf(2L, 1L, 3L), byDue.map { it.id })
        assertTrue(TaskOrder.isSortedByDeadline(byDue))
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
