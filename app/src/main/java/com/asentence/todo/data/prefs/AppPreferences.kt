package com.asentence.todo.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.asentence.todo.data.model.AppThemeMode
import com.asentence.todo.data.model.CustomQuickTimeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.MessageDigest

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "a_sentence_prefs")

data class AppSettings(
    val defaultAdvanceOffsetsMinutes: List<Int> = DEFAULT_V3_ADVANCE_OFFSETS,
    val defaultAsDeadline: Boolean = true,
    val defaultStrongAlarm: Boolean = true,
    val customQuickTimeMode: CustomQuickTimeMode? = null,
    val customQuickTimeValue: Int? = null,
    val overdueNagEnabled: Boolean = true,
    val overdueNagIntervalMinutes: Int = 30,
    val overdueNagMaxCount: Int = 3,
    val morningBriefingEnabled: Boolean = true,
    val morningBriefingHour: Int = 8,
    val morningBriefingMinute: Int = 0,
    val eveningBriefingEnabled: Boolean = true,
    val eveningBriefingHour: Int = 21,
    val eveningBriefingMinute: Int = 0,
    val persistentSummaryEnabled: Boolean = true,
    val vibrationOnlyWhenSilent: Boolean = true,
    val completedRetentionDays: Int = 14,
    val strongAlarmKeywords: List<String> = DEFAULT_STRONG_KEYWORDS,
    val hyperOsAutoStartConfirmed: Boolean = false,
    val hyperOsBgPopupConfirmed: Boolean = false,
    val hyperOsLockScreenConfirmed: Boolean = false,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val autoReadClipboard: Boolean = true,
    val alarmRingtoneUri: String? = null,
    val auroraRimBorderEnabled: Boolean = true,
    val strongAlarmQuietHoursEnabled: Boolean = true,
) {
    companion object {
        val DEFAULT_V3_ADVANCE_OFFSETS = listOf(720, 120, 60, 30)
        val LEGACY_V2_ADVANCE_OFFSETS = listOf(1440, 120)
        val DEFAULT_STRONG_KEYWORDS = listOf("考试", "面试", "答辩", "体测", "抢课", "笔试", "补考", "答疑")
    }
}

class AppPreferences(private val context: Context) {

    private object Keys {
        val ADVANCE_OFFSETS = stringPreferencesKey("advance_offsets")
        val DEFAULT_AS_DEADLINE = booleanPreferencesKey("default_as_deadline")
        val DEFAULT_STRONG_ALARM = booleanPreferencesKey("default_strong_alarm")
        val CUSTOM_QUICK_TIME_MODE = stringPreferencesKey("custom_quick_time_mode")
        val CUSTOM_QUICK_TIME_VALUE = intPreferencesKey("custom_quick_time_value")
        val V3_DEFAULTS_APPLIED = booleanPreferencesKey("v3_defaults_applied")
        val OVERDUE_NAG_ENABLED = booleanPreferencesKey("overdue_nag_enabled")
        val OVERDUE_NAG_INTERVAL = intPreferencesKey("overdue_nag_interval")
        val OVERDUE_NAG_MAX_COUNT = intPreferencesKey("overdue_nag_max_count")
        val MORNING_ENABLED = booleanPreferencesKey("morning_enabled")
        val MORNING_HOUR = intPreferencesKey("morning_hour")
        val MORNING_MINUTE = intPreferencesKey("morning_minute")
        val EVENING_ENABLED = booleanPreferencesKey("evening_enabled")
        val EVENING_HOUR = intPreferencesKey("evening_hour")
        val EVENING_MINUTE = intPreferencesKey("evening_minute")
        val PERSISTENT_SUMMARY = booleanPreferencesKey("persistent_summary")
        val VIBRATION_ONLY_SILENT = booleanPreferencesKey("vibration_only_silent")
        val COMPLETED_RETENTION_DAYS = intPreferencesKey("completed_retention_days")
        val STRONG_KEYWORDS = stringPreferencesKey("strong_keywords")
        val LAST_CLIPBOARD_HASH = stringPreferencesKey("last_clipboard_hash")
        val LAST_CLIPBOARD_TIME = longPreferencesKey("last_clipboard_time")
        val HYPEROS_AUTOSTART = booleanPreferencesKey("hyperos_autostart")
        val HYPEROS_BG_POPUP = booleanPreferencesKey("hyperos_bg_popup")
        val HYPEROS_LOCK_SCREEN = booleanPreferencesKey("hyperos_lock_screen")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AUTO_READ_CLIPBOARD = booleanPreferencesKey("auto_read_clipboard")
        val ALARM_RINGTONE_URI = stringPreferencesKey("alarm_ringtone_uri")
        val AURORA_RIM_BORDER_ENABLED = booleanPreferencesKey("aurora_rim_border_enabled")
        val STRONG_ALARM_QUIET_HOURS_ENABLED = booleanPreferencesKey("strong_alarm_quiet_hours_enabled")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map(::decodeSettings)

