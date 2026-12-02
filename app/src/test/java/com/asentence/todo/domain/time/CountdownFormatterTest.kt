package com.asentence.todo.domain.time

import com.asentence.todo.data.local.TaskEntity
import com.asentence.todo.data.local.TaskWithDetails
import com.asentence.todo.data.model.CustomQuickTimeMode
import com.asentence.todo.data.model.RepeatRule
import com.asentence.todo.data.prefs.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class CountdownFormatterTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    @Test
    fun sortsOverdueThenSoonestThenUnscheduled() {
        val now = 1_000_000_000L
        val overdue = makeTask(1L, deadline = now - 60_000L)
        val later = makeTask(2L, deadline = now + 3_600_000L)
        val sooner = makeTask(3L, singleRemind = now + 300_000L)
        val unscheduled = makeTask(4L)

        val sorted = CountdownFormatter.sortActiveTasks(
            listOf(unscheduled, later, overdue, sooner),
            nowMillis = now,
        )
        assertEquals(listOf(1L, 3L, 2L, 4L), sorted.map { it.task.id })
    }

    @Test
    fun formatsOverdueAndCriticalLabels() {
        val now = 1_700_000_000_000L
        val overdue = CountdownFormatter.format(now - 25 * 60_000L, isDeadline = true, nowMillis = now, zoneId = zone)
        assertEquals(UrgencyTier.OVERDUE, overdue.tier)
        assertEquals("已逾期 25 分钟", overdue.text)

        val critical = CountdownFormatter.format(now + 90 * 60_000L, isDeadline = true, nowMillis = now, zoneId = zone)
        assertEquals(UrgencyTier.CRITICAL, critical.tier)
        assertTrue(critical.text.contains("距截止还剩"))
    }

    @Test
    fun advancesRepeatCyclePastNow() {
        val start = LocalDateTime.of(2026, 11, 1, 9, 0).atZone(zone).toInstant().toEpochMilli()
        val now = LocalDateTime.of(2026, 11, 20, 10, 0).atZone(zone).toInstant().toEpochMilli()

        val next = CountdownFormatter.computeNextCycleMillis(start, RepeatRule.WEEKLY, nowMillis = now, zoneId = zone)
        val nextDt = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(next!!), zone)
        assertEquals(2026, nextDt.year)
        assertEquals(11, nextDt.monthValue)
        assertEquals(22, nextDt.dayOfMonth)
        assertEquals(9, nextDt.hour)
    }

    @Test
    fun preservesMonthlyAnchorDayAcrossShortMonths() {
        val jan31 = LocalDateTime.of(2026, 1, 31, 20, 0).atZone(zone).toInstant().toEpochMilli()
        val feb = CountdownFormatter.computeNextCycleMillis(
            currentMillis = jan31,
            rule = RepeatRule.MONTHLY,
            nowMillis = jan31,
            zoneId = zone,
            anchorDayOfMonth = 31,
        )!!
        val febDt = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(feb), zone)
        assertEquals(2, febDt.monthValue)
        assertEquals(28, febDt.dayOfMonth)

        val mar = CountdownFormatter.computeNextCycleMillis(
            currentMillis = feb,
            rule = RepeatRule.MONTHLY,
            nowMillis = feb,
            zoneId = zone,
            anchorDayOfMonth = 31,
        )!!
        val marDt = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(mar), zone)
        assertEquals(3, marDt.monthValue)
        assertEquals(31, marDt.dayOfMonth)
    }

    @Test
    fun groupsActiveTasksIntoExpectedTimeBuckets() {
        val now = LocalDateTime.of(2026, 11, 28, 14, 0).atZone(zone).toInstant().toEpochMilli()
        val hourMs = 3_600_000L
        val dayMs = 24L * hourMs

        val overdue = makeTask(1L, deadline = now - 300_000L)
        val under1d = makeTask(2L, deadline = now + 24L * hourMs)
        val within3d = makeTask(3L, singleRemind = now + 24L * hourMs + 1_000L)
        val within1w = makeTask(4L, deadline = now + 7L * dayMs)
        val within2w = makeTask(5L, deadline = now + 10L * dayMs)
        val within1m = makeTask(6L, deadline = now + 25L * dayMs)
        val over1m = makeTask(7L, deadline = now + 45L * dayMs)
        val unscheduled = makeTask(8L)

        val sections = CountdownFormatter.groupActiveTasksByBucket(
            tasks = listOf(unscheduled, over1m, within1w, overdue, within1m, under1d, within2w, within3d),
            nowMillis = now,
            zoneId = zone,
        )

        assertEquals(
            listOf(
                TaskTimeBucket.OVERDUE,
                TaskTimeBucket.UNDER_1_DAY,
                TaskTimeBucket.WITHIN_3_DAYS,
                TaskTimeBucket.WITHIN_1_WEEK,
                TaskTimeBucket.WITHIN_2_WEEKS,
                TaskTimeBucket.WITHIN_1_MONTH,
                TaskTimeBucket.OVER_1_MONTH,
                TaskTimeBucket.UNSCHEDULED,
            ),
            sections.map { it.bucket },
        )
        assertEquals(listOf(1L), sections[0].items.map { it.task.id })
        assertEquals(listOf(2L), sections[1].items.map { it.task.id })
        assertEquals(listOf(3L), sections[2].items.map { it.task.id })
        assertEquals(listOf(4L), sections[3].items.map { it.task.id })
        assertEquals(listOf(5L), sections[4].items.map { it.task.id })
        assertEquals(listOf(6L), sections[5].items.map { it.task.id })
        assertEquals(listOf(7L), sections[6].items.map { it.task.id })
        assertEquals(listOf(8L), sections[7].items.map { it.task.id })
    }

    @Test
    fun formatsAdvanceOffsetsAndSkipsExpiredTriggers() {
        assertEquals("提前12小时", CountdownFormatter.formatAdvanceOffsetLabel(720))
        assertEquals("提前2小时", CountdownFormatter.formatAdvanceOffsetLabel(120))
        assertEquals("提前1小时", CountdownFormatter.formatAdvanceOffsetLabel(60))
        assertEquals("提前30分", CountdownFormatter.formatAdvanceOffsetLabel(30))
        assertEquals("提前2小时15分", CountdownFormatter.formatAdvanceOffsetLabel(135))

        val now = 1_700_000_000_000L
        val deadlineIn90Mins = now + 90 * 60_000L
        val filtered = CountdownFormatter.filterUpcomingAdvanceOffsets(
            offsetsMinutes = AppSettings.DEFAULT_V3_ADVANCE_OFFSETS,
            deadlineAtMillis = deadlineIn90Mins,
            nowMillis = now,
        )
        assertEquals(listOf(60, 30), filtered)
    }

    @Test
    fun resolvesCustomQuickTimeModesCleanly() {
        val now = LocalDateTime.of(2026, 11, 29, 15, 0).atZone(zone).toInstant().toEpochMilli()

        val rel3h = CountdownFormatter.resolveCustomQuickTimeMillis(
            mode = CustomQuickTimeMode.HOURS,
            value = 3,
            nowMillis = now,
            zoneId = zone,
        )
        val relDt = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(rel3h!!), zone)
        assertEquals(18, relDt.hour)
        assertEquals(0, relDt.minute)

        val clockPastToday = CountdownFormatter.resolveCustomQuickTimeMillis(
            mode = CustomQuickTimeMode.CLOCK,
            value = 14 * 60 + 30,
            nowMillis = now,
            zoneId = zone,
        )
        val nextDayDt = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(clockPastToday!!), zone)
        assertEquals(30, nextDayDt.dayOfMonth)
        assertEquals(14, nextDayDt.hour)
        assertEquals(30, nextDayDt.minute)
    }

    @Test
    fun formatsCompactClocksAndDeadlineLeadBadges() {
        val now = LocalDateTime.of(2026, 11, 29, 15, 0).atZone(zone).toInstant().toEpochMilli()
        val today18 = LocalDateTime.of(2026, 11, 29, 18, 0).atZone(zone).toInstant().toEpochMilli()
        val tomorrow09 = LocalDateTime.of(2026, 11, 30, 9, 0).atZone(zone).toInstant().toEpochMilli()

        assertEquals(
            "18:00",
            CountdownFormatter.formatCompactClock(today18, nowMillis = now, zoneId = zone, prefixToday = false),
        )
        assertEquals(
            "截止 今天18:00",
            CountdownFormatter.formatDeadlineLeadBadge(today18, isDeadline = true, nowMillis = now, zoneId = zone),
        )
        assertEquals(
            "截18:00",
            CountdownFormatter.formatDeadlineLeadBadge(today18, isDeadline = true, nowMillis = now, zoneId = zone, compact = true),
        )
        assertEquals(
            "提醒 明09:00",
            CountdownFormatter.formatDeadlineLeadBadge(tomorrow09, isDeadline = false, nowMillis = now, zoneId = zone),
        )
        val remaining = CountdownFormatter.format(today18, isDeadline = true, nowMillis = now, zoneId = zone)
        assertEquals("剩3小时", CountdownFormatter.formatCompactRemaining(remaining))

        // 2026-11-29 is Sunday (周日), 2026-11-30 is Monday (周一)
        assertEquals(
            "今天 周日18:00",
            CountdownFormatter.formatWidgetDeadlineClock(today18, nowMillis = now, zoneId = zone),
        )
        assertEquals(
            "明 周一09:00",
            CountdownFormatter.formatWidgetDeadlineClock(tomorrow09, nowMillis = now, zoneId = zone),
        )
        val dec3 = LocalDateTime.of(2026, 12, 3, 20, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(
            "12/3 周四20:00",
            CountdownFormatter.formatWidgetDeadlineClock(dec3, nowMillis = now, zoneId = zone),
        )
    }

    @Test
    fun computesNextDailyStrongAlarmStrictlyBeforeDeadline() {
        val dec5Ddl = LocalDateTime.of(2026, 12, 5, 20, 0).atZone(zone).toInstant().toEpochMilli()
        val nov29Morning = LocalDateTime.of(2026, 11, 29, 8, 0).atZone(zone).toInstant().toEpochMilli()
        val nov29Noon = LocalDateTime.of(2026, 11, 29, 12, 0).atZone(zone).toInstant().toEpochMilli()
        val dec5Morning = LocalDateTime.of(2026, 12, 5, 8, 0).atZone(zone).toInstant().toEpochMilli()
        val dec5Late = LocalDateTime.of(2026, 12, 5, 19, 0).atZone(zone).toInstant().toEpochMilli()

        // 09:00 hasn't passed on Nov 29 -> fires today 09:00
        val sameDay = CountdownFormatter.computeNextDailyStrongAlarmMillis(
            dailyMinuteOfDay = 9 * 60,
            deadlineAtMillis = dec5Ddl,
            nowMillis = nov29Morning,
            zoneId = zone,
        )
        assertEquals(
            LocalDateTime.of(2026, 11, 29, 9, 0).atZone(zone).toInstant().toEpochMilli(),
            sameDay,
        )

        // 09:00 already passed on Nov 29 -> schedules Nov 30 09:00
        val nextDay = CountdownFormatter.computeNextDailyStrongAlarmMillis(
            dailyMinuteOfDay = 9 * 60,
            deadlineAtMillis = dec5Ddl,
            nowMillis = nov29Noon,
            zoneId = zone,
        )
        assertEquals(
            LocalDateTime.of(2026, 11, 30, 9, 0).atZone(zone).toInstant().toEpochMilli(),
            nextDay,
        )

        // On DDL day Dec 5 at 08:00, 09:00 is still < Dec 5 20:00 -> still fires at 09:00
        val ddlDayMorning = CountdownFormatter.computeNextDailyStrongAlarmMillis(
            dailyMinuteOfDay = 9 * 60,
            deadlineAtMillis = dec5Ddl,
            nowMillis = dec5Morning,
            zoneId = zone,
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 5, 9, 0).atZone(zone).toInstant().toEpochMilli(),
            ddlDayMorning,
        )

        // On Dec 5 at 19:00, 09:00 already passed and Dec 6 09:00 is >= DDL -> stops (null)
        assertNull(
            CountdownFormatter.computeNextDailyStrongAlarmMillis(
                dailyMinuteOfDay = 9 * 60,
                deadlineAtMillis = dec5Ddl,
                nowMillis = dec5Late,
                zoneId = zone,
            ),
        )

        // Created at 23:37:58 with daily alarm at 23:38:00 (1.8s later) -> must still schedule today 23:38:00
        val nov29LateSec = LocalDateTime.of(2026, 11, 29, 23, 37, 58).atZone(zone).toInstant().toEpochMilli()
        val sameMinute = CountdownFormatter.computeNextDailyStrongAlarmMillis(
            dailyMinuteOfDay = 23 * 60 + 38,
            deadlineAtMillis = dec5Ddl,
            nowMillis = nov29LateSec,
            zoneId = zone,
        )
        assertEquals(
            LocalDateTime.of(2026, 11, 29, 23, 38, 0).atZone(zone).toInstant().toEpochMilli(),
            sameMinute,
        )

        // Exact DDL time -> strictly before means null
        assertNull(
            CountdownFormatter.computeNextDailyStrongAlarmMillis(
                dailyMinuteOfDay = 20 * 60,
                deadlineAtMillis = dec5Ddl,
                nowMillis = dec5Morning,
                zoneId = zone,
            ),
        )
    }

    @Test
    fun surfaceTransitionMovesWithin3dTaskIntoUnder1dExactlyAt24hBoundary() {
        val now = LocalDateTime.of(2026, 12, 1, 10, 0, 0).atZone(zone).toInstant().toEpochMilli()
        val ddlAt = now + 24L * 3_600_000L + 90_000L // 24h 1m 30s from now -> WITHIN_3_DAYS
        val task = makeTask(11L, deadline = ddlAt)

        assertEquals(TaskTimeBucket.WITHIN_3_DAYS, CountdownFormatter.resolveTimeBucket(ddlAt, now))

        val boundary = CountdownFormatter.computeNextSurfaceTransitionMillis(listOf(task), now)
        assertEquals(ddlAt - 24L * 3_600_000L + 50L, boundary)

        val sectionsAtBoundary = CountdownFormatter.groupActiveTasksByBucket(listOf(task), boundary!!, zone)
        assertEquals(1, sectionsAtBoundary.size)
        assertEquals(TaskTimeBucket.UNDER_1_DAY, sectionsAtBoundary.first().bucket)

        val delayBeforeBoundary = CountdownFormatter.computeNextMainUiTickDelayMillis(
            listOf(task),
            boundary - 5_000L,
        )
        assertEquals(5_000L, delayBeforeBoundary)

        val sigBefore = CountdownFormatter.buildSurfaceSyncSignature(listOf(task), now, isDarkTheme = true, zoneId = zone)
        val sigAfterBucket = CountdownFormatter.buildSurfaceSyncSignature(listOf(task), boundary, isDarkTheme = true, zoneId = zone)
        val sigNextMin = CountdownFormatter.buildSurfaceSyncSignature(listOf(task), boundary + 65_000L, isDarkTheme = true, zoneId = zone)
        assertNotEquals(sigBefore, sigAfterBucket)
        assertNotEquals(sigAfterBucket, sigNextMin)
    }

    private fun makeTask(
        id: Long,
        deadline: Long? = null,
        singleRemind: Long? = null,
    ): TaskWithDetails = TaskWithDetails(
        task = TaskEntity(
            id = id,
            title = "Task $id",
            rawContent = "Task $id",
            categoryId = null,
            deadlineAtMillis = deadline,
            singleRemindAtMillis = singleRemind,
            createdAtMillis = id,
            updatedAtMillis = id,
        ),
        category = null,
        reminders = emptyList(),
    )
}
