# 督办 M1（工程骨架 + 待办 + 锁屏看板）Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 做出能装到荣耀 400 Pro 上的第一版：手动记待办，锁屏上显示以“下一件事”为主的看板，常驻通知兜底，并在真机上验证锁屏方案是否可行。

**Architecture:** 单模块安卓应用。纯 Kotlin 的 `core` 包负责所有可计算的逻辑（看板内容、截止文案、分组），不依赖安卓，用 JVM 单元测试覆盖。`board` 包里一个前台服务监听息屏/亮屏，在息屏时拉起一个显示在锁屏上方的 Activity；同一个服务维持常驻通知。数据用 Room 存本地。

**Tech Stack:** Kotlin 2.0.21、AGP 8.7.3、Gradle 8.9、JDK 17、Jetpack Compose（BOM 2024.12.01）+ Material3、Room 2.6.1（KSP 2.0.21-1.0.28）、kotlinx-coroutines 1.9.0、lifecycle 2.8.7、JUnit 4.13.2。

**Spec:** `docs/superpowers/specs/2026-11-17-duban-design.md`（本计划只覆盖其中的 M1；M2–M4 各自另写计划）

## Global Constraints

- 项目根目录是 `E:\lzy\duban\`。**不得修改 `E:\lzy\` 下除 `duban\` 以外的任何文件**（那是另一个项目 DotNFC）。`E:\lzy\.toolchain\` 只读使用。
- 构建一律通过 `E:\lzy\duban\build.cmd <gradle 任务>`，它使用 `E:\lzy\.toolchain` 里的 JDK、SDK、Gradle。本机没有全局 Java。
- `applicationId` 和 `namespace` 为 `com.duban.app`；应用名“督办”；`compileSdk = 35`、`targetSdk = 35`、`minSdk = 31`。
- M1 **不申请联网权限**，不接入任何模型。
- 数据只存手机本地。
- 界面文字全部中文。
- **看板从不拦解锁**：用指纹或人脸直接解锁时，看板立刻消失，直接进桌面。解锁比没装应用时多一步即不合格。
- 看板只在设备处于锁定状态时显示；未锁定时出现必须立刻自行关闭。
- 不使用无障碍服务。
- 依赖下载失败时，在 `settings.gradle.kts` 的两处 `repositories` 最前面加阿里云镜像（`https://maven.aliyun.com/repository/google`、`/central`、`/gradle-plugin`），不要换依赖版本。
- 每个任务结束提交一次。提交信息末尾加一行 `Co-Authored-By: Claude Fable 5.2 <noreply@anthropic.com>`。
- 真机验证：先运行 `E:\lzy\.toolchain\sdk\platform-tools\adb.exe devices`。列出设备则用 `build.cmd installDebug` 安装；否则把 `app\build\outputs\apk\debug\app-debug.apk` 的路径交给用户手动安装。

## Review Focus

规格隐含但容易漏掉、最可能让用户踩到的五种情况。每条都已落到对应任务的测试或真机清单里。

1. **设备未锁定时看板出现**（息屏后几秒内又亮屏，系统还没上锁）：看板必须立刻关闭，用户看到的是原来的应用。→ Task 2 `LockBoardPolicyTest`、检查点 A 第 5 项。
2. **“显示在其他应用上层”权限没开或被收回**：服务不能崩，跳过拉起，常驻通知照常，权限页显示未开。→ Task 2 `LockBoardPolicyTest`、Task 8 真机步骤。
3. **跨午夜和过期**：今天 23:59 截止的事在 00:01 应显示为已过期并排在最前。→ Task 3 `DueTextTest`、Task 4 `BoardComposerTest`。
4. **空白或超长标题**：空白不入库；超过 200 字截断；看板和通知上单行省略，不撑破布局。→ Task 3 `TaskTitleTest`、Task 7 真机步骤。
5. **服务被系统杀掉后重启、或数据库为空**：重启后重新注册监听并恢复通知；没有待办时看板和通知显示空状态文案而不是空白。→ Task 4 `StatusTextBuilderTest`、检查点 A 第 7 项。

---

## 文件结构

```
duban/
  build.cmd                         调用 ..\.toolchain 的构建脚本
  settings.gradle.kts  build.gradle.kts  gradle.properties  local.properties(不入库)
  app/build.gradle.kts
  app/src/main/AndroidManifest.xml
  app/src/main/java/com/duban/app/
    DubanApp.kt          Application，持有 AppGraph
    AppGraph.kt          手写依赖装配：数据库、仓库、偏好、诊断日志
    MainActivity.kt
    core/                纯 Kotlin，无安卓依赖
      Task.kt            Task、TaskSource、TaskStatus
      TaskTitle.kt       标题规范化
      DueText.kt         截止时间和预估用时的文案
      QuickDue.kt        “今天/明天/本周日”换算成时刻
      BoardComposer.kt   BoardItem、BoardState、看板内容规则
      StatusText.kt      常驻通知的文字
      HomeSectioner.kt   首页分组
    data/
      TaskEntity.kt  TaskDao.kt  DubanDb.kt
      TaskStore.kt       仓库接口
      TaskRepository.kt  Room 实现
      Prefs.kt           SharedPreferences 封装
    diag/DiagLog.kt      环形诊断日志（文件）
    board/
      LockBoardPolicy.kt   何时拉起、何时关闭（纯函数）
      BoardService.kt      前台服务 + 屏幕广播
      StatusNotification.kt 通知渠道和构建
      LockBoardActivity.kt 锁屏上方的 Activity
      LockBoardScreen.kt   看板界面
      BootReceiver.kt
    permission/
      PermissionChecker.kt  PermissionGuideScreen.kt
    ui/
      App.kt  HomeScreen.kt  HomeViewModel.kt  TaskEditScreen.kt
      SettingsScreen.kt  DiagScreen.kt  Theme.kt
  app/src/test/java/com/duban/app/   与上面同包的 *Test.kt
  docs/device-checks/m1.md           真机验证记录
```

