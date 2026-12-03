package com.duban.app.data

import com.duban.app.core.TaskSource
import kotlinx.coroutines.flow.Flow
import java.time.Instant

enum class PendingState { PENDING, ACCEPTED, IGNORED }

/** Something captured for the user that has not become a task yet. */
data class PendingItem(
    val id: Long = 0,
    val title: String,
    val dueAt: Instant?,
    val estimateMinutes: Int?,
    val source: TaskSource,
    /** Conversation name, or "分享". */
    val origin: String,
    val originalText: String,
    val createdAt: Instant,
    val state: PendingState = PendingState.PENDING,
    /** False when the model could not be used and the title is just the original text. */
    val aiParsed: Boolean,
)

interface PendingStore {
    fun observePending(): Flow<List<PendingItem>>
    suspend fun get(id: Long): PendingItem?
    suspend fun add(items: List<PendingItem>)
    suspend fun edit(id: Long, title: String, dueAt: Instant?)
    suspend fun resolve(id: Long, state: PendingState)
    suspend fun purgeResolvedBefore(cutoff: Instant)
    suspend fun clearAll()
    /** Original texts of items created at/after [cutoff], in any state — for catch-up de-duplication. */
    suspend fun originalTextsSince(cutoff: Instant): List<String>
}

/** A chat conversation that has produced a notification. Only its name is kept. */
data class Conversation(val name: String, val lastSeenAt: Instant, val whitelisted: Boolean)

interface ConversationStore {
    fun observeAll(): Flow<List<Conversation>>
    suspend fun seen(name: String, at: Instant)
    suspend fun setWhitelisted(name: String, value: Boolean)
    suspend fun setWhitelisted(names: List<String>, value: Boolean)
    suspend fun isWhitelisted(name: String): Boolean
    /** Removes the unticked conversations and returns them, so the removal can be undone. */
    suspend fun clearNonWhitelisted(): List<Conversation>
    suspend fun restore(items: List<Conversation>)
}
