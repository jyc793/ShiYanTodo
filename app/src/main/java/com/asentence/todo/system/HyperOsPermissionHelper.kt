package com.asentence.todo.system

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri

data class PermissionAuditState(
    val notificationsGranted: Boolean,
    val exactAlarmGranted: Boolean,
    val fullScreenIntentGranted: Boolean,
    val batteryOptimizationIgnored: Boolean,
    val isHyperOs: Boolean,
    val hyperOsAutoStartDetected: Boolean?,
    val hyperOsBgPopupDetected: Boolean?,
    val hyperOsLockScreenDetected: Boolean?,
    val hyperOsAutoStartConfirmed: Boolean,
    val hyperOsBgPopupConfirmed: Boolean,
    val hyperOsLockScreenConfirmed: Boolean,
) {
    val autoStartGranted: Boolean
        get() = hyperOsAutoStartDetected ?: hyperOsAutoStartConfirmed

    val bgPopupGranted: Boolean
        get() = hyperOsBgPopupDetected ?: hyperOsBgPopupConfirmed

    val lockScreenGranted: Boolean
        get() = hyperOsLockScreenDetected ?: hyperOsLockScreenConfirmed

    val missingStrongAlarmRequirements: List<String>
        get() = buildList {
            if (!notificationsGranted) add("通知权限")
            if (!exactAlarmGranted) add("精确定时闹钟")
            if (!fullScreenIntentGranted) add("锁屏全屏通知")
            if (!batteryOptimizationIgnored) add("省电策略：无限制")
            if (isHyperOs && !bgPopupGranted) add("后台弹出界面")
            if (isHyperOs && !lockScreenGranted) add("锁屏显示")
        }

    val missingCriticalCount: Int
        get() = buildList {
            add(notificationsGranted)
            add(exactAlarmGranted)
            add(fullScreenIntentGranted)
            add(batteryOptimizationIgnored)
            if (isHyperOs) {
                add(autoStartGranted)
                add(bgPopupGranted)
                add(lockScreenGranted)
            }
        }.count { !it }
}

object HyperOsPermissionHelper {

    private const val OP_MIUI_AUTO_START = 10008
    private const val OP_MIUI_SHOW_WHEN_LOCKED = 10020
    private const val OP_MIUI_BACKGROUND_START_ACTIVITY = 10021

    fun isXiaomiOrHyperOs(): Boolean {
        val brand = Build.BRAND.lowercase()
        val manufacturer = Build.MANUFACTURER.lowercase()
        return "xiaomi" in brand || "redmi" in brand || "poco" in brand || "xiaomi" in manufacturer
    }

    fun checkMiuiOpGranted(context: Context, opCode: Int): Boolean? {
        if (!isXiaomiOrHyperOs()) return null
        return runCatching {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val method = AppOpsManager::class.java.getMethod(
                "checkOpNoThrow",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                String::class.java,
            )
            val mode = method.invoke(appOps, opCode, Process.myUid(), context.packageName) as Int
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrNull()
    }

    fun audit(
        context: Context,
        autoStartConfirmed: Boolean,
        bgPopupConfirmed: Boolean,
        lockScreenConfirmed: Boolean,
    ): PermissionAuditState {
        val notifGranted = NotificationManagerCompat.from(context).areNotificationsEnabled()
        val exactAlarmGranted = context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        val fullScreenGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        } else {
            true
        }
        val powerManager = context.getSystemService(PowerManager::class.java)
        val batteryIgnored = powerManager.isIgnoringBatteryOptimizations(context.packageName)
        val hyperOs = isXiaomiOrHyperOs()

        return PermissionAuditState(
            notificationsGranted = notifGranted,
            exactAlarmGranted = exactAlarmGranted,
            fullScreenIntentGranted = fullScreenGranted,
            batteryOptimizationIgnored = batteryIgnored,
            isHyperOs = hyperOs,
            hyperOsAutoStartDetected = checkMiuiOpGranted(context, OP_MIUI_AUTO_START),
            hyperOsBgPopupDetected = checkMiuiOpGranted(context, OP_MIUI_BACKGROUND_START_ACTIVITY),
            hyperOsLockScreenDetected = checkMiuiOpGranted(context, OP_MIUI_SHOW_WHEN_LOCKED),
            hyperOsAutoStartConfirmed = autoStartConfirmed,
            hyperOsBgPopupConfirmed = bgPopupConfirmed,
            hyperOsLockScreenConfirmed = lockScreenConfirmed,
        )
    }

    fun openNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
        launchWithFallback(context, intent)
    }

    fun openExactAlarmSettings(context: Context) {
        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = "package:${context.packageName}".toUri()
        }
        launchWithFallback(context, intent)
    }

    fun openFullScreenIntentSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                data = "package:${context.packageName}".toUri()
            }
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        }
        launchWithFallback(context, intent)
    }

    @SuppressLint("BatteryLife")
    fun openBatteryOptimizationSettings(context: Context) {
        val candidates = listOf(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = "package:${context.packageName}".toUri()
            },
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        )
        launchAnyWithFallback(context, candidates)
    }

    fun openHyperOsAutoStart(context: Context) {
        val candidates = listOf(
            Intent().setComponent(
                ComponentName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity",
                ),
            ),
            Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT),
        )
        launchAnyWithFallback(context, candidates)
    }

    fun openHyperOsOtherPermissions(context: Context) {
        val candidates = listOf(
            Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                setClassName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.permissions.PermissionsEditorActivity",
                )
                putExtra("extra_pkgname", context.packageName)
            },
            Intent("miui.intent.action.APP_PERM_EDITOR_PRIVATE").apply {
                setClassName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.permissions.PermissionsEditorActivity",
                )
                putExtra("extra_pkgname", context.packageName)
            },
            Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                putExtra("extra_pkgname", context.packageName)
            },
        )
        launchAnyWithFallback(context, candidates)
    }

    fun openNextMissingStrongAlarmSetting(context: Context, audit: PermissionAuditState) {
        when {
            !audit.exactAlarmGranted -> openExactAlarmSettings(context)
            !audit.fullScreenIntentGranted -> openFullScreenIntentSettings(context)
            !audit.batteryOptimizationIgnored -> openBatteryOptimizationSettings(context)
            !audit.notificationsGranted -> openNotificationSettings(context)
            audit.isHyperOs && (!audit.bgPopupGranted || !audit.lockScreenGranted) -> openHyperOsOtherPermissions(context)
            audit.isHyperOs && !audit.autoStartGranted -> openHyperOsAutoStart(context)
            else -> openAppDetails(context)
        }
    }

    fun openAppDetails(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = "package:${context.packageName}".toUri()
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        context.startActivity(intent)
    }

    private fun launchWithFallback(context: Context, intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        runCatching { context.startActivity(intent) }.onFailure { openAppDetails(context) }
    }

    private fun launchAnyWithFallback(context: Context, intents: List<Intent>) {
        for (candidate in intents) {
            candidate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            val ok = runCatching { context.startActivity(candidate) }.isSuccess
            if (ok) return
        }
        openAppDetails(context)
    }
}