---

### Task 1: 工程骨架

**Files:**
- Create: `build.cmd`、`settings.gradle.kts`、`build.gradle.kts`、`gradle.properties`、`local.properties`、`app/build.gradle.kts`、`app/src/main/AndroidManifest.xml`、`app/src/main/java/com/duban/app/{DubanApp.kt,MainActivity.kt}`、`app/src/main/res/values/{strings.xml,themes.xml}`、应用图标资源
- Test: `app/src/test/java/com/duban/app/SmokeTest.kt`

**Interfaces:**
- Produces: 可用的 `build.cmd`；`DubanApp : Application`；`MainActivity : ComponentActivity`（先显示一行“督办”）。

- [ ] **Step 1: 写 `build.cmd`**

与 `E:\lzy\build.cmd` 相同的做法，但工具链在上一级目录：

```bat
@echo off
setlocal
set "ROOT=%~dp0"
set "TOOL=%ROOT%..\.toolchain"
set "JAVA_HOME=%TOOL%\jdk"
set "ANDROID_HOME=%TOOL%\sdk"
set "GRADLE_USER_HOME=%TOOL%\gradle-home"
if not exist "%TOOL%\tmp" mkdir "%TOOL%\tmp"
set "TEMP=%TOOL%\tmp"
set "TMP=%TOOL%\tmp"
set "TASKS=%*"
if "%TASKS%"=="" set "TASKS=assembleDebug"
call "%TOOL%\gradle-8.9\bin\gradle.bat" -p "%ROOT%." --console=plain %TASKS%
endlocal & exit /b %ERRORLEVEL%
```

- [ ] **Step 2: 写 Gradle 配置**

`local.properties` 内容为 `sdk.dir=E\:\\lzy\\.toolchain\\sdk`。根 `build.gradle.kts` 声明插件：`com.android.application` 8.7.3、`org.jetbrains.kotlin.android` 2.0.21、`org.jetbrains.kotlin.plugin.compose` 2.0.21、`com.google.devtools.ksp` 2.0.21-1.0.28（均 `apply false`）。`rootProject.name = "Duban"`。`app/build.gradle.kts` 按 Global Constraints 的 SDK 版本，Java/JVM 目标 17，开启 compose，依赖：

```
platform("androidx.compose:compose-bom:2024.12.01")
androidx.compose.ui:ui / foundation / material3 / ui-tooling-preview
androidx.activity:activity-compose:1.9.3
androidx.core:core-ktx:1.15.0
androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7
androidx.lifecycle:lifecycle-runtime-compose:2.8.7
androidx.lifecycle:lifecycle-service:2.8.7
androidx.room:room-runtime:2.6.1 / room-ktx:2.6.1 ; ksp("androidx.room:room-compiler:2.6.1")
org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0
testImplementation("junit:junit:4.13.2")
```

- [ ] **Step 3: 写一个必过的冒烟测试 `SmokeTest.kt`**（`assertEquals(4, 2 + 2)`），以及最小的 Manifest、`DubanApp`、`MainActivity`、资源。

- [ ] **Step 4: 构建并跑测试**

Run: `E:\lzy\duban\build.cmd assembleDebug testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`，且存在 `app\build\outputs\apk\debug\app-debug.apk`。

- [ ] **Step 5: Commit** — `chore: scaffold Duban android project`

---

### Task 2: 锁屏看板最小可验证版（先验证风险）

这是全项目风险最高的一块，所以排在最前，先用固定文字验证机制。

**Files:**
- Create: `diag/DiagLog.kt`、`data/Prefs.kt`、`AppGraph.kt`、`board/{LockBoardPolicy.kt,BoardService.kt,StatusNotification.kt,LockBoardActivity.kt}`
- Modify: `AndroidManifest.xml`、`DubanApp.kt`、`MainActivity.kt`
- Test: `diag/DiagLogTest.kt`、`board/LockBoardPolicyTest.kt`

**Interfaces:**
- Produces:

