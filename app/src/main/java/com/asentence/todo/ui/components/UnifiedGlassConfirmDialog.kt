package com.asentence.todo.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asentence.todo.R
import com.asentence.todo.data.local.TaskWithDetails
import com.asentence.todo.data.model.RepeatRule
import com.asentence.todo.data.model.TaskStatus
import com.asentence.todo.domain.time.CountdownFormatter
import com.asentence.todo.domain.time.UrgencyTier
import com.asentence.todo.ui.theme.LocalASentenceColors

enum class UnifiedConfirmKind {
    COMPLETE_TASK,
    DELETE_TASK,
    CLEAR_COMPLETED,
    DELETE_CATEGORY,
}

data class UnifiedConfirmRequest(
    val kind: UnifiedConfirmKind,
    val subjectTitle: String,
    val detailLine: String? = null,
    val hintText: String,
    val urgencyTier: UrgencyTier,
    val confirmLabel: String,
)

fun buildTaskCompleteConfirmRequest(
    details: TaskWithDetails,
    nowMillis: Long = System.currentTimeMillis(),
    fromAlarmScreen: Boolean = false,
): UnifiedConfirmRequest {
    val task = details.task
    val isDeadline = task.deadlineAtMillis != null
    val countdown = CountdownFormatter.format(task.targetTimeMillis, isDeadline, nowMillis)
    val detailParts = buildList {
        if (task.targetTimeMillis != null) {
            add(countdown.text)
            countdown.formattedTargetTime?.let { add(it) }
        }
        details.category?.name?.let { add(it) }
    }
    val hint = when {
        fromAlarmScreen -> "将停止本次响铃及后续所有提醒，并将此待办标记为已完成。若仅需关闭本次闹钟，请选择「停止响铃（保留待办）」。"
        task.deadlineAtMillis == null && task.repeatRule != RepeatRule.NONE ->
            "当前为「${task.repeatRule.label}」周期待办，确认完成后会自动生成下一周期记录，并同步通知栏与小组件。"
        isDeadline && (task.isStrongAlarm || task.hasDailyStrongAlarm()) ->
            "确认完成后将停止强闹钟与通知提醒，并同步更新桌面小组件与通知栏看板。"
        else -> "标记完成后将移入「已完成」，桌面小组件与通知栏会同步更新；也可在底部撤销。"
    }
    return UnifiedConfirmRequest(
        kind = UnifiedConfirmKind.COMPLETE_TASK,
        subjectTitle = task.title.ifBlank { "拾言待办" },
        detailLine = detailParts.takeIf { it.isNotEmpty() }?.joinToString(" · "),
        hintText = hint,
        urgencyTier = countdown.tier,
        confirmLabel = "确认完成",
    )
}

fun buildTaskDeleteConfirmRequest(
    details: TaskWithDetails,
    nowMillis: Long = System.currentTimeMillis(),
): UnifiedConfirmRequest {
    val task = details.task
    val isCompleted = task.status == TaskStatus.COMPLETED
    val isDeadline = task.deadlineAtMillis != null
    val countdown = CountdownFormatter.format(task.targetTimeMillis, isDeadline, nowMillis)
    val detailLine = if (!isCompleted && task.targetTimeMillis != null) {
        buildList {
            add(countdown.text)
            countdown.formattedTargetTime?.let { add(it) }
        }.joinToString(" · ")
    } else {
        details.category?.name
    }
    val hint = if (isCompleted) {
        "将移除这条已完成待办记录（可通过底部提示条短期内撤销）。"
    } else {
        "将彻底移除此待办并取消其所有闹钟与通知提醒，桌面小组件与通知栏将同步移除。"
    }
    return UnifiedConfirmRequest(
        kind = UnifiedConfirmKind.DELETE_TASK,
        subjectTitle = task.title.ifBlank { "拾言待办" },
        detailLine = detailLine,
        hintText = hint,
        urgencyTier = UrgencyTier.OVERDUE,
        confirmLabel = "确认删除",
    )
}

