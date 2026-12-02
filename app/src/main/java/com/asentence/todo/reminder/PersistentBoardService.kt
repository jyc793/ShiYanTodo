package com.asentence.todo.reminder

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.asentence.todo.ASentenceApplication
import com.asentence.todo.data.model.AppThemeMode
import com.asentence.todo.domain.time.CountdownFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Hosts the persistent countdown board under a compliant `specialUse` foreground service so
 * HyperOS FoldCoordinator recognizes the persistent card as an active service (`FLAG_FOREGROUND_SERVICE`)
 * instead of silently collapsing it into 「更多通知」.
 */
class PersistentBoardService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastSyncedSignature: String? = null
    private var syncJob: Job? = null
    private var tickReceiverRegistered = false

    private val surfaceTickReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action == Intent.ACTION_TIME_TICK ||
                action == Intent.ACTION_SCREEN_ON ||
                action == Intent.ACTION_USER_PRESENT
            ) {
                triggerDiffSurfaceSync(force = action != Intent.ACTION_TIME_TICK)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            this,
            surfaceTickReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        tickReceiverRegistered = true
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            isRunning = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val app = application as ASentenceApplication
        val notification = latestNotification
            ?: app.container.notificationHelper.buildFallbackBoardNotification()

        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            NotificationHelper.PERSISTENT_SUMMARY_ID,
            notification,
            fgsType,
        )
        isRunning = true

        // If restarted by the system with a null intent after process eviction, refresh real task rows.
        if (intent == null || latestNotification == null) {
            serviceScope.launch {
                runCatching { app.container.sideEffects.refreshSurfaces() }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        if (tickReceiverRegistered) {
            runCatching { unregisterReceiver(surfaceTickReceiver) }
            tickReceiverRegistered = false
        }
        syncJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun triggerDiffSurfaceSync(force: Boolean) {
        if (syncJob?.isActive == true) return
        val app = application as? ASentenceApplication ?: return
        syncJob = serviceScope.launch {
            runCatching {
                val now = System.currentTimeMillis()
                val container = app.container
                val settings = container.prefs.getSettings()
                val tasks = container.db.taskDao().getActiveTasksOnce()
                val isDark = when (settings.themeMode) {
                    AppThemeMode.LIGHT -> false
                    AppThemeMode.DARK -> true
                    AppThemeMode.SYSTEM -> {
                        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                            Configuration.UI_MODE_NIGHT_YES
                    }
                }
                val sig = CountdownFormatter.buildSurfaceSyncSignature(tasks, now, isDark)
                if (force || sig != lastSyncedSignature) {
                    lastSyncedSignature = sig
                    container.sideEffects.refreshSurfaces()
                }
            }
        }
    }

    companion object {
        private const val ACTION_STOP = "com.asentence.todo.action.STOP_PERSISTENT_BOARD"

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        private var latestNotification: Notification? = null

        fun publish(
            context: Context,
            notification: Notification,
            manager: NotificationManager,
        ) {
            latestNotification = notification
            val hasActiveFgsFlag = runCatching {
                manager.activeNotifications.orEmpty().any {
                    it.id == NotificationHelper.PERSISTENT_SUMMARY_ID &&
                        (it.notification.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
                }
            }.getOrDefault(false)

            if (isRunning && hasActiveFgsFlag) {
                manager.notify(NotificationHelper.PERSISTENT_SUMMARY_ID, notification)
                return
            }

            val startedForeground = try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, PersistentBoardService::class.java),
                )
                true
            } catch (_: ForegroundServiceStartNotAllowedException) {
                false
            } catch (_: SecurityException) {
                false
            } catch (_: IllegalStateException) {
                false
            }

            if (!startedForeground) {
                manager.notify(NotificationHelper.PERSISTENT_SUMMARY_ID, notification)
            } else if (isRunning) {
                manager.notify(NotificationHelper.PERSISTENT_SUMMARY_ID, notification)
            }
        }

        fun stop(context: Context) {
            latestNotification = null
            if (!isRunning) return
            isRunning = false
            runCatching {
                context.stopService(Intent(context, PersistentBoardService::class.java))
            }
        }
    }
}
