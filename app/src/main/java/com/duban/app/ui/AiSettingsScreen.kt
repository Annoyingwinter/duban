package com.duban.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.duban.app.ai.AiResult
import com.duban.app.core.CaptureApps
import com.duban.app.graph
import kotlinx.coroutines.launch

/** API key, connection test, capture switch and the whitelist. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val graph = context.graph
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onBack)

    var savedKey by remember { mutableStateOf(graph.secrets.apiKey) }
    var keyInput by remember { mutableStateOf("") }
    var showKeyText by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testOk by remember { mutableStateOf<Boolean?>(null) }
    var captureOn by remember { mutableStateOf(graph.prefs.wechatCaptureEnabled) }
    var apps by remember { mutableStateOf(graph.prefs.captureApps) }
    var searchQuery by remember { mutableStateOf("") }
    var confirmClearPending by remember { mutableStateOf(false) }
    var confirmClearConversations by remember { mutableStateOf(false) }
    var whitelistOnly by remember { mutableStateOf(graph.prefs.whitelistOnly) }
    var overlayPosition by remember { mutableStateOf(graph.prefs.overlayPosition) }
    val snackbar = remember { SnackbarHostState() }
    var confirmClearKey by remember { mutableStateOf(false) }

    val toggleApp: (String) -> Unit = { pkg ->
        apps = if (pkg in apps) apps - pkg else apps + pkg
        graph.prefs.captureApps = apps
    }
    val conversations by graph.conversations.observeAll().collectAsStateWithLifecycle(initialValue = emptyList())
    val filteredConversations = remember(conversations, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) conversations else conversations.filter { it.name.contains(q, ignoreCase = true) }
    }
    val whitelistedCount = remember(conversations) { conversations.count { it.whitelisted } }
    val nonWhitelistedCount = conversations.size - whitelistedCount

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("AI 与消息采集") },
                navigationIcon = { TextButton(onClick = onBack) { Text("返回") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SectionLabel("DeepSeek 模型") }
            item {
                Column(Modifier.fillMaxWidth().paperCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetaPill(if (savedKey != null) "已保存" else "未配置", if (savedKey != null) PillTone.ACCENT else PillTone.WARN)
                        Text(
                            savedKey?.let { "末四位 ${it.takeLast(4)}（本地加密存储）" } ?: "还没有填 API key，识别功能暂不可用",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.inkSoft,
                        )
                    }
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("输入新的 API key") },
                        placeholder = { Text("sk-...") },
                        singleLine = true,
                        visualTransformation = if (showKeyText) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            if (keyInput.isNotEmpty()) {
                                TextButton(onClick = { showKeyText = !showKeyText }) {
                                    Text(if (showKeyText) "隐藏" else "显示", fontSize = 12.sp)
                                }
                            }
                        },
                    )
                    StampButton("粘贴剪贴板里的 key 并保存", {
                        val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                            .primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                        if (clip.isNullOrEmpty()) {
                            testOk = false
                            testResult = "剪贴板是空的。先去复制 key，再回来点这里。"
                        } else {
                            graph.secrets.apiKey = clip
                            savedKey = graph.secrets.apiKey
                            keyInput = ""
                            testOk = true
                            testResult = "已从剪贴板保存，可点“测试连接”确认。"
                        }
                    })
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StampButton(
                            text = "保存输入",
                            onClick = {
                                if (keyInput.isNotBlank()) {
                                    graph.secrets.apiKey = keyInput
                                    savedKey = graph.secrets.apiKey
                                    keyInput = ""
                                    testOk = true
                                    testResult = "已保存。"
                                }
                            },
                            filled = keyInput.isNotBlank(),
                            enabled = keyInput.isNotBlank(),
                        )
                        StampButton(
                            text = if (testing) "连接中…" else "测试连接",
                            onClick = {
                                if (testing) return@StampButton
                                testing = true
                                testOk = null
                                testResult = "正在连接 DeepSeek…"
                                scope.launch {
                                    when (val result = graph.ai.ping()) {
                                        is AiResult.Ok -> {
                                            testOk = true
                                            testResult = "连接正常，模型 deepseek-flash 可用。"
                                        }
                                        is AiResult.Failed -> {
                                            testOk = false
                                            testResult = "连接失败：${result.reason}"
                                        }
                                    }
                                    testing = false
                                }
                            },
                            strong = false,
                            enabled = !testing && savedKey != null,
                        )
                        if (savedKey != null) {
                            StampButton("清除", { confirmClearKey = true }, strong = false)
                        }
                    }
                    testResult?.let { msg ->
                        val color = when (testOk) {
                            true -> palette.seal
                            false -> palette.warn
                            null -> palette.inkSoft
                        }
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = color)
                    }
                }
            }

            item { SectionLabel("通知采集") }
            item {
                Column(Modifier.fillMaxWidth().paperCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("自动读取白名单会话的通知", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "仅处理下方已勾选应用、且在白名单内、且包含截止/提交等特征的消息。",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.inkSoft,
                            )
                        }
                        Switch(checked = captureOn, onCheckedChange = { captureOn = it; graph.prefs.wechatCaptureEnabled = it })
                    }
                    Text("待办建议的悬浮卡片放在：", style = MaterialTheme.typography.labelLarge, color = palette.ink)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("right" to "右下角", "left" to "左下角", "top" to "顶部").forEach { (value, label) ->
                            FilterChip(
                                selected = overlayPosition == value,
                                onClick = { overlayPosition = value; graph.prefs.overlayPosition = value },
                                label = { Text(label) },
                            )
                        }
                    }
                    Text("监听哪些应用的通知：", style = MaterialTheme.typography.labelLarge, color = palette.ink)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        CaptureApps.all.forEach { app ->
                            FilterChip(
                                selected = app.packageName in apps,
                                onClick = { toggleApp(app.packageName) },
                                label = { Text(app.label) },
                            )
                        }
                    }
                }
            }

            item {
                Row(Modifier.fillMaxWidth().paperCard().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("只读白名单里的会话", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (whitelistOnly) "只有下面勾选的会话会被识别。" else "关闭时，勾选的应用里所有会话都会识别（推荐）；闲聊会先在手机上过滤掉。",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.inkSoft,
                        )
                    }
                    Switch(checked = whitelistOnly, onCheckedChange = { whitelistOnly = it; graph.prefs.whitelistOnly = it })
                }
            }

            item {
                SectionLabel(
                    text = "会话白名单（已选 $whitelistedCount / 共 ${conversations.size}）",
                    trailing = if (conversations.isNotEmpty()) {
                        {
                            // With a search typed, select-all acts on the matches only.
                            val targets = filteredConversations
                            val allOn = targets.isNotEmpty() && targets.all { it.whitelisted }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    when {
                                        allOn -> "全不选"
                                        searchQuery.isNotBlank() -> "全选搜到的"
                                        else -> "全选"
                                    },
                                    color = palette.seal,
                                    fontSize = 12.sp,
                                    modifier = Modifier
                                        .clickable { scope.launch { graph.conversations.setWhitelisted(targets.map { it.name }, !allOn) } }
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                                if (nonWhitelistedCount > 0) {
                                    Text(
                                        "清除未勾选",
                                        color = palette.inkSoft,
                                        fontSize = 12.sp,
                                        modifier = Modifier
                                            .clickable { confirmClearConversations = true }
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    } else null,
                )
            }
            if (conversations.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().paperCard().padding(16.dp)) {
                        Text(
                            "还没有记录到会话。开启“通知使用权”后，勾选应用收到过通知的群或好友会自动出现在这里供你勾选。",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.inkSoft,
                        )
                    }
                }
            } else {
                if (conversations.size >= 6) {
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("搜索群名或联系人…", fontSize = 14.sp) },
                            singleLine = true,
                        )
                    }
                }
                items(filteredConversations, key = { it.name }) { conversation ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .paperCard()
                            .clickable { scope.launch { graph.conversations.setWhitelisted(conversation.name, !conversation.whitelisted) } }
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = conversation.whitelisted,
                            onCheckedChange = { scope.launch { graph.conversations.setWhitelisted(conversation.name, it) } },
                        )
                        Text(conversation.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        if (conversation.whitelisted) {
                            MetaPill("白名单", PillTone.ACCENT, Modifier.padding(end = 8.dp))
                        }
                    }
                }
            }

            item { SectionLabel("本地隐私数据") }
            item {
                Column(Modifier.fillMaxWidth().paperCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "原始通知文本仅保存在本机，超过 7 天会自动抹除；你也可以随时手动清空全部待确认与历史原消息记录。",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.inkSoft,
                    )
                    StampButton("清空全部待确认与原文记录", { confirmClearPending = true }, strong = false)
                }
            }
        }
    }

    if (confirmClearPending) {
        AlertDialog(
            onDismissRequest = { confirmClearPending = false },
            title = { Text("清空待确认记录？") },
            text = { Text("所有未处理的待确认卡片及已保存的通知原文将被立即清除。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearPending = false
                    scope.launch { graph.pending.clearAll() }
                }) { Text("清空", color = palette.warn) }
            },
            dismissButton = { TextButton(onClick = { confirmClearPending = false }) { Text("取消") } },
        )
    }

    if (confirmClearConversations) {
        AlertDialog(
            onDismissRequest = { confirmClearConversations = false },
            title = { Text("清除 $nonWhitelistedCount 个未勾选的会话？") },
            text = {
                Text(
                    "已勾选的 $whitelistedCount 个会话不受影响。被清除的会话以后再来通知时，会重新出现在列表里。" +
                        if (whitelistedCount == 0) "\n\n你现在一个都没勾选，这会清空整个列表。" else "",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearConversations = false
                    scope.launch {
                        val removed = graph.conversations.clearNonWhitelisted()
                        if (removed.isEmpty()) return@launch
                        val result = snackbar.showSnackbar(
                            message = "已清除 ${removed.size} 个会话",
                            actionLabel = "撤销",
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed) graph.conversations.restore(removed)
                    }
                }) { Text("清除", color = palette.warn) }
            },
            dismissButton = { TextButton(onClick = { confirmClearConversations = false }) { Text("取消") } },
        )
    }

    if (confirmClearKey) {
        AlertDialog(
            onDismissRequest = { confirmClearKey = false },
            title = { Text("清除已保存的 API key？") },
            text = { Text("清除后将无法使用 AI 自动识别待办与课表，直到重新填入。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearKey = false
                    graph.secrets.apiKey = null
                    savedKey = null
                    testResult = null
                }) { Text("清除", color = palette.warn) }
            },
            dismissButton = { TextButton(onClick = { confirmClearKey = false }) { Text("取消") } },
        )
    }
}
