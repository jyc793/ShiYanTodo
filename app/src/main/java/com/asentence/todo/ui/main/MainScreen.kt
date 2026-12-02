package com.asentence.todo.ui.main

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.asentence.todo.R
import com.asentence.todo.data.local.TaskWithDetails
import com.asentence.todo.data.model.ExtractedLink
import com.asentence.todo.data.model.RepeatRule
import com.asentence.todo.data.prefs.AppSettings
import com.asentence.todo.data.repository.TaskSaveRequest
import com.asentence.todo.domain.parser.LocalMessageParser
import com.asentence.todo.domain.time.CountdownFormatter
import com.asentence.todo.domain.time.TaskTimeBucket
import com.asentence.todo.domain.time.UrgencyTier
import com.asentence.todo.ui.capture.TaskComposerSheet
import com.asentence.todo.ui.components.AnimatedAuroraOrb
import com.asentence.todo.ui.components.AuroraMood
import com.asentence.todo.ui.components.AuroraOverlayBackdrop
import com.asentence.todo.ui.components.AuroraShaderBackground
import com.asentence.todo.ui.components.DynamicGlassModal
import com.asentence.todo.ui.components.GlassCard
import com.asentence.todo.ui.components.GlassOptionPill
import com.asentence.todo.ui.components.GradientPillButton
import com.asentence.todo.ui.components.RawContentReaderDialog
import com.asentence.todo.ui.components.UnifiedGlassConfirmDialog
import com.asentence.todo.ui.components.auroraRimPhaseOffset
import com.asentence.todo.ui.components.buildClearCompletedConfirmRequest
import com.asentence.todo.ui.components.buildTaskCompleteConfirmRequest
import com.asentence.todo.ui.components.buildTaskDeleteConfirmRequest
import com.asentence.todo.ui.theme.LocalASentenceColors
import com.asentence.todo.ui.theme.bucketGradientColors
import com.asentence.todo.ui.theme.categoryGradientColors
import com.asentence.todo.ui.theme.urgencyGradientColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    uiState: MainUiState,
    parser: LocalMessageParser,
    undoEvents: Flow<MainUndoEvent>,
    onSelectCategory: (Long?) -> Unit,
    onOpenSettings: () -> Unit,
    onSaveTask: (TaskSaveRequest, () -> Unit) -> Unit,
    onSaveTasksBatch: (List<TaskSaveRequest>, () -> Unit) -> Unit,
    onCompleteTask: (Long) -> Unit,
    onRestoreTask: (Long) -> Unit,
    onDeleteTask: (Long) -> Unit,
    onSnoozeTask: (Long, Int) -> Unit,
    onSnoozeTomorrowMorning: (Long) -> Unit,
    onUndoEvent: (MainUndoEvent) -> Unit,
    onToggleStrongAlarm: (Long) -> Unit,
    onClearCompleted: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit = {},
    focusTaskId: Long? = null,
    focusTaskNonce: Int = 0,
) {
    val colors = LocalASentenceColors.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(undoEvents) {
        undoEvents.collectLatest { event ->
            snackbarHostState.currentSnackbarData?.dismiss()
            val dismissJob = launch {
                delay(5_000L)
                snackbarHostState.currentSnackbarData?.dismiss()
            }
            try {
                val result = snackbarHostState.showSnackbar(
                    message = event.message,
                    actionLabel = "撤销",
                    duration = SnackbarDuration.Indefinite,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    onUndoEvent(event)
                }
            } finally {
                dismissJob.cancel()
                snackbarHostState.currentSnackbarData?.dismiss()
            }
        }
    }

    var composerOpen by rememberSaveable { mutableStateOf(false) }
    var composerSessionNonce by remember { mutableIntStateOf(0) }
    var editingTaskId by rememberSaveable { mutableStateOf<Long?>(null) }
    val editingTask = remember(editingTaskId, uiState.activeTasks) {
        editingTaskId?.let { targetId -> uiState.activeTasks.firstOrNull { it.task.id == targetId } }
    }
    var expandedTaskId by rememberSaveable { mutableStateOf<Long?>(null) }
    var preTapExpandedTaskId by remember { mutableStateOf<Long?>(null) }
    var revealedSwipeTaskId by remember { mutableLongStateOf(-1L) }
    var readingTask by remember { mutableStateOf<TaskWithDetails?>(null) }
    var completedExpanded by rememberSaveable { mutableStateOf(false) }
    var pendingConfirm by remember { mutableStateOf<MainPendingConfirm?>(null) }
    var strongAlarmMissingItems by remember { mutableStateOf<List<String>?>(null) }

    LaunchedEffect(focusTaskNonce, focusTaskId) {
        if (focusTaskNonce > 0 && focusTaskId != null) {
            onSelectCategory(null)
            expandedTaskId = focusTaskId
        }
    }

    val activeList = uiState.filteredActiveTasks
    val bucketSections = remember(activeList, uiState.nowMillis) {
        CountdownFormatter.groupActiveTasksByBucket(activeList, uiState.nowMillis)
    }
    val nearestSummary = remember(activeList, uiState.nowMillis) {
        val first = activeList.firstOrNull() ?: return@remember null
        val cd = CountdownFormatter.format(
            targetMillis = first.task.targetTimeMillis,
            isDeadline = first.task.deadlineAtMillis != null,
            nowMillis = uiState.nowMillis,
        )
        "${activeList.size} 项 · ${cd.text}"
    }

    AuroraShaderBackground(mood = AuroraMood.AMBIENT) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Compact Top Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "拾言",
                            style = MaterialTheme.typography.headlineLarge,
                            color = colors.textPrimary,
                        )
                        if (nearestSummary != null) {
                            Text(
                                text = nearestSummary,
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val missingCount = uiState.permissionAudit?.missingCriticalCount ?: 0
                        if (missingCount > 0) {
                            Text(
                                text = "缺 $missingCount 项",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.criticalColor,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.criticalColor.copy(alpha = 0.16f))
                                    .border(1.dp, colors.criticalColor.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
                                    .clickable(onClick = onOpenSettings)
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }
                        IconButton(onClick = onOpenSettings, modifier = Modifier.size(38.dp)) {
                            Box {
                                Icon(
                                    painter = painterResource(R.drawable.ic_shield),
                                    contentDescription = "权限",
                                    tint = if (missingCount > 0) colors.criticalColor else colors.upcomingColor,
                                    modifier = Modifier.size(20.dp),
                                )
                                if (missingCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .align(Alignment.TopEnd)
                                            .clip(CircleShape)
                                            .background(colors.overdueColor),
                                    )
                                }
                            }
                        }
                        IconButton(onClick = onOpenSettings, modifier = Modifier.size(38.dp)) {
                            Icon(
                                painter = painterResource(R.drawable.ic_settings),
                                contentDescription = "设置",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                // Compact Category Filter Row
                val categoryCounts = remember(uiState.activeTasks) {
                    uiState.activeTasks.groupingBy { it.task.categoryId }.eachCount()
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GlassOptionPill(
                        text = "全部 ${uiState.activeTasks.size}",
                        selected = uiState.selectedCategoryId == null,
                        gradientColors = urgencyGradientColors(UrgencyTier.SOON, colors),
                        onClick = { onSelectCategory(null) },
                    )
                    uiState.categories.forEach { cat ->
                        val selected = uiState.selectedCategoryId == cat.id
                        val (c1, c2) = categoryGradientColors(cat.colorToken, colors.isDark)
                        val count = categoryCounts[cat.id] ?: 0
                        GlassOptionPill(
                            text = "${cat.name} $count",
                            selected = selected,
                            gradientColors = listOf(c1, c2),
                            onClick = { onSelectCategory(cat.id) },
                        )
                    }
                }

                if (activeList.isEmpty() && uiState.completedTasks.isEmpty()) {
                    // Wordless dynamic aurora orb empty state
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        AnimatedAuroraOrb()
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 92.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        if (activeList.isEmpty()) {
                            item(key = "empty_active_orb", contentType = "empty_orb") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 36.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    AnimatedAuroraOrb()
                                }
                            }
                        } else {
                            bucketSections.forEach { section ->
                                val sectionGradient = bucketGradientColors(section.bucket, colors)
                                item(key = "bucket_${section.bucket.name}", contentType = "bucket_header") {
                                    BucketSectionHeader(
                                        bucket = section.bucket,
                                        count = section.items.size,
                                        gradientColors = sectionGradient,
                                    )
                                }

                                itemsIndexed(
                                    items = section.items,
                                    key = { _, item -> item.task.id },
                                    contentType = { _, _ -> "task_row" },
                                ) { index, item ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .animateItem(
                                                placementSpec = spring(
                                                    dampingRatio = Spring.DampingRatioLowBouncy,
                                                    stiffness = Spring.StiffnessMediumLow,
                                                ),
                                            )
                                            .timelineSpineRail(
                                                bucket = section.bucket,
                                                gradientColors = sectionGradient,
                                                isDark = colors.isDark,
                                                isFirst = index == 0,
                                                isLast = index == section.items.lastIndex,
                                            )
                                            .padding(start = 16.dp),
                                    ) {
                                        SwipeableTaskRow(
                                            details = item,
                                            nowMillis = uiState.nowMillis,
                                            expanded = expandedTaskId == item.task.id,
                                            isTrayOpen = revealedSwipeTaskId == item.task.id,
                                            auroraRimEnabled = uiState.settings.auroraRimBorderEnabled,
                                            onTrayOpenChange = { open ->
                                                revealedSwipeTaskId = if (open) item.task.id else -1L
                                            },
                                            onToggleExpand = {
                                                preTapExpandedTaskId = expandedTaskId
                                                expandedTaskId = if (expandedTaskId == item.task.id) null else item.task.id
                                            },
                                            onDoubleOpenReader = {
                                                expandedTaskId = preTapExpandedTaskId
                                                revealedSwipeTaskId = -1L
                                                readingTask = item
                                            },
                                            onComplete = {
                                                revealedSwipeTaskId = -1L
                                                pendingConfirm = MainPendingConfirm.CompleteTask(item)
                                            },
                                            onSnooze = { mins -> onSnoozeTask(item.task.id, mins) },
                                            onSnoozeTomorrowMorning = { onSnoozeTomorrowMorning(item.task.id) },
                                            onToggleStrongAlarm = {
                                                val turningOn = !item.task.isStrongAlarm
                                                onToggleStrongAlarm(item.task.id)
                                                val missing = uiState.permissionAudit?.missingStrongAlarmRequirements.orEmpty()
                                                if (turningOn && missing.isNotEmpty()) {
                                                    strongAlarmMissingItems = missing
                                                }
                                            },
                                            onOpenReader = { readingTask = item },
                                            onEdit = {
                                                revealedSwipeTaskId = -1L
                                                editingTaskId = item.task.id
                                                composerSessionNonce += 1
                                                composerOpen = true
                                            },
                                            onDelete = {
                                                revealedSwipeTaskId = -1L
                                                pendingConfirm = MainPendingConfirm.DeleteTask(item)
                                            },
                                            onOpenLink = { url -> openExternalUrl(context, url) },
                                        )
                                    }
                                }
                            }
                        }

                        // Collapsible Completed Drawer
                        if (uiState.completedTasks.isNotEmpty()) {
                            item(key = "completed_header", contentType = "completed_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { completedExpanded = !completedExpanded }
                                        .padding(horizontal = 4.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_expand),
                                            contentDescription = null,
                                            tint = colors.textMuted,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .rotate(if (completedExpanded) 180f else 0f),
                                        )
                                        Text(
                                            text = "已完成 ${uiState.completedTasks.size}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colors.textMuted,
                                        )
                                    }
                                    if (completedExpanded) {
                                        TextButton(
                                            onClick = {
                                                pendingConfirm = MainPendingConfirm.ClearCompleted(uiState.completedTasks.size)
                                            },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        ) {
                                            Text("清空", color = colors.overdueColor)
                                        }
                                    }
                                }
                            }

                            if (completedExpanded) {
                                items(
                                    items = uiState.completedTasks,
                                    key = { "done_${it.task.id}" },
                                    contentType = { "completed_row" },
                                ) { doneItem ->
                                    CompletedTaskRow(
                                        details = doneItem,
                                        onRestore = { onRestoreTask(doneItem.task.id) },
                                        onDelete = { pendingConfirm = MainPendingConfirm.DeleteTask(doneItem) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 78.dp),
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = colors.glassSurfaceElevated,
                    contentColor = colors.textPrimary,
                    actionColor = colors.accentPrimary,
                    shape = RoundedCornerShape(16.dp),
                )
            }

            // Floating Multi-Gradient Action Button
            GradientPillButton(
                text = "记一句",
                iconRes = R.drawable.ic_add,
                gradient = Brush.linearGradient(colors.soonGradient),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                onClick = {
                    editingTaskId = null
                    composerSessionNonce += 1
                    composerOpen = true
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 18.dp, bottom = 16.dp),
            )
        }

        // In-window sheet overlay (zero Dialog handoff delay -> panel & IME rise together cleanly)
        BackHandler(enabled = composerOpen) {
            composerOpen = false
            editingTaskId = null
        }
        AnimatedVisibility(
            visible = composerOpen,
            enter = fadeIn(tween(130)),
            exit = fadeOut(tween(110)),
        ) {
            AuroraOverlayBackdrop(
                contentAlignment = Alignment.BottomCenter,
                onClickOutside = {
                    composerOpen = false
                    editingTaskId = null
                },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateEnterExit(
                                enter = slideInVertically(
                                    animationSpec = tween(170, easing = FastOutSlowInEasing),
                                    initialOffsetY = { it / 3 },
                                ),
                                exit = slideOutVertically(
                                    animationSpec = tween(130),
                                    targetOffsetY = { it / 3 },
                                ),
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            ),
                    ) {
                        key(composerSessionNonce, editingTaskId) {
                            TaskComposerSheet(
                                categories = uiState.categories,
                                settings = uiState.settings,
                                parser = parser,
                                initialText = null,
                                editingTask = editingTask,
                                permissionAudit = uiState.permissionAudit,
                                onOpenPermissionSettings = {
                                    composerOpen = false
                                    editingTaskId = null
                                    onOpenSettings()
                                },
                                onRequestClipboardPaste = {
                                    val cm = context.getSystemService(ClipboardManager::class.java)
                                    val clip = cm?.primaryClip
                                    if (clip != null && clip.itemCount > 0) {
                                        clip.getItemAt(0).coerceToText(context)?.toString()
                                    } else {
                                        null
                                    }
                                },
                                onUpdateSettings = onUpdateSettings,
                                onDismiss = {
                                    composerOpen = false
                                    editingTaskId = null
                                },
                                onSave = { req ->
                                    onSaveTask(req) {
                                        composerOpen = false
                                        editingTaskId = null
                                    }
                                },
                                onSaveBatch = { requests ->
                                    onSaveTasksBatch(requests) {
                                        composerOpen = false
                                        editingTaskId = null
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    readingTask?.let { target ->
        RawContentReaderDialog(
            title = target.task.title,
            initialText = target.task.rawContent.ifBlank { target.task.title },
            links = target.task.extractedLinks(),
            editable = false,
            onDismiss = { readingTask = null },
            onOpenLink = { url -> openExternalUrl(context, url) },
            onEditTask = if (target.task.status == com.asentence.todo.data.model.TaskStatus.ACTIVE) {
                {
                    readingTask = null
                    editingTaskId = target.task.id
                    composerSessionNonce += 1
                    composerOpen = true
                }
            } else {
                null
            },
        )
    }

    val missingAlarmDialogItems = strongAlarmMissingItems
    if (!missingAlarmDialogItems.isNullOrEmpty()) {
        DynamicGlassModal(
            onDismiss = { strongAlarmMissingItems = null },
            urgencyTier = UrgencyTier.CRITICAL,
        ) {
            Text(
                text = "缺少强闹钟权限",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary,
            )
            Text(
                text = missingAlarmDialogItems.joinToString("、"),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { strongAlarmMissingItems = null }) {
                    Text("关闭", color = colors.textMuted)
                }
                Spacer(Modifier.width(8.dp))
                GradientPillButton(
                    text = "去开启",
                    gradient = Brush.linearGradient(colors.criticalGradient),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    onClick = {
                        strongAlarmMissingItems = null
                        onOpenSettings()
                    },
                )
            }
        }
    }

    pendingConfirm?.let { confirm ->
        val confirmRequest = remember(confirm, uiState.nowMillis) {
            when (confirm) {
                is MainPendingConfirm.CompleteTask -> buildTaskCompleteConfirmRequest(confirm.details, uiState.nowMillis)
                is MainPendingConfirm.DeleteTask -> buildTaskDeleteConfirmRequest(confirm.details, uiState.nowMillis)
                is MainPendingConfirm.ClearCompleted -> buildClearCompletedConfirmRequest(confirm.count)
            }
        }
        UnifiedGlassConfirmDialog(
            request = confirmRequest,
            onDismiss = { pendingConfirm = null },
            onConfirm = {
                pendingConfirm = null
                when (confirm) {
                    is MainPendingConfirm.CompleteTask -> {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onCompleteTask(confirm.details.task.id)
                    }
                    is MainPendingConfirm.DeleteTask -> {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onDeleteTask(confirm.details.task.id)
                    }
                    is MainPendingConfirm.ClearCompleted -> onClearCompleted()
                }
            },
        )
    }
}

private sealed interface MainPendingConfirm {
    data class CompleteTask(val details: TaskWithDetails) : MainPendingConfirm
    data class DeleteTask(val details: TaskWithDetails) : MainPendingConfirm
    data class ClearCompleted(val count: Int) : MainPendingConfirm
}

@Composable
private fun BucketSectionHeader(
    bucket: TaskTimeBucket,
    count: Int,
    gradientColors: List<Color>,
) {
    val colors = LocalASentenceColors.current
    val lead = gradientColors.first()
    val tail = gradientColors.last()
    val isUnder1d = bucket == TaskTimeBucket.UNDER_1_DAY
    val isWithin3d = bucket == TaskTimeBucket.WITHIN_3_DAYS

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 1.dp, start = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(
                    if (colors.isDark) Color(0xCC0F172A) else Color(0xE6FFFFFF),
                )
                .border(
                    width = if (isUnder1d) 1.1.dp else 0.85.dp,
                    brush = Brush.linearGradient(
                        listOf(
                            lead.copy(alpha = if (isUnder1d) 0.72f else 0.45f),
                            tail.copy(alpha = if (isUnder1d) 0.55f else 0.30f),
                        ),
                    ),
                    shape = RoundedCornerShape(999.dp),
                )
                .padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(if (isUnder1d) 8.dp else 6.5.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(gradientColors)),
            )
            Text(
                text = bucket.title,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                ),
                color = lead,
            )
            Text(
                text = bucket.shortBadge,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = if (isUnder1d) Color.White else lead,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (isUnder1d) {
                            Brush.linearGradient(gradientColors)
                        } else {
                            Brush.linearGradient(listOf(lead.copy(alpha = 0.16f), tail.copy(alpha = 0.12f)))
                        },
                    )
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            )
            Text(
                text = "$count",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = colors.textMuted,
            )
        }

        val sectionTag = when (bucket) {
            TaskTimeBucket.UNDER_1_DAY -> "枝繁 · 含苞"
            TaskTimeBucket.WITHIN_3_DAYS -> "金秋 · 银杏"
            TaskTimeBucket.WITHIN_1_WEEK -> "翠竹 · 风铃"
            TaskTimeBucket.WITHIN_2_WEEKS -> "月夜 · 紫藤"
            else -> null
        }
        if (sectionTag != null) {
            Text(
                text = sectionTag,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = if (isUnder1d) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = (if (isUnder1d) gradientColors.getOrElse(1) { lead } else lead).copy(alpha = if (isUnder1d) 0.90f else 0.85f),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(lead.copy(alpha = if (colors.isDark) 0.15f else 0.10f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

private fun Modifier.timelineSpineRail(
    bucket: TaskTimeBucket,
    gradientColors: List<Color>,
    isDark: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
): Modifier = drawBehind {
    val axisX = 6.dp.toPx()
    val gapPx = 7.dp.toPx()
    val topY = if (isFirst) 6.dp.toPx() else 0f
    val bottomY = if (isLast) (size.height - 6.dp.toPx()).coerceAtLeast(topY) else size.height + gapPx
    val nodeY = 25.dp.toPx().coerceIn(topY, bottomY)

    val lead = gradientColors.first()
    val mid = gradientColors.getOrElse(1) { lead }
    val tail = gradientColors.last()

    val railBrush = Brush.verticalGradient(
        colors = listOf(lead, mid, tail.copy(alpha = if (isLast) 0.35f else 0.85f)),
        startY = topY,
        endY = bottomY,
    )

    when (bucket) {
        TaskTimeBucket.UNDER_1_DAY -> {
            drawLine(
                brush = railBrush,
                start = Offset(axisX, topY),
                end = Offset(axisX, bottomY),
                strokeWidth = 6.dp.toPx(),
                cap = StrokeCap.Round,
                alpha = if (isDark) 0.24f else 0.16f,
            )
            drawLine(
                brush = railBrush,
                start = Offset(axisX, topY),
                end = Offset(axisX, bottomY),
                strokeWidth = 2.6.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = mid.copy(alpha = 0.36f),
                radius = 6.dp.toPx(),
                center = Offset(axisX, nodeY),
            )
            drawCircle(
                color = lead,
                radius = 3.2.dp.toPx(),
                center = Offset(axisX, nodeY),
            )
        }
        TaskTimeBucket.WITHIN_3_DAYS -> {
            drawLine(
                brush = railBrush,
                start = Offset(axisX, topY),
                end = Offset(axisX, bottomY),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
            val d = 3.6.dp.toPx()
            val diamond = Path().apply {
                moveTo(axisX, nodeY - d)
                lineTo(axisX + d, nodeY)
                lineTo(axisX, nodeY + d)
                lineTo(axisX - d, nodeY)
                close()
            }
            drawPath(diamond, brush = Brush.linearGradient(gradientColors))
        }
        TaskTimeBucket.OVERDUE -> {
            drawLine(
                brush = railBrush,
                start = Offset(axisX, topY),
                end = Offset(axisX, bottomY),
                strokeWidth = 2.4.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawCircle(color = lead, radius = 3.2.dp.toPx(), center = Offset(axisX, nodeY))
        }
        TaskTimeBucket.WITHIN_1_WEEK -> {
            drawLine(
                brush = railBrush,
                start = Offset(axisX, topY),
                end = Offset(axisX, bottomY),
                strokeWidth = 1.6.dp.toPx(),
                cap = StrokeCap.Round,
                alpha = 0.78f,
            )
            drawCircle(color = lead, radius = 2.4.dp.toPx(), center = Offset(axisX, nodeY))
        }
        TaskTimeBucket.WITHIN_2_WEEKS -> {
            drawLine(
                color = lead.copy(alpha = 0.75f),
                start = Offset(axisX, topY),
                end = Offset(axisX, bottomY),
                strokeWidth = 1.6.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.5.dp.toPx())),
            )
            drawCircle(
                color = if (isDark) Color(0xFF0F172C) else Color(0xFFEFF5FE),
                radius = 3.2.dp.toPx(),
                center = Offset(axisX, nodeY),
            )
            drawCircle(
                color = lead,
                radius = 3.2.dp.toPx(),
                center = Offset(axisX, nodeY),
                style = Stroke(width = 1.4.dp.toPx()),
            )
        }
        TaskTimeBucket.WITHIN_1_MONTH -> {
            drawLine(
                color = lead.copy(alpha = 0.72f),
                start = Offset(axisX, topY),
                end = Offset(axisX, bottomY),
                strokeWidth = 2.2.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.5f, 6.5.dp.toPx())),
            )
            drawCircle(color = lead.copy(alpha = 0.9f), radius = 2.2.dp.toPx(), center = Offset(axisX, nodeY))
        }
        TaskTimeBucket.OVER_1_MONTH, TaskTimeBucket.UNSCHEDULED -> {
            drawLine(
                color = lead.copy(alpha = 0.35f),
                start = Offset(axisX, topY),
                end = Offset(axisX, bottomY),
                strokeWidth = 1.dp.toPx(),
            )
            drawCircle(color = lead.copy(alpha = 0.45f), radius = 1.8.dp.toPx(), center = Offset(axisX, nodeY))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SwipeableTaskRow(
    details: TaskWithDetails,
    nowMillis: Long,
    expanded: Boolean,
    isTrayOpen: Boolean,
    auroraRimEnabled: Boolean,
    onTrayOpenChange: (Boolean) -> Unit,
    onToggleExpand: () -> Unit,
    onDoubleOpenReader: () -> Unit,
    onComplete: () -> Unit,
    onSnooze: (Int) -> Unit,
    onSnoozeTomorrowMorning: () -> Unit,
    onToggleStrongAlarm: () -> Unit,
    onOpenReader: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalASentenceColors.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    val task = details.task
    val isDeadline = task.deadlineAtMillis != null
    val countdown = CountdownFormatter.format(task.targetTimeMillis, isDeadline, nowMillis)
    val timeBucket = CountdownFormatter.resolveTimeBucket(task.targetTimeMillis, nowMillis)
    val tierColors = if (timeBucket == TaskTimeBucket.OVERDUE) {
        urgencyGradientColors(UrgencyTier.OVERDUE, colors)
    } else {
        bucketGradientColors(timeBucket, colors)
    }
    val isUnder1d = timeBucket == TaskTimeBucket.UNDER_1_DAY
    val isWithin3d = timeBucket == TaskTimeBucket.WITHIN_3_DAYS
    val isBotanicalTier = isUnder1d ||
        isWithin3d ||
        timeBucket == TaskTimeBucket.WITHIN_1_WEEK ||
        timeBucket == TaskTimeBucket.WITHIN_2_WEEKS
    val links = task.extractedLinks()
    val hasDistinctRaw = task.rawContent.isNotBlank() && task.rawContent.trim() != task.title.trim()

    val trayWidthPx = with(density) { 142.dp.toPx() }
    val completeTriggerPx = with(density) { 84.dp.toPx() }
    val offsetAnim = remember(task.id) { Animatable(0f) }

    var snoozeMenuExpanded by remember(task.id) { mutableStateOf(false) }
    val showRightCue by remember(task.id) { derivedStateOf { offsetAnim.value > 2f } }
    val showLeftTray by remember(task.id) { derivedStateOf { offsetAnim.value < -2f } }

    LaunchedEffect(isTrayOpen) {
        val target = if (isTrayOpen) -trayWidthPx else 0f
        if (kotlin.math.abs(offsetAnim.value - target) > 2f) {
            offsetAnim.animateTo(
                target,
                spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow),
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                vertical = when {
                    isUnder1d && auroraRimEnabled -> 3.dp
                    isBotanicalTier && auroraRimEnabled -> 2.dp
                    else -> 0.dp
                },
            ),
    ) {
        // Swipe Right background (complete cue) — matchParentSize avoids 2-pass IntrinsicSize.Min
        if (showRightCue) {
            val rightCueBrush = remember(colors.isDark) {
                Brush.linearGradient(colors.upcomingGradient)
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(16.dp))
                    .drawBehind {
                        val progress = (offsetAnim.value / completeTriggerPx).coerceIn(0f, 1f)
                        drawRect(brush = rightCueBrush, alpha = 0.28f + 0.50f * progress)
                    }
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer {
                            val progress = (offsetAnim.value / completeTriggerPx).coerceIn(0f, 1f)
                            val s = 0.75f + 0.35f * progress
                            scaleX = s
                            scaleY = s
                        },
                )
            }
        }

        // Swipe Left revealed action tray
        if (showLeftTray) {
            Box(
                modifier = Modifier.matchParentSize(),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Row(
                    modifier = Modifier
                        .width(136.dp)
                        .fillMaxHeight()
                        .padding(start = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                if (task.targetTimeMillis != null) {
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        SwipeTrayAction(
                            iconRes = R.drawable.ic_snooze,
                            label = "延后",
                            tint = colors.accentPrimary,
                            modifier = Modifier.fillMaxSize(),
                            onClick = { snoozeMenuExpanded = true },
                        )
                        DropdownMenu(
                            expanded = snoozeMenuExpanded,
                            onDismissRequest = { snoozeMenuExpanded = false },
                            shape = RoundedCornerShape(16.dp),
                            containerColor = colors.glassSurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                Brush.linearGradient(colors.soonGradient.map { it.copy(alpha = 0.55f) }),
                            ),
                        ) {
                            DropdownMenuItem(
                                text = { Text("1 小时") },
                                onClick = {
                                    snoozeMenuExpanded = false
                                    onTrayOpenChange(false)
                                    onSnooze(60)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("3 小时") },
                                onClick = {
                                    snoozeMenuExpanded = false
                                    onTrayOpenChange(false)
                                    onSnooze(180)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("明早 08:30") },
                                onClick = {
                                    snoozeMenuExpanded = false
                                    onTrayOpenChange(false)
                                    onSnoozeTomorrowMorning()
                                },
                            )
                        }
                    }
                }
                SwipeTrayAction(
                    iconRes = R.drawable.ic_edit,
                    label = "编辑",
                    tint = colors.accentSecondary,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = {
                        onTrayOpenChange(false)
                        onEdit()
                    },
                )
                SwipeTrayAction(
                    iconRes = R.drawable.ic_delete,
                    label = "删除",
                    tint = colors.overdueColor,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = {
                        onTrayOpenChange(false)
                        onDelete()
                    },
                )
                }
            }
        }

        // Foreground compact 2-row dynamic glass card
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetAnim.value.roundToInt(), 0) }
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        coroutineScope.launch {
                            val next = (offsetAnim.value + delta).coerceIn(-trayWidthPx * 1.08f, completeTriggerPx * 1.25f)
                            offsetAnim.snapTo(next)
                        }
                    },
                    onDragStopped = { velocity ->
                        coroutineScope.launch {
                            val cur = offsetAnim.value
                            when {
                                cur >= completeTriggerPx || (velocity > 1100f && cur > 28f) -> {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onComplete()
                                    offsetAnim.animateTo(0f, spring(dampingRatio = 0.85f))
                                }
                                cur <= -trayWidthPx * 0.42f || (velocity < -800f && cur < -20f) -> {
                                    onTrayOpenChange(true)
                                    offsetAnim.animateTo(-trayWidthPx, spring(dampingRatio = 0.80f))
                                }
                                else -> {
                                    onTrayOpenChange(false)
                                    offsetAnim.animateTo(0f, spring(dampingRatio = 0.82f))
                                }
                            }
                        }
                    },
                ),
            cornerRadius = 16.dp,
            urgencyTier = countdown.tier,
            timeBucket = timeBucket,
            enableDynamicGlow = true,
            auroraRimFlow = auroraRimEnabled,
            auroraRimPhaseOffset = remember(task.id) { auroraRimPhaseOffset(task.id) },
            onClick = {
                if (isTrayOpen) {
                    onTrayOpenChange(false)
                } else {
                    onToggleExpand()
                }
            },
            onDoubleClick = onDoubleOpenReader,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.Top,
            ) {
                if (isUnder1d) {
                    Box(
                        modifier = Modifier
                            .padding(start = 2.dp, top = 4.dp, bottom = 4.dp, end = 2.dp)
                            .width(3.5.dp)
                            .height(32.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Brush.verticalGradient(tierColors)),
                    )
                } else if (isWithin3d) {
                    Box(
                        modifier = Modifier
                            .padding(start = 2.dp, top = 5.dp, bottom = 5.dp, end = 1.dp)
                            .width(2.dp)
                            .height(28.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Brush.verticalGradient(tierColors)),
                    )
                }

                // Compact accessible circular check
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .semantics { contentDescription = "完成「${task.title}」" }
                        .clickable(role = Role.Checkbox, onClick = onComplete),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(19.dp)
                            .clip(CircleShape)
                            .border(2.dp, Brush.linearGradient(tierColors), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isUnder1d) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(tierColors)),
                            )
                        }
                    }
                }

                Spacer(Modifier.width(4.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .animateContentSize(
                            animationSpec = tween(durationMillis = 145, easing = FastOutSlowInEasing),
                        ),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // Line 1: Tier Countdown Pill + Exact Compact Time + Tiny Icons + Category
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val compactBadge = remember(countdown.text, countdown.tier) {
                            countdown.text
                                .replace("距截止还剩 ", "剩 ")
                                .replace("还剩 ", "剩 ")
                                .replace(" 分钟", "分")
                                .replace(" 小时 ", "时")
                                .replace(" 小时", "小时")
                                .replace(" 分", "分")
                        }
                        val todayEpochDay = remember(nowMillis) {
                            java.time.Instant.ofEpochMilli(nowMillis)
                                .atZone(java.time.ZoneId.systemDefault())
                                .toLocalDate()
                                .toEpochDay()
                        }
                        val compactClock = remember(task.targetTimeMillis, countdown.formattedTargetTime, todayEpochDay) {
                            task.targetTimeMillis?.let { target ->
                                val zone = java.time.ZoneId.systemDefault()
                                val targetDt = java.time.LocalDateTime.ofInstant(
                                    java.time.Instant.ofEpochMilli(target),
                                    zone,
                                )
                                val today = java.time.LocalDate.ofEpochDay(todayEpochDay)
                                when (targetDt.toLocalDate()) {
                                    today -> "%02d:%02d".format(targetDt.hour, targetDt.minute)
                                    today.plusDays(1) -> "明 %02d:%02d".format(targetDt.hour, targetDt.minute)
                                    else -> "${targetDt.monthValue}/${targetDt.dayOfMonth} %02d:%02d".format(
                                        targetDt.hour,
                                        targetDt.minute,
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (isUnder1d) {
                                        Brush.linearGradient(tierColors)
                                    } else {
                                        Brush.linearGradient(
                                            tierColors.map { it.copy(alpha = if (colors.isDark) 0.24f else 0.16f) },
                                        )
                                    },
                                )
                                .padding(horizontal = if (isUnder1d) 8.dp else 7.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isUnder1d) {
                                            Brush.linearGradient(listOf(Color.White, Color.White.copy(alpha = 0.85f)))
                                        } else {
                                            Brush.linearGradient(tierColors)
                                        },
                                    ),
                            )
                            Text(
                                text = compactBadge,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = if (isUnder1d) FontWeight.Bold else FontWeight.SemiBold,
                                ),
                                color = if (isUnder1d) Color.White else tierColors.first(),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }

                        if (compactClock != null) {
                            Text(
                                text = compactClock,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                color = colors.textMuted,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        if (isDeadline && (task.isStrongAlarm || task.hasDailyStrongAlarm())) {
                            Icon(
                                painter = painterResource(R.drawable.ic_alarm),
                                contentDescription = if (task.hasDailyStrongAlarm()) "每日强闹钟" else "提前强闹钟",
                                tint = colors.overdueColor,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                        if (isDeadline && task.hasDailyStrongAlarm()) {
                            Text(
                                text = "每日 ${task.dailyStrongAlarmLabel()}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = colors.overdueColor,
                                maxLines = 1,
                            )
                        }
                        if (!isDeadline && task.repeatRule != RepeatRule.NONE) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_repeat),
                                    contentDescription = "重复",
                                    tint = colors.accentSecondary,
                                    modifier = Modifier.size(11.dp),
                                )
                                Text(
                                    text = task.repeatRule.label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = colors.accentSecondary,
                                )
                            }
                        }
                        details.category?.let { cat ->
                            val (c1, _) = categoryGradientColors(cat.colorToken, colors.isDark)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(c1),
                                )
                                Text(
                                    text = cat.name,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = c1,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    // Line 2: Title + Inline Link / Reader Pill
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 14.5.sp,
                                lineHeight = 19.sp,
                            ),
                            color = colors.textPrimary,
                            maxLines = if (expanded) 4 else 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )

                        if (links.isNotEmpty() && !expanded) {
                            val primary = links.first()
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(colors.accentPrimary.copy(alpha = 0.14f))
                                    .clickable { onOpenLink(primary.url) }
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_link),
                                    contentDescription = null,
                                    tint = colors.accentPrimary,
                                    modifier = Modifier.size(11.dp),
                                )
                                Text(
                                    text = primary.label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = colors.accentPrimary,
                                    maxLines = 1,
                                )
                            }
                        }

                        if (hasDistinctRaw) {
                            Text(
                                text = "原文",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = colors.accentSecondary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(colors.accentSecondary.copy(alpha = 0.14f))
                                    .clickable(onClick = onOpenReader)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }

                    // Compact Expanded Drawer (fast single-pass expand/collapse)
                    AnimatedVisibility(
                        visible = expanded,
                        enter = expandVertically(
                            animationSpec = tween(durationMillis = 145, easing = FastOutSlowInEasing),
                            expandFrom = Alignment.Top,
                        ) + fadeIn(animationSpec = tween(durationMillis = 115)),
                        exit = shrinkVertically(
                            animationSpec = tween(durationMillis = 115, easing = FastOutSlowInEasing),
                            shrinkTowards = Alignment.Top,
                        ) + fadeOut(animationSpec = tween(durationMillis = 85)),
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (links.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    links.forEach { link ->
                                        ClickableLinkChip(link = link, onClick = { onOpenLink(link.url) })
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (hasDistinctRaw) {
                                    SmallActionChip(
                                        iconRes = R.drawable.ic_expand,
                                        label = "原文",
                                        tint = colors.accentSecondary,
                                        onClick = onOpenReader,
                                    )
                                }
                                if (isDeadline) {
                                    SmallActionChip(
                                        iconRes = R.drawable.ic_alarm,
                                        label = if (task.isStrongAlarm) "关强闹" else "开强闹",
                                        tint = if (task.isStrongAlarm) colors.overdueColor else colors.textSecondary,
                                        onClick = onToggleStrongAlarm,
                                    )
                                }
                                SmallActionChip(
                                    iconRes = R.drawable.ic_edit,
                                    label = "编辑",
                                    tint = colors.accentPrimary,
                                    onClick = onEdit,
                                )
                                SmallActionChip(
                                    iconRes = R.drawable.ic_delete,
                                    label = "删除",
                                    tint = colors.overdueColor,
                                    onClick = onDelete,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwipeTrayAction(
    iconRes: Int,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalASentenceColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(tint.copy(alpha = if (colors.isDark) 0.22f else 0.14f))
            .border(1.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = tint,
        )
    }
}

@Composable
private fun CompletedTaskRow(
    details: TaskWithDetails,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalASentenceColors.current
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 14.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = colors.upcomingColor,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = details.task.title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.5.sp,
                    textDecoration = TextDecoration.LineThrough,
                ),
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onRestore,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) {
                Text("恢复", color = colors.accentPrimary, fontSize = 12.sp)
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(30.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = "删除",
                    tint = colors.textMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun ClickableLinkChip(link: ExtractedLink, onClick: () -> Unit) {
    val colors = LocalASentenceColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(colors.accentPrimary.copy(alpha = 0.15f))
            .border(BorderStroke(1.dp, colors.accentPrimary.copy(alpha = 0.35f)), RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_link),
            contentDescription = null,
            tint = colors.accentPrimary,
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = "打开 ${link.label}",
            style = MaterialTheme.typography.labelSmall,
            color = colors.accentPrimary,
        )
    }
}

@Composable
private fun SmallActionChip(
    iconRes: Int,
    label: String,
    tint: Color,
    onClick: () -> Unit,
) {
    val colors = LocalASentenceColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(colors.canvasBase.copy(alpha = if (colors.isDark) 0.5f else 0.72f))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
        )
    }
}

fun openExternalUrl(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
