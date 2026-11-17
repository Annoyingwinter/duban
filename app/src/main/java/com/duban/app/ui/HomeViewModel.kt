package com.duban.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duban.app.core.HomeSectioner
import com.duban.app.core.HomeSections
import com.duban.app.core.QuickDue
import com.duban.app.core.QuickDueChoice
import com.duban.app.core.Task
import com.duban.app.data.TaskStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

class HomeViewModel(
    private val store: TaskStore,
    private val clock: () -> Instant = Instant::now,
    val zone: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {

    /** Re-sections once a minute so tasks move to "overdue" and across midnight without user action. */
    private val minuteTicker = flow {
        while (true) {
            emit(clock())
            delay(60_000)
        }
    }

    data class HomeState(val sections: HomeSections, val now: Instant)

    val state: StateFlow<HomeState> = combine(store.observeAll(), minuteTicker) { tasks, now ->
        HomeState(HomeSectioner.section(tasks, now, zone), now)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState(HomeSections.EMPTY, clock()))

    fun task(id: Long): Flow<Task?> = store.observeAll().map { tasks -> tasks.firstOrNull { it.id == id } }

    fun quickAdd(raw: String, choice: QuickDueChoice, customDue: Instant? = null) {
        viewModelScope.launch { store.add(raw, customDue ?: QuickDue.resolve(choice, clock(), zone)) }
    }

    fun save(task: Task) = viewModelScope.launch { store.update(task) }
    fun start(id: Long) = viewModelScope.launch { store.start(id) }
    fun complete(id: Long) = viewModelScope.launch { store.complete(id) }
    fun reopen(id: Long) = viewModelScope.launch { store.reopen(id) }
    fun delete(id: Long) = viewModelScope.launch { store.delete(id) }
}
