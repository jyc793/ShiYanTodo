package com.asentence.todo

import android.app.Application
import com.asentence.todo.data.local.AppDatabase
import com.asentence.todo.data.prefs.AppPreferences
import com.asentence.todo.data.repository.ReminderSideEffects
import com.asentence.todo.data.repository.TaskRepository
import com.asentence.todo.domain.parser.LocalMessageParser
import com.asentence.todo.reminder.AlarmPlaybackService
import com.asentence.todo.reminder.AlarmScheduler
import com.asentence.todo.reminder.NotificationHelper
import com.asentence.todo.reminder.ReminderCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val db: AppDatabase = AppDatabase.getInstance(application)
    val prefs: AppPreferences = AppPreferences(application)
    val notificationHelper: NotificationHelper = NotificationHelper(application)
    val alarmScheduler: AlarmScheduler = AlarmScheduler(application)
    val messageParser: LocalMessageParser = LocalMessageParser()
    val sideEffects: ReminderSideEffects = ReminderCoordinator(
        context = application,
        db = db,
        prefs = prefs,
        alarmScheduler = alarmScheduler,
        notificationHelper = notificationHelper,
    )
    val repository: TaskRepository = TaskRepository(
        db = db,
        prefs = prefs,
        sideEffects = sideEffects,
    )
}

class ASentenceApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container.notificationHelper.ensureChannels()
        appScope.launch {
            container.repository.ensureSeedCategories()
            container.repository.cleanupExpiredCompleted()
            container.sideEffects.refreshSurfaces()
        }
    }

    fun refreshSurfacesAsync() {
        appScope.launch {
            container.sideEffects.refreshSurfaces()
        }
    }
}
