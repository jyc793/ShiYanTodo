package com.asentence.todo.ui.components

import androidx.compose.animation.AnimatedContent
import android.view.View
import android.view.Window
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.asentence.todo.R
import com.asentence.todo.data.model.CustomQuickTimeMode
import com.asentence.todo.domain.time.CountdownFormatter
import com.asentence.todo.domain.time.UrgencyTier
import com.asentence.todo.ui.theme.LocalASentenceColors
import com.asentence.todo.ui.theme.urgencyGradientColors
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs

private val SnappyEaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

@Composable
fun DynamicGlassModal(
    onDismiss: () -> Unit,
    urgencyTier: UrgencyTier = UrgencyTier.SOON,
    mood: AuroraMood = AuroraMood.AMBIENT,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val view: View = LocalView.current
        androidx.compose.runtime.SideEffect {
            val window: Window? = (view.parent as? DialogWindowProvider)?.window
            window?.setDimAmount(0f)
        }
        val visibleState = remember {
            MutableTransitionState(false).apply { targetState = true }
        }
        AuroraOverlayBackdrop(
            mood = mood,
            onClickOutside = onDismiss,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedVisibility(
                    visibleState = visibleState,
                    enter = fadeIn(tween(130)) + scaleIn(
                        initialScale = 0.95f,
                        animationSpec = tween(160, easing = SnappyEaseOut),
                    ),
                ) {
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 420.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            ),
                        cornerRadius = 26.dp,
                        elevated = true,
                        opaqueFrost = true,
                        urgencyTier = urgencyTier,
                        enableDynamicGlow = true,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            content = content,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Infinite circular snapping wheel picker with subtle haptic ticks and 3D depth falloff.
 */
@Composable
fun <T> CircularWheelColumn(
    items: List<T>,
    selectedItem: T,
    onItemSelected: (T) -> Unit,
    formatLabel: (T) -> String,
    modifier: Modifier = Modifier,
    accentColors: List<Color> = listOf(
        LocalASentenceColors.current.accentPrimary,
        LocalASentenceColors.current.accentSecondary,
    ),
) {
    if (items.isEmpty()) return
    val colors = LocalASentenceColors.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    val itemHeight = 42.dp
    val loopMultiplier = 200
    val totalCount = items.size * loopMultiplier
    val initialOffsetInList = items.indexOf(selectedItem).takeIf { it >= 0 } ?: 0
    val middleBase = (loopMultiplier / 2) * items.size
    val initialVirtualIndex = middleBase + initialOffsetInList

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialVirtualIndex)
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)

    val centerVirtualIndexState = remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val visible = layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) {
                initialVirtualIndex
            } else {
                val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
                visible.minByOrNull { info ->
                    abs((info.offset + info.size / 2) - viewportCenter)
                }?.index ?: listState.firstVisibleItemIndex
            }
        }
    }

    val currentSelectedItem by rememberUpdatedState(selectedItem)
    val currentOnItemSelected by rememberUpdatedState(onItemSelected)

    LaunchedEffect(listState, items) {
        snapshotFlow { centerVirtualIndexState.value }
            .distinctUntilChanged()
            .collect { virtualIdx ->
                val actualItem = items[Math.floorMod(virtualIdx, items.size)]
                if (actualItem != currentSelectedItem) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentOnItemSelected(actualItem)
                }
            }
    }

    val lensShape = remember { RoundedCornerShape(14.dp) }
    val itemTextStyle = MaterialTheme.typography.titleMedium.copy(
        fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold,
    )

    Box(
        modifier = modifier.height(itemHeight * 5),
        contentAlignment = Alignment.Center,
    ) {
        // Center iridescent glass focus lens
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(itemHeight)
                .clip(lensShape)
                .background(
                    Brush.linearGradient(
                        accentColors.map { it.copy(alpha = if (colors.isDark) 0.22f else 0.14f) },
                    ),
                )
                .border(
                    BorderStroke(
                        1.dp,
                        Brush.linearGradient(accentColors.map { it.copy(alpha = 0.65f) }),
                    ),
                    shape = lensShape,
                ),
        )

        LazyColumn(
            state = listState,
            flingBehavior = flingBehavior,
            contentPadding = PaddingValues(vertical = itemHeight * 2),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(
                count = totalCount,
                key = { it },
                contentType = { "wheel_item" },
            ) { virtualIdx ->
                val actual = items[Math.floorMod(virtualIdx, items.size)]

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(itemHeight)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            coroutineScope.launch {
                                listState.animateScrollToItem(virtualIdx)
                            }
                        }
                        .graphicsLayer {
                            // Deferred to Draw phase: scrolling/flinging causes 0 item recompositions
                            val distance = abs(virtualIdx - centerVirtualIndexState.value)
                            val scale = when (distance) {
                                0 -> 1.08f
                                1 -> 0.90f
                                else -> 0.78f
                            }
                            scaleX = scale
                            scaleY = scale
                            alpha = when (distance) {
                                0 -> 1f
                                1 -> 0.52f
                                else -> 0.22f
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = formatLabel(actual),
                        style = itemTextStyle,
                        color = colors.textPrimary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun RelativeHoursWheelDialog(
    initialHours: Int = 1,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    val colors = LocalASentenceColors.current
    var selectedHours by remember { mutableIntStateOf(initialHours.coerceIn(1, 24)) }
    val previewMillis = System.currentTimeMillis() + selectedHours * 3_600_000L
    val tierColors = urgencyGradientColors(UrgencyTier.SOON, colors)

    DynamicGlassModal(onDismiss = onDismiss, urgencyTier = UrgencyTier.SOON) {
        ModalHeaderRow(
            title = "选择几小时后提醒",
            badgeText = CountdownFormatter.formatDateTimeLabel(previewMillis),
            badgeColor = tierColors.first(),
        )

        CircularWheelColumn(
            items = (1..24).toList(),
            selectedItem = selectedHours,
            onItemSelected = { selectedHours = it },
            formatLabel = { "${it} 小时后" },
            accentColors = tierColors,
            modifier = Modifier.fillMaxWidth(),
        )

        ModalFooterButtons(
            confirmLabel = "确定",
            gradient = Brush.linearGradient(tierColors),
            onDismiss = onDismiss,
            onConfirm = { onConfirm(selectedHours) },
        )
    }
}

@Composable
fun GlassClockWheelDialog(
    title: String,
    date: LocalDate,
    initialTime: LocalTime,
    urgencyTier: UrgencyTier = UrgencyTier.SOON,
    badgeTextFormatter: ((LocalTime) -> String)? = null,
    onDismiss: () -> Unit,
    onConfirm: (LocalTime) -> Unit,
) {
    val colors = LocalASentenceColors.current
    var selectedHour by remember { mutableIntStateOf(initialTime.hour) }
    var selectedMinute by remember { mutableIntStateOf(initialTime.minute) }
    val tierColors = urgencyGradientColors(urgencyTier, colors)
    val zone = ZoneId.systemDefault()
    val currentTime = LocalTime.of(selectedHour, selectedMinute)
    val previewMillis = LocalDateTime.of(date, currentTime)
        .atZone(zone)
        .toInstant()
        .toEpochMilli()

    DynamicGlassModal(onDismiss = onDismiss, urgencyTier = urgencyTier) {
        ModalHeaderRow(
            title = title,
            badgeText = badgeTextFormatter?.invoke(currentTime) ?: CountdownFormatter.formatDateTimeLabel(previewMillis),
            badgeColor = tierColors.first(),
        )

        DualClockWheelRow(
            hour = selectedHour,
            minute = selectedMinute,
            onHourChange = { selectedHour = it },
            onMinuteChange = { selectedMinute = it },
            accentColors = tierColors,
        )

        ModalFooterButtons(
            confirmLabel = "确定",
            gradient = Brush.linearGradient(tierColors),
            onDismiss = onDismiss,
            onConfirm = { onConfirm(LocalTime.of(selectedHour, selectedMinute)) },
        )
    }
}

@Composable
fun GlassDateTimeFlowDialog(
    initialDate: LocalDate,
    initialTime: LocalTime,
    onDismiss: () -> Unit,
    onConfirm: (LocalDateTime) -> Unit,
) {
    val colors = LocalASentenceColors.current
    val tierColors = urgencyGradientColors(UrgencyTier.SOON, colors)
    val today = remember { LocalDate.now() }

    var pickingTime by remember { mutableStateOf(false) }
    var visibleMonth by remember { mutableStateOf(YearMonth.from(initialDate)) }
    var selectedDate by remember { mutableStateOf(initialDate) }
    var selectedHour by remember { mutableIntStateOf(initialTime.hour) }
    var selectedMinute by remember { mutableIntStateOf(initialTime.minute) }

    DynamicGlassModal(onDismiss = onDismiss, urgencyTier = UrgencyTier.SOON) {
        AnimatedContent(
            targetState = pickingTime,
            transitionSpec = {
                val enter = if (targetState) {
                    slideInHorizontally(tween(160, easing = SnappyEaseOut)) { it / 4 } + fadeIn(tween(130))
                } else {
                    slideInHorizontally(tween(160, easing = SnappyEaseOut)) { -it / 4 } + fadeIn(tween(130))
                }
                val exit = if (targetState) {
                    slideOutHorizontally(tween(130, easing = SnappyEaseOut)) { -it / 5 } + fadeOut(tween(100))
                } else {
                    slideOutHorizontally(tween(130, easing = SnappyEaseOut)) { it / 5 } + fadeOut(tween(100))
                }
                (enter togetherWith exit).using(androidx.compose.animation.SizeTransform(clip = false))
            },
            label = "date_to_time_flow",
        ) { inTimeStep ->
            if (!inTimeStep) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { visibleMonth = visibleMonth.minusMonths(1) },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Text("‹", fontSize = 20.sp, color = colors.textPrimary)
                            }
                            Text(
                                text = "${visibleMonth.year}年${visibleMonth.monthValue}月",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = colors.textPrimary,
                            )
                            IconButton(
                                onClick = { visibleMonth = visibleMonth.plusMonths(1) },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Text("›", fontSize = 20.sp, color = colors.textPrimary)
                            }
                        }

                        Text(
                            text = "今天",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.accentPrimary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(colors.accentPrimary.copy(alpha = 0.14f))
                                .clickable {
                                    selectedDate = today
                                    visibleMonth = YearMonth.from(today)
                                    pickingTime = true
                                }
                                .padding(horizontal = 11.dp, vertical = 5.dp),
                        )
                    }

                    // Weekday row (Mon -> Sun)
                    Row(modifier = Modifier.fillMaxWidth()) {
                        listOf("一", "二", "三", "四", "五", "六", "日").forEach { dayName ->
                            Text(
                                text = dayName,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    // Calendar cells
                    val firstDay = visibleMonth.atDay(1)
                    val leadingEmpty = firstDay.dayOfWeek.value - 1
                    val daysInMonth = visibleMonth.lengthOfMonth()
                    val totalCells = ((leadingEmpty + daysInMonth + 6) / 7) * 7
                    val rows = totalCells / 7

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (r in 0 until rows) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                for (c in 0 until 7) {
                                    val cellIdx = r * 7 + c
                                    val dayNum = cellIdx - leadingEmpty + 1
                                    if (dayNum in 1..daysInMonth) {
                                        val date = visibleMonth.atDay(dayNum)
                                        val isSelected = date == selectedDate
                                        val isToday = date == today
                                        val isPast = date.isBefore(today)
                                        val interaction = remember { MutableInteractionSource() }

                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(40.dp)
                                                .pressSpringScale(interaction, pressedScale = 0.90f)
                                                .clip(CircleShape)
                                                .let { m ->
                                                    when {
                                                        isSelected -> m.background(Brush.linearGradient(tierColors))
                                                        isToday -> m
                                                            .background(tierColors.first().copy(alpha = 0.14f))
                                                            .border(1.dp, Brush.linearGradient(tierColors), CircleShape)
                                                        else -> m
                                                    }
                                                }
                                                .clickable(interactionSource = interaction, indication = null) {
                                                    selectedDate = date
                                                    pickingTime = true
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = dayNum.toString(),
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal,
                                                ),
                                                color = when {
                                                    isSelected -> Color.White
                                                    isToday -> tierColors.first()
                                                    isPast -> colors.textMuted.copy(alpha = 0.45f)
                                                    else -> colors.textPrimary
                                                },
                                            )
                                        }
                                    } else {
                                        Spacer(Modifier.weight(1f).height(40.dp))
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text("取消", color = colors.textMuted)
                        }
                    }
                }
            } else {
                val previewMillis = LocalDateTime.of(
                    selectedDate,
                    LocalTime.of(selectedHour, selectedMinute),
                ).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "← ${selectedDate.monthValue}月${selectedDate.dayOfMonth}日",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.accentPrimary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(colors.accentPrimary.copy(alpha = 0.14f))
                                .clickable { pickingTime = false }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                        Text(
                            text = CountdownFormatter.formatDateTimeLabel(previewMillis),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary,
                        )
                    }

                    DualClockWheelRow(
                        hour = selectedHour,
                        minute = selectedMinute,
                        onHourChange = { selectedHour = it },
                        onMinuteChange = { selectedMinute = it },
                        accentColors = tierColors,
                    )

                    ModalFooterButtons(
                        confirmLabel = "确定",
                        gradient = Brush.linearGradient(tierColors),
                        onDismiss = onDismiss,
                        onConfirm = {
                            onConfirm(LocalDateTime.of(selectedDate, LocalTime.of(selectedHour, selectedMinute)))
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun CustomPresetPickerDialog(
    initialMode: CustomQuickTimeMode?,
    initialValue: Int?,
    onDismiss: () -> Unit,
    onConfirm: (CustomQuickTimeMode, Int) -> Unit,
) {
    val colors = LocalASentenceColors.current
    val tierColors = urgencyGradientColors(UrgencyTier.SOON, colors)

    var mode by remember { mutableStateOf(initialMode ?: CustomQuickTimeMode.CLOCK) }
    var hours by remember {
        mutableIntStateOf(
            if (initialMode == CustomQuickTimeMode.HOURS && initialValue != null) {
                initialValue.coerceIn(1, 24)
            } else {
                3
            },
        )
    }
    var clockHour by remember {
        mutableIntStateOf(
            if (initialMode == CustomQuickTimeMode.CLOCK && initialValue != null) {
                (initialValue / 60).coerceIn(0, 23)
            } else {
                18
            },
        )
    }
    var clockMinute by remember {
        mutableIntStateOf(
            if (initialMode == CustomQuickTimeMode.CLOCK && initialValue != null) {
                (initialValue % 60).coerceIn(0, 59)
            } else {
                0
            },
        )
    }

    DynamicGlassModal(onDismiss = onDismiss, urgencyTier = UrgencyTier.SOON) {
        Text(
            text = "常用提醒时间",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = colors.textPrimary,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                CustomQuickTimeMode.CLOCK to "常用时刻",
                CustomQuickTimeMode.HOURS to "几小时后",
            ).forEach { (itemMode, label) ->
                val selected = mode == itemMode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (selected) {
                                Brush.linearGradient(tierColors.map { it.copy(alpha = 0.24f) })
                            } else {
                                Brush.linearGradient(listOf(colors.glassSurface, colors.glassSurface))
                            },
                        )
                        .border(
                            1.dp,
                            if (selected) tierColors.first().copy(alpha = 0.7f) else colors.glassBorderEnd,
                            RoundedCornerShape(12.dp),
                        )
                        .clickable { mode = itemMode }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = if (selected) tierColors.first() else colors.textSecondary,
                    )
                }
            }
        }

        AnimatedContent(
            targetState = mode,
            transitionSpec = {
                (fadeIn(tween(130)) togetherWith fadeOut(tween(100)))
            },
            label = "preset_mode",
        ) { curMode ->
            if (curMode == CustomQuickTimeMode.HOURS) {
                CircularWheelColumn(
                    items = (1..24).toList(),
                    selectedItem = hours,
                    onItemSelected = { hours = it },
                    formatLabel = { "${it} 小时后" },
                    accentColors = tierColors,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                DualClockWheelRow(
                    hour = clockHour,
                    minute = clockMinute,
                    onHourChange = { clockHour = it },
                    onMinuteChange = { clockMinute = it },
                    accentColors = tierColors,
                )
            }
        }

        ModalFooterButtons(
            confirmLabel = "保存并使用",
            gradient = Brush.linearGradient(tierColors),
            onDismiss = onDismiss,
            onConfirm = {
                val value = if (mode == CustomQuickTimeMode.HOURS) {
                    hours
                } else {
                    clockHour * 60 + clockMinute
                }
                onConfirm(mode, value)
            },
        )
    }
}

@Composable
fun CustomAdvanceOffsetDialog(
    onDismiss: () -> Unit,
    onConfirm: (offsetMinutes: Int) -> Unit,
) {
    val colors = LocalASentenceColors.current
    val tierColors = urgencyGradientColors(UrgencyTier.CRITICAL, colors)
    var selectedDays by remember { mutableIntStateOf(0) }
    var selectedHours by remember { mutableIntStateOf(3) }
    var selectedMinutes by remember { mutableIntStateOf(0) }
    val minuteChoices = remember { listOf(0, 5, 10, 15, 20, 30, 45) }
    val totalMinutes = (selectedDays * 1440 + selectedHours * 60 + selectedMinutes).coerceAtLeast(5)

    DynamicGlassModal(onDismiss = onDismiss, urgencyTier = UrgencyTier.CRITICAL) {
        ModalHeaderRow(
            title = "自定义提前提醒",
            badgeText = CountdownFormatter.formatAdvanceOffsetLabel(totalMinutes),
            badgeColor = tierColors.first(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularWheelColumn(
                items = (0..30).toList(),
                selectedItem = selectedDays,
                onItemSelected = { selectedDays = it },
                formatLabel = { "${it} 天" },
                accentColors = tierColors,
                modifier = Modifier.weight(1f),
            )
            CircularWheelColumn(
                items = (0..23).toList(),
                selectedItem = selectedHours,
                onItemSelected = { selectedHours = it },
                formatLabel = { "${it} 小时" },
                accentColors = tierColors,
                modifier = Modifier.weight(1f),
            )
            CircularWheelColumn(
                items = minuteChoices,
                selectedItem = selectedMinutes,
                onItemSelected = { selectedMinutes = it },
                formatLabel = { "${it} 分" },
                accentColors = tierColors,
                modifier = Modifier.weight(1f),
            )
        }

        ModalFooterButtons(
            confirmLabel = "添加",
            gradient = Brush.linearGradient(tierColors),
            onDismiss = onDismiss,
            onConfirm = { onConfirm(totalMinutes) },
        )
    }
}

@Composable
private fun DualClockWheelRow(
    hour: Int,
    minute: Int,
    onHourChange: (Int) -> Unit,
    onMinuteChange: (Int) -> Unit,
    accentColors: List<Color>,
) {
    val colors = LocalASentenceColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CircularWheelColumn(
            items = (0..23).toList(),
            selectedItem = hour,
            onItemSelected = onHourChange,
            formatLabel = { "%02d 时".format(it) },
            accentColors = accentColors,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = ":",
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = colors.textPrimary,
        )
        CircularWheelColumn(
            items = (0..59).toList(),
            selectedItem = minute,
            onItemSelected = onMinuteChange,
            formatLabel = { "%02d 分".format(it) },
            accentColors = accentColors,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ModalHeaderRow(
    title: String,
    badgeText: String,
    badgeColor: Color,
) {
    val colors = LocalASentenceColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = colors.textPrimary,
        )
        Text(
            text = badgeText,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = badgeColor,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(badgeColor.copy(alpha = 0.14f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun ModalFooterButtons(
    confirmLabel: String,
    gradient: Brush,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = LocalASentenceColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onDismiss) {
            Text("取消", color = colors.textMuted)
        }
        Spacer(Modifier.width(8.dp))
        GradientPillButton(
            text = confirmLabel,
            gradient = gradient,
            onClick = onConfirm,
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
        )
    }
}