    private fun decodeSettings(prefs: Preferences): AppSettings {
        val v3Applied = prefs[Keys.V3_DEFAULTS_APPLIED] ?: false
        val rawOffsets = prefs[Keys.ADVANCE_OFFSETS]
            ?.split(',')
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.filter { it > 0 }

        val offsets = when {
            rawOffsets == null -> AppSettings.DEFAULT_V3_ADVANCE_OFFSETS
            !v3Applied && rawOffsets == AppSettings.LEGACY_V2_ADVANCE_OFFSETS -> AppSettings.DEFAULT_V3_ADVANCE_OFFSETS
            else -> rawOffsets
        }

        val keywords = prefs[Keys.STRONG_KEYWORDS]
            ?.split(',', '，')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?: AppSettings.DEFAULT_STRONG_KEYWORDS

        val themeMode = prefs[Keys.THEME_MODE]
            ?.let { raw -> runCatching { AppThemeMode.valueOf(raw) }.getOrNull() }
            ?: AppThemeMode.SYSTEM

        val customMode = prefs[Keys.CUSTOM_QUICK_TIME_MODE]
            ?.let { raw -> runCatching { CustomQuickTimeMode.valueOf(raw) }.getOrNull() }

        return AppSettings(
            defaultAdvanceOffsetsMinutes = offsets,
            defaultAsDeadline = prefs[Keys.DEFAULT_AS_DEADLINE] ?: true,
            defaultStrongAlarm = prefs[Keys.DEFAULT_STRONG_ALARM] ?: true,
            customQuickTimeMode = customMode,
            customQuickTimeValue = prefs[Keys.CUSTOM_QUICK_TIME_VALUE],
            overdueNagEnabled = prefs[Keys.OVERDUE_NAG_ENABLED] ?: true,
            overdueNagIntervalMinutes = prefs[Keys.OVERDUE_NAG_INTERVAL] ?: 30,
            overdueNagMaxCount = (prefs[Keys.OVERDUE_NAG_MAX_COUNT] ?: 3).coerceIn(1, 10),
            morningBriefingEnabled = prefs[Keys.MORNING_ENABLED] ?: true,
            morningBriefingHour = prefs[Keys.MORNING_HOUR] ?: 8,
            morningBriefingMinute = prefs[Keys.MORNING_MINUTE] ?: 0,
            eveningBriefingEnabled = prefs[Keys.EVENING_ENABLED] ?: true,
            eveningBriefingHour = prefs[Keys.EVENING_HOUR] ?: 21,
            eveningBriefingMinute = prefs[Keys.EVENING_MINUTE] ?: 0,
            persistentSummaryEnabled = prefs[Keys.PERSISTENT_SUMMARY] ?: true,
            vibrationOnlyWhenSilent = prefs[Keys.VIBRATION_ONLY_SILENT] ?: true,
            completedRetentionDays = prefs[Keys.COMPLETED_RETENTION_DAYS] ?: 14,
            strongAlarmKeywords = keywords,
            hyperOsAutoStartConfirmed = prefs[Keys.HYPEROS_AUTOSTART] ?: false,
            hyperOsBgPopupConfirmed = prefs[Keys.HYPEROS_BG_POPUP] ?: false,
            hyperOsLockScreenConfirmed = prefs[Keys.HYPEROS_LOCK_SCREEN] ?: false,
            themeMode = themeMode,
            autoReadClipboard = prefs[Keys.AUTO_READ_CLIPBOARD] ?: true,
            alarmRingtoneUri = prefs[Keys.ALARM_RINGTONE_URI]?.takeIf { it.isNotBlank() },
            auroraRimBorderEnabled = prefs[Keys.AURORA_RIM_BORDER_ENABLED] ?: true,
            strongAlarmQuietHoursEnabled = prefs[Keys.STRONG_ALARM_QUIET_HOURS_ENABLED] ?: true,
        )
    }