fun buildClearCompletedConfirmRequest(count: Int): UnifiedConfirmRequest =
    UnifiedConfirmRequest(
        kind = UnifiedConfirmKind.CLEAR_COMPLETED,
        subjectTitle = "共 $count 条已完成待办",
        detailLine = null,
        hintText = "将永久清空全部已完成记录，清空后无法撤销。",
        urgencyTier = UrgencyTier.OVERDUE,
        confirmLabel = "全部清空",
    )

fun buildDeleteCategoryConfirmRequest(categoryName: String): UnifiedConfirmRequest =
    UnifiedConfirmRequest(
        kind = UnifiedConfirmKind.DELETE_CATEGORY,
        subjectTitle = "分类「${categoryName.ifBlank { "未命名" }}」",
        detailLine = null,
        hintText = "删除该自定义分类后，原属于此分类的待办会自动保留并归入默认分类。",
        urgencyTier = UrgencyTier.OVERDUE,
        confirmLabel = "确认删除",
    )

/**
 * In-window frosted aurora confirmation modal matching homepage typography and glass styling.
 */
@Composable
fun UnifiedGlassConfirmDialog(
    request: UnifiedConfirmRequest,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    mood: AuroraMood = AuroraMood.AMBIENT,
) {
    DynamicGlassModal(
        onDismiss = onDismiss,
        urgencyTier = request.urgencyTier,
        mood = mood,
    ) {
        UnifiedGlassConfirmContent(
            request = request,
            onDismiss = onDismiss,
            onConfirm = onConfirm,
        )
    }
}

/**
 * Reusable inner confirmation layout rendered either inside [DynamicGlassModal] or inside a
 * standalone translucent aurora overlay window ([TaskConfirmActionActivity]).
 */
@Composable
fun UnifiedGlassConfirmContent(
    request: UnifiedConfirmRequest,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = LocalASentenceColors.current
    val isComplete = request.kind == UnifiedConfirmKind.COMPLETE_TASK
    val actionGradient = if (isComplete) colors.upcomingGradient else colors.overdueGradient
    val leadAccent = actionGradient.first()
    val iconRes = if (isComplete) R.drawable.ic_check else R.drawable.ic_delete
    val headline = when (request.kind) {
        UnifiedConfirmKind.COMPLETE_TASK -> "确认完成这条待办？"
        UnifiedConfirmKind.DELETE_TASK -> "确认删除这条待办？"
        UnifiedConfirmKind.CLEAR_COMPLETED -> "清空已完成记录？"
        UnifiedConfirmKind.DELETE_CATEGORY -> "确认删除分类？"
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(actionGradient.map { it.copy(alpha = if (colors.isDark) 0.28f else 0.18f) }))
                    .border(
                        width = 1.1.dp,
                        brush = Brush.linearGradient(actionGradient.map { it.copy(alpha = 0.72f) }),
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = leadAccent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = colors.textPrimary,
                )
                Text(
                    text = "请再次确认操作",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    if (colors.isDark) Color(0x660B1328) else Color(0x99FFFFFF),
                )
                .border(
                    BorderStroke(
                        1.dp,
                        Brush.linearGradient(
                            listOf(
                                leadAccent.copy(alpha = 0.48f),
                                actionGradient.last().copy(alpha = 0.24f),
                            ),
                        ),
                    ),
                    RoundedCornerShape(16.dp),
                )
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = request.subjectTitle,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!request.detailLine.isNullOrBlank()) {
                Text(
                    text = request.detailLine,
                    style = MaterialTheme.typography.labelMedium,
                    color = leadAccent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Text(
            text = request.hintText,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
            ),
            color = colors.textSecondary,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onDismiss,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "取消",
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.5.sp),
                    color = colors.textSecondary,
                )
            }
            Spacer(Modifier.width(8.dp))
            GradientPillButton(
                text = request.confirmLabel,
                iconRes = iconRes,
                gradient = Brush.linearGradient(actionGradient),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                onClick = onConfirm,
            )
        }
    }
}