```kotlin
class DiagLog(file: File, maxLines: Int = 500, clock: () -> Instant = Instant::now, zone: ZoneId = ZoneId.systemDefault()) {
    fun log(tag: String, message: String)      // 线程安全；一行格式 "MM-dd HH:mm:ss [tag] message"
    fun readAll(): List<String>                // 旧的在前
    fun clear()
}

class Prefs(context: Context) {
    var boardEnabled: Boolean                  // 默认 true
    var honorStartupConfirmed: Boolean         // 默认 false
    var lockNotifConfirmed: Boolean            // 默认 false
    var onboardingDone: Boolean                // 默认 false
}

class AppGraph(app: Application) { val prefs: Prefs; val diag: DiagLog }   // Task 5 再加数据库和仓库
// DubanApp.graph: AppGraph

object LockBoardPolicy {
    enum class Decision { LAUNCH, SKIP_DISABLED, SKIP_NO_OVERLAY_PERMISSION, SKIP_NOT_LOCKED, SKIP_ALREADY_SHOWING }
    fun onScreenOff(boardEnabled: Boolean, canDrawOverlays: Boolean, boardShowing: Boolean): Decision
    fun onScreenOn(boardEnabled: Boolean, canDrawOverlays: Boolean, keyguardLocked: Boolean, boardShowing: Boolean): Decision
    fun shouldFinish(keyguardLocked: Boolean): Boolean
}

class BoardService : LifecycleService() { companion object { fun start(context: Context) } }
object StatusNotification {
    const val CHANNEL_ID = "board_status"; const val NOTIFICATION_ID = 1
    fun ensureChannel(context: Context)
    fun build(context: Context, title: String, text: String, lines: List<String>): Notification
}
class LockBoardActivity : ComponentActivity() { companion object { @Volatile var showing: Boolean } }
```

- [ ] **Step 1: 写失败的测试**

```kotlin
// DiagLogTest
@Test fun keepsOnlyLastMaxLines() {
    val log = DiagLog(tmp.newFile(), maxLines = 500, clock = { Instant.parse("2026-11-17T05:20:00Z") }, zone = ZoneId.of("Asia/Shanghai"))
    repeat(505) { log.log("t", "m$it") }
    val lines = log.readAll()
    assertEquals(500, lines.size)
    assertEquals("11-17 13:20:00 [t] m5", lines.first())
    assertEquals("11-17 13:20:00 [t] m504", lines.last())
}
@Test fun clearEmpties() { /* log 一行后 clear()，readAll() 为空 */ }
@Test fun newlinesInMessageAreFlattened() { /* log("t","a\nb") 后只有一行，内容为 "... [t] a b" */ }

// LockBoardPolicyTest
@Test fun screenOff_launchesWhenEnabledAndPermitted() =
    assertEquals(LAUNCH, onScreenOff(boardEnabled = true, canDrawOverlays = true, boardShowing = false))
@Test fun screenOff_skipsWhenDisabled() =
    assertEquals(SKIP_DISABLED, onScreenOff(false, true, false))
@Test fun screenOff_skipsWithoutOverlayPermission() =
    assertEquals(SKIP_NO_OVERLAY_PERMISSION, onScreenOff(true, false, false))
@Test fun screenOff_skipsWhenAlreadyShowing() =
    assertEquals(SKIP_ALREADY_SHOWING, onScreenOff(true, true, true))
@Test fun screenOn_launchesOnlyWhenLockedAndNotShowing() {
    assertEquals(LAUNCH, onScreenOn(true, true, keyguardLocked = true, boardShowing = false))
    assertEquals(SKIP_NOT_LOCKED, onScreenOn(true, true, keyguardLocked = false, boardShowing = false))
    assertEquals(SKIP_ALREADY_SHOWING, onScreenOn(true, true, keyguardLocked = true, boardShowing = true))
}
@Test fun disabledWinsOverEverything() = assertEquals(SKIP_DISABLED, onScreenOn(false, false, true, false))
@Test fun finishesWheneverNotLocked() { assertTrue(shouldFinish(false)); assertFalse(shouldFinish(true)) }
```

判定优先级：未启用 → 无权限 → 未锁定（仅亮屏）→ 已显示 → 拉起。

- [ ] **Step 2: 跑测试确认失败** — `build.cmd testDebugUnitTest`，Expected: 编译失败（类不存在）。

- [ ] **Step 3: 实现 `DiagLog`、`Prefs`、`AppGraph`、`LockBoardPolicy`**，跑测试到通过。日志文件放 `filesDir/diag.log`。

- [ ] **Step 4: 实现 `StatusNotification` 和 `BoardService`**

- Manifest 权限：`POST_NOTIFICATIONS`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_SPECIAL_USE`、`SYSTEM_ALERT_WINDOW`、`RECEIVE_BOOT_COMPLETED`、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`。
- 服务声明 `android:foregroundServiceType="specialUse"`，并带 `<property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="lock screen todo board"/>`，`exported="false"`。
- 通知渠道名“待办看板”，`IMPORTANCE_LOW`；通知 `setOngoing(true)`、`VISIBILITY_PUBLIC`、`InboxStyle` 展示 `lines`、点击打开 `MainActivity`。本任务先用固定文字：标题“督办正在运行”，正文“锁屏看板已就绪”。
- `onStartCommand` 返回 `START_STICKY`，`intent` 为 null（被杀后重启）时同样要走完整初始化。
- 在 `onCreate` 动态注册 `ACTION_SCREEN_OFF`、`ACTION_SCREEN_ON`，`onDestroy` 注销。收到广播后用 `LockBoardPolicy` 判定：`canDrawOverlays` 取 `Settings.canDrawOverlays`，`keyguardLocked` 取 `KeyguardManager.isKeyguardLocked`，`boardShowing` 取 `LockBoardActivity.showing`。结果为 `LAUNCH` 时 `startActivity`（`FLAG_ACTIVITY_NEW_TASK or FLAG_ACTIVITY_NO_ANIMATION`），外面包 try/catch。
- 每个关键事件写诊断日志，tag 用 `svc`：`服务启动`、`服务销毁`、`息屏 -> <Decision>`、`亮屏 -> <Decision>`、`拉起失败: <异常>`。

