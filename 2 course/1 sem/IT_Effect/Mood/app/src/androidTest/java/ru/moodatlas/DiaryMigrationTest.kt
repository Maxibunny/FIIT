package ru.moodatlas

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import ru.moodatlas.data.DiaryDatabase
import ru.moodatlas.data.MIGRATION_1_2
import ru.moodatlas.data.MIGRATION_2_3
import ru.moodatlas.data.MIGRATION_3_4

/** SQLite v1 file -> actual Room v3 open. Validates that existing content survived. */
@RunWith(AndroidJUnit4::class)
class DiaryMigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "migration-instrumented.db"
    @After fun clean() { context.deleteDatabase(name) }

    @Test fun preservesVersionOneEntry() = runBlocking {
        context.deleteDatabase(name)
        val sqlite = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)
        sqlite.execSQL("""CREATE TABLE IF NOT EXISTS entries (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            day TEXT NOT NULL, text TEXT NOT NULL, tone INTEGER NOT NULL, createdAt INTEGER NOT NULL)""")
        sqlite.execSQL("INSERT INTO entries(day,text,tone,createdAt) VALUES ('2026-10-20','Проверка миграции',1,42)")
        sqlite.version = 1
        sqlite.close()
        val upgraded = Room.databaseBuilder(context, DiaryDatabase::class.java, name)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build()
        try {
            val entries = upgraded.entries().allOnce()
            assertEquals(1, entries.size)
            assertEquals("Проверка миграции", entries.single().text)
            assertEquals("", entries.single().tags)
            assertNull(entries.single().photoFile)
            assertNull(upgraded.entries().readDraft())
            // New table must also exist after upgrading the old database.
            assertEquals(0, upgraded.entries().savedTagsOnce().size)
        } finally { upgraded.close() }
    }

    @Test fun preservesVersionTwoEntryAndCreatesTagTable() = runBlocking {
        context.deleteDatabase(name)
        val sqlite = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)
        sqlite.execSQL("""CREATE TABLE IF NOT EXISTS entries (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            day TEXT NOT NULL, text TEXT NOT NULL, tone INTEGER NOT NULL,
            createdAt INTEGER NOT NULL, tags TEXT NOT NULL DEFAULT '', photoFile TEXT)""")
        sqlite.execSQL("INSERT INTO entries(day,text,tone,createdAt,tags) VALUES ('2026-10-20','An English note',0,42,'work')")
        sqlite.version = 2
        sqlite.close()
        val upgraded = Room.databaseBuilder(context, DiaryDatabase::class.java, name)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build()
        try {
            assertEquals("An English note", upgraded.entries().allOnce().single().text)
            assertEquals("work", upgraded.entries().allOnce().single().tags)
            upgraded.entries().saveTag(ru.moodatlas.data.SavedTag("work", "💼"))
            assertEquals("💼", upgraded.entries().savedTagsOnce().single().emoji)
        } finally { upgraded.close() }
    }
}
