package com.duban.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

private val semester = Semester(
    LocalDate.parse("2026-08-31"),
    listOf(
        Period(1, LocalTime.of(8, 0), LocalTime.of(8, 45)),
        Period(2, LocalTime.of(8, 50), LocalTime.of(9, 35)),
        Period(3, LocalTime.of(10, 5), LocalTime.of(10, 50)),
        Period(4, LocalTime.of(10, 55), LocalTime.of(11, 40)),
    ),
)

private fun course(id: Long = 1, weekday: Int = 2, from: Int = 1, to: Int = 2, weeks: Set<Int> = setOf(13)) =
    Course(id, "高数", "张三", "逸夫楼302", weekday, from, to, weeks)

class ScheduleTest {
    @Test
    fun weekSpecParses() {
        assertEquals((1..16).toSet(), WeekSpec.parse("1-16"))
        assertEquals((1..16 step 2).toSet(), WeekSpec.parse("1-16", Parity.ODD))
        assertEquals((1..16 step 2).toSet(), WeekSpec.parse("1-16单周"))
        assertEquals((2..16 step 2).toSet(), WeekSpec.parse("2-16(双)"))
        assertEquals((1..8).toSet() + (10..16), WeekSpec.parse("1-8,10-16"))
        assertEquals(setOf(3, 5, 7), WeekSpec.parse("第3,5,7周"))
        assertTrue(WeekSpec.parse("无").isEmpty())
    }

    @Test
    fun weekSpecFormats() {
        assertEquals("1-3,5,7", WeekSpec.format(setOf(1, 2, 3, 5, 7)))
        assertEquals("1-16", WeekSpec.format((1..16).toSet()))
        assertEquals("", WeekSpec.format(emptySet()))
    }

    @Test
    fun teachingWeek() {
        assertEquals(1, semester.weekOf(LocalDate.parse("2026-08-31")))
        assertEquals(13, semester.weekOf(LocalDate.parse("2026-11-23")))
        assertEquals(0, semester.weekOf(LocalDate.parse("2026-08-30")))
        assertEquals(LocalDate.parse("2026-08-31"), Semester.firstMondayFor(LocalDate.parse("2026-11-25"), 13))
    }

    @Test
    fun classesExpandToRealTimes() {
        val list = Schedule.occurrences(listOf(course()), semester, LocalDate.parse("2026-11-23"), LocalDate.parse("2026-11-29"), zone)
        assertEquals(1, list.size)
        assertEquals(at("2026-11-24T08:00"), list.single().start)
        assertEquals(at("2026-11-24T09:35"), list.single().end)
        assertTrue(Schedule.occurrences(listOf(course()), semester, LocalDate.parse("2026-11-30"), LocalDate.parse("2026-12-06"), zone).isEmpty())
    }

    @Test
    fun unknownPeriodIsSkipped() = assertTrue(
        Schedule.occurrences(listOf(course(from = 5, to = 6)), semester, LocalDate.parse("2026-11-23"), LocalDate.parse("2026-11-29"), zone).isEmpty(),
    )
}

class ScheduleBoardTest {
    private val occ = ClassOccurrence(course(), at("2026-11-24T08:00"), at("2026-11-24T09:35"))
    private val physics = Exam(5, "大学物理", at("2026-12-03T08:30"), location = "三教201")

    private fun cls(now: String) = ScheduleBoard.upcomingClass(listOf(occ), at(now), zone)
    private fun exam(e: Exam, now: String) = ScheduleBoard.nearestExam(listOf(e), at(now), zone)

    @Test
    fun upcomingAndOngoingClass() {
        assertEquals(ScheduleItem("高数 · 逸夫楼302", "08:00 开始，还有 40 分钟", false), cls("2026-11-24T07:20"))
        assertEquals(ScheduleItem("高数 · 逸夫楼302", "08:00 开始，还有 10 分钟", true), cls("2026-11-24T07:50"))
        assertEquals("上课中，09:35 下课", cls("2026-11-24T09:00")!!.detail)
        assertNull(cls("2026-11-24T06:00"))
        assertNull(cls("2026-11-24T10:00"))
    }

    @Test
    fun examCountdown() {
        assertEquals(ScheduleItem("大学物理考试", "还有 9 天", false), exam(physics, "2026-11-24T10:00"))
        assertEquals("明天 08:30 · 三教201", exam(physics, "2026-12-02T10:00")!!.detail)
        assertEquals("今天 08:30 · 三教201", exam(physics, "2026-12-03T07:00")!!.detail)
        assertNull(exam(physics, "2026-12-03T11:00"))
        assertNull(exam(physics, "2026-10-01T10:00"))
    }

    @Test
    fun dateOnlyExam() {
        val e = Exam(6, "线代", at("2026-11-25T00:00"), hasTime = false)
        assertEquals("明天", exam(e, "2026-11-24T10:00")!!.detail)
        assertEquals("今天", exam(e, "2026-11-25T15:00")!!.detail)
        assertNull(ScheduleBoard.nextReminder(emptyList(), listOf(e), at("2026-11-24T20:00"), zone))
    }

    @Test
    fun reminders() {
        val r = ScheduleBoard.nextReminder(listOf(occ), emptyList(), at("2026-11-24T07:00"), zone)!!
        assertEquals(at("2026-11-24T07:45"), r.at)
        assertEquals("15 分钟后上课：高数", r.title)

        val first = ScheduleBoard.nextReminder(emptyList(), listOf(physics), at("2026-11-24T10:00"), zone)!!
        assertEquals(at("2026-11-26T20:00"), first.at)
        assertEquals("大学物理考试还有 7 天", first.title)

        val last = ScheduleBoard.nextReminder(emptyList(), listOf(physics), at("2026-12-02T20:00"), zone)!!
        assertEquals(at("2026-12-03T07:30"), last.at)
        assertEquals("1 小时后考大学物理", last.title)
    }

