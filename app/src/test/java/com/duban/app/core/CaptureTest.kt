package com.duban.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.duban.app.core.TaskSource

class CaptureTest {
    @Test
    fun prefilterKeepsActionableMessages() {
        assertTrue(Prefilter.isSuspect("实验报告周五前提交到学习通"))
        assertTrue(Prefilter.isSuspect("@所有人 明天下午两点开班会"))
        assertTrue(Prefilter.isSuspect("11月20日18:00截止报名"))
        assertTrue(Prefilter.isSuspect("ddl 今晚"))
        assertTrue(Prefilter.isSuspect("今天下午两点到体育馆参加室内测试"))
    }

    @Test
    fun prefilterDropsChatter() {
        assertFalse(Prefilter.isSuspect("哈哈哈哈"))
        assertFalse(Prefilter.isSuspect("[图片]"))
        assertFalse(Prefilter.isSuspect("好的收到"))
    }

    @Test
    fun parsesGroupAndPrivateNotifications() {
        assertEquals(Incoming("高数二班", "张三", "明天交作业"), WeChatParser.parse("高数二班", "[3条]张三: 明天交作业"))
        assertEquals(Incoming("高数二班", "A 小王", "明天交作业"), WeChatParser.parse("高数二班", "A 小王: 明天交作业"))
        assertEquals(Incoming("李四", null, "周五前把表发我"), WeChatParser.parse("李四", "[2条]周五前把表发我"))
    }

    @Test
    fun rejectsEmptyNotifications() {
        assertNull(WeChatParser.parse(null, "x"))
        assertNull(WeChatParser.parse("群", "  "))
    }

    private val qq = CaptureApps.find("com.tencent.mobileqq")!!

    @Test
    fun qqGroupWithFullWidthColon() = assertEquals(
        Incoming("QQ · 高数群", "张三", "明天交作业", TaskSource.QQ),
        NotificationParser.parse(qq, "高数群", "张三：明天交作业"),
    )

    @Test
    fun qqCountSuffixIsStripped() = assertEquals(
        Incoming("QQ · 高数群", "张三", "明天交作业", TaskSource.QQ),
        NotificationParser.parse(qq, "高数群 (3条新消息)", "张三: 明天交作业"),
    )

    @Test
    fun qqPrivateChatHasNoSender() = assertEquals(
        Incoming("QQ · 李四", null, "周五前把表发我", TaskSource.QQ),
        NotificationParser.parse(qq, "李四", "周五前把表发我"),
    )

    @Test
    fun appSummaryIsDropped() {
        assertNull(NotificationParser.parse(qq, "QQ", "有 2 个联系人给你发过来 5 条新消息"))
        assertNull(WeChatParser.parse("微信", "你收到了 3 条消息"))
    }

    @Test
    fun appsAreListedOnce() =
        assertEquals(CaptureApps.all.size, CaptureApps.all.map { it.packageName }.toSet().size)

    @Test
    fun colonInsideBodyIsNotASender() =
        assertEquals(Incoming("李四", null, "时间：周五 地点：302"), WeChatParser.parse("李四", "时间：周五 地点：302"))

    private val a = Incoming("高数二班", "张三", "明天交作业")
    private val b = Incoming("高数二班", "李四", "带学生证")
    private val c = Incoming("高数二班", "王五", "周五截止")

    @Test
    fun duplicateMessageIsIgnored() {
        val buffer = MessageBuffer(45_000, 3)
        assertTrue(buffer.add(a, 0))
        assertFalse(buffer.add(a, 1_000))
        assertEquals(1, buffer.takeDue(100_000).single().messages.size)
    }

    @Test
    fun batchIsDueAfterQuietPeriod() {
        val buffer = MessageBuffer(45_000, 3)
        buffer.add(a, 0)
        assertTrue(buffer.takeDue(44_000).isEmpty())
        assertEquals(45_000L, buffer.nextDueAt())
        assertEquals(listOf(a), buffer.takeDue(46_000).single().messages)
        assertTrue(buffer.takeDue(100_000).isEmpty())
        assertNull(buffer.nextDueAt())
    }

    @Test
    fun newMessagePushesQuietPeriodBack() {
        val buffer = MessageBuffer(45_000, 3)
        buffer.add(a, 0)
        buffer.add(b, 30_000)
        assertTrue(buffer.takeDue(50_000).isEmpty())
        assertEquals(listOf(a, b), buffer.takeDue(76_000).single().messages)
    }

    @Test
    fun maxWaitCapsQuietExtensions() {
        val buffer = MessageBuffer(quietMillis = 3_000, maxBatch = 10, maxWaitMillis = 8_000)
        buffer.add(a, 0)
        buffer.add(b, 2_500)
        buffer.add(c, 5_000)
        // Quiet deadline would be 8_000; another message at 7_000 must still flush at 8_000!
        buffer.add(Incoming("高数二班", "赵六", "7点前"), 7_000)
        assertEquals(8_000L, buffer.nextDueAt())
        assertEquals(4, buffer.takeDue(8_000).single().messages.size)
    }

    @Test
    fun fullBatchIsDueAtOnce() {
        val buffer = MessageBuffer(45_000, 3)
        buffer.add(a, 0); buffer.add(b, 10); buffer.add(c, 20)
        assertEquals(3, buffer.takeDue(20).single().messages.size)
    }

    @Test
    fun conversationsBatchSeparately() {
        val buffer = MessageBuffer(45_000, 3)
        buffer.add(a, 0)
        buffer.add(Incoming("班级群", "辅导员", "周五前交表"), 0)
        assertEquals(setOf("高数二班", "班级群"), buffer.takeDue(50_000).map { it.conversation }.toSet())
    }

    @Test
    fun batchText() {
        assertEquals("张三: 明天交作业\n李四: 带学生证", Batch("高数二班", listOf(a, b)).asText())
        assertEquals("周五前把表发我", Batch("李四", listOf(Incoming("李四", null, "周五前把表发我"))).asText())
    }
}
