package com.duban.app.ui

import android.annotation.SuppressLint
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipboardManager
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.duban.app.core.Course
import com.duban.app.core.Exam
import com.duban.app.core.ImportDraft
import com.duban.app.core.Period
import com.duban.app.core.Semester
import com.duban.app.core.WeekSpec
import com.duban.app.graph
import com.duban.app.schedule.ImportOutcome
import com.duban.app.schedule.PAGE_DIGEST_JS
import com.duban.app.schedule.readJpeg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONTokener
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

private const val JWGL_URL = "https://jwgl.ustb.edu.cn"
private val weekdayNames = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
private val examFormat = DateTimeFormatter.ofPattern("M月d日 HH:mm")
private val examDateFormat = DateTimeFormatter.ofPattern("M月d日")

private fun courseLine(c: Course) = buildString {
    append("${weekdayNames.getOrElse(c.weekday - 1) { "?" }} 第${c.startPeriod}-${c.endPeriod}节 · 第${WeekSpec.format(c.weeks)}周")
    if (c.location.isNotBlank()) append(" · ${c.location}")
}

private fun examLine(e: Exam, zone: ZoneId) = buildString {
    append((if (e.hasTime) examFormat else examDateFormat).format(e.start.atZone(zone)))
    if (e.location.isNotBlank()) append(" · ${e.location}")
    if (e.seat.isNotBlank()) append(" · 座位 ${e.seat}")
}