- [ ] **Step 5: 实现 `LockBoardActivity`（固定内容）**

- Manifest：`android:showWhenLocked="true"`、`excludeFromRecents="true"`、`taskAffinity=""`、`launchMode="singleInstance"`、`exported="false"`、竖屏、无标题全屏主题。**不要**设置 `turnScreenOn`。
- `onStart` 置 `showing = true`，`onStop` 置 false。
- `onResume` 时若 `LockBoardPolicy.shouldFinish(isKeyguardLocked)` 为真则 `finish()` 并关闭转场动画。
- Activity 存活期间注册 `ACTION_USER_PRESENT`，收到即 `finish()`（无动画）。
- 返回键和上滑手势都 `finish()`，露出系统锁屏。
- 内容：当前时间（每分钟更新）、日期、一行大字“下一件：这是看板测试”、三行示例待办。深色半透明背景，文字白色。
- 诊断日志 tag `board`：`显示`、`关闭: <原因>`（原因取 `未锁定`、`已解锁`、`用户划走`）。

- [ ] **Step 6: `MainActivity` 临时调试页**

四个按钮和各自的状态文字：申请通知权限、打开“显示在其他应用上层”设置、启动服务、查看诊断日志（直接列出 `readAll()`）。`DubanApp.onCreate` 里调用 `BoardService.start`。

- [ ] **Step 7: 构建** — `build.cmd assembleDebug testDebugUnitTest`，Expected: `BUILD SUCCESSFUL`，全部测试通过。

- [ ] **Step 8: Commit** — `feat: lock screen board spike with foreground service`

---

### 检查点 A：真机验证锁屏方案（需要用户）

- [ ] 按 Global Constraints 的方式安装到荣耀 400 Pro。
- [ ] 请用户先在调试页开两项权限、启动服务，然后逐项验证并回报结果。把结果连同系统版本（设置 → 关于手机里的 MagicOS 版本）记到 `docs/device-checks/m1.md`：

| # | 操作 | 期望 |
|---|---|---|
| 1 | 息屏，按电源键亮屏 | 看到看板 |
| 2 | 看板显示时直接按屏下指纹 | 直接进桌面，没有多余步骤 |
| 3 | 息屏状态下直接按指纹（不先亮屏） | 直接进桌面，看不到或只闪过看板 |
| 4 | 人脸解锁（如已启用） | 直接进桌面 |
| 5 | 解锁状态下息屏，2 秒内再亮屏 | 回到原来的应用，没有看板挡着 |
| 6 | 看板上上滑或按返回 | 露出系统锁屏，能正常解锁 |
| 7 | 锁屏通知栏 | 能看到“督办正在运行”这条通知 |
| 8 | 放一夜后亮屏 | 仍有看板；把诊断日志发回 |
| 9 | 看板显示时来电或闹钟响 | 来电/闹钟界面正常出现 |

- [ ] **闸门**：第 1、2、5、6 项必须通过才继续 Task 7。第 2 项不通过（看板挡住了指纹）或第 1 项不通过（拉不起来）时，**停下来和用户商量**，不要自行改用无障碍方案。可以提供给用户的备选：只在锁屏通知里显示详细内容；或经用户同意后试无障碍悬浮层。
- [ ] 第 8 项需要过夜，不阻塞 Task 3–6，结果出来后补记。服务被杀时的补救（定时拉起）等结果出来再决定。
- [ ] Commit 记录文件 — `docs: record M1 lock board device check`

---

### Task 3: 待办的核心类型和文案

**Files:**
- Create: `core/{Task.kt,TaskTitle.kt,DueText.kt,QuickDue.kt}`
- Test: `core/{TaskTest.kt,TaskTitleTest.kt,DueTextTest.kt,QuickDueTest.kt}`

**Interfaces:**
- Produces:

```kotlin
enum class TaskSource { MANUAL, WECHAT, SHARE, COURSE, EXAM }
enum class TaskStatus { TODO, DOING, DONE }
data class Task(
    val id: Long = 0, val title: String, val note: String = "",
    val dueAt: Instant? = null, val estimateMinutes: Int? = null,
    val startedAt: Instant? = null, val completedAt: Instant? = null,
    val source: TaskSource = TaskSource.MANUAL, val createdAt: Instant,
) { val status: TaskStatus }   // completedAt 非空 -> DONE；否则 startedAt 非空 -> DOING；否则 TODO

object TaskTitle { const val MAX = 200; fun normalize(raw: String): String? }
object DueText {
    fun format(dueAt: Instant, now: Instant, zone: ZoneId): String
    fun estimate(minutes: Int): String
}
enum class QuickDueChoice { NONE, TODAY, TOMORROW, THIS_SUNDAY }
object QuickDue { fun resolve(choice: QuickDueChoice, now: Instant, zone: ZoneId): Instant? }
```

