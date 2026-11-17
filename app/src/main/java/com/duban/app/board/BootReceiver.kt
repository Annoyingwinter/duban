package com.duban.app.board

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.duban.app.graph

/** Brings the board service back after a reboot, without the user opening the app. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        context.graph.diag.log("boot", "开机启动")
        // BoardService.start already catches and logs a refused start.
        BoardService.start(context)
        Watchdog.schedule(context)
    }
}
