package com.asentence.todo.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.asentence.todo.data.model.ExtractedLink
import com.asentence.todo.data.model.LinkSerializer
import com.asentence.todo.data.model.ReminderKind
import com.asentence.todo.data.model.RepeatRule
import com.asentence.todo.data.model.TaskStatus

@Entity(
    tableName = "categories",
    indices = [Index(value = ["sort_order"])],
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    @ColumnInfo(name = "color_token")
    val colorToken: String,
    @ColumnInfo(name = "keywords_csv")
    val keywordsCsv: String,
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int,
    @ColumnInfo(name = "is_default")
    val isDefault: Boolean = false,
) {
    fun keywordList(): List<String> =
        keywordsCsv.split(',', '，')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
}

@Entity(
    tableName = "tasks",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["category_id"]),
        Index(value = ["status"]),
        Index(value = ["deadline_at_millis"]),
    ],
)
data class TaskEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    @ColumnInfo(name = "raw_content")
    val rawContent: String,
    @ColumnInfo(name = "category_id")
    val categoryId: Long?,
    @ColumnInfo(name = "links_serialized")
    val linksSerialized: String = "",
    @ColumnInfo(name = "deadline_at_millis")
    val deadlineAtMillis: Long? = null,
    @ColumnInfo(name = "single_remind_at_millis")
    val singleRemindAtMillis: Long? = null,
    @ColumnInfo(name = "is_strong_alarm")
    val isStrongAlarm: Boolean = false,
    @ColumnInfo(name = "daily_strong_alarm_minute")
    val dailyStrongAlarmMinute: Int? = null,
    @ColumnInfo(name = "repeat_rule")
    val repeatRule: RepeatRule = RepeatRule.NONE,
    val status: TaskStatus = TaskStatus.ACTIVE,
    @ColumnInfo(name = "completed_at_millis")
    val completedAtMillis: Long? = null,
    @ColumnInfo(name = "overdue_nag_count")
    val overdueNagCount: Int = 0,
    @ColumnInfo(name = "nag_alarm_silenced", defaultValue = "0")
    val nagAlarmSilenced: Boolean = false,
    @ColumnInfo(name = "advance_offsets_csv")
    val advanceOffsetsCsv: String? = null,
    @ColumnInfo(name = "repeat_anchor_day")
    val repeatAnchorDay: Int? = null,
    @ColumnInfo(name = "created_at_millis")
    val createdAtMillis: Long,
    @ColumnInfo(name = "updated_at_millis")
    val updatedAtMillis: Long,
) {
    val targetTimeMillis: Long?
        get() = deadlineAtMillis ?: singleRemindAtMillis

    fun hasDailyStrongAlarm(): Boolean =
        deadlineAtMillis != null && dailyStrongAlarmMinute != null && dailyStrongAlarmMinute in 0..1439

    fun dailyStrongAlarmLabel(): String? {
        val mins = dailyStrongAlarmMinute?.takeIf { it in 0..1439 } ?: return null
        return String.format(java.util.Locale.getDefault(), "%02d:%02d", mins / 60, mins % 60)
    }

    fun extractedLinks(): List<ExtractedLink> = LinkSerializer.decode(linksSerialized)

    /**
     * Returns explicitly saved advance reminder offsets, or null for legacy rows where
     * offsets were not recorded on the task entity itself.
     */
    fun parsedAdvanceOffsets(): List<Int>? {
        val raw = advanceOffsetsCsv ?: return null
        if (raw.isBlank()) return emptyList()
        return raw.split(',')
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it > 0 }
            .distinct()
            .sortedDescending()
    }
}

@Entity(
    tableName = "task_reminders",
    foreignKeys = [
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["task_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["task_id"]),
        Index(value = ["trigger_at_millis"]),
    ],
)
data class TaskReminderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "task_id")
    val taskId: Long,
    @ColumnInfo(name = "trigger_at_millis")
    val triggerAtMillis: Long,
    val kind: ReminderKind,
    @ColumnInfo(name = "offset_minutes")
    val offsetMinutes: Int? = null,
    @ColumnInfo(name = "is_fired")
    val isFired: Boolean = false,
)

data class TaskWithDetails(
    @Embedded val task: TaskEntity,
    @Relation(
        parentColumn = "category_id",
        entityColumn = "id",
    )
    val category: CategoryEntity?,
    @Relation(
        parentColumn = "id",
        entityColumn = "task_id",
    )
    val reminders: List<TaskReminderEntity>,
)
