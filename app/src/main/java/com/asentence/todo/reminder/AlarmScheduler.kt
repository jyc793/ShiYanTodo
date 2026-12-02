package com.asentence.todo.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.asentence.todo.data.local.TaskEntity
import com.asentence.todo.data.local.TaskReminderEntity
import com.asentence.todo.data.model.ReminderKind
import com.asentence.todo.ui.main.MainActivity
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

enum class AlarmScheduleResult {
    ALARM_CLOCK,
    EXACT_IDLE,
    INEXACT_DEGRADED,
    SKIPPED,
}

class AlarmScheduler(private val context: Context) {

    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    fun canScheduleExactAlarms(): Boolean = alarmManager.canScheduleExactAlarms()

    fun scheduleReminder(task: TaskEntity, reminder: TaskReminderEntity): AlarmScheduleResult {
        val now = System.currentTimeMillis()
        if (reminder.triggerAtMillis <= now || reminder.isFired) {
            return AlarmScheduleResult.SKIPPED
        }
        if (reminder.kind == ReminderKind.DAILY_STRONG_ALARM) {
            val deadline = task.deadlineAtMillis
            if (!task.hasDailyStrongAlarm() || deadline == null || reminder.triggerAtMillis >= deadline) {
                return AlarmScheduleResult.SKIPPED
            }
        }

        val pendingIntent = reminderPendingIntent(
            reminderId = reminder.id,
            taskId = task.id,
            flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return AlarmScheduleResult.SKIPPED

        val useAlarmClock = shouldUseAlarmClock(
            isStrongAlarm = task.isStrongAlarm,
            isDeadlineTask = task.deadlineAtMillis != null,
            kind = reminder.kind,
            hasDailyStrongAlarm = task.hasDailyStrongAlarm(),
        )

        return scheduleExactOrFallback(
            triggerAtMillis = reminder.triggerAtMillis,
            pendingIntent = pendingIntent,
            useAlarmClock = useAlarmClock,
        )
    }

    fun cancelReminder(reminderId: Long, taskId: Long) {
        val pendingIntent = reminderPendingIntent(
            reminderId = reminderId,
            taskId = taskId,
            flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    fun scheduleDailyBriefing(
        isMorning: Boolean,
        enabled: Boolean,
        hour: Int,
        minute: Int,
        forceNextDay: Boolean = false,
    ) {
        val action = if (isMorning) {
            ReminderAlarmReceiver.ACTION_MORNING_BRIEFING
        } else {
            ReminderAlarmReceiver.ACTION_EVENING_BRIEFING
        }
        val requestCode = if (isMorning) REQ_MORNING_BRIEFING else REQ_EVENING_BRIEFING
        val existing = PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, ReminderAlarmReceiver::class.java).setAction(action),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (!enabled) {
            if (existing != null) {
                alarmManager.cancel(existing)
                existing.cancel()
            }
            return
        }

        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.now(zone)
        var target = ZonedDateTime.of(
            LocalDate.now(zone),
            LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59)),
            zone,
        )
        if (forceNextDay || !target.isAfter(now)) {
            target = target.plusDays(1)
        }

        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, ReminderAlarmReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        scheduleExactOrFallback(
            triggerAtMillis = target.toInstant().toEpochMilli(),
            pendingIntent = pi,
            useAlarmClock = false,
        )
    }

    fun scheduleSurfaceBoundarySync(triggerAtMillis: Long?) {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ReminderAlarmReceiver.ACTION_SURFACE_SYNC
        }
        if (triggerAtMillis == null) {
            val existing = PendingIntent.getBroadcast(
                context,
                REQ_SURFACE_BOUNDARY_SYNC,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (existing != null) {
                alarmManager.cancel(existing)
                existing.cancel()
            }
            return
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQ_SURFACE_BOUNDARY_SYNC,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        scheduleExactOrFallback(
            triggerAtMillis = triggerAtMillis,
            pendingIntent = pi,
            useAlarmClock = false,
        )
    }

    private fun scheduleExactOrFallback(
        triggerAtMillis: Long,
        pendingIntent: PendingIntent,
        useAlarmClock: Boolean,
    ): AlarmScheduleResult {
        if (canScheduleExactAlarms()) {
            val scheduled = runCatching {
                if (useAlarmClock) {
                    val showIntent = PendingIntent.getActivity(
                        context,
                        REQ_SHOW_APP,
                        Intent(context, MainActivity::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    alarmManager.setAlarmClock(
                        AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent),
                        pendingIntent,
                    )
                    AlarmScheduleResult.ALARM_CLOCK
                } else {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerAtMillis,
                        pendingIntent,
                    )
                    AlarmScheduleResult.EXACT_IDLE
                }
            }
            if (scheduled.isSuccess) {
                return scheduled.getOrThrow()
            }
        }

        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAtMillis,
            pendingIntent,
        )
        return AlarmScheduleResult.INEXACT_DEGRADED
    }

    private fun reminderPendingIntent(
        reminderId: Long,
        taskId: Long,
        flags: Int,
    ): PendingIntent? {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ReminderAlarmReceiver.ACTION_FIRE_REMINDER
            putExtra(NotificationHelper.EXTRA_REMINDER_ID, reminderId)
            putExtra(NotificationHelper.EXTRA_TASK_ID, taskId)
        }
        val requestCode = 100_000 + (reminderId % 900_000).toInt()
        return PendingIntent.getBroadcast(context, requestCode, intent, flags)
    }

    companion object {
        private const val REQ_MORNING_BRIEFING = 80_001
        private const val REQ_EVENING_BRIEFING = 80_002
        private const val REQ_SHOW_APP = 80_003
        private const val REQ_SURFACE_BOUNDARY_SYNC = 80_004

        fun shouldUseAlarmClock(
            isStrongAlarm: Boolean,
            isDeadlineTask: Boolean,
            kind: ReminderKind,
            hasDailyStrongAlarm: Boolean = false,
        ): Boolean {
            if (!isDeadlineTask) return false
            if (kind == ReminderKind.DAILY_STRONG_ALARM) return hasDailyStrongAlarm
            if (!isStrongAlarm) return false
            return kind == ReminderKind.ADVANCE_1D ||
                kind == ReminderKind.ADVANCE_2H ||
                kind == ReminderKind.CUSTOM_ADVANCE
        }
    }
}
