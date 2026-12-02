package com.asentence.todo.reminder

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.asentence.todo.ASentenceApplication
import com.asentence.todo.data.local.TaskReminderEntity
import com.asentence.todo.data.model.ReminderKind
import com.asentence.todo.data.model.TaskStatus
import com.asentence.todo.domain.time.CountdownFormatter
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

class ReminderAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val app = context.applicationContext as ASentenceApplication
        val pendingResult = goAsync()
        val exceptionHandler = CoroutineExceptionHandler { _, _ -> }

        CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler).launch {
            try {
                val container = app.container
                when (action) {
                    ACTION_FIRE_REMINDER -> {
                        val reminderId = intent.getLongExtra(NotificationHelper.EXTRA_REMINDER_ID, -1L)
                        val taskId = intent.getLongExtra(NotificationHelper.EXTRA_TASK_ID, -1L)
                        if (reminderId > 0 && taskId > 0) {
                            handleFireReminder(context, container, reminderId, taskId)
                        }
                    }
                    ACTION_COMPLETE_TASK -> {
                        val taskId = intent.getLongExtra(NotificationHelper.EXTRA_TASK_ID, -1L)
                        if (taskId > 0) {
                            if (AlarmPlaybackService.activeTaskId == taskId) {
                                AlarmPlaybackService.stop(context)
                            }
                            container.notificationHelper.cancelTaskNotification(taskId)
                            container.repository.completeTask(taskId)
                        }
                    }
                    ACTION_SNOOZE_TASK -> {
                        val taskId = intent.getLongExtra(NotificationHelper.EXTRA_TASK_ID, -1L)
                        val snoozeMins = intent.getIntExtra(NotificationHelper.EXTRA_SNOOZE_MINUTES, 15)
                        if (taskId > 0) {
                            if (AlarmPlaybackService.activeTaskId == taskId) {
                                AlarmPlaybackService.stop(context)
                            }
                            container.notificationHelper.cancelTaskNotification(taskId)
                            container.repository.snoozeTask(taskId, snoozeMins)
                        }
                    }
                    ACTION_DISMISS_ALARM -> {
                        val taskId = intent.getLongExtra(NotificationHelper.EXTRA_TASK_ID, -1L)
                        if (taskId > 0) {
                            val details = container.repository.getTaskById(taskId)
                            val deadline = details?.task?.deadlineAtMillis
                            val now = System.currentTimeMillis()
                            if (deadline != null && now >= deadline) {
                                container.repository.markNagAlarmSilenced(taskId)
                            }
                            container.notificationHelper.cancelTaskNotification(taskId)
                        }
                        AlarmPlaybackService.stop(context)
                    }
                    ACTION_REMINDER_DISMISSED, ACTION_SURFACE_SYNC -> {
                        container.sideEffects.refreshSurfaces()
                    }
                    ACTION_MORNING_BRIEFING, ACTION_EVENING_BRIEFING -> {
                        val isMorning = action == ACTION_MORNING_BRIEFING
                        val activeTasks = container.repository.getActiveTasksOnce()
                        container.notificationHelper.showDailyBriefing(isMorning, activeTasks)
                        val settings = container.prefs.getSettings()
                        container.alarmScheduler.scheduleDailyBriefing(
                            isMorning = true,
                            enabled = settings.morningBriefingEnabled,
                            hour = settings.morningBriefingHour,
                            minute = settings.morningBriefingMinute,
                            forceNextDay = isMorning,
                        )
                        container.alarmScheduler.scheduleDailyBriefing(
                            isMorning = false,
                            enabled = settings.eveningBriefingEnabled,
                            hour = settings.eveningBriefingHour,
                            minute = settings.eveningBriefingMinute,
                            forceNextDay = !isMorning,
                        )
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun handleFireReminder(
        context: Context,
        container: com.asentence.todo.AppContainer,
        reminderId: Long,
        taskId: Long,
    ) {
        val reminderDao = container.db.reminderDao()
        val taskDao = container.db.taskDao()
        val reminder = reminderDao.getById(reminderId) ?: return
        reminderDao.markFired(reminderId)

        val details = taskDao.getTaskById(taskId) ?: return
        if (details.task.status != TaskStatus.ACTIVE) return

        val now = System.currentTimeMillis()
        val settings = container.prefs.getSettings()
        val isQuietHours = settings.strongAlarmQuietHoursEnabled && isInStrongAlarmQuietHours(now)
        val isDndActive = isDoNotDisturbActive(context)
        val isDeadlineTask = details.task.deadlineAtMillis != null
        val isPastDeadline = details.task.deadlineAtMillis?.let { now >= it } == true
        val hasDailyStrongAlarm = details.task.hasDailyStrongAlarm()
        if (reminder.kind == ReminderKind.DAILY_STRONG_ALARM && (!isDeadlineTask || !hasDailyStrongAlarm || isPastDeadline)) {
            container.sideEffects.refreshSurfaces()
            return
        }
        val effectiveStrongAlarm = details.task.isStrongAlarm && !details.task.nagAlarmSilenced
        val subtitle = buildSubtitle(reminder, details.task.targetTimeMillis, isDeadlineTask, now)
        val delivery = resolveReminderDeliveryMode(
            reminderKind = reminder.kind,
            isDeadlineTask = isDeadlineTask,
            isStrongAlarm = effectiveStrongAlarm,
            isQuietHours = isQuietHours,
            hasDailyStrongAlarm = hasDailyStrongAlarm,
            isPastDeadline = isPastDeadline,
            isDndActive = isDndActive,
        )

        when (delivery) {
            ReminderDeliveryMode.STRONG_ALARM -> {
                val started = AlarmPlaybackService.start(
                    context = context,
                    taskId = taskId,
                    taskTitle = details.task.title,
                    subtitle = subtitle,
                    targetTimeMillis = details.task.targetTimeMillis,
                    isDeadline = isDeadlineTask,
                )
                if (!started) {
                    container.notificationHelper.showNormalReminder(
                        taskWithDetails = details,
                        subtitle = subtitle,
                        deadlineChronometerMillis = details.task.deadlineAtMillis,
                        showSnoozeActions = false,
                    )
                }
            }
            ReminderDeliveryMode.ADVANCE_COUNTDOWN_NOTIFICATION -> {
                container.notificationHelper.showNormalReminder(
                    taskWithDetails = details,
                    subtitle = subtitle,
                    deadlineChronometerMillis = details.task.deadlineAtMillis,
                    showSnoozeActions = false,
                )
            }
            ReminderDeliveryMode.SILENT_DEADLINE_NOTIFICATION -> {
                val chronometerTarget = details.task.deadlineAtMillis?.takeIf { !isPastDeadline && isDndActive }
                val finalSubtitle = if (isDndActive && !isPastDeadline) "$subtitle · 勿扰已静音" else subtitle
                container.notificationHelper.showSilentDeadlineNotification(
                    taskWithDetails = details,
                    subtitle = finalSubtitle,
                    deadlineChronometerMillis = chronometerTarget,
                )
            }
            ReminderDeliveryMode.NORMAL_NOTIFICATION -> {
                container.notificationHelper.showNormalReminder(
                    taskWithDetails = details,
                    subtitle = subtitle,
                    deadlineChronometerMillis = null,
                    showSnoozeActions = !isDeadlineTask,
                )
            }
        }

        if (reminder.kind == ReminderKind.DAILY_STRONG_ALARM) {
            val nextLookupMillis = maxOf(now, reminder.triggerAtMillis + 1_000L)
            container.repository.ensureNextDailyStrongAlarm(taskId, nextLookupMillis)?.let { (task, nextReminder) ->
                container.alarmScheduler.scheduleReminder(task, nextReminder)
            }
        }

        // Schedule overdue nag follow-up (always silent notification; never triggers strong alarm)
        val isAdvance = reminder.kind == ReminderKind.ADVANCE_1D ||
            reminder.kind == ReminderKind.ADVANCE_2H ||
            reminder.kind == ReminderKind.CUSTOM_ADVANCE
        val shouldNag = settings.overdueNagEnabled &&
            !details.task.nagAlarmSilenced &&
            !isAdvance &&
            (reminder.kind == ReminderKind.DEADLINE_POINT || reminder.kind == ReminderKind.EXACT_POINT || reminder.kind == ReminderKind.OVERDUE_NAG) &&
            details.task.overdueNagCount < settings.overdueNagMaxCount

        if (shouldNag) {
            val nextTrigger = now + TimeUnit.MINUTES.toMillis(settings.overdueNagIntervalMinutes.toLong())
            val nagEntity = TaskReminderEntity(
                taskId = taskId,
                triggerAtMillis = nextTrigger,
                kind = ReminderKind.OVERDUE_NAG,
            )
            val updatedRows = taskDao.incrementOverdueNagCount(taskId, now)
            if (updatedRows > 0) {
                val newId = reminderDao.insert(nagEntity)
                container.alarmScheduler.scheduleReminder(
                    details.task,
                    nagEntity.copy(id = newId),
                )
            }
        }

        container.sideEffects.refreshSurfaces()
    }

    private fun buildSubtitle(
        reminder: TaskReminderEntity,
        targetMillis: Long?,
        isDeadline: Boolean,
        nowMillis: Long,
    ): String {
        val timeText = targetMillis?.let { CountdownFormatter.formatDateTimeLabel(it, nowMillis) }.orEmpty()
        return when (reminder.kind) {
            ReminderKind.ADVANCE_1D -> "截止 $timeText · 提前1天提醒"
            ReminderKind.ADVANCE_2H -> "截止 $timeText · 提前2小时提醒"
            ReminderKind.CUSTOM_ADVANCE -> {
                val mins = reminder.offsetMinutes ?: 30
                "截止 $timeText · ${CountdownFormatter.formatAdvanceOffsetLabel(mins)}提醒"
            }
            ReminderKind.DAILY_STRONG_ALARM -> "截止 $timeText · 每日定时强闹钟"
            ReminderKind.DEADLINE_POINT -> "已到截止 $timeText · 请立即处理"
            ReminderKind.EXACT_POINT -> "提醒时间 $timeText"
            ReminderKind.SNOOZE -> if (isDeadline) "截止 $timeText · 延后提醒" else "延后提醒 · $timeText"
            ReminderKind.OVERDUE_NAG -> {
                val ddlLead = if (timeText.isNotEmpty()) "原定 $timeText · " else ""
                ddlLead + CountdownFormatter.format(targetMillis, isDeadline, nowMillis).text + "，请记得处理"
            }
        }
    }

    enum class ReminderDeliveryMode {
        STRONG_ALARM,
        ADVANCE_COUNTDOWN_NOTIFICATION,
        SILENT_DEADLINE_NOTIFICATION,
        NORMAL_NOTIFICATION,
    }

    companion object {
        const val ACTION_FIRE_REMINDER = "com.asentence.todo.ACTION_FIRE_REMINDER"
        const val ACTION_COMPLETE_TASK = "com.asentence.todo.ACTION_COMPLETE_TASK"
        const val ACTION_SNOOZE_TASK = "com.asentence.todo.ACTION_SNOOZE_TASK"
        const val ACTION_DISMISS_ALARM = "com.asentence.todo.ACTION_DISMISS_ALARM"
        const val ACTION_REMINDER_DISMISSED = "com.asentence.todo.ACTION_REMINDER_DISMISSED"
        const val ACTION_SURFACE_SYNC = "com.asentence.todo.ACTION_SURFACE_SYNC"
        const val ACTION_MORNING_BRIEFING = "com.asentence.todo.ACTION_MORNING_BRIEFING"
        const val ACTION_EVENING_BRIEFING = "com.asentence.todo.ACTION_EVENING_BRIEFING"

        fun isInStrongAlarmQuietHours(
            epochMillis: Long,
            zoneId: ZoneId = ZoneId.systemDefault(),
        ): Boolean {
            val hour = Instant.ofEpochMilli(epochMillis).atZone(zoneId).hour
            return hour >= 23 || hour < 8
        }

        fun isDoNotDisturbActive(context: Context): Boolean {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return false
            return nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        }

        /**
         * Strong alarm fires on:
         * - Advance reminders of DDL tasks when advance strong alarm is enabled outside quiet hours (23:00-08:00).
         * - Daily strong alarm reminders of DDL tasks before deadline (exempt from quiet hours).
         * When system Do Not Disturb is active, all strong alarms degrade to silent notification (no sound/vibration).
         * DDL arrival / overdue always degrade to silent notification; non-DDL uses normal notification.
         */
        fun resolveReminderDeliveryMode(
            reminderKind: ReminderKind,
            isDeadlineTask: Boolean,
            isStrongAlarm: Boolean,
            isQuietHours: Boolean = false,
            hasDailyStrongAlarm: Boolean = false,
            isPastDeadline: Boolean = false,
            isDndActive: Boolean = false,
        ): ReminderDeliveryMode {
            if (reminderKind == ReminderKind.DAILY_STRONG_ALARM) {
                return when {
                    !isDeadlineTask || !hasDailyStrongAlarm || isPastDeadline ->
                        ReminderDeliveryMode.SILENT_DEADLINE_NOTIFICATION
                    isDndActive -> ReminderDeliveryMode.SILENT_DEADLINE_NOTIFICATION
                    else -> ReminderDeliveryMode.STRONG_ALARM
                }
            }
            val isAdvance = reminderKind == ReminderKind.ADVANCE_1D ||
                reminderKind == ReminderKind.ADVANCE_2H ||
                reminderKind == ReminderKind.CUSTOM_ADVANCE
            return when {
                isAdvance && isDeadlineTask && isStrongAlarm && isDndActive && !isPastDeadline ->
                    ReminderDeliveryMode.SILENT_DEADLINE_NOTIFICATION
                isAdvance && isDeadlineTask && isStrongAlarm && !isQuietHours && !isPastDeadline ->
                    ReminderDeliveryMode.STRONG_ALARM
                isAdvance -> ReminderDeliveryMode.ADVANCE_COUNTDOWN_NOTIFICATION
                reminderKind == ReminderKind.DEADLINE_POINT || reminderKind == ReminderKind.OVERDUE_NAG ->
                    ReminderDeliveryMode.SILENT_DEADLINE_NOTIFICATION
                else -> ReminderDeliveryMode.NORMAL_NOTIFICATION
            }
        }
    }
}
