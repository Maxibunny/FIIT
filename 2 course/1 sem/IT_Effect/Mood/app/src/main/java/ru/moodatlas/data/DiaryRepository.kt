package ru.moodatlas.data

// Слой данных между ViewModel и зашифрованной Room-базой. Здесь выполняются транзакции, сохранение и редактирование записей, управление тегами, фотографиями и резервными копиями.

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.moodatlas.security.BackupCodec
import ru.moodatlas.security.LocalVault
import java.time.LocalDate
import java.time.YearMonth

/** Объединяет работу Room, SQLCipher и LocalVault; ViewModel обращается сюда вместо прямых SQL-вызовов. */
class DiaryRepository(private val context: Context, private val vault: LocalVault, private val database: DiaryDatabase) {
    val dao = database.entries()
    val savedTags: Flow<List<SavedTag>> = dao.observeSavedTags()

    /** При первом открытии добавляет стандартные и ранее использованные теги; флаг инициализации предотвращает повторное создание удалённых тегов. */
    suspend fun ensureSavedTags() = withContext(Dispatchers.IO) {
        
        val prefs = context.getSharedPreferences("catalog_flags", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("initialized_v2", false)) {
            val existing = dao.savedTagsOnce()
            val legacy = dao.existingTagStrings().flatMap(MoodLogic::tags).distinct()
                .map { SavedTag(it, "🏷️") }
            if (existing.isEmpty()) dao.insertSavedTags(TagCatalog.initial)
            dao.insertSavedTags(legacy)
            check(prefs.edit().putBoolean("initialized_v2", true).commit()) {
                "Не удалось отметить инициализацию тегов"
            }
        }
    }

    /** Проверяет название и эмодзи через TagCatalog, затем сохраняет новый тег отдельно от конкретной записи. */
    suspend fun createTag(name: String, emoji: String): SavedTag = withContext(Dispatchers.IO) {
        val tag = TagCatalog.create(name, emoji)
        dao.saveTag(tag)
        tag
    }
    
    /** В одной транзакции переименовывает каталог и обновляет ссылки на тег во всех связанных записях. */
    suspend fun renameTag(oldName: String, newName: String, emoji: String) = withContext(Dispatchers.IO) {
        val old = TagCatalog.normalizedName(oldName)
        val renamed = TagCatalog.create(newName, emoji)
        require(old.isNotBlank())
        // Транзакция делает взаимосвязанные изменения базы атомарными: при ошибке они откатятся вместе.
        database.withTransaction {
            val names = dao.savedTagsOnce()
            require(names.any { it.name == old }) { "Тег не существует" }
            require(old == renamed.name || names.none { it.name == renamed.name }) { "Такой тег уже существует" }
            if (old != renamed.name) {
                dao.taggedEntries().filter { MoodLogic.tagContains(it.tags, old) }.forEach { entry ->
                    val mapped = MoodLogic.tags(entry.tags).map { if (it == old) renamed.name else it }
                    dao.updateExisting(entry.copy(tags = MoodLogic.tagsCsv(mapped.joinToString(","))))
                }
                dao.deleteTag(old)
            }
            dao.saveTag(renamed)
        }
    }

    /** Удаляет тег из каталога и CSV-полей записей, но сохраняет тексты, ID и фотографии. */
    suspend fun removeTag(name: String) = withContext(Dispatchers.IO) {
        val normalized = TagCatalog.normalizedName(name)
        database.withTransaction {
            dao.taggedEntries().filter { MoodLogic.tagContains(it.tags, normalized) }.forEach { entry ->
                dao.updateExisting(entry.copy(tags = MoodLogic.tagsCsv(
                    MoodLogic.tags(entry.tags).filterNot { it == normalized }.joinToString(","))))
            }
            dao.deleteTag(normalized)
        }
    }

    /** Читает черновик из SQLCipher, при наличии расшифровывает отдельно сохранённый временный JPEG. */
    suspend fun loadDraft(): EntryDraft? = withContext(Dispatchers.IO) {
        dao.readDraft()?.let { row ->
            EntryDraft(id = row.entryId, day = row.day, text = row.text,
                tone = row.tone, tags = row.tags, photoFile = row.originalPhoto,
                photoBytes = vault.readPhoto(row.stagedPhoto), removePhoto = row.removePhoto,
                manualTone = row.manualTone)
        }
    }

