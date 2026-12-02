package com.asentence.todo.ui.capture

import android.content.ClipboardManager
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
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.asentence.todo.ASentenceApplication
import com.asentence.todo.data.local.CategoryEntity
import com.asentence.todo.data.prefs.AppSettings
import com.asentence.todo.system.HyperOsPermissionHelper
import com.asentence.todo.system.PermissionAuditState
import com.asentence.todo.ui.components.AuroraOverlayBackdrop
import com.asentence.todo.ui.main.MainActivity
import com.asentence.todo.ui.theme.ASentenceTheme
import com.asentence.todo.ui.theme.resolveIsDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class QuickCaptureActivity : ComponentActivity() {

    private var initialPrefillState = mutableStateOf<String?>(null)
    private var bannerState = mutableStateOf<ComposerBanner?>(null)
    private var permissionAuditState = mutableStateOf<PermissionAuditState?>(null)
    private var captureSessionId by mutableIntStateOf(0)
    private var autoFilledClipboardText: String? = null
    private var hasHandledWindowFocus = false
    private var hasUserEditedInput = false
    private var isSubmitting = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        val app = application as ASentenceApplication
        val container = app.container

        captureSessionId += 1
        handleIncomingIntentText(intent)
        lifecycleScope.launch {
            val settings = container.prefs.getSettings()
            val audit = withContext(Dispatchers.Default) {
                HyperOsPermissionHelper.audit(
                    context = this@QuickCaptureActivity,
                    autoStartConfirmed = settings.hyperOsAutoStartConfirmed,
                    bgPopupConfirmed = settings.hyperOsBgPopupConfirmed,
                    lockScreenConfirmed = settings.hyperOsLockScreenConfirmed,
                )
            }
            permissionAuditState.value = audit
        }

        setContent {
            val categories by container.repository.observeCategories()
                .collectAsStateWithLifecycle(initialValue = emptyList<CategoryEntity>())
            val settings by container.prefs.settingsFlow
                .collectAsStateWithLifecycle(initialValue = AppSettings())

            val visibleState = remember {
                MutableTransitionState(false).apply { targetState = true }
            }

            ASentenceTheme(
                darkTheme = resolveIsDarkTheme(settings.themeMode, isSystemInDarkTheme()),
            ) {
                BackHandler {
                    dismissAndMarkClipboard()
                }
                AuroraOverlayBackdrop(
                    contentAlignment = Alignment.BottomCenter,
                    onClickOutside = { dismissAndMarkClipboard() },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        AnimatedVisibility(
                            visibleState = visibleState,
                            enter = fadeIn(tween(130)) + slideInVertically(
                                animationSpec = spring(
                                    dampingRatio = 0.88f,
                                    stiffness = Spring.StiffnessMedium,
                                ),
                                initialOffsetY = { it / 3 },
                            ),
                        ) {
                        Box(
                            modifier = Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            ),
                        ) {
                            key(captureSessionId) {
                                TaskComposerSheet(
                                    categories = categories,
                                    settings = settings,
                                    parser = container.messageParser,
                                    initialText = initialPrefillState.value,
                                    banner = bannerState.value,
                                    permissionAudit = permissionAuditState.value,
                                    onOpenPermissionSettings = {
                                        val audit = permissionAuditState.value
                                        if (audit != null) {
                                            HyperOsPermissionHelper.openNextMissingStrongAlarmSetting(
                                                this@QuickCaptureActivity,
                                                audit,
                                            )
                                        } else {
                                            startActivity(MainActivity.createSettingsIntent(this@QuickCaptureActivity))
                                        }
                                    },
                                    onRequestClipboardPaste = { readCurrentClipboardText() },
                                    onClearText = { cleared ->
                                        val target = cleared.ifBlank { autoFilledClipboardText.orEmpty() }
                                        if (target.isNotBlank()) {
                                            lifecycleScope.launch {
                                                container.prefs.markClipboardHandled(target)
                                            }
                                        }
                                        bannerState.value = null
                                    },
                                    onDismiss = { dismissAndMarkClipboard() },
                                    onUserEdited = { hasUserEditedInput = true },
                                    onSave = { request ->
                                        if (isSubmitting) return@TaskComposerSheet
                                        isSubmitting = true
                                        lifecycleScope.launch {
                                            container.repository.saveTask(request)
                                            val handledText = autoFilledClipboardText ?: request.rawContent
                                            if (handledText.isNotBlank()) {
                                                container.prefs.markClipboardHandled(handledText)
                                            }
                                            finish()
                                        }
                                    },
                                    onSaveAndContinue = { request ->
                                        if (isSubmitting) return@TaskComposerSheet
                                        isSubmitting = true
                                        lifecycleScope.launch {
                                            container.repository.saveTask(request)
                                            val handledText = autoFilledClipboardText ?: request.rawContent
                                            if (handledText.isNotBlank()) {
                                                container.prefs.markClipboardHandled(handledText)
                                            }
                                            autoFilledClipboardText = null
                                            initialPrefillState.value = null
                                            hasHandledWindowFocus = true
                                            hasUserEditedInput = false
                                            isSubmitting = false
                                            val shortTitle = request.title.trim().take(12)
                                            bannerState.value = ComposerBanner("已保存「$shortTitle」")
                                            captureSessionId += 1
                                        }
                                    },
                                    onUpdateSettings = { transform ->
                                        lifecycleScope.launch {
                                            container.prefs.updateSettings(transform)
                                        }
                                    },
                                    onSaveBatch = { requests ->
                                        if (isSubmitting) return@TaskComposerSheet
                                        isSubmitting = true
                                        lifecycleScope.launch {
                                            container.repository.saveTasksBatch(requests)
                                            val handledText = autoFilledClipboardText
                                                ?: requests.firstOrNull()?.rawContent.orEmpty()
                                            if (handledText.isNotBlank()) {
                                                container.prefs.markClipboardHandled(handledText)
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
            }
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            val settings = (application as ASentenceApplication).container.prefs.getSettings()
            refreshPermissionAudit(settings)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureSessionId += 1
        initialPrefillState.value = null
        bannerState.value = null
        autoFilledClipboardText = null
        hasHandledWindowFocus = false
        hasUserEditedInput = false
        isSubmitting = false
        handleIncomingIntentText(intent)
        if (hasWindowFocus() && initialPrefillState.value.isNullOrBlank()) {
            hasHandledWindowFocus = true
            tryAutoFillClipboard()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !hasHandledWindowFocus) {
            hasHandledWindowFocus = true
            if (initialPrefillState.value.isNullOrBlank()) {
                tryAutoFillClipboard()
            }
        }
    }

    private suspend fun refreshPermissionAudit(settings: AppSettings?) {
        permissionAuditState.value = withContext(Dispatchers.Default) {
            HyperOsPermissionHelper.audit(
                context = this@QuickCaptureActivity,
                autoStartConfirmed = settings?.hyperOsAutoStartConfirmed ?: false,
                bgPopupConfirmed = settings?.hyperOsBgPopupConfirmed ?: false,
                lockScreenConfirmed = settings?.hyperOsLockScreenConfirmed ?: false,
            )
        }
    }

    private fun handleIncomingIntentText(intent: Intent?) {
        val shared = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            else -> intent?.getStringExtra(EXTRA_PREFILL_TEXT)
        }?.trim()

        if (!shared.isNullOrEmpty()) {
            initialPrefillState.value = shared
            bannerState.value = null
        }
    }

    private fun tryAutoFillClipboard() {
        if (hasUserEditedInput || !initialPrefillState.value.isNullOrBlank()) return
        val app = application as ASentenceApplication
        lifecycleScope.launch {
            val settings = app.container.prefs.getSettings()
            if (!settings.autoReadClipboard) return@launch
            val clipText = readCurrentClipboardText()?.trim()
            if (clipText.isNullOrEmpty()) return@launch
            val shouldFill = app.container.prefs.shouldAutoFillClipboard(clipText)
            if (shouldFill && !hasUserEditedInput && initialPrefillState.value.isNullOrBlank()) {
                autoFilledClipboardText = clipText
                initialPrefillState.value = clipText
                bannerState.value = null
            }
        }
    }

    private fun readCurrentClipboardText(): String? {
        val cm = getSystemService(ClipboardManager::class.java)
        val clip = cm?.primaryClip ?: return null
        if (clip.itemCount <= 0) return null
        return clip.getItemAt(0).coerceToText(this)?.toString()
    }

    private fun dismissAndMarkClipboard() {
        val autoText = autoFilledClipboardText
        if (!autoText.isNullOrBlank()) {
            val app = application as ASentenceApplication
            lifecycleScope.launch {
                app.container.prefs.markClipboardHandled(autoText)
                finish()
            }
        } else {
            finish()
        }
    }

    companion object {
        const val ACTION_QUICK_CAPTURE = "com.asentence.todo.ACTION_QUICK_CAPTURE"
        const val EXTRA_PREFILL_TEXT = "extra_prefill_text"

        fun createLaunchIntent(context: Context): Intent =
            Intent(context, QuickCaptureActivity::class.java).apply {
                action = ACTION_QUICK_CAPTURE
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
    }
}
