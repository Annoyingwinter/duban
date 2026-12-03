package com.duban.app.capture

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.duban.app.MainActivity
import com.duban.app.R
import com.duban.app.core.Batch
import com.duban.app.core.Incoming
import com.duban.app.diag.brief
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger

/**
 * Runs the engine off the main thread, keeps CPU awake briefly while a batch waits or extracts
 * (so screen-off Doze never delays a 3-second batch into 15 minutes), and extracts batches concurrently
 * so new incoming messages never cancel an in-flight AI request.
 */
class CaptureRunner(
    private val engine: CaptureEngine,
    private val log: (String) -> Unit,
    context: Context? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var timerJob: Job? = null
    private val activeExtractions = AtomicInteger(0)

    private val wakeLock: PowerManager.WakeLock? = context?.applicationContext
        ?.getSystemService(PowerManager::class.java)
        ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "duban:capture")
        ?.apply { setReferenceCounted(false) }

    private val _refiningIds = MutableStateFlow<Set<Long>>(emptySet())
    val refiningIds: StateFlow<Set<Long>> = _refiningIds

    fun submitChat(msg: Incoming) = launchSafely {
        if (engine.onNotification(msg)) {
            scheduleTimer()
        }
    }

    /** Notifications re-read from the shade after a listener reconnect, with their original post times. */
    fun submitCatchUp(items: List<Pair<Incoming, Long>>) = launchSafely {
        var buffered = false
        items.forEach { (msg, postTime) ->
            if (engine.onCatchUp(msg, postTime)) buffered = true
        }
        if (buffered) scheduleTimer()
    }

    fun submitShare(text: String?, images: List<ByteArray>) = launchWithWakeLock {
        engine.onShare(text, images)
    }

    suspend fun splitText(raw: String) = runCatching { engine.splitText(raw) }
        .onFailure { log("长句拆分出错：${it.brief()}") }
        .getOrNull()

    fun refine(taskId: Long, raw: String) {
        _refiningIds.update { it + taskId }
        launchWithWakeLock {
            try {
                engine.refineQuickAdd(taskId, raw)
            } finally {
                _refiningIds.update { it - taskId }
            }
        }
    }

    fun accept(id: Long) = launchSafely { engine.accept(id) }

    fun acceptEdited(id: Long, title: String, dueAt: Instant?) = launchSafely { engine.acceptEdited(id, title, dueAt) }

    fun acceptAll(ids: List<Long>) = launchSafely { ids.forEach { engine.accept(it) } }

    fun ignore(id: Long) = launchSafely { engine.ignore(id) }

    fun ignoreAll(ids: List<Long>) = launchSafely { ids.forEach { engine.ignore(it) } }

    @Synchronized
    private fun scheduleTimer() {
        acquireWakeLock()
        // Only cancels the lightweight sleeper; running AI extractions live in independent coroutines.
        timerJob?.cancel()
        timerJob = scope.launch {
            try {
                while (true) {
                    val dueAt = engine.nextDueAt() ?: break
                    val waitMs = (dueAt - System.currentTimeMillis()).coerceAtLeast(0)
                    if (waitMs > 0) delay(waitMs + 100)
                    val dueBatches = engine.takeDueBatches()
                    dueBatches.forEach { batch -> dispatchBatch(batch) }
                }
            } finally {
                releaseWakeLockIfIdle()
            }
        }
    }

    private fun dispatchBatch(batch: Batch) {
        launchWithWakeLock { engine.extractBatch(batch) }
    }

    private fun launchWithWakeLock(block: suspend () -> Unit) {
        activeExtractions.incrementAndGet()
        // Image requests can take up to ~105s (15s connect + 90s read); the CPU must stay awake for all of it.
        acquireWakeLock(EXTRACTION_WAKE_LOCK_TIMEOUT_MS)
        scope.launch {
            try {
                runCatching { block() }.onFailure { log("采集识别出错：${it.brief()}") }
            } finally {
                activeExtractions.decrementAndGet()
                releaseWakeLockIfIdle()
            }
        }
    }

    @Synchronized
    private fun acquireWakeLock(timeoutMs: Long = WAKE_LOCK_TIMEOUT_MS) {
        runCatching { wakeLock?.acquire(timeoutMs) }
    }

    @Synchronized
    private fun releaseWakeLockIfIdle() {
        if (activeExtractions.get() <= 0 && engine.nextDueAt() == null) {
            runCatching {
                if (wakeLock?.isHeld == true) wakeLock.release()
            }
        }
    }

    private fun launchSafely(block: suspend () -> Unit) {
        scope.launch { runCatching { block() }.onFailure { log("采集出错：${it.brief()}") } }
    }

    private companion object {
        const val WAKE_LOCK_TIMEOUT_MS = 45_000L
        const val EXTRACTION_WAKE_LOCK_TIMEOUT_MS = 120_000L
    }
}

/** One quiet, merged notification for everything that is waiting for a yes or no. */
object PendingNotification {
    private const val CHANNEL_ID = "pending"
    private const val NOTIFICATION_ID = 2

    fun update(context: Context, count: Int) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (count <= 0) {
            manager.cancel(NOTIFICATION_ID)
            return
        }
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "待确认", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(true) },
        )
        val open = PendingIntent.getActivity(
            context, 1, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_check)
            .setContentTitle("$count 条待确认")
            .setContentText("督办替你记下了几件事，点开确认或忽略")
            .setOnlyAlertOnce(true)
            .setNumber(count)
            .setContentIntent(open)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }
}