/** Semester settings, import entrances, and what is stored. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(onBack: () -> Unit, onOpenJwgl: () -> Unit, onDraft: (ImportDraft) -> Unit) {
    val context = LocalContext.current
    val graph = context.graph
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val zone = ZoneId.systemDefault()
    BackHandler(onBack = onBack)

    val firstMonday by graph.semester.firstMonday.collectAsStateWithLifecycle()
    val periods by graph.semester.periods.collectAsStateWithLifecycle()
    val courses by graph.schedule.observeCourses().collectAsStateWithLifecycle(initialValue = emptyList())
    val exams by graph.schedule.observeExams().collectAsStateWithLifecycle(initialValue = emptyList())
    var busy by remember { mutableStateOf<String?>(null) }
    var pasteOpen by remember { mutableStateOf(false) }

    fun runImport(origin: String, text: String, images: List<ByteArray>) {
        busy = "正在识别，可能要半分钟…"
        scope.launch {
            when (val outcome = graph.scheduleImporter.import(origin, text, images)) {
                is ImportOutcome.Ready -> { busy = null; onDraft(outcome.draft) }
                is ImportOutcome.Failed -> busy = "识别失败：${outcome.reason}"
            }
        }
    }

    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        busy = "正在读取图片…"
        scope.launch {
            val images = withContext(Dispatchers.IO) { uris.take(4).mapNotNull { context.readJpeg(it) } }
            runImport("截图", "", images)
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("课表与考试") }, navigationIcon = { TextButton(onClick = onBack) { Text("返回") } }) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { SectionLabel("导入") }
            item {
                Column(Modifier.fillMaxWidth().paperCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    StampButton("登录北科教务导入", onOpenJwgl)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StampButton("从截图导入", { pickImages.launch("image/*") }, strong = false)
                        StampButton("粘贴文字导入", { pasteOpen = true }, strong = false)
                    }
                    busy?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = palette.inkSoft) }
                    Text(
                        "识别结果会先给你核对，确认后才保存。",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.inkSoft,
                    )
                }
            }

            item { SectionLabel("学期") }
            item {
                Column(Modifier.fillMaxWidth().paperCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("第一周的周一", style = MaterialTheme.typography.titleMedium)
                            val monday = firstMonday
                            Text(
                                if (monday == null) "还没设置" else {
                                    val week = Semester(monday, emptyList()).weekOf(LocalDate.now(zone))
                                    "${monday.monthValue}月${monday.dayOfMonth}日 · 今天是第 $week 周"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.inkSoft,
                            )
                        }
                        StampButton("选日期", {
                            val start = firstMonday ?: LocalDate.now(zone)
                            DatePickerDialog(context, { _, y, m, d ->
                                val picked = LocalDate.of(y, m + 1, d).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                                graph.semester.setFirstMonday(picked)
                            }, start.year, start.monthValue - 1, start.dayOfMonth).show()
                        }, strong = false)
                    }
                    if (firstMonday == null || periods.isEmpty()) {
                        val missing = listOfNotNull(
                            "第一周的周一".takeIf { firstMonday == null },
                            "每节课的时间".takeIf { periods.isEmpty() },
                        ).joinToString("和")
                        Text("还差$missing。补上之前，课不会出现在看板上，也不会提醒。", style = MaterialTheme.typography.bodySmall, color = palette.warn)
                    }
                }
            }

            item { SectionLabel("每节课的时间") }
            if (periods.isEmpty()) {
                item {
                    Text(
                        "导入的页面上有作息时间的话会自动填上；没有就点下面一节节加。",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.inkSoft,
                    )
                }
            }
            items(periods, key = { "period:${it.index}" }) { p ->
                Row(Modifier.fillMaxWidth().paperCard().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("第${p.index}节  ${p.start} - ${p.end}", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        pickPeriod(context, p.start, p.end) { s, e -> graph.semester.setPeriods(periods.map { if (it.index == p.index) Period(p.index, s, e) else it }) }
                    }) { Text("改") }
                    TextButton(onClick = { graph.semester.setPeriods(periods.filter { it.index != p.index }) }) { Text("删") }
                }
            }
            item {
                StampButton("加一节", {
                    val last = periods.lastOrNull()
                    val start = last?.end?.plusMinutes(10) ?: LocalTime.of(8, 0)
                    pickPeriod(context, start, start.plusMinutes(45)) { s, e ->
                        graph.semester.setPeriods(periods + Period((last?.index ?: 0) + 1, s, e))
                    }
                }, strong = false)
            }

            item { SectionLabel("课程 ${courses.size} 门") }
            items(courses, key = { "course:${it.id}" }) { c ->
                Row(Modifier.fillMaxWidth().paperCard().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.name, style = MaterialTheme.typography.bodyLarge)
                        Text(courseLine(c), style = MaterialTheme.typography.bodySmall, color = palette.inkSoft)
                    }
                    TextButton(onClick = { scope.launch { graph.schedule.deleteCourse(c.id) } }) { Text("删") }
                }
            }
            if (courses.isNotEmpty()) item { StampButton("清空课表", { scope.launch { graph.schedule.clearCourses() } }, strong = false) }

            item { SectionLabel("考试 ${exams.size} 场") }
            items(exams, key = { "exam:${it.id}" }) { e ->
                Row(Modifier.fillMaxWidth().paperCard().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.name, style = MaterialTheme.typography.bodyLarge)
                        Text(examLine(e, zone), style = MaterialTheme.typography.bodySmall, color = palette.inkSoft)
                    }
                    TextButton(onClick = { scope.launch { graph.schedule.deleteExam(e.id) } }) { Text("删") }
                }
            }
            if (exams.isNotEmpty()) item { StampButton("清空考试", { scope.launch { graph.schedule.clearExams() } }, strong = false) }
        }
    }

    if (pasteOpen) {
        var text by remember {
            mutableStateOf(
                context.getSystemService(ClipboardManager::class.java).primaryClip
                    ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty(),
            )
        }
        AlertDialog(
            onDismissRequest = { pasteOpen = false },
            title = { Text("粘贴课表或考试安排") },
            text = {
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 160.dp), placeholder = { Text("已自动填入剪贴板里的内容") })
            },
            confirmButton = {
                TextButton(onClick = {
                    pasteOpen = false
                    runImport("粘贴的文字", text, emptyList())
                }) { Text("识别") }
            },
            dismissButton = { TextButton(onClick = { pasteOpen = false }) { Text("取消") } },
        )
    }
}

private fun pickPeriod(context: android.content.Context, start: LocalTime, end: LocalTime, onPicked: (LocalTime, LocalTime) -> Unit) {
    TimePickerDialog(context, { _, h1, m1 ->
        val s = LocalTime.of(h1, m1)
        TimePickerDialog(context, { _, h2, m2 ->
            val e = LocalTime.of(h2, m2)
            if (e.isAfter(s)) onPicked(s, e)
        }, end.hour, end.minute, true).apply { setTitle("下课时间") }.show()
    }, start.hour, start.minute, true).apply { setTitle("上课时间") }.show()
}

/** The school's own login page, inside the app. The app never sees the password; it reads the page only on request. */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JwglScreen(onBack: () -> Unit, onDraft: (ImportDraft) -> Unit) {
    val context = LocalContext.current
    val graph = context.graph
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }

    val webView = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = WebViewClient()
            loadUrl(JWGL_URL)
        }
    }
    DisposableEffect(Unit) { onDispose { webView.destroy() } }
    BackHandler { if (webView.canGoBack()) webView.goBack() else onBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("北科教务") },
                navigationIcon = { TextButton(onClick = onBack) { Text("关闭") } },
                actions = { TextButton(onClick = { webView.reload() }) { Text("刷新") } },
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.navigationBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        busy ?: "登录后进到课表页或考试安排页，再点导入。登录信息只在这个页面里，督办看不到。",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.inkSoft,
                    )
                    StampButton("导入此页", {
                        if (busy != null && busy!!.startsWith("正在")) return@StampButton
                        busy = "正在读取页面…"
                        webView.evaluateJavascript(PAGE_DIGEST_JS) { raw ->
                            val text = runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull().orEmpty()
                            if (text.isBlank()) {
                                busy = "这一页没读到内容，等页面加载完再试"
                                return@evaluateJavascript
                            }
                            busy = "正在识别，可能要半分钟…"
                            scope.launch {
                                when (val outcome = graph.scheduleImporter.import("北科教务页面", text)) {
                                    is ImportOutcome.Ready -> {
                                        busy = null
                                        onDraft(outcome.draft)
                                    }
                                    is ImportOutcome.Failed -> busy = "识别失败：${outcome.reason}"
                                }
                            }
                        }
                    })
                }
            }
        },
    ) { padding ->
        AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize().padding(padding))
    }
}

