package com.asentence.todo.ui.settings

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.asentence.todo.R
import com.asentence.todo.data.local.CategoryEntity
import com.asentence.todo.data.model.AppThemeMode
import com.asentence.todo.data.model.CategoryColorToken
import com.asentence.todo.data.model.CustomQuickTimeMode
import com.asentence.todo.data.prefs.AppSettings
import com.asentence.todo.domain.time.CountdownFormatter
import com.asentence.todo.domain.time.TaskTimeBucket
import com.asentence.todo.domain.time.UrgencyTier
import com.asentence.todo.reminder.AlarmPlaybackService
import com.asentence.todo.system.HyperOsPermissionHelper
import com.asentence.todo.ui.components.AuroraMood
import com.asentence.todo.ui.components.AuroraShaderBackground
import com.asentence.todo.ui.components.CustomAdvanceOffsetDialog
import com.asentence.todo.ui.components.DynamicGlassModal
import com.asentence.todo.ui.components.GlassCard
import com.asentence.todo.ui.components.GlassClockWheelDialog
import com.asentence.todo.ui.components.GlassOptionPill
import com.asentence.todo.ui.components.GradientPillButton
import com.asentence.todo.ui.components.UnifiedGlassConfirmDialog
import com.asentence.todo.ui.components.buildClearCompletedConfirmRequest
import com.asentence.todo.ui.components.buildDeleteCategoryConfirmRequest
import com.asentence.todo.ui.components.pressSpringScale
import com.asentence.todo.ui.main.MainUiState
import com.asentence.todo.ui.theme.LocalASentenceColors
import com.asentence.todo.ui.theme.bucketGradientColors
import com.asentence.todo.ui.theme.categoryGradientColors
import com.asentence.todo.ui.theme.urgencyGradientColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