- [ ] **Step 1: 写失败的测试**（时区一律 `Asia/Shanghai`；`at("2026-11-17T13:20")` 是把本地时间转成 `Instant` 的测试辅助函数；2026-11-17 是周二）

```kotlin
// TaskTest
status: 三种组合分别得到 TODO / DOING / DONE；completedAt 和 startedAt 都非空时为 DONE

// TaskTitleTest
assertNull(TaskTitle.normalize("   \n "))
assertEquals("交 实验报告", TaskTitle.normalize("  交\n实验报告  "))      // 换行变空格，首尾去空白
assertEquals(200, TaskTitle.normalize("字".repeat(300))!!.length)

// DueTextTest   now = at("2026-11-17T13:20")
assertEquals("今天 23:59 截止", format(at("2026-11-17T23:59"), now, zone))
assertEquals("明天 08:00 截止", format(at("2026-11-18T08:00"), now, zone))
assertEquals("周五 18:00 截止", format(at("2026-11-20T18:00"), now, zone))
assertEquals("周一 09:00 截止", format(at("2026-11-23T09:00"), now, zone))   // 6 天后仍用周几
assertEquals("11月24日截止",   format(at("2026-11-24T09:00"), now, zone))   // 7 天及以后用日期
assertEquals("刚过期",         format(at("2026-11-17T13:20"), now, zone))   // 不足 1 分钟
assertEquals("已过期 5 分钟",   format(at("2026-11-17T13:15"), now, zone))
assertEquals("已过期 3 小时",   format(at("2026-11-17T10:20"), now, zone))
assertEquals("已过期 2 天",     format(at("2026-11-15T13:20"), now, zone))
// 跨午夜（Review Focus 3）
assertEquals("已过期 2 分钟", format(at("2026-11-17T23:59"), at("2026-11-18T00:01"), zone))

assertEquals("约30分钟", estimate(30))
assertEquals("约2h",     estimate(120))
assertEquals("约1h30分", estimate(90))

// QuickDueTest   now = at("2026-11-17T13:20")
assertNull(resolve(NONE, now, zone))
assertEquals(at("2026-11-17T23:59"), resolve(TODAY, now, zone))
assertEquals(at("2026-11-18T23:59"), resolve(TOMORROW, now, zone))
assertEquals(at("2026-11-22T23:59"), resolve(THIS_SUNDAY, now, zone))
assertEquals(at("2026-11-22T23:59"), resolve(THIS_SUNDAY, at("2026-11-22T10:00"), zone))  // 周日当天就是今天
```

- [ ] **Step 2: 跑测试确认失败** — `build.cmd testDebugUnitTest`
- [ ] **Step 3: 实现四个文件。** 过期的小时和天数向下取整；“今天/明天/周几”按本地日期差判断，不按小时差。
- [ ] **Step 4: 跑测试确认通过**
- [ ] **Step 5: Commit** — `feat: task model, title normalization and due text`

---

### Task 4: 看板内容规则和通知文字

**Files:**
- Create: `core/{BoardComposer.kt,StatusText.kt}`
- Test: `core/{BoardComposerTest.kt,StatusTextBuilderTest.kt}`

**Interfaces:**
- Consumes: `Task`、`TaskStatus`、`DueText`（Task 3）
- Produces:

```kotlin
data class BoardItem(val taskId: Long, val title: String, val dueText: String?, val estimateText: String?, val status: TaskStatus, val overdue: Boolean)
data class BoardState(val next: BoardItem?, val today: List<BoardItem>, val moreTodayCount: Int, val laterCount: Int)
object BoardComposer { const val MAX_TODAY = 4; fun compose(tasks: List<Task>, now: Instant, zone: ZoneId): BoardState }

data class StatusText(val title: String, val text: String, val lines: List<String>)
object StatusTextBuilder { fun from(board: BoardState): StatusText }
```

看板规则（只看未完成的待办）：

1. `next`：有进行中的，取最近开始的那个；否则取截止时间最早的（过期的自然最早）；都没有截止时间时取最早创建的。
2. 其余待办里，“今天的”= 截止时间不晚于今天本地 23:59:59 的（含已过期），按截止时间升序；后面接没有截止时间的，按创建时间升序。前 `MAX_TODAY` 条进 `today`，超出的条数是 `moreTodayCount`。
3. 截止时间在今天之后的其余待办，只计数，进 `laterCount`。

- [ ] **Step 1: 写失败的测试**（`now = at("2026-11-17T13:20")`）

