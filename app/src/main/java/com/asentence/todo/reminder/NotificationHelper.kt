package com.asentence.todo.reminder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.asentence.todo.R
import com.asentence.todo.data.local.TaskWithDetails
import com.asentence.todo.data.model.ReminderKind
import com.asentence.todo.data.model.RepeatRule
import com.asentence.todo.domain.time.CountdownDisplay
import com.asentence.todo.domain.time.CountdownFormatter
import com.asentence.todo.domain.time.TaskTimeBucket
import com.asentence.todo.domain.time.UrgencyTier
import com.asentence.todo.ui.alarm.FullScreenAlarmActivity
import com.asentence.todo.ui.capture.QuickCaptureActivity
import com.asentence.todo.ui.confirm.TaskConfirmActionActivity
import com.asentence.todo.ui.main.MainActivity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal data class DenseTaskRowModel(
    val deadlineBadge: String,
    val title: String,
    val trailing: String,
    val tier: UrgencyTier,
)

internal data class PerTaskCollapsedTelemetry(
    val leadBadge: String,
    val detailLine: String,
)

internal data class DenseBoardRowModel(
    val taskId: Long,
    val remainingText: String,
    val eventTitle: String,
    val timeBucket: TaskTimeBucket,
)

internal object NotificationTextFormatter {

    private const val MAX_COLLAPSED_PREVIEW_TITLE_CHARS = 14
    private const val MAX_DENSE_LIST_TITLE_CHARS = 24
    private const val MAX_SPACIOUS_LIST_TITLE_CHARS = 54

