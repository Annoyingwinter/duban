package com.duban.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.duban.app.board.BoardService

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { DebugPage() } } }
    }
}

/** Temporary page for the lock board device check. Replaced by the real home screen later. */
@Composable
private fun DebugPage() {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }

    val notificationsOn = remember(tick) { NotificationManagerCompat.from(context).areNotificationsEnabled() }
    val overlayOn = remember(tick) { Settings.canDrawOverlays(context) }
    val lines = remember(tick) { context.graph.diag.readAll().asReversed() }

    Column(Modifier.systemBarsPadding().padding(16.dp)) {
        Text("督办 · 锁屏看板测试版", style = MaterialTheme.typography.titleLarge)
        Text("先开下面两项权限，再点启动服务。然后息屏、亮屏看效果。", modifier = Modifier.padding(vertical = 8.dp))

        Button(
            onClick = { askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("1. 通知权限：" + if (notificationsOn) "已开" else "未开，点这里") }
        Button(
            onClick = {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}"),
                )
                runCatching { context.startActivity(intent) }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("2. 显示在其他应用上层：" + if (overlayOn) "已开" else "未开，点这里") }
        Button(onClick = { BoardService.start(context); tick++ }, modifier = Modifier.fillMaxWidth()) {
            Text("3. 启动服务")
        }
        OutlinedButton(
            onClick = {
                val text = context.graph.diag.readAll().joinToString("\n")
                context.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("督办诊断日志", text))
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("复制诊断日志（发给开发者）") }
        OutlinedButton(onClick = { tick++ }, modifier = Modifier.fillMaxWidth()) { Text("刷新日志") }

        Text(
            "诊断日志（新的在上）",
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 12.dp),
        )
        LazyColumn { items(lines) { Text(it, fontSize = 12.sp, fontFamily = FontFamily.Monospace) } }
    }
}
