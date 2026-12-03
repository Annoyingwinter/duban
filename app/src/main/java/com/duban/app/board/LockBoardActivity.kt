package com.duban.app.board

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.duban.app.MainActivity
import com.duban.app.core.BoardComposer
import com.duban.app.core.ScheduleSnapshot
import com.duban.app.graph
import com.duban.app.ui.DubanTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId

/** Shown above the system lock screen. It never stays once the device is unlocked. */
class LockBoardActivity : ComponentActivity() {

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = close("已解锁")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        // Skip the splash screen's own exit animation as well.
        if (Build.VERSION.SDK_INT >= 31) splashScreen.setOnExitAnimationListener { it.remove() }
        ContextCompat.registerReceiver(
            this,
            unlockReceiver,
            IntentFilter(Intent.ACTION_USER_PRESENT),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        val store = graph.tasks
        val pendingStore = graph.pending
        val snapshots = graph.scheduleSnapshots
        setContent {
            BackHandler { close("用户划走") }
            val tasks by store.observeAll().collectAsStateWithLifecycle(initialValue = emptyList())
            val pending by pendingStore.observePending().collectAsStateWithLifecycle(initialValue = emptyList())
            val schedule by snapshots.collectAsStateWithLifecycle(initialValue = ScheduleSnapshot.EMPTY)
            // Recomposed every minute as well, so "已过期 N 分钟" and midnight roll over on their own.
            val now = rememberMinuteClock()
            val zone = ZoneId.systemDefault()
            val board = remember(tasks, schedule, now) {
                val instant = now.atZone(zone).toInstant()
                schedule.decorate(BoardComposer.compose(tasks, instant, zone), instant, zone)
            }
            DubanTheme {
                LockBoardScreen(
                    board = board,
                    pendingCount = pending.size,
                    now = now,
                    onComplete = { id ->
                        graph.diag.log("task", "锁屏看板上长按完成了一条待办（#$id）")
                        lifecycleScope.launch { store.complete(id) }
                    },
                    onUndo = { id ->
                        graph.diag.log("task", "锁屏看板上撤销了完成（#$id）")
                        lifecycleScope.launch { store.reopen(id) }
                    },
                    onOpenApp = ::openApp,
                    onDismiss = ::swipeToHome,
                )
            }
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

    /** Asks the system to unlock first; the app opens only after the user gets through. */
    private fun openApp() {
        val keyguard = getSystemService(KeyguardManager::class.java)
        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() {
                startActivity(Intent(this@LockBoardActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                close("打开应用")
            }
        })
    }

    /**
     * One swipe to the desktop: ask the system to unlock. With no lock it goes straight through; with face
     * or fingerprint it asks for that once. If the user backs out, the system lock screen is left.
     */
    private fun swipeToHome() {
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (!keyguard.isKeyguardLocked) {
            close("已解锁")
            return
        }
        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = close("上滑解锁")
            override fun onDismissCancelled() = close("上滑后取消了解锁")
            override fun onDismissError() = close("上滑解锁失败")
        })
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
