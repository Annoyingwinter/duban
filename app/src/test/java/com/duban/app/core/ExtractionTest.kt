package com.duban.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ExtractionTest {
    private val now = at("2026-11-28T14:05")
    private fun parse(content: String) = ExtractionParser.parse(content, zone, now)

    @Test
    fun promptCarriesNowAndExactTimeRules() {
        val system = ExtractionPrompt.system(at("2026-11-17T13:20"), zone)
        listOf("2026-11-17", "周二", "13:20", "json", "items", "14:08", "24 小时制").forEach {
            assertTrue(it, system.contains(it))
        }
        assertTrue(ExtractionPrompt.user("高数二班", "张三: 明天交作业").contains("高数二班"))
    }

    @Test
    fun parsesItems() = assertEquals(
        listOf(Extracted("交实验报告", at("2026-11-20T18:00"), 120)),
        parse("""{"items":[{"title":"交实验报告","due":"2026-11-20T18:00","estimate_minutes":120}]}"""),
    )

    @Test
    fun emptyItemsMeansNothingToDo() = assertEquals(emptyList<Extracted>(), parse("""{"items":[]}"""))

    @Test
    fun nullAndMissingFieldsAreEmpty() =
        assertEquals(listOf(Extracted("交班费", null, null)), parse("""{"items":[{"title":"交班费","due":null}]}"""))

    @Test
    fun badFieldsAreDroppedNotFatal() = assertEquals(
        listOf(Extracted("a", null, null)),
        parse("""{"items":[{"title":"  ","due":null},{"title":"a","due":"下周五","estimate_minutes":-5}]}"""),
    )

    @Test
    fun unparseableContentIsNull() {
        assertNull(parse("   "))
        assertNull(parse("不是 json"))
        assertNull(parse("""{"foo":1}"""))
    }

    @Test
    fun codeFenceIsTolerated() = assertEquals(
        listOf(Extracted("交班费", null, null)),
        parse("```json\n{\"items\":[{\"title\":\"交班费\"}]}\n```"),
    )

    @Test
    fun flexibleDueFormatsAreAccepted() {
        assertEquals(at("2026-11-20T18:00"), parse("""{"items":[{"title":"a","due":"2026-11-20T18:00:00"}]}""")!!.single().dueAt)
        assertEquals(at("2026-11-20T18:00"), parse("""{"items":[{"title":"a","due":"2026-11-20 18:00"}]}""")!!.single().dueAt)
        assertEquals(at("2026-11-08T09:05"), parse("""{"items":[{"title":"a","due":"2026-11-8 9:05"}]}""")!!.single().dueAt)
        assertEquals(at("2026-11-28T14:08"), parse("""{"items":[{"title":"a","due":"2026/11/28 14：08"}]}""")!!.single().dueAt)
        assertEquals(at("2026-11-28T14:08"), parse("""{"items":[{"title":"a","due":"2026-11-28 14:08-15:30"}]}""")!!.single().dueAt)
        assertEquals(at("2026-11-28T14:08"), parse("""{"items":[{"title":"a","due":"2026-11-28T14:08:00+08:00"}]}""")!!.single().dueAt)
        assertEquals(at("2026-11-28T14:08"), parse("""{"items":[{"title":"a","due":"14:08"}]}""")!!.single().dueAt)
    }

    @Test
    fun fallbackRecoversDroppedExactClockTime() {
        val dropped = listOf(Extracted("到体育馆七号门1314房间参加室内测试", null, null))
        val repaired = ExactTimeFallback.repair(
            dropped,
            "各位同学，请于2点08分到体育馆七号门1314房间参加室内测试",
            now,
            zone,
        )
        assertEquals(at("2026-11-28T14:08"), repaired.single().dueAt)
    }

    @Test
    fun fallbackUpgradesDateOnly2359ToExactClock() {
        val dateOnly = listOf(Extracted("参加体检", at("2026-12-01T23:59"), null))
        val repaired = ExactTimeFallback.repair(
            dateOnly,
            "12月1日上午9点15分去校医院参加体检",
            now,
            zone,
        )
        assertEquals(at("2026-12-01T09:15"), repaired.single().dueAt)
    }

    @Test
    fun fallbackHandlesChineseNumeralsAndPreferredDate() {
        val dropped = listOf(Extracted("开班会", null, null))
        val repaired = ExactTimeFallback.repair(
            dropped,
            "明天下午两点半开班会",
            now,
            zone,
        )
        assertEquals(at("2026-11-29T14:30"), repaired.single().dueAt)

        val withPref = ExactTimeFallback.repair(
            dropped,
            "晚上8点开会",
            now,
            zone,
            preferredDate = LocalDate.of(2026, 11, 30),
        )
        assertEquals(at("2026-11-30T20:00"), withPref.single().dueAt)
    }

    @Test
    fun fallbackResolvesWeekdayHints() {
        val dropped = listOf(Extracted("交实验报告", null, null))
        // now is Saturday 2026-11-28: bare 周五 means the next Friday, 12-04.
        assertEquals(
            at("2026-12-04T18:00"),
            ExactTimeFallback.repair(dropped, "实验报告周五 18 点前提交", now, zone).single().dueAt,
        )
        // 下周三: next week's Wednesday, 12-02.
        assertEquals(
            at("2026-12-02T09:00"),
            ExactTimeFallback.repair(dropped, "下周三上午9点交材料", now, zone).single().dueAt,
        )
        // 本周日: this week's Sunday, 11-29.
        assertEquals(
            at("2026-11-29T20:00"),
            ExactTimeFallback.repair(dropped, "本周日晚上8点开会", now, zone).single().dueAt,
        )
        // Same weekday as today still means today.
        assertEquals(
            at("2026-11-28T15:00"),
            ExactTimeFallback.repair(dropped, "周六下午3点集合", now, zone).single().dueAt,
        )
        // 星期 and 礼拜 spellings work too.
        assertEquals(
            at("2026-12-04T18:00"),
            ExactTimeFallback.repair(dropped, "星期五18点前交报告", now, zone).single().dueAt,
        )
    }
}