private val SettingsTabEaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
private val DEFAULT_OFFSET_CHOICES = listOf(720, 120, 60, 30)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: MainUiState,
    onBack: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onSaveCategory: (CategoryEntity) -> Unit,
    onDeleteCategory: (Long) -> Unit,
    onClearCompleted: () -> Unit,
) {
    val colors = LocalASentenceColors.current
    val context = LocalContext.current
    val settings = uiState.settings
    val audit = uiState.permissionAudit

    val coroutineScope = rememberCoroutineScope()
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        onRefreshPermissions()
    }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val pickedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            onUpdateSettings { it.copy(alarmRingtoneUri = pickedUri?.toString()) }
        }
    }

    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var previewStopJob by remember { mutableStateOf<Job?>(null) }
    var isPreviewPlaying by remember { mutableStateOf(false) }

    fun stopPreview() {
        previewStopJob?.cancel()
        previewStopJob = null
        previewPlayer?.runCatching {
            if (isPlaying) stop()
            release()
        }
        previewPlayer = null
        isPreviewPlaying = false
    }

    DisposableEffect(Unit) {
        onDispose { stopPreview() }
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0: 提醒, 1: 权限, 2: 分类外观
    val tabScrollStates = remember { listOf(ScrollState(0), ScrollState(0), ScrollState(0)) }
    var editingCategory by remember { mutableStateOf<CategoryEntity?>(null) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var showStrongKeywordsDialog by remember { mutableStateOf(false) }
    var editingBriefingTarget by remember { mutableStateOf<Boolean?>(null) }
    var showCustomOffsetDialog by remember { mutableStateOf(false) }
    var showClearCompletedConfirm by remember { mutableStateOf(false) }
    var pendingDeleteCategory by remember { mutableStateOf<CategoryEntity?>(null) }

    AuroraShaderBackground(mood = AuroraMood.AMBIENT) {
        val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(bottom = navBottomPadding + 8.dp),
        ) {
            // Compact Top Bar + 3-Tab Segmented Switcher
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "返回",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "设置",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary,
                    )
                }

                val missingCount = audit?.missingCriticalCount ?: 0
                if (missingCount > 0) {
                    Text(
                        text = "缺 $missingCount 项权限",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.criticalColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.criticalColor.copy(alpha = 0.16f))
                            .clickable { selectedTab = 1 }
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }
            }

            // 3-Tab Segmented Glass Bar (minimizes vertical scrolling)
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                cornerRadius = 15.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val missingCount = audit?.missingCriticalCount ?: 0
                    listOf("提醒" to false, "权限" to (missingCount > 0), "分类外观" to false).forEachIndexed { idx, (label, hasDot) ->
                        val active = selectedTab == idx
                        val interaction = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .pressSpringScale(interaction, pressedScale = 0.95f)
                                .clip(RoundedCornerShape(11.dp))
                                .let { m ->
                                    if (active) {
                                        m.background(Brush.linearGradient(colors.soonGradient))
                                    } else {
                                        m
                                    }
                                }
                                .clickable(interactionSource = interaction, indication = null) { selectedTab = idx }
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (active) Color.White else colors.textSecondary,
                            )
                            if (hasDot) {
                                Spacer(Modifier.width(4.dp))
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (active) Color.White else colors.overdueColor),
                                )
                            }
                        }
                    }
                }
            }

            // Tab Viewport
            AnimatedContent(
                targetState = selectedTab,
                modifier = Modifier.weight(1f),
                transitionSpec = {
                    val forward = targetState > initialState
                    val enter = slideInHorizontally(tween(150, easing = SettingsTabEaseOut)) {
                        if (forward) it / 5 else -it / 5
                    } + fadeIn(tween(130))
                    val exit = slideOutHorizontally(tween(120, easing = SettingsTabEaseOut)) {
                        if (forward) -it / 6 else it / 6
                    } + fadeOut(tween(100))
                    enter togetherWith exit
                },
                label = "settings_tabs",
            ) { tab ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(tabScrollStates[tab])
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    when (tab) {
                        // TAB 0: 提醒与策略
                        0 -> {
                            GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 18.dp,
                                urgencyTier = UrgencyTier.SOON,
                                enableDynamicGlow = true,
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = "新建默认",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.accentPrimary,
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        CompactToggleTile(
                                            title = "默认截止提前",
                                            checked = settings.defaultAsDeadline,
                                            modifier = Modifier.weight(1f),
                                            onCheckedChange = { v -> onUpdateSettings { it.copy(defaultAsDeadline = v) } },
                                        )
                                        CompactToggleTile(
                                            title = "提前强闹钟",
                                            checked = settings.defaultStrongAlarm,
                                            modifier = Modifier.weight(1f),
                                            onCheckedChange = { v -> onUpdateSettings { it.copy(defaultStrongAlarm = v) } },
                                        )
                                    }

                                    // Default Advance Offsets + Custom
                                    val allOffsets = (DEFAULT_OFFSET_CHOICES + settings.defaultAdvanceOffsetsMinutes)
                                        .distinct()
                                        .sortedDescending()
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        allOffsets.forEach { mins ->
                                            val selected = mins in settings.defaultAdvanceOffsetsMinutes
                                            SettingsPillChip(
                                                label = CountdownFormatter.formatAdvanceOffsetLabel(mins).removePrefix("提前"),
                                                selected = selected,
                                                gradientColors = colors.criticalGradient,
                                                onClick = {
                                                    onUpdateSettings { s ->
                                                        val next = if (selected) {
                                                            s.defaultAdvanceOffsetsMinutes - mins
                                                        } else {
                                                            (s.defaultAdvanceOffsetsMinutes + mins).distinct().sortedDescending()
                                                        }
                                                        s.copy(defaultAdvanceOffsetsMinutes = next)
                                                    }
                                                },
                                            )
                                        }
                                        SettingsPillChip(
                                            label = "自定义",
                                            selected = false,
                                            gradientColors = colors.soonGradient,
                                            onClick = { showCustomOffsetDialog = true },
                                        )
                                    }
                                }
                            }

                            // Strong Alarm Ringtone & Overdue Nag
                            GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 18.dp,
                                urgencyTier = UrgencyTier.CRITICAL,
                                enableDynamicGlow = true,
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    val ringtoneTitle = remember(settings.alarmRingtoneUri) {
                                        AlarmPlaybackService.resolveRingtoneTitle(context, settings.alarmRingtoneUri)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "强闹钟铃声",
                                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                                                color = colors.textPrimary,
                                            )
                                            Text(
                                                text = ringtoneTitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.textMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            SettingsPillChip(
                                                label = "更换",
                                                selected = false,
                                                gradientColors = colors.soonGradient,
                                                onClick = {
                                                    stopPreview()
                                                    val pickerIntent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                                        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                                                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                                        putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "选择强闹钟铃声")
                                                        settings.alarmRingtoneUri?.let {
                                                            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(it))
                                                        }
                                                    }
                                                    runCatching { ringtonePickerLauncher.launch(pickerIntent) }
                                                },
                                            )
                                            SettingsPillChip(
                                                label = if (isPreviewPlaying) "停止" else "试听",
                                                selected = isPreviewPlaying,
                                                gradientColors = colors.overdueGradient,
                                                onClick = {
                                                    if (isPreviewPlaying) {
                                                        stopPreview()
                                                    } else {
                                                        stopPreview()
                                                        val created = AlarmPlaybackService.startAlarmMediaPlayer(
                                                            context = context,
                                                            customRingtoneUri = settings.alarmRingtoneUri,
                                                            initialVolume = 0.10f,
                                                        )
                                                        if (created != null) {
                                                            previewPlayer = created
                                                            isPreviewPlaying = true
                                                            previewStopJob = coroutineScope.launch {
                                                                for (step in 1..12) {
                                                                    delay(250L)
                                                                    val vol = (0.10f + 0.75f * (step / 12f)).coerceIn(0.10f, 0.85f)
                                                                    previewPlayer?.runCatching { setVolume(vol, vol) }
                                                                }
                                                                stopPreview()
                                                            }
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "逾期追问",
                                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                                            color = colors.textPrimary,
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            if (settings.overdueNagEnabled) {
                                                listOf(15, 30, 60).forEach { mins ->
                                                    SettingsPillChip(
                                                        label = "${mins}分",
                                                        selected = settings.overdueNagIntervalMinutes == mins,
                                                        gradientColors = colors.criticalGradient,
                                                        onClick = { onUpdateSettings { it.copy(overdueNagIntervalMinutes = mins) } },
                                                    )
                                                }
                                            }
                                            Switch(
                                                checked = settings.overdueNagEnabled,
                                                onCheckedChange = { v -> onUpdateSettings { it.copy(overdueNagEnabled = v) } },
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        CompactToggleTile(
                                            title = "静音仅震动",
                                            checked = settings.vibrationOnlyWhenSilent,
                                            modifier = Modifier.weight(1f),
                                            onCheckedChange = { v -> onUpdateSettings { it.copy(vibrationOnlyWhenSilent = v) } },
                                        )
                                        CompactToggleTile(
                                            title = "通知栏常驻",
                                            checked = settings.persistentSummaryEnabled,
                                            modifier = Modifier.weight(1f),
                                            onCheckedChange = { v -> onUpdateSettings { it.copy(persistentSummaryEnabled = v) } },
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                            Text(
                                                text = "夜间强闹钟防打扰",
                                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                                                color = colors.textPrimary,
                                            )
                                            Text(
                                                text = "23:00 - 次日 08:00 期间仅发通知；手机开勿扰时强闹钟也一律静默",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.textSecondary,
                                            )
                                        }
                                        Switch(
                                            checked = settings.strongAlarmQuietHoursEnabled,
                                            onCheckedChange = { v ->
                                                onUpdateSettings { it.copy(strongAlarmQuietHoursEnabled = v) }
                                            },
                                        )
                                    }
                                }
                            }

                            // 2-Column Morning & Evening Briefings
                            GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CompactToggleTile(
                                        title = "早报 %02d:%02d".format(settings.morningBriefingHour, settings.morningBriefingMinute),
                                        checked = settings.morningBriefingEnabled,
                                        modifier = Modifier.weight(1f),
                                        onTitleClick = { editingBriefingTarget = true },
                                        onCheckedChange = { v -> onUpdateSettings { it.copy(morningBriefingEnabled = v) } },
                                    )
                                    CompactToggleTile(
                                        title = "晚报 %02d:%02d".format(settings.eveningBriefingHour, settings.eveningBriefingMinute),
                                        checked = settings.eveningBriefingEnabled,
                                        modifier = Modifier.weight(1f),
                                        onTitleClick = { editingBriefingTarget = false },
                                        onCheckedChange = { v -> onUpdateSettings { it.copy(eveningBriefingEnabled = v) } },
                                    )
                                }
                            }
                        }

                        // TAB 1: 权限体检 (Compact single screen)
                        1 -> {
                            GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 18.dp,
                                urgencyTier = if ((audit?.missingCriticalCount ?: 0) > 0) UrgencyTier.CRITICAL else UrgencyTier.UPCOMING,
                                enableDynamicGlow = true,
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    PermissionRow(
                                        title = "通知权限",
                                        granted = audit?.notificationsGranted == true,
                                        onClick = {
                                            val granted = ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.POST_NOTIFICATIONS,
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (!granted) {
                                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            } else {
                                                HyperOsPermissionHelper.openNotificationSettings(context)
                                            }
                                        },
                                    )
                                    PermissionRow(
                                        title = "精确定时闹钟",
                                        granted = audit?.exactAlarmGranted == true,
                                        onClick = { HyperOsPermissionHelper.openExactAlarmSettings(context) },
                                    )
                                    PermissionRow(
                                        title = "锁屏全屏意图",
                                        granted = audit?.fullScreenIntentGranted == true,
                                        onClick = { HyperOsPermissionHelper.openFullScreenIntentSettings(context) },
                                    )
                                    PermissionRow(
                                        title = "省电策略无限制",
                                        granted = audit?.batteryOptimizationIgnored == true,
                                        onClick = { HyperOsPermissionHelper.openBatteryOptimizationSettings(context) },
                                    )

                                    val autoStartDetected = audit?.hyperOsAutoStartDetected
                                    if (autoStartDetected != null) {
                                        PermissionRow(
                                            title = "允许自启动",
                                            granted = autoStartDetected,
                                            onClick = { HyperOsPermissionHelper.openHyperOsAutoStart(context) },
                                        )
                                    } else {
                                        HyperOsManualRow(
                                            title = "允许自启动",
                                            confirmed = settings.hyperOsAutoStartConfirmed,
                                            onJump = { HyperOsPermissionHelper.openHyperOsAutoStart(context) },
                                            onToggleConfirm = { checked ->
                                                onUpdateSettings { it.copy(hyperOsAutoStartConfirmed = checked) }
                                            },
                                        )
                                    }

                                    val bgPopupDetected = audit?.hyperOsBgPopupDetected
                                    if (bgPopupDetected != null) {
                                        PermissionRow(
                                            title = "后台弹出界面",
                                            subtitle = "其他权限 → 后台弹出界面",
                                            granted = bgPopupDetected,
                                            onClick = { HyperOsPermissionHelper.openHyperOsOtherPermissions(context) },
                                        )
                                    } else {
                                        HyperOsManualRow(
                                            title = "后台弹出界面",
                                            subtitle = "其他权限 → 后台弹出界面",
                                            confirmed = settings.hyperOsBgPopupConfirmed,
                                            onJump = { HyperOsPermissionHelper.openHyperOsOtherPermissions(context) },
                                            onToggleConfirm = { checked ->
                                                onUpdateSettings { it.copy(hyperOsBgPopupConfirmed = checked) }
                                            },
                                        )
                                    }

                                    val lockScreenDetected = audit?.hyperOsLockScreenDetected
                                    if (lockScreenDetected != null) {
                                        PermissionRow(
                                            title = "锁屏显示",
                                            subtitle = "其他权限 → 锁屏显示",
                                            granted = lockScreenDetected,
                                            onClick = { HyperOsPermissionHelper.openHyperOsOtherPermissions(context) },
                                        )
                                    } else {
                                        HyperOsManualRow(
                                            title = "锁屏显示",
                                            subtitle = "其他权限 → 锁屏显示",
                                            confirmed = settings.hyperOsLockScreenConfirmed,
                                            onJump = { HyperOsPermissionHelper.openHyperOsOtherPermissions(context) },
                                            onToggleConfirm = { checked ->
                                                onUpdateSettings { it.copy(hyperOsLockScreenConfirmed = checked) }
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        // TAB 2: 分类、关键词与外观
                        else -> {
                            GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "主题外观",
                                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                                            color = colors.textPrimary,
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            AppThemeMode.entries.forEach { mode ->
                                                SettingsPillChip(
                                                    label = mode.label,
                                                    selected = settings.themeMode == mode,
                                                    gradientColors = colors.soonGradient,
                                                    onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "空白快记自动读取剪贴板",
                                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                                            color = colors.textPrimary,
                                        )
                                        Switch(
                                            checked = settings.autoReadClipboard,
                                            onCheckedChange = { v -> onUpdateSettings { it.copy(autoReadClipboard = v) } },
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                            Text(
                                                text = "待办极光边框流光",
                                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                                                color = colors.textPrimary,
                                            )
                                            Text(
                                                text = "已逾期、不到1天及3天内卡片的动态着色器流光",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.textMuted,
                                            )
                                        }
                                        Switch(
                                            checked = settings.auroraRimBorderEnabled,
                                            onCheckedChange = { v -> onUpdateSettings { it.copy(auroraRimBorderEnabled = v) } },
                                        )
                                    }
                                }
                            }

                            GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "分类标签",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = colors.accentPrimary,
                                        )
                                        SettingsPillChip(
                                            label = "+ 新增",
                                            selected = true,
                                            gradientColors = colors.soonGradient,
                                            onClick = { showAddCategoryDialog = true },
                                        )
                                    }

                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        uiState.categories.forEach { cat ->
                                            val (c1, c2) = categoryGradientColors(cat.colorToken, colors.isDark)
                                            Row(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(c1.copy(alpha = if (colors.isDark) 0.18f else 0.11f))
                                                    .border(
                                                        1.dp,
                                                        Brush.linearGradient(listOf(c1.copy(alpha = 0.7f), c2.copy(alpha = 0.7f))),
                                                        RoundedCornerShape(12.dp),
                                                    )
                                                    .clickable { editingCategory = cat }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(7.dp)
                                                        .clip(CircleShape)
                                                        .background(c1),
                                                )
                                                Text(
                                                    text = cat.name,
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = colors.textPrimary,
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { showStrongKeywordsDialog = true }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_alarm),
                                            contentDescription = null,
                                            tint = colors.overdueColor,
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Spacer(Modifier.width(7.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "强闹钟关键词",
                                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                                                color = colors.textPrimary,
                                            )
                                            Text(
                                                text = settings.strongAlarmKeywords.joinToString(", "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.textMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Text("编辑", style = MaterialTheme.typography.labelMedium, color = colors.accentPrimary)
                                    }
                                }
                            }

                            GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "已完成自动清理",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.accentPrimary,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            listOf(7 to "7天", 14 to "14天", 30 to "30天", 0 to "不自动清").forEach { (days, label) ->
                                                SettingsPillChip(
                                                    label = label,
                                                    selected = settings.completedRetentionDays == days,
                                                    gradientColors = colors.soonGradient,
                                                    onClick = { onUpdateSettings { it.copy(completedRetentionDays = days) } },
                                                )
                                            }
                                        }
                                        TextButton(
                                            onClick = { showClearCompletedConfirm = true },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        ) {
                                            Text("清空已完成", color = colors.overdueColor, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Dialogs (unified dynamic frosted glass styling)
    editingCategory?.let { cat ->
        CategoryEditorDialog(
            initial = cat,
            onDismiss = { editingCategory = null },
            onSave = { updated ->
                onSaveCategory(updated)
                editingCategory = null
            },
            onDelete = if (!cat.isDefault) {
                {
                    pendingDeleteCategory = cat
                    editingCategory = null
                }
            } else {
                null
            },
        )
    }

    if (showAddCategoryDialog) {
        CategoryEditorDialog(
            initial = CategoryEntity(
                name = "",
                colorToken = CategoryColorToken.VIOLET_ROSE.name,
                keywordsCsv = "",
                sortOrder = uiState.categories.size,
                isDefault = false,
            ),
            onDismiss = { showAddCategoryDialog = false },
            onSave = { created ->
                onSaveCategory(created)
                showAddCategoryDialog = false
            },
            onDelete = null,
        )
    }

    if (showStrongKeywordsDialog) {
        var text by remember { mutableStateOf(settings.strongAlarmKeywords.joinToString(", ")) }
        DynamicGlassModal(onDismiss = { showStrongKeywordsDialog = false }, urgencyTier = UrgencyTier.OVERDUE) {
            Text(
                text = "强闹钟关键词",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary,
            )
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                minLines = 2,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = { showStrongKeywordsDialog = false }) {
                    Text("取消", color = colors.textMuted)
                }
                Spacer(Modifier.width(8.dp))
                GradientPillButton(
                    text = "保存",
                    gradient = Brush.linearGradient(colors.overdueGradient),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    onClick = {
                        val list = text.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }
                        onUpdateSettings { it.copy(strongAlarmKeywords = list) }
                        showStrongKeywordsDialog = false
                    },
                )
            }
        }
    }

    editingBriefingTarget?.let { isMorning ->
        val initialClock = if (isMorning) {
            LocalTime.of(settings.morningBriefingHour, settings.morningBriefingMinute)
        } else {
            LocalTime.of(settings.eveningBriefingHour, settings.eveningBriefingMinute)
        }
        GlassClockWheelDialog(
            title = if (isMorning) "早报时间" else "晚报时间",
            date = LocalDate.now(),
            initialTime = initialClock,
            onDismiss = { editingBriefingTarget = null },
            onConfirm = { picked ->
                onUpdateSettings {
                    if (isMorning) {
                        it.copy(morningBriefingHour = picked.hour, morningBriefingMinute = picked.minute)
                    } else {
                        it.copy(eveningBriefingHour = picked.hour, eveningBriefingMinute = picked.minute)
                    }
                }
                editingBriefingTarget = null
            },
        )
    }

    if (showCustomOffsetDialog) {
        CustomAdvanceOffsetDialog(
            onDismiss = { showCustomOffsetDialog = false },
            onConfirm = { offsetMins ->
                onUpdateSettings { s ->
                    s.copy(
                        defaultAdvanceOffsetsMinutes = (s.defaultAdvanceOffsetsMinutes + offsetMins)
                            .distinct()
                            .sortedDescending(),
                    )
                }
                showCustomOffsetDialog = false
            },
        )
    }

    if (showClearCompletedConfirm) {
        UnifiedGlassConfirmDialog(
            request = buildClearCompletedConfirmRequest(uiState.completedTasks.size),
            onDismiss = { showClearCompletedConfirm = false },
            onConfirm = {
                showClearCompletedConfirm = false
                onClearCompleted()
            },
        )
    }

    pendingDeleteCategory?.let { targetCat ->
        UnifiedGlassConfirmDialog(
            request = buildDeleteCategoryConfirmRequest(targetCat.name),
            onDismiss = { pendingDeleteCategory = null },
            onConfirm = {
                pendingDeleteCategory = null
                onDeleteCategory(targetCat.id)
            },
        )
    }
}

