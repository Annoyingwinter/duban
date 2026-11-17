package com.duban.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtractionTest {
    private fun parse(content: String) = ExtractionParser.parse(content, zone)

    @Test
    fun promptCarriesNowAndJsonShape() {
        val system = ExtractionPrompt.system(at("2026-11-17T13:20"), zone)
        listOf("2026-11-17", "周二", "13:20", "json", "items").forEach { assertTrue(it, system.contains(it)) }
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
    fun dueWithSecondsOrSpaceIsAccepted() {
        assertEquals(at("2026-11-20T18:00"), parse("""{"items":[{"title":"a","due":"2026-11-20T18:00:00"}]}""")!!.single().dueAt)
        assertEquals(at("2026-11-20T18:00"), parse("""{"items":[{"title":"a","due":"2026-11-20 18:00"}]}""")!!.single().dueAt)
    }
}
