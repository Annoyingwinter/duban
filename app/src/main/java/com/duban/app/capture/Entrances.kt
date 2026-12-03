package com.duban.app.capture

import android.app.Notification
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.duban.app.board.Watchdog
import com.duban.app.core.CaptureApps
import com.duban.app.core.Incoming
import com.duban.app.core.NotificationParser
import com.duban.app.graph
import com.duban.app.schedule.readJpeg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Reads chat notifications (WeChat, QQ and the other apps the user ticks) as the system delivers them.
 * It never touches those apps themselves,
 * and message text is not written to the diagnostic log.
 */
class WeChatListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        graph.diag.log(TAG, "通知监听已连接")
        // The system rebinds this listener after it kills the app, which makes it a reliable way back.
        Watchdog.ensureRunning(this, "通知监听连接")
        // Notifications that arrived while the process was dead are never re-delivered; read the shade back.
        val active = runCatching { activeNotifications }.getOrNull().orEmpty()
        val catchUp = active.mapNotNull { sbn -> parse(sbn, verbose = false)?.let { it to sbn.postTime } }
        if (catchUp.isNotEmpty()) {
            graph.diag.log(TAG, "重连后补读通知栏里 ${catchUp.size} 条消息")
            graph.capture.submitCatchUp(catchUp)
        }
    }

    override fun onListenerDisconnected() {
        graph.diag.log(TAG, "通知监听已断开")
        // Ask the system to bind us again promptly instead of waiting for its own schedule.
        runCatching { requestRebind(ComponentName(this, WeChatListenerService::class.java)) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        Watchdog.ensureRunning(this, "收到通知")
        val message = parse(sbn) ?: return
        graph.capture.submitChat(message)
    }

    /** The ticked-app, non-summary, parseable message inside this notification, or null. */
    private fun parse(sbn: StatusBarNotification, verbose: Boolean = true): Incoming? {
        // Apps the user has not ticked are not read at all, not even for conversation names.
        val app = CaptureApps.find(sbn.packageName) ?: return null
        if (sbn.isOngoing || app.packageName !in graph.prefs.captureApps) return null
        val notification = sbn.notification
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()
        val message = NotificationParser.parse(app, title, text)
        if (message == null && verbose) {
            graph.diag.log(TAG, "${app.label} 通知被跳过：内容为空，或是“N 条新消息”这类汇总")
        }
        return message
    }

    private companion object {
        const val TAG = "wx"
    }
}

/** Target of the system share sheet: takes text or images, hands them over, and gets out of the way. */
class ShareActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        val uris = sharedImages()
        lifecycleScope.launch {
            // Read the images before finishing: the permission to open them ends with this activity.
            val images = withContext(Dispatchers.IO) { uris.take(MAX_IMAGES).mapNotNull { readJpeg(it) } }
            if (text.isNullOrBlank() && images.isEmpty()) {
                toast("没有可识别的内容")
            } else {
                graph.capture.submitShare(text, images)
                toast("已交给督办识别，稍后在待确认里查看")
            }
            finish()
        }
    }

    @Suppress("DEPRECATION")
    private fun sharedImages(): List<Uri> = when (intent.action) {
        Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        else -> emptyList()
    }

    private fun toast(message: String) = Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()

    private companion object {
        const val MAX_IMAGES = 4
    }
}
