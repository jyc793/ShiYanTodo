package com.asentence.todo.reminder

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.IBinder
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.ServiceCompat
import com.asentence.todo.ASentenceApplication
import com.asentence.todo.ui.alarm.FullScreenAlarmActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class AlarmPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var autoStopJob: Job? = null
    private var effectsRampJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        val taskId = intent?.getLongExtra(NotificationHelper.EXTRA_TASK_ID, -1L) ?: -1L
        val rawTitle = intent?.getStringExtra(EXTRA_TASK_TITLE).orEmpty()
        val subtitle = intent?.getStringExtra(EXTRA_SUBTITLE).orEmpty().ifBlank { "重要任务时间到" }
        val targetMillis = intent?.getLongExtra(EXTRA_TARGET_MILLIS, -1L)?.takeIf { it > 0L }
        val isDeadline = intent?.getBooleanExtra(EXTRA_IS_DEADLINE, true) ?: true
        val app = application as ASentenceApplication

        val previousTaskId = activeTaskId
        val previousSubtitle = activeSubtitle
        if (taskId > 0) {
            activeTaskId = taskId
            activeSubtitle = subtitle
        }

        // Post the full strong-alarm notification (including fullScreenIntent) synchronously on initial add
        // so SystemUI never suppresses or mutes a rapid placeholder -> update transition.
        val initialNotif = app.container.notificationHelper.buildStrongAlarmNotification(
            taskId = taskId,
            taskTitle = rawTitle,
            subtitle = subtitle,
            targetTimeMillis = targetMillis,
            isDeadline = isDeadline,
        )
        app.container.notificationHelper.cancelPersistentCardOnly(taskId)
        ServiceCompat.startForeground(
            this,
            NotificationHelper.ALARM_FOREGROUND_ID,
            initialNotif,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )

        val currentGeneration = ++commandGeneration
        serviceScope.launch {
            if (previousTaskId != null && previousTaskId > 0 && previousTaskId != taskId) {
                val prevDetails = app.container.repository.getTaskById(previousTaskId)
                if (prevDetails != null) {
                    app.container.notificationHelper.showNormalReminder(
                        taskWithDetails = prevDetails,
                        subtitle = "强闹钟已切至新提醒 · ${previousSubtitle ?: "请及时处理"}",
                        deadlineChronometerMillis = prevDetails.task.deadlineAtMillis,
                        showSnoozeActions = false,
                    )
                }
            }

            val details = if (taskId > 0) app.container.repository.getTaskById(taskId) else null
            if (details == null || currentGeneration != commandGeneration) {
                if (currentGeneration == commandGeneration) {
                    stopSelfCleanly()
                }
                return@launch
            }
            if (rawTitle.isBlank() && details.task.title.isNotBlank()) {
                val updated = app.container.notificationHelper.buildStrongAlarmNotification(details, subtitle)
                getSystemService(NotificationManager::class.java)
                    .notify(NotificationHelper.ALARM_FOREGROUND_ID, updated)
            }

            val settings = app.container.prefs.getSettings()
            startAlertEffects(
                vibrationOnlyWhenSilent = settings.vibrationOnlyWhenSilent,
                customRingtoneUri = settings.alarmRingtoneUri,
            )

            // Launch FullScreenAlarmActivity directly as well (paired with singleTask + showWhenLocked + fullScreenIntent)
            // so HyperOS shows and wakes the screen reliably even when locked/dozing.
            runCatching {
                startActivity(FullScreenAlarmActivity.createIntent(this@AlarmPlaybackService, taskId, subtitle))
            }

            autoStopJob?.cancel()
            autoStopJob = launch {
                delay(90_000L)
                app.container.notificationHelper.showNormalReminder(
                    taskWithDetails = details,
                    subtitle = "未及时响应强闹钟 · $subtitle",
                    deadlineChronometerMillis = details.task.deadlineAtMillis,
                    showSnoozeActions = false,
                )
                stopSelfCleanly()
            }
        }
        return START_NOT_STICKY
    }

    private fun startAlertEffects(
        vibrationOnlyWhenSilent: Boolean,
        customRingtoneUri: String?,
    ) {
        stopAlertEffects()

        val alarmVibAttributes = VibrationAttributes.Builder()
            .setUsage(VibrationAttributes.USAGE_ALARM)
            .build()
        val vibManager = getSystemService(VibratorManager::class.java)
        val vibTimings = longArrayOf(0L, 450L, 150L, 550L, 280L)
        val vibAmplitudes = intArrayOf(0, 255, 0, 255, 0)
        vibrator = vibManager.defaultVibrator.apply {
            val effect = if (hasAmplitudeControl()) {
                VibrationEffect.createWaveform(vibTimings, vibAmplitudes, 0)
            } else {
                VibrationEffect.createWaveform(vibTimings, 0)
            }
            vibrate(effect, alarmVibAttributes)
        }

        val audioManager = getSystemService(AudioManager::class.java)
        val isSilentOrVibrate = audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL
        val shouldPlayAudio = !(vibrationOnlyWhenSilent && isSilentOrVibrate)

        if (shouldPlayAudio) {
            mediaPlayer = startAlarmMediaPlayer(
                context = this,
                customRingtoneUri = customRingtoneUri,
                initialVolume = 0.08f,
            )
            effectsRampJob = serviceScope.launch {
                val steps = 20
                for (step in 1..steps) {
                    delay(250L)
                    val progress = step.toFloat() / steps.toFloat()
                    val vol = (0.08f + (1.0f - 0.08f) * progress).coerceIn(0.08f, 1.0f)
                    mediaPlayer?.runCatching { setVolume(vol, vol) }
                }
            }
        }
    }

    private fun stopAlertEffects() {
        effectsRampJob?.cancel()
        effectsRampJob = null
        mediaPlayer?.runCatching {
            if (isPlaying) stop()
            release()
        }
        mediaPlayer = null
        vibrator?.cancel()
        vibrator = null
    }

    private fun stopSelfCleanly() {
        commandGeneration++
        activeTaskId = null
        activeSubtitle = null
        autoStopJob?.cancel()
        stopAlertEffects()
        stopForeground(STOP_FOREGROUND_REMOVE)
        (application as? ASentenceApplication)?.refreshSurfacesAsync()
        stopSelf()
    }

    override fun onDestroy() {
        commandGeneration++
        activeTaskId = null
        activeSubtitle = null
        stopAlertEffects()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.asentence.todo.ALARM_START"
        const val ACTION_STOP = "com.asentence.todo.ALARM_STOP"
        const val EXTRA_TASK_TITLE = "extra_task_title"
        const val EXTRA_SUBTITLE = "extra_subtitle"
        const val EXTRA_TARGET_MILLIS = "extra_target_millis"
        const val EXTRA_IS_DEADLINE = "extra_is_deadline"

        @Volatile
        var activeTaskId: Long? = null
            private set

        @Volatile
        private var activeSubtitle: String? = null

        @Volatile
        private var commandGeneration: Long = 0L

        fun start(
            context: Context,
            taskId: Long,
            taskTitle: String,
            subtitle: String,
            targetTimeMillis: Long? = null,
            isDeadline: Boolean = true,
        ): Boolean {
            val prevId = activeTaskId
            val prevSub = activeSubtitle
            if (taskId > 0) {
                activeTaskId = taskId
                activeSubtitle = subtitle
            }
            val intent = Intent(context, AlarmPlaybackService::class.java).apply {
                action = ACTION_START
                putExtra(NotificationHelper.EXTRA_TASK_ID, taskId)
                putExtra(EXTRA_TASK_TITLE, taskTitle)
                putExtra(EXTRA_SUBTITLE, subtitle)
                targetTimeMillis?.let { putExtra(EXTRA_TARGET_MILLIS, it) }
                putExtra(EXTRA_IS_DEADLINE, isDeadline)
            }
            val started = runCatching {
                context.startForegroundService(intent)
            }.isSuccess
            if (!started) {
                activeTaskId = prevId
                activeSubtitle = prevSub
            }
            return started
        }

        fun stop(context: Context) {
            if (activeTaskId == null) return
            commandGeneration++
            activeTaskId = null
            activeSubtitle = null
            val intent = Intent(context, AlarmPlaybackService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }

        fun resolveRingtoneTitle(context: Context, customRingtoneUri: String?): String {
            if (customRingtoneUri.isNullOrBlank()) return "系统默认闹钟铃声"
            return runCatching {
                RingtoneManager.getRingtone(context, Uri.parse(customRingtoneUri))?.getTitle(context)
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "自定义闹钟铃声"
        }

        fun startAlarmMediaPlayer(
            context: Context,
            customRingtoneUri: String?,
            initialVolume: Float,
        ): MediaPlayer? {
            val defaultUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val customUri = customRingtoneUri
                ?.takeIf { it.isNotBlank() }
                ?.let { runCatching { Uri.parse(it) }.getOrNull() }

            for (uri in listOfNotNull(customUri, defaultUri).distinct()) {
                val created = runCatching {
                    MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ALARM)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build(),
                        )
                        setDataSource(context, uri)
                        isLooping = true
                        prepare()
                        setVolume(initialVolume, initialVolume)
                        start()
                    }
                }.getOrNull()
                if (created != null) return created
            }
            return null
        }
    }
}
