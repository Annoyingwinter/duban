package com.duban.app.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import com.duban.app.core.Task
import com.duban.app.core.TaskSource
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/** Times are epoch milliseconds; source is the enum name. */
@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val note: String,
    val dueAt: Long?,
    val estimateMinutes: Int?,
    val startedAt: Long?,
    val completedAt: Long?,
    val source: String,
    val createdAt: Long,
)

fun TaskEntity.toDomain() = Task(
    id = id,
    title = title,
    note = note,
    dueAt = dueAt?.let(Instant::ofEpochMilli),
    estimateMinutes = estimateMinutes,
    startedAt = startedAt?.let(Instant::ofEpochMilli),
    completedAt = completedAt?.let(Instant::ofEpochMilli),
    // A newer build may have written a source this build does not know.
    source = TaskSource.entries.firstOrNull { it.name == source } ?: TaskSource.MANUAL,
    createdAt = Instant.ofEpochMilli(createdAt),
)

fun Task.toEntity() = TaskEntity(
    id = id,
    title = title,
    note = note,
    dueAt = dueAt?.toEpochMilli(),
    estimateMinutes = estimateMinutes,
    startedAt = startedAt?.toEpochMilli(),
    completedAt = completedAt?.toEpochMilli(),
    source = source.name,
    createdAt = createdAt.toEpochMilli(),
)

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun get(id: Long): TaskEntity?

    @Insert
    suspend fun insert(entity: TaskEntity): Long

    @Update
    suspend fun update(entity: TaskEntity)

    @Query("UPDATE tasks SET startedAt = :at WHERE id = :id AND startedAt IS NULL")
    suspend fun start(id: Long, at: Long)

    @Query("UPDATE tasks SET completedAt = :at WHERE id = :id")
    suspend fun complete(id: Long, at: Long)

    @Query("UPDATE tasks SET completedAt = NULL WHERE id = :id")
    suspend fun reopen(id: Long)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(
    entities = [TaskEntity::class, PendingEntity::class, ConversationEntity::class, CourseEntity::class, ExamEntity::class],
    version = 3,
    exportSchema = false,
)
abstract class DubanDb : RoomDatabase() {
    abstract fun taskDao(): TaskDao
    abstract fun pendingDao(): PendingDao
    abstract fun conversationDao(): ConversationDao
    abstract fun scheduleDao(): ScheduleDao
}
