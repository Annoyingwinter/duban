package com.duban.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.duban.app.core.DueText
import com.duban.app.data.PendingItem
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val editDueFormat = DateTimeFormatter.ofPattern("M月d日 HH:mm")

/** One captured item waiting for a yes or no. The original message is one tap away. */
@Composable
fun PendingCard(item: PendingItem, now: Instant, zone: ZoneId, vm: HomeViewModel) {
    val palette = LocalPalette.current
    var showOriginal by remember(item.id) { mutableStateOf(false) }
    var editing by remember(item.id) { mutableStateOf(false) }
    val detail = listOfNotNull(
        item.dueAt?.let { DueText.format(it, now, zone) },
        item.estimateMinutes?.let(DueText::estimate),
    ).joinToString(" · ")

    Column(Modifier.fillMaxWidth().paperCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = palette.inkSoft)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("来自 ${item.origin}", style = MaterialTheme.typography.bodySmall, color = palette.inkSoft, modifier = Modifier.weight(1f))
            if (item.originalText.isNotBlank()) {
                Text(
                    if (showOriginal) "收起原文" else "看原文",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.seal,
                    modifier = Modifier.clickable { showOriginal = !showOriginal }.padding(4.dp),
                )
            }
        }
        if (!item.aiParsed) Text("未经识别，按原文保存", style = MaterialTheme.typography.bodySmall, color = palette.warn)
        if (showOriginal) Text(item.originalText, style = MaterialTheme.typography.bodySmall, color = palette.inkSoft)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
            StampButton("确认", { vm.acceptPending(item.id) })
            StampButton("改", { editing = true }, strong = false)
            StampButton("忽略", { vm.ignorePending(item.id) }, strong = false)
        }
    }

    if (editing) PendingEditDialog(item, zone, onSave = { title, due -> vm.editPending(item.id, title, due); editing = false }, onCancel = { editing = false })
}

@Composable
private fun PendingEditDialog(item: PendingItem, zone: ZoneId, onSave: (String, Instant?) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(item.title) }
    var dueAt by remember { mutableStateOf(item.dueAt) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("改一下再确认") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("标题") })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(dueAt?.let { editDueFormat.format(it.atZone(zone)) } ?: "没有截止时间", Modifier.weight(1f))
                    TextButton(onClick = { pickDateTime(context, dueAt, zone) { dueAt = it } }) { Text("选时间") }
                    if (dueAt != null) TextButton(onClick = { dueAt = null }) { Text("清除") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (title.isNotBlank()) onSave(title.trim(), dueAt) }) { Text("保存") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("取消") } },
    )
}
