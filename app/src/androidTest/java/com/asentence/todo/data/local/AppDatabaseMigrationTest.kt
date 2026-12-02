package com.asentence.todo.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.asentence.todo.data.model.RepeatRule
import com.asentence.todo.data.model.TaskStatus
import com.asentence.todo.data.prefs.AppPreferences
import com.asentence.todo.data.repository.ReminderSideEffects
import com.asentence.todo.data.repository.TaskRepository
import com.asentence.todo.data.repository.TaskSaveRequest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppDatabaseMigrationTest {

    @Test
    fun migrate1To2PreservesTasksAndDefaultsNagSilenceFalse(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(TEST_DB)

        // Seed an exact Room v1 SQLite database before opening Room v2 with MIGRATION_1_2
        val v1Helper = object : SQLiteOpenHelper(context, TEST_DB, null, 1) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `categories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `color_token` TEXT NOT NULL, `keywords_csv` TEXT NOT NULL, `sort_order` INTEGER NOT NULL, `is_default` INTEGER NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_sort_order` ON `categories` (`sort_order`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `tasks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `raw_content` TEXT NOT NULL, `category_id` INTEGER, `links_serialized` TEXT NOT NULL, `deadline_at_millis` INTEGER, `single_remind_at_millis` INTEGER, `is_strong_alarm` INTEGER NOT NULL, `repeat_rule` TEXT NOT NULL, `status` TEXT NOT NULL, `completed_at_millis` INTEGER, `overdue_nag_count` INTEGER NOT NULL, `created_at_millis` INTEGER NOT NULL, `updated_at_millis` INTEGER NOT NULL, FOREIGN KEY(`category_id`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tasks_category_id` ON `tasks` (`category_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tasks_status` ON `tasks` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tasks_deadline_at_millis` ON `tasks` (`deadline_at_millis`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `task_reminders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `task_id` INTEGER NOT NULL, `trigger_at_millis` INTEGER NOT NULL, `kind` TEXT NOT NULL, `offset_minutes` INTEGER, `is_fired` INTEGER NOT NULL, FOREIGN KEY(`task_id`) REFERENCES `tasks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_task_reminders_task_id` ON `task_reminders` (`task_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_task_reminders_trigger_at_millis` ON `task_reminders` (`trigger_at_millis`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'a3df2116f113da67a16ff2b82958ae6e')")
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        v1Helper.writableDatabase.use { db ->
            db.execSQL(
                "INSERT INTO categories (id, name, color_token, keywords_csv, sort_order, is_default) VALUES (1, '课程', 'AMBER_CORAL', '考试', 0, 1)",
            )
            db.execSQL(
                """
                INSERT INTO tasks (
                    id, title, raw_content, category_id, links_serialized,
                    deadline_at_millis, single_remind_at_millis, is_strong_alarm,
                    repeat_rule, status, completed_at_millis, overdue_nag_count,
                    created_at_millis, updated_at_millis
                ) VALUES (
                    10, '历史任务保留', '周五晚交作业', 1, '',
                    1800000000000, NULL, 1,
                    'NONE', 'ACTIVE', NULL, 1,
                    1700000000000, 1700000000000
                )
                """.trimIndent(),
            )
        }
        v1Helper.close()

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, TEST_DB)
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4)
            .build()

        val loaded = migratedDb.taskDao().getTaskById(10L)
        assertNotNull(loaded)
        assertEquals("历史任务保留", loaded!!.task.title)
        assertEquals("课程", loaded.category?.name)
        assertTrue(loaded.task.isStrongAlarm)
        assertFalse(loaded.task.nagAlarmSilenced)
        assertNull(loaded.task.advanceOffsetsCsv)
        assertNull(loaded.task.repeatAnchorDay)

        migratedDb.close()
        context.deleteDatabase(TEST_DB)
    }

    @Test
    fun migrate2To3PreservesNagSilenceAndDefaultsNewColumns(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = "migration-v2-v3-test.db"
        context.deleteDatabase(dbName)

        val v2Helper = object : SQLiteOpenHelper(context, dbName, null, 2) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `categories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `color_token` TEXT NOT NULL, `keywords_csv` TEXT NOT NULL, `sort_order` INTEGER NOT NULL, `is_default` INTEGER NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_sort_order` ON `categories` (`sort_order`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `tasks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `raw_content` TEXT NOT NULL, `category_id` INTEGER, `links_serialized` TEXT NOT NULL, `deadline_at_millis` INTEGER, `single_remind_at_millis` INTEGER, `is_strong_alarm` INTEGER NOT NULL, `repeat_rule` TEXT NOT NULL, `status` TEXT NOT NULL, `completed_at_millis` INTEGER, `overdue_nag_count` INTEGER NOT NULL, `nag_alarm_silenced` INTEGER NOT NULL DEFAULT 0, `created_at_millis` INTEGER NOT NULL, `updated_at_millis` INTEGER NOT NULL, FOREIGN KEY(`category_id`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tasks_category_id` ON `tasks` (`category_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tasks_status` ON `tasks` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tasks_deadline_at_millis` ON `tasks` (`deadline_at_millis`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `task_reminders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `task_id` INTEGER NOT NULL, `trigger_at_millis` INTEGER NOT NULL, `kind` TEXT NOT NULL, `offset_minutes` INTEGER, `is_fired` INTEGER NOT NULL, FOREIGN KEY(`task_id`) REFERENCES `tasks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_task_reminders_task_id` ON `task_reminders` (`task_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_task_reminders_trigger_at_millis` ON `task_reminders` (`trigger_at_millis`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '56c7a9e36b047ac1d904dc09b1248dc0')")
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        v2Helper.writableDatabase.use { db ->
            db.execSQL(
                """
                INSERT INTO tasks (
                    id, title, raw_content, category_id, links_serialized,
                    deadline_at_millis, single_remind_at_millis, is_strong_alarm,
                    repeat_rule, status, completed_at_millis, overdue_nag_count,
                    nag_alarm_silenced, created_at_millis, updated_at_millis
                ) VALUES (
                    20, 'v2历史任务', '保留静音状态', NULL, '',
                    1800000000000, NULL, 1,
                    'MONTHLY', 'ACTIVE', NULL, 2,
                    1, 1700000000000, 1700000000000
                )
                """.trimIndent(),
            )
        }
        v2Helper.close()

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4)
            .build()

        val loaded = migratedDb.taskDao().getTaskById(20L)
        assertNotNull(loaded)
        assertEquals("v2历史任务", loaded!!.task.title)
        assertTrue(loaded.task.nagAlarmSilenced)
        assertNull(loaded.task.advanceOffsetsCsv)
        assertNull(loaded.task.repeatAnchorDay)

        migratedDb.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun repositoryUndoCompleteRestoreDeleteAndNagSilence(): Unit = runBlocking {
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val memDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val noOpSideEffects = object : ReminderSideEffects {
            override suspend fun onTaskRemindersChanged(taskId: Long) = Unit
            override suspend fun onTaskRemovedOrCompleted(taskId: Long, cancelledReminderIds: List<Long>) = Unit
            override suspend fun refreshSurfaces() = Unit
        }
        val repo = TaskRepository(memDb, AppPreferences(context), noOpSideEffects)

        val now = System.currentTimeMillis()
        val futureTarget = now + 3_600_000L
        val taskId = repo.saveTask(
            TaskSaveRequest(
                title = "每周例会",
                rawContent = "每周三开例会",
                categoryId = null,
                links = emptyList(),
                deadlineAtMillis = null,
                singleRemindAtMillis = futureTarget,
                advanceOffsetsMinutes = emptyList(),
                isStrongAlarm = false,
                repeatRule = RepeatRule.WEEKLY,
            ),
        )

        repo.markNagAlarmSilenced(taskId)
        assertTrue(repo.getTaskById(taskId)!!.task.nagAlarmSilenced)

        repo.snoozeTask(taskId, 15)
        assertFalse(repo.getTaskById(taskId)!!.task.nagAlarmSilenced)

        val outcome = repo.completeTask(taskId)
        assertNotNull(outcome)
        val spawnedId = outcome!!.spawnedNextTaskId
        assertNotNull(spawnedId)
        assertEquals(TaskStatus.COMPLETED, repo.getTaskById(taskId)!!.task.status)
        assertEquals(TaskStatus.ACTIVE, repo.getTaskById(spawnedId!!)!!.task.status)

        repo.undoCompleteTask(outcome)
        assertNull(repo.getTaskById(spawnedId))
        assertEquals(TaskStatus.ACTIVE, repo.getTaskById(taskId)!!.task.status)

        val snapshot = repo.getTaskById(taskId)!!
        repo.deleteTask(taskId)
        assertNull(repo.getTaskById(taskId))

        repo.restoreDeletedSnapshot(snapshot)
        val restored = repo.getTaskById(taskId)
        assertNotNull(restored)
        assertEquals("每周例会", restored!!.task.title)
        assertTrue(restored.reminders.isNotEmpty())

        memDb.close()
    }

    companion object {
        private const val TEST_DB = "migration-v1-v2-test.db"
    }
}
