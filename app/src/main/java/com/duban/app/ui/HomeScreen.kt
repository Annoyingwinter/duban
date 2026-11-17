package com.duban.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.duban.app.core.DueText
import com.duban.app.core.QuickDueChoice
import com.duban.app.core.Task
import com.duban.app.core.TaskStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: HomeViewModel, onOpenTask: (Long) -> Unit, onOpenSettings: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val sections = state.sections
    val pending by vm.pending.collectAsStateWithLifecycle()
    var showDone by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SealMark()
                        Text("督办", modifier = Modifier.padding(start = 10.dp))
                    }
                },
                actions = { TextButton(onClick = onOpenSettings) { Text("设置") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = { QuickAddBar(vm) },
    ) { padding ->
        if (sections.isEmpty && pending.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("还没有待办。在下面记一句。", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (pending.isNotEmpty()) {
                item(key = "header-pending") { SectionLabel("待确认 ${pending.size}", Modifier.padding(top = 6.dp)) }
                items(pending, key = { "p${it.id}" }) { PendingCard(it, state.now, vm.zone, vm) }
            }
            section("进行中", sections.doing, state.now, vm, onOpenTask)
            section("今天", sections.today, state.now, vm, onOpenTask)
            section("之后", sections.later, state.now, vm, onOpenTask)
            section("没定时间", sections.undated, state.now, vm, onOpenTask)
            if (sections.done.isNotEmpty()) {
                item(key = "done-header") {
                    TextButton(onClick = { showDone = !showDone }) {
                        Text(if (showDone) "收起已完成" else "已完成 ${sections.done.size} 件")
                    }
                }
                if (showDone) items(sections.done, key = { it.id }) { TaskRow(it, state.now, vm, onOpenTask) }
            }
        }
    }
}

private fun LazyListScope.section(
    title: String,
    tasks: List<Task>,
    now: Instant,
    vm: HomeViewModel,
    onOpenTask: (Long) -> Unit,
) {
    if (tasks.isEmpty()) return
    item(key = "header-$title") {
        SectionLabel(title, Modifier.padding(top = 6.dp))
    }
    items(tasks, key = { it.id }) { TaskRow(it, now, vm, onOpenTask) }
}

@Composable
private fun TaskRow(task: Task, now: Instant, vm: HomeViewModel, onOpenTask: (Long) -> Unit) {
    val done = task.status == TaskStatus.DONE
    val overdue = !done && task.dueAt != null && !task.dueAt.isAfter(now)
    val detail = listOfNotNull(
        task.dueAt?.takeIf { !done }?.let { DueText.format(it, now, vm.zone) },
        task.estimateMinutes?.let(DueText::estimate),
    ).joinToString(" · ")

    Box(Modifier.fillMaxWidth().paperCard().clickable { onOpenTask(task.id) }) {
        Row(Modifier.padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    task.title,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                )
                if (detail.isNotEmpty()) {
                    Text(
                        detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            when (task.status) {
                TaskStatus.TODO -> StampButton("开始", { vm.start(task.id) }, strong = false)
                TaskStatus.DOING -> StampButton("完成", { vm.complete(task.id) })
                TaskStatus.DONE -> StampButton("恢复", { vm.reopen(task.id) }, strong = false)
            }
        }
    }
}

private val customDueFormat = DateTimeFormatter.ofPattern("M月d日 HH:mm")

@Composable
private fun QuickAddBar(vm: HomeViewModel) {
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    var choice by rememberSaveable { mutableStateOf(QuickDueChoice.NONE) }
    var customMillis by rememberSaveable { mutableStateOf<Long?>(null) }

    fun submit() {
        if (text.isBlank()) return
        vm.quickAdd(text, choice, customMillis?.let(Instant::ofEpochMilli))
        text = ""
        choice = QuickDueChoice.NONE
        customMillis = null
    }

    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    QuickDueChoice.NONE to "不设",
                    QuickDueChoice.TODAY to "今天",
                    QuickDueChoice.TOMORROW to "明天",
                    QuickDueChoice.THIS_SUNDAY to "本周日",
                ).forEach { (value, label) ->
                    FilterChip(
                        selected = customMillis == null && choice == value,
                        onClick = { choice = value; customMillis = null },
                        label = { Text(label) },
                    )
                }
                FilterChip(
                    selected = customMillis != null,
                    onClick = { pickDateTime(context, customMillis?.let(Instant::ofEpochMilli)) { customMillis = it.toEpochMilli() } },
                    label = {
                        val picked = customMillis?.let { customDueFormat.format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) }
                        Text(picked ?: "选时间")
                    },
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("记一句，比如：交实验报告") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submit() }),
                )
                StampButton("记下", { submit() }, Modifier.padding(start = 10.dp))
            }
        }
    }
}
