package com.duban.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusTextBuilderTest {
    private fun item(id: Long, title: String, due: String? = null, est: String? = null, status: TaskStatus = TaskStatus.TODO) =
        BoardItem(id, title, due, est, status, overdue = false)

    @Test
    fun emptyState() = assertEquals(
        StatusText("现在没有待办", "想到什么就记一句", emptyList()),
        StatusTextBuilder.from(BoardState(null, emptyList(), 0, 0)),
    )

    @Test
    fun nextWithDetails() {
        val board = BoardState(
            next = item(1, "交实验报告", "今天 16:00 截止", "约2h"),
            today = listOf(item(2, "填问卷", "今天 18:00 截止"), item(3, "交班费")),
            moreTodayCount = 0,
            laterCount = 0,
        )
        assertEquals(
            StatusText(
                "下一件：交实验报告",
                "今天 16:00 截止 · 约2h · 未开始｜今天还有 2 件",
                listOf("· 填问卷 · 今天 18:00 截止", "· 交班费"),
            ),
            StatusTextBuilder.from(board),
        )
    }

    @Test
    fun doingLabelAndNoRemainder() {
        val board = BoardState(item(1, "写代码", status = TaskStatus.DOING), emptyList(), 0, 0)
        assertEquals("进行中", StatusTextBuilder.from(board).text)
    }

    @Test
    fun remainderCountsOverflow() {
        val today = (2L..5L).map { item(it, "t$it") }
        val board = BoardState(item(1, "a"), today, moreTodayCount = 2, laterCount = 0)
        assertTrue(StatusTextBuilder.from(board).text.endsWith("｜今天还有 6 件"))
    }
}
