package ru.moodatlas

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import ru.moodatlas.data.*
import java.io.File

/** Runs on Android. Verifies actual encrypted SQLCipher pages, not just an in-memory Room mock. */
@RunWith(AndroidJUnit4::class)
class EncryptedDiaryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dbName = "encrypted-diary-test.db"
    @After fun cleanup() { context.deleteDatabase(dbName) }

    @Test fun ciphertextOnDiskAndEntriesSurviveClose() = runBlocking {
        System.loadLibrary("sqlcipher")
        context.deleteDatabase(dbName)
        val key = ByteArray(32) { i -> (i + 7).toByte() }
        fun database() = Room.databaseBuilder(context, DiaryDatabase::class.java, dbName)
            .openHelperFactory(SupportOpenHelperFactory(key.copyOf()))
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build()
        database().also { db ->
            db.entries().insertNew(Entry(day = "2026-10-21", text = "секретная запись", tone = 1))
            db.entries().writeDraft(DraftRow(day = "2026-10-21", text = "черновик", tone = 0, tags = ""))
            db.close()
        }
        val raw = File(context.getDatabasePath(dbName).absolutePath).readBytes()
        assertFalse(raw.take(16).toByteArray().contentEquals("SQLite format 3\u0000".toByteArray()))
        assertFalse(raw.toString(Charsets.ISO_8859_1).contains("секретная запись"))
        database().also { db ->
            assertEquals("секретная запись", db.entries().allOnce().single().text)
            assertEquals("черновик", db.entries().readDraft()?.text)
            db.close()
        }
    }

    @Test fun secondEntryOnSameDayDoesNotReplaceFirst() = runBlocking {
        System.loadLibrary("sqlcipher")
        context.deleteDatabase(dbName)
        val key = ByteArray(32) { (it + 13).toByte() }
        val db = Room.databaseBuilder(context, DiaryDatabase::class.java, dbName)
            .openHelperFactory(SupportOpenHelperFactory(key.copyOf())).build()
        try {
            val id1 = db.entries().insertNew(Entry(day = "2026-10-21", text = "первый", tone = -1))
            val id2 = db.entries().insertNew(Entry(day = "2026-10-21", text = "второй", tone = 1))
            assertNotEquals(id1, id2)
            db.entries().updateExisting(requireNotNull(db.entries().byId(id1)).copy(text = "исправлен"))
            assertEquals("второй", db.entries().byId(id2)?.text)
        } finally { db.close() }
    }
    @Test fun encryptedVersionThreeMigratesWithEntriesAndTagsIntact() = runBlocking {
        System.loadLibrary("sqlcipher")
        context.deleteDatabase(dbName)
        val key = ByteArray(32) { (it + 21).toByte() }
        val factory = SupportOpenHelperFactory(key.copyOf())
        val configuration = androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(3) {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL("""CREATE TABLE entries (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        day TEXT NOT NULL, text TEXT NOT NULL, tone INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL, tags TEXT NOT NULL DEFAULT '', photoFile TEXT)""")
                    db.execSQL("""CREATE TABLE saved_tags (name TEXT NOT NULL, emoji TEXT NOT NULL, PRIMARY KEY(name))""")
                    db.execSQL("""INSERT INTO entries(day,text,tone,createdAt,tags)
                        VALUES ('2026-10-21','Строка до миграции',1,99,'семья')""")
                    db.execSQL("INSERT INTO saved_tags(name,emoji) VALUES ('семья','❤️')")
                }
                override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build()
        factory.create(configuration).also { helper ->
            helper.writableDatabase.query("SELECT COUNT(*) FROM entries").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }
            helper.close()
        }
        val migrated = Room.databaseBuilder(context, DiaryDatabase::class.java, dbName)
            .openHelperFactory(SupportOpenHelperFactory(key.copyOf()))
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build()
        try {
            assertEquals("Строка до миграции", migrated.entries().allOnce().single().text)
            assertEquals("семья", migrated.entries().allOnce().single().tags)
            assertEquals("❤️", migrated.entries().savedTagsOnce().single().emoji)
            assertNull(migrated.entries().readDraft())
        } finally { migrated.close() }
    }
}
