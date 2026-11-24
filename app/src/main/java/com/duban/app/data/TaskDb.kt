package com.duban.app.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.duban.app.core.Task
import com.duban.app.core.TaskSource
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/** Times are epoch milliseconds; source is the enum name. [startedAt] stays nullable for schema compatibility. */
@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val note: String,
    val dueAt: Long?,
    val estimateMinutes: Int?,
    val startedAt: Long? = null,
    val completedAt: Long?,
    val source: String,
    val createdAt: Long,
    val sortOrder: Long = 0,
)

/** Adds custom drag-and-drop sort order while seeding existing open tasks by deadline then creation time. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `tasks` ADD COLUMN `sortOrder` INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "UPDATE `tasks` SET `sortOrder` = CASE " +
                "WHEN `completedAt` IS NOT NULL THEN 0 " +
                "WHEN `dueAt` IS NOT NULL THEN `dueAt` " +
                "ELSE 9000000000000 - (`createdAt` / 1000) END",
        )
    }
}

fun TaskEntity.toDomain() = Task(
    id = id,
    title = title,
    note = note,
    dueAt = dueAt?.let(Instant::ofEpochMilli),
    estimateMinutes = estimateMinutes,
    completedAt = completedAt?.let(Instant::ofEpochMilli),
    // A newer build may have written a source this build does not know.
    source = TaskSource.entries.firstOrNull { it.name == source } ?: TaskSource.MANUAL,
    createdAt = Instant.ofEpochMilli(createdAt),
    sortOrder = sortOrder,
)

fun Task.toEntity() = TaskEntity(
    id = id,
    title = title,
    note = note,
    dueAt = dueAt?.toEpochMilli(),
    estimateMinutes = estimateMinutes,
    startedAt = null,
    completedAt = completedAt?.toEpochMilli(),
    source = source.name,
    createdAt = createdAt.toEpochMilli(),
    sortOrder = sortOrder,
)

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY sortOrder ASC, createdAt DESC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun get(id: Long): TaskEntity?

    @Query("SELECT MIN(sortOrder) FROM tasks WHERE completedAt IS NULL")
    suspend fun minOpenSortOrder(): Long?

    @Insert
    suspend fun insert(entity: TaskEntity): Long

    @Update
    suspend fun update(entity: TaskEntity)

    @Query("UPDATE tasks SET completedAt = :at, startedAt = NULL WHERE id = :id")
    suspend fun complete(id: Long, at: Long)

    @Query("UPDATE tasks SET completedAt = NULL, startedAt = NULL WHERE id = :id")
    suspend fun reopen(id: Long)

    @Query("UPDATE tasks SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun setSortOrder(id: Long, sortOrder: Long)

    @Transaction
    suspend fun reorder(orderedIds: List<Long>) {
        orderedIds.forEachIndexed { index, id ->
            setSortOrder(id, (index + 1) * 1000L)
        }
    }

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM tasks WHERE completedAt IS NOT NULL")
    suspend fun clearCompleted()
}

@Database(
    entities = [TaskEntity::class, PendingEntity::class, ConversationEntity::class, CourseEntity::class, ExamEntity::class],
    version = 4,
    exportSchema = false,
)
abstract class DubanDb : RoomDatabase() {
    abstract fun taskDao(): TaskDao
    abstract fun pendingDao(): PendingDao
    abstract fun conversationDao(): ConversationDao
    abstract fun scheduleDao(): ScheduleDao
}
