package com.duban.app.data

import com.duban.app.core.Task
import com.duban.app.core.TaskSource
import com.duban.app.core.TaskTitle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant

interface TaskStore {
    fun observeAll(): Flow<List<Task>>

    /** Returns the new id, or null when the title is blank and nothing was stored. */
    suspend fun add(
        title: String,
        dueAt: Instant?,
        estimateMinutes: Int? = null,
        note: String = "",
        source: TaskSource = TaskSource.MANUAL,
    ): Long?

    suspend fun update(task: Task)
    suspend fun complete(id: Long)
    suspend fun reopen(id: Long)
    suspend fun reorder(orderedIds: List<Long>)
    suspend fun delete(id: Long)
    suspend fun clearCompleted()
}

class TaskRepository(
    private val dao: TaskDao,
    private val clock: () -> Instant = Instant::now,
    private val log: (String) -> Unit = {},
) : TaskStore {

    override fun observeAll(): Flow<List<Task>> = dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun add(
        title: String,
        dueAt: Instant?,
        estimateMinutes: Int?,
        note: String,
        source: TaskSource,
    ): Long? {
        val clean = TaskTitle.normalize(title) ?: return null
        val minOrder = dao.minOpenSortOrder()
        val nextOrder = when {
            minOrder == null -> 1000L
            minOrder - 1000L == 0L -> -1000L
            else -> minOrder - 1000L
        }
        val task = Task(
            title = clean,
            note = note.trim(),
            dueAt = dueAt,
            estimateMinutes = estimateMinutes,
            source = source,
            createdAt = clock(),
            sortOrder = nextOrder,
        )
        return dao.insert(task.toEntity())
    }

    override suspend fun update(task: Task) {
        val existing = dao.get(task.id) ?: return
        // A blanked-out title keeps the old one; concurrent completion or reorder changes are preserved.
        val title = TaskTitle.normalize(task.title) ?: existing.title
        dao.update(
            existing.copy(
                title = title,
                note = task.note.trim(),
                dueAt = task.dueAt?.toEpochMilli(),
                estimateMinutes = task.estimateMinutes,
            ),
        )
    }

    override suspend fun complete(id: Long) {
        // The caller is named so "a task finished by itself" can be traced to the screen or button that did it.
        val caller = Throwable().stackTrace.firstOrNull { it.className.startsWith("com.duban") && !it.className.contains("TaskRepository") }
        log("待办 #$id 标为完成，调用方：${caller?.let { "${it.fileName}:${it.lineNumber}" } ?: "未知"}")
        dao.complete(id, clock().toEpochMilli())
    }

    override suspend fun reopen(id: Long) = dao.reopen(id)

    override suspend fun reorder(orderedIds: List<Long>) {
        if (orderedIds.isEmpty()) return
        dao.reorder(orderedIds.distinct())
    }

    override suspend fun delete(id: Long) = dao.delete(id)

    override suspend fun clearCompleted() = dao.clearCompleted()
}
