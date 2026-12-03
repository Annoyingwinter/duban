package com.duban.app.board

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import com.duban.app.diag.brief
import com.duban.app.graph

/**
 * Brings the board service back after the system kills it.
 * A self-rearming exact alarm that wakes the device: inexact repeating alarms are deferred to Doze
 * maintenance windows (10+ minutes, hours in deep Doze) and never wake a sleeping phone, which left
 * the service dead for that whole time. Exact alarms also carry the Android 12+ exemption that lets
 * the receiver start a foreground service from the background — inexact ones do not.
 */
object Watchdog {
    private const val INTERVAL = 15 * 60_000L
    private const val RETRY = 90_000L

    /** The steady check while things are (or should be) running. */
    fun schedule(context: Context) = arm(context, INTERVAL)

    /** One quick retry, for the moment right after the user swipes the app out of recents. */
    fun restartSoon(context: Context) = arm(context, 1_500)

    private fun arm(context: Context, delayMs: Long) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val at = SystemClock.elapsedRealtime() + delayMs
        runCatching {
            if (canExact(alarms)) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, intent(context))
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, intent(context))
            }
        }.onFailure { context.graph.diag.log("dog", "排看门狗闹钟失败：${it.brief()}") }
    }

    private fun canExact(alarms: AlarmManager) = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    /** Starts the service when it is not running; safe to call often. */
    fun ensureRunning(context: Context, reason: String) {
        if (BoardService.running) return
        context.graph.diag.log("dog", "服务不在，重新拉起（$reason）")
        BoardService.start(context)
    }

    private fun intent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, WatchdogReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    internal fun check(context: Context) {
        val wasRunning = BoardService.running
        ensureRunning(context, "定时检查")
        // Alive: the next check can be far away. Was dead (or the restart failed): try again soon.
        arm(context, if (wasRunning) INTERVAL else RETRY)
    }
}

class WatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Watchdog.check(context)
}