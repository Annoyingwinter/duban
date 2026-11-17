package com.duban.app.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.duban.app.core.Task
import java.time.format.DateTimeFormatter

private val dueFormat = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm")
private val estimatePresets = listOf(15 to "15 分钟", 30 to "30 分钟", 60 to "1 小时", 120 to "2 小时", 240 to "半天")

@Composable
fun TaskEditScreen(vm: HomeViewModel, taskId: Long, onDone: () -> Unit) {
    BackHandler(onBack = onDone)
    val flow = remember(taskId) { vm.task(taskId) }
    val task by flow.collectAsStateWithLifecycle(initialValue = null)
    // Wait for the row to load; a deleted task simply shows nothing until the caller navigates back.
    task?.let { EditForm(it, vm, onDone) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditForm(original: Task, vm: HomeViewModel, onDone: () -> Unit) {
    val context = LocalContext.current
    var title by remember(original.id) { mutableStateOf(original.title) }
    var note by remember(original.id) { mutableStateOf(original.note) }
    var dueAt by remember(original.id) { mutableStateOf(original.dueAt) }
    var estimate by remember(original.id) { mutableStateOf(original.estimateMinutes) }
    var customEstimate by remember(original.id) {
        mutableStateOf(original.estimateMinutes != null && estimatePresets.none { it.first == original.estimateMinutes })
    }
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = { Text("编辑待办") },
                navigationIcon = { TextButton(onClick = onDone) { Text("返回") } },
                actions = {
                    TextButton(onClick = {
                        vm.save(original.copy(title = title, note = note, dueAt = dueAt, estimateMinutes = estimate))
                        onDone()
                    }) { Text("保存") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("标题") })
            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("备注") }, minLines = 2)

            Column {
                Text("截止时间", style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(dueAt?.let { dueFormat.format(it.atZone(vm.zone)) } ?: "没有设", Modifier.weight(1f))
                    OutlinedButton(onClick = { pickDateTime(context, dueAt, vm.zone) { dueAt = it } }) { Text("选时间") }
                    if (dueAt != null) TextButton(onClick = { dueAt = null }) { Text("清除") }
                }
            }

            Column {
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

            Button(
                onClick = { confirmDelete = true },
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
            ) { Text("删除这条待办") }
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
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }
}
