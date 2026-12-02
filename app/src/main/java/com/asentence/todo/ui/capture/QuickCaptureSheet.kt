package com.asentence.todo.ui.capture

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.asentence.todo.R
import com.asentence.todo.data.local.CategoryEntity
import com.asentence.todo.data.local.TaskWithDetails
import com.asentence.todo.data.model.ExtractedLink
import com.asentence.todo.data.model.RepeatRule
import com.asentence.todo.data.prefs.AppSettings
import com.asentence.todo.data.repository.TaskSaveRequest
import com.asentence.todo.domain.parser.LocalMessageParser
import com.asentence.todo.domain.parser.ParsedTaskDraft
import com.asentence.todo.domain.parser.ParsedTimeCandidate
import com.asentence.todo.domain.time.CountdownFormatter
import com.asentence.todo.domain.time.UrgencyTier
import com.asentence.todo.system.PermissionAuditState
import com.asentence.todo.ui.components.CustomAdvanceOffsetDialog
import com.asentence.todo.ui.components.GlassCard
import com.asentence.todo.ui.components.GlassClockWheelDialog
import com.asentence.todo.ui.components.GlassDateTimeFlowDialog
import com.asentence.todo.ui.components.GlassOptionPill
import com.asentence.todo.ui.components.GradientPillButton
import com.asentence.todo.ui.components.RawContentReaderDialog
import com.asentence.todo.ui.components.pressSpringScale
import com.asentence.todo.ui.theme.LocalASentenceColors
import com.asentence.todo.ui.theme.categoryGradientColors
import com.asentence.todo.ui.theme.urgencyGradientColors
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

data class ComposerBanner(
    val message: String,
    val showPasteButton: Boolean = false,
)

