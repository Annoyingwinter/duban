package com.duban.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duban.app.core.DueText
import com.duban.app.core.QuickDue
import com.duban.app.core.QuickDueChoice
import com.duban.app.data.PendingItem
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val editDueFormat = DateTimeFormatter.ofPattern("M月d日 HH:mm")

/** One captured item waiting for a yes or no. The original message is one tap away. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PendingCard(item: PendingItem, now: Instant, zone: ZoneId, vm: HomeViewModel) {
    val palette = LocalPalette.current
    var showOriginal by remember(item.id) { mutableStateOf(false) }
    var editing by remember(item.id) { mutableStateOf(false) }
    val dueLabel = item.dueAt?.let { DueText.format(it, now, zone) }
    val estimateLabel = item.estimateMinutes?.let(DueText::estimate)
    val overdue = item.dueAt != null && !item.dueAt.isAfter(now)

    Column(Modifier.fillMaxWidth().paperCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            MetaPill("来自 ${item.origin}", PillTone.NEUTRAL)
            if (dueLabel != null) {
                MetaPill(dueLabel, if (overdue) PillTone.WARN else PillTone.ACCENT)
            }
            if (estimateLabel != null) {
                MetaPill(estimateLabel, PillTone.NEUTRAL)
            }
            if (!item.aiParsed) {
                MetaPill("未识别·按原文保存", PillTone.WARN)
            }
        }

        if (item.originalText.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (showOriginal) "▾ 收起原消息" else "▸ 查看原消息",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.seal,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { showOriginal = !showOriginal }
                        .padding(vertical = 2.dp, horizontal = 2.dp),
                )
            }
        }

        if (showOriginal && item.originalText.isNotBlank()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.paper.copy(alpha = 0.7f))
                    .padding(10.dp),
            ) {
                Text(item.originalText, style = MaterialTheme.typography.bodySmall, color = palette.inkSoft)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 2.dp)) {
            StampButton("确认加入", { vm.acceptPending(item.id) }, filled = true)
            StampButton("修改", { editing = true }, strong = false)
            StampButton("忽略", { vm.ignorePending(item.id) }, strong = false)
        }
    }

    if (editing) {
        PendingEditDialog(
            item = item,
            now = now,
            zone = zone,
            onSaveAndAccept = { title, due ->
                vm.acceptEditedPending(item.id, title, due)
                editing = false
            },
            onSaveOnly = { title, due ->
                vm.editPending(item.id, title, due)
                editing = false
            },
            onCancel = { editing = false },
        )
    }
}

@Composable
private fun PendingEditDialog(
    item: PendingItem,
    now: Instant,
    zone: ZoneId,
    onSaveAndAccept: (String, Instant?) -> Unit,
    onSaveOnly: (String, Instant?) -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    var title by remember(item.id, item.title) { mutableStateOf(item.title) }
    var dueAt by remember(item.id, item.dueAt) { mutableStateOf(item.dueAt) }
    val valid = title.isNotBlank()

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("修改待确认事项") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("标题") },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        dueAt?.let { editDueFormat.format(it.atZone(zone)) } ?: "没有截止时间",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    if (dueAt != null) {
                        TextButton(onClick = { dueAt = null }) { Text("清除") }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = false,
                        onClick = { dueAt = QuickDue.resolve(QuickDueChoice.TODAY, now, zone) },
                        label = { Text("今天", fontSize = 12.sp) },
                    )
                    FilterChip(
                        selected = false,
                        onClick = { dueAt = QuickDue.resolve(QuickDueChoice.TOMORROW, now, zone) },
                        label = { Text("明天", fontSize = 12.sp) },
                    )
                    FilterChip(
                        selected = false,
                        onClick = { pickDateTime(context, dueAt, zone) { dueAt = it } },
                        label = { Text("选时间", fontSize = 12.sp) },
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(enabled = valid, onClick = { onSaveOnly(title.trim(), dueAt) }) { Text("仅保存") }
                TextButton(enabled = valid, onClick = { onSaveAndAccept(title.trim(), dueAt) }) { Text("保存并确认") }
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("取消") } },
    )
}
