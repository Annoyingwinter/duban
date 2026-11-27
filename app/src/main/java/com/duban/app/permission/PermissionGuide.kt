package com.duban.app.permission

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import com.duban.app.ui.LocalPalette
import com.duban.app.ui.MetaPill
import com.duban.app.ui.PillTone
import com.duban.app.ui.StampButton
import com.duban.app.ui.paperCard

enum class PermissionId { NOTIFICATIONS, OVERLAY, BATTERY, NOTIFICATION_ACCESS, VENDOR_STARTUP, VENDOR_POPUP, LOCK_NOTIF_CONTENT }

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
    private val vendor = Vendor.current()

    fun items(): List<PermissionItem> = listOfNotNull(
        PermissionItem(
            PermissionId.NOTIFICATIONS, "通知",
            "常驻通知和上课/考试提醒都靠它。",
            "点“去开启”后选择允许。",
            NotificationManagerCompat.from(context).areNotificationsEnabled(), selfReported = false,
        ),
        PermissionItem(
            PermissionId.OVERLAY, "显示在其他应用上层",
            "没有它，息屏后无法在锁屏上方弹出待办看板。",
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
            "读微信、QQ 等应用的通知靠它。只处理你勾选的应用里、白名单中的会话，不碰应用本身。",
            "在列表里找到督办，打开开关。系统可能会弹风险提示，确认即可。",
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName),
            selfReported = false,
        ),
        VendorGuide.startup(vendor).let { step ->
            PermissionItem(PermissionId.VENDOR_STARTUP, step.title, step.why, step.howTo, prefs.honorStartupConfirmed, selfReported = true)
        },
        VendorGuide.popup(vendor)?.let { step ->
            PermissionItem(PermissionId.VENDOR_POPUP, step.title, step.why, step.howTo, prefs.popupConfirmed, selfReported = true)
        },
        PermissionItem(
            PermissionId.LOCK_NOTIF_CONTENT, "锁屏显示通知内容",
            "这样锁屏上的常驻通知能直接看到下一件事，而不是“有一条通知”。",
            "设置 → 通知 → 锁屏通知，选显示所有通知内容。",
            prefs.lockNotifConfirmed, selfReported = true,
        ),
    )

    fun setConfirmed(id: PermissionId, value: Boolean) {
        when (id) {
            PermissionId.VENDOR_STARTUP -> prefs.honorStartupConfirmed = value
            PermissionId.VENDOR_POPUP -> prefs.popupConfirmed = value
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
            PermissionId.VENDOR_STARTUP -> null
            PermissionId.VENDOR_POPUP -> null
            PermissionId.LOCK_NOTIF_CONTENT -> Intent("android.settings.NOTIFICATION_SETTINGS")
        }
        // Maker-specific pages differ between system versions: try each, then the app's own details page.
        val candidates = when (id) {
            PermissionId.VENDOR_STARTUP -> VendorGuide.startupIntents(context, vendor)
            PermissionId.VENDOR_POPUP -> VendorGuide.popupIntents(context, vendor)
            else -> listOfNotNull(target)
        } + details
        val opened = candidates.firstOrNull { intent ->
            runCatching { context.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        }
        val shown = opened?.component?.className ?: opened?.action ?: "无"
        context.applicationContext.let { app ->
            (app as? com.duban.app.DubanApp)?.graph?.diag?.log("perm", "打开设置页：${id.name} → $shown（机型 ${vendor.name}，${Build.MANUFACTURER} ${Build.MODEL}，Android ${Build.VERSION.RELEASE}）")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionGuideScreen(onboarding: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val checker = remember { PermissionChecker(context, context.graph.prefs) }
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        refresh++
        BoardService.start(context)
    }
    val items = remember(refresh) { checker.items() }
    val grantedCount = items.count { it.granted }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) checker.open(PermissionId.NOTIFICATIONS)
        refresh++
    }
    BackHandler(onBack = onClose)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (onboarding) "欢迎使用督办 · 权限向导" else "权限设置（$grantedCount/${items.size}）") },
                navigationIcon = { if (!onboarding) TextButton(onClick = onClose) { Text("返回") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (onboarding) {
                Text(
                    "锁屏看板和通知自动采集依赖下面几项系统设置。每一项都可以先跳过，之后随时在“设置 → 权限设置”里补开。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.inkSoft,
                )
            }
            items.forEach { item ->
                Column(
                    Modifier.fillMaxWidth().paperCard().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(item.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        MetaPill(
                            text = when {
                                item.granted -> "已就绪"
                                item.selfReported -> "需手动确认"
                                else -> "未开启"
                            },
                            tone = when {
                                item.granted -> PillTone.ACCENT
                                item.selfReported -> PillTone.NEUTRAL
                                else -> PillTone.WARN
                            },
                        )
                    }
                    Text(item.why, style = MaterialTheme.typography.bodyMedium)
                    Text(item.howTo, style = MaterialTheme.typography.bodySmall, color = palette.inkSoft)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        StampButton(
                            text = if (item.granted && !item.selfReported) "查看设置" else "去开启",
                            onClick = {
                                if (item.id == PermissionId.NOTIFICATIONS && !item.granted) {
                                    if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else checker.open(item.id)
                                } else {
                                    checker.open(item.id)
                                }
                            },
                            strong = !item.granted,
                        )
                        if (item.selfReported) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .padding(start = 8.dp)
                                    .clickable { checker.setConfirmed(item.id, !item.granted); refresh++ },
                            ) {
                                Checkbox(
                                    checked = item.granted,
                                    onCheckedChange = { checker.setConfirmed(item.id, it); refresh++ },
                                )
                                Text("我已设置", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
            Text(
                "不同 MagicOS / Android 版本的系统菜单名称可能略有差异。",
                style = MaterialTheme.typography.bodySmall,
                color = palette.inkSoft,
            )
            if (onboarding) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 4.dp)) {
                    StampButton("先跳过，直接用", onClose, strong = false)
                    StampButton("完成并进入", onClose, filled = true)
                }
            }
        }
    }
}
