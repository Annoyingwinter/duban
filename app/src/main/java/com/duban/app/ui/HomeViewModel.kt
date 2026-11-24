package com.duban.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duban.app.capture.CaptureRunner
import com.duban.app.core.HomeSectioner
import com.duban.app.core.HomeSections
import com.duban.app.core.QuickDue
import com.duban.app.core.QuickDueChoice
import com.duban.app.core.ScheduleBoard
import com.duban.app.core.ScheduleItem
import com.duban.app.core.ScheduleSnapshot
import com.duban.app.core.Task
import com.duban.app.core.TaskOrder
import com.duban.app.data.PendingItem
import com.duban.app.data.PendingStore
import com.duban.app.data.TaskStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

class HomeViewModel(
    private val store: TaskStore,
    private val pendingStore: PendingStore,
    private val capture: CaptureRunner,
    private val hasApiKey: () -> Boolean,
    scheduleSnapshots: Flow<ScheduleSnapshot> = flowOf(ScheduleSnapshot.EMPTY),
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

    data class HomeState(
        val sections: HomeSections,
        val now: Instant,
        val classItem: ScheduleItem? = null,
        val examItem: ScheduleItem? = null,
        val isSortedByDeadline: Boolean = true,
    )

    val state: StateFlow<HomeState> = combine(store.observeAll(), scheduleSnapshots, minuteTicker) { tasks, schedule, now ->
        val sections = HomeSectioner.section(tasks, now, zone)
        HomeState(
            sections = sections,
            now = now,
            classItem = ScheduleBoard.upcomingClass(schedule.occurrences(now, zone, days = 1), now, zone),
            examItem = ScheduleBoard.nearestExam(schedule.exams, now, zone),
            isSortedByDeadline = TaskOrder.isSortedByDeadline(sections.todo),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState(HomeSections.EMPTY, clock()))

    val refiningIds: StateFlow<Set<Long>> = capture.refiningIds

    fun task(id: Long): Flow<Task?> = store.observeAll().map { tasks -> tasks.firstOrNull { it.id == id } }

    val pending: StateFlow<List<PendingItem>> =
        pendingStore.observePending().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Stored at once as typed; when a key is set the model then fills in what the sentence implies. */
    fun quickAdd(raw: String, choice: QuickDueChoice, customDue: Instant? = null) {
        viewModelScope.launch {
            val id = store.add(raw, customDue ?: QuickDue.resolve(choice, clock(), zone))
            if (id != null && hasApiKey()) capture.refine(id, raw)
        }
    }

    fun acceptPending(id: Long) = capture.accept(id)
    fun acceptEditedPending(id: Long, title: String, dueAt: Instant?) = capture.acceptEdited(id, title, dueAt)
    fun acceptAllPending(ids: List<Long>) = capture.acceptAll(ids)
    fun ignorePending(id: Long) = capture.ignore(id)
    fun ignoreAllPending(ids: List<Long>) = capture.ignoreAll(ids)
    fun editPending(id: Long, title: String, dueAt: Instant?) = viewModelScope.launch { pendingStore.edit(id, title, dueAt) }

    fun save(task: Task) = viewModelScope.launch { store.update(task) }
    fun complete(id: Long) = viewModelScope.launch { store.complete(id) }
    fun reopen(id: Long) = viewModelScope.launch { store.reopen(id) }
    fun toggleComplete(task: Task) = viewModelScope.launch {
        if (task.isDone) store.reopen(task.id) else store.complete(task.id)
    }

    fun reorder(orderedIds: List<Long>) = viewModelScope.launch {
        store.reorder(orderedIds)
    }

    fun sortByDeadline() {
        val sorted = state.value.sections.todo.sortedWith(TaskOrder.deadlineComparator).map { it.id }
        if (sorted.size >= 2) {
            viewModelScope.launch { store.reorder(sorted) }
        }
    }

    fun delete(id: Long) = viewModelScope.launch { store.delete(id) }
    fun clearCompleted() = viewModelScope.launch { store.clearCompleted() }
}
