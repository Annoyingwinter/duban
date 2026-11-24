package com.duban.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.duban.app.graph
import com.duban.app.permission.PermissionChecker

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenDiag: () -> Unit,
    onOpenAi: () -> Unit,
    onOpenSchedule: () -> Unit,
) {
    val context = LocalContext.current
    val graph = context.graph
    val palette = LocalPalette.current
    val prefs = graph.prefs
    var boardEnabled by remember { mutableStateOf(prefs.boardEnabled) }
    var refreshTick by remember { mutableIntStateOf(0) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshTick++ }

    val courses by graph.schedule.observeCourses().collectAsStateWithLifecycle(initialValue = emptyList())
    val exams by graph.schedule.observeExams().collectAsStateWithLifecycle(initialValue = emptyList())
    val hasApiKey = remember(refreshTick) { graph.secrets.apiKey != null }
    val overlayGranted = remember(refreshTick) { Settings.canDrawOverlays(context) }
    val permSummary = remember(refreshTick) {
        val list = PermissionChecker(context, prefs).items()
        val ok = list.count { it.granted }
        "$ok/${list.size} 项已就绪" to (ok == list.size)
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = { TextButton(onClick = onBack) { Text("返回") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { SectionLabel("锁屏与提醒") }
            item {
                Column(Modifier.fillMaxWidth().paperCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("锁屏看板", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "亮屏停留在锁屏时显示待办卡片；关掉后仍保留常驻通知。",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.inkSoft,
                            )
                        }
                        Switch(checked = boardEnabled, onCheckedChange = { boardEnabled = it; prefs.boardEnabled = it })
                    }
                    if (boardEnabled && !overlayGranted) {
                        Text(
                            "尚未开启“显示在其他应用上层”，锁屏看板暂时无法弹出。点下方“权限设置”开启。",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.warn,
                        )
                    }
                }
            }

            item { SectionLabel("功能配置") }
            item {
                val scheduleBadge = if (courses.isEmpty() && exams.isEmpty()) "未导入" else "${courses.size} 门课 · ${exams.size} 场考"
                SettingsCard(
                    title = "课表与考试",
                    hint = "从北科教务、截图或粘贴文字导入，也可手动添改",
                    badge = scheduleBadge,
                    badgeTone = if (courses.isEmpty() && exams.isEmpty()) PillTone.NEUTRAL else PillTone.ACCENT,
                    onClick = onOpenSchedule,
                )
            }
            item {
                SettingsCard(
                    title = "AI 与消息采集",
                    hint = "配置 DeepSeek API key、监听应用与群聊白名单",
                    badge = if (hasApiKey) "Key 已配置" else "未填 Key",
                    badgeTone = if (hasApiKey) PillTone.ACCENT else PillTone.WARN,
                    onClick = onOpenAi,
                )
            }

            item { SectionLabel("系统与排障") }
            item {
                SettingsCard(
                    title = "权限设置",
                    hint = "看板不显示、隔夜后台被杀或收不到通知时先检查这里",
                    badge = permSummary.first,
                    badgeTone = if (permSummary.second) PillTone.ACCENT else PillTone.WARN,
                    onClick = onOpenPermissions,
                )
            }
            item {
                SettingsCard(
                    title = "诊断日志",
                    hint = "查看本地运行记录，方便定位异常",
                    badge = null,
                    onClick = onOpenDiag,
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    hint: String,
    badge: String?,
    badgeTone: PillTone = PillTone.NEUTRAL,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().paperCard().clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (badge != null) MetaPill(badge, badgeTone)
            }
            Text(hint, style = MaterialTheme.typography.bodySmall, color = palette.inkSoft)
        }
        Text("›", color = palette.rule, fontSize = 22.sp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val diag = context.graph.diag
    var refresh by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    val lines = remember(refresh) { diag.readAll().asReversed() }
    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("诊断日志") },
                navigationIcon = { TextButton(onClick = onBack) { Text("返回") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StampButton("复制全部", {
                    val text = diag.readAll().joinToString("\n")
                    context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("督办诊断日志", text))
                    Toast.makeText(context, "已复制 ${lines.size} 条日志", Toast.LENGTH_SHORT).show()
                }, strong = false)
                StampButton("分享", {
                    val send = Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, diag.readAll().joinToString("\n"))
                    runCatching { context.startActivity(Intent.createChooser(send, "分享诊断日志")) }
                }, strong = false)
                if (lines.isNotEmpty()) {
                    StampButton("清空", { confirmClear = true }, strong = false)
                }
            }
            Text(
                "最新在上，共 ${lines.size} 条（不包含聊天原文）",
                style = MaterialTheme.typography.bodySmall,
                color = palette.inkSoft,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            LazyColumn(
                Modifier.fillMaxSize().paperCard().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (lines.isEmpty()) {
                    item { Text("暂无日志记录。", style = MaterialTheme.typography.bodySmall, color = palette.inkSoft) }
                } else {
                    items(lines) { Text(it, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = palette.ink) }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空诊断日志？") },
            text = { Text("将清除当前保存的全部本地运行记录。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    diag.clear()
                    refresh++
                }) { Text("清空", color = palette.warn) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } },
        )
    }
}
