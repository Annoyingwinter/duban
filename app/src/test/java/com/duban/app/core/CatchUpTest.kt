package com.duban.app.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatchUpTest {
    private val now = 1_800_000_000_000L

    @Test
    fun fresh_withinWindow() {
        assertTrue(CatchUp.isFresh(now, now))
        assertTrue(CatchUp.isFresh(now - CatchUp.WINDOW_MILLIS, now))
        assertTrue(CatchUp.isFresh(now + 5_000, now)) // slight clock skew still counts
    }

    @Test
    fun stale_outsideWindow() {
        assertFalse(CatchUp.isFresh(now - CatchUp.WINDOW_MILLIS - 1, now))
    }

    @Test
    fun alreadyCaptured_matchesInsideBatchTextAndTaskNote() {
        val text = "实验报告周五 18 点前提交"
        assertTrue(CatchUp.alreadyCaptured(text, listOf("张三: $text\n李四: 收到"), emptyList()))
        assertTrue(CatchUp.alreadyCaptured(text, emptyList(), listOf("来自 高数二班：\n张三: $text")))
    }

    @Test
    fun notCaptured_whenTextsAreUnrelated() {
        assertFalse(CatchUp.alreadyCaptured("周五交报告", listOf("明天开会"), listOf("来自 分享：\n买菜")))
    }

    @Test
    fun blankText_neverReRead() {
        assertTrue(CatchUp.alreadyCaptured("   ", emptyList(), emptyList()))
    }
}