package com.duban.app.permission

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.duban.app.board.BoardService
import com.duban.app.data.Prefs
import com.duban.app.graph

enum class PermissionId { NOTIFICATIONS, OVERLAY, BATTERY, NOTIFICATION_ACCESS, HONOR_STARTUP, LOCK_NOTIF_CONTENT }

/** [selfReported] items cannot be detected by the app; the user ticks them off. */
data class PermissionItem(
    val id: PermissionId,
    val title: String,
    val why: String,
    val howTo: String,
    val granted: Boolean,
    val selfReported: Boolean,
)

class PermissionChecker(private val context: Context, private val prefs: Prefs) {

    fun items(): List<PermissionItem> = listOf(
        PermissionItem(
            PermissionId.NOTIFICATIONS, "通知",
            "常驻通知和提醒都靠它。",
            "点“去开启”后选择允许。",
            NotificationManagerCompat.from(context).areNotificationsEnabled(), selfReported = false,
        ),
        PermissionItem(
            PermissionId.OVERLAY, "显示在其他应用上层",
            "没有它，息屏后拉不起锁屏看板。",
            "在打开的页面里找到督办，打开开关。",
            Settings.canDrawOverlays(context), selfReported = false,
        ),
        PermissionItem(
            PermissionId.BATTERY, "不限制后台耗电",
            "否则系统会在夜里把督办关掉，第二天锁屏上就没有看板了。",
            "在弹出的对话框里选允许。",
            context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
            selfReported = false,
        ),
        PermissionItem(
            PermissionId.NOTIFICATION_ACCESS, "读取通知（通知使用权）",
            "读微信、QQ 等应用的通知靠它。只处理你勾选的应用里、白名单中的会话，不碰这些应用本身。",
            "在列表里找到督办，打开开关。系统可能会多弹一次风险提示，确认即可。",
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName),
            selfReported = false,
        ),
        PermissionItem(
            PermissionId.HONOR_STARTUP, "荣耀应用启动管理",
            "这是督办几小时后自己消失的最常见原因：荣耀默认自动管理后台，会把它关掉并且不让它再起来。",
            "设置 → 应用 → 应用启动管理 → 督办：关闭自动管理，打开允许自启动、允许关联启动、允许后台活动。再到最近任务界面，把督办的卡片往下拉一下上锁，防止一键清理把它关掉。",
            prefs.honorStartupConfirmed, selfReported = true,
        ),
        PermissionItem(
            PermissionId.LOCK_NOTIF_CONTENT, "锁屏显示通知内容",
            "这样锁屏上的通知能直接看到下一件事，而不是“有一条通知”。",
            "设置 → 通知 → 锁屏通知，选显示所有通知内容。",
            prefs.lockNotifConfirmed, selfReported = true,
        ),
    )

    fun setConfirmed(id: PermissionId, value: Boolean) {
        when (id) {
            PermissionId.HONOR_STARTUP -> prefs.honorStartupConfirmed = value
            PermissionId.LOCK_NOTIF_CONTENT -> prefs.lockNotifConfirmed = value
            else -> Unit
        }
    }

    /** Opens the matching system page; falls back to this app's details page, and never throws. */
    fun open(id: PermissionId) {
        val pkg = Uri.parse("package:${context.packageName}")
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
        val target = when (id) {
            PermissionId.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            PermissionId.OVERLAY -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg)
            PermissionId.BATTERY -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)
            PermissionId.NOTIFICATION_ACCESS -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            PermissionId.HONOR_STARTUP -> details
            PermissionId.LOCK_NOTIF_CONTENT -> Intent("android.settings.NOTIFICATION_SETTINGS")
        }
        val launched = runCatching { context.startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (!launched) runCatching { context.startActivity(details.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionGuideScreen(onboarding: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val checker = remember { PermissionChecker(context, context.graph.prefs) }
    var refresh by remember { mutableIntStateOf(0) }
    // Coming back from a system settings page is the moment the answers may have changed.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        refresh++
        BoardService.start(context)
    }
    val items = remember(refresh) { checker.items() }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) checker.open(PermissionId.NOTIFICATIONS)
        refresh++
    }
    BackHandler(onBack = onClose)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (onboarding) "先开几项权限" else "权限设置") },
                navigationIcon = { if (!onboarding) TextButton(onClick = onClose) { Text("返回") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (onboarding) Text("锁屏看板要靠下面几项才能一直显示。每项都可以先跳过，之后在设置里补。")
            items.forEach { item ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(item.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Text(
                                when {
                                    item.granted -> "已开"
                                    item.selfReported -> "需手动确认"
                                    else -> "未开"
                                },
                                color = if (item.granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                        Text(item.why, style = MaterialTheme.typography.bodyMedium)
                        Text(item.howTo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FilledTonalButton(onClick = {
                                if (item.id == PermissionId.NOTIFICATIONS && !item.granted) {
                                    askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    checker.open(item.id)
                                }
                            }) { Text("去开启") }
                            if (item.selfReported) {
                                Checkbox(
                                    checked = item.granted,
                                    onCheckedChange = { checker.setConfirmed(item.id, it); refresh++ },
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                                Text("我已设置")
                            }
                        }
                    }
                }
            }
            Text(
                "不同系统版本的菜单名称可能略有不同。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (onboarding) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = onClose) { Text("先用着，以后再设") }
                    Button(onClick = onClose) { Text("完成") }
                }
            }
        }
    }
}
