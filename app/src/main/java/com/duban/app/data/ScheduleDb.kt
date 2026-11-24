package com.duban.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.duban.app.core.Course
import com.duban.app.core.Exam
import com.duban.app.core.Period
import com.duban.app.core.ScheduleSnapshot
import com.duban.app.core.Semester
import com.duban.app.core.WeekSpec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

@Entity(tableName = "courses")
data class CourseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val teacher: String,
    val location: String,
    val weekday: Int,
    val startPeriod: Int,
    val endPeriod: Int,
    /** Compact week list, as WeekSpec.format writes it. */
    val weeks: String,
)

@Entity(tableName = "exams")
data class ExamEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val startAt: Long,
    val endAt: Long?,
    val hasTime: Boolean,
    val location: String,
    val seat: String,
)

/** Adds the timetable tables without touching tasks or captured items. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `courses` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                "`teacher` TEXT NOT NULL, `location` TEXT NOT NULL, `weekday` INTEGER NOT NULL, `startPeriod` INTEGER NOT NULL, " +
                "`endPeriod` INTEGER NOT NULL, `weeks` TEXT NOT NULL)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `exams` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                "`startAt` INTEGER NOT NULL, `endAt` INTEGER, `hasTime` INTEGER NOT NULL, `location` TEXT NOT NULL, `seat` TEXT NOT NULL)",
        )
    }
}

@Dao
interface ScheduleDao {
    @Query("SELECT * FROM courses ORDER BY weekday, startPeriod")
    fun observeCourses(): Flow<List<CourseEntity>>

    @Query("SELECT * FROM exams ORDER BY startAt")
    fun observeExams(): Flow<List<ExamEntity>>

    @Query("DELETE FROM courses")
    suspend fun clearCourses()

    @Insert
    suspend fun insertCourses(rows: List<CourseEntity>)

    @Insert
    suspend fun insertCourse(row: CourseEntity): Long

    @Update
    suspend fun updateCourse(row: CourseEntity)

    @Transaction
    suspend fun replaceCourses(rows: List<CourseEntity>) {
        clearCourses()
        insertCourses(rows)
    }

    @Query("SELECT COUNT(*) FROM exams WHERE name = :name AND startAt = :startAt")
    suspend fun countExam(name: String, startAt: Long): Int

    @Insert
    suspend fun insertExam(row: ExamEntity)

    @Update
    suspend fun updateExam(row: ExamEntity)

    @Query("DELETE FROM exams WHERE id = :id")
    suspend fun deleteExam(id: Long)

    @Query("DELETE FROM courses WHERE id = :id")
    suspend fun deleteCourse(id: Long)

    @Query("DELETE FROM exams")
    suspend fun clearExams()
}

interface ScheduleStore {
    fun observeCourses(): Flow<List<Course>>
    fun observeExams(): Flow<List<Exam>>

    /** Confirming an imported timetable replaces the whole timetable. */
    suspend fun replaceCourses(courses: List<Course>)

    suspend fun addCourse(course: Course)
    suspend fun updateCourse(course: Course)

    /** Exams are added; the same exam (name and start) is not added twice. */
    suspend fun addExams(exams: List<Exam>)
    suspend fun updateExam(exam: Exam)
    suspend fun deleteCourse(id: Long)
    suspend fun deleteExam(id: Long)
    suspend fun clearCourses()
    suspend fun clearExams()
}

class RoomScheduleStore(private val dao: ScheduleDao) : ScheduleStore {
    override fun observeCourses(): Flow<List<Course>> = dao.observeCourses().map { rows ->
        rows.map { Course(it.id, it.name, it.teacher, it.location, it.weekday, it.startPeriod, it.endPeriod, WeekSpec.parse(it.weeks)) }
    }

    override fun observeExams(): Flow<List<Exam>> = dao.observeExams().map { rows ->
        rows.map {
            Exam(it.id, it.name, Instant.ofEpochMilli(it.startAt), it.endAt?.let(Instant::ofEpochMilli), it.hasTime, it.location, it.seat)
        }
    }

    override suspend fun replaceCourses(courses: List<Course>) = dao.replaceCourses(
        courses.map { it.toEntity(id = 0) },
    )

    override suspend fun addCourse(course: Course) {
        dao.insertCourse(course.toEntity(id = 0))
    }

    override suspend fun updateCourse(course: Course) {
        if (course.id > 0) dao.updateCourse(course.toEntity(id = course.id))
    }

    override suspend fun addExams(exams: List<Exam>) {
        exams.forEach {
            val start = it.start.toEpochMilli()
            if (dao.countExam(it.name, start) == 0) {
                dao.insertExam(it.toEntity(id = 0))
            }
        }
    }

    override suspend fun updateExam(exam: Exam) {
        if (exam.id > 0) dao.updateExam(exam.toEntity(id = exam.id))
    }

    override suspend fun deleteCourse(id: Long) = dao.deleteCourse(id)
    override suspend fun deleteExam(id: Long) = dao.deleteExam(id)
    override suspend fun clearCourses() = dao.clearCourses()
    override suspend fun clearExams() = dao.clearExams()

    private fun Course.toEntity(id: Long) =
        CourseEntity(id, name, teacher, location, weekday, startPeriod, endPeriod, WeekSpec.format(weeks))

    private fun Exam.toEntity(id: Long) =
        ExamEntity(id, name, start.toEpochMilli(), end?.toEpochMilli(), hasTime, location, seat)
}

/** First Monday and period times, kept in preferences and observable so the board updates when they change. */
class SemesterStore(context: Context) {
    private val sp = context.getSharedPreferences("duban_semester", Context.MODE_PRIVATE)

    private val _firstMonday = MutableStateFlow(sp.getString("first_monday", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() })
    val firstMonday: StateFlow<LocalDate?> = _firstMonday

    private val _periods = MutableStateFlow(decode(sp.getString("periods", null)))
    val periods: StateFlow<List<Period>> = _periods

    val semester: Flow<Semester?> = combine(firstMonday, periods) { monday, list ->
        if (monday != null && list.isNotEmpty()) Semester(monday, list) else null
    }

    fun setFirstMonday(date: LocalDate?) {
        sp.edit().putString("first_monday", date?.toString()).apply()
        _firstMonday.value = date
    }

    fun setPeriods(list: List<Period>) {
        val clean = list.distinctBy { it.index }.sortedBy { it.index }
        sp.edit().putString("periods", encode(clean)).apply()
        _periods.value = clean
    }

    private fun encode(list: List<Period>) = list.joinToString(";") { "${it.index}=${it.start}-${it.end}" }

    private fun decode(raw: String?): List<Period> = raw.orEmpty().split(';').mapNotNull { part ->
        val (index, range) = part.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
        val (s, e) = range.split('-').takeIf { it.size == 2 } ?: return@mapNotNull null
        runCatching { Period(index.toInt(), LocalTime.parse(s), LocalTime.parse(e)) }.getOrNull()
    }
}

fun scheduleSnapshots(store: ScheduleStore, semester: SemesterStore): Flow<ScheduleSnapshot> =
    combine(store.observeCourses(), store.observeExams(), semester.semester) { courses, exams, sem ->
        ScheduleSnapshot(courses, exams, sem)
    }
