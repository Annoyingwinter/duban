package com.duban.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.duban.app.core.DueText
import com.duban.app.core.QuickDueChoice
import com.duban.app.core.ScheduleItem
import com.duban.app.core.Task
import com.duban.app.core.TaskSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val headerDateFormat = DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: HomeViewModel,
    onOpenTask: (Long) -> Unit,
    onOpenSchedule: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val sections = state.sections
    val pending by vm.pending.collectAsStateWithLifecycle()
    val refiningIds by vm.refiningIds.collectAsStateWithLifecycle()
    val palette = LocalPalette.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    var showDone by rememberSaveable { mutableStateOf(false) }
    var confirmClearDone by remember { mutableStateOf(false) }
    var confirmIgnoreAllPending by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        vm.addEvents.collect { event ->
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                when (event) {
                    HomeViewModel.AddEvent.Splitting ->
                        snackbarHostState.showSnackbar("内容比较长，正在拆成几件事…", duration = SnackbarDuration.Short)
                    is HomeViewModel.AddEvent.Split -> {
                        val result = snackbarHostState.showSnackbar(
                            message = "已拆成 ${event.ids.size} 条待办",
                            actionLabel = "撤销",
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed) vm.undoSplit(event.ids)
                    }
                }
            }
        }
    }
    val listState = rememberLazyListState()

    // Drag-and-drop state for open tasks ("待完成")
    var localOrderedTodo by remember { mutableStateOf<List<Task>?>(null) }
    var draggingId by remember { mutableStateOf<Long?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var fingerRootY by remember { mutableFloatStateOf(0f) }
    var listTopRootY by remember { mutableFloatStateOf(0f) }
    var listBottomRootY by remember { mutableFloatStateOf(0f) }

    val displayedTodo = localOrderedTodo ?: sections.todo

    // Clear optimistic order once Room emits updated list after drop.
    LaunchedEffect(sections.todo) {
        if (draggingId == null) {
            localOrderedTodo = null
        }
    }

    fun checkAndSwapIfCrossed() {
        val activeId = draggingId ?: return
        val currentList = localOrderedTodo ?: return
        val currentIndex = currentList.indexOfFirst { it.id == activeId }
        if (currentIndex < 0) return

        val openIds = currentList.asSequence().map { it.id }.toHashSet()
        val visible = listState.layoutInfo.visibleItemsInfo
        val currentInfo = visible.firstOrNull { it.key == activeId } ?: return
        val draggedCenterY = currentInfo.offset + dragOffsetY + currentInfo.size / 2f

        val targetInfo = visible.firstOrNull { info ->
            val keyId = info.key as? Long ?: return@firstOrNull false
            if (keyId == activeId || keyId !in openIds) return@firstOrNull false
            val targetIdx = currentList.indexOfFirst { it.id == keyId }
            if (targetIdx < 0) return@firstOrNull false
            val targetCenter = info.offset + info.size / 2f
            (targetIdx > currentIndex && draggedCenterY > targetCenter) ||
                (targetIdx < currentIndex && draggedCenterY < targetCenter)
        } ?: return

        val targetId = targetInfo.key as Long
        val targetIndex = currentList.indexOfFirst { it.id == targetId }
        if (targetIndex < 0 || targetIndex == currentIndex) return

        // Step one slot at a time toward targetIndex and adjust dragOffsetY by exact layout shift.
        val stepIndex = if (targetIndex > currentIndex) currentIndex + 1 else currentIndex - 1
        val stepTask = currentList[stepIndex]
        val stepInfo = visible.firstOrNull { it.key == stepTask.id } ?: targetInfo

        val layoutDelta = if (stepIndex > currentIndex) {
            (stepInfo.offset + stepInfo.size) - (currentInfo.offset + currentInfo.size)
        } else {
            stepInfo.offset - currentInfo.offset
        }

        val mutable = currentList.toMutableList()
        val moved = mutable.removeAt(currentIndex)
        mutable.add(stepIndex, moved)
        localOrderedTodo = mutable
        dragOffsetY -= layoutDelta.toFloat()
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    // Auto-scroll when dragging near the top or bottom edge of the viewport.
    val edgeThresholdPx = with(density) { 68.dp.toPx() }
    val maxAutoScrollPx = with(density) { 12.dp.toPx() }
    LaunchedEffect(draggingId) {
        if (draggingId == null) return@LaunchedEffect
        while (draggingId != null) {
            val scrollDelta = when {
                listBottomRootY > listTopRootY && fingerRootY < listTopRootY + edgeThresholdPx && listState.canScrollBackward -> {
                    val ratio = ((listTopRootY + edgeThresholdPx - fingerRootY) / edgeThresholdPx).coerceIn(0.15f, 1f)
                    -maxAutoScrollPx * ratio
                }
                listBottomRootY > listTopRootY && fingerRootY > listBottomRootY - edgeThresholdPx && listState.canScrollForward -> {
                    val ratio = ((fingerRootY - (listBottomRootY - edgeThresholdPx)) / edgeThresholdPx).coerceIn(0.15f, 1f)
                    maxAutoScrollPx * ratio
                }
                else -> 0f
            }
            if (scrollDelta != 0f) {
                val consumed = listState.scrollBy(scrollDelta)
                if (consumed != 0f) {
                    dragOffsetY += consumed
                    checkAndSwapIfCrossed()
                }
            }
            delay(16)
        }
    }

    fun onToggleTask(task: Task) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        if (task.isDone) {
            vm.reopen(task.id)
        } else {
            vm.complete(task.id)
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                val shortTitle = if (task.title.length > 14) task.title.take(14) + "…" else task.title
                val res = snackbarHostState.showSnackbar(
                    message = "已完成「$shortTitle」",
                    actionLabel = "设为待完成",
                    duration = SnackbarDuration.Short,
                )
                if (res == SnackbarResult.ActionPerformed) {
                    vm.reopen(task.id)
                }
            }
        }
    }

    val dateSubtitle = remember(state.now, vm.zone) {
        headerDateFormat.format(state.now.atZone(vm.zone))
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SealMark()
                        Column(Modifier.padding(start = 10.dp)) {
                            Text("督办", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                dateSubtitle,
                                fontSize = 11.sp,
                                lineHeight = 13.sp,
                                color = palette.inkSoft,
                            )
                        }
                    }
                },
                actions = {
                    TextButton(onClick = onOpenSchedule) { Text("课表") }
                    TextButton(onClick = onOpenSettings) { Text("设置") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = { QuickAddBar(vm) },
    ) { padding ->
        val hasBanner = state.classItem != null || state.examItem != null
        if (sections.isEmpty && pending.isEmpty() && !hasBanner) {
            EmptyHomeGuide(
                modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp),
                onOpenSchedule = onOpenSchedule,
                onOpenSettings = onOpenSettings,
            )
            return@Scaffold
        }

        // Two pages side by side: what is left to do, and what is done. Swipe or tap a tab to switch.
        val pagerState = rememberPagerState(pageCount = { 2 })
        Column(Modifier.fillMaxSize().padding(padding)) {
            HomeTabs(
                current = pagerState.currentPage,
                todoCount = displayedTodo.size,
                doneCount = sections.totalDoneCount,
                onSelect = { page -> scope.launch { pagerState.animateScrollToPage(page) } },
            )
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f),
                beyondViewportPageCount = 1,
                // While a task is being dragged to reorder, a sideways wobble must not flip the page.
                userScrollEnabled = draggingId == null,
            ) { page ->
                if (page == 1) {
                    DonePage(
                        done = sections.done,
                        total = sections.totalDoneCount,
                        now = state.now,
                        zone = vm.zone,
                        onToggle = { onToggleTask(it) },
                        onOpen = { onOpenTask(it.id) },
                        onClear = { confirmClearDone = true },
                    )
                    return@HorizontalPager
                }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    val bounds = coords.boundsInRoot()
                    listTopRootY = bounds.top
                    listBottomRootY = bounds.bottom
                },
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            if (hasBanner) {
                item(key = "schedule-banner") {
                    ScheduleBannerCard(
                        classItem = state.classItem,
                        examItem = state.examItem,
                        onClick = onOpenSchedule,
                    )
                }
            }

            if (pending.isNotEmpty()) {
                item(key = "header-pending") {
                    SectionLabel(
                        text = "待确认 ${pending.size}",
                        modifier = Modifier.padding(top = 4.dp),
                        trailing = if (pending.size >= 2) {
                            {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        "全部确认",
                                        color = palette.seal,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable { vm.acceptAllPending(pending.map { it.id }) }
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                    Text(
                                        "全部忽略",
                                        color = palette.inkSoft,
                                        fontSize = 12.sp,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable { confirmIgnoreAllPending = true }
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        } else null,
                    )
                }
                items(pending, key = { "p${it.id}" }) { item ->
                    PendingCard(item, state.now, vm.zone, vm)
                }
            }

            if (displayedTodo.isNotEmpty()) {
                item(key = "header-todo") {
                    val countSummary = buildString {
                        append("待完成 ${displayedTodo.size}")
                        if (sections.overdueCount > 0) append(" · 逾期 ${sections.overdueCount}")
                        else if (sections.todayCount > 0) append(" · 今日 ${sections.todayCount}")
                    }
                    SectionLabel(
                        text = countSummary,
                        modifier = Modifier.padding(top = 6.dp),
                        trailing = if (displayedTodo.size >= 2 && !state.isSortedByDeadline) {
                            {
                                Text(
                                    "按截止排",
                                    color = palette.inkSoft,
                                    fontSize = 12.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .clickable {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            vm.sortByDeadline()
                                        }
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        } else if (displayedTodo.size >= 2) {
                            {
                                Text("拖动 ⋮⋮ 排序", color = palette.inkSoft, fontSize = 11.sp)
                            }
                        } else null,
                    )
                }

                itemsIndexed(displayedTodo, key = { _, task -> task.id }) { index, task ->
                    val isDragging = draggingId == task.id
                    val rowModifier = if (isDragging) {
                        Modifier
                            .zIndex(10f)
                            .graphicsLayer {
                                translationY = dragOffsetY
                                scaleX = 1.022f
                                scaleY = 1.022f
                                shadowElevation = 10.dp.toPx()
                            }
                    } else {
                        Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                    }

                    TaskRow(
                        task = task,
                        now = state.now,
                        zone = vm.zone,
                        isTopNext = index == 0 && displayedTodo.size > 1,
                        isRefining = task.id in refiningIds,
                        isDragging = isDragging,
                        canDrag = displayedTodo.size >= 2,
                        onToggle = { onToggleTask(task) },
                        onOpen = { if (draggingId == null) onOpenTask(task.id) },
                        onDragStart = { startRootY ->
                            localOrderedTodo = displayedTodo
                            draggingId = task.id
                            dragOffsetY = 0f
                            fingerRootY = startRootY
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDragByRoot = { currentRootY ->
                            val delta = currentRootY - fingerRootY
                            fingerRootY = currentRootY
                            dragOffsetY += delta
                            checkAndSwapIfCrossed()
                        },
                        onDragFinish = {
                            val finalIds = localOrderedTodo?.map { it.id }
                            val unchanged = finalIds == null || finalIds == sections.todo.map { it.id }
                            draggingId = null
                            dragOffsetY = 0f
                            if (unchanged) {
                                localOrderedTodo = null
                            } else {
                                vm.reorder(finalIds!!)
                                scope.launch {
                                    delay(600)
                                    if (draggingId == null) localOrderedTodo = null
                                }
                            }
                        },
                        modifier = rowModifier,
                    )
                }
            } else if (sections.done.isNotEmpty()) {
                item(key = "all-done-card") {
                    Column(
                        Modifier.fillMaxWidth().paperCard().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("待办都完成了", style = MaterialTheme.typography.titleMedium, color = palette.ink)
                        Text("有新安排在下方随手记一句；往左滑可以看已完成的事。", style = MaterialTheme.typography.bodySmall, color = palette.inkSoft)
                    }
                }
            }

        }
            }
        }
    }

    if (confirmClearDone) {
        AlertDialog(
            onDismissRequest = { confirmClearDone = false },
            title = { Text("清空全部已完成待办？") },
            text = { Text("共 ${sections.totalDoneCount} 件已完成待办将被永久删除，未完成的待办不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearDone = false
                    showDone = false
                    vm.clearCompleted()
                }) { Text("清空", color = palette.warn) }
            },
            dismissButton = { TextButton(onClick = { confirmClearDone = false }) { Text("取消") } },
        )
    }

    if (confirmIgnoreAllPending) {
        AlertDialog(
            onDismissRequest = { confirmIgnoreAllPending = false },
            title = { Text("忽略全部待确认卡片？") },
            text = { Text("当前 ${pending.size} 条待确认记录将全部标为忽略，不会加入待办。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmIgnoreAllPending = false
                    vm.ignoreAllPending(pending.map { it.id })
                }) { Text("全部忽略", color = palette.warn) }
            },
            dismissButton = { TextButton(onClick = { confirmIgnoreAllPending = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun EmptyHomeGuide(
    modifier: Modifier = Modifier,
    onOpenSchedule: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val palette = LocalPalette.current
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth().paperCard().padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SealMark("空", size = 24.dp)
                Text(
                    "现在没有待办",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 10.dp),
                )
            }
            Text(
                "· 在下方输入框随手记一句（如“周五下午交实验报告”），配置 AI 后会自动识别截止时间。\n" +
                    "· 从微信、QQ 或相册把通知/截图“分享 → 交给督办”，自动提取成待确认卡片。\n" +
                    "· 点左侧方框即可直接切换“待完成 / 已完成”，按住右侧 ⋮⋮ 可自由拖动顺序。",
                style = MaterialTheme.typography.bodySmall,
                color = palette.inkSoft,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                StampButton("导入课表与考试", onOpenSchedule, strong = false)
                StampButton("配置 AI 与采集", onOpenSettings, strong = false)
            }
        }
    }
}

