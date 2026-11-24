package com.duban.app.core

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeSectionerTest {
    private val now = at("2026-11-17T13:20")

    private fun section(vararg tasks: Task) = HomeSectioner.section(tasks.toList(), now, zone)

    @Test
    fun splitsIntoUnifiedTodoAndDoneWithCounts() {
        val s = section(
            task(1, due = "2026-11-17T10:00", order = 2000L), // overdue & today
            task(2, due = "2026-11-17T18:00", order = 1000L), // due today, dragged #1
            task(3, due = "2026-11-19T18:00", order = 3000L), // later
            task(4, order = 500L),                            // undated, dragged above all!
            task(5, completed = "2026-11-17T09:00"),
        )
        assertEquals(listOf(4L, 2L, 1L, 3L), s.todo.map { it.id })
        assertEquals(listOf(5L), s.done.map { it.id })
        assertEquals(2, s.todayCount)
        assertEquals(1, s.overdueCount)
        assertEquals(1, s.totalDoneCount)
    }

    @Test
    fun defaultTieBreakerSortsByDueThenNewestCreated() {
        val s = section(
            task(1, due = "2026-11-20T18:00"),
            task(2, due = "2026-11-18T18:00"),
            task(3, created = "2026-11-10T08:00"),
            task(4, created = "2026-11-12T08:00"),
            task(5, completed = "2026-11-17T09:00"),
            task(6, completed = "2026-11-17T11:00"),
        )
        assertEquals(listOf(2L, 1L, 4L, 3L), s.todo.map { it.id })
        assertEquals(listOf(6L, 5L), s.done.map { it.id })
    }

    @Test
    fun doneIsCappedAt50WhileTrackingTotalCount() {
        val tasks = (1L..60L).map { task(it, completed = "2026-11-16T10:${"%02d".format(it - 1)}") }
        val s = HomeSectioner.section(tasks, now, zone)
        assertEquals(50, s.done.size)
        assertEquals(60, s.totalDoneCount)
        assertEquals(60L, s.done.first().id)
    }
}
