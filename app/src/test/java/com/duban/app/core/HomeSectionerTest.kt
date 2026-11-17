package com.duban.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeSectionerTest {
    private val now = at("2026-11-17T13:20")

    private fun section(vararg tasks: Task) = HomeSectioner.section(tasks.toList(), now, zone)

    @Test
    fun eachTaskLandsInOneSection() {
        val s = section(
            task(1, started = "2026-11-17T10:00"),
            task(2, due = "2026-11-17T18:00"),
            task(3, due = "2026-11-19T18:00"),
            task(4),
            task(5, completed = "2026-11-17T09:00"),
        )
        assertEquals(listOf(1L), s.doing.map { it.id })
        assertEquals(listOf(2L), s.today.map { it.id })
        assertEquals(listOf(3L), s.later.map { it.id })
        assertEquals(listOf(4L), s.undated.map { it.id })
        assertEquals(listOf(5L), s.done.map { it.id })
    }

    @Test
    fun overdueTodoBelongsToToday() {
        val s = section(task(1, due = "2026-11-15T18:00"), task(2, due = "2026-11-17T23:59"))
        assertEquals(listOf(1L, 2L), s.today.map { it.id })
        assertTrue(s.later.isEmpty())
    }

    @Test
    fun sectionsAreSorted() {
        val s = section(
            task(1, started = "2026-11-17T10:00"),
            task(2, started = "2026-11-17T12:00"),
            task(3, due = "2026-11-20T18:00"),
            task(4, due = "2026-11-18T18:00"),
            task(5, created = "2026-11-10T08:00"),
            task(6, created = "2026-11-12T08:00"),
            task(7, completed = "2026-11-17T09:00"),
            task(8, completed = "2026-11-17T11:00"),
        )
        assertEquals(listOf(2L, 1L), s.doing.map { it.id })
        assertEquals(listOf(4L, 3L), s.later.map { it.id })
        assertEquals(listOf(6L, 5L), s.undated.map { it.id })
        assertEquals(listOf(8L, 7L), s.done.map { it.id })
    }

    @Test
    fun doneIsCappedAt50() {
        val tasks = (1L..60L).map { task(it, completed = "2026-11-16T10:${"%02d".format(it - 1)}") }
        val done = HomeSectioner.section(tasks, now, zone).done
        assertEquals(50, done.size)
        assertEquals(60L, done.first().id)
    }
}
