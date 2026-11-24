package com.duban.app.core

import java.time.Instant
import java.time.ZoneId

data class HomeSections(
    val todo: List<Task>,
    val done: List<Task>,
    val todayCount: Int = 0,
    val overdueCount: Int = 0,
    val totalDoneCount: Int = done.size,
) {
    val isEmpty: Boolean
        get() = todo.isEmpty() && done.isEmpty()

    companion object {
        val EMPTY = HomeSections(emptyList(), emptyList())
    }
}

/** Splits tasks into custom-ordered open items and recently completed items. */
object HomeSectioner {
    const val MAX_DONE = 50

    fun section(tasks: List<Task>, now: Instant, zone: ZoneId): HomeSections {
        val startOfTomorrow = now.atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant()
        val open = tasks.filter { !it.isDone }.sortedWith(TaskOrder.openComparator)
        val allDone = tasks.filter { it.isDone }.sortedByDescending { it.completedAt }
        return HomeSections(
            todo = open,
            done = allDone.take(MAX_DONE),
            todayCount = open.count { it.dueAt != null && it.dueAt < startOfTomorrow },
            overdueCount = open.count { it.dueAt != null && !it.dueAt.isAfter(now) },
            totalDoneCount = allDone.size,
        )
    }
}
