package com.duban.app.schedule

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.duban.app.MainActivity
import com.duban.app.R
import com.duban.app.core.Reminder
import com.duban.app.diag.brief
import com.duban.app.graph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/**
 * Class and exam reminders. Only the next one is ever armed; when it fires, the one after it is armed.
 * Exact alarms, because "15 minutes before class" is useless 10 minutes late.
 */
object ReminderAlarm {
    private const val CHANNEL_ID = "schedule"
    private const val EXTRA_TITLE = "title"
    private const val EXTRA_TEXT = "text"
    private const val EXTRA_AT = "at"

    fun arm(context: Context, reminder: Reminder?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ReminderReceiver::class.java)
                .putExtra(EXTRA_TITLE, reminder?.title)
                .putExtra(EXTRA_TEXT, reminder?.text)
                .putExtra(EXTRA_AT, reminder?.at?.toEpochMilli() ?: 0L),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        alarms.cancel(pending)
        if (reminder == null) {
            context.graph.diag.log("remind", "目前没有要排的上课或考试提醒")
            return
        }
        val at = reminder.at.toEpochMilli()
        runCatching {
            if (canExact(alarms)) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            } else {
                alarms.setWindow(AlarmManager.RTC_WAKEUP, at, 5 * 60_000L, pending)
            }
        }.onSuccess {
            val exact = if (canExact(alarms)) "精确" else "非精确（可能晚几分钟）"
            context.graph.diag.log("remind", "已排下一个提醒：${reminder.title}，${java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm").format(reminder.at.atZone(ZoneId.systemDefault()))}，$exact")
        }.onFailure { context.graph.diag.log("remind", "排提醒失败：${it.brief()}") }
    }

    /** Exact alarms need no permission before Android 12. */
    private fun canExact(alarms: AlarmManager) = android.os.Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    /** Arms the next reminder after [after], from what is stored now. */
    suspend fun rearm(context: Context, after: Instant = Instant.now()) {
        val snapshot = context.graph.scheduleSnapshots.first()
        arm(context, snapshot.nextReminder(after, ZoneId.systemDefault()))
    }

    internal fun show(context: Context, intent: Intent) {
        val title = intent.getStringExtra(EXTRA_TITLE) ?: return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "上课和考试", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(
            context, 3, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_check)
            .setContentTitle(title)
            .setContentText(intent.getStringExtra(EXTRA_TEXT).orEmpty())
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { manager.notify(title.hashCode(), notification) }
    }

    internal fun firedAt(intent: Intent): Instant = Instant.ofEpochMilli(intent.getLongExtra(EXTRA_AT, System.currentTimeMillis()))
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ReminderAlarm.show(context, intent)
        val done = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            // Arm from the fired moment, not from now, so the same reminder cannot be armed again.
            runCatching { ReminderAlarm.rearm(context, maxOf(ReminderAlarm.firedAt(intent), Instant.now())) }
            done.finish()
        }
    }
}
