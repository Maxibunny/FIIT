package ru.moodatlas.ui

// Посредник между Compose-экранами и слоями данных/ИИ: авторизация, навигация, фильтры, черновик, фоновое сохранение, анализ и сообщения об ошибках.

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.moodatlas.data.*
import ru.moodatlas.ml.RussianMoodModel
import ru.moodatlas.ml.ModelEvaluation
import ru.moodatlas.security.LocalVault
import ru.moodatlas.security.PinGate
import ru.moodatlas.security.PinPolicy
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalCoroutinesApi::class)
/** Центральная логика экранов: состояния, навигация, шифрованный репозиторий, модель, корутины, черновик, вход и выход. */
class DiaryViewModel(app: Application, private val handle: SavedStateHandle) : AndroidViewModel(app) {
    private val repo = MutableStateFlow<DiaryRepository?>(null)
    private val pinGate = PinGate(app)
    val pinConfigured = MutableStateFlow(pinGate.isConfigured())
    val legacySetupRequired = pinGate.existingDiaryNeedsMigration()
    val legacySetupApproved = MutableStateFlow(false)
    val pinBusy = MutableStateFlow(false)
    val pinFeedback = MutableStateFlow<String?>(null)

    /** Отмечает успешное подтверждение системного PIN перед регистрацией PIN приложения в старом дневнике. */
    fun approveLegacySetup() { legacySetupApproved.value = true; pinFeedback.value = null }