```kotlin
// BoardComposerTest
@Test fun emptyWhenNoOpenTasks()            // 全部已完成或列表为空 -> BoardState(null, emptyList(), 0, 0)
@Test fun doingTaskIsNext()                 // 一个进行中(截止周五) + 一个今天截止未开始 -> next 是进行中的那个，today 含另一个
@Test fun mostRecentlyStartedDoingWins()    // 两个进行中 -> next 是 startedAt 较晚的
@Test fun earliestDueIsNextWhenNothingDoing()
@Test fun overdueSortsFirstAndIsFlagged()   // 昨天截止的排在今天截止的前面，overdue = true，dueText = "已过期 ..."
@Test fun undatedFallsBackToOldestCreated() // 都没有截止时间 -> next 是 createdAt 最早的
@Test fun todayListIsDatedThenUndated()     // 顺序：今天 18:00、今天 23:59、无截止(早创建)、无截止(晚创建)
@Test fun capsTodayAtFourAndCountsRest()    // next 之外有 6 条今天的 -> today.size == 4，moreTodayCount == 2
@Test fun laterTasksOnlyCounted()           // 明天和周五截止的各一条（且不是 next）-> laterCount == 2，不在 today 里
@Test fun itemCarriesEstimateAndStatus()    // estimateMinutes = 120 -> estimateText == "约2h"；未开始 -> status == TODO
@Test fun midnightRolloverMakesYesterdayOverdue()  // 同一批待办，now 换成 at("2026-11-18T00:01")，原“今天 23:59”的那条 overdue == true 且成为 next

// StatusTextBuilderTest
@Test fun emptyState() = assertEquals(
    StatusText("现在没有待办", "想到什么就记一句", emptyList()),
    StatusTextBuilder.from(BoardState(null, emptyList(), 0, 0)))
@Test fun nextWithDetails()   // next = (交实验报告, "今天 16:00 截止", "约2h", TODO)；today = [(填问卷, "今天 18:00 截止"), (交班费, 无截止)]；more 0
    // title == "下一件：交实验报告"
    // text  == "今天 16:00 截止 · 约2h · 未开始｜今天还有 2 件"
    // lines == ["· 填问卷 · 今天 18:00 截止", "· 交班费"]
@Test fun doingLabelAndNoRemainder()  // status DOING、today 为空、dueText 和 estimateText 都为 null -> text == "进行中"
@Test fun remainderCountsOverflow()   // today 4 条、moreTodayCount 2 -> text 以 "｜今天还有 6 件" 结尾
```

- [ ] **Step 2: 跑测试确认失败**
- [ ] **Step 3: 实现。** `text` 由非空的 `dueText`、`estimateText`、状态词（`未开始`/`进行中`）用 ` · ` 连接；今天其余条数（`today.size + moreTodayCount`）大于 0 时再接 `｜今天还有 N 件`。`lines` 按 `today` 的顺序一条一行：`· 标题`，有 `dueText` 时接 ` · dueText`。
- [ ] **Step 4: 跑测试确认通过**
- [ ] **Step 5: Commit** — `feat: board composition rules and status text`

---

### Task 5: 本地存储

**Files:**
- Create: `data/{TaskEntity.kt,TaskDao.kt,DubanDb.kt,TaskStore.kt,TaskRepository.kt}`
- Modify: `AppGraph.kt`
- Test: `data/TaskMappingTest.kt`

**Interfaces:**
- Consumes: `Task`、`TaskSource`、`TaskTitle`（Task 3）
- Produces:

```kotlin
@Entity(tableName = "tasks") data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String, val note: String,
    val dueAt: Long?, val estimateMinutes: Int?, val startedAt: Long?, val completedAt: Long?,
    val source: String, val createdAt: Long)                    // 时间为 epoch 毫秒；source 存枚举名
fun TaskEntity.toDomain(): Task
fun Task.toEntity(): TaskEntity

interface TaskStore {
    fun observeAll(): Flow<List<Task>>
    suspend fun add(title: String, dueAt: Instant?, estimateMinutes: Int? = null, note: String = "", source: TaskSource = TaskSource.MANUAL): Long?   // 标题规范化后为空则返回 null、不入库
    suspend fun update(task: Task)
    suspend fun start(id: Long)
    suspend fun complete(id: Long)
    suspend fun reopen(id: Long)       // 清空 completedAt
    suspend fun delete(id: Long)
}
class TaskRepository(dao: TaskDao, clock: () -> Instant = Instant::now) : TaskStore
// AppGraph 增加：val tasks: TaskStore
```

- [ ] **Step 1: 写失败的测试**

```kotlin
@Test fun roundTripKeepsAllFields()   // 所有可空字段都有值的 Task -> toEntity().toDomain() 与原值相等（时间精确到毫秒）
@Test fun roundTripKeepsNulls()       // 可空字段全为 null 时同样相等
@Test fun unknownSourceFallsBackToManual()  // entity.source = "SOMETHING_NEW" -> TaskSource.MANUAL
```

- [ ] **Step 2: 跑测试确认失败**
- [ ] **Step 3: 实现映射、DAO、数据库（版本 1，文件名 `duban.db`，`exportSchema = false`）、仓库，并接入 `AppGraph`。** `update` 也要经过 `TaskTitle.normalize`，规范化后为空则不改标题。
- [ ] **Step 4: 跑测试确认通过；`build.cmd assembleDebug` 通过**（确认 KSP 生成了 Room 代码）
- [ ] **Step 5: Commit** — `feat: local task storage with Room`

