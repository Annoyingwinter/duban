package com.duban.app.core

import java.time.Instant

/** Stored by name, so new values can be added anywhere in the list. */
enum class TaskSource { MANUAL, WECHAT, QQ, APP, SHARE, COURSE, EXAM }

enum class TaskStatus { TODO, DONE }

data class Task(
    val id: Long = 0,
    val title: String,
    val note: String = "",
    val dueAt: Instant? = null,
    val estimateMinutes: Int? = null,
    val completedAt: Instant? = null,
    val source: TaskSource = TaskSource.MANUAL,
    val createdAt: Instant,
    val sortOrder: Long = 0L,
) {
    val isDone: Boolean
        get() = completedAt != null

    val status: TaskStatus
        get() = if (completedAt != null) TaskStatus.DONE else TaskStatus.TODO
}

/**
 * Shared ordering rules for open tasks across HomeScreen and LockBoard:
 * 1. Explicit custom [Task.sortOrder] (smaller first), set by drag-and-drop or task creation.
 * 2. When [Task.sortOrder] ties (e.g. default 0), dated tasks come first by earliest [Task.dueAt],
 *    followed by undated tasks by newest [Task.createdAt].
 */
object TaskOrder {
    val openComparator: Comparator<Task> = Comparator { a, b ->
        val byOrder = a.sortOrder.compareTo(b.sortOrder)
        if (byOrder != 0) return@Comparator byOrder
        compareByDeadline(a, b)
    }

    val deadlineComparator: Comparator<Task> = Comparator { a, b ->
        val byDue = compareByDeadline(a, b)
        if (byDue != 0) byDue else a.sortOrder.compareTo(b.sortOrder)
    }

    private fun compareByDeadline(a: Task, b: Task): Int = when {
        a.dueAt != null && b.dueAt != null -> {
            val byDue = a.dueAt.compareTo(b.dueAt)
            if (byDue != 0) byDue else b.createdAt.compareTo(a.createdAt)
        }
        a.dueAt != null -> -1
        b.dueAt != null -> 1
        else -> b.createdAt.compareTo(a.createdAt)
    }.let { cmp -> if (cmp != 0) cmp else a.id.compareTo(b.id) }

    fun isSortedByDeadline(tasks: List<Task>): Boolean {
        if (tasks.size < 2) return true
        val expected = tasks.sortedWith(deadlineComparator).map { it.id }
        return tasks.map { it.id } == expected
    }
}

object TaskTitle {
    const val MAX = 200
    private val lineBreaks = Regex("\\s*[\\r\\n]+\\s*")

    /** Returns the title as stored, or null when nothing is left to store. */
    fun normalize(raw: String): String? =
        raw.replace(lineBreaks, " ").trim().take(MAX).ifEmpty { null }
}
