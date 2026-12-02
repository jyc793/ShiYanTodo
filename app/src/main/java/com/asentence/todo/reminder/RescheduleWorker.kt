package com.asentence.todo.reminder

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.asentence.todo.ASentenceApplication

class RescheduleWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as ASentenceApplication
        val container = app.container
        container.repository.ensureSeedCategories()
        container.repository.cleanupExpiredCompleted()

        val now = System.currentTimeMillis()
        val futureReminders = container.db.reminderDao().getPendingFutureReminders(now)
        val activeTasks = container.db.taskDao().getActiveTasksOnce()
        val taskMap = activeTasks.associateBy { it.task.id }
        for (reminder in futureReminders) {
            val task = taskMap[reminder.taskId]?.task ?: continue
            container.alarmScheduler.scheduleReminder(task, reminder)
        }
        for (details in activeTasks) {
            if (details.task.hasDailyStrongAlarm()) {
                container.repository.ensureNextDailyStrongAlarm(details.task.id, now)
                    ?.let { (task, nextReminder) ->
                        container.alarmScheduler.scheduleReminder(task, nextReminder)
                    }
            }
        }

        container.sideEffects.refreshSurfaces()
        return Result.success()
    }
}
