package ru.moodatlas

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import ru.moodatlas.data.DiaryDatabase
import ru.moodatlas.data.Entry

/** DB regression: different rows of one date must never overwrite each other. */
@RunWith(AndroidJUnit4::class)
class MultipleEntriesDayTest {
    @Test fun addTwoEntriesEditOneWithoutTouchingOther() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DiaryDatabase::class.java).build()
        try {
            val dao = db.entries()
            val date = "2026-10-20"
            val first = dao.insertNew(Entry(day = date, text = "Morning in Russian", tone = 1, createdAt = 100L))
            val second = dao.insertNew(Entry(day = date, text = "Вторая запись вечером", tone = -1, createdAt = 200L))
            assertNotEquals(first, second)
            assertEquals(2, dao.countDay(date))
            assertEquals(listOf(second, first), dao.observeDay(date).first().map { it.id })
            val previous = dao.byId(first)!!
            assertEquals(1, dao.updateExisting(previous.copy(text = "Изменено только утро", tone = 0)))
            assertEquals("Изменено только утро", dao.byId(first)?.text)
            assertEquals("Вторая запись вечером", dao.byId(second)?.text)
            val aggregates = dao.daily(date, date).first().single()
            assertEquals(2, aggregates.count)
            assertEquals(-0.5, aggregates.score, 0.0001)
            val summary = dao.insights(java.time.YearMonth.of(2026, 10)).first()
            assertEquals(2, summary.entriesCount)
            assertEquals(1, summary.activeDays)
            assertEquals(-0.5, summary.averageTone, 0.0001)
        } finally { db.close() }
    }

    @Test fun editingDeletedIdCannotSilentlyCreateAnotherEntry() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DiaryDatabase::class.java).build()
        try {
            val dao = db.entries()
            val item = Entry(id = 999, day = "2026-10-20", text = "Уже удалено", tone = 1)
            assertEquals(0, dao.updateExisting(item))
            assertEquals(0, dao.countDay("2026-10-20"))
        } finally { db.close() }
    }
}