private val CORE_ADVANCE_PRESETS = listOf(720, 120, 60, 30)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskComposerSheet(
    categories: List<CategoryEntity>,
    settings: AppSettings,
    parser: LocalMessageParser,
    initialText: String?,
    onDismiss: () -> Unit,
    onSave: (TaskSaveRequest) -> Unit,
    modifier: Modifier = Modifier,
    editingTask: TaskWithDetails? = null,
    banner: ComposerBanner? = null,
    permissionAudit: PermissionAuditState? = null,
    onOpenPermissionSettings: (() -> Unit)? = null,
    onRequestClipboardPaste: (() -> String?)? = null,
    onClearText: ((String) -> Unit)? = null,
    onSaveAndContinue: ((TaskSaveRequest) -> Unit)? = null,
    onSaveBatch: ((List<TaskSaveRequest>) -> Unit)? = null,
    onUpdateSettings: (((AppSettings) -> AppSettings) -> Unit)? = null,
    onUserEdited: (() -> Unit)? = null,
) {
    val colors = LocalASentenceColors.current
    val context = LocalContext.current
    val taskId = editingTask?.task?.id
    val titleFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val windowInfo = LocalWindowInfo.current

    var isSubmitting by remember(taskId, initialText) { mutableStateOf(false) }
    val initialRawValue = remember(taskId, initialText) {
        editingTask?.task?.rawContent ?: initialText.orEmpty()
    }
    val initialTitleValue = remember(taskId, initialText) {
        editingTask?.task?.title.orEmpty()
    }
    var rawText by remember(taskId, initialText) {
        mutableStateOf(initialRawValue)
    }
    var title by remember(taskId, initialText) {
        mutableStateOf(initialTitleValue)
    }
    var titleManuallyEdited by remember(taskId, initialText) {
        mutableStateOf(editingTask != null)
    }
    var rawSyncedWithTitle by remember(taskId, initialText) {
        mutableStateOf(
            if (editingTask != null) {
                initialRawValue.isBlank() || initialRawValue.trim() == initialTitleValue.trim()
            } else {
                initialText.isNullOrBlank()
            },
        )
    }
    var selectedCategoryId by remember(taskId, initialText) {
        mutableStateOf(editingTask?.task?.categoryId)
    }
    var categoryManuallyEdited by remember(taskId, initialText) {
        mutableStateOf(editingTask != null)
    }
    var targetMillis by remember(taskId, initialText) {
        mutableStateOf(editingTask?.task?.targetTimeMillis)
    }
    var isDeadline by remember(taskId, initialText) {
        mutableStateOf(
            if (editingTask != null) {
                editingTask.task.deadlineAtMillis != null
            } else {
                settings.defaultAsDeadline
            },
        )
    }
    var deadlineToggledInSession by remember(taskId, initialText) {
        mutableStateOf(false)
    }
    var userLockedTime by remember(taskId, initialText) {
        mutableStateOf(false)
    }
    var lockedAtTimeSignature by remember(taskId, initialText) {
        mutableStateOf<String?>(null)
    }
    var lockedAtTimePhrase by remember(taskId, initialText) {
        mutableStateOf<String?>(null)
    }
    var lastTitleTimeSignature by remember(taskId, initialText) {
        mutableStateOf<String?>(null)
    }
    var lastParsedTitleText by remember(taskId, initialText) {
        mutableStateOf(initialTitleValue)
    }
    var editInitialSeeded by remember(taskId, initialText) {
        mutableStateOf(false)
    }
    var selectedOffsets by remember(taskId, initialText) {
        val explicitOffsets = editingTask?.task?.parsedAdvanceOffsets()
        val existingOffsets = editingTask?.reminders?.mapNotNull { it.offsetMinutes }?.distinct()
        val initial = when {
            explicitOffsets != null -> explicitOffsets
            !existingOffsets.isNullOrEmpty() -> existingOffsets
            else -> settings.defaultAdvanceOffsetsMinutes
        }
        mutableStateOf(initial)
    }
    var customOffsets by remember(taskId, initialText) {
        val initialCustom = (
            (editingTask?.reminders?.mapNotNull { it.offsetMinutes }.orEmpty()) +
                settings.defaultAdvanceOffsetsMinutes
            ).distinct().filter { it !in CORE_ADVANCE_PRESETS && it > 0 }
        mutableStateOf(initialCustom)
    }
    var isStrongAlarm by remember(taskId, initialText) {
        mutableStateOf(
            if (editingTask != null) editingTask.task.isStrongAlarm else settings.defaultStrongAlarm,
        )
    }
    var alarmToggledInSession by remember(taskId, initialText) {
        mutableStateOf(false)
    }
    var dailyStrongAlarmMinute by remember(taskId, initialText) {
        mutableStateOf(editingTask?.task?.dailyStrongAlarmMinute)
    }
    var repeatRule by remember(taskId, initialText) {
        mutableStateOf(editingTask?.task?.repeatRule ?: RepeatRule.NONE)
    }
    var repeatToggledInSession by remember(taskId, initialText) {
        mutableStateOf(false)
    }
    var extractedLinks by remember(taskId, initialText) {
        mutableStateOf(editingTask?.task?.extractedLinks().orEmpty())
    }
    var matchedTimePhrase by remember(taskId, initialText) {
        mutableStateOf<String?>(null)
    }
    var wasAutoCorrected by remember(taskId, initialText) {
        mutableStateOf(false)
    }
    var correctionNote by remember(taskId, initialText) {
        mutableStateOf<String?>(null)
    }
    var candidateTimes by remember(taskId, initialText) {
        mutableStateOf<List<ParsedTimeCandidate>>(emptyList())
    }
    var selectedCandidateIndex by remember(taskId, initialText) {
        mutableIntStateOf(0)
    }

    // Floating modal states
    var showRawReaderDialog by remember { mutableStateOf(false) }
    var showDateTimeFlow by remember { mutableStateOf(false) }
    var showCustomAdvancePicker by remember { mutableStateOf(false) }
    var showDailyStrongAlarmPicker by remember { mutableStateOf(false) }
    var repeatDropdownOpen by remember { mutableStateOf(false) }

    fun applyParsed(
        text: String,
        updateTitle: Boolean = true,
        fromTitleInput: Boolean = false,
        forceUnlockTime: Boolean = false,
    ) {
        val parsed = parser.parse(
            rawText = text,
            categories = categories,
            strongAlarmKeywords = settings.strongAlarmKeywords,
        )
        val newSig = parsedTimeSignatureOf(parsed)
        if (parsed.extractedLinks.isNotEmpty() || rawSyncedWithTitle || !fromTitleInput) {
            extractedLinks = parsed.extractedLinks
        }
        if (updateTitle && !titleManuallyEdited) {
            title = parsed.suggestedTitle
        }

        val decision = evaluateComposerTimeSync(
            text = text,
            parsed = parsed,
            fromTitleInput = fromTitleInput,
            isEditingExisting = editingTask != null,
            rawSyncedWithTitle = rawSyncedWithTitle,
            forceUnlockTime = forceUnlockTime,
            userLockedTime = userLockedTime,
            lockedAtTimeSignature = lockedAtTimeSignature,
            lockedAtTimePhrase = lockedAtTimePhrase,
            lastTitleTimeSignature = lastTitleTimeSignature,
            lastParsedTitleText = lastParsedTitleText,
        )

        userLockedTime = decision.nextUserLockedTime
        lockedAtTimeSignature = decision.nextLockedAtTimeSignature
        lockedAtTimePhrase = decision.nextLockedAtTimePhrase

        if (!decision.nextUserLockedTime) {
            if (parsed.detectedTriggerAtMillis != null && decision.shouldApplyDetectedTime) {
                targetMillis = parsed.detectedTriggerAtMillis
                matchedTimePhrase = parsed.matchedTimePhrase
                wasAutoCorrected = parsed.wasAutoCorrected
                correctionNote = parsed.correctionNote
                candidateTimes = parsed.candidateTimes
                selectedCandidateIndex = 0
                if (!deadlineToggledInSession) {
                    isDeadline = settings.defaultAsDeadline || parsed.isDeadline
                }
                if (!repeatToggledInSession) {
                    repeatRule = parsed.repeatRule
                }
            } else if (parsed.detectedTriggerAtMillis == null) {
                if (decision.shouldClearTimeWhenEmpty) {
                    targetMillis = null
                    matchedTimePhrase = null
                    wasAutoCorrected = false
                    correctionNote = null
                    candidateTimes = emptyList()
                    selectedCandidateIndex = 0
                    if (!deadlineToggledInSession) {
                        isDeadline = settings.defaultAsDeadline
                    }
                    if (!repeatToggledInSession) {
                        repeatRule = parsed.repeatRule
                    }
                } else if (fromTitleInput) {
                    matchedTimePhrase = null
                    wasAutoCorrected = false
                    correctionNote = null
                    candidateTimes = emptyList()
                    selectedCandidateIndex = 0
                }
            }
        }

        if (!alarmToggledInSession) {
            if (editingTask == null) {
                isStrongAlarm = settings.defaultStrongAlarm || parsed.suggestStrongAlarm
            } else if (parsed.suggestStrongAlarm) {
                isStrongAlarm = true
            }
        }
        if (editingTask == null && !repeatToggledInSession && !decision.nextUserLockedTime && parsed.detectedTriggerAtMillis == null) {
            repeatRule = parsed.repeatRule
        }
        if (editingTask == null && !categoryManuallyEdited && parsed.suggestedCategoryId != null && (rawSyncedWithTitle || !fromTitleInput)) {
            selectedCategoryId = parsed.suggestedCategoryId
        }
        if (selectedCategoryId == null && categories.isNotEmpty()) {
            selectedCategoryId = categories.first().id
        }
        if (fromTitleInput) {
            lastTitleTimeSignature = newSig
            lastParsedTitleText = text
        }
    }

    fun buildSingleSaveRequest(): TaskSaveRequest {
        val effectiveRaw = rawText.ifBlank { title }
        val effectiveTitle = title.ifBlank { effectiveRaw.lineSequence().firstOrNull().orEmpty().take(34) }
        val effectiveStrongAlarm = targetMillis != null && isDeadline && isStrongAlarm
        val effectiveDailyStrongAlarm = if (targetMillis != null && isDeadline) dailyStrongAlarmMinute else null
        val effectiveRepeatRule = if (targetMillis != null && isDeadline) RepeatRule.NONE else repeatRule
        return TaskSaveRequest(
            editingTaskId = editingTask?.task?.id,
            title = effectiveTitle,
            rawContent = effectiveRaw,
            categoryId = selectedCategoryId ?: categories.firstOrNull()?.id,
            links = extractedLinks,
            deadlineAtMillis = if (isDeadline) targetMillis else null,
            singleRemindAtMillis = if (!isDeadline) targetMillis else null,
            advanceOffsetsMinutes = if (isDeadline) selectedOffsets else emptyList(),
            isStrongAlarm = effectiveStrongAlarm,
            dailyStrongAlarmMinute = effectiveDailyStrongAlarm,
            repeatRule = effectiveRepeatRule,
        )
    }

    LaunchedEffect(taskId, initialText, categories.size) {
        if (editingTask == null) {
            val sourceText = if (!initialText.isNullOrBlank() && rawText.isBlank()) {
                rawText = initialText
                initialText
            } else {
                rawText
            }
            if (sourceText.isNotBlank()) {
                applyParsed(
                    text = sourceText,
                    updateTitle = !titleManuallyEdited,
                    fromTitleInput = rawSyncedWithTitle,
                )
            } else if (selectedCategoryId == null && categories.isNotEmpty()) {
                selectedCategoryId = categories.first().id
            }
        } else if (!editInitialSeeded) {
            editInitialSeeded = true
            val titleParsed = parser.parse(
                rawText = editingTask.task.title,
                categories = categories,
                strongAlarmKeywords = settings.strongAlarmKeywords,
            )
            lastTitleTimeSignature = parsedTimeSignatureOf(titleParsed)
            lastParsedTitleText = editingTask.task.title
            if (titleParsed.matchedTimePhrase != null && editingTask.task.targetTimeMillis != null) {
                matchedTimePhrase = titleParsed.matchedTimePhrase
                wasAutoCorrected = titleParsed.wasAutoCorrected
                correctionNote = titleParsed.correctionNote
            }
        }
    }

    LaunchedEffect(taskId, initialText, windowInfo) {
        if (editingTask == null && initialText.isNullOrBlank() && rawText.isBlank()) {
            if (!windowInfo.isWindowFocused) {
                snapshotFlow { windowInfo.isWindowFocused }.first { it }
            }
            runCatching {
                titleFocusRequester.requestFocus()
                keyboardController?.show()
            }
        }
    }

    val activeTier = remember(targetMillis, isDeadline, isStrongAlarm) {
        if (targetMillis != null) {
            CountdownFormatter.format(targetMillis, isDeadline).tier
        } else if (isStrongAlarm) {
            UrgencyTier.CRITICAL
        } else {
            UrgencyTier.SOON
        }
    }

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 24.dp,
        elevated = true,
        opaqueFrost = true,
        urgencyTier = activeTier,
        enableDynamicGlow = true,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Compact Pinned Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(colors.soonGradient)),
                    )
                    Text(
                        text = if (editingTask == null) "拾言快记" else "编辑",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary,
                    )
                    if (matchedTimePhrase != null) {
                        val badgeText = when {
                            candidateTimes.size > 1 -> "${candidateTimes.size}个时间"
                            wasAutoCorrected && targetMillis != null ->
                                "纠错→${CountdownFormatter.formatDateTimeLabel(targetMillis!!)}"
                            else -> matchedTimePhrase!!
                        }
                        val badgeColor = if (wasAutoCorrected && candidateTimes.size <= 1) {
                            colors.upcomingColor
                        } else {
                            colors.accentPrimary
                        }
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = badgeColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(badgeColor.copy(alpha = 0.14f))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (onRequestClipboardPaste != null) {
                        TextButton(
                            onClick = {
                                val clip = onRequestClipboardPaste().orEmpty()
                                if (clip.isNotBlank()) {
                                    onUserEdited?.invoke()
                                    titleManuallyEdited = false
                                    rawSyncedWithTitle = false
                                    deadlineToggledInSession = false
                                    alarmToggledInSession = false
                                    repeatToggledInSession = false
                                    categoryManuallyEdited = false
                                    rawText = clip
                                    applyParsed(clip, updateTitle = true, fromTitleInput = false, forceUnlockTime = true)
                                    lastTitleTimeSignature = parsedTimeSignatureOf(
                                        parser.parse(title, categories, settings.strongAlarmKeywords),
                                    )
                                    lastParsedTitleText = title
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_paste),
                                contentDescription = "粘贴",
                                modifier = Modifier.size(14.dp),
                                tint = colors.accentPrimary,
                            )
                            Spacer(Modifier.width(3.dp))
                            Text("粘贴", fontSize = 12.sp, color = colors.accentPrimary)
                        }
                    }

                    val hasRawContent = rawText.isNotBlank()
                    Text(
                        text = "原文",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (hasRawContent) colors.accentSecondary else colors.textSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.accentSecondary.copy(alpha = if (hasRawContent) 0.18f else 0.08f))
                            .clickable { showRawReaderDialog = true }
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                    )

                    if (rawText.isNotEmpty() || title.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                onClearText?.invoke(rawText)
                                rawText = ""
                                title = ""
                                titleManuallyEdited = false
                                rawSyncedWithTitle = true
                                userLockedTime = false
                                lockedAtTimeSignature = null
                                lockedAtTimePhrase = null
                                lastTitleTimeSignature = null
                                lastParsedTitleText = ""
                                deadlineToggledInSession = false
                                alarmToggledInSession = false
                                categoryManuallyEdited = false
                                repeatToggledInSession = false
                                targetMillis = null
                                isDeadline = settings.defaultAsDeadline
                                isStrongAlarm = settings.defaultStrongAlarm
                                dailyStrongAlarmMinute = null
                                repeatRule = RepeatRule.NONE
                                selectedOffsets = settings.defaultAdvanceOffsetsMinutes
                                extractedLinks = emptyList()
                                matchedTimePhrase = null
                                wasAutoCorrected = false
                                correctionNote = null
                                candidateTimes = emptyList()
                                selectedCandidateIndex = 0
                            },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_clear),
                                contentDescription = "清空",
                                tint = colors.textMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "关闭",
                            tint = colors.textMuted,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }

            // One-screen compact body (scroll retained purely as safety valve on short split-screen)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (banner != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.upcomingColor.copy(alpha = 0.14f))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = banner.message,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.upcomingColor,
                        )
                    }
                }

                // Title field (zero placeholder clutter)
                OutlinedTextField(
                    value = title,
                    onValueChange = { newTitle ->
                        onUserEdited?.invoke()
                        title = newTitle
                        titleManuallyEdited = true
                        if (newTitle.isEmpty()) {
                            if (editingTask == null) {
                                rawSyncedWithTitle = true
                                rawText = ""
                                extractedLinks = emptyList()
                                targetMillis = null
                                isDeadline = settings.defaultAsDeadline
                                isStrongAlarm = settings.defaultStrongAlarm
                                repeatRule = RepeatRule.NONE
                                categoryManuallyEdited = false
                            } else if (rawSyncedWithTitle) {
                                rawText = ""
                            }
                            userLockedTime = false
                            lockedAtTimeSignature = null
                            lockedAtTimePhrase = null
                            lastTitleTimeSignature = null
                            lastParsedTitleText = ""
                            deadlineToggledInSession = false
                            repeatToggledInSession = false
                            matchedTimePhrase = null
                            wasAutoCorrected = false
                            correctionNote = null
                            candidateTimes = emptyList()
                            selectedCandidateIndex = 0
                        } else {
                            if (rawSyncedWithTitle) {
                                rawText = newTitle
                            }
                            applyParsed(newTitle, updateTitle = false, fromTitleInput = true)
                        }
                    },
                    label = { Text("标题") },
                    minLines = 1,
                    maxLines = 2,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accentPrimary,
                        unfocusedBorderColor = colors.glassBorderEnd,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary,
                        focusedLabelColor = colors.accentPrimary,
                        unfocusedLabelColor = colors.textMuted,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(titleFocusRequester),
                )

                // Multi-time switcher & 1-tap split (only when >= 2 detected)
                if (candidateTimes.size > 1) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.accentPrimary.copy(alpha = 0.08f))
                            .border(1.dp, colors.accentPrimary.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "共 ${candidateTimes.size} 个时间",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.accentPrimary,
                            )
                            if (editingTask == null && onSaveBatch != null) {
                                Text(
                                    text = "拆分为 ${candidateTimes.size} 条",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Brush.linearGradient(colors.soonGradient))
                                        .clickable {
                                            if (isSubmitting) return@clickable
                                            isSubmitting = true
                                            val effectiveRaw = rawText.ifBlank { title }
                                            val requests = candidateTimes.map { candidate ->
                                                val clauseParsed = parser.parse(
                                                    rawText = candidate.contextSnippet,
                                                    categories = categories,
                                                    strongAlarmKeywords = settings.strongAlarmKeywords,
                                                )
                                                val useDeadline = if (deadlineToggledInSession) {
                                                    isDeadline
                                                } else {
                                                    isDeadline || candidate.isDeadline
                                                }
                                                val useStrongAlarm = useDeadline && if (alarmToggledInSession) {
                                                    isStrongAlarm
                                                } else {
                                                    isStrongAlarm || clauseParsed.suggestStrongAlarm
                                                }
                                                val useDailyStrongAlarm = if (useDeadline) dailyStrongAlarmMinute else null
                                                val useRepeatRule = if (useDeadline) RepeatRule.NONE else candidate.repeatRule
                                                TaskSaveRequest(
                                                    title = candidate.suggestedTitle,
                                                    rawContent = candidate.contextSnippet.ifBlank { effectiveRaw },
                                                    categoryId = selectedCategoryId
                                                        ?: clauseParsed.suggestedCategoryId
                                                        ?: categories.firstOrNull()?.id,
                                                    links = clauseParsed.extractedLinks.ifEmpty { extractedLinks },
                                                    deadlineAtMillis = if (useDeadline) candidate.triggerAtMillis else null,
                                                    singleRemindAtMillis = if (!useDeadline) candidate.triggerAtMillis else null,
                                                    advanceOffsetsMinutes = if (useDeadline) selectedOffsets else emptyList(),
                                                    isStrongAlarm = useStrongAlarm,
                                                    dailyStrongAlarmMinute = useDailyStrongAlarm,
                                                    repeatRule = useRepeatRule,
                                                )
                                            }
                                            onSaveBatch(requests)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 3.dp),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .let { if (candidateTimes.size > 3) it.horizontalScroll(rememberScrollState()) else it },
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            candidateTimes.forEachIndexed { idx, candidate ->
                                val selected = idx == selectedCandidateIndex
                                GlassOptionPill(
                                    text = "${candidate.matchedPhrase}·${candidate.suggestedTitle.take(6)}",
                                    selected = selected,
                                    gradientColors = colors.soonGradient,
                                    modifier = if (candidateTimes.size <= 3) Modifier.weight(1f) else Modifier,
                                    onClick = {
                                        selectedCandidateIndex = idx
                                        userLockedTime = true
                                        lockedAtTimeSignature = lastTitleTimeSignature
                                        lockedAtTimePhrase = matchedTimePhrase
                                        targetMillis = candidate.triggerAtMillis
                                        if (!deadlineToggledInSession) {
                                            isDeadline = settings.defaultAsDeadline || candidate.isDeadline
                                        }
                                        matchedTimePhrase = candidate.matchedPhrase
                                        wasAutoCorrected = candidate.wasAutoCorrected
                                        correctionNote = candidate.correctionNote
                                        if (!repeatToggledInSession) {
                                            repeatRule = candidate.repeatRule
                                        }
                                        if (!titleManuallyEdited) {
                                            title = candidate.suggestedTitle
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                // Links preview bar (only if non-empty)
                if (extractedLinks.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        extractedLinks.forEach { link ->
                            LinkPreviewChip(link = link) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, link.url.toUri()).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // Minimal DDL Time Bar: recognized/picked DDL chip (with '×' clear) alongside "自选时间"
                val currentTarget = targetMillis
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (currentTarget != null) {
                        val timeColors = urgencyGradientColors(activeTier, colors)
                        val timeShape = remember { RoundedCornerShape(12.dp) }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(timeShape)
                                .background(
                                    Brush.linearGradient(
                                        timeColors.map { it.copy(alpha = if (colors.isDark) 0.20f else 0.13f) },
                                    ),
                                )
                                .border(
                                    1.dp,
                                    Brush.linearGradient(timeColors.map { it.copy(alpha = 0.78f) }),
                                    timeShape,
                                )
                                .clickable { showDateTimeFlow = true }
                                .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_schedule),
                                contentDescription = null,
                                tint = timeColors.first(),
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "${CountdownFormatter.formatDateTimeLabel(currentTarget)}${if (isDeadline) " 截止" else ""}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = timeColors.first(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(timeColors.first().copy(alpha = 0.14f))
                                    .clickable {
                                        userLockedTime = true
                                        lockedAtTimeSignature = lastTitleTimeSignature
                                        lockedAtTimePhrase = matchedTimePhrase
                                        targetMillis = null
                                        matchedTimePhrase = null
                                        wasAutoCorrected = false
                                        correctionNote = null
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription = "清除时间",
                                    tint = timeColors.first(),
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                        }
                    }

                    val pickInteraction = remember { MutableInteractionSource() }
                    val pickShape = remember { RoundedCornerShape(12.dp) }
                    Row(
                        modifier = Modifier
                            .let { if (currentTarget == null) it.weight(1f) else it }
                            .pressSpringScale(pickInteraction, pressedScale = 0.95f)
                            .clip(pickShape)
                            .background(
                                Brush.linearGradient(
                                    colors.soonGradient.map { it.copy(alpha = if (colors.isDark) 0.20f else 0.12f) },
                                ),
                            )
                            .border(
                                1.dp,
                                Brush.linearGradient(colors.soonGradient.map { it.copy(alpha = 0.72f) }),
                                pickShape,
                            )
                            .clickable(interactionSource = pickInteraction, indication = null) {
                                showDateTimeFlow = true
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_schedule),
                            contentDescription = null,
                            tint = colors.accentPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "自选时间",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.accentPrimary,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }

                    if (currentTarget == null || !isDeadline) {
                        RepeatRuleSelectorBox(
                            repeatRule = repeatRule,
                            expanded = repeatDropdownOpen,
                            onExpandedChange = { repeatDropdownOpen = it },
                            onSelectRule = { option ->
                                repeatToggledInSession = true
                                repeatRule = option
                                repeatDropdownOpen = false
                            },
                        )
                    }
                }

                // DDL Switch + Advance Reminder Chips + Advance-Only Strong Alarm Check Box
                AnimatedVisibility(
                    visible = currentTarget != null,
                    enter = fadeIn(tween(110)) + expandVertically(tween(130)),
                    exit = fadeOut(tween(90)) + shrinkVertically(tween(110)),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "作为截止时间并提前提醒",
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                                color = colors.textPrimary,
                            )
                            Switch(
                                checked = isDeadline,
                                onCheckedChange = { checked ->
                                    deadlineToggledInSession = true
                                    isDeadline = checked
                                },
                            )
                        }

                        if (isDeadline) {
                            val allOffsets = remember(customOffsets) {
                                (CORE_ADVANCE_PRESETS + customOffsets).distinct().sortedDescending()
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                allOffsets.forEach { mins ->
                                    val selected = mins in selectedOffsets
                                    val shortLabel = CountdownFormatter.formatAdvanceOffsetLabel(mins)
                                        .removePrefix("提前")
                                    GlassOptionPill(
                                        text = shortLabel,
                                        selected = selected,
                                        gradientColors = colors.criticalGradient,
                                        onClick = {
                                            selectedOffsets = if (selected) {
                                                selectedOffsets - mins
                                            } else {
                                                (selectedOffsets + mins).distinct().sortedDescending()
                                            }
                                        },
                                    )
                                }
                                GlassOptionPill(
                                    text = "自定义",
                                    selected = false,
                                    gradientColors = colors.soonGradient,
                                    onClick = { showCustomAdvancePicker = true },
                                )
                            }

                            // Strong alarm lives inside the Advance Reminders section (never triggers at DDL arrival)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val alarmGradient = colors.overdueGradient
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (isStrongAlarm) {
                                                Brush.linearGradient(
                                                    alarmGradient.map { it.copy(alpha = if (colors.isDark) 0.22f else 0.14f) },
                                                )
                                            } else {
                                                Brush.linearGradient(listOf(colors.glassSurface, colors.glassSurface))
                                            },
                                        )
                                        .border(
                                            1.dp,
                                            if (isStrongAlarm) {
                                                Brush.linearGradient(alarmGradient.map { it.copy(alpha = 0.78f) })
                                            } else {
                                                Brush.linearGradient(listOf(colors.glassBorderEnd, colors.glassBorderEnd))
                                            },
                                            RoundedCornerShape(12.dp),
                                        )
                                        .clickable {
                                            alarmToggledInSession = true
                                            isStrongAlarm = !isStrongAlarm
                                        }
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(15.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .let { m ->
                                                if (isStrongAlarm) {
                                                    m.background(Brush.linearGradient(alarmGradient))
                                                } else {
                                                    m.border(1.2.dp, colors.textMuted, RoundedCornerShape(4.dp))
                                                }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (isStrongAlarm) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_check),
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(11.dp),
                                            )
                                        }
                                    }
                                    Icon(
                                        painter = painterResource(R.drawable.ic_alarm),
                                        contentDescription = null,
                                        tint = if (isStrongAlarm) alarmGradient.first() else colors.textMuted,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = "提前强闹钟提醒",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (isStrongAlarm) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        color = if (isStrongAlarm) alarmGradient.first() else colors.textSecondary,
                                        maxLines = 1,
                                    )
                                }

                                DailyStrongAlarmSelectorBox(
                                    dailyAlarmMinute = dailyStrongAlarmMinute,
                                    onOpenPicker = { showDailyStrongAlarmPicker = true },
                                    onClear = { dailyStrongAlarmMinute = null },
                                )
                            }
                        }
                    }
                }

                // Inline permission warning when missing requirements
                val effectiveStrongAlarmSelected = currentTarget != null && isDeadline && (isStrongAlarm || dailyStrongAlarmMinute != null)
                val permissionGapItems = when {
                    permissionAudit == null -> emptyList()
                    effectiveStrongAlarmSelected -> permissionAudit.missingStrongAlarmRequirements
                    currentTarget != null && !permissionAudit.exactAlarmGranted -> listOf("精确定时闹钟")
                    currentTarget != null && !permissionAudit.batteryOptimizationIgnored -> listOf("省电策略：无限制")
                    else -> emptyList()
                }
                if (permissionGapItems.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.overdueColor.copy(alpha = 0.14f))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "缺权限：${permissionGapItems.joinToString("、")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.overdueColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (onOpenPermissionSettings != null) {
                            Text(
                                text = "放行",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.overdueColor,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.overdueColor.copy(alpha = 0.18f))
                                    .clickable(onClick = onOpenPermissionSettings)
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }

                // Compact Single-Line Category Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    categories.forEach { cat ->
                        val selected = cat.id == selectedCategoryId
                        val (c1, c2) = categoryGradientColors(cat.colorToken, colors.isDark)
                        GlassOptionPill(
                            text = cat.name,
                            selected = selected,
                            gradientColors = listOf(c1, c2),
                            onClick = {
                                categoryManuallyEdited = true
                                selectedCategoryId = cat.id
                            },
                        )
                    }
                }
            }

            // Sticky Compact Bottom Action Bar
            HorizontalDivider(
                color = colors.glassBorderEnd.copy(alpha = 0.5f),
                thickness = 0.8.dp,
            )
            val canSave = title.isNotBlank() || rawText.isNotBlank()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val footerTarget = targetMillis
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                ) {
                    if (footerTarget == null) {
                        Text(
                            text = "未设时间",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textMuted,
                            maxLines = 1,
                        )
                    } else {
                        val countdown = CountdownFormatter.format(footerTarget, isDeadline)
                        val footerAlarm = isDeadline && (isStrongAlarm || dailyStrongAlarmMinute != null)
                        val alarmSuffix = when {
                            isDeadline && dailyStrongAlarmMinute != null && isStrongAlarm ->
                                " · 每日${CountdownFormatter.formatTimeOfDay(dailyStrongAlarmMinute!!)}+提前强闹"
                            isDeadline && dailyStrongAlarmMinute != null ->
                                " · 每日${CountdownFormatter.formatTimeOfDay(dailyStrongAlarmMinute!!)}强闹"
                            isDeadline && isStrongAlarm -> " · 强闹钟"
                            else -> ""
                        }
                        Text(
                            text = "${CountdownFormatter.formatDateTimeLabel(footerTarget)}$alarmSuffix",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (footerAlarm) colors.overdueColor else colors.accentPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = countdown.text,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (editingTask == null && onSaveAndContinue != null) {
                        Text(
                            text = "再记一条",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (canSave) colors.accentPrimary else colors.textMuted.copy(alpha = 0.45f),
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .border(
                                    1.dp,
                                    if (canSave) colors.accentPrimary.copy(alpha = 0.45f) else colors.glassBorderEnd.copy(alpha = 0.45f),
                                    RoundedCornerShape(999.dp),
                                )
                                .clickable(enabled = canSave && !isSubmitting) {
                                    isSubmitting = true
                                    onSaveAndContinue(buildSingleSaveRequest())
                                }
                                .padding(horizontal = 11.dp, vertical = 9.dp),
                        )
                    }

                    GradientPillButton(
                        text = if (editingTask == null) "保存待办" else "保存修改",
                        iconRes = R.drawable.ic_check,
                        gradient = Brush.linearGradient(
                            colors = if (canSave) {
                                colors.soonGradient
                            } else {
                                listOf(colors.textMuted.copy(alpha = 0.4f), colors.textMuted.copy(alpha = 0.4f))
                            },
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        onClick = {
                            if (!canSave || isSubmitting) return@GradientPillButton
                            isSubmitting = true
                            onSave(buildSingleSaveRequest())
                        },
                    )
                }
            }
        }
    }

    // Separate Reader/Editor Modal for Raw Notification Content (Point 5)
    if (showRawReaderDialog) {
        RawContentReaderDialog(
            title = title.ifBlank { "通知原文" },
            initialText = rawText.ifBlank { title },
            links = extractedLinks,
            editable = true,
            onDismiss = { showRawReaderDialog = false },
            onOpenLink = { url ->
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, url.toUri()).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        },
                    )
                }
            },
            onRequestClipboardPaste = onRequestClipboardPaste,
            onConfirmEdit = { updatedRaw ->
                rawSyncedWithTitle = updatedRaw.trim() == title.trim()
                rawText = updatedRaw
                deadlineToggledInSession = false
                alarmToggledInSession = false
                repeatToggledInSession = false
                applyParsed(updatedRaw, updateTitle = !titleManuallyEdited, fromTitleInput = false, forceUnlockTime = true)
                showRawReaderDialog = false
            },
        )
    }

    // Custom Dynamic Date Calendar -> Auto-Transition Circular Clock Dialog
    if (showDateTimeFlow) {
        val zone = ZoneId.systemDefault()
        val existingDt = targetMillis?.let {
            Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime()
        }
        GlassDateTimeFlowDialog(
            initialDate = existingDt?.toLocalDate() ?: LocalDate.now(zone),
            initialTime = existingDt?.toLocalTime() ?: LocalTime.of(20, 0),
            onDismiss = { showDateTimeFlow = false },
            onConfirm = { pickedDt ->
                userLockedTime = true
                lockedAtTimeSignature = lastTitleTimeSignature
                lockedAtTimePhrase = matchedTimePhrase
                targetMillis = pickedDt.atZone(zone).toInstant().toEpochMilli()
                matchedTimePhrase = null
                wasAutoCorrected = false
                correctionNote = null
                showDateTimeFlow = false
            },
        )
    }

    // Custom Advance Offset Wheel Dialog
    if (showCustomAdvancePicker) {
        CustomAdvanceOffsetDialog(
            onDismiss = { showCustomAdvancePicker = false },
            onConfirm = { offsetMins ->
                if (offsetMins !in CORE_ADVANCE_PRESETS && offsetMins !in customOffsets) {
                    customOffsets = (customOffsets + offsetMins).sortedDescending()
                }
                selectedOffsets = (selectedOffsets + offsetMins).distinct().sortedDescending()
                showCustomAdvancePicker = false
            },
        )
    }

    // Daily Strong Alarm Clock Wheel Dialog
    if (showDailyStrongAlarmPicker) {
        val initialDailyTime = dailyStrongAlarmMinute?.let { mins ->
            LocalTime.of(mins / 60, mins % 60)
        } ?: LocalTime.of(9, 0)
        GlassClockWheelDialog(
            title = "每日强闹钟时间",
            date = LocalDate.now(ZoneId.systemDefault()),
            initialTime = initialDailyTime,
            urgencyTier = UrgencyTier.CRITICAL,
            badgeTextFormatter = { picked ->
                "每日 ${CountdownFormatter.formatTimeOfDay(picked.hour * 60 + picked.minute)} · 截止前响铃"
            },
            onDismiss = { showDailyStrongAlarmPicker = false },
            onConfirm = { picked ->
                dailyStrongAlarmMinute = picked.hour * 60 + picked.minute
                showDailyStrongAlarmPicker = false
            },
        )
    }
}