    @Test
    fun snapshotNextReminderLooksAcrossMultiWeekBreak() {
        val week16Course = course(weekday = 2, from = 1, to = 2, weeks = setOf(16))
        val snapshot = ScheduleSnapshot(listOf(week16Course), emptyList(), semester)
        // 20 days before week 16 Tuesday (2026-12-15 08:00): should still find the reminder!
        val r = snapshot.nextReminder(at("2026-11-24T10:00"), zone)!!
        assertEquals(at("2026-12-15T07:45"), r.at)
        assertEquals("15 分钟后上课：高数", r.title)
    }
}

class ScheduleImportTest {
    private fun parse(s: String) = ScheduleImportParser.parse(s, zone)

    @Test
    fun parsesFullReply() {
        val d = parse(
            """{"current_week":12,"periods":[{"index":1,"start":"08:00","end":"08:45"}],
               "courses":[{"name":"高等数学","teacher":"张三","location":"逸夫楼302","weekday":1,"start_period":1,"end_period":2,"weeks":"1-8,10-16","parity":"all"}],
               "exams":[{"name":"大学物理考试","date":"2027-01-08","start":"08:30","end":"10:30","location":"三教201","seat":"15"}]}""",
        )!!
        assertEquals(12, d.currentWeek)
        assertEquals(listOf(Period(1, LocalTime.of(8, 0), LocalTime.of(8, 45))), d.periods)
        assertEquals(Course(0, "高等数学", "张三", "逸夫楼302", 1, 1, 2, (1..8).toSet() + (10..16)), d.courses.single())
        val e = d.exams.single()
        assertEquals("大学物理", e.name)
        assertEquals(at("2027-01-08T08:30"), e.start)
        assertEquals(at("2027-01-08T10:30"), e.end)
        assertEquals("15", e.seat)
    }

    @Test
    fun parityAndBadEntries() {
        val d = parse(
            """{"courses":[
                {"name":"a","weekday":3,"start_period":1,"end_period":2,"weeks":"1-16","parity":"odd"},
                {"name":"b","weekday":8,"start_period":1,"end_period":2,"weeks":"1-16"},
                {"name":"c","weekday":2,"start_period":4,"end_period":3,"weeks":"1-16"},
                {"name":"","weekday":2,"start_period":1,"end_period":2,"weeks":"1-16"},
                {"name":"d","weekday":2,"start_period":1,"end_period":2,"weeks":""}],
               "periods":[{"index":1,"start":"09:00","end":"08:00"}]}""",
        )!!
        assertEquals(listOf("a"), d.courses.map { it.name })
        assertEquals((1..16 step 2).toSet(), d.courses.single().weeks)
        assertTrue(d.periods.isEmpty())
    }

    @Test
    fun examWithoutTime() {
        val e = parse("""{"exams":[{"name":"线代","date":"2027-01-10","start":null,"end":null}]}""")!!.exams.single()
        assertEquals(false, e.hasTime)
        assertEquals(at("2027-01-10T00:00"), e.start)
        assertNull(e.end)
    }

    @Test
    fun unreadableReplies() {
        assertNull(parse("不是 json"))
        assertNull(parse("""{"foo":1}"""))
        assertTrue(parse("""{"courses":[]}""")!!.isEmpty)
    }

    @Test
    fun firstMondayFromPageWinsAndSnapsToMonday() {
        val d = ScheduleImportParser.parse("""{"current_week":13,"first_monday":"2026-09-02","courses":[]}""", zone)!!
        assertEquals(LocalDate.parse("2026-08-31"), d.firstMonday)
        assertEquals(LocalDate.parse("2026-08-31"), d.suggestedFirstMonday(LocalDate.parse("2026-12-30")))
        val onlyWeek = ScheduleImportParser.parse("""{"current_week":13,"first_monday":null,"courses":[]}""", zone)!!
        assertEquals(LocalDate.parse("2026-08-31"), onlyWeek.suggestedFirstMonday(LocalDate.parse("2026-11-25")))
    }

    @Test
    fun timetableAndExamDraftsMerge() {
        val c = Course(0, "高数", "", "", 1, 1, 2, setOf(1))
        val e = Exam(0, "大物", at("2027-01-08T08:30"))
        val p = Period(1, LocalTime.of(8, 0), LocalTime.of(8, 45))
        val merged = ImportDraft(12, listOf(p), listOf(c), emptyList()).merge(ImportDraft(null, emptyList(), listOf(c), listOf(e, e)))
        assertEquals(12, merged.currentWeek)
        assertEquals(listOf(p), merged.periods)
        assertEquals(listOf(c), merged.courses)
        assertEquals(listOf(e, e), merged.exams)
        assertEquals(listOf(e), ImportDraft(null, emptyList(), emptyList(), listOf(e)).merge(ImportDraft(null, emptyList(), emptyList(), listOf(e))).exams)
    }

    @Test
    fun promptCarriesToday() {
        val p = ScheduleImportPrompt.system(LocalDate.parse("2026-11-23"))
        assertTrue(p.contains("2026-11-23"))
        assertTrue(p.contains("json"))
    }
}
