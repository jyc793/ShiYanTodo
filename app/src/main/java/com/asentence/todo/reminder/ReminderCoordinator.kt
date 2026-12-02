package com.asentence.todo.reminder

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import com.asentence.todo.data.local.AppDatabase
import com.asentence.todo.data.prefs.AppPreferences
import com.asentence.todo.data.repository.ReminderSideEffects
import com.asentence.todo.domain.time.CountdownFormatter
import com.asentence.todo.widget.CountdownGlanceWidget

class ReminderCoordinator(
    private val context: Context,
    private val db: AppDatabase,
    private val prefs: AppPreferences,
    private val alarmScheduler: AlarmScheduler,
    private val notificationHelper: NotificationHelper,
) : ReminderSideEffects {

    override suspend fun onTaskRemindersChanged(taskId: Long) {
        val details = db.taskDao().getTaskById(taskId) ?: return
        for (reminder in details.reminders) {
            if (!reminder.isFired) {
                alarmScheduler.scheduleReminder(details.task, reminder)
            }
        }
    }

    override suspend fun onTaskRemovedOrCompleted(taskId: Long, cancelledReminderIds: List<Long>) {
        for (reminderId in cancelledReminderIds) {
            alarmScheduler.cancelReminder(reminderId, taskId)
        }
        notificationHelper.cancelTaskNotification(taskId)
        if (AlarmPlaybackService.activeTaskId == taskId) {
            AlarmPlaybackService.stop(context)
        }
    }

    override suspend fun refreshSurfaces() {
        val now = System.currentTimeMillis()
        val settings = prefs.getSettings()
        val activeTasks = CountdownFormatter.sortActiveTasks(db.taskDao().getActiveTasksOnce(), nowMillis = now)
        notificationHelper.updatePersistentSummary(activeTasks, settings.persistentSummaryEnabled)
        alarmScheduler.scheduleDailyBriefing(
            isMorning = true,
            enabled = settings.morningBriefingEnabled,
            hour = settings.morningBriefingHour,
            minute = settings.morningBriefingMinute,
        )
        alarmScheduler.scheduleDailyBriefing(
            isMorning = false,
            enabled = settings.eveningBriefingEnabled,
            hour = settings.eveningBriefingHour,
            minute = settings.eveningBriefingMinute,
        )
        val nextBoundary = CountdownFormatter.computeNextSurfaceTransitionMillis(activeTasks, now)
        alarmScheduler.scheduleSurfaceBoundarySync(nextBoundary)
        SurfaceSyncWorker.ensureScheduled(
            context = context,
            hasScheduledTasks = activeTasks.any { it.task.targetTimeMillis != null },
        )
        runCatching {
            CountdownGlanceWidget.notifySurfaceTick(now)
            val widget = CountdownGlanceWidget()
            val manager = GlanceAppWidgetManager(context)
            for (glanceId in manager.getGlanceIds(CountdownGlanceWidget::class.java)) {
                updateAppWidgetState(context, glanceId) { prefs ->
                    prefs[CountdownGlanceWidget.REFRESH_TICK_KEY] = now
                }
            }
            widget.updateAll(context)
        }
    }
}
