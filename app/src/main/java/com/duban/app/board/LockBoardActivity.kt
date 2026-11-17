package com.duban.app.board

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.duban.app.graph
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Shown above the system lock screen. It never stays once the device is unlocked. */
class LockBoardActivity : ComponentActivity() {

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = close("已解锁")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        ContextCompat.registerReceiver(
            this,
            unlockReceiver,
            IntentFilter(Intent.ACTION_USER_PRESENT),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        setContent {
            BackHandler { close("用户划走") }
            SpikeBoard(onSwipeUp = { close("用户划走") })
        }
    }

    override fun onStart() {
        super.onStart()
        showing = true
        graph.diag.log(TAG, "显示")
    }

    override fun onResume() {
        super.onResume()
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        if (LockBoardPolicy.shouldFinish(locked)) close("未锁定")
    }

    override fun onStop() {
        showing = false
        super.onStop()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(unlockReceiver) }
        super.onDestroy()
    }

    private fun close(reason: String) {
        if (isFinishing) return
        graph.diag.log(TAG, "关闭: $reason")
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        private const val TAG = "board"

        @Volatile
        var showing: Boolean = false
    }
}

@Composable
internal fun rememberMinuteClock(): LocalDateTime {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay((60 - now.second) * 1000L)
        }
    }
    return now
}

internal fun Modifier.swipeUpToDismiss(onSwipeUp: () -> Unit): Modifier = pointerInput(Unit) {
    var total = 0f
    detectVerticalDragGestures(
        onDragStart = { total = 0f },
        onDragEnd = { if (total < -120.dp.toPx()) onSwipeUp() },
    ) { _, drag -> total += drag }
}

@Composable
private fun SpikeBoard(onSwipeUp: () -> Unit) {
    val now = rememberMinuteClock()
    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0F1A))
            .swipeUpToDismiss(onSwipeUp)
            .systemBarsPadding()
            .padding(horizontal = 28.dp, vertical = 48.dp),
    ) {
        Text(
            now.format(DateTimeFormatter.ofPattern("HH:mm")),
            color = Color.White,
            fontSize = 64.sp,
            fontWeight = FontWeight.Light,
        )
        Text(
            now.format(DateTimeFormatter.ofPattern("EEEE M月d日", Locale.CHINA)),
            color = Color(0xFFB8C0D4),
            fontSize = 16.sp,
        )
        Spacer(Modifier.height(40.dp))
        Text("下一件", color = Color(0xFF8E9AB8), fontSize = 14.sp)
        Text("这是看板测试", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(32.dp))
        Text("今天", color = Color(0xFF8E9AB8), fontSize = 14.sp)
        listOf("示例待办一", "示例待办二", "示例待办三").forEach {
            Text("· $it", color = Color(0xFFE3E8F4), fontSize = 18.sp, modifier = Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.weight(1f))
        Text("上滑或按返回，回到系统锁屏", color = Color(0xFF6B7690), fontSize = 13.sp)
    }
}