    fun buildDenseCountdownBoardModels(
        tasks: List<TaskWithDetails>,
        maxRows: Int = 10,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<DenseBoardRowModel> {
        val sorted = CountdownFormatter.sortActiveTasks(tasks, nowMillis = nowMillis)
        return sorted.take(maxRows).map { details ->
            val targetMillis = details.task.targetTimeMillis
            val isDeadline = details.task.deadlineAtMillis != null
            val countdown = CountdownFormatter.format(targetMillis, isDeadline, nowMillis, zoneId)
            val remaining = CountdownFormatter.formatCompactRemaining(countdown)
            val event = details.task.title.ifBlank { details.task.rawContent }.trim().ifBlank { "拾言待办" }
            DenseBoardRowModel(
                taskId = details.task.id,
                remainingText = remaining,
                eventTitle = event,
                timeBucket = CountdownFormatter.resolveTimeBucket(targetMillis, nowMillis),
            )
        }
    }

    fun buildDeadlineHeadlineText(
        title: String,
        targetMillis: Long?,
        isDeadline: Boolean,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        extraPrefixTag: String? = null,
    ): Pair<String, String> {
        val countdown = CountdownFormatter.format(targetMillis, isDeadline, nowMillis, zoneId)
        val deadlineBadge = CountdownFormatter.formatDeadlineLeadBadge(
            targetMillis = targetMillis,
            isDeadline = isDeadline,
            nowMillis = nowMillis,
            zoneId = zoneId,
            compact = false,
        )
        val compactRemaining = CountdownFormatter.formatCompactRemaining(countdown)
        val prefix = buildString {
            append("【")
            if (!extraPrefixTag.isNullOrBlank()) {
                append(extraPrefixTag)
                append(" · ")
            }
            append(deadlineBadge)
            if (targetMillis != null) {
                append(" · ")
                append(compactRemaining)
            }
            append("】")
        }
        return prefix to title.ifBlank { "拾言待办" }
    }

    fun buildDenseMetaSummary(
        taskWithDetails: TaskWithDetails,
        triggerLabel: String,
        nowMillis: Long,
    ): String {
        val task = taskWithDetails.task
        val parts = mutableListOf<String>()
        if (triggerLabel.isNotBlank()) parts += triggerLabel
        taskWithDetails.category?.name?.let { parts += "分类: $it" }
        if (task.deadlineAtMillis != null) {
            parts += if (task.isStrongAlarm) "提前强闹钟已开启" else "静默/常规通知"
            task.dailyStrongAlarmLabel()?.let { parts += "每日${it}强闹" }
        }
        if (task.deadlineAtMillis == null && task.repeatRule != RepeatRule.NONE) {
            parts += "${task.repeatRule.label}重复"
        }
        val links = task.extractedLinks()
        if (links.isNotEmpty()) {
            val linkNames = links.joinToString("/") { it.label }.take(20)
            parts += "含${links.size}个链接($linkNames)"
        }
        val pendingCount = taskWithDetails.reminders.count { !it.isFired && it.triggerAtMillis > nowMillis }
        if (pendingCount > 0) {
            parts += "后续${pendingCount}次提醒"
        }
        return parts.joinToString(" · ")
    }

    fun buildListRowTrailing(
        details: TaskWithDetails,
        countdown: CountdownDisplay,
        isDeadline: Boolean,
    ): String {
        val compact = CountdownFormatter.formatCompactRemaining(countdown)
        val extras = buildList {
            if (details.task.isStrongAlarm && isDeadline) add("强")
            if (isDeadline) {
                details.task.dailyStrongAlarmLabel()?.let { add("每日$it") }
            }
            if (!isDeadline && details.task.repeatRule != RepeatRule.NONE) add(details.task.repeatRule.label)
            details.category?.name?.let { add(it) }
            val linksCount = details.task.extractedLinks().size
            if (linksCount > 0) add("${linksCount}链接")
        }
        return if (extras.isEmpty()) compact else "$compact · ${extras.joinToString("·")}"
    }

    fun buildDenseListRowModels(
        tasks: List<TaskWithDetails>,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        maxRows: Int = 8,
    ): List<DenseTaskRowModel> {
        val visible = tasks.take(maxRows)
        val maxTitleChars = if (visible.size <= 3) MAX_SPACIOUS_LIST_TITLE_CHARS else MAX_DENSE_LIST_TITLE_CHARS
        return visible.map { details ->
            val isDeadline = details.task.deadlineAtMillis != null
            val countdown = CountdownFormatter.format(
                targetMillis = details.task.targetTimeMillis,
                isDeadline = isDeadline,
                nowMillis = nowMillis,
                zoneId = zoneId,
            )
            val ddlBadge = CountdownFormatter.formatDeadlineLeadBadge(
                targetMillis = details.task.targetTimeMillis,
                isDeadline = isDeadline,
                nowMillis = nowMillis,
                zoneId = zoneId,
                compact = true,
            )
            DenseTaskRowModel(
                deadlineBadge = ddlBadge,
                title = truncateInline(details.task.title.ifBlank { "拾言待办" }, maxTitleChars),
                trailing = buildListRowTrailing(details, countdown, isDeadline),
                tier = countdown.tier,
            )
        }
    }

    fun buildCollapsedPreviewText(
        activeTasks: List<TaskWithDetails>,
        countBadge: String,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Pair<String, List<Pair<String, String>>> {
        if (activeTasks.isEmpty()) {
            return countBadge to listOf("暂无未完成待办" to "点击展开或点下方「记一句」")
        }
        val first = activeTasks.first()
        if (activeTasks.size == 1) {
            val meta = buildDenseMetaSummary(
                taskWithDetails = first,
                triggerLabel = CountdownFormatter.format(
                    targetMillis = first.task.targetTimeMillis,
                    isDeadline = first.task.deadlineAtMillis != null,
                    nowMillis = nowMillis,
                    zoneId = zoneId,
                ).text,
                nowMillis = nowMillis,
            )
            return countBadge to listOf("" to meta)
        }
        val extraPreviews = activeTasks.drop(1).take(3).mapIndexed { idx, details ->
            val isDeadline = details.task.deadlineAtMillis != null
            val ddl = CountdownFormatter.formatDeadlineLeadBadge(
                targetMillis = details.task.targetTimeMillis,
                isDeadline = isDeadline,
                nowMillis = nowMillis,
                zoneId = zoneId,
                compact = true,
            )
            val cd = CountdownFormatter.format(
                targetMillis = details.task.targetTimeMillis,
                isDeadline = isDeadline,
                nowMillis = nowMillis,
                zoneId = zoneId,
            )
            val marker = when (idx) {
                0 -> "②"
                1 -> "③"
                else -> "④"
            }
            "$marker $ddl" to "${truncateInline(details.task.title, MAX_COLLAPSED_PREVIEW_TITLE_CHARS)}(${CountdownFormatter.formatCompactRemaining(cd)})"
        }
        return countBadge to extraPreviews
    }

    fun buildPerTaskCollapsedTelemetry(
        taskWithDetails: TaskWithDetails,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): PerTaskCollapsedTelemetry {
        val task = taskWithDetails.task
        val isDeadline = task.deadlineAtMillis != null
        val countdown = CountdownFormatter.format(
            targetMillis = task.targetTimeMillis,
            isDeadline = isDeadline,
            nowMillis = nowMillis,
            zoneId = zoneId,
        )
        val leadParts = buildList {
            when {
                countdown.tier == UrgencyTier.OVERDUE -> add("已逾期")
                isDeadline && (task.isStrongAlarm || task.hasDailyStrongAlarm()) -> add("强闹钟")
                isDeadline -> add("DDL")
                task.targetTimeMillis != null -> add("定时提醒")
                else -> add("未定时间")
            }
            taskWithDetails.category?.name?.let { add(it) }
            if (isDeadline) {
                task.dailyStrongAlarmLabel()?.let { add("每日$it") }
            } else if (task.repeatRule != RepeatRule.NONE) {
                add(task.repeatRule.label)
            }
        }
        val leadBadge = leadParts.joinToString("·")

        val detailParts = buildList {
            val scheduleSummary = buildPerTaskCompactScheduleTag(taskWithDetails, nowMillis, zoneId)
            if (scheduleSummary.isNotBlank()) {
                add(scheduleSummary)
            } else {
                add(countdown.text)
            }
            if (isDeadline && !task.isStrongAlarm && countdown.tier != UrgencyTier.OVERDUE) {
                add("静默到点")
            }
            if (countdown.tier == UrgencyTier.OVERDUE && task.overdueNagCount > 0) {
                add("补提醒${task.overdueNagCount}次")
            }
            val rawTrim = task.rawContent.trim()
            val titleTrim = task.title.trim()
            if (rawTrim.isNotEmpty() && rawTrim != titleTrim) {
                val visibleTitlePrefix = titleTrim.removeSuffix("…").trim()
                val notePreview = if (visibleTitlePrefix.isNotEmpty() && rawTrim.startsWith(visibleTitlePrefix)) {
                    val tail = rawTrim.removePrefix(visibleTitlePrefix).trim()
                    if (tail.isNotEmpty()) "续:${truncateInline(tail, MAX_PER_TASK_NOTE_PREVIEW_CHARS)}" else ""
                } else {
                    truncateInline(rawTrim, MAX_PER_TASK_NOTE_PREVIEW_CHARS)
                }
                if (notePreview.isNotEmpty()) add(notePreview)
            }
            val links = task.extractedLinks()
            if (links.isNotEmpty()) {
                val firstLink = truncateInline(links.first().label, 12)
                add(if (links.size == 1) "1链接($firstLink)" else "${links.size}链接($firstLink)")
            }
        }
        return PerTaskCollapsedTelemetry(
            leadBadge = leadBadge,
            detailLine = detailParts.joinToString(" · "),
        )
    }

    fun buildPerTaskCompactScheduleTag(
        taskWithDetails: TaskWithDetails,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val upcoming = taskWithDetails.reminders
            .asSequence()
            .filter { !it.isFired && it.triggerAtMillis > nowMillis }
            .sortedBy { it.triggerAtMillis }
            .toList()
        if (upcoming.isEmpty()) return ""
        val first = upcoming.first()
        val firstClock = CountdownFormatter.formatCompactClock(
            targetMillis = first.triggerAtMillis,
            nowMillis = nowMillis,
            zoneId = zoneId,
            prefixToday = false,
        )
        val firstKind = formatReminderKindShort(first.kind, first.offsetMinutes)
        val extraCount = upcoming.size - 1
        return buildString {
            append("下次")
            append(firstClock)
            if (firstKind.isNotBlank()) {
                append("(")
                append(firstKind)
                append(")")
            }
            if (extraCount > 0) {
                append("+")
                append(extraCount)
            }
        }
    }

    fun buildPerTaskReminderScheduleList(
        taskWithDetails: TaskWithDetails,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val upcoming = taskWithDetails.reminders
            .asSequence()
            .filter { !it.isFired && it.triggerAtMillis > nowMillis }
            .sortedBy { it.triggerAtMillis }
            .toList()
        if (upcoming.isEmpty()) return ""
        val visible = upcoming.take(4).joinToString(" → ") { reminder ->
            val clock = CountdownFormatter.formatCompactClock(
                targetMillis = reminder.triggerAtMillis,
                nowMillis = nowMillis,
                zoneId = zoneId,
                prefixToday = true,
            )
            val label = formatReminderKindShort(reminder.kind, reminder.offsetMinutes)
            if (label.isNotBlank()) "$clock($label)" else clock
        }
        val extra = upcoming.size - 4
        return if (extra > 0) "$visible 等共${upcoming.size}次" else visible
    }

    fun buildPerTaskSummaryText(
        taskWithDetails: TaskWithDetails,
        rankIndex: Int,
        totalCount: Int,
        overflowCount: Int = 0,
    ): String {
        val task = taskWithDetails.task
        val parts = mutableListOf<String>()
        if (totalCount > 1) {
            parts += "${rankIndex + 1}/$totalCount"
        }
        taskWithDetails.category?.name?.let { parts += it }
        when {
            task.deadlineAtMillis != null && (task.isStrongAlarm || task.hasDailyStrongAlarm()) -> parts += "强闹钟DDL"
            task.deadlineAtMillis != null -> parts += "DDL"
            task.targetTimeMillis != null -> parts += "定时"
            else -> parts += "待办"
        }
        if (task.deadlineAtMillis != null) {
            task.dailyStrongAlarmLabel()?.let { parts += "每日${it}强闹" }
        } else if (task.repeatRule != RepeatRule.NONE) {
            parts += task.repeatRule.label
        }
        if (overflowCount > 0) {
            parts += "另有${overflowCount}项在App内"
        }
        return parts.joinToString(" · ")
    }

    private fun formatReminderKindShort(kind: ReminderKind, offsetMinutes: Int?): String = when (kind) {
        ReminderKind.ADVANCE_1D -> "前1天"
        ReminderKind.ADVANCE_2H -> "前2h"
        ReminderKind.CUSTOM_ADVANCE -> {
            val mins = (offsetMinutes ?: 30).coerceAtLeast(1)
            when {
                mins % 1440 == 0 -> "前${mins / 1440}天"
                mins % 60 == 0 -> "前${mins / 60}h"
                else -> "前${mins}m"
            }
        }
        ReminderKind.DAILY_STRONG_ALARM -> "每日强闹"
        ReminderKind.DEADLINE_POINT -> "截止时刻"
        ReminderKind.EXACT_POINT -> "准点"
        ReminderKind.SNOOZE -> "延后"
        ReminderKind.OVERDUE_NAG -> "补提醒"
    }

    private fun truncateInline(text: String, maxChars: Int): String {
        val singleLine = text.replace('\n', ' ').trim()
        return if (singleLine.length <= maxChars) singleLine else singleLine.take(maxChars - 1) + "…"
    }

    private const val MAX_PER_TASK_NOTE_PREVIEW_CHARS = 28
}

class NotificationHelper(private val context: Context) {

    private val manager = context.getSystemService(NotificationManager::class.java)

    fun ensureChannels() {
        // Delete legacy persistent channels so HyperOS FoldCoordinator drops stale fold history
        for (legacyId in LEGACY_PERSISTENT_CHANNELS) {
            if (manager.getNotificationChannel(legacyId) != null) {
                manager.deleteNotificationChannel(legacyId)
            }
        }
        manager.cancel(LEGACY_PERSISTENT_SUMMARY_ID)

        val channels = listOf(
            NotificationChannel(
                CHANNEL_NORMAL_REMINDER,
                "任务提醒",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "普通与提前提醒通知（带实时倒计时）"
                enableVibration(true)
            },
            NotificationChannel(
                CHANNEL_SILENT_DEADLINE,
                "截止时刻静默通知",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "DDL 到点与逾期时仅静默横幅提醒，绝不响铃打扰"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(true)
            },
            NotificationChannel(
                CHANNEL_STRONG_ALARM,
                "强闹钟全屏提醒",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "DDL 提前强闹钟全屏提醒"
                enableVibration(false)
                setSound(null, null)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
            NotificationChannel(
                CHANNEL_PERSISTENT_SUMMARY,
                "待办通知栏常驻",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "高密单卡常驻倒计时，与强闹钟独立隔离（无提示音）"
                enableVibration(false)
                setShowBadge(false)
            },
            NotificationChannel(
                CHANNEL_DAILY_BRIEFING,
                "每日早晚待办汇总",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "每天早晚定时播报当天与明日待办"
            },
        )
        channels.forEach { manager.createNotificationChannel(it) }
    }

    fun showNormalReminder(
        taskWithDetails: TaskWithDetails,
        subtitle: String,
        deadlineChronometerMillis: Long? = null,
        showSnoozeActions: Boolean = taskWithDetails.task.deadlineAtMillis == null,
    ) {
        postReminderNotification(
            taskWithDetails = taskWithDetails,
            subtitle = subtitle,
            channelId = CHANNEL_NORMAL_REMINDER,
            silent = false,
            deadlineChronometerMillis = deadlineChronometerMillis,
            showSnoozeActions = showSnoozeActions,
        )
    }

    /**
     * Silent high-visibility notification for DDL arrival / overdue states so an exam/meeting
     * deadline never plays sound or disrupts surroundings.
     */
    fun showSilentDeadlineNotification(
        taskWithDetails: TaskWithDetails,
        subtitle: String,
        deadlineChronometerMillis: Long? = null,
    ) {
        postReminderNotification(
            taskWithDetails = taskWithDetails,
            subtitle = subtitle,
            channelId = CHANNEL_SILENT_DEADLINE,
            silent = true,
            deadlineChronometerMillis = deadlineChronometerMillis,
            showSnoozeActions = false,
        )
    }

    private fun postReminderNotification(
        taskWithDetails: TaskWithDetails,
        subtitle: String,
        channelId: String,
        silent: Boolean,
        deadlineChronometerMillis: Long?,
        showSnoozeActions: Boolean,
    ) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        ensureChannels()
        val task = taskWithDetails.task
        val notifId = taskNotificationId(task.id)
        val now = System.currentTimeMillis()
        val isDeadline = task.deadlineAtMillis != null
        val targetMillis = task.targetTimeMillis
        val countdown = CountdownFormatter.format(targetMillis, isDeadline, now)
        val tierColor = tierTextColor(countdown.tier)

        val openAppIntent = PendingIntent.getActivity(
            context,
            notifId,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_TASK_ID, task.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val taskOffset = taskNotificationOffset(task.id)
        val completeIntent = actionActivityIntent(
            intent = TaskConfirmActionActivity.createCompleteIntent(context, task.id),
            requestCode = NORMAL_COMPLETE_REQ_BASE + taskOffset,
        )
        val dismissReminderIntent = actionBroadcastIntent(
            action = ReminderAlarmReceiver.ACTION_REMINDER_DISMISSED,
            taskId = task.id,
            requestCode = REMINDER_DISMISS_REQ_BASE + taskOffset,
        )

        val highlightedTitle = buildHighlightedSpannableTitle(
            title = task.title,
            targetMillis = targetMillis,
            isDeadline = isDeadline,
            nowMillis = now,
            highlightColor = tierColor,
        )
        val denseMeta = NotificationTextFormatter.buildDenseMetaSummary(
            taskWithDetails = taskWithDetails,
            triggerLabel = subtitle,
            nowMillis = now,
        )
        val expandedBody = buildReminderExpandedBody(
            taskWithDetails = taskWithDetails,
            countdown = countdown,
            subtitle = subtitle,
            denseMeta = denseMeta,
            tierColor = tierColor,
            nowMillis = now,
        )
        val summaryBadge = buildString {
            append(subtitle.substringBefore(" · ").ifBlank { "提醒" })
            if (isDeadline && (task.isStrongAlarm || task.hasDailyStrongAlarm())) append(" · 强闹钟")
            if (silent) append(" · 静音")
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notifications)
            .setColor(tierColor)
            .setContentTitle(highlightedTitle)
            .setContentText(denseMeta.ifBlank { subtitle })
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle(highlightedTitle)
                    .setSummaryText(summaryBadge)
                    .bigText(expandedBody),
            )
            .addExtras(Bundle().apply { putLong(EXTRA_TASK_ID, task.id) })
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setGroup("asentence_task_${task.id}")
            .setSortKey(task.id.toString().padStart(8, '0'))
            .setAutoCancel(true)
            .setSilent(silent)
            .setContentIntent(openAppIntent)
            .setDeleteIntent(dismissReminderIntent)
            .addAction(R.drawable.ic_check, "已完成", completeIntent)

        if (deadlineChronometerMillis != null && deadlineChronometerMillis > now) {
            builder
                .setWhen(deadlineChronometerMillis)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        }

        if (showSnoozeActions) {
            val snooze15Intent = actionBroadcastIntent(
                action = ReminderAlarmReceiver.ACTION_SNOOZE_TASK,
                taskId = task.id,
                requestCode = NORMAL_SNOOZE15_REQ_BASE + taskOffset,
                snoozeMinutes = 15,
            )
            val snooze1hIntent = actionBroadcastIntent(
                action = ReminderAlarmReceiver.ACTION_SNOOZE_TASK,
                taskId = task.id,
                requestCode = NORMAL_SNOOZE1H_REQ_BASE + taskOffset,
                snoozeMinutes = 60,
            )
            builder
                .addAction(R.drawable.ic_snooze, "延后15分", snooze15Intent)
                .addAction(R.drawable.ic_schedule, "延后1小时", snooze1hIntent)
        }

        // Cancel any persistent card for this task first so the reminder alert appears cleanly as a fresh notification
        manager.cancel(persistentTaskNotificationId(task.id))
        manager.notify(notifId, builder.build())
    }

    fun buildStrongAlarmNotification(taskWithDetails: TaskWithDetails, subtitle: String): Notification =
        buildStrongAlarmNotification(
            taskId = taskWithDetails.task.id,
            taskTitle = taskWithDetails.task.title,
            subtitle = subtitle,
            targetTimeMillis = taskWithDetails.task.targetTimeMillis,
            isDeadline = taskWithDetails.task.deadlineAtMillis != null,
            taskWithDetails = taskWithDetails,
        )

    fun buildStrongAlarmNotification(
        taskId: Long,
        taskTitle: String,
        subtitle: String,
        targetTimeMillis: Long? = null,
        isDeadline: Boolean = true,
        taskWithDetails: TaskWithDetails? = null,
    ): Notification {
        ensureChannels()
        val notifId = taskNotificationId(taskId)
        val displayTitle = taskTitle.ifBlank { "拾言强提醒" }
        val now = System.currentTimeMillis()
        val urgentColor = tierTextColor(UrgencyTier.OVERDUE)
        val highlightedTitle = buildHighlightedSpannableTitle(
            title = displayTitle,
            targetMillis = targetTimeMillis,
            isDeadline = isDeadline,
            nowMillis = now,
            highlightColor = urgentColor,
            extraPrefixTag = "强提醒",
        )

        val taskOffset = taskNotificationOffset(taskId)
        val fullScreenIntent = PendingIntent.getActivity(
            context,
            STRONG_FULLSCREEN_REQ_BASE + taskOffset,
            FullScreenAlarmActivity.createIntent(context, taskId, subtitle),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val completeIntent = actionActivityIntent(
            intent = TaskConfirmActionActivity.createCompleteIntent(context, taskId),
            requestCode = STRONG_COMPLETE_REQ_BASE + taskOffset,
        )
        val snooze15Intent = actionBroadcastIntent(
            action = ReminderAlarmReceiver.ACTION_SNOOZE_TASK,
            taskId = taskId,
            requestCode = STRONG_SNOOZE15_REQ_BASE + taskOffset,
            snoozeMinutes = 15,
        )
        val dismissIntent = actionBroadcastIntent(
            action = ReminderAlarmReceiver.ACTION_DISMISS_ALARM,
            taskId = taskId,
            requestCode = STRONG_DISMISS_REQ_BASE + taskOffset,
        )

        val denseMeta = if (taskWithDetails != null) {
            NotificationTextFormatter.buildDenseMetaSummary(
                taskWithDetails = taskWithDetails,
                triggerLabel = subtitle,
                nowMillis = now,
            )
        } else {
            subtitle
        }

        val style = if (taskWithDetails != null) {
            val countdown = CountdownFormatter.format(targetTimeMillis, isDeadline, now)
            val body = buildReminderExpandedBody(
                taskWithDetails = taskWithDetails,
                countdown = countdown,
                subtitle = subtitle,
                denseMeta = denseMeta,
                tierColor = urgentColor,
                nowMillis = now,
            )
            NotificationCompat.BigTextStyle()
                .setBigContentTitle(highlightedTitle)
                .setSummaryText("强闹钟提醒")
                .bigText(body)
        } else {
            NotificationCompat.BigTextStyle()
                .setBigContentTitle(highlightedTitle)
                .bigText(subtitle)
        }

        return NotificationCompat.Builder(context, CHANNEL_STRONG_ALARM)
            .setSmallIcon(R.drawable.ic_alarm)
            .setColor(urgentColor)
            .setContentTitle(highlightedTitle)
            .setContentText(denseMeta)
            .setStyle(style)
            .addExtras(Bundle().apply { putLong(EXTRA_TASK_ID, taskId) })
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setGroup("asentence_alarm_$taskId")
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_ALL)
            .setSortKey("0000_alarm")
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setFullScreenIntent(fullScreenIntent, true)
            .setContentIntent(fullScreenIntent)
            .addAction(R.drawable.ic_check, "已完成", completeIntent)
            .addAction(R.drawable.ic_snooze, "延后15分", snooze15Intent)
            .addAction(R.drawable.ic_close, "停止响铃", dismissIntent)
            .build()
    }

    fun updatePersistentSummary(activeTasks: List<TaskWithDetails>, enabled: Boolean) {
        if (!enabled || !NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            cancelAllPersistentNotifications()
            return
        }
        ensureChannels()
        // Clear legacy per-task cards so persistent count never balloons and never forces SystemUI to fold alarms.
        cancelAllPerTaskPersistentNotifications()

        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val quickCaptureIntent = PendingIntent.getActivity(
            context,
            REQ_QUICK_CAPTURE,
            QuickCaptureActivity.createLaunchIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        if (activeTasks.isEmpty()) {
            postEmptyPersistentNotification(quickCaptureIntent)
            return
        }

        val openMainIntent = PendingIntent.getActivity(
            context,
            REQ_EMPTY_OPEN_MAIN,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val sortedTasks = CountdownFormatter.sortActiveTasks(activeTasks, nowMillis = now)
        val boardRows = NotificationTextFormatter.buildDenseCountdownBoardModels(
            tasks = sortedTasks,
            maxRows = MAX_BOARD_EXPANDED_ROWS,
            nowMillis = now,
            zoneId = zone,
        )
        val rowIntents = boardRows.associate { row ->
            val offset = taskNotificationOffset(row.taskId)
            val intent = PendingIntent.getActivity(
                context,
                PER_TASK_OPEN_REQ_BASE + offset,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(EXTRA_TASK_ID, row.taskId)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            row.taskId to intent
        }

        val collapsedRv = buildPersistentBoardRemoteViews(
            layoutRes = R.layout.notification_persistent_collapsed,
            rows = boardRows.take(MAX_BOARD_COLLAPSED_ROWS),
            slotSpecs = COLLAPSED_BOARD_SLOTS,
            totalCount = sortedTasks.size,
            overflowViewId = null,
            rowIntents = rowIntents,
        )
        val expandedRv = buildPersistentBoardRemoteViews(
            layoutRes = R.layout.notification_persistent_expanded,
            rows = boardRows,
            slotSpecs = EXPANDED_BOARD_SLOTS,
            totalCount = sortedTasks.size,
            overflowViewId = R.id.notif_e_more,
            rowIntents = rowIntents,
        )

        val lead = boardRows.firstOrNull()
        val fallbackTitle = lead?.let { "${it.remainingText} ${it.eventTitle}" } ?: "拾言 · ${sortedTasks.size} 项待办"
        val fallbackSub = if (sortedTasks.size > 1) {
            "共 ${sortedTasks.size} 项待办 · 展开查看前 ${boardRows.size} 项"
        } else {
            lead?.remainingText.orEmpty()
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_PERSISTENT_SUMMARY)
            .setSmallIcon(R.drawable.ic_tile_capture)
            .setColor(tierTextColor(UrgencyTier.OVERDUE))
            .setContentTitle(fallbackTitle)
            .setContentText(fallbackSub)
            .setCustomContentView(collapsedRv)
            .setCustomBigContentView(expandedRv)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openMainIntent)
            .build()

        PersistentBoardService.publish(context, notification, manager)
    }

    internal fun buildFallbackBoardNotification(): Notification {
        ensureChannels()
        val openMainIntent = PendingIntent.getActivity(
            context,
            REQ_EMPTY_OPEN_MAIN,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, CHANNEL_PERSISTENT_SUMMARY)
            .setSmallIcon(R.drawable.ic_tile_capture)
            .setColor(tierTextColor(UrgencyTier.SOON))
            .setContentTitle("拾言 · 待办同步中")
            .setContentText("点击打开「拾言」查看待办倒计时")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openMainIntent)
            .build()
    }

    private fun buildPersistentBoardRemoteViews(
        layoutRes: Int,
        rows: List<DenseBoardRowModel>,
        slotSpecs: List<BoardSlotSpec>,
        totalCount: Int,
        overflowViewId: Int?,
        rowIntents: Map<Long, PendingIntent>,
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, layoutRes)
        val u1dColor = context.getColor(R.color.as_notif_board_rem_u1d)
        val u3dColor = context.getColor(R.color.as_notif_board_rem_u3d)
        val u1wColor = context.getColor(R.color.as_notif_board_rem_u1w)
        val u2wColor = context.getColor(R.color.as_notif_board_rem_u2w)
        val calmColor = context.getColor(R.color.as_notif_board_rem_calm)
        val eventColor = context.getColor(R.color.as_notif_board_event)

        slotSpecs.forEachIndexed { index, spec ->
            if (index >= rows.size) {
                rv.setViewVisibility(spec.rowId, View.GONE)
            } else {
                val item = rows[index]
                rv.setViewVisibility(spec.rowId, View.VISIBLE)
                rowIntents[item.taskId]?.let { rv.setOnClickPendingIntent(spec.rowId, it) }

                when (item.timeBucket) {
                    TaskTimeBucket.OVERDUE, TaskTimeBucket.UNDER_1_DAY -> {
                        rv.setViewVisibility(spec.remGlowId, View.VISIBLE)
                        rv.setViewVisibility(spec.remPlainId, View.GONE)
                        rv.setTextViewText(spec.remGlowId, item.remainingText)
                        rv.setTextColor(spec.remGlowId, u1dColor)
                        rv.setInt(spec.remGlowId, "setBackgroundResource", R.drawable.notif_rem_glow_u1d)
                    }
                    TaskTimeBucket.WITHIN_3_DAYS -> {
                        rv.setViewVisibility(spec.remGlowId, View.VISIBLE)
                        rv.setViewVisibility(spec.remPlainId, View.GONE)
                        rv.setTextViewText(spec.remGlowId, item.remainingText)
                        rv.setTextColor(spec.remGlowId, u3dColor)
                        rv.setInt(spec.remGlowId, "setBackgroundResource", R.drawable.notif_rem_glow_u3d)
                    }
                    TaskTimeBucket.WITHIN_1_WEEK -> {
                        rv.setViewVisibility(spec.remGlowId, View.GONE)
                        rv.setViewVisibility(spec.remPlainId, View.VISIBLE)
                        rv.setTextViewText(spec.remPlainId, item.remainingText)
                        rv.setTextColor(spec.remPlainId, u1wColor)
                    }
                    TaskTimeBucket.WITHIN_2_WEEKS -> {
                        rv.setViewVisibility(spec.remGlowId, View.GONE)
                        rv.setViewVisibility(spec.remPlainId, View.VISIBLE)
                        rv.setTextViewText(spec.remPlainId, item.remainingText)
                        rv.setTextColor(spec.remPlainId, u2wColor)
                    }
                    TaskTimeBucket.WITHIN_1_MONTH, TaskTimeBucket.OVER_1_MONTH, TaskTimeBucket.UNSCHEDULED -> {
                        rv.setViewVisibility(spec.remGlowId, View.GONE)
                        rv.setViewVisibility(spec.remPlainId, View.VISIBLE)
                        rv.setTextViewText(spec.remPlainId, item.remainingText)
                        rv.setTextColor(spec.remPlainId, calmColor)
                    }
                }

                rv.setTextViewText(spec.evtId, item.eventTitle)
                rv.setTextColor(spec.evtId, eventColor)
            }
        }

        if (overflowViewId != null) {
            val extraCount = (totalCount - rows.size).coerceAtLeast(0)
            if (extraCount > 0) {
                rv.setViewVisibility(overflowViewId, View.VISIBLE)
                rv.setTextViewText(overflowViewId, "共 $totalCount 项待办 · 另有 $extraCount 项在拾言内")
            } else {
                rv.setViewVisibility(overflowViewId, View.GONE)
            }
        }
        return rv
    }

    private data class BoardSlotSpec(
        val rowId: Int,
        val remGlowId: Int,
        val remPlainId: Int,
        val evtId: Int,
    )

    private fun postEmptyPersistentNotification(quickCaptureIntent: PendingIntent) {
        val openMainIntent = PendingIntent.getActivity(
            context,
            REQ_EMPTY_OPEN_MAIN,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val neutralColor = tierTextColor(UrgencyTier.UPCOMING)
        val notification = NotificationCompat.Builder(context, CHANNEL_PERSISTENT_SUMMARY)
            .setSmallIcon(R.drawable.ic_tile_capture)
            .setColor(neutralColor)
            .setContentTitle("暂无待办 · 点击记一句")
            .setContentText("全部待办已清空，点击卡片打开「拾言」或点下方快记")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle("暂无待办 · 点击记一句")
                    .setSummaryText("全部清空")
                    .bigText("当前暂无未完成待办。新增任务后，每个待办都会在通知栏拥有独立卡片与截止高亮提示。"),
            )
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openMainIntent)
            .addAction(R.drawable.ic_add, "记一句", quickCaptureIntent)
            .build()

        PersistentBoardService.publish(context, notification, manager)
    }

    private fun buildPerTaskPersistentNotification(
        details: TaskWithDetails,
        rankIndex: Int,
        totalCount: Int,
        overflowCount: Int,
        orderWhenMillis: Long,
        nowMillis: Long,
        zoneId: ZoneId,
        quickCaptureIntent: PendingIntent,
    ): Notification {
        val task = details.task
        val isDeadline = task.deadlineAtMillis != null
        val targetMillis = task.targetTimeMillis
        val countdown = CountdownFormatter.format(
            targetMillis = targetMillis,
            isDeadline = isDeadline,
            nowMillis = nowMillis,
            zoneId = zoneId,
        )
        val tierColor = tierTextColor(countdown.tier)

        val highlightedTitle = buildHighlightedSpannableTitle(
            title = task.title,
            targetMillis = targetMillis,
            isDeadline = isDeadline,
            nowMillis = nowMillis,
            highlightColor = tierColor,
            zoneId = zoneId,
        )
        val telemetry = NotificationTextFormatter.buildPerTaskCollapsedTelemetry(
            taskWithDetails = details,
            nowMillis = nowMillis,
            zoneId = zoneId,
        )
        val collapsedLine = SpannableStringBuilder().apply {
            appendBoldColored(telemetry.leadBadge, tierColor)
            if (telemetry.detailLine.isNotBlank()) {
                append(" · ")
                append(telemetry.detailLine)
            }
        }
        val expandedBody = buildPerTaskExpandedBody(
            details = details,
            countdown = countdown,
            tierColor = tierColor,
            nowMillis = nowMillis,
            zoneId = zoneId,
        )
        val summaryBadge = NotificationTextFormatter.buildPerTaskSummaryText(
            taskWithDetails = details,
            rankIndex = rankIndex,
            totalCount = totalCount,
            overflowCount = overflowCount,
        )

        val taskOffset = taskNotificationOffset(task.id)
        val openTaskIntent = PendingIntent.getActivity(
            context,
            PER_TASK_OPEN_REQ_BASE + taskOffset,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_TASK_ID, task.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val completeIntent = actionActivityIntent(
            intent = TaskConfirmActionActivity.createCompleteIntent(context, task.id),
            requestCode = PER_TASK_COMPLETE_REQ_BASE + taskOffset,
        )

        return NotificationCompat.Builder(context, CHANNEL_PERSISTENT_SUMMARY)
            .setSmallIcon(R.drawable.ic_tile_capture)
            .setColor(tierColor)
            .setContentTitle(highlightedTitle)
            .setContentText(collapsedLine)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle(highlightedTitle)
                    .setSummaryText(summaryBadge)
                    .bigText(expandedBody),
            )
            .addExtras(Bundle().apply { putLong(EXTRA_TASK_ID, task.id) })
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setGroup("asentence_task_${task.id}")
            .setSortKey(rankIndex.toString().padStart(4, '0'))
            .setWhen(orderWhenMillis)
            .setShowWhen(false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openTaskIntent)
            .addAction(R.drawable.ic_check, "已完成", completeIntent)
            .addAction(R.drawable.ic_add, "记一句", quickCaptureIntent)
            .build()
    }

    private fun resolveActiveAlertTaskIds(): Set<Long> {
        val activeNotifications = runCatching { manager.activeNotifications.orEmpty() }
            .getOrDefault(emptyArray())
        return buildSet {
            AlarmPlaybackService.activeTaskId?.takeIf { it > 0L }?.let(::add)
            for (sbn in activeNotifications) {
                if (isReminderTaskNotificationId(sbn.id)) {
                    val extraTaskId = sbn.notification?.extras?.getLong(EXTRA_TASK_ID, -1L) ?: -1L
                    if (extraTaskId > 0L) {
                        add(extraTaskId)
                    } else {
                        val inferredId = (sbn.id - REMINDER_TASK_ID_START).toLong()
                        if (inferredId > 0L) add(inferredId)
                    }
                }
            }
        }
    }

    private fun cancelAllPersistentNotifications() {
        PersistentBoardService.stop(context)
        manager.cancel(PERSISTENT_EMPTY_ID)
        cancelAllPerTaskPersistentNotifications()
    }

    private fun cancelAllPerTaskPersistentNotifications() {
        cancelStalePerTaskPersistentNotifications(emptySet())
    }

    private fun cancelStalePerTaskPersistentNotifications(desiredIds: Set<Int>) {
        val activeNotifications = runCatching { manager.activeNotifications.orEmpty() }
            .getOrDefault(emptyArray())
        for (sbn in activeNotifications) {
            if (isPersistentTaskNotificationId(sbn.id) && sbn.id !in desiredIds) {
                manager.cancel(sbn.id)
            }
        }
    }

    fun showDailyBriefing(isMorning: Boolean, activeTasks: List<TaskWithDetails>) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        if (activeTasks.isEmpty()) return
        ensureChannels()
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val tomorrow = today.plusDays(1)

        val overdue = activeTasks.count { (it.task.targetTimeMillis ?: Long.MAX_VALUE) < now }
        val todayCount = activeTasks.count { details ->
            val t = details.task.targetTimeMillis ?: return@count false
            Instant.ofEpochMilli(t).atZone(zone).toLocalDate() == today
        }
        val tomorrowCount = activeTasks.count { details ->
            val t = details.task.targetTimeMillis ?: return@count false
            Instant.ofEpochMilli(t).atZone(zone).toLocalDate() == tomorrow
        }

        val sorted = CountdownFormatter.sortActiveTasks(activeTasks, nowMillis = now)
        val lead = sorted.first()
        val leadCountdown = CountdownFormatter.format(
            targetMillis = lead.task.targetTimeMillis,
            isDeadline = lead.task.deadlineAtMillis != null,
            nowMillis = now,
            zoneId = zone,
        )
        val leadColor = tierTextColor(leadCountdown.tier)
        val briefingLabel = if (isMorning) "早安速览" else "晚间复盘"

        val highlightedTitle = buildHighlightedSpannableTitle(
            title = lead.task.title,
            targetMillis = lead.task.targetTimeMillis,
            isDeadline = lead.task.deadlineAtMillis != null,
            nowMillis = now,
            highlightColor = leadColor,
            zoneId = zone,
        )
        val countBadge = "$briefingLabel·今${todayCount}明$tomorrowCount·共${sorted.size}"
        val collapsedLine = buildCollapsedSummarySpannable(
            activeTasks = sorted,
            countBadge = countBadge,
            leadColor = leadColor,
            nowMillis = now,
            zoneId = zone,
        )
        val expandedBody = buildExpandedListSpannable(
            tasks = sorted,
            nowMillis = now,
            zoneId = zone,
            emptyMessage = "",
        )

        val openMainIntent = PendingIntent.getActivity(
            context,
            900_003,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_TASK_ID, lead.task.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_DAILY_BRIEFING)
            .setSmallIcon(R.drawable.ic_notifications)
            .setColor(leadColor)
            .setContentTitle(highlightedTitle)
            .setContentText(collapsedLine)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle(highlightedTitle)
                    .setSummaryText("$briefingLabel · 逾期$overdue · 今日$todayCount · 明日$tomorrowCount · 共${sorted.size}项")
                    .bigText(expandedBody),
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openMainIntent)
            .build()

