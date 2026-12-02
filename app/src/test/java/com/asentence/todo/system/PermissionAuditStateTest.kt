package com.asentence.todo.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionAuditStateTest {

    @Test
    fun hyperOsDetectedOpsOverrideManualConfirmationAndAffectCriticalCount() {
        val state = PermissionAuditState(
            notificationsGranted = true,
            exactAlarmGranted = true,
            fullScreenIntentGranted = true,
            batteryOptimizationIgnored = true,
            isHyperOs = true,
            hyperOsAutoStartDetected = false,
            hyperOsBgPopupDetected = false,
            hyperOsLockScreenDetected = true,
            hyperOsAutoStartConfirmed = true,
            hyperOsBgPopupConfirmed = true,
            hyperOsLockScreenConfirmed = false,
        )

        assertFalse(state.autoStartGranted)
        assertFalse(state.bgPopupGranted)
        assertTrue(state.lockScreenGranted)
        assertEquals(2, state.missingCriticalCount)
        assertEquals(listOf("后台弹出界面"), state.missingStrongAlarmRequirements)
    }

    @Test
    fun fallsBackToManualConfirmWhenMiuiDetectionUnavailable() {
        val state = PermissionAuditState(
            notificationsGranted = true,
            exactAlarmGranted = false,
            fullScreenIntentGranted = true,
            batteryOptimizationIgnored = true,
            isHyperOs = true,
            hyperOsAutoStartDetected = null,
            hyperOsBgPopupDetected = null,
            hyperOsLockScreenDetected = null,
            hyperOsAutoStartConfirmed = true,
            hyperOsBgPopupConfirmed = false,
            hyperOsLockScreenConfirmed = true,
        )

        assertTrue(state.autoStartGranted)
        assertFalse(state.bgPopupGranted)
        assertTrue(state.lockScreenGranted)
        assertEquals(2, state.missingCriticalCount)
        assertEquals(listOf("精确定时闹钟", "后台弹出界面"), state.missingStrongAlarmRequirements)
    }

    @Test
    fun nonHyperOsIgnoresVendorSpecificFlags() {
        val state = PermissionAuditState(
            notificationsGranted = true,
            exactAlarmGranted = true,
            fullScreenIntentGranted = true,
            batteryOptimizationIgnored = true,
            isHyperOs = false,
            hyperOsAutoStartDetected = false,
            hyperOsBgPopupDetected = false,
            hyperOsLockScreenDetected = false,
            hyperOsAutoStartConfirmed = false,
            hyperOsBgPopupConfirmed = false,
            hyperOsLockScreenConfirmed = false,
        )

        assertEquals(0, state.missingCriticalCount)
        assertTrue(state.missingStrongAlarmRequirements.isEmpty())
    }
}
