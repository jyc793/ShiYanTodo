package com.asentence.todo.ui.main

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.asentence.todo.ASentenceApplication
import com.asentence.todo.reminder.NotificationHelper
import com.asentence.todo.ui.settings.SettingsScreen
import com.asentence.todo.ui.theme.ASentenceTheme
import com.asentence.todo.ui.theme.resolveIsDarkTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val openSettingsRequestCount = mutableIntStateOf(0)
    private val focusTaskIdState = mutableStateOf<Long?>(null)
    private val focusTaskNonceState = mutableIntStateOf(0)

    private val requestNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        viewModel.refreshPermissions()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (intent?.getBooleanExtra(EXTRA_OPEN_SETTINGS, false) == true) {
            openSettingsRequestCount.intValue += 1
            intent?.removeExtra(EXTRA_OPEN_SETTINGS)
        }
        extractFocusTaskId(intent)

        val parser = (application as ASentenceApplication).container.messageParser

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val navController = rememberNavController()

            LaunchedEffect(openSettingsRequestCount.intValue) {
                if (openSettingsRequestCount.intValue > 0) {
                    navController.navigate("settings") {
                        launchSingleTop = true
                    }
                }
            }
            LaunchedEffect(focusTaskNonceState.intValue) {
                if (focusTaskNonceState.intValue > 0) {
                    navController.popBackStack("main", inclusive = false)
                }
            }

            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }

            val darkTheme = resolveIsDarkTheme(uiState.settings.themeMode, isSystemInDarkTheme())
            LaunchedEffect(darkTheme) {
                val style = if (darkTheme) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            ASentenceTheme(darkTheme = darkTheme) {
                NavHost(
                    navController = navController,
                    startDestination = "main",
                ) {
                    composable("main") {
                        MainScreen(
                            uiState = uiState,
                            parser = parser,
                            undoEvents = viewModel.undoEvents,
                            onSelectCategory = viewModel::selectCategory,
                            onOpenSettings = { navController.navigate("settings") },
                            onSaveTask = viewModel::saveTask,
                            onSaveTasksBatch = viewModel::saveTasksBatch,
                            onCompleteTask = viewModel::completeTask,
                            onRestoreTask = viewModel::restoreTask,
                            onDeleteTask = viewModel::deleteTask,
                            onSnoozeTask = viewModel::snoozeTask,
                            onSnoozeTomorrowMorning = viewModel::snoozeToTomorrowMorning,
                            onUndoEvent = viewModel::undo,
                            onToggleStrongAlarm = viewModel::toggleStrongAlarm,
                            onClearCompleted = viewModel::clearAllCompleted,
                            onUpdateSettings = viewModel::updateSettings,
                            focusTaskId = focusTaskIdState.value,
                            focusTaskNonce = focusTaskNonceState.intValue,
                        )
                    }
                    composable("settings") {
                        SettingsScreen(
                            uiState = uiState,
                            onBack = { navController.popBackStack() },
                            onRefreshPermissions = viewModel::refreshPermissions,
                            onUpdateSettings = viewModel::updateSettings,
                            onSaveCategory = viewModel::saveCategory,
                            onDeleteCategory = viewModel::deleteCustomCategory,
                            onClearCompleted = viewModel::clearAllCompleted,
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_SETTINGS, false)) {
            openSettingsRequestCount.intValue += 1
            intent.removeExtra(EXTRA_OPEN_SETTINGS)
        }
        extractFocusTaskId(intent)
    }

    private fun extractFocusTaskId(intent: Intent?) {
        val taskId = intent?.getLongExtra(NotificationHelper.EXTRA_TASK_ID, -1L)?.takeIf { it > 0L }
        if (taskId != null) {
            focusTaskIdState.value = taskId
            focusTaskNonceState.intValue += 1
            intent.removeExtra(NotificationHelper.EXTRA_TASK_ID)
        }
    }

    companion object {
        const val EXTRA_OPEN_SETTINGS = "extra_open_settings"

        fun createSettingsIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_OPEN_SETTINGS, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
    }
}
