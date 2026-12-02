package com.asentence.todo.ui.confirm

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.asentence.todo.ASentenceApplication
import com.asentence.todo.data.local.TaskWithDetails
import com.asentence.todo.data.model.TaskStatus
import com.asentence.todo.data.prefs.AppSettings
import com.asentence.todo.reminder.AlarmPlaybackService
import com.asentence.todo.reminder.NotificationHelper
import com.asentence.todo.ui.components.AuroraOverlayBackdrop
import com.asentence.todo.ui.components.GlassCard
import com.asentence.todo.ui.components.UnifiedConfirmKind
import com.asentence.todo.ui.components.UnifiedGlassConfirmContent
import com.asentence.todo.ui.components.buildTaskCompleteConfirmRequest
import com.asentence.todo.ui.components.buildTaskDeleteConfirmRequest
import com.asentence.todo.ui.theme.ASentenceTheme
import com.asentence.todo.ui.theme.resolveIsDarkTheme
import kotlinx.coroutines.launch

private val ConfirmModalEase = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

/**
 * Lightweight translucent aurora confirmation overlay launched directly from the desktop widget
 * or notification shade action buttons without pulling the full app foreground UI.
 */
class TaskConfirmActionActivity : ComponentActivity() {

    private var taskIdState = mutableLongStateOf(-1L)
    private var confirmKindState = mutableStateOf(UnifiedConfirmKind.COMPLETE_TASK)
    private var isExecutingAction = false

    override fun onCreate(savedInstanceState: Bundle?) {
        setShowWhenLocked(true)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        readIntentExtras(intent)
        if (taskIdState.longValue <= 0L) {
            finishWithoutAnimation()
            return
        }

        val app = application as ASentenceApplication
        val container = app.container

        setContent {
            val settings by container.prefs.settingsFlow
                .collectAsStateWithLifecycle(initialValue = AppSettings())
            val taskId = taskIdState.longValue
            val kind = confirmKindState.value
            var taskDetails by remember(taskId) { mutableStateOf<TaskWithDetails?>(null) }
            var loaded by remember(taskId) { mutableStateOf(false) }

            LaunchedEffect(taskId) {
                isExecutingAction = false
                val found = container.repository.getTaskById(taskId)
                taskDetails = found
                loaded = true
                if (found == null || (kind == UnifiedConfirmKind.COMPLETE_TASK && found.task.status == TaskStatus.COMPLETED)) {
                    finishWithoutAnimation()
                }
            }

            val darkTheme = resolveIsDarkTheme(settings.themeMode, isSystemInDarkTheme())
            val visibleState = remember(taskId, kind) {
                MutableTransitionState(false).apply { targetState = true }
            }

            ASentenceTheme(darkTheme = darkTheme) {
                BackHandler { finishWithoutAnimation() }

                AuroraOverlayBackdrop(
                    onClickOutside = { finishWithoutAnimation() },
                ) {
                    val details = taskDetails
                    if (loaded && details != null) {
                        val confirmRequest = remember(details, kind) {
                            if (kind == UnifiedConfirmKind.DELETE_TASK) {
                                buildTaskDeleteConfirmRequest(details)
                            } else {
                                buildTaskCompleteConfirmRequest(details)
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .navigationBarsPadding()
                                .padding(horizontal = 20.dp, vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            AnimatedVisibility(
                                visibleState = visibleState,
                                enter = fadeIn(tween(130)) + scaleIn(
                                    initialScale = 0.94f,
                                    animationSpec = tween(165, easing = ConfirmModalEase),
                                ),
                            ) {
                                GlassCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .widthIn(max = 420.dp)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = {},
                                        ),
                                    cornerRadius = 26.dp,
                                    elevated = true,
                                    opaqueFrost = true,
                                    urgencyTier = confirmRequest.urgencyTier,
                                    enableDynamicGlow = true,
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(18.dp),
                                    ) {
                                        UnifiedGlassConfirmContent(
                                            request = confirmRequest,
                                            onDismiss = { finishWithoutAnimation() },
                                            onConfirm = {
                                                if (isExecutingAction) return@UnifiedGlassConfirmContent
                                                isExecutingAction = true
                                                lifecycleScope.launch {
                                                    if (AlarmPlaybackService.activeTaskId == taskId) {
                                                        AlarmPlaybackService.stop(this@TaskConfirmActionActivity)
                                                    }
                                                    container.notificationHelper.cancelTaskNotification(taskId)
                                                    if (kind == UnifiedConfirmKind.DELETE_TASK) {
                                                        container.repository.deleteTask(taskId)
                                                    } else {
                                                        container.repository.completeTask(taskId)
                                                    }
                                                    finishWithoutAnimation()
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntentExtras(intent)
        if (taskIdState.longValue <= 0L) {
            finishWithoutAnimation()
        }
    }

    private fun readIntentExtras(intent: Intent?) {
        taskIdState.longValue = intent?.getLongExtra(NotificationHelper.EXTRA_TASK_ID, -1L) ?: -1L
        val rawKind = intent?.getStringExtra(EXTRA_CONFIRM_KIND)
        confirmKindState.value = rawKind
            ?.let { runCatching { UnifiedConfirmKind.valueOf(it) }.getOrNull() }
            ?: UnifiedConfirmKind.COMPLETE_TASK
    }

    private fun finishWithoutAnimation() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA_CONFIRM_KIND = "extra_confirm_kind"

        fun createCompleteIntent(context: Context, taskId: Long): Intent =
            Intent(context, TaskConfirmActionActivity::class.java).apply {
                action = "com.asentence.todo.ACTION_CONFIRM_COMPLETE_$taskId"
                putExtra(NotificationHelper.EXTRA_TASK_ID, taskId)
                putExtra(EXTRA_CONFIRM_KIND, UnifiedConfirmKind.COMPLETE_TASK.name)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
            }
    }
}