---

### Task 6: 首页、记一句、编辑

**Files:**
- Create: `core/HomeSectioner.kt`、`ui/{App.kt,HomeScreen.kt,HomeViewModel.kt,TaskEditScreen.kt,Theme.kt}`
- Modify: `MainActivity.kt`（调试页移走，改为承载 `App`；调试页的内容留给 Task 8 的设置和权限页）
- Test: `core/HomeSectionerTest.kt`

**Interfaces:**
- Consumes: `TaskStore`（Task 5）、`QuickDue`、`DueText`（Task 3）
- Produces:

```kotlin
data class HomeSections(val doing: List<Task>, val today: List<Task>, val later: List<Task>, val undated: List<Task>, val done: List<Task>)
object HomeSectioner { fun section(tasks: List<Task>, now: Instant, zone: ZoneId): HomeSections }

class HomeViewModel(store: TaskStore, clock: () -> Instant, zone: ZoneId) : ViewModel() {
    val sections: StateFlow<HomeSections>
    fun quickAdd(raw: String, choice: QuickDueChoice, customDue: Instant? = null)   // customDue 非空时优先
    fun start(id: Long); fun complete(id: Long); fun reopen(id: Long); fun delete(id: Long)
}
```

分组规则：`doing` = 进行中，按开始时间新到旧；`today` = 未开始且截止不晚于今天（含过期），按截止升序；`later` = 未开始且截止在今天之后，按截止升序；`undated` = 未开始且无截止，按创建新到旧；`done` = 已完成，按完成时间新到旧，最多 50 条。

- [ ] **Step 1: 写失败的测试** — `HomeSectionerTest`：每个分组一条用例验证归属和排序；一条用例验证过期的未开始待办进 `today`；一条验证 `done` 截到 50 条。
- [ ] **Step 2: 跑测试确认失败**
- [ ] **Step 3: 实现 `HomeSectioner`，跑测试确认通过。**
- [ ] **Step 4: 实现界面**
  - 首页：按上面五组显示，空组不显示标题，`done` 默认折叠。每条显示标题、`DueText` 文案（过期标红）、预估用时。每条有“开始”或“完成”按钮；已完成的可“恢复”。全空时显示“还没有待办。在下面记一句。”
  - 底部常驻一个输入框，占位文字“记一句，比如：交实验报告”，旁边四个截止选项：不设、今天、明天、本周日，另有“选时间”打开系统日期时间选择器。回车或点发送即添加，添加后清空输入框并保留键盘。空白输入不添加、不报错。
  - 点一条进入编辑页：标题、备注、截止时间（可清除）、预估用时（15 分钟、30 分钟、1 小时、2 小时、半天、自定义分钟数、不设）、删除（二次确认）。
  - 右上角入口进入设置（Task 8 实现，本任务先放占位页）。
- [ ] **Step 5: 构建** — `build.cmd assembleDebug testDebugUnitTest` 通过。
- [ ] **Step 6: 真机冒烟**（设备可用时）：加三条不同截止的待办，开始一条，完成一条，杀掉应用重开，数据还在、分组正确。设备不可用时把这几步写进 `docs/device-checks/m1.md` 的待验证清单。
- [ ] **Step 7: Commit** — `feat: home list, quick add and task editing`

---

### Task 7: 看板和通知接上真实数据

前置：检查点 A 的闸门已通过。

**Files:**
- Create: `board/LockBoardScreen.kt`
- Modify: `board/{LockBoardActivity.kt,BoardService.kt}`

**Interfaces:**
- Consumes: `TaskStore.observeAll()`（Task 5）、`BoardComposer.compose`、`StatusTextBuilder.from`（Task 4）、`StatusNotification.build`（Task 2）

- [ ] **Step 1: `LockBoardScreen`** — 按规格 5.3 的层级渲染 `BoardState`：
  - 顶部：时间（大）和“周几 M月d日”。
  - “下一件”：标题用最大字号，最多两行，超出省略；下一行是截止文案、预估、状态；过期时文案用警示色。右侧一个按钮：未开始显示“开始”，进行中显示“完成”。
  - “今天”：每条一行，标题单行省略，右侧小字截止文案；`moreTodayCount > 0` 时末尾一行“还有 N 件”。
  - 底部：`laterCount > 0` 时一行“之后还有 N 件”。
  - `next == null` 时中间显示“现在没有待办”。
  - 点“开始”“完成”直接写库，不要求解锁，不关闭看板。
- [ ] **Step 2: `LockBoardActivity` 订阅数据** — 收集 `observeAll()`，并且每分钟重新计算一次（让“已过期 N 分钟”和跨午夜能更新）。
- [ ] **Step 3: `BoardService` 用真实内容更新通知** — 收集 `observeAll()`，经 `BoardComposer` 和 `StatusTextBuilder` 得到文字，内容变化时才 `notify`。另外每 15 分钟重算一次，让通知里的过期文案不至于太旧。
- [ ] **Step 4: 构建** — `build.cmd assembleDebug testDebugUnitTest` 通过。
- [ ] **Step 5: 真机验证**（记入 `docs/device-checks/m1.md`）：
  - 有待办时锁屏看板和通知内容与首页一致。
  - 在看板上点“开始”再点“完成”，解锁后首页状态一致。
  - 加一条 200 字的标题：看板和通知都单行/两行省略，布局不乱。
  - 把所有待办完成：看板显示“现在没有待办”，通知显示空状态文案。
