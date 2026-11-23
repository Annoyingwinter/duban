package com.duban.app.core

import java.time.Instant
import java.time.ZoneId

data class BoardItem(
    val taskId: Long,
    val title: String,
    val dueText: String?,
    val estimateText: String?,
    val status: TaskStatus,
    val overdue: Boolean,
)

data class BoardState(
    val next: BoardItem?,
    val today: List<BoardItem>,
    val moreTodayCount: Int,
    val laterCount: Int,
    /** The class going on now or starting soon. */
    val classItem: ScheduleItem? = null,
    /** The nearest exam within the next month. */
    val examItem: ScheduleItem? = null,
)

/** Turns the open tasks into what the lock screen shows: one next thing first, then today. */
object BoardComposer {
    const val MAX_TODAY = 4

    fun compose(tasks: List<Task>, now: Instant, zone: ZoneId): BoardState {
        val open = tasks.filter { it.completedAt == null }
        if (open.isEmpty()) return BoardState(null, emptyList(), 0, 0)

        val next = open.filter { it.startedAt != null }.maxByOrNull { it.startedAt!! }
            ?: open.filter { it.dueAt != null }.minByOrNull { it.dueAt!! }
            ?: open.minBy { it.createdAt }
        val rest = open.filter { it !== next }

        val startOfTomorrow = now.atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant()
        val dueByToday = rest.filter { it.dueAt != null && it.dueAt < startOfTomorrow }.sortedBy { it.dueAt }
        val undated = rest.filter { it.dueAt == null }.sortedBy { it.createdAt }
        val today = dueByToday + undated

        return BoardState(
            next = next.toItem(now, zone),
            today = today.take(MAX_TODAY).map { it.toItem(now, zone) },
            moreTodayCount = (today.size - MAX_TODAY).coerceAtLeast(0),
            laterCount = rest.size - today.size,
        )
    }

    private fun Task.toItem(now: Instant, zone: ZoneId) = BoardItem(
        taskId = id,
        title = title,
        dueText = dueAt?.let { DueText.format(it, now, zone) },
        estimateText = estimateMinutes?.let(DueText::estimate),
        status = status,
        overdue = dueAt != null && !dueAt.isAfter(now),
    )
}

data class StatusText(val title: String, val text: String, val lines: List<String>)

/** Text for the always-on notification, derived from the same board state. */
object StatusTextBuilder {
    fun from(board: BoardState): StatusText {
        val classLine = board.classItem?.let { "· 课：${it.title} · ${it.detail}" }
        val examLine = board.examItem?.let { "· ${it.title} · ${it.detail}" }
        val next = board.next ?: return StatusText("现在没有待办", "想到什么就记一句", listOfNotNull(classLine, examLine))
        val label = if (next.status == TaskStatus.DOING) "进行中" else "未开始"
        val head = listOfNotNull(next.dueText, next.estimateText, label).joinToString(" · ")
        val remaining = board.today.size + board.moreTodayCount
        return StatusText(
            title = "下一件：${next.title}",
            text = if (remaining > 0) "$head｜今天还有 $remaining 件" else head,
            lines = listOfNotNull(classLine) +
                board.today.map { item -> "· ${item.title}" + (item.dueText?.let { " · $it" } ?: "") } +
                listOfNotNull(examLine),
        )
    }
}
