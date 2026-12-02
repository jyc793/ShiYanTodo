package com.asentence.todo.ui.components

import com.asentence.todo.data.prefs.AppSettings
import com.asentence.todo.domain.time.UrgencyTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AuroraRimConfigTest {

    @Test
    fun auroraRimBorderIsEnabledByDefaultInSettings() {
        assertTrue(AppSettings().auroraRimBorderEnabled)
    }

    @Test
    fun cycleDurationSlowsGracefullyFromUrgentToCalm() {
        val overdue = auroraRimCycleDurationMs(UrgencyTier.OVERDUE)
        val critical = auroraRimCycleDurationMs(UrgencyTier.CRITICAL)
        val soon = auroraRimCycleDurationMs(UrgencyTier.SOON)
        val upcoming = auroraRimCycleDurationMs(UrgencyTier.UPCOMING)
        val unscheduled = auroraRimCycleDurationMs(UrgencyTier.UNSCHEDULED)

        assertTrue(overdue in 6_000..8_500)
        assertTrue(overdue < critical)
        assertTrue(critical < soon)
        assertTrue(soon < upcoming)
        assertTrue(upcoming < unscheduled)
        assertEquals(unscheduled, auroraRimCycleDurationMs(null))
    }

    @Test
    fun phaseOffsetAlwaysNormalizedAndStaggeredAcrossConsecutiveTasks() {
        val offsets = (1L..10L).map(::auroraRimPhaseOffset)
        offsets.forEach { offset ->
            assertTrue("Offset $offset must be in [0, 1)", offset >= 0f && offset < 1f)
        }
        assertEquals(offsets.size, offsets.distinct().size)
        assertNotEquals(auroraRimPhaseOffset(1L), auroraRimPhaseOffset(2L))

        val minLongOffset = auroraRimPhaseOffset(Long.MIN_VALUE)
        assertTrue(minLongOffset >= 0f && minLongOffset < 1f)
    }
}
