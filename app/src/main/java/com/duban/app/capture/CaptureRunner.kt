package com.duban.app.capture

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.duban.app.MainActivity
import com.duban.app.R
import com.duban.app.core.Incoming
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

/** Runs the engine off the main thread and wakes it up when a batch falls due. */
class CaptureRunner(private val engine: CaptureEngine, private val log: (String) -> Unit) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var flushJob: Job? = null

    private val _refiningIds = MutableStateFlow<Set<Long>>(emptySet())
    val refiningIds: StateFlow<Set<Long>> = _refiningIds

    fun submitChat(msg: Incoming) = launchSafely {
        engine.onNotification(msg)
        scheduleFlush()
    }

    fun submitShare(text: String?, images: List<ByteArray>) = launchSafely { engine.onShare(text, images) }

    fun refine(taskId: Long, raw: String) {
        _refiningIds.update { it + taskId }
        scope.launch {
            try {
                runCatching { engine.refineQuickAdd(taskId, raw) }
                    .onFailure { log("AI 补全出错: ${it.javaClass.simpleName}") }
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
    private fun scheduleFlush() {
        flushJob?.cancel()
        flushJob = scope.launch {
            while (true) {
                val dueAt = engine.nextDueAt() ?: break
                delay((dueAt - System.currentTimeMillis()).coerceAtLeast(0) + 200)
                runCatching { engine.flushDue() }.onFailure { log("处理批次出错: ${it.javaClass.simpleName}") }
            }
        }
    }

    private fun launchSafely(block: suspend () -> Unit) {
        scope.launch { runCatching { block() }.onFailure { log("采集出错: ${it.javaClass.simpleName}") } }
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
