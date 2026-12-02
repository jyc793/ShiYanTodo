package com.asentence.todo.reminder

import com.asentence.todo.data.model.ReminderKind
import com.asentence.todo.reminder.ReminderAlarmReceiver.ReminderDeliveryMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ReminderDeliveryPolicyTest {

    @Test
    fun strongAlarmOnlyFiresOnAdvanceRemindersOfDeadlineTasks() {
        listOf(
            ReminderKind.ADVANCE_1D,
            ReminderKind.ADVANCE_2H,
            ReminderKind.CUSTOM_ADVANCE,
        ).forEach { advanceKind ->
            assertEquals(
                ReminderDeliveryMode.STRONG_ALARM,
                ReminderAlarmReceiver.resolveReminderDeliveryMode(
                    reminderKind = advanceKind,
                    isDeadlineTask = true,
                    isStrongAlarm = true,
                ),
            )
            assertEquals(
                ReminderDeliveryMode.ADVANCE_COUNTDOWN_NOTIFICATION,
                ReminderAlarmReceiver.resolveReminderDeliveryMode(
                    reminderKind = advanceKind,
                    isDeadlineTask = true,
                    isStrongAlarm = false,
                ),
            )
        }
    }

    @Test
    fun deadlineArrivalAndOverdueAlwaysUseSilentNotificationEvenWithStrongAlarmOn() {
        assertEquals(
            ReminderDeliveryMode.SILENT_DEADLINE_NOTIFICATION,
            ReminderAlarmReceiver.resolveReminderDeliveryMode(
                reminderKind = ReminderKind.DEADLINE_POINT,
                isDeadlineTask = true,
                isStrongAlarm = true,
            ),
        )
        assertEquals(
            ReminderDeliveryMode.SILENT_DEADLINE_NOTIFICATION,
            ReminderAlarmReceiver.resolveReminderDeliveryMode(
                reminderKind = ReminderKind.OVERDUE_NAG,
                isDeadlineTask = true,
                isStrongAlarm = true,
            ),
        )
    }

    @Test
    fun nonDeadlineTasksNeverTriggerStrongAlarm() {
        assertEquals(
            ReminderDeliveryMode.NORMAL_NOTIFICATION,
            ReminderAlarmReceiver.resolveReminderDeliveryMode(
                reminderKind = ReminderKind.EXACT_POINT,
                isDeadlineTask = false,
                isStrongAlarm = true,
            ),
        )
        assertEquals(
            ReminderDeliveryMode.NORMAL_NOTIFICATION,
            ReminderAlarmReceiver.resolveReminderDeliveryMode(
                reminderKind = ReminderKind.SNOOZE,
                isDeadlineTask = false,
                isStrongAlarm = true,
            ),
        )
    }

    @Test
    fun quietHoursDegradesStrongAlarmToAdvanceCountdownNotification() {
        val zone = ZoneId.of("Asia/Shanghai")
        val at2300 = LocalDateTime.of(2026, 11, 29, 23, 0).atZone(zone).toInstant().toEpochMilli()
        val at0230 = LocalDateTime.of(2026, 11, 30, 2, 30).atZone(zone).toInstant().toEpochMilli()
        val at0759 = LocalDateTime.of(2026, 11, 30, 7, 59).atZone(zone).toInstant().toEpochMilli()
        val at0800 = LocalDateTime.of(2026, 11, 30, 8, 0).atZone(zone).toInstant().toEpochMilli()
        val at2259 = LocalDateTime.of(2026, 11, 29, 22, 59).atZone(zone).toInstant().toEpochMilli()

        assertTrue(ReminderAlarmReceiver.isInStrongAlarmQuietHours(at2300, zone))
        assertTrue(ReminderAlarmReceiver.isInStrongAlarmQuietHours(at0230, zone))
        assertTrue(ReminderAlarmReceiver.isInStrongAlarmQuietHours(at0759, zone))
        assertFalse(ReminderAlarmReceiver.isInStrongAlarmQuietHours(at0800, zone))
        assertFalse(ReminderAlarmReceiver.isInStrongAlarmQuietHours(at2259, zone))

        assertEquals(
            ReminderDeliveryMode.ADVANCE_COUNTDOWN_NOTIFICATION,
            ReminderAlarmReceiver.resolveReminderDeliveryMode(
                reminderKind = ReminderKind.ADVANCE_2H,
                isDeadlineTask = true,
                isStrongAlarm = true,
                isQuietHours = true,
            ),
        )
    }

    @Test
    fun alarmClockSchedulingOnlyAppliesToAdvanceRemindersWithStrongAlarmOn() {
        assertTrue(AlarmScheduler.shouldUseAlarmClock(true, true, ReminderKind.ADVANCE_1D))
        assertTrue(AlarmScheduler.shouldUseAlarmClock(true, true, ReminderKind.ADVANCE_2H))
        assertTrue(AlarmScheduler.shouldUseAlarmClock(true, true, ReminderKind.CUSTOM_ADVANCE))
        assertTrue(
            AlarmScheduler.shouldUseAlarmClock(
                isStrongAlarm = false,
                isDeadlineTask = true,
                kind = ReminderKind.DAILY_STRONG_ALARM,
                hasDailyStrongAlarm = true,
            ),
        )

        assertFalse(AlarmScheduler.shouldUseAlarmClock(true, true, ReminderKind.DEADLINE_POINT))
        assertFalse(AlarmScheduler.shouldUseAlarmClock(true, true, ReminderKind.OVERDUE_NAG))
        assertFalse(AlarmScheduler.shouldUseAlarmClock(true, true, ReminderKind.SNOOZE))
        assertFalse(AlarmScheduler.shouldUseAlarmClock(false, true, ReminderKind.ADVANCE_2H))
        assertFalse(AlarmScheduler.shouldUseAlarmClock(true, false, ReminderKind.EXACT_POINT))
        assertFalse(
            AlarmScheduler.shouldUseAlarmClock(
                isStrongAlarm = true,
                isDeadlineTask = true,
                kind = ReminderKind.DAILY_STRONG_ALARM,
                hasDailyStrongAlarm = false,
            ),
        )
    }

    @Test
    fun dailyStrongAlarmFiresIndependentlyAndIgnoresQuietHoursUntilDeadline() {
        // Independent from advance strong alarm toggle and bypasses quiet hours
        assertEquals(
            ReminderDeliveryMode.STRONG_ALARM,
            ReminderAlarmReceiver.resolveReminderDeliveryMode(
                reminderKind = ReminderKind.DAILY_STRONG_ALARM,
                isDeadlineTask = true,
                isStrongAlarm = false,
                isQuietHours = true,
                hasDailyStrongAlarm = true,
                isPastDeadline = false,
            ),
        )

        // Past deadline must never ring as strong alarm
        assertEquals(
            ReminderDeliveryMode.SILENT_DEADLINE_NOTIFICATION,
            ReminderAlarmReceiver.resolveReminderDeliveryMode(
                reminderKind = ReminderKind.DAILY_STRONG_ALARM,
                isDeadlineTask = true,
                isStrongAlarm = true,
                isQuietHours = false,
                hasDailyStrongAlarm = true,
                isPastDeadline = true,
            ),
        )
    }

    @Test
    fun doNotDisturbDowngradesAllStrongAlarmsToSilentNotification() {
        listOf(
            ReminderKind.ADVANCE_1D,
            ReminderKind.ADVANCE_2H,
            ReminderKind.CUSTOM_ADVANCE,
            ReminderKind.DAILY_STRONG_ALARM,
        ).forEach { kind ->
            assertEquals(
                ReminderDeliveryMode.SILENT_DEADLINE_NOTIFICATION,
                ReminderAlarmReceiver.resolveReminderDeliveryMode(
                    reminderKind = kind,
                    isDeadlineTask = true,
                    isStrongAlarm = true,
                    isQuietHours = false,
                    hasDailyStrongAlarm = true,
                    isPastDeadline = false,
                    isDndActive = true,
                ),
            )
        }
    }
}