        manager.notify(if (isMorning) BRIEFING_MORNING_ID else BRIEFING_EVENING_ID, notification)
    }

    private fun buildHighlightedSpannableTitle(
        title: String,
        targetMillis: Long?,
        isDeadline: Boolean,
        nowMillis: Long,
        highlightColor: Int,
        zoneId: ZoneId = ZoneId.systemDefault(),
        extraPrefixTag: String? = null,
    ): CharSequence {
        val (prefix, safeTitle) = NotificationTextFormatter.buildDeadlineHeadlineText(
            title = title,
            targetMillis = targetMillis,
            isDeadline = isDeadline,
            nowMillis = nowMillis,
            zoneId = zoneId,
            extraPrefixTag = extraPrefixTag,
        )
        return SpannableStringBuilder().apply {
            append(prefix)
            setSpan(ForegroundColorSpan(highlightColor), 0, prefix.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(StyleSpan(Typeface.BOLD), 0, prefix.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            append(" ")
            append(safeTitle)
        }
    }

    private fun buildCollapsedSummarySpannable(
        activeTasks: List<TaskWithDetails>,
        countBadge: String,
        leadColor: Int,
        nowMillis: Long,
        zoneId: ZoneId,
    ): CharSequence {
        val (badge, segments) = NotificationTextFormatter.buildCollapsedPreviewText(
            activeTasks = activeTasks,
            countBadge = countBadge,
            nowMillis = nowMillis,
            zoneId = zoneId,
        )
        return SpannableStringBuilder().apply {
            appendBoldColored(badge, leadColor)
            segments.forEach { (leadingDdl, rest) ->
                if (leadingDdl.isNotBlank()) {
                    append("  ")
                    appendBoldColored(leadingDdl, leadColor)
                    append(" ")
                } else if (rest.isNotBlank()) {
                    append(" · ")
                }
                append(rest)
            }
        }
    }

    private fun buildExpandedListSpannable(
        tasks: List<TaskWithDetails>,
        nowMillis: Long,
        zoneId: ZoneId,
        emptyMessage: String,
    ): CharSequence {
        if (tasks.isEmpty()) return emptyMessage
        val rows = NotificationTextFormatter.buildDenseListRowModels(
            tasks = tasks,
            nowMillis = nowMillis,
            zoneId = zoneId,
            maxRows = MAX_NOTIFICATION_ROWS,
        )
        val builder = SpannableStringBuilder()
        rows.forEachIndexed { index, row ->
            if (index > 0) builder.append("\n")
            val rowColor = tierTextColor(row.tier)
            builder.appendBoldColored(row.deadlineBadge, rowColor)
            builder.append(" ")
            builder.append(row.title)
            if (row.trailing.isNotBlank()) {
                builder.append(" · ")
                builder.appendColored(row.trailing, rowColor)
            }
        }
        val firstTask = tasks.first().task
        val rawNote = firstTask.rawContent.trim()
            .takeIf { it.isNotEmpty() && it != firstTask.title.trim() && rows.size <= 3 }
            ?.take(120)
        if (!rawNote.isNullOrEmpty()) {
            builder.append("\n")
            builder.appendColored("备注: ", tierTextColor(rows.first().tier))
            builder.append(rawNote)
        }
        if (tasks.size > MAX_NOTIFICATION_ROWS) {
            builder.append("\n")
            builder.append("…… 还有 ${tasks.size - MAX_NOTIFICATION_ROWS} 项进行中待办，点击查看全部 →")
        }
        return builder
    }

    private fun buildReminderExpandedBody(
        taskWithDetails: TaskWithDetails,
        countdown: CountdownDisplay,
        subtitle: String,
        denseMeta: String,
        tierColor: Int,
        nowMillis: Long,
    ): CharSequence {
        val task = taskWithDetails.task
        val isDeadline = task.deadlineAtMillis != null
        val deadlineBadge = CountdownFormatter.formatDeadlineLeadBadge(
            targetMillis = task.targetTimeMillis,
            isDeadline = isDeadline,
            nowMillis = nowMillis,
            compact = false,
        )
        val compactRemaining = CountdownFormatter.formatCompactRemaining(countdown)
        val builder = SpannableStringBuilder()
        builder.appendBoldColored("[$deadlineBadge · $compactRemaining]", tierColor)
        if (subtitle.isNotBlank()) {
            builder.append(" ")
            builder.append(subtitle)
        }
        if (denseMeta.isNotBlank()) {
            builder.append("\n")
            builder.append(denseMeta)
        }
        val noteText = task.rawContent.trim()
            .takeIf { it.isNotEmpty() && it != task.title.trim() }
            ?.take(280)
        if (!noteText.isNullOrEmpty()) {
            builder.append("\n")
            builder.appendBoldColored("原文: ", tierColor)
            builder.append(noteText)
        }
        val links = task.extractedLinks()
        if (links.isNotEmpty()) {
            builder.append("\n")
            builder.appendBoldColored("链接(${links.size}): ", tierColor)
            builder.append(links.joinToString(" | ") { "${it.label} (${it.url})" }.take(180))
        }
        return builder
    }

    private fun buildPerTaskExpandedBody(
        details: TaskWithDetails,
        countdown: CountdownDisplay,
        tierColor: Int,
        nowMillis: Long,
        zoneId: ZoneId,
    ): CharSequence {
        val task = details.task
        val isDeadline = task.deadlineAtMillis != null
        val deadlineBadge = CountdownFormatter.formatDeadlineLeadBadge(
            targetMillis = task.targetTimeMillis,
            isDeadline = isDeadline,
            nowMillis = nowMillis,
            zoneId = zoneId,
            compact = false,
        )
        val denseMeta = NotificationTextFormatter.buildDenseMetaSummary(
            taskWithDetails = details,
            triggerLabel = countdown.text,
            nowMillis = nowMillis,
        )
        val builder = SpannableStringBuilder()
        builder.appendBoldColored("[$deadlineBadge]", tierColor)
        if (denseMeta.isNotBlank()) {
            builder.append(" ")
            builder.append(denseMeta)
        }
        val scheduleText = NotificationTextFormatter.buildPerTaskReminderScheduleList(
            taskWithDetails = details,
            nowMillis = nowMillis,
            zoneId = zoneId,
        )
        if (scheduleText.isNotBlank()) {
            builder.append("\n")
            builder.appendBoldColored("提醒排期: ", tierColor)
            builder.append(scheduleText)
        } else if (countdown.tier == UrgencyTier.OVERDUE && task.overdueNagCount > 0) {
            builder.append("\n")
            builder.appendBoldColored("逾期记录: ", tierColor)
            builder.append("已静默补提醒 ${task.overdueNagCount} 次")
        }
        val noteText = task.rawContent.trim()
            .takeIf { it.isNotEmpty() && it != task.title.trim() }
            ?.take(320)
        if (!noteText.isNullOrEmpty()) {
            builder.append("\n")
            builder.appendBoldColored("原文: ", tierColor)
            builder.append(noteText)
        }
        val links = task.extractedLinks()
        if (links.isNotEmpty()) {
            builder.append("\n")
            builder.appendBoldColored("链接(${links.size}): ", tierColor)
            builder.append(links.joinToString(" | ") { "${it.label} (${it.url})" }.take(240))
        }
        return builder
    }

    private fun SpannableStringBuilder.appendBoldColored(text: String, color: Int) {
        val start = length
        append(text)
        setSpan(ForegroundColorSpan(color), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        setSpan(StyleSpan(Typeface.BOLD), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun SpannableStringBuilder.appendColored(text: String, color: Int) {
        val start = length
        append(text)
        setSpan(ForegroundColorSpan(color), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun tierTextColor(tier: UrgencyTier): Int {
        val colorRes = when (tier) {
            UrgencyTier.OVERDUE -> R.color.as_notif_overdue
            UrgencyTier.CRITICAL -> R.color.as_notif_critical
            UrgencyTier.SOON -> R.color.as_notif_soon
            UrgencyTier.UPCOMING -> R.color.as_notif_upcoming
            UrgencyTier.UNSCHEDULED -> R.color.as_notif_unscheduled
        }
        return context.getColor(colorRes)
    }

    fun cancelTaskNotification(taskId: Long) {
        manager.cancel(taskNotificationId(taskId))
        manager.cancel(persistentTaskNotificationId(taskId))
    }

    fun cancelPersistentCardOnly(taskId: Long) {
        if (taskId > 0L) {
            manager.cancel(persistentTaskNotificationId(taskId))
        }
    }

    private fun actionActivityIntent(
        intent: Intent,
        requestCode: Int,
    ): PendingIntent = PendingIntent.getActivity(
        context,
        requestCode,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun actionBroadcastIntent(
        action: String,
        taskId: Long,
        requestCode: Int,
        snoozeMinutes: Int = 15,
    ): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_TASK_ID, taskId)
            putExtra(EXTRA_SNOOZE_MINUTES, snoozeMinutes)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        private val LEGACY_PERSISTENT_CHANNELS = listOf(
            "channel_persistent_summary",
            "channel_persistent_summary_v2",
        )
        private const val LEGACY_PERSISTENT_SUMMARY_ID = 10_001
        private const val MAX_NOTIFICATION_ROWS = 8
        private const val MAX_PERSISTENT_TASK_NOTIFICATIONS = 18
        private const val MAX_BOARD_COLLAPSED_ROWS = 4
        private const val MAX_BOARD_EXPANDED_ROWS = 10

        private val COLLAPSED_BOARD_SLOTS = listOf(
            BoardSlotSpec(R.id.notif_c_row_1, R.id.notif_c_rem_glow_1, R.id.notif_c_rem_plain_1, R.id.notif_c_evt_1),
            BoardSlotSpec(R.id.notif_c_row_2, R.id.notif_c_rem_glow_2, R.id.notif_c_rem_plain_2, R.id.notif_c_evt_2),
            BoardSlotSpec(R.id.notif_c_row_3, R.id.notif_c_rem_glow_3, R.id.notif_c_rem_plain_3, R.id.notif_c_evt_3),
            BoardSlotSpec(R.id.notif_c_row_4, R.id.notif_c_rem_glow_4, R.id.notif_c_rem_plain_4, R.id.notif_c_evt_4),
        )

        private val EXPANDED_BOARD_SLOTS = listOf(
            BoardSlotSpec(R.id.notif_e_row_1, R.id.notif_e_rem_glow_1, R.id.notif_e_rem_plain_1, R.id.notif_e_evt_1),
            BoardSlotSpec(R.id.notif_e_row_2, R.id.notif_e_rem_glow_2, R.id.notif_e_rem_plain_2, R.id.notif_e_evt_2),
            BoardSlotSpec(R.id.notif_e_row_3, R.id.notif_e_rem_glow_3, R.id.notif_e_rem_plain_3, R.id.notif_e_evt_3),
            BoardSlotSpec(R.id.notif_e_row_4, R.id.notif_e_rem_glow_4, R.id.notif_e_rem_plain_4, R.id.notif_e_evt_4),
            BoardSlotSpec(R.id.notif_e_row_5, R.id.notif_e_rem_glow_5, R.id.notif_e_rem_plain_5, R.id.notif_e_evt_5),
            BoardSlotSpec(R.id.notif_e_row_6, R.id.notif_e_rem_glow_6, R.id.notif_e_rem_plain_6, R.id.notif_e_evt_6),
            BoardSlotSpec(R.id.notif_e_row_7, R.id.notif_e_rem_glow_7, R.id.notif_e_rem_plain_7, R.id.notif_e_evt_7),
            BoardSlotSpec(R.id.notif_e_row_8, R.id.notif_e_rem_glow_8, R.id.notif_e_rem_plain_8, R.id.notif_e_evt_8),
            BoardSlotSpec(R.id.notif_e_row_9, R.id.notif_e_rem_glow_9, R.id.notif_e_rem_plain_9, R.id.notif_e_evt_9),
            BoardSlotSpec(R.id.notif_e_row_10, R.id.notif_e_rem_glow_10, R.id.notif_e_rem_plain_10, R.id.notif_e_evt_10),
        )

        private const val TASK_ID_MODULUS = 100_000
        private const val REMINDER_TASK_ID_START = 20_000
        private const val PERSISTENT_TASK_ID_START = 200_000

        private const val NORMAL_COMPLETE_REQ_BASE = 300_000
        private const val NORMAL_SNOOZE15_REQ_BASE = 400_000
        private const val NORMAL_SNOOZE1H_REQ_BASE = 500_000
        private const val STRONG_FULLSCREEN_REQ_BASE = 600_000
        private const val STRONG_COMPLETE_REQ_BASE = 700_000
        private const val STRONG_SNOOZE15_REQ_BASE = 800_000
        private const val REQ_EMPTY_OPEN_MAIN = 900_001
        private const val REQ_QUICK_CAPTURE = 900_002
        private const val STRONG_DISMISS_REQ_BASE = 950_000
        private const val PER_TASK_OPEN_REQ_BASE = 1_000_000
        private const val PER_TASK_COMPLETE_REQ_BASE = 1_100_000
        private const val REMINDER_DISMISS_REQ_BASE = 1_200_000

        const val CHANNEL_NORMAL_REMINDER = "channel_normal_reminder"
        const val CHANNEL_SILENT_DEADLINE = "channel_ddl_silent"
        const val CHANNEL_STRONG_ALARM = "channel_strong_alarm"
        const val CHANNEL_PERSISTENT_SUMMARY = "channel_persistent_summary_v3"
        const val CHANNEL_DAILY_BRIEFING = "channel_daily_briefing"

        const val PERSISTENT_SUMMARY_ID = 10_010
        const val PERSISTENT_EMPTY_ID = PERSISTENT_SUMMARY_ID
        const val ALARM_FOREGROUND_ID = 10_002
        const val BRIEFING_MORNING_ID = 10_003
        const val BRIEFING_EVENING_ID = 10_004

        const val EXTRA_TASK_ID = "extra_task_id"
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
        const val EXTRA_SNOOZE_MINUTES = "extra_snooze_minutes"

        private fun taskNotificationOffset(taskId: Long): Int =
            (Math.floorMod(taskId, TASK_ID_MODULUS.toLong())).toInt()

        fun taskNotificationId(taskId: Long): Int =
            REMINDER_TASK_ID_START + taskNotificationOffset(taskId)

        fun persistentTaskNotificationId(taskId: Long): Int =
            PERSISTENT_TASK_ID_START + taskNotificationOffset(taskId)

        private fun isReminderTaskNotificationId(notificationId: Int): Boolean =
            notificationId in REMINDER_TASK_ID_START until (REMINDER_TASK_ID_START + TASK_ID_MODULUS)

        private fun isPersistentTaskNotificationId(notificationId: Int): Boolean =
            notificationId in PERSISTENT_TASK_ID_START until (PERSISTENT_TASK_ID_START + TASK_ID_MODULUS)
    }
}
