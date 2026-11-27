package com.duban.app.ui

import android.annotation.SuppressLint
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipboardManager
import android.webkit.CookieManager
import android.webkit.WebResourceResponse
import android.webkit.WebView
import com.duban.app.schedule.runJs
import com.duban.app.schedule.probeJs
import com.duban.app.schedule.parseProbe
import com.duban.app.core.merge
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import android.webkit.WebResourceRequest
import android.webkit.WebResourceError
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.duban.app.core.Course
import com.duban.app.core.Exam
import com.duban.app.core.ImportDraft
import com.duban.app.core.Period
import com.duban.app.core.ScheduleSnapshot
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
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

private const val JWGL_URL = "https://jwgl.ustb.edu.cn"
private val hhmm = DateTimeFormatter.ofPattern("HH:mm")
private val weekdayNames = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
private val examFormat = DateTimeFormatter.ofPattern("M月d日 HH:mm")
private val examDateFormat = DateTimeFormatter.ofPattern("M月d日")

private fun courseLine(c: Course) = buildString {
    append("${weekdayNames.getOrElse(c.weekday - 1) { "?" }} 第${c.startPeriod}-${c.endPeriod}节 · 第${WeekSpec.format(c.weeks)}周")
    if (c.location.isNotBlank()) append(" · ${c.location}")
    if (c.teacher.isNotBlank()) append(" · ${c.teacher}")
}

private fun examLine(e: Exam, zone: ZoneId) = buildString {
    append((if (e.hasTime) examFormat else examDateFormat).format(e.start.atZone(zone)))
    if (e.location.isNotBlank()) append(" · ${e.location}")
    if (e.seat.isNotBlank()) append(" · 座位 ${e.seat}")
}