@Composable
private fun DailyStrongAlarmSelectorBox(
    dailyAlarmMinute: Int?,
    onOpenPicker: () -> Unit,
    onClear: () -> Unit,
) {
    val colors = LocalASentenceColors.current
    val alarmGradient = colors.overdueGradient
    val active = dailyAlarmMinute != null
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (active) {
                    Brush.linearGradient(
                        alarmGradient.map { it.copy(alpha = if (colors.isDark) 0.22f else 0.14f) },
                    )
                } else {
                    Brush.linearGradient(
                        listOf(colors.glassSurface.copy(alpha = 0.7f), colors.glassSurface.copy(alpha = 0.7f)),
                    )
                },
            )
            .border(
                1.dp,
                if (active) {
                    Brush.linearGradient(alarmGradient.map { it.copy(alpha = 0.78f) })
                } else {
                    Brush.linearGradient(listOf(colors.glassBorderEnd, colors.glassBorderEnd))
                },
                RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onOpenPicker)
            .padding(
                start = 10.dp,
                end = if (active) 6.dp else 10.dp,
                top = 7.dp,
                bottom = 7.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_alarm),
            contentDescription = null,
            tint = if (active) alarmGradient.first() else colors.textSecondary,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = if (dailyAlarmMinute != null) {
                "每日 ${CountdownFormatter.formatTimeOfDay(dailyAlarmMinute)}"
            } else {
                "每日强闹"
            },
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (active) alarmGradient.first() else colors.textSecondary,
            maxLines = 1,
            softWrap = false,
        )
        if (active) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(alarmGradient.first().copy(alpha = 0.16f))
                    .clickable(onClick = onClear),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = "关闭每日强闹钟",
                    tint = alarmGradient.first(),
                    modifier = Modifier.size(10.dp),
                )
            }
        }
    }
}

