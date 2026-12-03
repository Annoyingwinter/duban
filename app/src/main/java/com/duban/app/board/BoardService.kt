package com.duban.app.board

import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.provider.Settings
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.duban.app.board.LockBoardPolicy.Decision
import com.duban.app.capture.PendingPrompts
import com.duban.app.core.BoardComposer
import com.duban.app.core.StatusTextBuilder
import com.duban.app.diag.PermissionAudit
import com.duban.app.diag.brief
import com.duban.app.graph
import com.duban.app.schedule.ReminderAlarm
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Keeps the status notification alive and brings the board up when the screen goes off. */
class BoardService : LifecycleService() {

    private val refreshPulse = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> onScreenChange("息屏", screenOn = false)
                Intent.ACTION_SCREEN_ON -> {
                    onScreenChange("亮屏", screenOn = true)
                    PermissionAudit.report(this@BoardService, "亮屏")
                }
                Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> {
                    refreshPulse.tryEmit(Unit)
                    lifecycleScope.launch { runCatching { ReminderAlarm.rearm(this@BoardService) } }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        running = true
        graph.diag.log(TAG, "服务启动")
        PermissionAudit.report(this, "服务启动")
        StatusNotification.ensureChannel(this)
        goForeground()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(this, systemReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        keepNotificationCurrent()
        keepPendingCurrent()
        keepRemindersArmed()
    }

    /** Re-arms the next class or exam reminder whenever the timetable changes or on periodic checks. */
    private fun keepRemindersArmed() {
        val periodic = flow {
            while (true) {
                emit(Unit)
                delay(6 * 60 * 60_000L)
            }
        }
        lifecycleScope.launch {
            combine(graph.scheduleSnapshots, merge(periodic, refreshPulse)) { snapshot, _ -> snapshot }
                .collect { snapshot ->
                    if (snapshot.courses.isNotEmpty() && snapshot.semester == null) {
                        graph.diag.log("remind", "有 ${snapshot.courses.size} 门课，但还没设第一周周一或每节课时间，课程不会上看板也不会提醒")
                    }
                    ReminderAlarm.arm(this@BoardService, snapshot.nextReminder(Instant.now(), ZoneId.systemDefault()))
                }
        }
    }

    /** Shows how many captured items wait for an answer, and scrubs/drops old ones after a week. */
    private fun keepPendingCurrent() {
        lifecycleScope.launch {
            graph.pending.observePending().collect { items ->
                PendingPrompts.sync(this@BoardService, items)
            }
        }
        lifecycleScope.launch {
            while (true) {
                runCatching { graph.pending.purgeResolvedBefore(Instant.now().minus(Duration.ofDays(7))) }
                delay(6 * 60 * 60_000L)
            }
        }
    }

    /** Mirrors the board into the notification; re-derived every 15 minutes or on explicit refresh. */
    private fun keepNotificationCurrent() {
        val ticker = flow {
            while (true) {
                emit(Unit)
                delay(15 * 60_000L)
            }
        }
        lifecycleScope.launch {
            combine(
                graph.tasks.observeAll(),
                graph.pending.observePending(),
                graph.scheduleSnapshots,
                merge(ticker, refreshPulse),
            ) { tasks, pending, schedule, _ ->
                val zone = ZoneId.systemDefault()
                val now = Instant.now()
                val status = StatusTextBuilder.from(schedule.decorate(BoardComposer.compose(tasks, now, zone), now, zone))
                if (pending.isEmpty()) status else status.copy(text = "${status.text}｜${pending.size} 条待确认")
            }.collect { status ->
                val notification = StatusNotification.build(this@BoardService, status.title, status.text, status.lines)
                runCatching {
                    getSystemService(NotificationManager::class.java).notify(StatusNotification.NOTIFICATION_ID, notification)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent == null) graph.diag.log(TAG, "被系统重启")
        refreshPulse.tryEmit(Unit)
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(systemReceiver) }
        running = false
        graph.diag.log(TAG, "服务销毁")
        super.onDestroy()
    }

    /** Swiping the app out of recents must not take the board with it. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        graph.diag.log(TAG, "应用被从最近任务划掉")
        Watchdog.restartSoon(this)
        super.onTaskRemoved(rootIntent)
    }

    private fun goForeground() {
        val notification = StatusNotification.build(this, "督办正在运行", "锁屏看板已就绪", emptyList())
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        runCatching { ServiceCompat.startForeground(this, StatusNotification.NOTIFICATION_ID, notification, type) }
            .onFailure { graph.diag.log(TAG, "进入前台失败（常驻通知出不来，服务可能很快被杀）：${it.brief()}") }
    }

    private fun onScreenChange(label: String, screenOn: Boolean) {
        val enabled = graph.prefs.boardEnabled
        val overlay = Settings.canDrawOverlays(this)
        val showing = LockBoardActivity.showing
        val decision = if (screenOn) {
            val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
            LockBoardPolicy.onScreenOn(enabled, overlay, locked, showing)
        } else {
            LockBoardPolicy.onScreenOff(enabled, overlay, showing)
        }
        graph.diag.log(TAG, "$label -> $decision")
        screenIsOn = screenOn
        pendingLaunch?.cancel()
        if (decision != Decision.LAUNCH) return
        if (screenOn) {
            launchBoard()
            return
        }
        // Many phones lock a few seconds after the screen goes off. Bringing the board up before that
        // means a quick wake finds it over the unlocked phone; wait until the lock is really on.
        pendingLaunch = lifecycleScope.launch {
            val keyguard = getSystemService(KeyguardManager::class.java)
            repeat(50) {
                if (screenIsOn) return@launch
                if (keyguard.isKeyguardLocked) {
                    launchBoard()
                    return@launch
                }
                delay(300)
            }
            graph.diag.log(TAG, "息屏 15 秒内没锁屏，不拉起看板")
        }
    }

    @Volatile
    private var screenIsOn = true
    private var pendingLaunch: kotlinx.coroutines.Job? = null

    private fun launchBoard() {
        val intent = Intent(this, LockBoardActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        // No launch animation, and on Android 13+ a plain splash with no icon.
        val options = ActivityOptions.makeCustomAnimation(this, 0, 0)
        if (Build.VERSION.SDK_INT >= 33) options.splashScreenStyle = android.window.SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR
        runCatching { startActivity(intent, options.toBundle()) }
            .onFailure { graph.diag.log(TAG, "拉起锁屏看板失败：${it.brief()}") }
    }

    companion object {
        private const val TAG = "svc"

        /** True while the service lives in this process; a killed process starts again at false. */
        @Volatile
        var running: Boolean = false
            private set

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, BoardService::class.java))
            }.onFailure { context.graph.diag.log(TAG, "启动服务失败（系统不允许后台启动时会这样）：${it.brief()}") }
        }
    }
}
