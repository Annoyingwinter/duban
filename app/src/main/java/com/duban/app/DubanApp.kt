package com.duban.app

import android.app.Application
import android.content.Context
import com.duban.app.board.BoardService
import com.duban.app.board.Watchdog
import com.duban.app.diag.PermissionAudit
import com.duban.app.diag.brief
import com.duban.app.diag.frames

class DubanApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        // A crash still kills the app, but its cause and our own lines are in the log for the next run.
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching { graph.diag.log("crash", "闪退（线程 ${thread.name}）：${e.brief()}；调用链：${e.frames()}") }
            previous?.uncaughtException(thread, e)
        }
        PermissionAudit.report(this, "应用启动")
        BoardService.start(this)
        Watchdog.schedule(this)
    }
}

val Context.graph: AppGraph
    get() = (applicationContext as DubanApp).graph
