package com.asentence.todo.reminder

import com.asentence.todo.data.local.CategoryEntity
import com.asentence.todo.data.local.TaskEntity
import com.asentence.todo.data.local.TaskReminderEntity
import com.asentence.todo.data.local.TaskWithDetails
import com.asentence.todo.data.model.ExtractedLink
import com.asentence.todo.data.model.LinkSerializer
import com.asentence.todo.data.model.ReminderKind
import com.asentence.todo.data.model.RepeatRule
import com.asentence.todo.domain.time.CountdownFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class NotificationTextFormatterTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    @Test
    fun deadlineHeadlineAlwaysPlacesDeadlineFirstForUpcomingAndOverdueTasks() {
        val now = LocalDateTime.of(2026, 11, 29, 15, 0).atZone(zone).toInstant().toEpochMilli()
        val futureDeadline = LocalDateTime.of(2026, 11, 29, 18, 0).atZone(zone).toInstant().toEpochMilli()
        val pastDeadline = LocalDateTime.of(2026, 11, 29, 14, 30).atZone(zone).toInstant().toEpochMilli()

        val (prefixUpcoming, titleUpcoming) = NotificationTextFormatter.buildDeadlineHeadlineText(
            title = "提交实验报告",
            targetMillis = futureDeadline,
            isDeadline = true,
            nowMillis = now,
            zoneId = zone,
        )
        assertTrue(prefixUpcoming.startsWith("【截止 今天18:00"))
        assertTrue(prefixUpcoming.contains("剩3小时"))
        assertEquals("提交实验报告", titleUpcoming)

        val (prefixOverdue, _) = NotificationTextFormatter.buildDeadlineHeadlineText(
            title = "高数作业",
            targetMillis = pastDeadline,
            isDeadline = true,
            nowMillis = now,
            zoneId = zone,
        )
        assertTrue(prefixOverdue.startsWith("【截止 今天14:30"))
        assertTrue(prefixOverdue.contains("逾期30分"))
    }

    @Test
    fun denseMetaAndRowTrailingPackAllKeyTaskTelemetryWithoutDroppingInfo() {
        val now = LocalDateTime.of(2026, 11, 29, 15, 0).atZone(zone).toInstant().toEpochMilli()
        val target = now + 90 * 60_000L
        val task = TaskWithDetails(
            task = TaskEntity(
                id = 7L,
                title = "软件工程答辩",
                rawContent = "A302教室携带U盘与PPT",
                categoryId = 2L,
                linksSerialized = LinkSerializer.encode(listOf(ExtractedLink("https://example.com", "腾讯会议"))),
                deadlineAtMillis = target,
                isStrongAlarm = true,
                dailyStrongAlarmMinute = 9 * 60,
                repeatRule = RepeatRule.NONE,
                createdAtMillis = now,
                updatedAtMillis = now,
            ),
            category = CategoryEntity(
                id = 2L,
                name = "课程",
                colorToken = "AMBER_CORAL",
                keywordsCsv = "答辩",
                sortOrder = 1,
            ),
            reminders = listOf(
                TaskReminderEntity(
                    id = 10L,
                    taskId = 7L,
                    triggerAtMillis = now + 30 * 60_000L,
                    kind = ReminderKind.CUSTOM_ADVANCE,
                    offsetMinutes = 60,
                    isFired = false,
                ),
            ),
        )

        val denseMeta = NotificationTextFormatter.buildDenseMetaSummary(
            taskWithDetails = task,
            triggerLabel = "提前2小时提醒",
            nowMillis = now,
        )
        assertTrue(denseMeta.contains("分类: 课程"))
        assertTrue(denseMeta.contains("提前强闹钟已开启"))
        assertTrue(denseMeta.contains("每日09:00强闹"))
        assertTrue(denseMeta.contains("含1个链接"))
        assertTrue(denseMeta.contains("后续1次提醒"))

        val cd = CountdownFormatter.format(target, isDeadline = true, nowMillis = now, zoneId = zone)
        val trailing = NotificationTextFormatter.buildListRowTrailing(task, cd, isDeadline = true)
        assertTrue(trailing.contains("强"))
        assertTrue(trailing.contains("每日09:00"))
        assertTrue(trailing.contains("课程"))
        assertTrue(trailing.contains("1链接"))
    }

    @Test
    fun denseListRowsAndCollapsedPreviewPackMultipleTasksWithDeadlineFirst() {
        val now = LocalDateTime.of(2026, 11, 29, 15, 0).atZone(zone).toInstant().toEpochMilli()
        val firstTarget = LocalDateTime.of(2026, 11, 29, 17, 30).atZone(zone).toInstant().toEpochMilli()
        val secondTarget = LocalDateTime.of(2026, 11, 30, 9, 0).atZone(zone).toInstant().toEpochMilli()
        val thirdTarget = LocalDateTime.of(2026, 12, 5, 20, 0).atZone(zone).toInstant().toEpochMilli()

        fun sampleTask(id: Long, title: String, target: Long) = TaskWithDetails(
            task = TaskEntity(
                id = id,
                title = title,
                rawContent = title,
                categoryId = null,
                linksSerialized = "",
                deadlineAtMillis = target,
                isStrongAlarm = id == 1L,
                repeatRule = RepeatRule.NONE,
                createdAtMillis = now,
                updatedAtMillis = now,
            ),
            category = null,
            reminders = emptyList(),
        )

        val tasks = listOf(
            sampleTask(1L, "提交硬件实验验收报告", firstTarget),
            sampleTask(2L, "物理实验室安全检查", secondTarget),
            sampleTask(3L, "计算机网络期末复习", thirdTarget),
        )

        val rows = NotificationTextFormatter.buildDenseListRowModels(tasks, nowMillis = now, zoneId = zone)
        assertEquals(3, rows.size)
        assertTrue(rows[0].deadlineBadge.contains("17:30"))
        assertTrue(rows[0].trailing.contains("强"))
        assertTrue(rows[1].deadlineBadge.contains("明09:00"))
        assertTrue(rows[2].deadlineBadge.contains("12/5 20:00"))

        val (badge, previews) = NotificationTextFormatter.buildCollapsedPreviewText(
            activeTasks = tasks,
            countBadge = "今1·共3项",
            nowMillis = now,
            zoneId = zone,
        )
        assertEquals("今1·共3项", badge)
        assertEquals(2, previews.size)
        assertTrue(previews[0].first.startsWith("② "))
        assertTrue(previews[0].first.contains("明09:00"))
        assertTrue(previews[0].second.contains("物理实验室安全检查"))
        assertTrue(previews[1].first.startsWith("③ "))

        val (singleBadge, singlePreview) = NotificationTextFormatter.buildCollapsedPreviewText(
            activeTasks = listOf(tasks.first()),
            countBadge = "今1·共1项",
            nowMillis = now,
            zoneId = zone,
        )
        assertEquals("今1·共1项", singleBadge)
        assertEquals(1, singlePreview.size)
        assertTrue(singlePreview[0].second.contains("提前强闹钟已开启"))
    }

    @Test
    fun perTaskTelemetryPacksScheduleNoteAndLinksForIndividualCard() {
        val now = LocalDateTime.of(2026, 11, 29, 15, 0).atZone(zone).toInstant().toEpochMilli()
        val ddl = LocalDateTime.of(2026, 11, 29, 18, 0).atZone(zone).toInstant().toEpochMilli()
        val task = TaskWithDetails(
            task = TaskEntity(
                id = 12L,
                title = "编译原理大作业提交",
                rawContent = "检查PDF格式与GitHub仓库提交记录",
                categoryId = 2L,
                linksSerialized = LinkSerializer.encode(listOf(ExtractedLink("https://git.example.com", "代码仓库"))),
                deadlineAtMillis = ddl,
                isStrongAlarm = true,
                dailyStrongAlarmMinute = 8 * 60,
                repeatRule = RepeatRule.NONE,
                createdAtMillis = now,
                updatedAtMillis = now,
            ),
            category = CategoryEntity(
                id = 2L,
                name = "课程",
                colorToken = "AMBER_CORAL",
                keywordsCsv = "作业",
                sortOrder = 1,
            ),
            reminders = listOf(
                TaskReminderEntity(
                    id = 1L,
                    taskId = 12L,
                    triggerAtMillis = LocalDateTime.of(2026, 11, 29, 16, 0).atZone(zone).toInstant().toEpochMilli(),
                    kind = ReminderKind.ADVANCE_2H,
                    offsetMinutes = 120,
                    isFired = false,
                ),
                TaskReminderEntity(
                    id = 2L,
                    taskId = 12L,
                    triggerAtMillis = LocalDateTime.of(2026, 11, 29, 17, 30).atZone(zone).toInstant().toEpochMilli(),
                    kind = ReminderKind.CUSTOM_ADVANCE,
                    offsetMinutes = 30,
                    isFired = false,
                ),
                TaskReminderEntity(
                    id = 3L,
                    taskId = 12L,
                    triggerAtMillis = ddl,
                    kind = ReminderKind.DEADLINE_POINT,
                    offsetMinutes = null,
                    isFired = false,
                ),
            ),
        )

        val telemetry = NotificationTextFormatter.buildPerTaskCollapsedTelemetry(
            taskWithDetails = task,
            nowMillis = now,
            zoneId = zone,
        )
        assertTrue(telemetry.leadBadge.contains("强闹钟"))
        assertTrue(telemetry.leadBadge.contains("课程"))
        assertTrue(telemetry.leadBadge.contains("每日08:00"))
        assertTrue(telemetry.detailLine.contains("下次16:00(前2h)+2"))
        assertTrue(telemetry.detailLine.contains("检查PDF格式与GitHub仓库"))
        assertTrue(telemetry.detailLine.contains("1链接(代码仓库)"))

        val scheduleList = NotificationTextFormatter.buildPerTaskReminderScheduleList(
            taskWithDetails = task,
            nowMillis = now,
            zoneId = zone,
        )
        assertTrue(scheduleList.contains("今天16:00(前2h)"))
        assertTrue(scheduleList.contains("今天17:30(前30m)"))
        assertTrue(scheduleList.contains("今天18:00(截止时刻)"))

        val summaryText = NotificationTextFormatter.buildPerTaskSummaryText(
            taskWithDetails = task,
            rankIndex = 0,
            totalCount = 4,
            overflowCount = 2,
        )
        assertTrue(summaryText.contains("1/4"))
        assertTrue(summaryText.contains("课程"))
        assertTrue(summaryText.contains("强闹钟DDL"))
        assertTrue(summaryText.contains("另有2项在App内"))

        val truncatedTitleTask = task.copy(
            task = task.task.copy(
                title = "预计下周二晚上九点开始会有卫生检查，关…",
                rawContent = "预计下周二晚上九点开始会有卫生检查，关系到期末评优请务必参加",
            ),
        )
        val continuationTelemetry = NotificationTextFormatter.buildPerTaskCollapsedTelemetry(
            taskWithDetails = truncatedTitleTask,
            nowMillis = now,
            zoneId = zone,
        )
        assertTrue(continuationTelemetry.detailLine.contains("续:系到期末评优"))
    }

    @Test
    fun perTaskPersistentIdsStayDistinctFromReminderAndGlobalNotificationIds() {
        val ids = listOf(1L, 2L, 999L, 99_999L)
        val persistentIds = ids.map { NotificationHelper.persistentTaskNotificationId(it) }.toSet()
        val reminderIds = ids.map { NotificationHelper.taskNotificationId(it) }.toSet()

        assertEquals(ids.size, persistentIds.size)
        assertEquals(ids.size, reminderIds.size)
        assertTrue(persistentIds.intersect(reminderIds).isEmpty())
        assertTrue(NotificationHelper.PERSISTENT_EMPTY_ID !in persistentIds)
        assertTrue(NotificationHelper.ALARM_FOREGROUND_ID !in persistentIds)
    }

    @Test
    fun denseCountdownBoardContainsOnlyRemainingTimeAndEventSortedByUrgency() {
        val now = LocalDateTime.of(2026, 11, 29, 15, 0).atZone(zone).toInstant().toEpochMilli()
        fun task(id: Long, title: String, target: Long?, repeatRule: RepeatRule = RepeatRule.NONE) = TaskWithDetails(
            task = TaskEntity(
                id = id,
                title = title,
                rawContent = title,
                categoryId = 2L,
                linksSerialized = "",
                deadlineAtMillis = target,
                isStrongAlarm = true,
                repeatRule = repeatRule,
                createdAtMillis = now,
                updatedAtMillis = now,
            ),
            category = CategoryEntity(2L, "课程", "AMBER_CORAL", "", 1),
            reminders = listOf(
                TaskReminderEntity(100L + id, id, now + 30 * 60_000L, ReminderKind.CUSTOM_ADVANCE, 60, false),
            ),
        )

        val rows = NotificationTextFormatter.buildDenseCountdownBoardModels(
            tasks = listOf(
                task(1L, "大学英语六级考试", now + 10 * 24 * 3600_000L),
                task(2L, "微机原理实验报告", now + 5 * 3600_000L),
                task(3L, "嵌入式系统考试", now + 36 * 3600_000L),
            ),
            maxRows = 10,
            nowMillis = now,
            zoneId = zone,
        )

        assertEquals(3, rows.size)
        assertEquals(2L, rows[0].taskId)
        assertEquals("剩5小时", rows[0].remainingText)
        assertEquals("微机原理实验报告", rows[0].eventTitle)
        assertEquals(com.asentence.todo.domain.time.TaskTimeBucket.UNDER_1_DAY, rows[0].timeBucket)

        // Ensure zero "截止" or secondary metadata tags ("下次", "课程", "强") appear
        rows.forEach { row ->
            assertTrue(!row.remainingText.contains("截止"))
            assertTrue(!row.eventTitle.contains("下次"))
            assertTrue(!row.eventTitle.contains("课程"))
            assertTrue(!row.eventTitle.contains("前"))
        }
    }
}
