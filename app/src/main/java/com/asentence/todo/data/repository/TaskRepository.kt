package com.asentence.todo.data.repository

import androidx.room.withTransaction
import com.asentence.todo.data.local.AppDatabase
import com.asentence.todo.data.local.CategoryEntity
import com.asentence.todo.data.local.TaskEntity
import com.asentence.todo.data.local.TaskReminderEntity
import com.asentence.todo.data.local.TaskWithDetails
import com.asentence.todo.data.model.CategoryColorToken
import com.asentence.todo.data.model.ExtractedLink
import com.asentence.todo.data.model.LinkSerializer
import com.asentence.todo.data.model.ReminderKind
import com.asentence.todo.data.model.RepeatRule
import com.asentence.todo.data.model.TaskCompletionOutcome
import com.asentence.todo.data.model.TaskStatus
import com.asentence.todo.data.prefs.AppPreferences
import com.asentence.todo.domain.time.CountdownFormatter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

interface ReminderSideEffects {
    suspend fun onTaskRemindersChanged(taskId: Long)
    suspend fun onTaskRemovedOrCompleted(taskId: Long, cancelledReminderIds: List<Long>)
    suspend fun refreshSurfaces()
}

data class TaskSaveRequest(
    val editingTaskId: Long? = null,
    val title: String,
    val rawContent: String,
    val categoryId: Long?,
    val links: List<ExtractedLink>,
    val deadlineAtMillis: Long?,
    val singleRemindAtMillis: Long?,
    val advanceOffsetsMinutes: List<Int>,
    val isStrongAlarm: Boolean,
    val dailyStrongAlarmMinute: Int? = null,
    val repeatRule: RepeatRule,
)

