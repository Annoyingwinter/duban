package com.duban.app.data

import com.duban.app.core.Task
import com.duban.app.core.TaskSource
import com.duban.app.core.at
import org.junit.Assert.assertEquals
import org.junit.Test

class TaskMappingTest {
    @Test
    fun roundTripKeepsAllFieldsIncludingSortOrder() {
        val task = Task(
            id = 7,
            title = "交实验报告",
            note = "带封面",
            dueAt = at("2026-11-17T23:59"),
            estimateMinutes = 120,
            completedAt = at("2026-11-17T22:10"),
            source = TaskSource.WECHAT,
            createdAt = at("2026-11-16T09:00"),
            sortOrder = 3000L,
        )
        assertEquals(task, task.toEntity().toDomain())
    }

    @Test
    fun roundTripKeepsNulls() {
        val task = Task(id = 1, title = "a", createdAt = at("2026-11-16T09:00"))
        assertEquals(task, task.toEntity().toDomain())
    }

    @Test
    fun unknownSourceFallsBackToManual() {
        val entity = Task(id = 1, title = "a", createdAt = at("2026-11-16T09:00")).toEntity().copy(source = "SOMETHING_NEW")
        assertEquals(TaskSource.MANUAL, entity.toDomain().source)
    }
}
