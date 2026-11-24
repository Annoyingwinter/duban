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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duban.app.core.BoardItem
import com.duban.app.core.BoardState
import com.duban.app.ui.LocalPalette
import com.duban.app.ui.LocalStyle
import com.duban.app.ui.SealCheckbox
import com.duban.app.ui.SectionLabel
import com.duban.app.ui.StampButton
import com.duban.app.ui.paperCard
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Scrim = Color(0x70000000)
private val OnWallpaper = Color(0xFFFBF7EE)
private val OnWallpaperSoft = Color(0xFFE2D8C4)

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")
private val dateFormat = DateTimeFormatter.ofPattern("EEEE · M月d日", Locale.CHINA)

/** The board as paper cards laid over the wallpaper: #1 todo first, then today's list. */
@Composable
fun LockBoardScreen(
    board: BoardState,
    pendingCount: Int,
    now: LocalDateTime,
    onComplete: (Long) -> Unit,
    onOpenApp: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    val font = LocalStyle.current.font
    val haptics = LocalHapticFeedback.current

    Box(Modifier.fillMaxSize().background(Scrim).swipeUpToDismiss(onDismiss)) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 22.dp, vertical = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.padding(horizontal = 4.dp)) {
                Text(now.format(clockFormat), color = OnWallpaper, fontSize = 58.sp, fontFamily = font)
                Text(now.format(dateFormat), color = OnWallpaperSoft, fontSize = 15.sp, fontFamily = font)
            }

            board.classItem?.let { cls ->
                PaperCard {
                    SectionLabel(if (cls.detail.startsWith("上课中")) "正在上课" else "下一节课")
                    Text(
                        cls.title,
                        color = palette.ink,
                        fontSize = 21.sp,
                        fontFamily = font,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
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
                        fontSize = 25.sp,
                        lineHeight = 33.sp,
                        fontFamily = font,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        detailLine(next),
                        color = if (next.overdue) palette.warn else palette.inkSoft,
                        fontSize = 14.sp,
                        fontFamily = font,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (next != null) {
                        StampButton("完成", {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onComplete(next.taskId)
                        }, filled = true)
                    }
                    StampButton("打开督办", onOpenApp, strong = false)
                }
            }

            if (board.today.isNotEmpty()) {
                PaperCard {
                    SectionLabel("待完成")
                    board.today.forEach { item ->
                        TodayRow(item) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onComplete(item.taskId)
                        }
                    }
                    if (board.moreTodayCount > 0) {
                        Text("还有 ${board.moreTodayCount} 件", color = palette.inkSoft, fontSize = 13.sp, fontFamily = font)
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                board.examItem?.let { exam ->
                    Text(
                        "${exam.title} · ${exam.detail}",
                        color = if (exam.urgent) palette.warn else OnWallpaper,
                        fontSize = 14.sp,
                        fontFamily = font,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (board.laterCount > 0) {
                    Text(
                        "之后 ${board.laterCount} 件",
                        color = OnWallpaperSoft,
                        fontSize = 13.sp,
                        fontFamily = font,
                    )
                }
            }

            if (pendingCount > 0) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x33FBF7EE))
                        .clickable(onClick = onOpenApp)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        "$pendingCount 条待确认 · 点此打开督办处理",
                        color = OnWallpaper,
                        fontSize = 13.sp,
                        fontFamily = font,
                    )
                }
            }

            Spacer(Modifier.weight(1f))
            Text(
                "上滑回到系统锁屏",
                color = OnWallpaperSoft,
                fontSize = 12.sp,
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
private fun TodayRow(item: BoardItem, onComplete: () -> Unit) {
    val palette = LocalPalette.current
    val font = LocalStyle.current.font
    Row(verticalAlignment = Alignment.CenterVertically) {
        SealCheckbox(
            checked = false,
            overdue = item.overdue,
            onToggle = onComplete,
        )
        Column(Modifier.weight(1f).padding(start = 6.dp)) {
            Text(item.title, color = palette.ink, fontSize = 16.sp, fontFamily = font, maxLines = 1, overflow = TextOverflow.Ellipsis)
            item.dueText?.let {
                Text(it, color = if (item.overdue) palette.warn else palette.inkSoft, fontSize = 12.sp, fontFamily = font)
            }
        }
        Text(
            "完成",
            color = palette.seal,
            fontSize = 13.sp,
            fontFamily = font,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .clickable(onClick = onComplete)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}

private fun detailLine(item: BoardItem): String =
    listOfNotNull(item.dueText, item.estimateText).joinToString(" · ").ifEmpty { "待完成" }
