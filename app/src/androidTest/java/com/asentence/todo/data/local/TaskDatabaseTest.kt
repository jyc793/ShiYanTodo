package com.asentence.todo.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.asentence.todo.data.model.CategoryColorToken
import com.asentence.todo.data.model.ReminderKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TaskDatabaseTest {

    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun insertsTaskWithRemindersAndCascadesOnDelete() = runBlocking {
        val catId = db.categoryDao().upsert(
            CategoryEntity(
                name = "课程",
                colorToken = CategoryColorToken.AMBER_CORAL.name,
                keywordsCsv = "实验",
                sortOrder = 0,
                isDefault = true,
            ),
        )
        val now = 1_700_000_000_000L
        val taskId = db.taskDao().insertTask(
            TaskEntity(
                title = "高数实验报告",
                rawContent = "本周五提交",
                categoryId = catId,
                deadlineAtMillis = now + 86_400_000L,
                createdAtMillis = now,
                updatedAtMillis = now,
            ),
        )
        db.reminderDao().insertAll(
            listOf(
                TaskReminderEntity(taskId = taskId, triggerAtMillis = now + 72_000_000L, kind = ReminderKind.ADVANCE_2H),
                TaskReminderEntity(taskId = taskId, triggerAtMillis = now + 86_400_000L, kind = ReminderKind.DEADLINE_POINT),
            ),
        )

        val fetched = db.taskDao().getTaskById(taskId)
        assertEquals(2, fetched?.reminders?.size)
        assertEquals("课程", fetched?.category?.name)

        db.taskDao().deleteTaskById(taskId)
        assertTrue(db.reminderDao().getRemindersForTask(taskId).isEmpty())
    }
}
