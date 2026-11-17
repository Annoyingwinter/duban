package com.duban.app.diag

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant
import java.time.ZoneId

class DiagLogTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun newLog(max: Int = 500) = DiagLog(
        tmp.newFile(),
        maxLines = max,
        clock = { Instant.parse("2026-11-17T05:20:00Z") },
        zone = ZoneId.of("Asia/Shanghai"),
    )

    @Test
    fun keepsOnlyLastMaxLines() {
        val log = newLog()
        repeat(505) { log.log("t", "m$it") }
        val lines = log.readAll()
        assertEquals(500, lines.size)
        assertEquals("11-17 13:20:00 [t] m5", lines.first())
        assertEquals("11-17 13:20:00 [t] m504", lines.last())
    }

    @Test
    fun clearEmpties() {
        val log = newLog()
        log.log("t", "x")
        log.clear()
        assertTrue(log.readAll().isEmpty())
    }

    @Test
    fun newlinesInMessageAreFlattened() {
        val log = newLog()
        log.log("t", "a\nb")
        assertEquals(listOf("11-17 13:20:00 [t] a b"), log.readAll())
    }
}
