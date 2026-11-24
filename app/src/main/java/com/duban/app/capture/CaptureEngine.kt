package com.duban.app.capture

import com.duban.app.ai.AiChat
import com.duban.app.ai.AiResult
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
    private val clock: () -> Instant = Instant::now,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val log: (String) -> Unit = {},
    private val buffer: MessageBuffer = MessageBuffer(),
) {
    /** Only whitelisted, suspect messages go any further; for the rest only the conversation name is noted. */
    suspend fun onNotification(msg: Incoming) {
        conversations.seen(msg.conversation, clock())
        if (!captureEnabled()) return
        if (!conversations.isWhitelisted(msg.conversation)) return
        if (!Prefilter.isSuspect(msg.text)) return
        buffer.add(msg, clock().toEpochMilli())
    }

    suspend fun flushDue() {
        buffer.takeDue(clock().toEpochMilli()).forEach { batch ->
            extract(batch.conversation, batch.asText(), emptyList(), batch.messages.first().source)
        }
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
        val items = (result as? AiResult.Ok)?.let { ExtractionParser.parse(it.content, zone) }

        val rows = if (items == null) {
            // Never lose a message because the model was unreachable: keep it as it came.
            log("识别失败，按原文保存: ${(result as? AiResult.Failed)?.reason ?: "返回内容无法解析"}")
            val title = TaskTitle.normalize(text.take(FALLBACK_TITLE_LENGTH)) ?: IMAGE_ONLY_TITLE
            listOf(PendingItem(title = title, dueAt = null, estimateMinutes = null, source = source, origin = origin,
                originalText = text, createdAt = now, aiParsed = false))
        } else {
            items.map {
                PendingItem(title = it.title, dueAt = it.dueAt, estimateMinutes = it.estimateMinutes, source = source,
                    origin = origin, originalText = text, createdAt = now, aiParsed = true)
            }
        }
        if (rows.isNotEmpty()) pending.add(rows)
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
     * It only acts on a single clear item, and never overrides a title, deadline or estimate the user manually edited.
     */
    suspend fun refineQuickAdd(taskId: Long, raw: String) {
        val now = clock()
        val initialTitle = TaskTitle.normalize(raw)
        val result = ai.chat(ExtractionPrompt.system(now, zone), ExtractionPrompt.user(SELF_ORIGIN, raw), emptyList())
        val item = (result as? AiResult.Ok)?.let { ExtractionParser.parse(it.content, zone) }?.singleOrNull() ?: return
        val task = tasks.observeAll().first().firstOrNull { it.id == taskId } ?: return
        val nextTitle = if (initialTitle == null || task.title == initialTitle) item.title else task.title
        tasks.update(
            task.copy(
                title = nextTitle,
                dueAt = task.dueAt ?: item.dueAt,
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
    }
}