@Composable
private fun CompactToggleTile(
    title: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    onTitleClick: (() -> Unit)? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = LocalASentenceColors.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.canvasBase.copy(alpha = if (colors.isDark) 0.38f else 0.55f))
            .border(1.dp, colors.glassBorderEnd.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .let { if (onTitleClick != null) it.clickable(onClick = onTitleClick) else it }
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 6.dp),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsPillChip(
    label: String,
    selected: Boolean,
    gradientColors: List<Color>,
    onClick: () -> Unit,
) {
    GlassOptionPill(
        text = label,
        selected = selected,
        gradientColors = gradientColors,
        onClick = onClick,
    )
}

@Composable
private fun PermissionRow(
    title: String,
    granted: Boolean,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    val colors = LocalASentenceColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp), color = colors.textPrimary)
            if (!subtitle.isNullOrBlank()) {
                Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
            }
        }
        Spacer(Modifier.width(8.dp))
        val pillColor = if (granted) colors.upcomingColor else colors.overdueColor
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(pillColor.copy(alpha = 0.16f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                text = if (granted) "已开启" else "去开启",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = pillColor,
            )
        }
    }
}

@Composable
private fun HyperOsManualRow(
    title: String,
    confirmed: Boolean,
    subtitle: String? = null,
    onJump: () -> Unit,
    onToggleConfirm: (Boolean) -> Unit,
) {
    val colors = LocalASentenceColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onJump)
                .padding(vertical = 3.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp), color = colors.textPrimary)
                Text(text = "去设置 >", style = MaterialTheme.typography.labelSmall, color = colors.accentPrimary)
            }
            if (!subtitle.isNullOrBlank()) {
                Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = confirmed, onCheckedChange = onToggleConfirm)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryEditorDialog(
    initial: CategoryEntity,
    onDismiss: () -> Unit,
    onSave: (CategoryEntity) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val colors = LocalASentenceColors.current
    var name by remember { mutableStateOf(initial.name) }
    var keywords by remember { mutableStateOf(initial.keywordsCsv) }
    var token by remember { mutableStateOf(initial.colorToken) }

    DynamicGlassModal(onDismiss = onDismiss, urgencyTier = UrgencyTier.SOON) {
        Text(
            text = if (initial.id == 0L) "新增分类" else "编辑：${initial.name}",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = colors.textPrimary,
        )
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("名称") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = keywords,
            onValueChange = { keywords = it },
            label = { Text("关键词") },
            minLines = 2,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CategoryColorToken.entries.forEach { entry ->
                val (c1, c2) = categoryGradientColors(entry.name, colors.isDark)
                SettingsPillChip(
                    label = entry.label,
                    selected = token == entry.name,
                    gradientColors = listOf(c1, c2),
                    onClick = { token = entry.name },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onDelete != null) {
                TextButton(onClick = onDelete) { Text("删除", color = colors.overdueColor) }
            } else {
                Spacer(Modifier.width(1.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) { Text("取消", color = colors.textMuted) }
                Spacer(Modifier.width(6.dp))
                GradientPillButton(
                    text = "保存",
                    gradient = Brush.linearGradient(colors.soonGradient),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    onClick = {
                        if (name.isNotBlank()) {
                            onSave(initial.copy(name = name.trim(), keywordsCsv = keywords.trim(), colorToken = token))
                        }
                    },
                )
            }
        }
    }
}
