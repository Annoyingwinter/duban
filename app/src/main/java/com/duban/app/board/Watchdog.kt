package com.duban.app.board

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.duban.app.graph

/**
 * Brings the board service back after the system kills it.
 * The alarm is inexact and does not wake the device: it fires the next time the phone is awake anyway,
 * which is exactly when the board is needed, so it costs no battery while the phone sleeps.
 */
object Watchdog {
    private const val INTERVAL = AlarmManager.INTERVAL_FIFTEEN_MINUTES

    fun schedule(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        runCatching {
            alarms.setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + INTERVAL,
                INTERVAL,
                intent(context),
            )
        }
    }

    /** One quick retry, for the moment right after the user swipes the app out of recents. */
    fun restartSoon(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        runCatching { alarms.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + 1_500, intent(context)) }
    }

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
}

class WatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Watchdog.ensureRunning(context, "定时检查")
}
