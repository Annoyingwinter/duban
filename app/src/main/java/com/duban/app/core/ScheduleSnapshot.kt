package com.duban.app.core

import java.time.Instant
import java.time.ZoneId

/** Everything known about the timetable at one moment; null [semester] means classes cannot be placed in time yet. */
data class ScheduleSnapshot(val courses: List<Course>, val exams: List<Exam>, val semester: Semester?) {

    /** Classes from yesterday to [days] days ahead; empty until the semester settings are complete. */
    fun occurrences(now: Instant, zone: ZoneId, days: Long = 8): List<ClassOccurrence> {
        val sem = semester ?: return emptyList()
        val today = now.atZone(zone).toLocalDate()
        return Schedule.occurrences(courses, sem, today.minusDays(1), today.plusDays(days), zone)
    }

    fun decorate(board: BoardState, now: Instant, zone: ZoneId): BoardState = board.copy(
        classItem = ScheduleBoard.upcomingClass(occurrences(now, zone, days = 1), now, zone),
        examItem = ScheduleBoard.nearestExam(exams, now, zone),
    )

    /** Looks 45 days ahead so bi-weekly courses, holiday breaks, and pre-semester setup still arm reminders. */
    fun nextReminder(after: Instant, zone: ZoneId): Reminder? =
        ScheduleBoard.nextReminder(occurrences(after, zone, days = 45), exams, after, zone)

    companion object {
        val EMPTY = ScheduleSnapshot(emptyList(), emptyList(), null)
    }
}
