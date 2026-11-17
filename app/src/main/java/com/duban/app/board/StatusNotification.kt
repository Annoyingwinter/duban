package com.duban.app.board

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.duban.app.MainActivity
import com.duban.app.R

object StatusNotification {
    const val CHANNEL_ID = "board_status"
    const val NOTIFICATION_ID = 1

    fun ensureChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "待办看板", NotificationManager.IMPORTANCE_LOW).apply {
            description = "常驻显示下一件事，锁屏上也能看到"
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun build(context: Context, title: String, text: String, lines: List<String>): Notification {
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_check)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(open)
        if (lines.isNotEmpty()) {
            val style = NotificationCompat.InboxStyle().setSummaryText(text)
            lines.forEach { style.addLine(it) }
            builder.setStyle(style)
        }
        return builder.build()
    }
}