    /** Сохраняет текст и выбранную фотографию в зашифрованный черновик; неиспользуемый старый временный файл удаляется. */
    suspend fun persistDraft(draft: EntryDraft) = withContext(Dispatchers.IO) {
        val prior = dao.readDraft()
        val previousFile = prior?.stagedPhoto
        val staged = if (draft.photoBytes == null) null else if (
            previousFile != null && vault.readPhoto(previousFile)?.contentEquals(draft.photoBytes) == true
        ) previousFile else vault.storePhoto(draft.photoBytes)
        try {
            dao.writeDraft(DraftRow(entryId = draft.id, day = draft.day,
                text = draft.text, tone = draft.tone, tags = draft.tags,
                originalPhoto = draft.photoFile, stagedPhoto = staged,
                removePhoto = draft.removePhoto, manualTone = draft.manualTone))
        } catch (ex: Exception) {
            if (staged != previousFile) vault.removePhoto(staged)
            throw ex
        }
        if (staged != previousFile) vault.removePhoto(previousFile)
    }

    /** Удаляет черновик и его временную зашифрованную фотографию, не затрагивая готовые записи. */
    suspend fun discardDraft() = withContext(Dispatchers.IO) {
        val old = dao.readDraft()
        dao.clearDraft()
        vault.removePhoto(old?.stagedPhoto)
    }

    /** Возвращает месячную статистику по тегам напрямую из SQL DAO. */
    fun tagMoodStats(month: YearMonth) = dao.tagMoodStats(month.atDay(1).toString(), month.atEndOfMonth().toString())
    /** Возвращает распределение тональностей по дням недели за месяц. */
    fun weekdayStats(month: YearMonth) = dao.weekdays(month.atDay(1).toString(), month.atEndOfMonth().toString())
    /** Возвращает теги только из записей текущего месяца для сводки. */
    fun topTags(month: YearMonth): Flow<List<String>> = dao.monthlyTags(month.atDay(1).toString(), month.atEndOfMonth().toString())

    /** Закрывает Room/SQLCipher при блокировке дневника, освобождая соединение с базой. */
    fun close() = database.close()
    /** Передаёт строку поиска и выбранные фильтры в SQL и возвращает Flow списка. */
    fun entries(search: String, tone: Int?, tag: String): Flow<List<Entry>> =
        dao.observe(tone, tag.trim().lowercase(), MoodLogic.safeSearch(search))
    /** Наблюдает записи указанного дня с сохранением отдельных ID. */
    fun entriesForDay(day: String): Flow<List<Entry>> = dao.observeDay(day)
    /** Запрашивает агрегированную статистику выбранного месяца. */
    fun insights(month: YearMonth): Flow<MonthInsights> = dao.insights(month.atDay(1).toString(), month.atEndOfMonth().toString())
    /** Определяет понедельник недели и получает SQL-агрегаты для семи дней. */
    fun aggregateWeek(day: LocalDate): Flow<List<DailyAggregate>> {
        val monday = MoodLogic.startOfWeek(day)
        return dao.daily(monday.toString(), monday.plusDays(6).toString())
    }
    /** Запрашивает данные календаря и диаграммы за полный месяц. */
    fun aggregateMonth(month: YearMonth) = dao.daily(month.atDay(1).toString(), month.atEndOfMonth().toString())
    /** Запрашивает численность каждой тональности в выбранном месяце. */
    fun monthTotals(month: YearMonth) = dao.totals(month.atDay(1).toString(), month.atEndOfMonth().toString())
    /** Загружает конкретную запись по ID вне главного потока. */
    suspend fun get(id: Long) = withContext(Dispatchers.IO) { dao.byId(id) }
    /** Подсчитывает все записи вне главного потока. */
    suspend fun count() = withContext(Dispatchers.IO) { dao.count() }

