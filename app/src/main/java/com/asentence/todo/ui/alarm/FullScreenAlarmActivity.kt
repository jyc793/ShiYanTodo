package com.asentence.todo.ui.alarm

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.asentence.todo.ASentenceApplication
import com.asentence.todo.R
import com.asentence.todo.data.local.TaskWithDetails
import com.asentence.todo.reminder.AlarmPlaybackService
import com.asentence.todo.reminder.NotificationHelper
import com.asentence.todo.ui.components.AuroraMood
import com.asentence.todo.ui.components.AuroraShaderBackground
import com.asentence.todo.ui.components.GlassCard
import com.asentence.todo.ui.components.GradientPillButton
import com.asentence.todo.ui.components.UnifiedConfirmKind
import com.asentence.todo.ui.components.UnifiedConfirmRequest
import com.asentence.todo.ui.components.UnifiedGlassConfirmDialog
import com.asentence.todo.ui.components.buildTaskCompleteConfirmRequest
import com.asentence.todo.ui.main.openExternalUrl
import com.asentence.todo.ui.theme.ASentenceTheme
import com.asentence.todo.ui.theme.LocalASentenceColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class FullScreenAlarmActivity : ComponentActivity() {

    private val taskIdState = mutableLongStateOf(-1L)
    private val subtitleState = mutableStateOf("重要任务提醒时间到")

    @OptIn(ExperimentalLayoutApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        updateFromIntent(intent)
        val app = application as ASentenceApplication

        setContent {
            val taskId = taskIdState.longValue
            val subtitle = subtitleState.value
            var taskDetails by remember { mutableStateOf<TaskWithDetails?>(null) }
            var currentClock by remember { mutableStateOf(LocalDateTime.now()) }
            var showCompleteConfirmDialog by remember { mutableStateOf(false) }
            val timeFormatter = remember { DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()) }
            val dateFormatter = remember { DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.SIMPLIFIED_CHINESE) }

            LaunchedEffect(Unit) {
                while (true) {
                    currentClock = LocalDateTime.now()
                    delay(1_000L)
                }
            }
            LaunchedEffect(taskId) {
                if (taskId > 0) {
                    taskDetails = app.container.repository.getTaskById(taskId)
                }
            }

            ASentenceTheme(darkTheme = true) {
                val colors = LocalASentenceColors.current
                AuroraShaderBackground(mood = AuroraMood.ALARM_URGENT) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(colors.alarmGlowA.copy(alpha = 0.24f))
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_alarm),
                                contentDescription = null,
                                tint = colors.alarmGlowB,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "拾言 · 强提醒闹钟",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                            )
                        }

                        Spacer(Modifier.height(18.dp))

                        Text(
                            text = currentClock.format(timeFormatter),
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontSize = 56.sp,
                                lineHeight = 62.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-1).sp,
                            ),
                            color = Color.White,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = currentClock.format(dateFormatter),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFCBD5E1),
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            GlassCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                                cornerRadius = 28.dp,
                                elevated = true,
                                opaqueFrost = true,
                            ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(22.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.alarmGlowB,
                                )
                                Text(
                                    text = taskDetails?.task?.title ?: "待办提醒",
                                    style = MaterialTheme.typography.headlineLarge,
                                    color = Color.White,
                                )
                                val raw = taskDetails?.task?.rawContent.orEmpty()
                                if (raw.isNotBlank() && raw != taskDetails?.task?.title) {
                                    Text(
                                        text = raw,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color(0xFFE2E8F0),
                                    )
                                }
                                val links = taskDetails?.task?.extractedLinks().orEmpty()
                                if (links.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        links.forEach { link ->
                                            Row(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Color.White.copy(alpha = 0.14f))
                                                    .clickable { openExternalUrl(this@FullScreenAlarmActivity, link.url) }
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_link),
                                                    contentDescription = null,
                                                    tint = colors.accentPrimary,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Text(
                                                    text = "打开 ${link.label}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = Color.White,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        }

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            GradientPillButton(
                                text = "标记为已完成",
                                iconRes = R.drawable.ic_check,
                                gradient = Brush.linearGradient(listOf(colors.alarmGlowA, colors.alarmGlowB)),
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
                                onClick = {
                                    showCompleteConfirmDialog = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Button(
                                    onClick = {
                                        AlarmPlaybackService.stop(this@FullScreenAlarmActivity)
                                        app.container.notificationHelper.cancelTaskNotification(taskId)
                                        lifecycleScope.launch {
                                            if (taskId > 0) {
                                                app.container.repository.snoozeTask(taskId, 15)
                                            }
                                            finish()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White.copy(alpha = 0.16f),
                                        contentColor = Color.White,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(52.dp),
                                ) {
                                    Text("延后 15 分钟")
                                }

                                Button(
                                    onClick = {
                                        AlarmPlaybackService.stop(this@FullScreenAlarmActivity)
                                        app.container.notificationHelper.cancelTaskNotification(taskId)
                                        lifecycleScope.launch {
                                            if (taskId > 0) {
                                                app.container.repository.snoozeTask(taskId, 60)
                                            }
                                            finish()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White.copy(alpha = 0.16f),
                                        contentColor = Color.White,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(52.dp),
                                ) {
                                    Text("延后 1 小时")
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    AlarmPlaybackService.stop(this@FullScreenAlarmActivity)
                                    app.container.notificationHelper.cancelTaskNotification(taskId)
                                    finish()
                                },
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = Color.White.copy(alpha = 0.08f),
                                    contentColor = Color(0xFFF1F5F9),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                            ) {
                                Text("停止响铃（保留待办）", color = Color(0xFFF1F5F9))
                            }
                        }
                    }

                    if (showCompleteConfirmDialog) {
                        val confirmRequest = remember(taskDetails) {
                            taskDetails?.let {
                                buildTaskCompleteConfirmRequest(it, fromAlarmScreen = true)
                            } ?: UnifiedConfirmRequest(
                                kind = UnifiedConfirmKind.COMPLETE_TASK,
                                subjectTitle = "当前待办",
                                hintText = "将把此待办标记为已完成，并停止本次闹钟与后续所有提醒。若仅需关闭本次响铃，请选择「停止响铃（保留待办）」。",
                                urgencyTier = com.asentence.todo.domain.time.UrgencyTier.OVERDUE,
                                confirmLabel = "确认完成",
                            )
                        }
                        UnifiedGlassConfirmDialog(
                            request = confirmRequest,
                            mood = AuroraMood.ALARM_URGENT,
                            onDismiss = { showCompleteConfirmDialog = false },
                            onConfirm = {
                                showCompleteConfirmDialog = false
                                AlarmPlaybackService.stop(this@FullScreenAlarmActivity)
                                app.container.notificationHelper.cancelTaskNotification(taskId)
                                lifecycleScope.launch {
                                    if (taskId > 0) {
                                        app.container.repository.completeTask(taskId)
                                    }
                                    finish()
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        updateFromIntent(intent)
    }

    private fun updateFromIntent(intent: Intent?) {
        taskIdState.longValue = intent?.getLongExtra(NotificationHelper.EXTRA_TASK_ID, -1L) ?: -1L
        subtitleState.value = intent?.getStringExtra(EXTRA_SUBTITLE).orEmpty().ifBlank { "重要任务提醒时间到" }
    }

    companion object {
        private const val EXTRA_SUBTITLE = "extra_subtitle"

        fun createIntent(context: Context, taskId: Long, subtitle: String): Intent =
            Intent(context, FullScreenAlarmActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
                putExtra(NotificationHelper.EXTRA_TASK_ID, taskId)
                putExtra(EXTRA_SUBTITLE, subtitle)
            }
    }
}