    suspend fun getSettings(): AppSettings = settingsFlow.first()

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { prefs ->
            val current = decodeSettings(prefs)
            val updated = transform(current)
            prefs[Keys.V3_DEFAULTS_APPLIED] = true
            prefs[Keys.ADVANCE_OFFSETS] = updated.defaultAdvanceOffsetsMinutes.joinToString(",")
            prefs[Keys.DEFAULT_AS_DEADLINE] = updated.defaultAsDeadline
            prefs[Keys.DEFAULT_STRONG_ALARM] = updated.defaultStrongAlarm
            if (updated.customQuickTimeMode != null && updated.customQuickTimeValue != null) {
                prefs[Keys.CUSTOM_QUICK_TIME_MODE] = updated.customQuickTimeMode.name
                prefs[Keys.CUSTOM_QUICK_TIME_VALUE] = updated.customQuickTimeValue
            } else {
                prefs.remove(Keys.CUSTOM_QUICK_TIME_MODE)
                prefs.remove(Keys.CUSTOM_QUICK_TIME_VALUE)
            }
            prefs[Keys.OVERDUE_NAG_ENABLED] = updated.overdueNagEnabled
            prefs[Keys.OVERDUE_NAG_INTERVAL] = updated.overdueNagIntervalMinutes
            prefs[Keys.OVERDUE_NAG_MAX_COUNT] = updated.overdueNagMaxCount.coerceIn(1, 10)
            prefs[Keys.MORNING_ENABLED] = updated.morningBriefingEnabled
            prefs[Keys.MORNING_HOUR] = updated.morningBriefingHour
            prefs[Keys.MORNING_MINUTE] = updated.morningBriefingMinute
            prefs[Keys.EVENING_ENABLED] = updated.eveningBriefingEnabled
            prefs[Keys.EVENING_HOUR] = updated.eveningBriefingHour
            prefs[Keys.EVENING_MINUTE] = updated.eveningBriefingMinute
            prefs[Keys.PERSISTENT_SUMMARY] = updated.persistentSummaryEnabled
            prefs[Keys.VIBRATION_ONLY_SILENT] = updated.vibrationOnlyWhenSilent
            prefs[Keys.COMPLETED_RETENTION_DAYS] = updated.completedRetentionDays
            prefs[Keys.STRONG_KEYWORDS] = updated.strongAlarmKeywords.joinToString(",")
            prefs[Keys.HYPEROS_AUTOSTART] = updated.hyperOsAutoStartConfirmed
            prefs[Keys.HYPEROS_BG_POPUP] = updated.hyperOsBgPopupConfirmed
            prefs[Keys.HYPEROS_LOCK_SCREEN] = updated.hyperOsLockScreenConfirmed
            prefs[Keys.THEME_MODE] = updated.themeMode.name
            prefs[Keys.AUTO_READ_CLIPBOARD] = updated.autoReadClipboard
            prefs[Keys.AURORA_RIM_BORDER_ENABLED] = updated.auroraRimBorderEnabled
            prefs[Keys.STRONG_ALARM_QUIET_HOURS_ENABLED] = updated.strongAlarmQuietHoursEnabled
            if (updated.alarmRingtoneUri.isNullOrBlank()) {
                prefs.remove(Keys.ALARM_RINGTONE_URI)
            } else {
                prefs[Keys.ALARM_RINGTONE_URI] = updated.alarmRingtoneUri
            }
        }
    }

    suspend fun shouldAutoFillClipboard(
        text: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val hash = sha256(trimmed)
        val prefs = context.dataStore.data.first()
        val lastHash = prefs[Keys.LAST_CLIPBOARD_HASH] ?: return true
        if (lastHash != hash) return true
        val lastTime = prefs[Keys.LAST_CLIPBOARD_TIME] ?: return true
        return (nowMillis - lastTime) > CLIPBOARD_HANDLE_TTL_MS
    }

    suspend fun markClipboardHandled(text: String, nowMillis: Long = System.currentTimeMillis()) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val hash = sha256(trimmed)
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_CLIPBOARD_HASH] = hash
            prefs[Keys.LAST_CLIPBOARD_TIME] = nowMillis
        }
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val CLIPBOARD_HANDLE_TTL_MS = 12 * 3_600_000L
    }
}
