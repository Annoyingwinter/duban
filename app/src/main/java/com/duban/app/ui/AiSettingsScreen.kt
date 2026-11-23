package com.duban.app.ui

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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.duban.app.ai.AiResult
import com.duban.app.core.CaptureApps
import com.duban.app.graph
import kotlinx.coroutines.launch

/** API key, connection test, capture switch and the whitelist. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val graph = context.graph
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onBack)

    var savedKey by remember { mutableStateOf(graph.secrets.apiKey) }
    var keyInput by remember { mutableStateOf("") }
    var testResult by remember { mutableStateOf<String?>(null) }
    var captureOn by remember { mutableStateOf(graph.prefs.wechatCaptureEnabled) }
    var apps by remember { mutableStateOf(graph.prefs.captureApps) }
    val toggleApp: (String) -> Unit = { pkg ->
        apps = if (pkg in apps) apps - pkg else apps + pkg
        graph.prefs.captureApps = apps
    }
    val conversations by graph.conversations.observeAll().collectAsStateWithLifecycle(initialValue = emptyList())

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("AI 与采集") }, navigationIcon = { TextButton(onClick = onBack) { Text("返回") } })
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SectionLabel("DeepSeek") }
            item {
                Column(Modifier.fillMaxWidth().paperCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        savedKey?.let { "已保存，末四位 ${it.takeLast(4)}" } ?: "还没有填 API key，识别功能不可用。",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("或者手动输入 API key") },
                        placeholder = { Text("sk-...") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                    )
                    // One tap for the usual case: the key was just copied from the DeepSeek console.
                    StampButton("粘贴剪贴板里的 key 并保存", {
                        val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                            .primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                        if (clip.isNullOrEmpty()) {
                            testResult = "剪贴板是空的。先去复制 key，再回来点这里。"
                        } else {
                            graph.secrets.apiKey = clip
                            savedKey = graph.secrets.apiKey
                            keyInput = ""
                            testResult = "已保存。点“测试连接”确认能用。"
                        }
                    })
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StampButton("保存", {
                            if (keyInput.isNotBlank()) {
                                graph.secrets.apiKey = keyInput
                                savedKey = graph.secrets.apiKey
                                keyInput = ""
                                testResult = null
                            }
                        })
                        StampButton("测试连接", {
                            testResult = "正在连接…"
                            scope.launch {
                                testResult = when (val result = graph.ai.ping()) {
                                    is AiResult.Ok -> "连接正常，模型 deepseek-flash 可用。"
                                    is AiResult.Failed -> "连接失败：${result.reason}"
                                }
                            }
                        }, strong = false)
                        if (savedKey != null) {
                            StampButton("清除", { graph.secrets.apiKey = null; savedKey = null; testResult = null }, strong = false)
                        }
                    }
                    testResult?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = palette.inkSoft) }
                    Text("key 只存在这台手机上，加密保存。", style = MaterialTheme.typography.bodySmall, color = palette.inkSoft)
                }
            }

            item { SectionLabel("通知采集") }
            item {
                Row(Modifier.fillMaxWidth().paperCard().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("自动读取白名单会话的通知", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "只有下面勾选的会话、且像是通知或截止的消息，才会发给模型。",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.inkSoft,
                        )
                    }
                    Switch(checked = captureOn, onCheckedChange = { captureOn = it; graph.prefs.wechatCaptureEnabled = it })
                }
            }

            item { SectionLabel("读哪些应用") }
            items(CaptureApps.all, key = { "app:" + it.packageName }) { app ->
                Row(
                    Modifier.fillMaxWidth().paperCard().clickable { toggleApp(app.packageName) }.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = app.packageName in apps, onCheckedChange = { toggleApp(app.packageName) })
                    Text(app.label, style = MaterialTheme.typography.bodyLarge)
                }
            }

            item { SectionLabel("白名单") }
            if (conversations.isEmpty()) {
                item {
                    Text(
                        "还没有会话。开启通知使用权后，群或好友来过通知才会出现在这里。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.inkSoft,
                    )
                }
            }
            items(conversations, key = { it.name }) { conversation ->
                Row(
                    Modifier.fillMaxWidth().paperCard()
                        .clickable { scope.launch { graph.conversations.setWhitelisted(conversation.name, !conversation.whitelisted) } }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = conversation.whitelisted,
                        onCheckedChange = { scope.launch { graph.conversations.setWhitelisted(conversation.name, it) } },
                    )
                    Text(conversation.name, style = MaterialTheme.typography.bodyLarge)
                }
            }

            item { SectionLabel("数据") }
            item { StampButton("清空待确认记录", { scope.launch { graph.pending.clearAll() } }, strong = false) }
        }
    }
}
