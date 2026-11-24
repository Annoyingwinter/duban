package com.duban.app.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.duban.app.core.ImportDraft
import com.duban.app.graph
import com.duban.app.permission.PermissionGuideScreen
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

private const val HOME = "home"
private const val SETTINGS = "settings"
private const val PERMISSIONS = "permissions"
private const val ONBOARDING = "onboarding"
private const val DIAG = "diag"
private const val AI = "ai"
private const val SCHEDULE = "schedule"
private const val JWGL = "jwgl"
private const val REVIEW = "review"
private const val EDIT_PREFIX = "edit:"

/** A handful of screens and a shallow back stack: a string route is enough. */
@Composable
fun App() {
    val context = LocalContext.current
    val graph = context.graph
    val vm: HomeViewModel = viewModel {
        HomeViewModel(
            store = graph.tasks,
            pendingStore = graph.pending,
            capture = graph.capture,
            hasApiKey = { graph.secrets.apiKey != null },
            scheduleSnapshots = graph.scheduleSnapshots,
        )
    }
    val prefs = context.graph.prefs
    var route by rememberSaveable { mutableStateOf(if (prefs.onboardingDone) HOME else ONBOARDING) }
    var scheduleParent by rememberSaveable { mutableStateOf(HOME) }
    // The draft is short-lived: it only lives between reading a page and confirming it.
    var draft by remember { mutableStateOf<ImportDraft?>(null) }
    BackHandler(enabled = route != HOME) { route = HOME }

    when {
        route == ONBOARDING -> PermissionGuideScreen(onboarding = true, onClose = {
            prefs.onboardingDone = true
            route = HOME
        })
        route == SETTINGS -> SettingsScreen(
            onBack = { route = HOME },
            onOpenPermissions = { route = PERMISSIONS },
            onOpenDiag = { route = DIAG },
            onOpenAi = { route = AI },
            onOpenSchedule = { scheduleParent = SETTINGS; route = SCHEDULE },
        )
        route == SCHEDULE -> ScheduleScreen(
            onBack = { route = scheduleParent },
            onOpenJwgl = { route = JWGL },
            onDraft = { draft = it; route = REVIEW },
        )
        route == JWGL -> JwglScreen(onBack = { route = SCHEDULE }, onDraft = { draft = it; route = REVIEW })
        route == REVIEW && draft != null -> ImportReviewScreen(
            draft = draft!!,
            onDone = { draft = null; route = SCHEDULE },
            onCancel = { draft = null; route = SCHEDULE },
        )
        route == AI -> AiSettingsScreen(onBack = { route = SETTINGS })
        route == PERMISSIONS -> PermissionGuideScreen(onboarding = false, onClose = { route = SETTINGS })
        route == DIAG -> DiagScreen(onBack = { route = SETTINGS })
        route.startsWith(EDIT_PREFIX) -> {
            val id = route.removePrefix(EDIT_PREFIX).toLongOrNull()
            if (id == null) {
                route = HOME
            } else {
                TaskEditScreen(
                    vm = vm,
                    taskId = id,
                    onDone = { route = HOME },
                )
            }
        }
        else -> HomeScreen(
            vm = vm,
            onOpenTask = { route = EDIT_PREFIX + it },
            onOpenSchedule = { scheduleParent = HOME; route = SCHEDULE },
            onOpenSettings = { route = SETTINGS },
        )
    }
}

/** System date picker followed by the time picker. Cancelling either one picks nothing. */
fun pickDateTime(context: Context, initial: Instant?, zone: ZoneId = ZoneId.systemDefault(), onPicked: (Instant) -> Unit) {
    val start = initial?.atZone(zone)?.toLocalDateTime() ?: LocalDateTime.now(zone).withHour(23).withMinute(59)
    DatePickerDialog(context, { _, year, month, day ->
        TimePickerDialog(context, { _, hour, minute ->
            onPicked(LocalDateTime.of(year, month + 1, day, hour, minute).atZone(zone).toInstant())
        }, start.hour, start.minute, true).show()
    }, start.year, start.monthValue - 1, start.dayOfMonth).show()
}
