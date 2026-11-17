package com.duban.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardComposerTest {
    private val now = at("2026-11-17T13:20")

    private fun compose(vararg tasks: Task, at: String? = null) =
        BoardComposer.compose(tasks.toList(), at?.let(::at) ?: now, zone)

    @Test
    fun emptyWhenNoOpenTasks() {
        assertEquals(BoardState(null, emptyList(), 0, 0), compose())
        assertEquals(BoardState(null, emptyList(), 0, 0), compose(task(1, completed = "2026-11-17T09:00")))
    }

    @Test
    fun doingTaskIsNext() {
        val board = compose(
            task(1, due = "2026-11-20T18:00", started = "2026-11-17T13:00"),
            task(2, due = "2026-11-17T23:59"),
        )
        assertEquals(1L, board.next!!.taskId)
        assertEquals(TaskStatus.DOING, board.next!!.status)
        assertEquals(listOf(2L), board.today.map { it.taskId })
        assertEquals(0, board.laterCount)
    }

    @Test
    fun mostRecentlyStartedDoingWins() {
        val board = compose(task(1, started = "2026-11-17T10:00"), task(2, started = "2026-11-17T12:00"))
        assertEquals(2L, board.next!!.taskId)
    }

    @Test
    fun earliestDueIsNextWhenNothingDoing() {
        val board = compose(task(1, due = "2026-11-18T09:00"), task(2, due = "2026-11-17T18:00"))
        assertEquals(2L, board.next!!.taskId)
        assertEquals(1, board.laterCount)
        assertTrue(board.today.isEmpty())
    }

    @Test
    fun overdueSortsFirstAndIsFlagged() {
        val board = compose(task(1, due = "2026-11-17T23:59"), task(2, due = "2026-11-16T13:20"))
        assertEquals(2L, board.next!!.taskId)
        assertTrue(board.next!!.overdue)
        assertEquals("已过期 1 天", board.next!!.dueText)
        assertFalse(board.today.single().overdue)
    }

    @Test
    fun undatedFallsBackToOldestCreated() {
        val board = compose(task(1, created = "2026-11-12T08:00"), task(2, created = "2026-11-10T08:00"))
        assertEquals(2L, board.next!!.taskId)
        assertNull(board.next!!.dueText)
        assertEquals(listOf(1L), board.today.map { it.taskId })
    }

    @Test
    fun todayListIsDatedThenUndated() {
        val board = compose(
            task(1, due = "2026-11-17T14:00"),
            task(2, created = "2026-11-10T08:00"),
            task(3, due = "2026-11-17T23:59"),
            task(4, created = "2026-11-12T08:00"),
            task(5, due = "2026-11-17T18:00"),
        )
        assertEquals(1L, board.next!!.taskId)
        assertEquals(listOf(5L, 3L, 2L, 4L), board.today.map { it.taskId })
        assertEquals(0, board.moreTodayCount)
    }

    @Test
    fun capsTodayAtFourAndCountsRest() {
        val tasks = (1L..7L).map { task(it, due = "2026-11-17T1$it:00") }.toTypedArray()
        val board = compose(*tasks)
        assertEquals(1L, board.next!!.taskId)
        assertEquals(listOf(2L, 3L, 4L, 5L), board.today.map { it.taskId })
        assertEquals(2, board.moreTodayCount)
    }

    @Test
    fun laterTasksOnlyCounted() {
        val board = compose(
            task(1, due = "2026-11-17T18:00"),
            task(2, due = "2026-11-18T09:00"),
            task(3, due = "2026-11-20T18:00"),
        )
        assertEquals(2, board.laterCount)
        assertTrue(board.today.isEmpty())
    }

    @Test
    fun itemCarriesEstimateAndStatus() {
        val item = compose(task(1, title = "交实验报告", due = "2026-11-17T23:59", est = 120)).next!!
        assertEquals(BoardItem(1, "交实验报告", "今天 23:59 截止", "约2h", TaskStatus.TODO, false), item)
    }

    @Test
    fun midnightRolloverMakesYesterdayOverdue() {
        val board = compose(
            task(1, due = "2026-11-17T23:59"),
            task(2, due = "2026-11-18T09:00"),
            at = "2026-11-18T00:01",
        )
        assertEquals(1L, board.next!!.taskId)
        assertTrue(board.next!!.overdue)
        assertEquals("已过期 2 分钟", board.next!!.dueText)
        assertEquals("今天 09:00 截止", board.today.single().dueText)
        assertEquals(0, board.laterCount)
    }
}