/** Semester settings, import entrances, and manual editing of stored courses/exams. */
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
    val snapshot by graph.scheduleSnapshots.collectAsStateWithLifecycle(initialValue = ScheduleSnapshot.EMPTY)
    val exams by graph.schedule.observeExams().collectAsStateWithLifecycle(initialValue = emptyList())

    var busy by remember { mutableStateOf<String?>(null) }
    var pasteOpen by remember { mutableStateOf(false) }
    var editingCourse by remember { mutableStateOf<Course?>(null) }
    var addingCourse by remember { mutableStateOf(false) }
    var editingExam by remember { mutableStateOf<Exam?>(null) }
    var addingExam by remember { mutableStateOf(false) }
    var confirmClearCourses by remember { mutableStateOf(false) }
    var confirmClearExams by remember { mutableStateOf(false) }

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
        topBar = {
            TopAppBar(
                title = { Text("课表与考试") },
                navigationIcon = { TextButton(onClick = onBack) { Text("返回") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { SectionLabel("AI 导入") }
            item {
                Column(Modifier.fillMaxWidth().paperCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    StampButton("登录北科教务导入", onOpenJwgl, filled = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StampButton("从截图导入", { pickImages.launch("image/*") }, strong = false)
                        StampButton("粘贴文字导入", { pasteOpen = true }, strong = false)
                    }
                    busy?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (it.startsWith("识别失败")) palette.warn else palette.seal,
                        )
                    }
                    Text(
                        "识别结果会先进入核对页，确认后才入库。",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.inkSoft,
                    )
                }
            }

            item { SectionLabel("学期与作息") }
            item {
                Column(Modifier.fillMaxWidth().paperCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("第一周的周一", style = MaterialTheme.typography.titleMedium)
                            val monday = firstMonday
                            Text(
                                if (monday == null) "还没设置" else {
                                    val week = Semester(monday, emptyList()).weekOf(LocalDate.now(zone))
                                    "${monday.year}年${monday.monthValue}月${monday.dayOfMonth}日 · 本周是第 $week 周"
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
                        Text("还差$missing。补上之前，课程不会在看板显示，也不会发课前提醒。", style = MaterialTheme.typography.bodySmall, color = palette.warn)
                    }
                }
            }

            item { SectionLabel("每节课的时间（共 ${periods.size} 节）") }
            if (periods.isEmpty()) {
                item {
                    Text(
                        "导入页面若有作息时间会自动填上；没有也可以点下面“加一节”手动设置。",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.inkSoft,
                    )
                }
            }
            items(periods, key = { "period:${it.index}" }) { p ->
                Row(Modifier.fillMaxWidth().paperCard().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("第${p.index}节  ${p.start} - ${p.end}", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        pickPeriod(context, p.start, p.end) { s, e ->
                            graph.semester.setPeriods(periods.map { if (it.index == p.index) Period(p.index, s, e) else it })
                        }
                    }) { Text("改") }
                    TextButton(onClick = { graph.semester.setPeriods(periods.filter { it.index != p.index }) }) {
                        Text("删", color = palette.warn)
                    }
                }
            }
            item {
                StampButton("加一节", {
                    // Fill any deleted gap first (e.g. Period 2 between 1 and 3) before appending at the end.
                    val nextIndex = (1..20).firstOrNull { idx -> periods.none { it.index == idx } } ?: (periods.size + 1)
                    val prev = periods.lastOrNull { it.index < nextIndex }
                    val start = prev?.end?.plusMinutes(10) ?: LocalTime.of(8, 0)
                    pickPeriod(context, start, start.plusMinutes(45)) { s, e ->
                        graph.semester.setPeriods(periods + Period(nextIndex, s, e))
                    }
                }, strong = false)
            }

            // The same timetable, laid out by date: what is on which day, at what time.
            val upcoming = snapshot.occurrences(java.time.Instant.now(), zone, days = 7)
                .filter { !it.start.atZone(zone).toLocalDate().isBefore(LocalDate.now(zone)) }
                .groupBy { it.start.atZone(zone).toLocalDate() }
            if (courses.isNotEmpty() && snapshot.semester != null) {
                val today = LocalDate.now(zone)
                item { SectionLabel("接下来 7 天（今天是第 ${snapshot.semester!!.weekOf(today)} 周）") }
                if (upcoming.isEmpty()) {
                    item { Text("这 7 天没有课。", style = MaterialTheme.typography.bodySmall, color = palette.inkSoft) }
                }
                upcoming.forEach { (day, list) ->
                    item(key = "day:$day") {
                        Column(Modifier.fillMaxWidth().paperCard().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val label = when (day) {
                                today -> "今天"
                                today.plusDays(1) -> "明天"
                                else -> weekdayNames[day.dayOfWeek.value - 1]
                            }
                            Text("${day.monthValue}月${day.dayOfMonth}日 · $label", style = MaterialTheme.typography.titleSmall, color = palette.seal)
                            list.forEach { o ->
                                val time = "${hhmm.format(o.start.atZone(zone))}-${hhmm.format(o.end.atZone(zone))}"
                                val place = o.course.location.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                                Text("$time  ${o.course.name}$place", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }

            item { SectionLabel("课程 ${courses.size} 门（按星期）") }
            items(courses, key = { "course:${it.id}" }) { c ->
                Row(
                    Modifier.fillMaxWidth().paperCard().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(c.name, style = MaterialTheme.typography.bodyLarge)
                        Text(courseLine(c), style = MaterialTheme.typography.bodySmall, color = palette.inkSoft)
                    }
                    TextButton(onClick = { editingCourse = c }) { Text("改") }
                    TextButton(onClick = { scope.launch { graph.schedule.deleteCourse(c.id) } }) {
                        Text("删", color = palette.warn)
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StampButton("手动加一门课", { addingCourse = true }, strong = false)
                    if (courses.isNotEmpty()) {
                        StampButton("清空课表", { confirmClearCourses = true }, strong = false)
                    }
                }
            }

            item { SectionLabel("考试 ${exams.size} 场") }
            items(exams, key = { "exam:${it.id}" }) { e ->
                Row(
                    Modifier.fillMaxWidth().paperCard().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(e.name, style = MaterialTheme.typography.bodyLarge)
                        Text(examLine(e, zone), style = MaterialTheme.typography.bodySmall, color = palette.inkSoft)
                    }
                    TextButton(onClick = { editingExam = e }) { Text("改") }
                    TextButton(onClick = { scope.launch { graph.schedule.deleteExam(e.id) } }) {
                        Text("删", color = palette.warn)
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StampButton("手动加一场考试", { addingExam = true }, strong = false)
                    if (exams.isNotEmpty()) {
                        StampButton("清空考试", { confirmClearExams = true }, strong = false)
                    }
                }
            }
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
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
                    placeholder = { Text("已自动读取剪贴板内容，也可直接粘贴") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = text.isNotBlank(),
                    onClick = {
                        pasteOpen = false
                        runImport("粘贴的文字", text, emptyList())
                    },
                ) { Text("开始识别") }
            },
            dismissButton = { TextButton(onClick = { pasteOpen = false }) { Text("取消") } },
        )
    }

    if (addingCourse) {
        CourseEditDialog(
            course = Course(id = 0, name = "", weekday = 1, startPeriod = 1, endPeriod = 2, weeks = (1..16).toSet()),
            title = "手动添加课程",
            onSave = { created ->
                addingCourse = false
                scope.launch { graph.schedule.addCourse(created) }
            },
            onCancel = { addingCourse = false },
        )
    }

    editingCourse?.let { target ->
        CourseEditDialog(
            course = target,
            title = "修改课程",
            onSave = { updated ->
                editingCourse = null
                scope.launch { graph.schedule.updateCourse(updated) }
            },
            onCancel = { editingCourse = null },
        )
    }

    if (addingExam) {
        val defaultStart = LocalDate.now(zone).plusDays(7).atTime(8, 30).atZone(zone).toInstant()
        ExamEditDialog(
            exam = Exam(id = 0, name = "", start = defaultStart, hasTime = true),
            title = "手动添加考试",
            zone = zone,
            onSave = { created ->
                addingExam = false
                scope.launch { graph.schedule.addExams(listOf(created)) }
            },
            onCancel = { addingExam = false },
        )
    }

    editingExam?.let { target ->
        ExamEditDialog(
            exam = target,
            title = "修改考试",
            zone = zone,
            onSave = { updated ->
                editingExam = null
                scope.launch { graph.schedule.updateExam(updated) }
            },
            onCancel = { editingExam = null },
        )
    }

    if (confirmClearCourses) {
        AlertDialog(
            onDismissRequest = { confirmClearCourses = false },
            title = { Text("清空全部课表？") },
            text = { Text("当前 ${courses.size} 门课程将被删除，学期与每节课时间保留。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearCourses = false
                    scope.launch { graph.schedule.clearCourses() }
                }) { Text("清空", color = palette.warn) }
            },
            dismissButton = { TextButton(onClick = { confirmClearCourses = false }) { Text("取消") } },
        )
    }

    if (confirmClearExams) {
        AlertDialog(
            onDismissRequest = { confirmClearExams = false },
            title = { Text("清空全部考试安排？") },
            text = { Text("当前 ${exams.size} 场考试将被删除。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearExams = false
                    scope.launch { graph.schedule.clearExams() }
                }) { Text("清空", color = palette.warn) }
            },
            dismissButton = { TextButton(onClick = { confirmClearExams = false }) { Text("取消") } },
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
    var auto by remember { mutableStateOf(true) }
    var courseDraft by remember { mutableStateOf<ImportDraft?>(null) }

    val webView = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            // Some campus systems refuse in-app browsers by their "wv" user-agent mark; look like plain Chrome instead.
            settings.userAgentString = settings.userAgentString.replace("; wv", "").replace(Regex("Version/\\S+ "), "")
            webViewClient = object : WebViewClient() {
                override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, response: WebResourceResponse?) {
                    if (request?.isForMainFrame == true) {
                        graph.diag.log("jwgl", "教务页面返回 HTTP ${response?.statusCode}：${request.url.host}${request.url.path}")
                    }
                }
                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                    if (request?.isForMainFrame == true) {
                        graph.diag.log("jwgl", "页面加载失败：${error?.description}（错误码 ${error?.errorCode}）${request.url.host}")
                    }
                }
            }
            loadUrl(JWGL_URL)
        }
    }
    DisposableEffect(Unit) { onDispose { webView.destroy() } }
    BackHandler { if (webView.canGoBack()) webView.goBack() else onBack() }

    suspend fun readPage(origin: String): ImportOutcome {
        val text = webView.runJs(PAGE_DIGEST_JS).orEmpty()
        if (text.isBlank()) return ImportOutcome.Failed("页面没读到内容")
        return graph.scheduleImporter.import(origin, text)
    }

    // After login: find the timetable (clicking menu entries if needed), read it, then do the same for exams.
    LaunchedEffect(auto) {
        if (!auto) return@LaunchedEffect
        val log: (String) -> Unit = { graph.diag.log("jwgl", it) }
        var stage = "login"
        var stageStart = System.currentTimeMillis()
        var clicks = 0
        var serverErrors = 0
        busy = "请在上面登录，登录后会自动找课表和考试安排"
        while (true) {
            delay(2000)
            val mode = when (stage) { "login" -> "none"; "exam" -> "exam"; else -> "timetable" }
            val probe = parseProbe(webView.runJs(probeJs(mode))) ?: continue
            if (probe.errorPage) {
                serverErrors++
                if (serverErrors > 3) {
                    log("教务系统连续 3 次返回 500 错误页，停止自动重试（多半是学校服务器的问题）")
                    busy = "教务系统一直报 500 错误，多半是学校服务器的问题。可以过会儿点“刷新”，或者用截图导入"
                    auto = false
                    return@LaunchedEffect
                }
                log("教务系统返回 500 错误页（${probe.host}），第 $serverErrors 次重新打开首页")
                busy = "教务系统报 500 错误，正在第 $serverErrors 次重试…"
                delay(3000)
                webView.loadUrl(JWGL_URL)
                continue
            }
            if (probe.onLoginPage) continue
            val now = System.currentTimeMillis()
            if (stage == "login") {
                stage = "timetable"; stageStart = now; clicks = 0
                log("已登录教务（${probe.host}），开始自动找课表")
                busy = "已登录，正在找课表…"
                continue
            }
            val found = if (stage == "exam") probe.hasExams else probe.hasTimetable
            val what = if (stage == "exam") "考试安排" else "课表"
            when {
                found -> {
                    log("找到${what}页（页面约 ${probe.textLength} 字），开始识别")
                    busy = "找到$what，正在识别，可能要半分钟…"
                    when (val outcome = readPage("北科教务${what}页")) {
                        is ImportOutcome.Ready -> {
                            val d = outcome.draft
                            log("${what}识别完成：课程 ${d.courses.size} 门、考试 ${d.exams.size} 场、作息 ${d.periods.size} 节、当前周 ${d.currentWeek ?: "未写"}")
                            if (stage == "timetable") {
                                courseDraft = d
                                stage = "exam"; stageStart = System.currentTimeMillis(); clicks = 0
                                busy = "课表识别好了，正在找考试安排…"
                            } else {
                                onDraft(courseDraft?.merge(d) ?: d)
                                auto = false
                                return@LaunchedEffect
                            }
                        }
                        is ImportOutcome.Failed -> {
                            log("${what}识别失败：${outcome.reason}")
                            if (stage == "exam" && courseDraft != null) {
                                onDraft(courseDraft!!)
                            } else {
                                busy = "课表识别失败：${outcome.reason}。可以手动进课表页，再点下面的按钮"
                            }
                            auto = false
                            return@LaunchedEffect
                        }
                    }
                }
                probe.clicked != null && clicks < 6 -> {
                    clicks++
                    log("自动点开「${probe.clicked}」找$what")
                    busy = "正在点开「${probe.clicked}」…"
                }
                now - stageStart > (if (stage == "exam") 30_000 else 45_000) -> {
                    log("超时没找到${what}页（点过 $clicks 次菜单，页面约 ${probe.textLength} 字），转为手动")
                    if (stage == "exam" && courseDraft != null) {
                        onDraft(courseDraft!!)
                    } else {
                        busy = "没自动找到课表页。请手动点进“我的课表”，再点下面的按钮"
                    }
                    auto = false
                    return@LaunchedEffect
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("北科教务") },
                navigationIcon = { TextButton(onClick = onBack) { Text("关闭") } },
                actions = { TextButton(onClick = { webView.reload() }) { Text("刷新") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            Surface(color = palette.card) {
                Column {
                    HorizontalDivider(color = palette.rule.copy(alpha = 0.55f))
                    Column(Modifier.navigationBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            busy ?: "登录信息只留在这个网页里，督办看不到。",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (busy?.contains("失败") == true || busy?.startsWith("没自动") == true) palette.warn else palette.inkSoft,
                        )
                        val isBusy = busy?.startsWith("正在") == true || busy?.startsWith("找到") == true
                        StampButton(
                            text = if (auto) "不等了，直接导入当前页面" else "导入当前页面",
                            onClick = {
                                if (isBusy && !auto) return@StampButton
                                auto = false
                                busy = "正在读取页面…"
                                scope.launch {
                                    when (val outcome = readPage("北科教务页面")) {
                                        is ImportOutcome.Ready -> {
                                            busy = null
                                            graph.diag.log("jwgl", "手动导入完成：课程 ${outcome.draft.courses.size} 门、考试 ${outcome.draft.exams.size} 场")
                                            onDraft(courseDraft?.merge(outcome.draft) ?: outcome.draft)
                                        }
                                        is ImportOutcome.Failed -> {
                                            graph.diag.log("jwgl", "手动导入失败：${outcome.reason}")
                                            busy = "识别失败：${outcome.reason}"
                                        }
                                    }
                                }
                            },
                            filled = !isBusy,
                            enabled = !(isBusy && !auto),
                        )
                    }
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
    val suggestedMonday = draft.suggestedFirstMonday(LocalDate.now(zone))
    var applyMonday by remember { mutableStateOf(suggestedMonday != null) }
    var applyPeriods by remember { mutableStateOf(draft.periods.isNotEmpty()) }
    var replaceCourses by remember { mutableStateOf(draft.courses.isNotEmpty()) }
    var editingCourseIndex by remember { mutableStateOf<Int?>(null) }
    var editingExamIndex by remember { mutableStateOf<Int?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("核对识别结果") },
                navigationIcon = { TextButton(onClick = onCancel) { Text("放弃") } },
                actions = {
                    StampButton(
                        text = "确认保存",
                        onClick = {
                            scope.launch {
                                if (applyMonday && suggestedMonday != null) graph.semester.setFirstMonday(suggestedMonday)
                                if (applyPeriods) graph.semester.setPeriods(draft.periods)
                                if (replaceCourses && courses.isNotEmpty()) graph.schedule.replaceCourses(courses)
                                if (exams.isNotEmpty()) graph.schedule.addExams(exams)
                                onDone()
                            }
                        },
                        modifier = Modifier.padding(end = 12.dp),
                        filled = true,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (draft.isEmpty || (courses.isEmpty() && exams.isEmpty() && draft.periods.isEmpty() && suggestedMonday == null)) {
                item {
                    Column(Modifier.fillMaxWidth().paperCard().padding(16.dp)) {
                        Text("没有识别出课程或考试。换一页再试，或者换张更清楚的截图。", color = palette.warn)
                    }
                }
            }
            if (suggestedMonday != null) {
                item {
                    CheckRow(
                        applyMonday,
                        { applyMonday = it },
                        (if (draft.firstMonday != null) "页面上写明第一周从 " else "页面显示当前是第 ${draft.currentWeek} 周，第一周周一推算为 ") +
                            "${suggestedMonday.monthValue}月${suggestedMonday.dayOfMonth}日，使用该日期",
                    )
                }
            }
            if (draft.periods.isNotEmpty()) {
                item {
                    CheckRow(
                        applyPeriods,
                        { applyPeriods = it },
                        "使用识别到的作息时间（共 ${draft.periods.size} 节）：" +
                            draft.periods.joinToString("，") { "第${it.index}节 ${it.start}-${it.end}" },
                    )
                }
            }
            if (courses.isNotEmpty()) {
                item { SectionLabel("课程 ${courses.size} 门") }
                item {
                    CheckRow(
                        replaceCourses,
                        { replaceCourses = it },
                        if (existingCourses.isEmpty()) "保存这些课程" else "用这些课程替换现有的 ${existingCourses.size} 门",
                    )
                }
                items(courses.size) { i ->
                    val c = courses[i]
                    Row(
                        Modifier.fillMaxWidth().paperCard().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(c.name, style = MaterialTheme.typography.bodyLarge)
                            Text(courseLine(c), style = MaterialTheme.typography.bodySmall, color = palette.inkSoft)
                        }
                        TextButton(onClick = { editingCourseIndex = i }) { Text("改") }
                        TextButton(onClick = { courses = courses.filterIndexed { j, _ -> j != i } }) { Text("删", color = palette.warn) }
                    }
                }
            }
            if (exams.isNotEmpty()) {
                item { SectionLabel("考试 ${exams.size} 场") }
                items(exams.size) { i ->
                    val e = exams[i]
                    Row(
                        Modifier.fillMaxWidth().paperCard().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(e.name, style = MaterialTheme.typography.bodyLarge)
                            Text(examLine(e, zone), style = MaterialTheme.typography.bodySmall, color = palette.inkSoft)
                        }
                        TextButton(onClick = { editingExamIndex = i }) { Text("改") }
                        TextButton(onClick = { exams = exams.filterIndexed { j, _ -> j != i } }) { Text("删", color = palette.warn) }
                    }
                }
            }
        }
    }

    editingCourseIndex?.let { index ->
        courses.getOrNull(index)?.let { target ->
            CourseEditDialog(
                course = target,
                title = "修改课程",
                onSave = { updated ->
                    courses = courses.mapIndexed { j, c -> if (j == index) updated else c }
                    editingCourseIndex = null
                },
                onCancel = { editingCourseIndex = null },
            )
        }
    }

    editingExamIndex?.let { index ->
        exams.getOrNull(index)?.let { target ->
            ExamEditDialog(
                exam = target,
                title = "修改考试",
                zone = zone,
                onSave = { updated ->
                    exams = exams.mapIndexed { j, x -> if (j == index) updated else x }
                    editingExamIndex = null
                },
                onCancel = { editingExamIndex = null },
            )
        }
    }
}

@Composable
private fun CheckRow(checked: Boolean, onChange: (Boolean) -> Unit, text: String) {
    Row(Modifier.fillMaxWidth().paperCard().padding(end = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun CourseEditDialog(course: Course, title: String, onSave: (Course) -> Unit, onCancel: () -> Unit) {
    var name by remember(course) { mutableStateOf(course.name) }
    var location by remember(course) { mutableStateOf(course.location) }
    var teacher by remember(course) { mutableStateOf(course.teacher) }
    var weekday by remember(course) { mutableStateOf(course.weekday.toString()) }
    var periods by remember(course) { mutableStateOf("${course.startPeriod}-${course.endPeriod}") }
    var weeks by remember(course) { mutableStateOf(WeekSpec.format(course.weeks)) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("课程名") }, singleLine = true)
                OutlinedTextField(location, { location = it }, label = { Text("地点（选填）") }, singleLine = true)
                OutlinedTextField(teacher, { teacher = it }, label = { Text("教师（选填）") }, singleLine = true)
                OutlinedTextField(weekday, { weekday = it }, label = { Text("星期几（1-7，周一为 1）") }, singleLine = true)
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
                    onSave(
                        course.copy(
                            name = name.trim(),
                            location = location.trim(),
                            teacher = teacher.trim(),
                            weekday = day!!,
                            startPeriod = from!!,
                            endPeriod = to!!,
                            weeks = parsedWeeks,
                        ),
                    )
                }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("取消") } },
    )
}

@Composable
private fun ExamEditDialog(exam: Exam, title: String, zone: ZoneId, onSave: (Exam) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    var name by remember(exam) { mutableStateOf(exam.name) }
    var start by remember(exam) { mutableStateOf<Instant>(exam.start) }
    var hasTime by remember(exam) { mutableStateOf(exam.hasTime) }
    var location by remember(exam) { mutableStateOf(exam.location) }
    var seat by remember(exam) { mutableStateOf(exam.seat) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("考试科目") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (if (hasTime) examFormat else examDateFormat).format(start.atZone(zone)),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        pickDateTime(context, start, zone) { picked ->
                            start = picked
                            hasTime = true
                        }
                    }) { Text("选时间") }
                }
                OutlinedTextField(location, { location = it }, label = { Text("考场地点（选填）") }, singleLine = true)
                OutlinedTextField(seat, { seat = it }, label = { Text("座位号（选填）") }, singleLine = true)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val cleanName = name.trim().removeSuffix("考试")
                if (cleanName.isBlank()) {
                    error = "考试科目不能为空"
                } else {
                    onSave(
                        exam.copy(
                            name = cleanName,
                            start = start,
                            end = null,
                            hasTime = hasTime,
                            location = location.trim(),
                            seat = seat.trim(),
                        ),
                    )
                }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("取消") } },
    )
}
