package com.asentence.todo.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.Update
import com.asentence.todo.data.model.ReminderKind
import com.asentence.todo.data.model.RepeatRule
import com.asentence.todo.data.model.TaskStatus
import kotlinx.coroutines.flow.Flow

class RoomConverters {
    @TypeConverter
    fun fromTaskStatus(value: TaskStatus): String = value.name

    @TypeConverter
    fun toTaskStatus(raw: String): TaskStatus =
        runCatching { TaskStatus.valueOf(raw) }.getOrDefault(TaskStatus.ACTIVE)

    @TypeConverter
    fun fromRepeatRule(value: RepeatRule): String = value.name

    @TypeConverter
    fun toRepeatRule(raw: String): RepeatRule =
        runCatching { RepeatRule.valueOf(raw) }.getOrDefault(RepeatRule.NONE)

    @TypeConverter
    fun fromReminderKind(value: ReminderKind): String = value.name

    @TypeConverter
    fun toReminderKind(raw: String): ReminderKind =
        runCatching { ReminderKind.valueOf(raw) }.getOrDefault(ReminderKind.EXACT_POINT)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sort_order ASC, id ASC")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sort_order ASC, id ASC")
    suspend fun getAllOnce(): List<CategoryEntity>

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(categories: List<CategoryEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(category: CategoryEntity): Long

    @Query("DELETE FROM categories WHERE id = :id AND is_default = 0")
    suspend fun deleteCustom(id: Long)
}

@Dao
interface TaskDao {
    @Transaction
    @Query("SELECT * FROM tasks WHERE status = 'ACTIVE'")
    fun observeActiveTasks(): Flow<List<TaskWithDetails>>

    @Transaction
    @Query("SELECT * FROM tasks WHERE status = 'COMPLETED' ORDER BY completed_at_millis DESC")
    fun observeCompletedTasks(): Flow<List<TaskWithDetails>>

    @Transaction
    @Query("SELECT * FROM tasks WHERE status = 'ACTIVE'")
    suspend fun getActiveTasksOnce(): List<TaskWithDetails>

    @Transaction
    @Query("SELECT * FROM tasks WHERE id = :taskId")
    suspend fun getTaskById(taskId: Long): TaskWithDetails?

    @Insert
    suspend fun insertTask(task: TaskEntity): Long

    @Update
    suspend fun updateTask(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :taskId")
    suspend fun deleteTaskById(taskId: Long)

    @Query("UPDATE tasks SET nag_alarm_silenced = :silenced, updated_at_millis = :updatedAtMillis WHERE id = :taskId")
    suspend fun setNagAlarmSilenced(taskId: Long, silenced: Boolean, updatedAtMillis: Long)

    @Query("UPDATE tasks SET overdue_nag_count = overdue_nag_count + 1, updated_at_millis = :updatedAtMillis WHERE id = :taskId AND status = 'ACTIVE'")
    suspend fun incrementOverdueNagCount(taskId: Long, updatedAtMillis: Long): Int

    @Query("DELETE FROM tasks WHERE status = 'COMPLETED' AND completed_at_millis IS NOT NULL AND completed_at_millis < :cutoffMillis")
    suspend fun deleteCompletedBefore(cutoffMillis: Long): Int

    @Query("DELETE FROM tasks WHERE status = 'COMPLETED'")
    suspend fun clearAllCompleted(): Int
}

@Dao
interface TaskReminderDao {
    @Query("SELECT * FROM task_reminders WHERE task_id = :taskId ORDER BY trigger_at_millis ASC")
    suspend fun getRemindersForTask(taskId: Long): List<TaskReminderEntity>

    @Query("SELECT * FROM task_reminders WHERE id = :reminderId")
    suspend fun getById(reminderId: Long): TaskReminderEntity?

    @Query(
        """
        SELECT r.* FROM task_reminders r
        INNER JOIN tasks t ON r.task_id = t.id
        WHERE t.status = 'ACTIVE' AND r.is_fired = 0 AND r.trigger_at_millis > :nowMillis
        ORDER BY r.trigger_at_millis ASC
        """,
    )
    suspend fun getPendingFutureReminders(nowMillis: Long): List<TaskReminderEntity>

    @Insert
    suspend fun insertAll(reminders: List<TaskReminderEntity>): List<Long>

    @Insert
    suspend fun insert(reminder: TaskReminderEntity): Long

    @Query("UPDATE task_reminders SET is_fired = 1 WHERE id = :reminderId")
    suspend fun markFired(reminderId: Long)

    @Query("DELETE FROM task_reminders WHERE task_id = :taskId")
    suspend fun deleteByTaskId(taskId: Long)
}
