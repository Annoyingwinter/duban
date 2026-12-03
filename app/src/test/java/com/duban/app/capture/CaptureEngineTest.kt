package com.duban.app.capture

import com.duban.app.ai.AiChat
import com.duban.app.ai.AiResult
import com.duban.app.core.Incoming
import com.duban.app.core.MessageBuffer
import com.duban.app.core.Task
import com.duban.app.core.TaskSource
import com.duban.app.core.at
import com.duban.app.core.zone
import com.duban.app.data.Conversation
import com.duban.app.data.ConversationStore
import com.duban.app.data.PendingItem
import com.duban.app.data.PendingState
import com.duban.app.data.PendingStore
import com.duban.app.data.TaskStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class CaptureEngineTest {
    private val oneItem = """{"items":[{"title":"交实验报告","due":"2026-11-20T18:00","estimate_minutes":120}]}"""
    private val suspect = Incoming("高数二班", "张三", "实验报告周五 18 点前提交")

    private class FakeAi(var reply: AiResult) : AiChat {
        val calls = mutableListOf<Pair<String, Int>>()
        override suspend fun chat(system: String, user: String, images: List<ByteArray>): AiResult {
            calls += user to images.size
            return reply
        }
    }

    private class MemPending : PendingStore {
        val rows = MutableStateFlow<List<PendingItem>>(emptyList())
        override fun observePending(): Flow<List<PendingItem>> = rows.map { list -> list.filter { it.state == PendingState.PENDING } }
        override suspend fun get(id: Long) = rows.value.firstOrNull { it.id == id }
        override suspend fun add(items: List<PendingItem>) {
            rows.value += items.mapIndexed { i, item -> item.copy(id = rows.value.size + i + 1L) }
        }
        override suspend fun edit(id: Long, title: String, dueAt: Instant?) {
            rows.value = rows.value.map { if (it.id == id) it.copy(title = title, dueAt = dueAt) else it }
        }
        override suspend fun resolve(id: Long, state: PendingState) {
            rows.value = rows.value.map { if (it.id == id) it.copy(state = state) else it }
        }
        override suspend fun purgeResolvedBefore(cutoff: Instant) = Unit
        override suspend fun clearAll() { rows.value = emptyList() }
        override suspend fun originalTextsSince(cutoff: Instant): List<String> =
            rows.value.filter { !it.createdAt.isBefore(cutoff) }.map { it.originalText }
    }

    private class MemConversations(vararg whitelisted: String) : ConversationStore {
        val seen = mutableListOf<String>()
        private val white = whitelisted.toMutableSet()
        override fun observeAll(): Flow<List<Conversation>> = MutableStateFlow(emptyList())
        override suspend fun seen(name: String, at: Instant) { seen += name }
        override suspend fun setWhitelisted(name: String, value: Boolean) { if (value) white += name else white -= name }
        override suspend fun setWhitelisted(names: List<String>, value: Boolean) = names.forEach { setWhitelisted(it, value) }
        override suspend fun isWhitelisted(name: String) = name in white
        override suspend fun clearNonWhitelisted(): List<Conversation> {
            seen.retainAll(white)
            return emptyList()
        }
        override suspend fun restore(items: List<Conversation>) = Unit
    }

    private class MemTasks : TaskStore {
        val rows = MutableStateFlow<List<Task>>(emptyList())
        override fun observeAll(): Flow<List<Task>> = rows
        override suspend fun add(title: String, dueAt: Instant?, estimateMinutes: Int?, note: String, source: TaskSource): Long {
            val id = rows.value.size + 1L
            rows.value += Task(id, title, note, dueAt, estimateMinutes, source = source, createdAt = Instant.EPOCH)
            return id
        }
        override suspend fun update(task: Task) { rows.value = rows.value.map { if (it.id == task.id) task else it } }
        override suspend fun complete(id: Long) = Unit
        override suspend fun reopen(id: Long) = Unit
        override suspend fun reorder(orderedIds: List<Long>) = Unit
        override suspend fun delete(id: Long) = Unit
        override suspend fun clearCompleted() = Unit
    }

    private class Rig(
        reply: AiResult,
        vararg whitelisted: String,
        var enabled: Boolean = true,
        var whitelistOnly: Boolean = false,
    ) {
        val ai = FakeAi(reply)
        val pending = MemPending()
        val conversations = MemConversations(*whitelisted)
        val tasks = MemTasks()
        var millis = at("2026-11-17T13:20").toEpochMilli()
        val engine = CaptureEngine(
            ai, pending, conversations, tasks,
            captureEnabled = { enabled },
            whitelistOnly = { whitelistOnly },
            clock = { Instant.ofEpochMilli(millis) },
            zone = zone,
            buffer = MessageBuffer(quietMillis = 45_000, maxBatch = 10),
        )

        suspend fun flushAfterQuiet() {
            millis += 60_000
            engine.flushDue()
        }
    }

    @Test
    fun byDefault_everyConversationIsRead() = runTest {
        val rig = Rig(AiResult.Ok(oneItem))
        rig.engine.onNotification(suspect)
        rig.flushAfterQuiet()
        assertEquals(1, rig.pending.rows.value.size)
    }

    @Test
    fun notWhitelisted_neverReachesModel() = runTest {
        val rig = Rig(AiResult.Ok(oneItem), whitelistOnly = true)
        rig.engine.onNotification(suspect)
        rig.flushAfterQuiet()
        assertTrue(rig.ai.calls.isEmpty())
        assertTrue(rig.pending.rows.value.isEmpty())
        assertEquals(listOf("高数二班"), rig.conversations.seen)
    }

    @Test
    fun captureDisabled_neverReachesModel() = runTest {
        val rig = Rig(AiResult.Ok(oneItem), "高数二班", enabled = false)
        rig.engine.onNotification(suspect)
        rig.flushAfterQuiet()
        assertTrue(rig.ai.calls.isEmpty())
    }

    @Test
    fun nonSuspect_isDropped() = runTest {
        val rig = Rig(AiResult.Ok(oneItem), "高数二班")
        rig.engine.onNotification(Incoming("高数二班", "张三", "哈哈哈"))
        rig.flushAfterQuiet()
        assertTrue(rig.ai.calls.isEmpty())
        assertNull(rig.engine.nextDueAt())
    }

    @Test
    fun whitelistedSuspect_becomesPending() = runTest {
        val rig = Rig(AiResult.Ok(oneItem), "高数二班")
        rig.engine.onNotification(suspect)
        assertTrue(rig.ai.calls.isEmpty())
        rig.flushAfterQuiet()
        val item = rig.pending.rows.value.single()
        assertEquals("交实验报告", item.title)
        assertEquals(at("2026-11-20T18:00"), item.dueAt)
        assertEquals(120, item.estimateMinutes)
        assertEquals("高数二班", item.origin)
        assertEquals("张三: 实验报告周五 18 点前提交", item.originalText)
        assertEquals(TaskSource.WECHAT, item.source)
        assertTrue(item.aiParsed)
        assertEquals(1, rig.ai.calls.size)
    }

    @Test
    fun qqMessage_keepsItsSource() = runTest {
        val rig = Rig(AiResult.Ok(oneItem), "QQ · 高数群")
        rig.engine.onNotification(Incoming("QQ · 高数群", "张三", "实验报告周五前提交", TaskSource.QQ))
        rig.flushAfterQuiet()
        val item = rig.pending.rows.value.single()
        assertEquals(TaskSource.QQ, item.source)
        assertEquals("QQ · 高数群", item.origin)
    }

    @Test
    fun modelFailure_keepsOriginalText() = runTest {
        val rig = Rig(AiResult.Failed("HTTP 500"), "高数二班")
        rig.engine.onNotification(suspect)
        rig.flushAfterQuiet()
        val item = rig.pending.rows.value.single()
        assertEquals("张三: 实验报告周五 18 点前提交", item.title)
        assertFalse(item.aiParsed)
        // Even without the model, the local fallback recovers the exact clock time from the sentence.
        assertEquals(at("2026-11-20T18:00"), item.dueAt)
    }

    @Test
    fun longOriginalIsCutTo40ForTheTitle() = runTest {
        val rig = Rig(AiResult.Failed("断网"), "高数二班")
        rig.engine.onNotification(Incoming("高数二班", null, "提交".repeat(40)))
        rig.flushAfterQuiet()
        assertEquals(40, rig.pending.rows.value.single().title.length)
    }

    @Test
    fun unparseableContent_keepsOriginalText() = runTest {
        val rig = Rig(AiResult.Ok("不是 json"), "高数二班")
        rig.engine.onNotification(suspect)
        rig.flushAfterQuiet()
        assertFalse(rig.pending.rows.value.single().aiParsed)
    }

    @Test
    fun emptyItems_createsNothing() = runTest {
        val rig = Rig(AiResult.Ok("""{"items":[]}"""), "高数二班")
        rig.engine.onNotification(suspect)
        rig.flushAfterQuiet()
        assertTrue(rig.pending.rows.value.isEmpty())
    }

    @Test
    fun share_goesStraightToModel() = runTest {
        val rig = Rig(AiResult.Ok(oneItem))
        rig.engine.onShare("哈哈哈", listOf(ByteArray(3)))
        val item = rig.pending.rows.value.single()
        assertEquals(TaskSource.SHARE, item.source)
        assertEquals("分享", item.origin)
        assertEquals(1, rig.ai.calls.single().second)
    }

    @Test
    fun emptyShare_isIgnored() = runTest {
        val rig = Rig(AiResult.Ok(oneItem))
        rig.engine.onShare("  ", emptyList())
        assertTrue(rig.ai.calls.isEmpty())
    }

    @Test
    fun accept_createsTaskWithSource() = runTest {
        val rig = Rig(AiResult.Ok(oneItem), "高数二班")
        rig.engine.onNotification(suspect)
        rig.flushAfterQuiet()
        rig.engine.accept(rig.pending.rows.value.single().id)
        val task = rig.tasks.rows.value.single()
        assertEquals("交实验报告", task.title)
        assertEquals(TaskSource.WECHAT, task.source)
        assertEquals(at("2026-11-20T18:00"), task.dueAt)
        assertEquals(PendingState.ACCEPTED, rig.pending.rows.value.single().state)
    }

    @Test
    fun acceptEdited_updatesAndAcceptsAtomically() = runTest {
        val rig = Rig(AiResult.Ok(oneItem), "高数二班")
        rig.engine.onNotification(suspect)
        rig.flushAfterQuiet()
        val id = rig.pending.rows.value.single().id
        rig.engine.acceptEdited(id, "交物理实验报告", at("2026-11-21T12:00"))
        val task = rig.tasks.rows.value.single()
        assertEquals("交物理实验报告", task.title)
        assertEquals(at("2026-11-21T12:00"), task.dueAt)
        assertEquals(PendingState.ACCEPTED, rig.pending.rows.value.single().state)
    }

    @Test
    fun ignore_createsNoTask() = runTest {
        val rig = Rig(AiResult.Ok(oneItem), "高数二班")
        rig.engine.onNotification(suspect)
        rig.flushAfterQuiet()
        rig.engine.ignore(rig.pending.rows.value.single().id)
        assertTrue(rig.tasks.rows.value.isEmpty())
        assertEquals(PendingState.IGNORED, rig.pending.rows.value.single().state)
    }

    @Test
    fun refine_updatesOnlyOnSingleItem() = runTest {
        val rig = Rig(AiResult.Ok(oneItem))
        val id = rig.tasks.add("周五前交实验报告", null)
        rig.engine.refineQuickAdd(id, "周五前交实验报告")
        assertEquals(at("2026-11-20T18:00"), rig.tasks.rows.value.single().dueAt)
        assertEquals("交实验报告", rig.tasks.rows.value.single().title)

        val two = Rig(AiResult.Ok("""{"items":[{"title":"a"},{"title":"b"}]}"""))
        val other = two.tasks.add("买菜做饭", null)
        two.engine.refineQuickAdd(other, "买菜做饭")
        assertEquals("买菜做饭", two.tasks.rows.value.single().title)
    }

    @Test
    fun refine_keepsDueAndManualTitleEdits() = runTest {
        val rig = Rig(AiResult.Ok(oneItem))
        // User picked an explicit non-23:59 clock time via picker: must be preserved.
        val id = rig.tasks.add("周五前交实验报告", at("2026-11-18T16:30"))
        val existing = rig.tasks.rows.value.single()
        rig.tasks.update(existing.copy(title = "手改：大物实验报告"))
        rig.engine.refineQuickAdd(id, "周五前交实验报告")
        val after = rig.tasks.rows.value.single()
        assertEquals("手改：大物实验报告", after.title)
        assertEquals(at("2026-11-18T16:30"), after.dueAt)
        assertEquals(120, after.estimateMinutes)
    }

    @Test
    fun refine_upgradesDateOnly2359ChipWhenSentenceHasExactClock() = runTest {
        val reply = """{"items":[{"title":"到体育馆参加室内测试","due":"2026-11-17T14:08","estimate_minutes":null}]}"""
        val rig = Rig(AiResult.Ok(reply))
        // User tapped "今天" chip (23:59 placeholder) and typed an exact time in the sentence:
        val id = rig.tasks.add("下午2点08到体育馆参加室内测试", at("2026-11-17T23:59"))
        rig.engine.refineQuickAdd(id, "下午2点08到体育馆参加室内测试")
        val after = rig.tasks.rows.value.single()
        assertEquals("到体育馆参加室内测试", after.title)
        assertEquals(at("2026-11-17T14:08"), after.dueAt)
    }

    @Test
    fun notification_recoversExactTimeWhenModelDropsDue() = runTest {
        val droppedDueReply = """{"items":[{"title":"到体育馆七号门1314房间参加室内测试","due":null}]}"""
        val rig = Rig(AiResult.Ok(droppedDueReply), "2026-2027学年科创班")
        assertTrue(rig.engine.onNotification(Incoming("2026-2027学年科创班", "班长", "2点08分到体育馆七号门1314房间参加室内测试")))
        rig.flushAfterQuiet()
        val item = rig.pending.rows.value.single()
        assertEquals("到体育馆七号门1314房间参加室内测试", item.title)
        assertEquals(at("2026-11-17T14:08"), item.dueAt)
    }

    @Test
    fun onNotification_returnsFalseWhenDroppedOrDuplicate() = runTest {
        val rig = Rig(AiResult.Ok(oneItem))
        assertFalse(rig.engine.onNotification(Incoming("闲聊群", "张三", "哈哈哈")))
        assertTrue(rig.engine.onNotification(suspect))
        assertFalse(rig.engine.onNotification(suspect))
    }

    @Test
    fun catchUp_freshMessage_becomesPending() = runTest {
        val rig = Rig(AiResult.Ok(oneItem))
        assertTrue(rig.engine.onCatchUp(suspect, rig.millis - 60_000))
        rig.flushAfterQuiet()
        assertEquals("交实验报告", rig.pending.rows.value.single().title)
    }

    @Test
    fun catchUp_staleNotification_isSkipped() = runTest {
        val rig = Rig(AiResult.Ok(oneItem))
        assertFalse(rig.engine.onCatchUp(suspect, rig.millis - 16 * 60_000))
        rig.flushAfterQuiet()
        assertTrue(rig.ai.calls.isEmpty())
        assertTrue(rig.pending.rows.value.isEmpty())
    }

    @Test
    fun catchUp_alreadyPending_isNotDuplicated() = runTest {
        val rig = Rig(AiResult.Ok(oneItem))
        rig.engine.onNotification(suspect)
        rig.flushAfterQuiet()
        assertEquals(1, rig.pending.rows.value.size)
        assertFalse(rig.engine.onCatchUp(suspect, rig.millis - 60_000))
        rig.flushAfterQuiet()
        assertEquals(1, rig.pending.rows.value.size)
    }

    @Test
    fun catchUp_recentlyAcceptedTask_isNotReSuggested() = runTest {
        val rig = Rig(AiResult.Ok(oneItem))
        rig.engine.onNotification(suspect)
        rig.flushAfterQuiet()
        rig.engine.accept(rig.pending.rows.value.single().id)
        // MemTasks stamps EPOCH; make the task recent, as the real repository does.
        rig.tasks.rows.value = rig.tasks.rows.value.map { it.copy(createdAt = Instant.ofEpochMilli(rig.millis)) }
        assertFalse(rig.engine.onCatchUp(suspect, rig.millis - 60_000))
    }

    @Test
    fun catchUp_taskOlderThanLookback_doesNotBlock() = runTest {
        val rig = Rig(AiResult.Ok(oneItem))
        rig.tasks.rows.value += Task(
            id = 1, title = "交实验报告", note = "来自 高数二班：\n张三: 实验报告周五 18 点前提交",
            source = TaskSource.WECHAT, createdAt = Instant.EPOCH,
        )
        assertTrue(rig.engine.onCatchUp(suspect, rig.millis - 60_000))
    }
}