@Composable
private fun RepeatRuleSelectorBox(
    repeatRule: RepeatRule,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelectRule: (RepeatRule) -> Unit,
) {
    val colors = LocalASentenceColors.current
    val repeatActive = repeatRule != RepeatRule.NONE
    Box {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (repeatActive) {
                        colors.accentSecondary.copy(alpha = if (colors.isDark) 0.22f else 0.14f)
                    } else {
                        colors.glassSurface.copy(alpha = 0.7f)
                    },
                )
                .border(
                    1.dp,
                    if (repeatActive) colors.accentSecondary.copy(alpha = 0.72f) else colors.glassBorderEnd,
                    RoundedCornerShape(12.dp),
                )
                .clickable { onExpandedChange(true) }
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_repeat),
                contentDescription = null,
                tint = if (repeatActive) colors.accentSecondary else colors.textSecondary,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = "${repeatRule.label} ▾",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (repeatActive) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = if (repeatActive) colors.accentSecondary else colors.textSecondary,
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            offset = DpOffset((-6).dp, 4.dp),
            shape = RoundedCornerShape(16.dp),
            containerColor = colors.glassSurfaceElevated,
            border = BorderStroke(
                1.dp,
                Brush.linearGradient(
                    listOf(colors.accentSecondary.copy(alpha = 0.65f), colors.accentPrimary.copy(alpha = 0.45f)),
                ),
            ),
        ) {
            RepeatRule.entries.forEach { option ->
                val selected = repeatRule == option
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .let { m ->
                                        if (selected) {
                                            m.background(colors.accentSecondary)
                                        } else {
                                            m.border(1.dp, colors.textMuted, RoundedCornerShape(4.dp))
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_check),
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(10.dp),
                                    )
                                }
                            }
                            Text(
                                text = option.label,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) colors.accentSecondary else colors.textPrimary,
                            )
                        }
                    },
                    onClick = { onSelectRule(option) },
                )
            }
        }
    }
}

