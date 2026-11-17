package com.duban.app.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.duban.app.graph
import com.duban.app.permission.PermissionGuideScreen
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

@Composable
fun DubanTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    MaterialTheme(colorScheme = colors, content = content)
}

private const val HOME = "home"
private const val SETTINGS = "settings"
private const val PERMISSIONS = "permissions"
private const val ONBOARDING = "onboarding"
private const val DIAG = "diag"
private const val EDIT_PREFIX = "edit:"

/** A handful of screens and a shallow back stack: a string route is enough. */
@Composable
fun App() {
    val context = LocalContext.current
    val vm: HomeViewModel = viewModel { HomeViewModel(context.graph.tasks) }
    val prefs = context.graph.prefs
    var route by rememberSaveable { mutableStateOf(if (prefs.onboardingDone) HOME else ONBOARDING) }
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
        )
        route == PERMISSIONS -> PermissionGuideScreen(onboarding = false, onClose = { route = SETTINGS })
        route == DIAG -> DiagScreen(onBack = { route = SETTINGS })
        route.startsWith(EDIT_PREFIX) -> TaskEditScreen(
            vm = vm,
            taskId = route.removePrefix(EDIT_PREFIX).toLong(),
            onDone = { route = HOME },
        )
        else -> HomeScreen(
            vm = vm,
            onOpenTask = { route = EDIT_PREFIX + it },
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
