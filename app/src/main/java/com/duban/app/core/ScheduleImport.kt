package com.duban.app.core

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.time.LocalTime
import java.time.ZoneId

/** What the model read from a timetable or exam page, before the user confirms it. */
data class ImportDraft(
    val currentWeek: Int?,
    val periods: List<Period>,
    val courses: List<Course>,
    val exams: List<Exam>,
    /** The Monday of week 1 when the page shows it outright (a semester start date, or dates next to week numbers). */
    val firstMonday: LocalDate? = null,
) {
    val isEmpty: Boolean
        get() = currentWeek == null && firstMonday == null && periods.isEmpty() && courses.isEmpty() && exams.isEmpty()

    /** Week 1's Monday: read from the page if it says so, else worked out from "this is week N" and [today]. */
    fun suggestedFirstMonday(today: LocalDate): LocalDate? =
        firstMonday ?: currentWeek?.let { Semester.firstMondayFor(today, it) }
}

/** Combines the timetable page's draft with the exam page's; the first one wins where both have a value. */
fun ImportDraft.merge(other: ImportDraft): ImportDraft = ImportDraft(
    currentWeek = currentWeek ?: other.currentWeek,
    periods = periods.ifEmpty { other.periods },
    courses = courses + other.courses.filter { it !in courses },
    exams = exams + other.exams.filter { e -> exams.none { it.name == e.name && it.start == e.start } },
    firstMonday = firstMonday ?: other.firstMonday,
)

object ScheduleImportPrompt {
    fun system(today: LocalDate): String = """
        你是课表和考试安排的整理助手。今天是 $today。
        用户会给你教务系统页面的内容（表格用简化的 HTML 保留了行列和 rowspan/colspan），或者课表、考试安排的截图、文字。
        只输出 json，格式如下：
        {"current_week":12,"first_monday":"2026-08-31",
         "periods":[{"index":1,"start":"08:00","end":"08:45"}],
         "courses":[{"name":"高等数学","teacher":"张三","location":"逸夫楼302","weekday":1,"start_period":1,"end_period":2,"weeks":"1-8,10-16","parity":"all"}],
         "exams":[{"name":"大学物理","date":"2027-01-08","start":"08:30","end":"10:30","location":"三教201","seat":"15"}]}
        规则：
        - current_week：页面上写明的“当前第几周”，没有就用 null。页面按日期显示一周课表、同时标了第几周时，也据此填写。
        - first_monday：页面上能直接看出第 1 周周一的日期时填写（例如写了学期开始日期，或某个周次旁边标了具体日期，可据此倒推），格式 yyyy-MM-dd；看不出来用 null，不要猜。
        - periods：页面上写明的每节课起止时间，没有就输出空数组，不要猜。
        - courses：每门课的每个上课时段单独一条。weekday 为 1-7（周一为 1）。start_period、end_period 是节次。
          weeks 写周次范围，如 "1-16"、"1-8,10-16"、"3,5,7"；parity 为 all、odd（单周）或 even（双周）。
          课表网格里，列通常是星期，行是节次，注意 rowspan 表示连续几节。
        - exams：date 为 yyyy-MM-dd；没有具体时间时 start、end 用 null。
        - 看不出来的字段用空字符串或 null，不要编造。没有课程或考试就输出空数组。
    """.trimIndent()

    fun user(origin: String, text: String): String = "来源：$origin\n内容：\n$text"
}

object ScheduleImportParser {
    /** Null when the reply cannot be read at all. Individual bad entries are dropped, not the batch. */
    fun parse(content: String, zone: ZoneId): ImportDraft? {
        val start = content.indexOf('{')
        val end = content.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val root = try {
            JSONObject(content.substring(start, end + 1))
        } catch (e: JSONException) {
            return null
        }
        if (!root.has("courses") && !root.has("exams") && !root.has("periods")) return null

        val currentWeek = root.optInt("current_week", 0).takeIf { it in 1..30 }
        val firstMonday = if (root.isNull("first_monday")) null else runCatching {
            LocalDate.parse(root.optString("first_monday").trim()).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        }.getOrNull()
        val periods = root.optJSONArray("periods").objects().mapNotNull { p ->
            val index = p.optInt("index", 0)
            val s = time(p.optString("start"))
            val e = time(p.optString("end"))
            if (index in 1..20 && s != null && e != null && e.isAfter(s)) Period(index, s, e) else null
        }.distinctBy { it.index }.sortedBy { it.index }

        val courses = root.optJSONArray("courses").objects().mapNotNull { c ->
            val name = c.optString("name").trim()
            val weekday = c.optInt("weekday", 0)
            val from = c.optInt("start_period", 0)
            val to = c.optInt("end_period", from)
            val parity = when (c.optString("parity").lowercase()) {
                "odd" -> Parity.ODD
                "even" -> Parity.EVEN
                else -> Parity.ALL
            }
            val weeks = WeekSpec.parse(c.optString("weeks"), parity)
            if (name.isEmpty() || weekday !in 1..7 || from !in 1..20 || to !in from..20 || weeks.isEmpty()) return@mapNotNull null
            Course(
                name = name.take(60),
                teacher = c.text("teacher"),
                location = c.text("location"),
                weekday = weekday,
                startPeriod = from,
                endPeriod = to,
                weeks = weeks,
            )
        }

        val exams = root.optJSONArray("exams").objects().mapNotNull { x ->
            val name = x.optString("name").trim()
            val date = runCatching { LocalDate.parse(x.optString("date").trim()) }.getOrNull()
            if (name.isEmpty() || date == null) return@mapNotNull null
            val s = time(x.text("start"))
            val e = time(x.text("end"))
            Exam(
                name = name.removeSuffix("考试").take(60),
                start = date.atTime(s ?: LocalTime.MIDNIGHT).atZone(zone).toInstant(),
                end = if (s != null && e != null && e.isAfter(s)) date.atTime(e).atZone(zone).toInstant() else null,
                hasTime = s != null,
                location = x.text("location"),
                seat = x.text("seat"),
            )
        }
        return ImportDraft(currentWeek, periods, courses, exams, firstMonday)
    }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key).trim()

    private fun time(raw: String): LocalTime? {
        val t = raw.trim().replace('：', ':')
        if (t.isEmpty()) return null
        val parts = t.split(':')
        val h = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return if (h in 0..23 && m in 0..59) LocalTime.of(h, m) else null
    }
}
