package com.duban.app.board

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duban.app.core.BoardItem
import com.duban.app.core.BoardState
import com.duban.app.core.TaskStatus
import com.duban.app.ui.LocalPalette
import com.duban.app.ui.LocalStyle
import com.duban.app.ui.SectionLabel
import com.duban.app.ui.StampButton
import com.duban.app.ui.paperCard
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Scrim = Color(0x66000000)
private val OnWallpaper = Color(0xFFFBF7EE)
private val OnWallpaperSoft = Color(0xFFE2D8C4)

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")
private val dateFormat = DateTimeFormatter.ofPattern("EEEE · M月d日", Locale.CHINA)

/** The board as paper cards laid over the wallpaper: one next thing first, then today. */
@Composable
fun LockBoardScreen(
    board: BoardState,
    pendingCount: Int,
    now: LocalDateTime,
    onStart: (Long) -> Unit,
    onComplete: (Long) -> Unit,
    onOpenApp: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    val font = LocalStyle.current.font

    Box(Modifier.fillMaxSize().background(Scrim).swipeUpToDismiss(onDismiss)) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 22.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(Modifier.padding(horizontal = 6.dp)) {
                Text(now.format(clockFormat), color = OnWallpaper, fontSize = 60.sp, fontFamily = font)
                Text(now.format(dateFormat), color = OnWallpaperSoft, fontSize = 15.sp, fontFamily = font)
            }

            board.classItem?.let { cls ->
                PaperCard {
                    SectionLabel(if (cls.detail.startsWith("上课中")) "正在上课" else "下一节课")
                    Text(cls.title, color = palette.ink, fontSize = 22.sp, fontFamily = font, fontWeight = FontWeight.SemiBold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(cls.detail, color = if (cls.urgent) palette.seal else palette.inkSoft, fontSize = 14.sp, fontFamily = font)
                }
            }

            PaperCard {
                val next = board.next
                if (next == null) {
                    Text("现在没有待办", color = palette.ink, fontSize = 22.sp, fontFamily = font, fontWeight = FontWeight.SemiBold)
                    Text("想到什么，打开督办记一句。", color = palette.inkSoft, fontSize = 14.sp, fontFamily = font)
                } else {
                    SectionLabel("下一件")
                    Text(
                        next.title,
                        color = palette.ink,
                        fontSize = 26.sp,
                        lineHeight = 34.sp,
                        fontFamily = font,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(detailLine(next), color = if (next.overdue) palette.warn else palette.inkSoft, fontSize = 14.sp, fontFamily = font)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (next != null) {
                        val doing = next.status == TaskStatus.DOING
                        StampButton(if (doing) "完成" else "开始", { if (doing) onComplete(next.taskId) else onStart(next.taskId) })
                    }
                    StampButton("打开督办", onOpenApp, strong = false)
                }
            }

            if (board.today.isNotEmpty()) {
                PaperCard {
                    SectionLabel("今天")
                    board.today.forEach { item -> TodayRow(item, onComplete) }
                    if (board.moreTodayCount > 0) {
                        Text("还有 ${board.moreTodayCount} 件", color = palette.inkSoft, fontSize = 13.sp, fontFamily = font)
                    }
                }
            }

            board.examItem?.let { exam ->
                Text(
                    "${exam.title} · ${exam.detail}",
                    color = if (exam.urgent) palette.warn else OnWallpaper,
                    fontSize = 15.sp,
                    fontFamily = font,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }

            if (board.laterCount > 0) {
                Text(
                    "之后还有 ${board.laterCount} 件",
                    color = OnWallpaperSoft,
                    fontSize = 14.sp,
                    fontFamily = font,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }

            if (pendingCount > 0) {
                Text(
                    "$pendingCount 条待确认 · 打开督办处理",
                    color = OnWallpaper,
                    fontSize = 14.sp,
                    fontFamily = font,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }

            Spacer(Modifier.weight(1f))
            Text(
                "上滑回到系统锁屏",
                color = OnWallpaperSoft,
                fontSize = 13.sp,
                fontFamily = font,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Composable
private fun PaperCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().paperCard().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

@Composable
private fun TodayRow(item: BoardItem, onComplete: (Long) -> Unit) {
    val palette = LocalPalette.current
    val font = LocalStyle.current.font
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("○", color = palette.rule, fontSize = 16.sp, modifier = Modifier.padding(end = 10.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, color = palette.ink, fontSize = 17.sp, fontFamily = font, maxLines = 1, overflow = TextOverflow.Ellipsis)
            item.dueText?.let {
                Text(it, color = if (item.overdue) palette.warn else palette.inkSoft, fontSize = 12.sp, fontFamily = font)
            }
        }
        Text(
            "完成",
            color = palette.seal,
            fontSize = 14.sp,
            fontFamily = font,
            modifier = Modifier.clickable { onComplete(item.taskId) }.padding(horizontal = 10.dp, vertical = 10.dp),
        )
    }
}

private fun detailLine(item: BoardItem): String = listOfNotNull(
    item.dueText,
    item.estimateText,
    if (item.status == TaskStatus.DOING) "进行中" else "未开始",
).joinToString(" · ")