    /** Валидирует запись; ID=0 вставляет новую, ненулевой ID обновляет существующую; сначала сохраняет фото и базу, затем очищает черновик. */
    suspend fun save(draft: EntryDraft): Long = withContext(Dispatchers.IO) {
        val text = MoodLogic.clampText(draft.text)
        require(text.isNotBlank()) { "Введите текст записи" }
        require(MoodLogic.validTone(draft.tone)) { "Неверная тональность" }

        // Дата не является уникальным ключом. Нулевой ID означает добавление новой записи, а ненулевой — изменение уже существующей.
        val old = if (draft.id == 0L) null else
            requireNotNull(dao.byId(draft.id)) { "Запись больше не существует. Обновите список." }
        var photo = old?.photoFile
        if (draft.removePhoto) photo = null
        var newlyEncryptedPhoto: String? = null
        try {
            if (draft.photoBytes != null) {
                newlyEncryptedPhoto = vault.storePhoto(draft.photoBytes)
                photo = newlyEncryptedPhoto
            }
            val new = Entry(draft.id, draft.day, text, draft.tone,
                createdAt = old?.createdAt ?: System.currentTimeMillis(),
                tags = MoodLogic.tagsCsv(draft.tags), photoFile = photo)
            val id = if (draft.id == 0L) dao.insertNew(new) else {
                check(dao.updateExisting(new) == 1) { "Запись была удалена. Повторите операцию." }
                draft.id
            }

            if (old?.photoFile != null && old.photoFile != photo)
                runCatching { vault.removePhoto(old.photoFile) }
            // Запись уже сохранена. Ошибка удаления черновика не должна превращаться в ложное сообщение об ошибке сохранения.
            runCatching { discardDraft() }
            id
        } catch (e: Exception) {
            
            vault.removePhoto(newlyEncryptedPhoto)
            throw e
        }
    }
    
    /** Удаляет строку, но пока не стирает фото: оно потребуется, если пользователь нажмёт «Отменить». */
    suspend fun delete(id: Long): Entry? = withContext(Dispatchers.IO) {
        val old = dao.byId(id)
        dao.delete(id)
        
        old
    }
    
    /** Восстанавливает удалённую строку с её прежним ID. */
    suspend fun undoDelete(old: Entry) = withContext(Dispatchers.IO) {
        check(dao.restoreDeleted(old) != -1L) { "Не удалось восстановить запись: ID уже существует" }
    }
    
    /** Если отмена удаления не произошла, удаляет оставшийся без записи зашифрованный файл фото. */
    suspend fun finalizeDelete(old: Entry) = withContext(Dispatchers.IO) {
        if (dao.byId(old.id) == null) vault.removePhoto(old.photoFile)
    }
    /** Считывает и расшифровывает фото через LocalVault в фоновом IO-контексте. */
    suspend fun readPhoto(name: String?) = withContext(Dispatchers.IO) { vault.readPhoto(name) }

    /** Создаёт 1000 синтетических записей и измеряет вставку и SQL-агрегацию в миллисекундах на текущем устройстве. */
    suspend fun benchmarkThousand(): Pair<Long, Long> = withContext(Dispatchers.IO) {
        val base = LocalDate.now().minusDays(999)
        val sample = (0 until 1000).map { i ->
            Entry(day = base.plusDays(i.toLong()).toString(), text = "Демонстрационная запись #$i",
                tone = i % 3 - 1, tags = "benchmark", createdAt = System.currentTimeMillis() + i)
        }
        val t0 = System.nanoTime()
        database.withTransaction {
            dao.clearBenchmark()
            dao.insertSavedTags(listOf(SavedTag("benchmark", "🧪")))
            dao.upsertAll(sample)
        }
        val insertMs = (System.nanoTime() - t0) / 1_000_000
        val t1 = System.nanoTime()
        val now = YearMonth.now()
        dao.daily(now.atDay(1).toString(), now.atEndOfMonth().toString()).first()
        val queryMs = (System.nanoTime() - t1) / 1_000_000
        insertMs to queryMs
    }

    /** Очищает только демонстрационные записи для теста скорости. */
    suspend fun clearBenchmark(): Int = withContext(Dispatchers.IO) { dao.clearBenchmark() }

    /** Сериализует даты, тексты, оценки, теги и фото в JSON и шифрует весь архив перед сохранением через системный URI. */
    suspend fun export(uri: Uri, phrase: CharArray): Int = withContext(Dispatchers.IO) {
        val records = dao.allOnce()
        val json = JSONObject().apply { put("format", 2) }
        val tagArray = JSONArray()
        dao.savedTagsOnce().forEach { tag ->
            tagArray.put(JSONObject().apply { put("name", tag.name); put("emoji", tag.emoji) })
        }
        json.put("savedTags", tagArray)
        val array = JSONArray()
        records.forEach { item ->
            array.put(JSONObject().apply {
                put("day", item.day); put("text", item.text); put("tone", item.tone)
                put("tags", item.tags); put("createdAt", item.createdAt)
                val photo = vault.readPhoto(item.photoFile)
                put("photo", if (photo == null) JSONObject.NULL else Base64.encodeToString(photo, Base64.NO_WRAP))
            })
        }
        json.put("entries", array)
        // Системному файловому диалогу передаются уже зашифрованные байты, а не открытый JSON дневника.
        val encrypted = BackupCodec.encrypt(json.toString().toByteArray(Charsets.UTF_8), phrase)
        requireNotNull(context.contentResolver.openOutputStream(uri, "w")) { "Нельзя открыть файл" }
            .use { it.write(encrypted) }
        records.size
    }

