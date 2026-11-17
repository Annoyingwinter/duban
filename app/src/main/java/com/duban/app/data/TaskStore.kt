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
    suspend fun start(id: Long)
    suspend fun complete(id: Long)
    suspend fun reopen(id: Long)
    suspend fun delete(id: Long)
}

class TaskRepository(
    private val dao: TaskDao,
    private val clock: () -> Instant = Instant::now,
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
        val task = Task(
            title = clean,
            note = note.trim(),
            dueAt = dueAt,
            estimateMinutes = estimateMinutes,
            source = source,
            createdAt = clock(),
        )
        return dao.insert(task.toEntity())
    }

    override suspend fun update(task: Task) {
        val existing = dao.get(task.id) ?: return
        // A blanked-out title keeps the old one instead of leaving a nameless task.
        val title = TaskTitle.normalize(task.title) ?: existing.title
        dao.update(task.copy(title = title, note = task.note.trim()).toEntity())
    }

    override suspend fun start(id: Long) = dao.start(id, clock().toEpochMilli())

    override suspend fun complete(id: Long) = dao.complete(id, clock().toEpochMilli())

    override suspend fun reopen(id: Long) = dao.reopen(id)

    override suspend fun delete(id: Long) = dao.delete(id)
}
