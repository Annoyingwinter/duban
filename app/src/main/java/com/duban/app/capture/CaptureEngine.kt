package com.duban.app.capture

import com.duban.app.ai.AiChat
import com.duban.app.ai.AiResult
import com.duban.app.core.Batch
import com.duban.app.core.CatchUp
import com.duban.app.core.ExactTimeFallback
import com.duban.app.core.Extracted
import com.duban.app.core.ExtractionParser
import com.duban.app.core.ExtractionPrompt
import com.duban.app.core.Incoming
import com.duban.app.core.MessageBuffer
import com.duban.app.core.Prefilter
import com.duban.app.core.TaskSource
import com.duban.app.core.TaskTitle
import com.duban.app.data.ConversationStore
import com.duban.app.data.PendingItem
import com.duban.app.data.PendingState
import com.duban.app.data.PendingStore
import com.duban.app.data.TaskStore
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * The one path from "something arrived" to "a card waiting for the user":
 * source, on-device filter, batching, model, pending item.
 */
class CaptureEngine(
    private val ai: AiChat,
    private val pending: PendingStore,
    private val conversations: ConversationStore,
    private val tasks: TaskStore,
    private val captureEnabled: () -> Boolean,
    /** When false (the default) every conversation of a ticked app is read; the whitelist only narrows it. */
    private val whitelistOnly: () -> Boolean = { false },
    private val clock: () -> Instant = Instant::now,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val log: (String) -> Unit = {},
    // Short 3s quiet window with an 8s hard cap so suggestions pop up within seconds even in active groups.
    private val buffer: MessageBuffer = MessageBuffer(quietMillis = 3_000, maxWaitMillis = 8_000),
    private val onPendingAdded: () -> Unit = {},
) {
    /**
     * Suspect messages go on to the model; for the rest only the conversation name is noted.
     * Returns true only when the message entered the buffer and needs a flush scheduled.
     */
    suspend fun onNotification(msg: Incoming): Boolean {
        conversations.seen(msg.conversation, clock())
        var buffered = false
        val decision = when {
            !captureEnabled() -> "采集总开关已关"
            whitelistOnly() && !conversations.isWhitelisted(msg.conversation) -> "不在白名单"
            !Prefilter.isSuspect(msg.text) -> "像闲聊，跳过"
            !buffer.add(msg, clock().toEpochMilli()) -> "重复消息"
            else -> {
                buffered = true
                "待识别"
            }
        }
        log("${msg.source.name} 通知：$decision")
        return buffered
    }

    fun takeDueBatches(): List<Batch> = buffer.takeDue(clock().toEpochMilli())

    /**
     * A notification re-read from the shade after the listener (re)connected: the process may have been
     * dead when it arrived. Skips stale notifications and anything already captured before the kill.
     */
    suspend fun onCatchUp(msg: Incoming, postTimeMillis: Long): Boolean {
        val now = clock()
        if (!CatchUp.isFresh(postTimeMillis, now.toEpochMilli())) {
            log("补读跳过：通知太旧（${msg.conversation}）")
            return false
        }
        val cutoff = now.minusSeconds(DEDUP_LOOKBACK_SECONDS)
        val pendingTexts = runCatching { pending.originalTextsSince(cutoff) }.getOrDefault(emptyList())
        val taskNotes = runCatching { tasks.observeAll().first() }.getOrDefault(emptyList())
            .filter { it.createdAt.isAfter(cutoff) }
            .map { it.note }
        if (CatchUp.alreadyCaptured(msg.text, pendingTexts, taskNotes)) {
            log("补读跳过：这条已经记过（${msg.conversation}）")
            return false
        }
        return onNotification(msg)
    }

    suspend fun extractBatch(batch: Batch) {
        extract(batch.conversation, batch.asText(), emptyList(), batch.messages.first().source)
    }

    suspend fun flushDue() {
        takeDueBatches().forEach { extractBatch(it) }
    }

    fun nextDueAt(): Long? = buffer.nextDueAt()

    /** The user chose to share this, so it skips the whitelist and the filter. */
    suspend fun onShare(text: String?, images: List<ByteArray>) {
        if (text.isNullOrBlank() && images.isEmpty()) return
        extract(SHARE_ORIGIN, text.orEmpty().trim(), images, TaskSource.SHARE)
    }

    private suspend fun extract(origin: String, text: String, images: List<ByteArray>, source: TaskSource) {
        val now = clock()
        val result = ai.chat(ExtractionPrompt.system(now, zone), ExtractionPrompt.user(origin, text), images)
        val parsed = (result as? AiResult.Ok)?.let { ExtractionParser.parse(it.content, zone, now) }
        val items = parsed?.let { ExactTimeFallback.repair(it, text, now, zone) }

        val rows = if (items == null) {
            // Never lose a message because the model was unreachable: keep it as it came.
            log("识别失败，按原文保存: ${(result as? AiResult.Failed)?.reason ?: "返回内容无法解析"}")
            val title = TaskTitle.normalize(text.take(FALLBACK_TITLE_LENGTH)) ?: IMAGE_ONLY_TITLE
            val fallbackDue = ExactTimeFallback.repair(
                listOf(com.duban.app.core.Extracted(title, null, null)),
                text,
                now,
                zone,
            ).single().dueAt
            listOf(PendingItem(title = title, dueAt = fallbackDue, estimateMinutes = null, source = source, origin = origin,
                originalText = text, createdAt = now, aiParsed = false))
        } else {
            items.map {
                PendingItem(title = it.title, dueAt = it.dueAt, estimateMinutes = it.estimateMinutes, source = source,
                    origin = origin, originalText = text, createdAt = now, aiParsed = true)
            }
        }
        if (rows.isNotEmpty()) {
            pending.add(rows)
            onPendingAdded()
        }
        log("识别完成：${rows.size} 条建议" + if (items != null && rows.isEmpty()) "（模型认为没有待办）" else "")
    }

    suspend fun accept(id: Long) {
        val item = pending.get(id) ?: return
        if (item.state != PendingState.PENDING) return
        val note = if (item.originalText.isBlank()) {
            "来自 ${item.origin}"
        } else {
            "来自 ${item.origin}：\n${item.originalText}"
        }.take(NOTE_LIMIT)
        tasks.add(item.title, item.dueAt, item.estimateMinutes, note, item.source)
        pending.resolve(id, PendingState.ACCEPTED)
    }

    suspend fun acceptEdited(id: Long, title: String, dueAt: Instant?) {
        pending.edit(id, title, dueAt)
        accept(id)
    }

    suspend fun ignore(id: Long) = pending.resolve(id, PendingState.IGNORED)

    /**
     * A task the user typed is stored at once; this fills in what the model can read from the sentence.
     * It upgrades date-only 23:59 quick-chip placeholders when the sentence specifies an exact clock time,
     * and never strips clock times from the title if no exact due time was resolved.
     */
    /** Several tasks in one long sentence: the model splits it. Null when it found fewer than two. */
    suspend fun splitText(raw: String): List<Extracted>? {
        val now = clock()
        val result = ai.chat(ExtractionPrompt.system(now, zone), ExtractionPrompt.user(SELF_ORIGIN, raw), emptyList())
        val items = (result as? AiResult.Ok)?.let { ExtractionParser.parse(it.content, zone, now) }
        log("长句拆分：" + (items?.let { "模型拆出 ${it.size} 件" } ?: "模型没拆成功"))
        return items?.takeIf { it.size >= 2 }
    }

    suspend fun refineQuickAdd(taskId: Long, raw: String) {
        val now = clock()
        val initialTitle = TaskTitle.normalize(raw)
        val before = tasks.observeAll().first().firstOrNull { it.id == taskId } ?: return
        val preselectedDateOnly = before.dueAt?.atZone(zone)?.takeIf { it.toLocalTime() == END_OF_DAY }?.toLocalDate()
        val origin = if (preselectedDateOnly != null) {
            "$SELF_ORIGIN（用户已选日期：$preselectedDateOnly）"
        } else {
            SELF_ORIGIN
        }

        val result = ai.chat(ExtractionPrompt.system(now, zone), ExtractionPrompt.user(origin, raw), emptyList())
        val parsed = (result as? AiResult.Ok)?.let { ExtractionParser.parse(it.content, zone, now) }?.singleOrNull()
        val item = parsed?.let {
            ExactTimeFallback.repair(listOf(it), raw, now, zone, preferredDate = preselectedDateOnly).single()
        } ?: run {
            // Even when AI fails or returns multiple items, still fill an unambiguous clock time locally.
            val fallback = ExactTimeFallback.repair(
                listOf(com.duban.app.core.Extracted(initialTitle ?: raw, before.dueAt, null)),
                raw,
                now,
                zone,
                preferredDate = preselectedDateOnly,
            ).single()
            if (fallback.dueAt != before.dueAt) {
                tasks.update(before.copy(dueAt = fallback.dueAt))
            }
            return
        }

        val task = tasks.observeAll().first().firstOrNull { it.id == taskId } ?: return
        val existingZoned = task.dueAt?.atZone(zone)
        val itemZoned = item.dueAt?.atZone(zone)
        val mergedDueAt = when {
            task.dueAt == null -> item.dueAt
            // User chose a date-only chip ("今天"/"明天"/"本周日" -> 23:59) and wrote an exact time in the sentence:
            // upgrade 23:59 to the exact clock time!
            existingZoned != null && existingZoned.toLocalTime() == END_OF_DAY &&
                itemZoned != null && itemZoned.toLocalTime() != END_OF_DAY -> item.dueAt
            else -> task.dueAt
        }

        val userKeptInitialTitle = initialTitle == null || task.title == initialTitle
        val strippedTimeWithoutDue = mergedDueAt == null &&
            ExactTimeFallback.hasClockHint(raw) &&
            !ExactTimeFallback.hasClockHint(item.title)
        val nextTitle = if (userKeptInitialTitle && !strippedTimeWithoutDue) item.title else task.title

        tasks.update(
            task.copy(
                title = nextTitle,
                dueAt = mergedDueAt,
                estimateMinutes = task.estimateMinutes ?: item.estimateMinutes,
            ),
        )
    }

    companion object {
        const val SHARE_ORIGIN = "分享"
        private const val SELF_ORIGIN = "我自己记的一句话"
        private const val IMAGE_ONLY_TITLE = "分享的图片（未能识别）"
        private const val FALLBACK_TITLE_LENGTH = 40
        private const val NOTE_LIMIT = 600
        private const val DEDUP_LOOKBACK_SECONDS = 30 * 60L
        private val END_OF_DAY: LocalTime = LocalTime.of(23, 59)
    }
}