    /** Считывает зашифрованный файл, расшифровывает и проверяет поля, затем транзакционно заменяет записи и каталог тегов. */
    suspend fun import(uri: Uri, phrase: CharArray): Int = withContext(Dispatchers.IO) {
        val raw = requireNotNull(context.contentResolver.openInputStream(uri)) { "Не открыть файл" }
            .use { stream ->
                val data = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                while (true) {
                    val n = stream.read(chunk)
                    if (n < 0) break
                    require(data.size() + n <= 64 * 1024 * 1024 + 1024) { "Файл больше 64 МБ" }
                    data.write(chunk, 0, n)
                }
                data.toByteArray()
            }
        val json = JSONObject(String(BackupCodec.decrypt(raw, phrase), Charsets.UTF_8))
        val format = json.getInt("format")
        require(format == 1 || format == 2) { "Неподдерживаемая версия архива" }
        val importedTags = if (format == 2) {
            val array = json.getJSONArray("savedTags")
            require(array.length() <= 2000) { "Слишком много тегов" }
            (0 until array.length()).map { i ->
                val item = array.getJSONObject(i)
                val name = TagCatalog.normalizedName(item.getString("name"))
                require(name.isNotEmpty() && !name.contains(',') && !name.contains(';') && !name.contains('#'))
                SavedTag(name, item.getString("emoji").take(16))
            }
        } else emptyList()
        val items = json.getJSONArray("entries")
        require(items.length() <= 20_000) { "Слишком много записей" }
        val restored = mutableListOf<Entry>()
        val writtenPhotos = mutableListOf<String>()
        try {
            
            /** Временное представление одной проверенной записи архива перед заменой текущих данных. */
            data class Validated(val day: String, val text: String, val tone: Int, val tags: String, val timestamp: Long, val photo: ByteArray?)
            // Сначала проверяем ВСЕ элементы архива. До успешной проверки текущая база не очищается.
            val validated = (0 until items.length()).map { i ->
                val v = items.getJSONObject(i)
                val day = LocalDate.parse(v.getString("day")).toString()
                val text = MoodLogic.clampText(v.getString("text"))
                require(text.isNotBlank()) { "Пустая запись в архиве" }
                val tone = v.getInt("tone"); require(MoodLogic.validTone(tone))
                val photo = if (v.isNull("photo")) null else Base64.decode(v.getString("photo"), Base64.NO_WRAP)
                require(photo == null || photo.size <= 5 * 1024 * 1024) { "Фото больше 5 МБ" }
                Validated(day, text, tone, MoodLogic.tagsCsv(v.getString("tags")), v.getLong("createdAt"), photo)
            }
            validated.forEach { v ->
                val filename = v.photo?.let { vault.storePhoto(it).also(writtenPhotos::add) }
                restored += Entry(day = v.day, text = v.text, tone = v.tone, tags = v.tags,
                    createdAt = v.timestamp, photoFile = filename)
            }
            val previous = dao.allOnce()
            val previousDraft = dao.readDraft()
            database.withTransaction {
                dao.deleteAll()
                dao.deleteSavedTags()
                dao.clearDraft()
                dao.upsertAll(restored)
                dao.insertSavedTags(importedTags + restored.flatMap { MoodLogic.tags(it.tags) }.distinct()
                    .map { SavedTag(it, "🏷️") })
            }
            previous.forEach { vault.removePhoto(it.photoFile) }
            vault.removePhoto(previousDraft?.stagedPhoto)
        } catch (e: Exception) {
            writtenPhotos.forEach(vault::removePhoto)
            throw e
        }
        restored.size
    }
}

/** Временное состояние редактора: ID, текст, настроение, теги, исходное/новое фото и отметка ручной оценки. */
data class EntryDraft(
    val id: Long = 0L,
    val day: String = LocalDate.now().toString(),
    val text: String = "",
    val tone: Int = 0,
    val tags: String = "",
    val photoFile: String? = null,
    val photoBytes: ByteArray? = null,
    val removePhoto: Boolean = false,
    val manualTone: Boolean = false
)