@Composable
private fun LinkPreviewChip(link: ExtractedLink, onClick: () -> Unit) {
    val colors = LocalASentenceColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(colors.accentPrimary.copy(alpha = 0.14f))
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
            text = link.label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.accentPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal data class ComposerTimeSyncDecision(
    val nextUserLockedTime: Boolean,
    val nextLockedAtTimeSignature: String?,
    val nextLockedAtTimePhrase: String?,
    val shouldApplyDetectedTime: Boolean,
    val shouldClearTimeWhenEmpty: Boolean,
)

internal fun parsedTimeSignatureOf(parsed: ParsedTaskDraft): String? {
    val millis = parsed.detectedTriggerAtMillis ?: return null
    return "$millis|${parsed.isDeadline}|${parsed.matchedTimePhrase.orEmpty()}|${parsed.repeatRule.name}|${parsed.candidateTimes.size}"
}

/**
 * Resolves how composer title edits, paste/raw edits, and manual time overrides interact so:
 * - Editing an existing task updates deadline when title introduces/changes a time expression while preserving prior schedule if non-time words change;
 * - Direct typing after clipboard prefill, clear, or manual picker still re-activates auto-recognition when a distinct time phrase appears.
 */
internal fun evaluateComposerTimeSync(
    text: String,
    parsed: ParsedTaskDraft,
    fromTitleInput: Boolean,
    isEditingExisting: Boolean,
    rawSyncedWithTitle: Boolean,
    forceUnlockTime: Boolean,
    userLockedTime: Boolean,
    lockedAtTimeSignature: String?,
    lockedAtTimePhrase: String?,
    lastTitleTimeSignature: String?,
    lastParsedTitleText: String,
): ComposerTimeSyncDecision {
    val newSig = parsedTimeSignatureOf(parsed)
    var nextLocked = if (forceUnlockTime) false else userLockedTime
    var nextLockedSig = if (forceUnlockTime) null else lockedAtTimeSignature
    var nextLockedPhrase = if (forceUnlockTime) null else lockedAtTimePhrase

    val isPureDeletion = text.length < lastParsedTitleText.length && isSubsequence(smaller = text, larger = lastParsedTitleText)
    val isShrinkingLockedPhrase = nextLocked && fromTitleInput && isPureDeletion

    val shouldUnlockFromChangedTimeText = nextLocked &&
        newSig != null &&
        newSig != nextLockedSig &&
        !isShrinkingLockedPhrase

    if (shouldUnlockFromChangedTimeText) {
        nextLocked = false
        nextLockedSig = null
        nextLockedPhrase = null
    } else if (nextLocked && newSig == null) {
        nextLockedSig = null
        nextLockedPhrase = null
    }

    val shouldRequireTitleTimeChange = fromTitleInput && (isEditingExisting || !rawSyncedWithTitle)
    val shouldApplyDetectedTime = !nextLocked &&
        parsed.detectedTriggerAtMillis != null &&
        (!shouldRequireTitleTimeChange || newSig != lastTitleTimeSignature)
    val shouldClearTimeWhenEmpty = !nextLocked &&
        parsed.detectedTriggerAtMillis == null &&
        !isEditingExisting &&
        (rawSyncedWithTitle || !fromTitleInput)

    return ComposerTimeSyncDecision(
        nextUserLockedTime = nextLocked,
        nextLockedAtTimeSignature = nextLockedSig,
        nextLockedAtTimePhrase = nextLockedPhrase,
        shouldApplyDetectedTime = shouldApplyDetectedTime,
        shouldClearTimeWhenEmpty = shouldClearTimeWhenEmpty,
    )
}

private fun isSubsequence(smaller: String, larger: String): Boolean {
    if (smaller.isEmpty()) return true
    if (smaller.length >= larger.length) return false
    var i = 0
    for (ch in larger) {
        if (ch == smaller[i]) {
            i++
            if (i == smaller.length) return true
        }
    }
    return false
}
