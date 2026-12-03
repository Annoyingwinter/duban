package com.duban.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.duban.app.core.TaskSource
import com.duban.app.core.TaskTitle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant

@Entity(tableName = "pending_items")
data class PendingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val dueAt: Long?,
    val estimateMinutes: Int?,
    val source: String,
    val origin: String,
    val originalText: String,
    val createdAt: Long,
    val state: String,
    val aiParsed: Boolean,
    val resolvedAt: Long?,
)

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val name: String,
    val lastSeenAt: Long,
    val whitelisted: Boolean,
)

/** Adds the two capture tables without touching the user's tasks. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `pending_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`title` TEXT NOT NULL, `dueAt` INTEGER, `estimateMinutes` INTEGER, `source` TEXT NOT NULL, " +
                "`origin` TEXT NOT NULL, `originalText` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                "`state` TEXT NOT NULL, `aiParsed` INTEGER NOT NULL, `resolvedAt` INTEGER)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `conversations` (`name` TEXT NOT NULL, `lastSeenAt` INTEGER NOT NULL, " +
                "`whitelisted` INTEGER NOT NULL, PRIMARY KEY(`name`))",
        )
    }
}

@Dao
interface PendingDao {
    @Query("SELECT * FROM pending_items WHERE state = 'PENDING' ORDER BY createdAt DESC")
    fun observePending(): Flow<List<PendingEntity>>

    @Query("SELECT * FROM pending_items WHERE id = :id")
    suspend fun get(id: Long): PendingEntity?

    @Insert
    suspend fun insertAll(rows: List<PendingEntity>)

    @Query("UPDATE pending_items SET title = :title, dueAt = :dueAt WHERE id = :id")
    suspend fun edit(id: Long, title: String, dueAt: Long?)

    @Query("UPDATE pending_items SET state = :state, resolvedAt = :at WHERE id = :id")
    suspend fun resolve(id: Long, state: String, at: Long)

    @Query("DELETE FROM pending_items WHERE state != 'PENDING' AND resolvedAt < :cutoff")
    suspend fun purgeResolvedBefore(cutoff: Long)

    @Query("SELECT originalText FROM pending_items WHERE createdAt >= :cutoff AND originalText != ''")
    suspend fun originalTextsSince(cutoff: Long): List<String>

    @Query("UPDATE pending_items SET originalText = '' WHERE originalText != '' AND createdAt < :cutoff")
    suspend fun scrubOriginalTextBefore(cutoff: Long)

    @Query("DELETE FROM pending_items")
    suspend fun clearAll()
}

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY whitelisted DESC, lastSeenAt DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query("INSERT OR IGNORE INTO conversations (name, lastSeenAt, whitelisted) VALUES (:name, :at, 0)")
    suspend fun insertIfNew(name: String, at: Long)

    @Query("UPDATE conversations SET lastSeenAt = :at WHERE name = :name")
    suspend fun touch(name: String, at: Long)

    @Transaction
    suspend fun seen(name: String, at: Long) {
        insertIfNew(name, at)
        touch(name, at)
    }

    @Query("UPDATE conversations SET whitelisted = :value WHERE name = :name")
    suspend fun setWhitelisted(name: String, value: Boolean)

    @Query("UPDATE conversations SET whitelisted = :value WHERE name IN (:names)")
    suspend fun setWhitelistedMany(names: List<String>, value: Boolean)

    @Query("SELECT whitelisted FROM conversations WHERE name = :name")
    suspend fun isWhitelisted(name: String): Boolean?

    @Query("SELECT * FROM conversations WHERE whitelisted = 0")
    suspend fun nonWhitelisted(): List<ConversationEntity>

    @Query("DELETE FROM conversations WHERE whitelisted = 0")
    suspend fun deleteNonWhitelisted()

    @Transaction
    suspend fun clearNonWhitelisted(): List<ConversationEntity> {
        val removed = nonWhitelisted()
        deleteNonWhitelisted()
        return removed
    }

    // IGNORE: a conversation that came back with a new notification meanwhile keeps its fresh row.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(rows: List<ConversationEntity>)
}

private fun PendingEntity.toDomain() = PendingItem(
    id = id,
    title = title,
    dueAt = dueAt?.let(Instant::ofEpochMilli),
    estimateMinutes = estimateMinutes,
    source = TaskSource.entries.firstOrNull { it.name == source } ?: TaskSource.SHARE,
    origin = origin,
    originalText = originalText,
    createdAt = Instant.ofEpochMilli(createdAt),
    state = PendingState.entries.firstOrNull { it.name == state } ?: PendingState.PENDING,
    aiParsed = aiParsed,
)

class RoomPendingStore(private val dao: PendingDao, private val clock: () -> Instant = Instant::now) : PendingStore {
    override fun observePending(): Flow<List<PendingItem>> = dao.observePending().map { rows -> rows.map { it.toDomain() } }

    override suspend fun get(id: Long): PendingItem? = dao.get(id)?.toDomain()

    override suspend fun add(items: List<PendingItem>) = dao.insertAll(
        items.map {
            PendingEntity(
                title = it.title, dueAt = it.dueAt?.toEpochMilli(), estimateMinutes = it.estimateMinutes,
                source = it.source.name, origin = it.origin, originalText = it.originalText,
                createdAt = it.createdAt.toEpochMilli(), state = it.state.name, aiParsed = it.aiParsed, resolvedAt = null,
            )
        },
    )

    override suspend fun edit(id: Long, title: String, dueAt: Instant?) {
        val clean = TaskTitle.normalize(title) ?: return
        dao.edit(id, clean, dueAt?.toEpochMilli())
    }

    override suspend fun resolve(id: Long, state: PendingState) = dao.resolve(id, state.name, clock().toEpochMilli())

    override suspend fun purgeResolvedBefore(cutoff: Instant) {
        val millis = cutoff.toEpochMilli()
        dao.purgeResolvedBefore(millis)
        dao.scrubOriginalTextBefore(millis)
    }

    override suspend fun clearAll() = dao.clearAll()

    override suspend fun originalTextsSince(cutoff: Instant): List<String> = dao.originalTextsSince(cutoff.toEpochMilli())
}

class RoomConversationStore(private val dao: ConversationDao) : ConversationStore {
    override fun observeAll(): Flow<List<Conversation>> = dao.observeAll().map { rows ->
        rows.map { Conversation(it.name, Instant.ofEpochMilli(it.lastSeenAt), it.whitelisted) }
    }

    override suspend fun seen(name: String, at: Instant) = dao.seen(name, at.toEpochMilli())

    override suspend fun setWhitelisted(name: String, value: Boolean) = dao.setWhitelisted(name, value)

    // SQLite caps bound parameters per statement, so very long lists go in chunks.
    override suspend fun setWhitelisted(names: List<String>, value: Boolean) =
        names.chunked(500).forEach { dao.setWhitelistedMany(it, value) }

    override suspend fun isWhitelisted(name: String): Boolean = dao.isWhitelisted(name) == true

    override suspend fun clearNonWhitelisted(): List<Conversation> =
        dao.clearNonWhitelisted().map { Conversation(it.name, Instant.ofEpochMilli(it.lastSeenAt), it.whitelisted) }

    override suspend fun restore(items: List<Conversation>) =
        dao.insertAll(items.map { ConversationEntity(it.name, it.lastSeenAt.toEpochMilli(), it.whitelisted) })
}
