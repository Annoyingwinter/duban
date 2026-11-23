package com.duban.app.core

import java.time.Instant

/** Stored by name, so new values can be added anywhere in the list. */
enum class TaskSource { MANUAL, WECHAT, QQ, APP, SHARE, COURSE, EXAM }

enum class TaskStatus { TODO, DOING, DONE }

data class Task(
    val id: Long = 0,
    val title: String,
    val note: String = "",
    val dueAt: Instant? = null,
    val estimateMinutes: Int? = null,
    val startedAt: Instant? = null,
    val completedAt: Instant? = null,
    val source: TaskSource = TaskSource.MANUAL,
    val createdAt: Instant,
) {
    val status: TaskStatus
        get() = when {
            completedAt != null -> TaskStatus.DONE
            startedAt != null -> TaskStatus.DOING
            else -> TaskStatus.TODO
        }
}

object TaskTitle {
    const val MAX = 200
    private val lineBreaks = Regex("\\s*[\\r\\n]+\\s*")

    /** Returns the title as stored, or null when nothing is left to store. */
    fun normalize(raw: String): String? =
        raw.replace(lineBreaks, " ").trim().take(MAX).ifEmpty { null }
}
