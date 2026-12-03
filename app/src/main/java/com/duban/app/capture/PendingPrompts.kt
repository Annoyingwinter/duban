package com.duban.app.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.duban.app.MainActivity
import com.duban.app.R
import com.duban.app.core.DueText
import com.duban.app.data.PendingItem
import com.duban.app.diag.brief
import com.duban.app.graph
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/**
 * One heads-up notification per suggested task, with ✓ and ✗ right on it, so a captured message
 * can become a task without opening the app.
 */
object PendingPrompts {
    private const val CHANNEL_ID = "suggestions"
    private const val OLD_MERGED_ID = 2
    private const val ID_BASE = 100_000
    const val ACTION_ACCEPT = "com.duban.app.ACCEPT_SUGGESTION"
    const val ACTION_IGNORE = "com.duban.app.IGNORE_SUGGESTION"
    const val EXTRA_ID = "pending_id"

    private val shown = mutableSetOf<Long>()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun notificationId(pendingId: Long): Int = ID_BASE + (pendingId % 1_000_000).toInt()

    /** Safe from any thread: syncs prompts right away even if BoardService is temporarily restarting. */
    fun syncNow(context: Context) {
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            val items = runCatching { app.graph.pending.observePending().first() }.getOrNull() ?: return@launch
            mainHandler.post { sync(app, items) }
        }
    }

    /** Posts prompts for new suggestions and withdraws those already answered (in the app or on another prompt). */
    @Synchronized
    fun sync(context: Context, items: List<PendingItem>) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.cancel(OLD_MERGED_ID)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "待办建议", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "从通知里识别出的待办，点 ✓ 加入，点 ✗ 不要"
            },
        )
        val current = items.map { it.id }.toSet()
        (shown - current).forEach { manager.cancel(notificationId(it)) }
        shown.retainAll(current)
        val fresh = items.filter { it.id !in shown }
        if (fresh.isNotEmpty() && !NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            context.graph.diag.log("cap", "有 ${fresh.size} 条新建议，但通知权限没开，通知栏弹不出来")
        }
        fresh.forEach { item ->
            runCatching { manager.notify(notificationId(item.id), build(context, item)) }
                .onFailure { context.graph.diag.log("cap", "建议通知发送失败：${it.brief()}") }
            shown += item.id
        }
        // Only suggestions from the last few minutes float over other apps; older ones stay in the shade.
        val recent = fresh.filter { it.createdAt.isAfter(Instant.now().minusSeconds(600)) }
        SuggestionOverlay.update(context, recent, current)
    }

    fun cancel(context: Context, pendingId: Long) {
        context.getSystemService(NotificationManager::class.java).cancel(notificationId(pendingId))
    }

    private fun build(context: Context, item: PendingItem): Notification {
        val zone = ZoneId.systemDefault()
        val due = item.dueAt?.let { DueText.format(it, Instant.now(), zone) }
        val headline = listOfNotNull(item.title, due).joinToString(" · ")
        val ask = if (item.aiParsed) "要加入待办吗？" else "要把这条记成待办吗？"
        val body = buildString {
            append(headline)
            item.estimateMinutes?.let { append(" · ").append(DueText.estimate(it)) }
            if (item.originalText.isNotBlank()) append("\n\n原文：").append(item.originalText.take(200))
        }
        val open = PendingIntent.getActivity(
            context, 4, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val hidden = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_check)
            .setContentTitle("督办有一条待办建议")
            .setContentText("解锁后查看")
            .build()
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_check)
            .setContentTitle(ask)
            .setContentText(headline)
            .setSubText("来自 ${item.origin}")
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            // Chat text stays off a locked screen unless the user's own lock screen setting allows it.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(hidden)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, "✓ 加入待办", action(context, ACTION_ACCEPT, item.id))
            .addAction(0, "✗ 不用", action(context, ACTION_IGNORE, item.id))
            .build()
    }

    private fun action(context: Context, action: String, id: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        notificationId(id) * 2 + if (action == ACTION_ACCEPT) 0 else 1,
        Intent(context, SuggestionActionReceiver::class.java).setAction(action).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

/** Handles ✓ and ✗ pressed on a suggestion notification. */
class SuggestionActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(PendingPrompts.EXTRA_ID, -1L)
        if (id < 0) return
        PendingPrompts.cancel(context, id)
        val done = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val engine = context.graph.captureEngine
                when (intent.action) {
                    PendingPrompts.ACTION_ACCEPT -> engine.accept(id)
                    PendingPrompts.ACTION_IGNORE -> engine.ignore(id)
                }
            } catch (e: Exception) {
                context.graph.diag.log("cap", "处理建议按钮出错：${e.brief()}")
            } finally {
                done.finish()
            }
        }
    }
}
