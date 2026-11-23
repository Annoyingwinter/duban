package com.duban.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import com.duban.app.graph

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenDiag: () -> Unit,
    onOpenAi: () -> Unit,
    onOpenSchedule: () -> Unit,
) {
    val prefs = LocalContext.current.graph.prefs
    var boardEnabled by remember { mutableStateOf(prefs.boardEnabled) }
    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("设置") }, navigationIcon = { TextButton(onClick = onBack) { Text("返回") } })
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("锁屏看板", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "关掉后不再在锁屏上显示看板，常驻通知保留。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = boardEnabled, onCheckedChange = { boardEnabled = it; prefs.boardEnabled = it })
            }
            HorizontalDivider()
            SettingsLink("课表与考试", "从教务或截图导入，设置学期和作息时间", onOpenSchedule)
            HorizontalDivider()
            SettingsLink("AI 与采集", "填 API key、选应用和白名单", onOpenAi)
            HorizontalDivider()
            SettingsLink("权限设置", "看板不显示、隔夜消失时先看这里", onOpenPermissions)
            HorizontalDivider()
            SettingsLink("诊断日志", "出问题时复制给开发者", onOpenDiag)
        }
    }
}

@Composable
private fun SettingsLink(title: String, hint: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val diag = context.graph.diag
    var refresh by remember { mutableIntStateOf(0) }
    val lines = remember(refresh) { diag.readAll().asReversed() }
    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("诊断日志") }, navigationIcon = { TextButton(onClick = onBack) { Text("返回") } })
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val text = diag.readAll().joinToString("\n")
                    context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("督办诊断日志", text))
                }) { Text("复制全部") }
                OutlinedButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, diag.readAll().joinToString("\n"))
                    runCatching { context.startActivity(Intent.createChooser(send, "分享诊断日志")) }
                }) { Text("分享") }
                OutlinedButton(onClick = { diag.clear(); refresh++ }) { Text("清空") }
            }
            Text(
                "新的在上，共 ${lines.size} 条",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            LazyColumn { items(lines) { Text(it, fontSize = 12.sp, fontFamily = FontFamily.Monospace) } }
        }
    }
}