- [ ] **Step 6: Commit** — `feat: live lock board and status notification`

---

### Task 8: 权限引导、设置、诊断、开机自启

**Files:**
- Create: `permission/{PermissionChecker.kt,PermissionGuideScreen.kt}`、`ui/{SettingsScreen.kt,DiagScreen.kt}`、`board/BootReceiver.kt`
- Modify: `AndroidManifest.xml`、`ui/App.kt`、`MainActivity.kt`

**Interfaces:**
- Consumes: `Prefs`、`DiagLog`、`BoardService.start`（Task 2）
- Produces:

```kotlin
enum class PermissionId { NOTIFICATIONS, OVERLAY, BATTERY, HONOR_STARTUP, LOCK_NOTIF_CONTENT }
data class PermissionItem(val id: PermissionId, val title: String, val why: String, val howTo: String, val granted: Boolean, val selfReported: Boolean)
class PermissionChecker(context: Context, prefs: Prefs) { fun items(): List<PermissionItem>; fun open(id: PermissionId, activity: Activity) }
```

- [ ] **Step 1: 权限页。** 五项，每项显示标题、为什么需要、怎么开、当前状态、一个“去开启”按钮。从设置页返回时（`onResume`）刷新状态。

| 项 | 状态来源 | “去开启”做什么 |
|---|---|---|
| 通知 | `areNotificationsEnabled()` | 运行时申请 `POST_NOTIFICATIONS`；已被拒绝过则打开应用通知设置 |
| 显示在其他应用上层 | `Settings.canDrawOverlays` | `ACTION_MANAGE_OVERLAY_PERMISSION` |
| 不限制后台耗电 | `isIgnoringBatteryOptimizations` | `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` |
| 荣耀应用启动管理 | 无法检测，用户自己勾“我已设置”（`Prefs.honorStartupConfirmed`） | 打开本应用的系统详情页；说明文字：“设置 → 应用 → 应用启动管理 → 督办：关闭自动管理，打开允许自启动、允许关联启动、允许后台活动” |
| 锁屏显示通知内容 | 无法检测，用户自己勾（`Prefs.lockNotifConfirmed`） | 打开系统通知设置；说明文字：“设置 → 通知 → 锁屏通知，选显示所有通知内容” |

说明文字里的菜单名是荣耀系统的常见叫法，页面底部加一句“不同系统版本的菜单名称可能略有不同”。任何一个跳转意图打不开时退回到本应用的系统详情页，不能崩。

- [ ] **Step 2: 首次启动引导。** `Prefs.onboardingDone` 为 false 时先显示权限页，底部“先用着，以后再设”和“完成”都把它置为 true 并进入首页。
- [ ] **Step 3: 设置页。** 三项：锁屏看板开关（`Prefs.boardEnabled`，关掉后服务和通知保留、只是不再拉起看板）、进入权限页、进入诊断日志。
- [ ] **Step 4: 诊断页。** 倒序列出 `DiagLog.readAll()`，顶部“复制全部”“分享”“清空”三个按钮。
- [ ] **Step 5: `BootReceiver`。** 接收 `BOOT_COMPLETED`，调用 `BoardService.start`，并写诊断日志 `[boot] 开机启动`。启动服务失败要捕获并记日志。
- [ ] **Step 6: 构建** — `build.cmd assembleDebug testDebugUnitTest` 通过。
- [ ] **Step 7: 真机验证**（记入 `docs/device-checks/m1.md`）：
  - 全新安装后先看到权限页；每项开完返回，状态变为已开。
  - 收回“显示在其他应用上层”：应用不崩；息屏亮屏没有看板；通知还在；诊断日志里有 `息屏 -> SKIP_NO_OVERLAY_PERMISSION`；权限页显示未开。
  - 关掉看板开关：息屏亮屏没有看板，日志里有 `SKIP_DISABLED`。
  - 重启手机，不打开应用：通知自己出现，日志里有 `开机启动`。
- [ ] **Step 8: Commit** — `feat: permission guide, settings, diagnostics and boot start`

---

### 检查点 B：M1 验收（需要用户）

- [ ] 跑一遍 `build.cmd clean assembleDebug testDebugUnitTest`，确认全绿，装到真机。
- [ ] 请用户正常用两到三天，回报：
  - 检查点 A 的 9 项在最终版本上是否仍然成立（重点是第 2、5、8 项）。
  - 每天早上锁屏上是否还有看板和通知；把诊断日志发回。
  - 看板的信息层级和字号是否合适，有没有想调整的。
- [ ] 把结果记入 `docs/device-checks/m1.md`。服务在夜里被杀的话，把补救办法（比如定时拉起）作为一个新任务追加到本计划末尾，做完再验收。
- [ ] 全部通过后打标签 `m1`，然后开始写 M2 的计划。