/** Shows what was read; nothing is stored until the user confirms. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportReviewScreen(draft: ImportDraft, onDone: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val graph = context.graph
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val zone = ZoneId.systemDefault()
    BackHandler(onBack = onCancel)

    val existingCourses by graph.schedule.observeCourses().collectAsStateWithLifecycle(initialValue = emptyList())
    var courses by remember { mutableStateOf(draft.courses) }
    var exams by remember { mutableStateOf(draft.exams) }
    val suggestedMonday = draft.currentWeek?.let { Semester.firstMondayFor(LocalDate.now(zone), it) }
    var applyMonday by remember { mutableStateOf(suggestedMonday != null) }
    var applyPeriods by remember { mutableStateOf(draft.periods.isNotEmpty()) }
    var replaceCourses by remember { mutableStateOf(draft.courses.isNotEmpty()) }
    var editing by remember { mutableStateOf<Int?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("核对识别结果") },
                navigationIcon = { TextButton(onClick = onCancel) { Text("放弃") } },
                actions = {
                    TextButton(onClick = {
                        scope.launch {
                            if (applyMonday && suggestedMonday != null) graph.semester.setFirstMonday(suggestedMonday)
                            if (applyPeriods) graph.semester.setPeriods(draft.periods)
                            if (replaceCourses && courses.isNotEmpty()) graph.schedule.replaceCourses(courses)
                            if (exams.isNotEmpty()) graph.schedule.addExams(exams)
                            onDone()
                        }
                    }) { Text("确认保存") }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (draft.isEmpty || (courses.isEmpty() && exams.isEmpty() && draft.periods.isEmpty() && suggestedMonday == null)) {
                item { Text("没有识别出课程或考试。换一页再试，或者换张更清楚的截图。", color = palette.warn) }
            }
            if (suggestedMonday != null) {
                item {
                    CheckRow(applyMonday, { applyMonday = it }, "页面显示当前是第 ${draft.currentWeek} 周，第一周周一推算为 ${suggestedMonday.monthValue}月${suggestedMonday.dayOfMonth}日，用这个日期")
                }
            }
            if (draft.periods.isNotEmpty()) {
                item {
                    CheckRow(applyPeriods, { applyPeriods = it }, "用页面上的作息时间（共 ${draft.periods.size} 节）：" +
                        draft.periods.joinToString("，") { "第${it.index}节 ${it.start}-${it.end}" })
                }
            }
            if (courses.isNotEmpty()) {
                item { SectionLabel("课程 ${courses.size} 门") }
                item {
                    CheckRow(replaceCourses, { replaceCourses = it },
                        if (existingCourses.isEmpty()) "保存这些课程" else "用这些课程替换现有的 ${existingCourses.size} 门")
                }
                items(courses.size) { i ->
                    val c = courses[i]
                    Row(Modifier.fillMaxWidth().paperCard().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.name, style = MaterialTheme.typography.bodyLarge)
                            Text(courseLine(c), style = MaterialTheme.typography.bodySmall, color = palette.inkSoft)
                        }
                        TextButton(onClick = { editing = i }) { Text("改") }
                        TextButton(onClick = { courses = courses.filterIndexed { j, _ -> j != i } }) { Text("删") }
                    }
                }
            }
            if (exams.isNotEmpty()) {
                item { SectionLabel("考试 ${exams.size} 场") }
                items(exams.size) { i ->
                    val e = exams[i]
                    Row(Modifier.fillMaxWidth().paperCard().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(e.name, style = MaterialTheme.typography.bodyLarge)
                            Text(examLine(e, zone), style = MaterialTheme.typography.bodySmall, color = palette.inkSoft)
                        }
                        TextButton(onClick = {
                            pickDateTime(context, e.start, zone) { picked ->
                                exams = exams.mapIndexed { j, x -> if (j == i) x.copy(start = picked, end = null, hasTime = true) else x }
                            }
                        }) { Text("改时间") }
                        TextButton(onClick = { exams = exams.filterIndexed { j, _ -> j != i } }) { Text("删") }
                    }
                }
            }
        }
    }

    editing?.let { index ->
        CourseEditDialog(courses[index], onSave = { updated ->
            courses = courses.mapIndexed { j, c -> if (j == index) updated else c }
            editing = null
        }, onCancel = { editing = null })
    }
}

@Composable
private fun CheckRow(checked: Boolean, onChange: (Boolean) -> Unit, text: String) {
    Row(Modifier.fillMaxWidth().paperCard().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun CourseEditDialog(course: Course, onSave: (Course) -> Unit, onCancel: () -> Unit) {
    var name by remember { mutableStateOf(course.name) }
    var location by remember { mutableStateOf(course.location) }
    var weekday by remember { mutableStateOf(course.weekday.toString()) }
    var periods by remember { mutableStateOf("${course.startPeriod}-${course.endPeriod}") }
    var weeks by remember { mutableStateOf(WeekSpec.format(course.weeks)) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("改一下这门课") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("课程名") }, singleLine = true)
                OutlinedTextField(location, { location = it }, label = { Text("地点") }, singleLine = true)
                OutlinedTextField(weekday, { weekday = it }, label = { Text("星期几（1-7）") }, singleLine = true)
                OutlinedTextField(periods, { periods = it }, label = { Text("节次，如 3-4") }, singleLine = true)
                OutlinedTextField(weeks, { weeks = it }, label = { Text("周次，如 1-16 或 1-16单") }, singleLine = true)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val day = weekday.trim().toIntOrNull()
                val range = periods.split('-', '–', '~').mapNotNull { it.trim().toIntOrNull() }
                val from = range.getOrNull(0)
                val to = range.getOrNull(1) ?: from
                val parsedWeeks = WeekSpec.parse(weeks)
                error = when {
                    name.isBlank() -> "课程名不能空"
                    day == null || day !in 1..7 -> "星期几要填 1 到 7"
                    from == null || to == null || from !in 1..20 || to < from -> "节次写成 3-4 这样"
                    parsedWeeks.isEmpty() -> "周次写成 1-16 这样"
                    else -> null
                }
                if (error == null) {
                    onSave(course.copy(name = name.trim(), location = location.trim(), weekday = day!!, startPeriod = from!!, endPeriod = to!!, weeks = parsedWeeks))
                }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("取消") } },
    )
}
