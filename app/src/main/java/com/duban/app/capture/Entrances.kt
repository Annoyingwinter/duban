package com.duban.app.capture

import android.app.Notification
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.duban.app.board.Watchdog
import com.duban.app.core.CaptureApps
import com.duban.app.core.NotificationParser
import com.duban.app.graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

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
    }

    override fun onListenerDisconnected() {
        graph.diag.log(TAG, "通知监听已断开")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        Watchdog.ensureRunning(this, "收到通知")
        // Apps the user has not ticked are not read at all, not even for conversation names.
        val app = CaptureApps.find(sbn.packageName) ?: return
        if (sbn.isOngoing || app.packageName !in graph.prefs.captureApps) return
        val notification = sbn.notification
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()
        val message = NotificationParser.parse(app, title, text) ?: return
        graph.capture.submitChat(message)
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
            val images = withContext(Dispatchers.IO) { uris.take(MAX_IMAGES).mapNotNull(::readJpeg) }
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

    /** Decodes at a reduced size first, so a huge photo never has to fit in memory whole. */
    private fun readJpeg(uri: Uri): ByteArray? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE * 2) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        val longSide = maxOf(decoded.width, decoded.height)
        val bitmap = if (longSide <= MAX_SIDE) decoded else {
            val scale = MAX_SIDE.toFloat() / longSide
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt(), (decoded.height * scale).toInt(), true)
        }
        ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    }.getOrNull()

    private fun toast(message: String) = Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()

    private companion object {
        const val MAX_IMAGES = 4
        const val MAX_SIDE = 1600
    }
}
