package com.duban.app.core

import java.time.Instant
import java.time.ZoneId

data class HomeSections(
    val doing: List<Task>,
    val today: List<Task>,
    val later: List<Task>,
    val undated: List<Task>,
    val done: List<Task>,
) {
    val isEmpty: Boolean
        get() = doing.isEmpty() && today.isEmpty() && later.isEmpty() && undated.isEmpty() && done.isEmpty()

    companion object {
        val EMPTY = HomeSections(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
    }
}

/** Groups tasks for the home list. Every task lands in exactly one section. */
object HomeSectioner {
    const val MAX_DONE = 50

    fun section(tasks: List<Task>, now: Instant, zone: ZoneId): HomeSections {
        val startOfTomorrow = now.atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant()
        val todo = tasks.filter { it.status == TaskStatus.TODO }
        return HomeSections(
            doing = tasks.filter { it.status == TaskStatus.DOING }.sortedByDescending { it.startedAt },
            today = todo.filter { it.dueAt != null && it.dueAt < startOfTomorrow }.sortedBy { it.dueAt },
            later = todo.filter { it.dueAt != null && it.dueAt >= startOfTomorrow }.sortedBy { it.dueAt },
            undated = todo.filter { it.dueAt == null }.sortedByDescending { it.createdAt },
            done = tasks.filter { it.status == TaskStatus.DONE }.sortedByDescending { it.completedAt }.take(MAX_DONE),
        )
    }
}
