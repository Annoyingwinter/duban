package com.duban.app.board

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duban.app.core.BoardItem
import com.duban.app.core.BoardState
import com.duban.app.core.TaskStatus
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Scrim = Color(0x73000000)
private val CardFill = Color(0xD91B2030)
private val Primary = Color.White
private val Secondary = Color(0xFFB8C0D4)
private val Faint = Color(0xFF8E9AB8)
private val Warn = Color(0xFFFFB4A9)
private val Accent = Color(0xFF8AB4FF)

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")
private val dateFormat = DateTimeFormatter.ofPattern("EEEE M月d日", Locale.CHINA)

/** The board as cards over the wallpaper: one next thing first, then today. */
@Composable
fun LockBoardScreen(
    board: BoardState,
    now: LocalDateTime,
    onStart: (Long) -> Unit,
    onComplete: (Long) -> Unit,
    onOpenApp: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Scrim).swipeUpToDismiss(onDismiss)) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(Modifier.padding(horizontal = 8.dp)) {
                Text(now.format(clockFormat), color = Primary, fontSize = 56.sp, fontWeight = FontWeight.Light)
                Text(now.format(dateFormat), color = Secondary, fontSize = 15.sp)
            }

            BoardCard {
                val next = board.next
                if (next == null) {
                    Text("现在没有待办", color = Primary, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    Text("想到什么，打开督办记一句。", color = Secondary, fontSize = 14.sp)
                } else {
                    Text("下一件", color = Faint, fontSize = 13.sp)
                    Text(
                        next.title,
                        color = Primary,
                        fontSize = 26.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(detailLine(next), color = if (next.overdue) Warn else Secondary, fontSize = 14.sp)
                    Spacer(Modifier.height(6.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (next != null) {
                        Button(
                            onClick = { if (next.status == TaskStatus.DOING) onComplete(next.taskId) else onStart(next.taskId) },
                            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color(0xFF0B1B3A)),
                        ) { Text(if (next.status == TaskStatus.DOING) "完成" else "开始") }
                    }
                    OutlinedButton(
                        onClick = onOpenApp,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Primary),
                    ) { Text("打开督办") }
                }
            }

            if (board.today.isNotEmpty()) {
                BoardCard {
                    Text("今天", color = Faint, fontSize = 13.sp)
                    board.today.forEach { item -> TodayRow(item, onComplete) }
                    if (board.moreTodayCount > 0) Text("还有 ${board.moreTodayCount} 件", color = Faint, fontSize = 13.sp)
                }
            }

            if (board.laterCount > 0) {
                Text("之后还有 ${board.laterCount} 件", color = Secondary, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 8.dp))
            }

            Spacer(Modifier.weight(1f))
            Text(
                "上滑回到系统锁屏",
                color = Secondary,
                fontSize = 13.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Composable
private fun BoardCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardFill).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        content = content,
    )
}

@Composable
private fun TodayRow(item: BoardItem, onComplete: (Long) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(item.title, color = Primary, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            item.dueText?.let { Text(it, color = if (item.overdue) Warn else Faint, fontSize = 12.sp) }
        }
        TextButton(onClick = { onComplete(item.taskId) }, colors = ButtonDefaults.textButtonColors(contentColor = Accent)) {
            Text("完成")
        }
    }
}

private fun detailLine(item: BoardItem): String = listOfNotNull(
    item.dueText,
    item.estimateText,
    if (item.status == TaskStatus.DOING) "进行中" else "未开始",
).joinToString(" · ")
