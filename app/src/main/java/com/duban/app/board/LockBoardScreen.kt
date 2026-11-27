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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Modifier
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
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
    onUndo: (Long) -> Unit,
    onOpenApp: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalPalette.current
    val font = LocalStyle.current.font
    val haptics = LocalHapticFeedback.current

    // The board shows up the moment the phone is picked up, so a single tap must never finish a task:
    // completing takes a long press, and the last completion can be undone for a few seconds.
    var hint by remember { mutableStateOf(false) }
    var justDone by remember { mutableStateOf<Pair<Long, String>?>(null) }
    LaunchedEffect(hint) { if (hint) { delay(3000); hint = false } }
    LaunchedEffect(justDone) { if (justDone != null) { delay(6000); justDone = null } }
    val complete: (Long, String) -> Unit = { id, title ->
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        onComplete(id)
        justDone = id to title
    }

    Box(Modifier.fillMaxSize().background(Scrim).swipeUpToDismiss(onDismiss), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.fillMaxSize().widthIn(max = 560.dp).systemBarsPadding().padding(horizontal = 22.dp, vertical = 26.dp),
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
                        HoldToComplete(onTap = { hint = true }, onHold = { complete(next.taskId, next.title) }) {
                            StampButton("长按完成", { hint = true }, filled = true)
                        }
                    }
                    StampButton("打开督办", onOpenApp, strong = false)
                }
            }

            if (board.today.isNotEmpty()) {
                PaperCard {
                    SectionLabel("待完成")
                    board.today.forEach { item ->
                        TodayRow(item, onTap = { hint = true }, onHold = { complete(item.taskId, item.title) })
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

            if (hint) {
                Text("要长按“完成”才会勾掉，防止拿起手机时误触", color = OnWallpaper, fontSize = 14.sp, fontFamily = font,
                    modifier = Modifier.padding(horizontal = 6.dp))
            }
            justDone?.let { (id, title) ->
                Row(
                    Modifier.fillMaxWidth().paperCard().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("已完成「${title.take(14)}」", color = palette.ink, fontSize = 14.sp, fontFamily = font,
                        modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    StampButton("撤销", { onUndo(id); justDone = null }, strong = false)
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
private fun TodayRow(item: BoardItem, onTap: () -> Unit, onHold: () -> Unit) {
    val palette = LocalPalette.current
    val font = LocalStyle.current.font
    Row(verticalAlignment = Alignment.CenterVertically) {
        HoldToComplete(onTap = onTap, onHold = onHold) {
            SealCheckbox(checked = false, overdue = item.overdue, onToggle = onTap)
        }
        Column(Modifier.weight(1f).padding(start = 6.dp)) {
            Text(item.title, color = palette.ink, fontSize = 16.sp, fontFamily = font, maxLines = 1, overflow = TextOverflow.Ellipsis)
            item.dueText?.let {
                Text(it, color = if (item.overdue) palette.warn else palette.inkSoft, fontSize = 12.sp, fontFamily = font)
            }
        }
        Text(
            "长按完成",
            color = palette.seal,
            fontSize = 13.sp,
            fontFamily = font,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .pointerInput(item.taskId) { detectTapGestures(onTap = { onTap() }, onLongPress = { onHold() }) }
                .padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}

/** Wraps a control so a tap only shows the hint and a long press does the work. */
@Composable
private fun HoldToComplete(onTap: () -> Unit, onHold: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(pass = PointerEventPass.Initial)
                down.consume()
                val held = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    waitForUpOrCancellation(pass = PointerEventPass.Initial)?.also { it.consume() }
                }
                if (held == null) {
                    onHold()
                    // Swallow the rest of this press so the child does not see a click when the finger lifts.
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                } else {
                    onTap()
                }
            }
        },
    ) { content() }
}

private fun detailLine(item: BoardItem): String =
    listOfNotNull(item.dueText, item.estimateText).joinToString(" · ").ifEmpty { "待完成" }
