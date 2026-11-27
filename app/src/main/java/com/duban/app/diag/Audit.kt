package com.duban.app.diag

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.duban.app.graph

/** "IllegalStateException: message @ CaptureEngine.kt:42" — the class, the message and our own line that threw. */
fun Throwable.brief(): String {
    val ours = stackTrace.firstOrNull { it.className.startsWith("com.duban") }
    val where = ours?.let { " @ ${it.fileName}:${it.lineNumber}" }.orEmpty()
    return "${javaClass.simpleName}: ${message ?: "无详细信息"}$where"
}

/** The first few of our own stack frames, for crash lines. */
fun Throwable.frames(limit: Int = 6): String =
    stackTrace.filter { it.className.startsWith("com.duban") }.take(limit)
        .joinToString(" <- ") { "${it.fileName}:${it.lineNumber}(${it.methodName})" }
        .ifEmpty { stackTrace.take(3).joinToString(" <- ") { "${it.className}.${it.methodName}" } }

/**
 * Checks every permission and setting the app depends on and logs what is missing, with what stops working.
 * Only logs when the answer changed since the last check, so it can run often without flooding the log.
 */
object PermissionAudit {
    @Volatile
    private var last: String? = null

    fun problems(context: Context): List<String> {
        val graph = context.graph
        val out = mutableListOf<String>()
        val notifications = NotificationManagerCompat.from(context)
        if (!notifications.areNotificationsEnabled()) {
            out += "通知权限未开：常驻通知、待办建议、上课提醒都弹不出来（设置→通知→督办）"
        } else {
            val manager = context.getSystemService(NotificationManager::class.java)
            listOf("suggestions" to "待办建议", "schedule" to "上课和考试", "board_status" to "待办看板").forEach { (id, name) ->
                val channel = manager.getNotificationChannel(id)
                if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) {
                    out += "“$name”这类通知被关掉了：对应的提醒不会出现（设置→通知→督办→$name）"
                }
            }
        }
        if (!NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)) {
            out += "通知使用权未开：读不到微信/QQ 通知，自动采集完全不工作（督办→设置→权限设置）"
        }
        if (!Settings.canDrawOverlays(context)) {
            out += "“显示在其他应用上层”未开：锁屏看板和悬浮建议卡片都不会出现"
        }
        if (!context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)) {
            out += "后台耗电仍受限制：系统可能在后台关掉督办，看板和采集随之停止"
        }
        if (Build.VERSION.SDK_INT >= 31 && !context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) {
            out += "精确闹钟不可用：上课提醒可能晚几分钟"
        }
        if (graph.secrets.apiKey == null) {
            out += "没有填 API key：识别不了，消息只会按原文保存，不会生成总结"
        }
        if (!graph.prefs.wechatCaptureEnabled) out += "通知采集总开关是关的：不会处理任何聊天通知"
        if (graph.prefs.captureApps.isEmpty()) out += "没有勾选要读通知的应用：不会处理任何聊天通知"
        com.duban.app.permission.VendorGuide.popup(com.duban.app.permission.Vendor.current())?.let {
            if (!graph.prefs.popupConfirmed) out += "${it.title}还没确认开启：锁屏看板和悬浮卡片可能弹不出来"
        }
        if (!graph.prefs.honorStartupConfirmed) out += "${com.duban.app.permission.VendorGuide.startup(com.duban.app.permission.Vendor.current()).title}还没确认设置：督办可能被系统在后台关掉"
        if (graph.prefs.whitelistOnly) out += "提示：开着“只读白名单里的会话”，没勾的会话会被跳过"
        return out
    }

    fun report(context: Context, reason: String) {
        val found = runCatching { problems(context) }.getOrElse { listOf("权限检查本身出错：${it.brief()}") }
        val summary = if (found.isEmpty()) "全部正常" else found.joinToString("；")
        if (summary == last) return
        last = summary
        context.graph.diag.log("perm", "权限检查（$reason）：$summary")
    }
}