class TaskRepository(
    private val db: AppDatabase,
    private val prefs: AppPreferences,
    private val sideEffects: ReminderSideEffects,
) {
    private val seedMutex = Mutex()
    private val categoryDao = db.categoryDao()
    private val taskDao = db.taskDao()
    private val reminderDao = db.reminderDao()

    fun observeCategories(): Flow<List<CategoryEntity>> = categoryDao.observeAll()

    fun observeActiveTasksSorted(): Flow<List<TaskWithDetails>> =
        taskDao.observeActiveTasks().map { list ->
            CountdownFormatter.sortActiveTasks(list)
        }

    fun observeCompletedTasks(): Flow<List<TaskWithDetails>> =
        taskDao.observeCompletedTasks()

    suspend fun ensureSeedCategories() {
        seedMutex.withLock {
            if (categoryDao.count() > 0) return
            categoryDao.insertAll(
                listOf(
                    CategoryEntity(
                        name = "群任务",
                        colorToken = CategoryColorToken.CYAN_INDIGO.name,
                        keywordsCsv = "通知,群,接龙,填表,问卷,收集表,签字,班长,团支书,@所有人,@全体成员,转发",
                        sortOrder = 0,
                        isDefault = true,
                    ),
                    CategoryEntity(
                        name = "课程",
                        colorToken = CategoryColorToken.AMBER_CORAL.name,
                        keywordsCsv = "课程,作业,实验,高数,大物,英语,报告,论文,学习通,雨课堂,选课,期末,期中,课前,教室,考试,答疑",
                        sortOrder = 1,
                        isDefault = true,
                    ),
                    CategoryEntity(
                        name = "个人",
                        colorToken = CategoryColorToken.EMERALD_TEAL.name,
                        keywordsCsv = "快递,取件,买,预约,缴费,体检,剪发,洗衣服,个人,自己",
                        sortOrder = 2,
                        isDefault = true,
                    ),
                ),
            )
        }
    }

    suspend fun getCategoriesOnce(): List<CategoryEntity> {
        ensureSeedCategories()
        return categoryDao.getAllOnce()
    }

    suspend fun saveCategory(category: CategoryEntity) {
        categoryDao.upsert(category)
    }

    suspend fun deleteCustomCategory(categoryId: Long) {
        categoryDao.deleteCustom(categoryId)
    }

    suspend fun getTaskById(taskId: Long): TaskWithDetails? = taskDao.getTaskById(taskId)

    suspend fun getActiveTasksOnce(): List<TaskWithDetails> =
        CountdownFormatter.sortActiveTasks(taskDao.getActiveTasksOnce())

    suspend fun saveTask(request: TaskSaveRequest): Long {
        val now = System.currentTimeMillis()
        val oldReminders = if (request.editingTaskId != null) {
            reminderDao.getRemindersForTask(request.editingTaskId)
        } else {
            emptyList()
        }

        val taskId = db.withTransaction {
            insertOrUpdateTaskInTransaction(request, now)
        }

        if (oldReminders.isNotEmpty()) {
            sideEffects.onTaskRemovedOrCompleted(taskId, oldReminders.map { it.id })
        }
        sideEffects.onTaskRemindersChanged(taskId)
        sideEffects.refreshSurfaces()
        return taskId
    }

    suspend fun saveTasksBatch(requests: List<TaskSaveRequest>): List<Long> {
        if (requests.isEmpty()) return emptyList()
        val now = System.currentTimeMillis()
        val oldRemindersByTaskId = mutableMapOf<Long, List<Long>>()
        for (req in requests) {
            val editId = req.editingTaskId
            if (editId != null) {
                oldRemindersByTaskId[editId] = reminderDao.getRemindersForTask(editId).map { it.id }
            }
        }
        val savedIds = db.withTransaction {
            requests.map { request -> insertOrUpdateTaskInTransaction(request, now) }
        }
        oldRemindersByTaskId.forEach { (taskId, oldIds) ->
            if (oldIds.isNotEmpty()) {
                sideEffects.onTaskRemovedOrCompleted(taskId, oldIds)
            }
        }
        savedIds.forEach { sideEffects.onTaskRemindersChanged(it) }
        sideEffects.refreshSurfaces()
        return savedIds
    }

    private suspend fun insertOrUpdateTaskInTransaction(
        request: TaskSaveRequest,
        now: Long,
    ): Long {
        val existing = request.editingTaskId?.let { taskDao.getTaskById(it)?.task }
        val targetSingle = if (request.deadlineAtMillis == null) request.singleRemindAtMillis else null
        val effectiveRepeatRule = if (request.deadlineAtMillis != null) RepeatRule.NONE else request.repeatRule
        val effectiveDailyAlarmMinute = if (request.deadlineAtMillis != null) {
            request.dailyStrongAlarmMinute?.takeIf { it in 0..1439 }
        } else {
            null
        }
        val timeUnchanged = existing != null &&
            existing.deadlineAtMillis == request.deadlineAtMillis &&
            existing.singleRemindAtMillis == targetSingle

        val targetTime = request.deadlineAtMillis ?: targetSingle
        val anchorDay = if (effectiveRepeatRule == RepeatRule.MONTHLY && targetTime != null) {
            if (timeUnchanged && existing.repeatRule == RepeatRule.MONTHLY && existing.repeatAnchorDay != null) {
                existing.repeatAnchorDay
            } else {
                Instant.ofEpochMilli(targetTime).atZone(ZoneId.systemDefault()).dayOfMonth
            }
        } else {
            null
        }
        val normalizedOffsets = if (request.deadlineAtMillis != null) {
            request.advanceOffsetsMinutes.filter { it > 0 }.distinct().sortedDescending()
        } else {
            emptyList()
        }
        val offsetsCsv = if (request.deadlineAtMillis != null) {
            normalizedOffsets.joinToString(",")
        } else {
            null
        }

        val entity = TaskEntity(
            id = existing?.id ?: 0L,
            title = request.title.trim().ifBlank {
                request.rawContent.trim().lineSequence().firstOrNull()?.take(32).orEmpty().ifBlank { "未命名待办" }
            },
            rawContent = request.rawContent.trim(),
            categoryId = request.categoryId,
            linksSerialized = LinkSerializer.encode(request.links),
            deadlineAtMillis = request.deadlineAtMillis,
            singleRemindAtMillis = targetSingle,
            isStrongAlarm = request.isStrongAlarm,
            dailyStrongAlarmMinute = effectiveDailyAlarmMinute,
            repeatRule = effectiveRepeatRule,
            status = existing?.status ?: TaskStatus.ACTIVE,
            completedAtMillis = existing?.completedAtMillis,
            overdueNagCount = if (timeUnchanged) existing.overdueNagCount else 0,
            nagAlarmSilenced = if (timeUnchanged) existing.nagAlarmSilenced else false,
            advanceOffsetsCsv = offsetsCsv,
            repeatAnchorDay = anchorDay,
            createdAtMillis = existing?.createdAtMillis ?: now,
            updatedAtMillis = now,
        )

        val savedId = if (existing == null) {
            taskDao.insertTask(entity)
        } else {
            taskDao.updateTask(entity)
            reminderDao.deleteByTaskId(existing.id)
            existing.id
        }

        val reminders = buildRemindersForTask(
            taskId = savedId,
            deadlineAtMillis = entity.deadlineAtMillis,
            singleRemindAtMillis = entity.singleRemindAtMillis,
            advanceOffsetsMinutes = normalizedOffsets,
            dailyStrongAlarmMinute = entity.dailyStrongAlarmMinute,
            nowMillis = now,
        )
        if (reminders.isNotEmpty()) {
            reminderDao.insertAll(reminders)
        }
        return savedId
    }

    suspend fun completeTask(taskId: Long): TaskCompletionOutcome? {
        val now = System.currentTimeMillis()
        val details = taskDao.getTaskById(taskId) ?: return null
        val cancelledIds = details.reminders.map { it.id }
        var nextTaskId: Long? = null

        db.withTransaction {
            taskDao.updateTask(
                details.task.copy(
                    status = TaskStatus.COMPLETED,
                    completedAtMillis = now,
                    updatedAtMillis = now,
                ),
            )
            reminderDao.deleteByTaskId(taskId)

            if (details.task.deadlineAtMillis == null &&
                details.task.repeatRule != RepeatRule.NONE &&
                details.task.targetTimeMillis != null
            ) {
                val baseTime = details.task.targetTimeMillis!!
                val nextTarget = CountdownFormatter.computeNextCycleMillis(
                    currentMillis = baseTime,
                    rule = details.task.repeatRule,
                    nowMillis = now,
                    anchorDayOfMonth = details.task.repeatAnchorDay,
                )
                if (nextTarget != null) {
                    val nextEntity = details.task.copy(
                        id = 0L,
                        deadlineAtMillis = null,
                        singleRemindAtMillis = nextTarget,
                        status = TaskStatus.ACTIVE,
                        completedAtMillis = null,
                        overdueNagCount = 0,
                        nagAlarmSilenced = false,
                        createdAtMillis = now,
                        updatedAtMillis = now,
                    )
                    val insertedId = taskDao.insertTask(nextEntity)
                    val nextReminders = buildRemindersForTask(
                        taskId = insertedId,
                        deadlineAtMillis = null,
                        singleRemindAtMillis = nextTarget,
                        advanceOffsetsMinutes = emptyList(),
                        dailyStrongAlarmMinute = null,
                        nowMillis = now,
                    )
                    if (nextReminders.isNotEmpty()) {
                        reminderDao.insertAll(nextReminders)
                    }
                    nextTaskId = insertedId
                }
            }
        }

        sideEffects.onTaskRemovedOrCompleted(taskId, cancelledIds)
        nextTaskId?.let { sideEffects.onTaskRemindersChanged(it) }
        sideEffects.refreshSurfaces()
        return TaskCompletionOutcome(
            completedTaskId = taskId,
            spawnedNextTaskId = nextTaskId,
        )
    }

    suspend fun undoCompleteTask(outcome: TaskCompletionOutcome) {
        val now = System.currentTimeMillis()
        val settings = prefs.getSettings()
        var spawnedCancelledIds: List<Long> = emptyList()
        var restoredOriginal = false

        db.withTransaction {
            val original = taskDao.getTaskById(outcome.completedTaskId)
            val spawned = outcome.spawnedNextTaskId?.let { taskDao.getTaskById(it) }
            spawnedCancelledIds = spawned?.reminders?.map { it.id }.orEmpty()

            if (outcome.spawnedNextTaskId != null && spawned != null) {
                taskDao.deleteTaskById(outcome.spawnedNextTaskId)
            }
            if (original != null) {
                restoredOriginal = true
                taskDao.updateTask(
                    original.task.copy(
                        status = TaskStatus.ACTIVE,
                        completedAtMillis = null,
                        overdueNagCount = 0,
                        updatedAtMillis = now,
                    ),
                )
                val offsets = original.task.parsedAdvanceOffsets() ?: settings.defaultAdvanceOffsetsMinutes
                val reminders = buildRemindersForTask(
                    taskId = original.task.id,
                    deadlineAtMillis = original.task.deadlineAtMillis,
                    singleRemindAtMillis = original.task.singleRemindAtMillis,
                    advanceOffsetsMinutes = offsets,
                    dailyStrongAlarmMinute = original.task.dailyStrongAlarmMinute,
                    nowMillis = now,
                )
                if (reminders.isNotEmpty()) {
                    reminderDao.insertAll(reminders)
                }
            }
        }

        if (outcome.spawnedNextTaskId != null) {
            sideEffects.onTaskRemovedOrCompleted(outcome.spawnedNextTaskId, spawnedCancelledIds)
        }
        if (restoredOriginal) {
            sideEffects.onTaskRemindersChanged(outcome.completedTaskId)
        }
        sideEffects.refreshSurfaces()
    }

    suspend fun restoreTask(taskId: Long) {
        val now = System.currentTimeMillis()
        val settings = prefs.getSettings()
        var restored = false
        db.withTransaction {
            val details = taskDao.getTaskById(taskId) ?: return@withTransaction
            restored = true
            taskDao.updateTask(
                details.task.copy(
                    status = TaskStatus.ACTIVE,
                    completedAtMillis = null,
                    overdueNagCount = 0,
                    nagAlarmSilenced = false,
                    updatedAtMillis = now,
                ),
            )
            val offsets = details.task.parsedAdvanceOffsets() ?: settings.defaultAdvanceOffsetsMinutes
            val reminders = buildRemindersForTask(
                taskId = taskId,
                deadlineAtMillis = details.task.deadlineAtMillis,
                singleRemindAtMillis = details.task.singleRemindAtMillis,
                advanceOffsetsMinutes = offsets,
                dailyStrongAlarmMinute = details.task.dailyStrongAlarmMinute,
                nowMillis = now,
            )
            if (reminders.isNotEmpty()) {
                reminderDao.insertAll(reminders)
            }
        }
        if (restored) {
            sideEffects.onTaskRemindersChanged(taskId)
            sideEffects.refreshSurfaces()
        }
    }

    suspend fun restoreDeletedSnapshot(snapshot: TaskWithDetails) {
        val now = System.currentTimeMillis()
        val restoredId = db.withTransaction {
            val id = taskDao.insertTask(snapshot.task.copy(updatedAtMillis = now))
            val pending = snapshot.reminders
                .filter { !it.isFired && it.triggerAtMillis > now + 5_000L }
                .map { it.copy(id = 0L, taskId = id) }
            if (pending.isNotEmpty()) {
                reminderDao.insertAll(pending)
            }
            id
        }
        sideEffects.onTaskRemindersChanged(restoredId)
        sideEffects.refreshSurfaces()
    }

    suspend fun toggleStrongAlarm(taskId: Long) {
        val details = taskDao.getTaskById(taskId) ?: return
        val updated = details.task.copy(
            isStrongAlarm = !details.task.isStrongAlarm,
            updatedAtMillis = System.currentTimeMillis(),
        )
        taskDao.updateTask(updated)
        sideEffects.onTaskRemindersChanged(taskId)
        sideEffects.refreshSurfaces()
    }

    suspend fun snoozeTask(taskId: Long, delayMinutes: Int) {
        val now = System.currentTimeMillis()
        val triggerAt = now + TimeUnit.MINUTES.toMillis(delayMinutes.toLong())
        val details = taskDao.getTaskById(taskId) ?: return
        if (details.task.status != TaskStatus.ACTIVE) return

        db.withTransaction {
            taskDao.setNagAlarmSilenced(taskId, silenced = false, updatedAtMillis = now)
            reminderDao.insert(
                TaskReminderEntity(
                    taskId = taskId,
                    triggerAtMillis = triggerAt,
                    kind = ReminderKind.SNOOZE,
                    offsetMinutes = null,
                    isFired = false,
                ),
            )
        }
        sideEffects.onTaskRemindersChanged(taskId)
        sideEffects.refreshSurfaces()
    }

    suspend fun markNagAlarmSilenced(taskId: Long) {
        taskDao.setNagAlarmSilenced(
            taskId = taskId,
            silenced = true,
            updatedAtMillis = System.currentTimeMillis(),
        )
    }

    suspend fun deleteTask(taskId: Long) {
        val reminders = reminderDao.getRemindersForTask(taskId)
        taskDao.deleteTaskById(taskId)
        sideEffects.onTaskRemovedOrCompleted(taskId, reminders.map { it.id })
        sideEffects.refreshSurfaces()
    }

    suspend fun clearAllCompleted() {
        taskDao.clearAllCompleted()
        sideEffects.refreshSurfaces()
    }

    suspend fun cleanupExpiredCompleted(nowMillis: Long = System.currentTimeMillis()) {
        val days = prefs.getSettings().completedRetentionDays
        if (days <= 0) return
        val cutoff = nowMillis - TimeUnit.DAYS.toMillis(days.toLong())
        taskDao.deleteCompletedBefore(cutoff)
    }

    suspend fun ensureNextDailyStrongAlarm(
        taskId: Long,
        nowMillis: Long = System.currentTimeMillis(),
    ): Pair<TaskEntity, TaskReminderEntity>? {
        return db.withTransaction {
            val details = taskDao.getTaskById(taskId) ?: return@withTransaction null
            val task = details.task
            val deadline = task.deadlineAtMillis ?: return@withTransaction null
            val dailyMinute = task.dailyStrongAlarmMinute?.takeIf { it in 0..1439 } ?: return@withTransaction null
            if (task.status != TaskStatus.ACTIVE || nowMillis >= deadline) return@withTransaction null

            val existingPending = details.reminders.firstOrNull {
                it.kind == ReminderKind.DAILY_STRONG_ALARM &&
                    !it.isFired &&
                    it.triggerAtMillis > nowMillis + 1_000L &&
                    it.triggerAtMillis < deadline
            }
            if (existingPending != null) {
                return@withTransaction task to existingPending
            }

            val nextTrigger = CountdownFormatter.computeNextDailyStrongAlarmMillis(
                dailyMinuteOfDay = dailyMinute,
                deadlineAtMillis = deadline,
                nowMillis = nowMillis,
            ) ?: return@withTransaction null

            val inserted = TaskReminderEntity(
                taskId = taskId,
                triggerAtMillis = nextTrigger,
                kind = ReminderKind.DAILY_STRONG_ALARM,
            )
            val newId = reminderDao.insert(inserted)
            task to inserted.copy(id = newId)
        }
    }

    private fun buildRemindersForTask(
        taskId: Long,
        deadlineAtMillis: Long?,
        singleRemindAtMillis: Long?,
        advanceOffsetsMinutes: List<Int>,
        dailyStrongAlarmMinute: Int? = null,
        nowMillis: Long,
    ): List<TaskReminderEntity> {
        val list = mutableListOf<TaskReminderEntity>()
        if (deadlineAtMillis != null) {
            CountdownFormatter.filterUpcomingAdvanceOffsets(
                offsetsMinutes = advanceOffsetsMinutes,
                deadlineAtMillis = deadlineAtMillis,
                nowMillis = nowMillis,
            ).forEach { offsetMin ->
                val trigger = deadlineAtMillis - TimeUnit.MINUTES.toMillis(offsetMin.toLong())
                val kind = when (offsetMin) {
                    1440 -> ReminderKind.ADVANCE_1D
                    120 -> ReminderKind.ADVANCE_2H
                    else -> ReminderKind.CUSTOM_ADVANCE
                }
                list += TaskReminderEntity(
                    taskId = taskId,
                    triggerAtMillis = trigger,
                    kind = kind,
                    offsetMinutes = offsetMin,
                )
            }
            if (dailyStrongAlarmMinute != null && dailyStrongAlarmMinute in 0..1439) {
                val nextDailyTrigger = CountdownFormatter.computeNextDailyStrongAlarmMillis(
                    dailyMinuteOfDay = dailyStrongAlarmMinute,
                    deadlineAtMillis = deadlineAtMillis,
                    nowMillis = nowMillis,
                )
                if (nextDailyTrigger != null) {
                    list += TaskReminderEntity(
                        taskId = taskId,
                        triggerAtMillis = nextDailyTrigger,
                        kind = ReminderKind.DAILY_STRONG_ALARM,
                    )
                }
            }
            if (deadlineAtMillis > nowMillis + 5_000L) {
                list += TaskReminderEntity(
                    taskId = taskId,
                    triggerAtMillis = deadlineAtMillis,
                    kind = ReminderKind.DEADLINE_POINT,
                )
            }
        } else if (singleRemindAtMillis != null && singleRemindAtMillis > nowMillis + 5_000L) {
            list += TaskReminderEntity(
                taskId = taskId,
                triggerAtMillis = singleRemindAtMillis,
                kind = ReminderKind.EXACT_POINT,
            )
        }
        return list
    }
}