    /** Проверяет новый PIN и повтор, создаёт защиту, затем открывает дневник только если приложение остаётся на переднем плане. */
    fun createLocalPin(pin: String, confirmation: String) {
        if (pinBusy.value || loading.value || pinConfigured.value) return
        if (legacySetupRequired && !legacySetupApproved.value) {
            pinFeedback.value = "Подтвердите прежнюю системную блокировку перед настройкой PIN"
            return
        }
        if (!PinPolicy.valid(pin)) {
            pinFeedback.value = "Введите ровно 6 цифр"
            return
        }
        if (pin != confirmation) {
            pinFeedback.value = "PIN-коды не совпадают"
            return
        }
        pinBusy.value = true
        val epoch = authenticationEpoch
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { pinGate.enroll(pin) }
                pinConfigured.value = true
                pinFeedback.value = null
                
                if (epoch == authenticationEpoch) unlock()
            } catch (e: Exception) { pinFeedback.value = e.message ?: "Не удалось настроить PIN" }
            finally { pinBusy.value = false }
        }
    }

    /** Проверяет PIN в фоновом контексте; поздний результат входа не должен разблокировать приложение после ухода в фон. */
    fun signInWithPin(pin: String) {
        if (pinBusy.value || loading.value || authorized.value || !pinConfigured.value) return
        if (!PinPolicy.valid(pin)) { pinFeedback.value = "PIN должен содержать 6 цифр"; return }
        pinBusy.value = true
        val epoch = authenticationEpoch
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { pinGate.verify(pin) }
                if (result.accepted) {
                    pinFeedback.value = null
                    
                    if (epoch == authenticationEpoch) unlock()
                } else {
                    pinFeedback.value = if (result.waitSeconds > 0)
                        "Слишком много попыток. Подождите ${result.waitSeconds} сек."
                    else "Неверный PIN. Осталось попыток: ${result.attemptsLeft}"
                }
            } catch (e: Exception) { pinFeedback.value = e.message ?: "Не удалось проверить PIN" }
            finally { pinBusy.value = false }
        }
    }

    /** Проверяет старый PIN и совпадение нового с повтором; смена PIN не меняет пароль SQLCipher. */
    fun changeLocalPin(oldPin: String, newPin: String, repeated: String) {
        if (pinBusy.value || !authorized.value) return
        if (!PinPolicy.valid(newPin) || newPin != repeated) {
            pinFeedback.value = "Новый PIN: 6 цифр, оба ввода должны совпадать"
            return
        }
        pinBusy.value = true
        viewModelScope.launch {
            try {
                val check = withContext(Dispatchers.IO) { pinGate.change(oldPin, newPin) }
                if (check.accepted) { pinFeedback.value = null; message.value = "PIN изменён" }
                else pinFeedback.value = if (check.waitSeconds > 0)
                    "Подождите ${check.waitSeconds} сек." else "Неверный текущий PIN"
            } catch (e: Exception) { pinFeedback.value = e.message ?: "Не удалось изменить PIN" }
            finally { pinBusy.value = false }
        }
    }
    val authorized = MutableStateFlow(false)
    val loading = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    val message = MutableStateFlow<String?>(null)
    val page = handle.getStateFlow("page", "home")
    val search = handle.getStateFlow("search", "")
    val tagFilter = handle.getStateFlow("tag_filter", "")
    val toneFilter = handle.getStateFlow("tone_filter", 99)
    val monthOffset = handle.getStateFlow("month_offset", 0)
    val selectedDay = handle.getStateFlow("selected_day", LocalDate.now().toString())
    private val editorReturnPage = handle.getStateFlow("edit_return", "home")
    val draft = MutableStateFlow(EntryDraft(
        id = handle["edit_id"] ?: 0L,
        day = handle["edit_day"] ?: LocalDate.now().toString(),
        text = "",
        tags = "",
        tone = 0,
        manualTone = false))
    val savedTags = repo.flatMapLatest { it?.savedTags ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val modelEngine = MutableStateFlow<String?>(null)
    val inferenceTime = MutableStateFlow<Double?>(null)
    val classifying = MutableStateFlow(false)
    val selfTestRunning = MutableStateFlow(false)
    val selfTestReport = MutableStateFlow<ModelEvaluation.Report?>(null)
    
    /** Запускает локальный набор из 60 примеров и показывает количество операций ONNX/резерва и среднее время. */
    fun evaluateModel() {
        if (selfTestRunning.value || !authorized.value) return
        selfTestRunning.value = true
        viewModelScope.launch {
            try {
                val report = ModelEvaluation.run(getApplication(), model)
                if (authorized.value) selfTestReport.value = report
            } catch (e: Exception) { error.value = "Тест модели: ${e.message}" }
            finally { selfTestRunning.value = false }
        }
    }
    val deleted = MutableSharedFlow<Entry>(extraBufferCapacity = 2)
    val model: RussianMoodModel by lazy { RussianMoodModel(getApplication()) }
    private var classificationJob: Job? = null
    private var draftPersistenceJob: Job? = null
    val hasSavedDraft = MutableStateFlow(false)
    val screenError = MutableStateFlow<String?>(null)
    val screenLoading = MutableStateFlow(true)
    
    private var authenticationEpoch = 0L
    
    private val databaseJobs = java.util.concurrent.ConcurrentHashMap.newKeySet<Job>()
    
    /** Учитывает активные задания доступа к базе, чтобы при блокировке дождаться их завершения. */
    private fun trackDatabaseWork(job: Job) {
        databaseJobs.add(job)
        job.invokeOnCompletion { databaseJobs.remove(job) }
    }

    val displayedMonth get() = YearMonth.now().plusMonths(monthOffset.value.toLong())
    /** Переключает выбранный экран и обновляет состояние навигации. */
    fun setPage(next: String) {
        if (page.value == "edit" && next != "edit" && authorized.value && !loading.value) queueDraftAutosave()
        handle["page"] = next
    }
    /** Ограничивает смещение календаря и меняет отображаемый месяц. */
    fun changeMonth(offset: Int) { handle["month_offset"] = (monthOffset.value + offset).coerceIn(-60, 12) }
    /** Сохраняет строку поиска для реактивной SQL-фильтрации. */
    fun setSearch(value: String) { handle["search"] = value }
    /** Нормализует выбранный тег и передаёт его в запрос списка. */
    fun setTagFilter(value: String) { handle["tag_filter"] = value.trim().lowercase() }
    /** Устанавливает фильтр по числовой тональности. */
    fun setToneFilter(value: Int) { handle["tone_filter"] = value }
    
    /** Определяет логичный предыдущий экран, например из редактора обратно к дню либо списку. */
    fun back() {
        if (loading.value) return
        when (page.value) {
            "edit" -> setPage(editorReturnPage.value)
            "day" -> setPage("calendar")
            else -> setPage("home")
        }
    }
    
    /** Открывает существующие записи дня, а не автоматически запускает создание новой. */
    fun openDay(day: String) {
        val canonical = runCatching { LocalDate.parse(day).toString() }.getOrNull() ?: return
        handle["selected_day"] = canonical
        setPage("day")
    }
    /** Открывает редактор и сохраняет, куда возвращаться после сохранения. */
    private fun openEditor(returnTo: String) {
        handle["edit_return"] = if (returnTo == "day") "day" else "home"
        setPage("edit")
    }

    /** Явно блокирует дневник без удаления данных пользователя. */
    fun signOut() {
        if (loading.value) { message.value = "Дождитесь окончания операции"; return }
        lock()
    }

    val entries = combine(repo, search, tagFilter, toneFilter) { r, q, tag, tone ->
        Filter(r, q, tag, tone)
    }.flatMapLatest { f ->
        f.r?.entries(f.query, f.tone.takeUnless { it == 99 }, f.tag) ?: flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dayEntries = combine(repo, selectedDay) { r, day -> r to day }
        .flatMapLatest { (r, day) -> r?.entriesForDay(day) ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val previousTotals = combine(repo, monthOffset) { r, offset -> r to YearMonth.now().plusMonths(offset.toLong() - 1) }
        .flatMapLatest { (r, m) -> r?.monthTotals(m) ?: flowOf(MonthTotals(0, 0, 0, 0)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MonthTotals(0, 0, 0, 0))
    val weekday = combine(repo, monthOffset) { r, offset -> r to YearMonth.now().plusMonths(offset.toLong()) }
        .flatMapLatest { (r, m) -> r?.weekdayStats(m) ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val tagMoods = combine(repo, monthOffset) { r, offset -> r to YearMonth.now().plusMonths(offset.toLong()) }
        .flatMapLatest { (r, m) -> r?.tagMoodStats(m) ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val mostUsedTags = combine(repo, monthOffset) { r, offset -> r to YearMonth.now().plusMonths(offset.toLong()) }
        .flatMapLatest { (r, m) -> r?.topTags(m) ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val insights = combine(repo, monthOffset) { r, offset -> r to YearMonth.now().plusMonths(offset.toLong()) }
        .flatMapLatest { (r, m) -> r?.insights(m) ?: flowOf(MonthInsights(0, 0, 0.0)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MonthInsights(0, 0, 0.0))
    val week = repo.flatMapLatest { it?.aggregateWeek(LocalDate.now()) ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val month = combine(repo, monthOffset) { r, offset -> r to YearMonth.now().plusMonths(offset.toLong()) }
        .flatMapLatest { (r, m) -> r?.aggregateMonth(m) ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val totals = combine(repo, monthOffset) { r, offset -> r to YearMonth.now().plusMonths(offset.toLong()) }
        .flatMapLatest { (r, m) -> r?.monthTotals(m) ?: flowOf(MonthTotals(0, 0, 0, 0)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MonthTotals(0, 0, 0, 0))

    /** Составное состояние текущего репозитория и фильтров для реактивных запросов Flow. */
    private data class Filter(val r: DiaryRepository?, val query: String, val tag: String, val tone: Int)

    /** После подтверждённой авторизации открывает SQLCipher, восстанавливает черновик и подключает наблюдения за базой. */
    fun unlock() {
        if (!pinConfigured.value || authorized.value || loading.value) return
        loading.value = true
        val epoch = ++authenticationEpoch
        viewModelScope.launch {
            try {
                val r = withContext(Dispatchers.IO) {
                    val v = LocalVault(getApplication())
                    val db = v.openDatabase()
                    try {
                        
                        db.entries().count()
                        DiaryRepository(getApplication(), v, db).also { it.ensureSavedTags() }
                    } catch (e: Exception) {
                        db.close()
                        throw e
                    }
                }

                if (epoch != authenticationEpoch) {
                    withContext(Dispatchers.IO) { r.close() }
                    return@launch
                }
                val restored = withContext(Dispatchers.IO) { r.loadDraft() }
                if (restored != null) {
                    draft.value = restored
                    hasSavedDraft.value = true
                } else hasSavedDraft.value = false
                repo.value = r
                if (page.value == "edit" && restored == null) handle["page"] = "home"
                screenLoading.value = false
                screenError.value = null
                error.value = null
                authorized.value = true
            } catch (e: Exception) {
                screenLoading.value = false
                screenError.value = e.message ?: "Не удалось открыть защищённую базу"
                error.value = screenError.value
            }
            finally { if (epoch == authenticationEpoch) loading.value = false }
        }
    }
    /** Скрывает данные и закрывает доступ к SQLCipher, предварительно завершая важные фоновые записи. */
    fun lock() {

        authenticationEpoch++
        val wasLoading = loading.value
        loading.value = false
        authorized.value = false
        pinFeedback.value = null
        val old = repo.value
        repo.value = null
        // Отменяем анализ прежней версии текста, чтобы медленный ответ модели не переписал свежий пользовательский ввод.
        classificationJob?.cancel()
        val unsavedWork = draftPersistenceJob?.isActive == true
        draftPersistenceJob?.cancel()
        val pendingDraft = if (!wasLoading && (page.value == "edit" || unsavedWork) &&
            (draft.value.text.isNotBlank() || draft.value.photoBytes != null || draft.value.id != 0L)) draft.value else null
        draft.value = EntryDraft()
        if (old != null) {
            val operations = databaseJobs.toList()
            viewModelScope.launch(Dispatchers.IO) {
                operations.forEach { it.join() }
                if (pendingDraft != null) {
                    try { old.persistDraft(pendingDraft) } catch (_: Exception) {  }
                }
                old.close()
            }
        }
    }

    /** Обновляет состояние редактора и планирует сохранение несохранённых изменений. */
    private fun setDraft(value: EntryDraft) {
        draft.value = value
        handle["edit_id"] = value.id
        handle["edit_day"] = value.day
        
        if (authorized.value && page.value == "edit") queueDraftAutosave()    }
    
    /** С задержкой 450 мс сохраняет текст/состояние черновика в SQLCipher; при блокировке выполняется дополнительная синхронизация. */
    private fun queueDraftAutosave() {
        draftPersistenceJob?.cancel()
        val r = repo.value ?: return
        draftPersistenceJob = viewModelScope.launch {
            delay(450)
            try {
                r.persistDraft(draft.value)
                hasSavedDraft.value = true
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { screenError.value = "Черновик не сохранён: ${e.message}" }
        }
        draftPersistenceJob?.let(::trackDatabaseWork)
    }

    /** Возвращает пользователя к существующему зашифрованному черновику. */
    fun resumeDraft() {
        if (authorized.value && hasSavedDraft.value) openEditor("home")
    }

    /** Удаляет незавершённый черновик и его временное фото по запросу пользователя. */
    fun discardSavedDraft() {
        val r = repo.value ?: return
        val task = viewModelScope.launch {
            try {
                // Перед финальной записью завершаем отложенное сохранение черновика, чтобы операции не пересекались.
                draftPersistenceJob?.cancelAndJoin()
                r.discardDraft()
                hasSavedDraft.value = false
                draft.value = EntryDraft()
                message.value = "Черновик удалён"
            } catch (e: Exception) { screenError.value = e.message }
        }
        trackDatabaseWork(task)
    }

    /** Передаёт переименование тега и всех связей в транзакцию репозитория. */
    fun renameSavedTag(old: String, fresh: String, emoji: String) {
        val r = repo.value ?: return
        trackDatabaseWork(viewModelScope.launch {
            try { r.renameTag(old, fresh, emoji); message.value = "Тег обновлён" }
            catch (e: Exception) { error.value = e.message }
        })
    }
    
    /** Удаляет каталогизированный тег из справочника и записей без удаления самих записей. */
    fun deleteSavedTag(name: String) {
        val r = repo.value ?: return
        trackDatabaseWork(viewModelScope.launch {
            try { r.removeTag(name); message.value = "Тег удалён из каталога и записей" }
            catch (e: Exception) { error.value = e.message }
        })
    }

    /** Создаёт черновик с новым ID=0 для выбранной даты, не перезаписывая другие записи дня. */
    fun newEntry(date: String = LocalDate.now().toString(), fromDay: Boolean = false) {
        if (!authorized.value || loading.value) return
        val canonical = runCatching { LocalDate.parse(date).toString() }.getOrNull() ?: return
        if (hasSavedDraft.value) {
            message.value = "Сначала завершите или удалите существующий черновик"
            resumeDraft()
            return
        }
        setDraft(EntryDraft(day = canonical))
        inferenceTime.value = null
        modelEngine.value = null
        openEditor(if (fromDay) "day" else "home")
        queueDraftAutosave()
    }
    
    /** Находит одну существующую запись по ID и заполняет редактор её значениями. */
    fun editEntry(id: Long) {
        if (!authorized.value || loading.value) return
        if (hasSavedDraft.value) { resumeDraft(); message.value = "Сначала завершите черновик"; return }
        val origin = if (page.value == "day") "day" else "home"
        viewModelScope.launch {
            val item = repo.value?.get(id) ?: run {
                error.value = "Запись не найдена"
                return@launch
            }
            if (!authorized.value) return@launch
            setDraft(EntryDraft(id = item.id, day = item.day, text = item.text, tone = item.tone,
                tags = item.tags, photoFile = item.photoFile, manualTone = true))
            openEditor(origin)
            queueDraftAutosave()
        }
    }
    /** Проверяет ISO-дату и обновляет день записи в редакторе. */
    fun updateDay(value: String) { runCatching { LocalDate.parse(value) }.onSuccess { setDraft(draft.value.copy(day = it.toString())) } }
    /** Нормализует выбранные теги в CSV-строку. */
    fun updateTags(value: String) { setDraft(draft.value.copy(tags = MoodLogic.tagsCsv(value))) }
    
    /** Добавляет либо убирает выбранный тег, соблюдая ограничение 8 тегов на запись. */
    fun toggleDraftTag(name: String) {
        val normalized = TagCatalog.normalizedName(name)
        val selected = MoodLogic.tags(draft.value.tags).toMutableList()
        if (normalized in selected) selected.remove(normalized)
        else if (selected.size < 8) selected.add(normalized)
        else { message.value = "Можно выбрать не больше 8 тегов"; return }
        updateTags(selected.joinToString(","))
    }

    /** Создаёт тег из настроек без изменения черновика открытой записи. */
    fun createCatalogTag(name: String, emoji: String) {
        val r = repo.value ?: return
        trackDatabaseWork(viewModelScope.launch {
            try { val tag = r.createTag(name, emoji); message.value = "Тег сохранён: ${tag.emoji} ${tag.name}" }
            catch (e: Exception) { error.value = e.message ?: "Не удалось создать тег" }
        })
    }

    /** Создаёт новый тег из редактора и автоматически выбирает его в текущем черновике. */
    fun createSavedTag(name: String, emoji: String) {
        val r = repo.value ?: return
        val task = viewModelScope.launch {
            try {
                val tag = r.createTag(name, emoji)
                if (!MoodLogic.tagContains(draft.value.tags, tag.name)) toggleDraftTag(tag.name)
                message.value = "Тег сохранён: ${tag.emoji} ${tag.name}"
            } catch (e: Exception) { error.value = e.message ?: "Не удалось создать тег" }
        }
        trackDatabaseWork(task)
    }
    /** Запоминает ручной выбор тональности, запрещая автоматике перезаписывать его. */
    fun setManualTone(value: Int) { setDraft(draft.value.copy(tone = value, manualTone = true)) }
    
    /** Меняет текст, отменяет старый анализ, ждёт 550 мс и запускает ONNX вне главного потока; ответ не должен перезаписать новый текст. */
    fun updateText(value: String) {
        setDraft(draft.value.copy(text = value.take(1000)))
        classificationJob?.cancel()
        if (value.isBlank() || draft.value.manualTone) return
        classificationJob = viewModelScope.launch {
            // Небольшая пауза предотвращает постоянный запуск модели во время набора каждого символа.
            delay(550)
            classifying.value = true
            try {
                val predicted = model.predict(value)
                inferenceTime.value = predicted.milliseconds
                modelEngine.value = predicted.engine
                if (draft.value.text == value && !draft.value.manualTone) setDraft(draft.value.copy(tone = predicted.tone))
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error.value = "Ошибка локальной модели: ${e.message}" }
            finally { classifying.value = false }
        }
    }
    
    /** Отменяет ручную фиксацию настроения и повторно запускает автоматическую оценку. */
    fun autoClassify() {
        setDraft(draft.value.copy(manualTone = false))
        updateText(draft.value.text)
    }
    /** Прикрепляет байты нового фото к черновику для последующего зашифрованного сохранения. */
    fun attachPhoto(bytes: ByteArray) { setDraft(draft.value.copy(photoBytes = bytes, removePhoto = false)) }
    /** Отмечает текущее фото на удаление при сохранении записи. */
    fun removePhoto() { setDraft(draft.value.copy(photoBytes = null, removePhoto = true, photoFile = null)) }
    
    /** Завершает актуальную оценку текста, затем вставляет/обновляет запись и после успеха возвращает пользователя к предыдущему экрану. */
    fun save() {
        val r = repo.value ?: return
        if (loading.value || !authorized.value) return
        loading.value = true
        classificationJob?.cancel()
        val task = viewModelScope.launch {
            try {
                
                val current = draft.value
                val evaluated = if (!current.manualTone && current.text.isNotBlank()) {
                    val prediction = model.predict(current.text)
                    inferenceTime.value = prediction.milliseconds
                    modelEngine.value = prediction.engine
                    current.copy(tone = prediction.tone)
                } else current
                draftPersistenceJob?.cancelAndJoin()
                r.save(evaluated)
                hasSavedDraft.value = false
                if (authorized.value) setPage(editorReturnPage.value)
                message.value = "Запись сохранена"
            }
            catch (e: Exception) { error.value = e.message }
            finally { loading.value = false }
        }
        trackDatabaseWork(task)
    }
    
    /** Удаляет строку и передаёт её в Snackbar, позволяя отменить удаление. */
    fun remove(id: Long) {
        val task = viewModelScope.launch {
            try { repo.value?.delete(id)?.let { deleted.emit(it) } }
            catch (e: Exception) { error.value = e.message }
        }
        trackDatabaseWork(task)
    }
    /** Восстанавливает только что удалённую запись с тем же ID. */
    fun undo(item: Entry) {
        val r = repo.value ?: return
        trackDatabaseWork(viewModelScope.launch { r.undoDelete(item) })
    }
    /** Стирает фото, если пользователь не воспользовался отменой удаления. */
    fun finalizeDelete(item: Entry) {
        val r = repo.value ?: return
        trackDatabaseWork(viewModelScope.launch { r.finalizeDelete(item) })
    }
    
    /** Запускает измерение вставки 1000 демонстрационных записей и SQL-агрегации. */
    fun runBenchmark() {
        val r = repo.value ?: return
        if (loading.value) return
        loading.value = true
        val task = viewModelScope.launch {
            try {
                val (insert, query) = r.benchmarkThousand()
                message.value = "1000 записей: вставка $insert мс; SQL-агрегация $query мс"
            } catch (e: Exception) { error.value = "Тест скорости: ${e.message}" }
            finally { loading.value = false }
        }
        trackDatabaseWork(task)
    }
    /** Удаляет сгенерированные тестовые записи, не затрагивая обычный дневник. */
    fun clearBenchmark() {
        val r = repo.value ?: return
        if (loading.value) return
        loading.value = true
        val task = viewModelScope.launch {
            try {
                val removed = r.clearBenchmark()
                message.value = "Удалено демонстрационных записей: $removed"
            } catch (e: Exception) { error.value = "Очистка: ${e.message}" }
            finally { loading.value = false }
        }
        trackDatabaseWork(task)
    }
    /** Передаёт системный URI и парольную фразу в зашифрованный экспорт. */
    fun export(uri: Uri, phrase: String) = transfer("Экспортировано") { r -> r.export(uri, phrase.toCharArray()) }
    /** Передаёт системный URI и парольную фразу в импорт с заменой содержимого базы. */
    fun import(uri: Uri, phrase: String) = transfer("Восстановлено") { r -> r.import(uri, phrase.toCharArray()) }
    
    /** Объединяет состояния загрузки, ошибки и сообщения для экспорта и импорта. */
    private fun transfer(verb: String, action: suspend (DiaryRepository) -> Int) {
        val r = repo.value ?: return
        if (loading.value) return
        loading.value = true
        val task = viewModelScope.launch {
            try { val count = action(r); message.value = "$verb записей: $count" }
            catch (e: Exception) { error.value = "Не удалось: ${e.message}" }
            finally { loading.value = false }
        }
        trackDatabaseWork(task)
    }
    /** Закрывает текущие сообщения об ошибках, не стирая данные. */
    fun dismissError() { error.value = null; screenError.value = null }
    /** Скрывает краткое уведомление о завершении действия. */
    fun dismissMessage() { message.value = null }
    /** Через репозиторий читает фото для отображения в UI. */
    suspend fun loadPhoto(name: String?) = repo.value?.readPhoto(name)
    /** Определяет размер встроенного assets/mood.onnx в байтах. */
    fun modelSize(): Int = runCatching { getApplication<Application>().assets.open("mood.onnx").use { it.readBytes().size } }.getOrDefault(0)
    /** Вызывается при уничтожении ViewModel; стандартное завершение её жизненного цикла. */
    override fun onCleared() { super.onCleared() }
}