@Composable
private fun ScheduleBannerCard(
    classItem: ScheduleItem?,
    examItem: ScheduleItem?,
    onClick: () -> Unit,
) {
    val palette = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .paperCard()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        classItem?.let { cls ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetaPill(if (cls.detail.startsWith("上课中")) "上课中" else "即将上课", if (cls.urgent) PillTone.ACCENT else PillTone.NEUTRAL)
                Text(cls.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(cls.detail, style = MaterialTheme.typography.bodySmall, color = if (cls.urgent) palette.seal else palette.inkSoft)
            }
        }
        examItem?.let { exam ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetaPill("考试", if (exam.urgent) PillTone.WARN else PillTone.NEUTRAL)
                Text(exam.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(exam.detail, style = MaterialTheme.typography.bodySmall, color = if (exam.urgent) palette.warn else palette.inkSoft)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskRow(
    task: Task,
    now: Instant,
    zone: ZoneId,
    isTopNext: Boolean,
    isRefining: Boolean,
    isDragging: Boolean,
    canDrag: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onDragStart: (Float) -> Unit = {},
    onDragByRoot: (Float) -> Unit = {},
    onDragFinish: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val done = task.isDone
    val overdue = !done && task.dueAt != null && !task.dueAt.isAfter(now)
    val startOfTomorrow = remember(now, zone) {
        now.atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant()
    }
    val dueToday = !done && !overdue && task.dueAt != null && task.dueAt < startOfTomorrow

    val dueLabel = task.dueAt?.takeIf { !done }?.let { DueText.format(it, now, zone) }
    val estimateLabel = task.estimateMinutes?.takeIf { !done }?.let(DueText::estimate)
    val sourceLabel = when (task.source) {
        TaskSource.WECHAT -> "微信"
        TaskSource.QQ -> "QQ"
        TaskSource.APP -> "通知"
        TaskSource.SHARE -> "分享"
        TaskSource.COURSE -> "课程"
        TaskSource.EXAM -> "考试"
        TaskSource.MANUAL -> null
    }
    val notePreview = remember(task.note, done) {
        if (done || task.note.isBlank()) null
        else task.note.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("来自 ") }
            .firstOrNull()
    }

    var handleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    Box(
        modifier
            .fillMaxWidth()
            .paperCard(highlighted = isDragging)
            .clickable(onClick = onOpen),
    ) {
        Row(
            Modifier.padding(
                start = 8.dp,
                end = if (!done && canDrag) 4.dp else 12.dp,
                top = 10.dp,
                bottom = 10.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SealCheckbox(
                checked = done,
                overdue = overdue,
                onToggle = onToggle,
            )

            Column(
                Modifier.weight(1f).padding(start = 4.dp, end = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (done) palette.inkSoft else palette.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                )

                if (notePreview != null) {
                    Text(
                        text = notePreview,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.inkSoft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val hasTags = (!done && (isTopNext || isRefining || dueLabel != null || estimateLabel != null || sourceLabel != null))
                if (hasTags) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (isTopNext) {
                            MetaPill("首选", PillTone.ACCENT)
                        }
                        if (isRefining) {
                            MetaPill("AI 识别中…", PillTone.ACCENT)
                        }
                        if (dueLabel != null) {
                            val tone = when {
                                overdue -> PillTone.WARN
                                dueToday -> PillTone.ACCENT
                                else -> PillTone.NEUTRAL
                            }
                            MetaPill(dueLabel, tone)
                        }
                        if (estimateLabel != null) {
                            MetaPill(estimateLabel, PillTone.NEUTRAL)
                        }
                        if (sourceLabel != null) {
                            MetaPill(sourceLabel, PillTone.NEUTRAL)
                        }
                    }
                }
            }

            if (done) {
                Text(
                    "待完成",
                    color = palette.inkSoft,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClick = onToggle)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            } else if (canDrag) {
                Box(
                    Modifier
                        .onGloballyPositioned { handleCoords = it }
                        .pointerInput(task.id) {
                            detectDragGestures(
                                onDragStart = { localOffset ->
                                    val rootY = handleCoords?.localToRoot(localOffset)?.y ?: localOffset.y
                                    onDragStart(rootY)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val coords = handleCoords
                                    if (coords != null && coords.isAttached) {
                                        onDragByRoot(coords.localToRoot(change.position).y)
                                    }
                                },
                                onDragEnd = onDragFinish,
                                onDragCancel = onDragFinish,
                            )
                        }
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    DragGrip(active = isDragging)
                }
            }
        }
    }
}

private val customDueFormat = DateTimeFormatter.ofPattern("M月d日 HH:mm")

@Composable
private fun QuickAddBar(vm: HomeViewModel) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val haptics = LocalHapticFeedback.current
    var text by rememberSaveable { mutableStateOf("") }
    var choice by rememberSaveable { mutableStateOf(QuickDueChoice.NONE) }
    var customMillis by rememberSaveable { mutableStateOf<Long?>(null) }

    val canSubmit = text.isNotBlank()

    fun submit() {
        if (!canSubmit) return
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        vm.quickAdd(text, choice, customMillis?.let(Instant::ofEpochMilli))
        text = ""
        choice = QuickDueChoice.NONE
        customMillis = null
    }

    Surface(color = palette.card) {
        Column {
            HorizontalDivider(color = palette.rule.copy(alpha = 0.55f))
            Column(Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("截止：", style = MaterialTheme.typography.bodySmall, color = palette.inkSoft)
                    listOf(
                        QuickDueChoice.NONE to "不设",
                        QuickDueChoice.TODAY to "今天",
                        QuickDueChoice.TOMORROW to "明天",
                        QuickDueChoice.THIS_SUNDAY to "本周日",
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = customMillis == null && choice == value,
                            onClick = { choice = value; customMillis = null },
                            label = { Text(label, fontSize = 12.sp) },
                        )
                    }
                    FilterChip(
                        selected = customMillis != null,
                        onClick = {
                            pickDateTime(context, customMillis?.let(Instant::ofEpochMilli)) {
                                customMillis = it.toEpochMilli()
                            }
                        },
                        label = {
                            val picked = customMillis?.let {
                                customDueFormat.format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()))
                            }
                            Text(picked ?: "选时间", fontSize = 12.sp)
                        },
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("记一句，如：周五前交实验报告", fontSize = 14.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submit() }),
                    )
                    StampButton(
                        text = "记下",
                        onClick = ::submit,
                        modifier = Modifier.padding(start = 10.dp),
                        filled = canSubmit,
                        enabled = canSubmit,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeTabs(current: Int, todoCount: Int, doneCount: Int, onSelect: (Int) -> Unit) {
    val palette = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
        listOf("待完成 $todoCount", "已完成 $doneCount").forEachIndexed { index, label ->
            val active = index == current
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onSelect(index) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    label,
                    fontSize = 15.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) palette.seal else palette.inkSoft,
                )
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .size(width = 36.dp, height = 3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (active) palette.seal else androidx.compose.ui.graphics.Color.Transparent),
                )
            }
        }
    }
}

@Composable
private fun DonePage(
    done: List<Task>,
    total: Int,
    now: Instant,
    zone: ZoneId,
    onToggle: (Task) -> Unit,
    onOpen: (Task) -> Unit,
    onClear: () -> Unit,
) {
    val palette = LocalPalette.current
    if (done.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("还没有完成的事。在左边勾掉一件，它就会出现在这里。", color = palette.inkSoft, fontSize = 14.sp)
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        item(key = "done-header") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (total > done.size) "最近完成的 ${done.size} 件（共 $total 件）" else "已完成 $total 件",
                    color = palette.inkSoft,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onClear) { Text("清空已完成", color = palette.warn, fontSize = 13.sp) }
            }
        }
        items(done, key = { it.id }) { task ->
            TaskRow(
                task = task,
                now = now,
                zone = zone,
                isTopNext = false,
                isRefining = false,
                isDragging = false,
                canDrag = false,
                onToggle = { onToggle(task) },
                onOpen = { onOpen(task) },
                modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
            )
        }
    }
}
