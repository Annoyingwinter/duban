package com.duban.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.duban.app.core.QuickDue
import com.duban.app.core.QuickDueChoice
import com.duban.app.core.Task
import com.duban.app.core.TaskSource
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.format.DateTimeFormatter

private val dueFormat = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm")
private val createdFormat = DateTimeFormatter.ofPattern("M月d日 HH:mm")
private val estimatePresets = listOf(15 to "15 分钟", 30 to "30 分钟", 60 to "1 小时", 120 to "2 小时", 240 to "半天")

private sealed interface LoadState {
    data object Loading : LoadState
    data class Loaded(val task: Task?) : LoadState
}

@Composable
fun TaskEditScreen(vm: HomeViewModel, taskId: Long, onDone: () -> Unit) {
    val flow = remember(taskId) { vm.task(taskId).map<Task?, LoadState> { LoadState.Loaded(it) } }
    val loadState by flow.collectAsStateWithLifecycle(initialValue = LoadState.Loading)

    when (val current = loadState) {
        LoadState.Loading -> BackHandler(onBack = onDone)
        is LoadState.Loaded -> {
            val task = current.task
            if (task == null) {
                LaunchedEffect(Unit) { onDone() }
            } else {
                EditForm(task, vm, onDone)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditForm(original: Task, vm: HomeViewModel, onDone: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val haptics = LocalHapticFeedback.current

    var title by remember(original.id) { mutableStateOf(original.title) }
    var note by remember(original.id) { mutableStateOf(original.note) }
    var dueAt by remember(original.id) { mutableStateOf(original.dueAt) }
    var estimate by remember(original.id) { mutableStateOf(original.estimateMinutes) }
    var customEstimate by remember(original.id) {
        mutableStateOf(original.estimateMinutes != null && estimatePresets.none { it.first == original.estimateMinutes })
    }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    val canSave = title.isNotBlank()
    val hasChanges = title.trim() != original.title ||
        note.trim() != original.note ||
        dueAt != original.dueAt ||
        estimate != original.estimateMinutes

    fun handleBack() {
        if (hasChanges) confirmDiscard = true else onDone()
    }

    fun saveAndExit() {
        if (!canSave) return
        vm.save(original.copy(title = title, note = note, dueAt = dueAt, estimateMinutes = estimate))
        onDone()
    }

    BackHandler(onBack = ::handleBack)

    val sourceName = when (original.source) {
        TaskSource.MANUAL -> "手动记录"
        TaskSource.WECHAT -> "微信通知"
        TaskSource.QQ -> "QQ 通知"
        TaskSource.APP -> "应用通知"
        TaskSource.SHARE -> "系统分享"
        TaskSource.COURSE -> "课程"
        TaskSource.EXAM -> "考试"
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = { Text("待办详情") },
                navigationIcon = { TextButton(onClick = ::handleBack) { Text("返回") } },
                actions = {
                    StampButton(
                        text = "保存",
                        onClick = ::saveAndExit,
                        modifier = Modifier.padding(end = 12.dp),
                        filled = canSave && hasChanges,
                        enabled = canSave,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Direct status toggle card: 待完成 <-> 已完成
            Row(
                Modifier
                    .fillMaxWidth()
                    .paperCard()
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        vm.toggleComplete(original)
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SealCheckbox(
                    checked = original.isDone,
                    onToggle = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        vm.toggleComplete(original)
                    },
                )
                Column(Modifier.weight(1f).padding(start = 6.dp)) {
                    Text(
                        if (original.isDone) "已完成" else "待完成",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (original.isDone) palette.seal else palette.ink,
                    )
                    val meta = buildString {
                        append("$sourceName · 创建于 ${createdFormat.format(original.createdAt.atZone(vm.zone))}")
                        original.completedAt?.let { append(" · 完成于 ${createdFormat.format(it.atZone(vm.zone))}") }
                    }
                    Text(meta, style = MaterialTheme.typography.bodySmall, color = palette.inkSoft)
                }
                MetaPill(if (original.isDone) "点此设为待完成" else "点此标记完成", if (original.isDone) PillTone.NEUTRAL else PillTone.ACCENT)
            }

            Column(Modifier.fillMaxWidth().paperCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("标题") },
                    isError = !canSave,
                    supportingText = if (!canSave) ({ Text("标题不能为空") }) else null,
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("备注 / 原文摘录") },
                    minLines = 2,
                )
            }

            Column(Modifier.fillMaxWidth().paperCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("截止时间", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    if (dueAt != null) {
                        TextButton(onClick = { dueAt = null }) { Text("清除", color = palette.inkSoft) }
                    }
                }
                Text(
                    dueAt?.let { dueFormat.format(it.atZone(vm.zone)) } ?: "没有设截止时间",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (dueAt != null) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (dueAt != null) palette.ink else palette.inkSoft,
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val now = Instant.now()
                    FilterChip(
                        selected = false,
                        onClick = { dueAt = QuickDue.resolve(QuickDueChoice.TODAY, now, vm.zone) },
                        label = { Text("今天 23:59", fontSize = 12.sp) },
                    )
                    FilterChip(
                        selected = false,
                        onClick = { dueAt = QuickDue.resolve(QuickDueChoice.TOMORROW, now, vm.zone) },
                        label = { Text("明天 23:59", fontSize = 12.sp) },
                    )
                    FilterChip(
                        selected = false,
                        onClick = { dueAt = QuickDue.resolve(QuickDueChoice.THIS_SUNDAY, now, vm.zone) },
                        label = { Text("本周日", fontSize = 12.sp) },
                    )
                    FilterChip(
                        selected = dueAt != null,
                        onClick = { pickDateTime(context, dueAt, vm.zone) { dueAt = it } },
                        label = { Text("精确选时间", fontSize = 12.sp) },
                    )
                }
            }

            Column(Modifier.fillMaxWidth().paperCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("预估用时", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = estimate == null && !customEstimate,
                        onClick = { estimate = null; customEstimate = false },
                        label = { Text("不设") },
                    )
                    estimatePresets.forEach { (minutes, label) ->
                        FilterChip(
                            selected = !customEstimate && estimate == minutes,
                            onClick = { estimate = minutes; customEstimate = false },
                            label = { Text(label) },
                        )
                    }
                    FilterChip(selected = customEstimate, onClick = { customEstimate = true }, label = { Text("自定义") })
                }
                if (customEstimate) {
                    OutlinedTextField(
                        value = estimate?.toString() ?: "",
                        onValueChange = { input -> estimate = input.filter(Char::isDigit).take(4).toIntOrNull()?.takeIf { it > 0 } },
                        label = { Text("分钟数") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
            }

            StampButton(
                text = "删除这条待办",
                onClick = { confirmDelete = true },
                strong = false,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除这条待办？") },
            text = { Text("删除后无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDone()
                    vm.delete(original.id)
                }) { Text("删除", color = palette.warn) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("放弃未保存的修改？") },
            text = { Text("你对标题、备注或时间的改动尚未保存。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onDone()
                }) { Text("放弃修改", color = palette.warn) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text("继续编辑") }
            },
        )
    }
}
