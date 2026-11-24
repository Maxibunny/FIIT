package ru.moodatlas.data

// Схема Room и DAO: записи, справочник тегов и черновик. SQL-запросы фильтруют записи и агрегируют статистику; миграции обновляют схему без сброса таблиц.

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "entries")
/** Строка дневника: уникальный id, дата ISO, текст, тональность, время создания, CSV-теги и имя зашифрованного файла фото. Несколько записей могут иметь одну дату. */
data class Entry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    // ISO-формат yyyy-MM-dd позволяет сравнивать даты лексикографически в SQL и выбирать диапазоны через BETWEEN.
    val day: String, 
    val text: String,
    val tone: Int,
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "''") val tags: String = "",
    // В SQL хранится только имя файла, а не открытые байты фото; само фото шифруется в LocalVault.
    val photoFile: String? = null,
)

@Entity(tableName = "saved_tags")
/** Отдельная запись каталога тегов; эмодзи хранится рядом с нормализованным названием. */
data class SavedTag(
    @PrimaryKey val name: String,
    val emoji: String
)

@Entity(tableName = "drafts")
/** Единственный незавершённый черновик, сохранённый в зашифрованной БД, в том числе ссылка на временный файл фотографии. */
data class DraftRow(
    @PrimaryKey val id: Int = 1,
    val entryId: Long = 0L,
    val day: String,
    val text: String,
    val tone: Int,
    val tags: String,
    val originalPhoto: String? = null,
    val stagedPhoto: String? = null,
    val removePhoto: Boolean = false,
    val manualTone: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
/** Room формирует реализацию интерфейса DAO: все операции чтения, записи, фильтрации и SQL-агрегации находятся здесь. */
interface EntryDao {
    
    @Query("""SELECT * FROM entries
        WHERE (:tone IS NULL OR tone = :tone)
        AND (:tag = '' OR instr(',' || tags || ',', ',' || :tag || ',') > 0)
        AND (:search = '' OR text LIKE '%' || :search || '%')
        ORDER BY day DESC, createdAt DESC, id DESC""")
    
    /** Возвращает реактивный список с применёнными SQL-фильтрами по настроению, тегу и поисковой строке. */
    fun observe(tone: Int?, tag: String, search: String): Flow<List<Entry>>

    @Query("SELECT * FROM saved_tags ORDER BY name COLLATE NOCASE")
    /** Наблюдает за справочником тегов: изменения автоматически обновляют Compose через Flow. */
    fun observeSavedTags(): Flow<List<SavedTag>>

    @Query("SELECT * FROM saved_tags ORDER BY name COLLATE NOCASE")
    /** Однократно читает все сохранённые теги, например перед экспортом или изменением справочника. */
    suspend fun savedTagsOnce(): List<SavedTag>

    @Query("SELECT * FROM drafts WHERE id = 1")
    /** Читает черновик с фиксированным id=1 после разблокировки базы. */
    suspend fun readDraft(): DraftRow?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    /** Заменяет сохранённый черновик актуальным состоянием редактора без создания нескольких черновиков. */
    suspend fun writeDraft(draft: DraftRow)

    @Query("DELETE FROM drafts")
    /** Удаляет состояние незавершённого редактора из базы. */
    suspend fun clearDraft()

    @Query("SELECT COUNT(*) FROM entries WHERE instr(',' || tags || ',', ',' || :name || ',') > 0")
    /** Подсчитывает записи с указанным тегом, проверяя границы CSV-значения. */
    suspend fun tagUsage(name: String): Int

    @Query("DELETE FROM saved_tags WHERE name = :name")
    /** Удаляет выбранное название из справочника; связанные записи обрабатываются отдельно транзакцией репозитория. */
    suspend fun deleteTag(name: String)

    @Query("DELETE FROM saved_tags")
    /** Очищает каталог перед импортом; вызывается внутри транзакции восстановления. */
    suspend fun deleteSavedTags()

    @Query("SELECT tags FROM entries WHERE tags != ''")
    /** Читает CSV-теги существующих записей, чтобы заполнить каталог после обновления старой базы. */
    suspend fun existingTagStrings(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    /** Вставляет набор тегов без ошибки на уже существующем названии. */
    suspend fun insertSavedTags(tags: List<SavedTag>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    /** Вставляет или заменяет эмодзи тега с тем же именем. */
    suspend fun saveTag(tag: SavedTag)

    @Query("SELECT * FROM entries WHERE tags != ''")
    /** Читает записи, у которых есть теги, для их переименования либо удаления из связей. */
    suspend fun taggedEntries(): List<Entry>

    @Query("""SELECT CAST(strftime('%w', day) AS INTEGER) AS weekday, COUNT(*) AS total,
        SUM(CASE WHEN tone = 1 THEN 1 ELSE 0 END) AS positive,
        SUM(CASE WHEN tone = 0 THEN 1 ELSE 0 END) AS neutral,
        SUM(CASE WHEN tone = -1 THEN 1 ELSE 0 END) AS negative
        FROM entries WHERE day BETWEEN :start AND :end GROUP BY strftime('%w', day) ORDER BY weekday""")
    /** SQL группирует записи месяца по дню недели и количеству трёх настроений. */
    fun weekdays(start: String, end: String): Flow<List<WeekdayAggregate>>

    @Query("""SELECT tags FROM entries WHERE day BETWEEN :start AND :end AND tags != ''""")
    /** Получает строки тегов записей только выбранного месяца, а не всей истории. */
    fun monthlyTags(start: String, end: String): Flow<List<String>>

    @Query("""SELECT st.name AS name, st.emoji AS emoji, COUNT(e.id) AS count,
        SUM(CASE WHEN e.tone = 1 THEN 1 ELSE 0 END) AS positive,
        SUM(CASE WHEN e.tone = 0 THEN 1 ELSE 0 END) AS neutral,
        SUM(CASE WHEN e.tone = -1 THEN 1 ELSE 0 END) AS negative
        FROM saved_tags st JOIN entries e ON instr(',' || e.tags || ',', ',' || st.name || ',') > 0
        WHERE e.day BETWEEN :start AND :end GROUP BY st.name ORDER BY count DESC, st.name LIMIT 8""")
    /** SQL группирует настроение по каждому сохранённому тегу за месяц, отдавая готовые количества. */
    fun tagMoodStats(start: String, end: String): Flow<List<TagMoodAggregate>>

    @Query("SELECT * FROM entries ORDER BY day DESC, createdAt DESC, id DESC")
    /** Однократно получает записи для зашифрованного резервного архива. */
    suspend fun allOnce(): List<Entry>

    @Query("SELECT * FROM entries WHERE day = :day ORDER BY createdAt DESC, id DESC")
    /** Реактивно возвращает все записи конкретной даты независимо от фильтров главной страницы. */
    fun observeDay(day: String): Flow<List<Entry>>

    @Query("SELECT COUNT(*) FROM entries WHERE day = :day")
    /** Подсчитывает количество отдельных записей за выбранную календарную дату. */
    suspend fun countDay(day: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    
    /** Создаёт новую строку и возвращает её новый ID; конфликт ID прерывает операцию. */
    suspend fun insertNew(entry: Entry): Long

    @androidx.room.Update
    
    /** Обновляет конкретный существующий ID; результат — число изменённых строк (0 или 1). */
    suspend fun updateExisting(entry: Entry): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    /** Восстанавливает удалённую запись с исходным ID, если этот ID пока свободен. */
    suspend fun restoreDeleted(entry: Entry): Long

    @Query("SELECT * FROM entries WHERE id = :id")
    /** Находит одну запись по уникальному ID для редактирования, удаления или проверки. */
    suspend fun byId(id: Long): Entry?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    /** Вставляет либо заменяет запись; используется в операциях, где замена допустима. */
    suspend fun upsert(entry: Entry): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    /** Пакетная вставка набора записей для тестирования или импорта. */
    suspend fun upsertAll(entries: List<Entry>)

    @Query("DELETE FROM entries WHERE id = :id")
    /** Удаляет запись по ID, не затрагивая другие записи той же даты. */
    suspend fun delete(id: Long)

    @Query("DELETE FROM entries")
    /** Очищает записи при подтверждённом восстановлении архива. */
    suspend fun deleteAll()

    @Query("DELETE FROM entries WHERE tags = 'benchmark' AND text LIKE 'Демонстрационная запись #%'")
    /** Удаляет только помеченные демонстрационные записи, оставляя пользовательские тексты нетронутыми. */
    suspend fun clearBenchmark(): Int

    @Query("""SELECT day, AVG(CAST(tone AS REAL)) AS score, COUNT(*) AS count
        FROM entries WHERE day BETWEEN :start AND :end
        GROUP BY day ORDER BY day""")
    
    /** SQL вычисляет средний показатель тональности и число записей на каждую дату. */
    fun daily(start: String, end: String): Flow<List<DailyAggregate>>

    @Query("""SELECT COUNT(*) AS total,
        COALESCE(SUM(CASE WHEN tone = 1 THEN 1 ELSE 0 END), 0) AS positive,
        COALESCE(SUM(CASE WHEN tone = 0 THEN 1 ELSE 0 END), 0) AS neutral,
        COALESCE(SUM(CASE WHEN tone = -1 THEN 1 ELSE 0 END), 0) AS negative
        FROM entries WHERE day BETWEEN :start AND :end""")
    /** SQL считает общее количество и число негативных, нейтральных и позитивных записей за период. */
    fun totals(start: String, end: String): Flow<MonthTotals>

    @Query("""SELECT COUNT(*) AS entriesCount,
        COUNT(DISTINCT day) AS activeDays,
        COALESCE(AVG(CAST(tone AS REAL)), 0.0) AS averageTone
        FROM entries WHERE day BETWEEN :start AND :end""")
    
    /** SQL возвращает число записей, уникальных активных дат и среднюю оценку настроения за месяц. */
    fun insights(start: String, end: String): Flow<MonthInsights>

    @Query("SELECT COUNT(*) FROM entries")
    /** Возвращает общее число записей, например для проверки после импорта. */
    suspend fun count(): Int
}

@Database(entities = [Entry::class, SavedTag::class, DraftRow::class], version = 4, exportSchema = true)
/** Описывает версию схемы Room и предоставляет DAO; реальное шифрование подключает LocalVault. */
abstract class DiaryDatabase : RoomDatabase() {
    /** Даёт доступ к EntryDao с типизированными запросами к таблицам дневника. */
    abstract fun entries(): EntryDao
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    /** Миграция 1→2: добавляет CSV-теги и путь к фотографии, сохраняя все старые записи. */
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE entries ADD COLUMN tags TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE entries ADD COLUMN photoFile TEXT")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    /** Миграция 2→3: создаёт отдельную таблицу сохраняемых тегов и эмодзи. */
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS `saved_tags` (
            `name` TEXT NOT NULL, `emoji` TEXT NOT NULL, PRIMARY KEY(`name`))""")
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    /** Миграция 3→4: создаёт таблицу зашифрованных черновиков, не меняя прежние записи. */
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS `drafts` (
            `id` INTEGER NOT NULL, `entryId` INTEGER NOT NULL, `day` TEXT NOT NULL,
            `text` TEXT NOT NULL, `tone` INTEGER NOT NULL, `tags` TEXT NOT NULL,
            `originalPhoto` TEXT, `stagedPhoto` TEXT, `removePhoto` INTEGER NOT NULL,
            `manualTone` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL,
            PRIMARY KEY(`id`))""")
    }
}
