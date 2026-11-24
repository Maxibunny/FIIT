# Индекс функций (генерируется из исходников)

## `app/src/main/java/ru/moodatlas/MainActivity.kt`

Открыть: [`MainActivity.kt`](../app/src/main/java/ru/moodatlas/MainActivity.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 35 | `MainActivity` | `class MainActivity : FragmentActivity() {` |
| 41 | `DeferredTransfer` | `private data class DeferredTransfer(val uri: Uri, val phrase: String, val importing: Boolean)` |
| 58 | `attachSelectedPhoto` | `private fun attachSelectedPhoto(uri: Uri) {` |
| 86 | `onCreate` | `override fun onCreate(savedInstanceState: Bundle?) {` |
| 132 | `onResume` | `override fun onResume() {` |
| 139 | `openBiometricEnrollment` | `private fun openBiometricEnrollment() {` |
| 161 | `onStop` | `override fun onStop() {` |
| 169 | `submitTransfer` | `private fun submitTransfer(uri: Uri, phrase: String, importing: Boolean) {` |
| 180 | `requestBiometric` | `private fun requestBiometric() {` |
| 195 | `onAuthenticationSucceeded` | `override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {` |
| 199 | `onAuthenticationError` | `override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {` |
| 215 | `requestLegacyCredential` | `private fun requestLegacyCredential() {` |
| 231 | `shrinkImage` | `private fun shrinkImage(uri: Uri): ByteArray {` |

## `app/src/main/java/ru/moodatlas/data/DiaryDatabase.kt`

Открыть: [`DiaryDatabase.kt`](../app/src/main/java/ru/moodatlas/data/DiaryDatabase.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 18 | `Entry` | `data class Entry(` |
| 30 | `SavedTag` | `data class SavedTag(` |
| 37 | `DraftRow` | `data class DraftRow(` |
| 53 | `EntryDao` | `interface EntryDao {` |
| 61 | `observe` | `fun observe(tone: Int?, tag: String, search: String): Flow<List<Entry>>` |
| 64 | `observeSavedTags` | `fun observeSavedTags(): Flow<List<SavedTag>>` |
| 67 | `savedTagsOnce` | `suspend fun savedTagsOnce(): List<SavedTag>` |
| 70 | `readDraft` | `suspend fun readDraft(): DraftRow?` |
| 73 | `writeDraft` | `suspend fun writeDraft(draft: DraftRow)` |
| 76 | `clearDraft` | `suspend fun clearDraft()` |
| 79 | `tagUsage` | `suspend fun tagUsage(name: String): Int` |
| 82 | `deleteTag` | `suspend fun deleteTag(name: String)` |
| 85 | `deleteSavedTags` | `suspend fun deleteSavedTags()` |
| 88 | `existingTagStrings` | `suspend fun existingTagStrings(): List<String>` |
| 91 | `insertSavedTags` | `suspend fun insertSavedTags(tags: List<SavedTag>)` |
| 94 | `saveTag` | `suspend fun saveTag(tag: SavedTag)` |
| 97 | `taggedEntries` | `suspend fun taggedEntries(): List<Entry>` |
| 105 | `weekdays` | `fun weekdays(start: String, end: String): Flow<List<WeekdayAggregate>>` |
| 108 | `monthlyTags` | `fun monthlyTags(start: String, end: String): Flow<List<String>>` |
| 116 | `tagMoodStats` | `fun tagMoodStats(start: String, end: String): Flow<List<TagMoodAggregate>>` |
| 119 | `allOnce` | `suspend fun allOnce(): List<Entry>` |
| 123 | `observeDay` | `fun observeDay(day: String): Flow<List<Entry>>` |
| 126 | `countDay` | `suspend fun countDay(day: String): Int` |
| 131 | `insertNew` | `suspend fun insertNew(entry: Entry): Long` |
| 135 | `updateExisting` | `suspend fun updateExisting(entry: Entry): Int` |
| 138 | `restoreDeleted` | `suspend fun restoreDeleted(entry: Entry): Long` |
| 141 | `byId` | `suspend fun byId(id: Long): Entry?` |
| 144 | `upsert` | `suspend fun upsert(entry: Entry): Long` |
| 147 | `upsertAll` | `suspend fun upsertAll(entries: List<Entry>)` |
| 150 | `delete` | `suspend fun delete(id: Long)` |
| 153 | `deleteAll` | `suspend fun deleteAll()` |
| 157 | `clearBenchmark` | `suspend fun clearBenchmark(): Int` |
| 164 | `daily` | `fun daily(start: String, end: String): Flow<List<DailyAggregate>>` |
| 171 | `totals` | `fun totals(start: String, end: String): Flow<MonthTotals>` |
| 179 | `insights` | `fun insights(start: String, end: String): Flow<MonthInsights>` |
| 182 | `count` | `suspend fun count(): Int` |
| 199 | `1_2` | `val MIGRATION_1_2 = object : Migration(1, 2) {` |
| 200 | `migrate` | `override fun migrate(db: SupportSQLiteDatabase) {` |
| 209 | `2_3` | `val MIGRATION_2_3 = object : Migration(2, 3) {` |
| 210 | `migrate` | `override fun migrate(db: SupportSQLiteDatabase) {` |
| 218 | `3_4` | `val MIGRATION_3_4 = object : Migration(3, 4) {` |
| 219 | `migrate` | `override fun migrate(db: SupportSQLiteDatabase) {` |

## `app/src/main/java/ru/moodatlas/data/DiaryRepository.kt`

Открыть: [`DiaryRepository.kt`](../app/src/main/java/ru/moodatlas/data/DiaryRepository.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 25 | `DiaryRepository` | `class DiaryRepository(private val context: Context, private val vault: LocalVault, private val database: DiaryDatabase) {` |
| 30 | `ensureSavedTags` | `suspend fun ensureSavedTags() = withContext(Dispatchers.IO) {` |
| 46 | `createTag` | `suspend fun createTag(name: String, emoji: String): SavedTag = withContext(Dispatchers.IO) {` |
| 52 | `renameTag` | `suspend fun renameTag(oldName: String, newName: String, emoji: String) = withContext(Dispatchers.IO) {` |
| 72 | `removeTag` | `suspend fun removeTag(name: String) = withContext(Dispatchers.IO) {` |
| 84 | `loadDraft` | `suspend fun loadDraft(): EntryDraft? = withContext(Dispatchers.IO) {` |
| 94 | `persistDraft` | `suspend fun persistDraft(draft: EntryDraft) = withContext(Dispatchers.IO) {` |
| 113 | `discardDraft` | `suspend fun discardDraft() = withContext(Dispatchers.IO) {` |
| 119 | `tagMoodStats` | `fun tagMoodStats(month: YearMonth) = dao.tagMoodStats(month.atDay(1).toString(), month.atEndOfMonth().toString())` |
| 120 | `weekdayStats` | `fun weekdayStats(month: YearMonth) = dao.weekdays(month.atDay(1).toString(), month.atEndOfMonth().toString())` |
| 121 | `topTags` | `fun topTags(month: YearMonth): Flow<List<String>> = dao.monthlyTags(month.atDay(1).toString(), month.atEndOfMonth().toString())` |
| 123 | `close` | `fun close() = database.close()` |
| 124 | `entries` | `fun entries(search: String, tone: Int?, tag: String): Flow<List<Entry>> =` |
| 126 | `entriesForDay` | `fun entriesForDay(day: String): Flow<List<Entry>> = dao.observeDay(day)` |
| 127 | `insights` | `fun insights(month: YearMonth): Flow<MonthInsights> = dao.insights(month.atDay(1).toString(), month.atEndOfMonth().toString())` |
| 128 | `aggregateWeek` | `fun aggregateWeek(day: LocalDate): Flow<List<DailyAggregate>> {` |
| 132 | `aggregateMonth` | `fun aggregateMonth(month: YearMonth) = dao.daily(month.atDay(1).toString(), month.atEndOfMonth().toString())` |
| 133 | `monthTotals` | `fun monthTotals(month: YearMonth) = dao.totals(month.atDay(1).toString(), month.atEndOfMonth().toString())` |
| 134 | `get` | `suspend fun get(id: Long) = withContext(Dispatchers.IO) { dao.byId(id) }` |
| 135 | `count` | `suspend fun count() = withContext(Dispatchers.IO) { dao.count() }` |
| 138 | `save` | `suspend fun save(draft: EntryDraft): Long = withContext(Dispatchers.IO) {` |
| 174 | `delete` | `suspend fun delete(id: Long): Entry? = withContext(Dispatchers.IO) {` |
| 181 | `undoDelete` | `suspend fun undoDelete(old: Entry) = withContext(Dispatchers.IO) {` |
| 185 | `finalizeDelete` | `suspend fun finalizeDelete(old: Entry) = withContext(Dispatchers.IO) {` |
| 188 | `readPhoto` | `suspend fun readPhoto(name: String?) = withContext(Dispatchers.IO) { vault.readPhoto(name) }` |
| 192 | `benchmarkThousand` | `suspend fun benchmarkThousand(): Pair<Long, Long> = withContext(Dispatchers.IO) {` |
| 212 | `clearBenchmark` | `suspend fun clearBenchmark(): Int = withContext(Dispatchers.IO) { dao.clearBenchmark() }` |
| 216 | `export` | `suspend fun export(uri: Uri, phrase: CharArray): Int = withContext(Dispatchers.IO) {` |
| 241 | `import` | `suspend fun import(uri: Uri, phrase: CharArray): Int = withContext(Dispatchers.IO) {` |
| 273 | `Validated` | `data class Validated(val day: String, val text: String, val tone: Int, val tags: String, val timestamp: Long, val photo: ByteArray?)` |
| 309 | `EntryDraft` | `data class EntryDraft(` |

## `app/src/main/java/ru/moodatlas/data/MoodLogic.kt`

Открыть: [`MoodLogic.kt`](../app/src/main/java/ru/moodatlas/data/MoodLogic.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 7 | `MoodLogic` | `object MoodLogic {` |
| 8 | `validTone` | `fun validTone(value: Int) = value in -1..1` |
| 9 | `toneText` | `fun toneText(value: Int) = when (value) { -1 -> "Негативное"; 1 -> "Позитивное"; else -> "Нейтральное" }` |
| 11 | `tags` | `fun tags(raw: String): List<String> = raw.split(',', '#', ';')` |
| 13 | `tagsCsv` | `fun tagsCsv(raw: String) = tags(raw).joinToString(",")` |
| 14 | `tagContains` | `fun tagContains(csv: String, tag: String) = tags(csv).contains(tag.trim().lowercase())` |
| 15 | `startOfWeek` | `fun startOfWeek(day: LocalDate): LocalDate = day.minusDays((day.dayOfWeek.value - 1).toLong())` |
| 16 | `monthDays` | `fun monthDays(month: YearMonth) = (1..month.lengthOfMonth()).map { month.atDay(it) }` |
| 17 | `average` | `fun average(scores: List<Int>): Double = if (scores.isEmpty()) 0.0 else scores.average()` |
| 18 | `bestDay` | `fun bestDay(scores: Map<String, Double>): String? = scores.maxWithOrNull(compareBy<Map.Entry<String, Double>> { it.value }.thenByDescen` |
| 19 | `safeSearch` | `fun safeSearch(query: String) = query.trim().take(80)` |
| 20 | `clampText` | `fun clampText(text: String) = text.trim().take(1000)` |
| 23 | `DailyAggregate` | `data class DailyAggregate(val day: String, val score: Double, val count: Int)` |
| 24 | `MonthTotals` | `data class MonthTotals(val total: Int, val positive: Int, val neutral: Int, val negative: Int) {` |
| 29 | `MonthInsights` | `data class MonthInsights(val entriesCount: Int, val activeDays: Int, val averageTone: Double)` |
| 32 | `InsightLogic` | `object InsightLogic {` |
| 34 | `longestStreak` | `fun longestStreak(days: List<String>): Int {` |
| 46 | `percentage` | `fun percentage(count: Int, total: Int): Int =` |
| 48 | `moodLabel` | `fun moodLabel(score: Double): String = when {` |
| 56 | `WeekdayAggregate` | `data class WeekdayAggregate(val weekday: Int, val total: Int, val positive: Int, val neutral: Int, val negative: Int)` |
| 59 | `TagInsights` | `object TagInsights {` |
| 60 | `top` | `fun top(tagStrings: List<String>, max: Int = 5): List<Pair<String, Int>> =` |
| 67 | `TagMoodAggregate` | `data class TagMoodAggregate(val name: String, val emoji: String, val count: Int,` |

## `app/src/main/java/ru/moodatlas/data/TagCatalog.kt`

Открыть: [`TagCatalog.kt`](../app/src/main/java/ru/moodatlas/data/TagCatalog.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 4 | `TagCatalog` | `object TagCatalog {` |
| 12 | `normalizedName` | `fun normalizedName(raw: String) = TagRules.normalizedName(raw)` |
| 14 | `create` | `fun create(name: String, emoji: String): SavedTag {` |

## `app/src/main/java/ru/moodatlas/data/TagRules.kt`

Открыть: [`TagRules.kt`](../app/src/main/java/ru/moodatlas/data/TagRules.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 7 | `TagRules` | `object TagRules {` |
| 9 | `normalizedName` | `fun normalizedName(raw: String) = raw.trim().lowercase(Locale.ROOT)` |
| 11 | `validName` | `fun validName(raw: String): Boolean {` |

## `app/src/main/java/ru/moodatlas/ml/ModelEvaluation.kt`

Открыть: [`ModelEvaluation.kt`](../app/src/main/java/ru/moodatlas/ml/ModelEvaluation.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 8 | `ModelEvaluation` | `object ModelEvaluation {` |
| 9 | `Report` | `data class Report(val correct: Int, val total: Int, val onnx: Int, val fallback: Int, val averageMs: Double)` |
| 11 | `run` | `suspend fun run(context: Context, model: RussianMoodModel): Report = withContext(Dispatchers.Default) {` |

## `app/src/main/java/ru/moodatlas/ml/RussianMoodModel.kt`

Открыть: [`RussianMoodModel.kt`](../app/src/main/java/ru/moodatlas/ml/RussianMoodModel.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 15 | `RussianMoodModel` | `class RussianMoodModel(private val context: Context) {` |
| 16 | `Prediction` | `data class Prediction(val tone: Int, val milliseconds: Double, val engine: String)` |
| 30 | `features` | `fun features(text: String): FloatArray {` |
| 44 | `fallback` | `private fun fallback(text: String): Int {` |
| 58 | `predict` | `suspend fun predict(text: String): Prediction = withContext(Dispatchers.Default) {` |

## `app/src/main/java/ru/moodatlas/reminder/Reminder.kt`

Открыть: [`Reminder.kt`](../app/src/main/java/ru/moodatlas/reminder/Reminder.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 35 | `Reminders` | `object Reminders {` |
| 39 | `prefs` | `private fun prefs(context: Context) = context.getSharedPreferences("reminder", Context.MODE_PRIVATE)` |
| 40 | `enabled` | `fun enabled(context: Context) = prefs(context).getBoolean("enabled", false)` |
| 41 | `hour` | `fun hour(context: Context) = prefs(context).getInt("hour", 20).coerceIn(0, 23)` |
| 42 | `minute` | `fun minute(context: Context) = prefs(context).getInt("minute", 0).coerceIn(0, 59)` |
| 44 | `days` | `fun days(context: Context): Set<Int> = prefs(context).getString("days", "1,2,3,4,5,6,7")!!` |
| 47 | `setSchedule` | `fun setSchedule(context: Context, hour: Int, minute: Int, selectedDays: Set<Int>) {` |
| 55 | `setEnabled` | `fun setEnabled(context: Context, yes: Boolean) {` |
| 60 | `schedule` | `private fun schedule(context: Context) {` |
| 70 | `show` | `fun show(context: Context) {` |
| 94 | `ReminderWorker` | `class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {` |
| 96 | `doWork` | `override suspend fun doWork(): Result {` |
| 104 | `QuickReplyReceiver` | `class QuickReplyReceiver : BroadcastReceiver() {` |
| 106 | `onReceive` | `override fun onReceive(context: Context, intent: Intent) {` |

## `app/src/main/java/ru/moodatlas/security/BackupCodec.kt`

Открыть: [`BackupCodec.kt`](../app/src/main/java/ru/moodatlas/security/BackupCodec.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 13 | `BackupCodec` | `object BackupCodec {` |
| 19 | `derive` | `private fun derive(passphrase: CharArray, salt: ByteArray): SecretKeySpec {` |
| 27 | `encrypt` | `fun encrypt(data: ByteArray, phrase: CharArray): ByteArray {` |
| 40 | `decrypt` | `fun decrypt(data: ByteArray, phrase: CharArray): ByteArray {` |

## `app/src/main/java/ru/moodatlas/security/BackupPassphrasePolicy.kt`

Открыть: [`BackupPassphrasePolicy.kt`](../app/src/main/java/ru/moodatlas/security/BackupPassphrasePolicy.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 4 | `BackupPassphrasePolicy` | `object BackupPassphrasePolicy {` |
| 5 | `valid` | `fun valid(phrase: String): Boolean = phrase.length >= 8 && phrase.isNotBlank()` |
| 6 | `matches` | `fun matches(phrase: String, confirmation: String): Boolean =` |

## `app/src/main/java/ru/moodatlas/security/LocalVault.kt`

Открыть: [`LocalVault.kt`](../app/src/main/java/ru/moodatlas/security/LocalVault.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 28 | `LocalVault` | `class LocalVault(private val context: Context) {` |
| 34 | `secret` | `private fun secret(): SecretKey {` |
| 55 | `encrypt` | `fun encrypt(bytes: ByteArray): ByteArray {` |
| 62 | `decrypt` | `fun decrypt(ciphertext: ByteArray): ByteArray {` |
| 70 | `databasePassword` | `private fun databasePassword(): ByteArray {` |
| 83 | `openDatabase` | `fun openDatabase(): DiaryDatabase {` |
| 98 | `storePhoto` | `fun storePhoto(data: ByteArray): String {` |
| 103 | `readPhoto` | `fun readPhoto(name: String?): ByteArray? {` |
| 108 | `removePhoto` | `fun removePhoto(name: String?) {` |

## `app/src/main/java/ru/moodatlas/security/PinGate.kt`

Открыть: [`PinGate.kt`](../app/src/main/java/ru/moodatlas/security/PinGate.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 23 | `PinGate` | `class PinGate(private val context: Context) {` |
| 27 | `Check` | `data class Check(val accepted: Boolean, val waitSeconds: Long = 0, val attemptsLeft: Int = 5)` |
| 30 | `isConfigured` | `fun isConfigured(): Boolean = prefs.contains("pin_mac") \|\| prefs.contains("pin_salt")` |
| 34 | `existingDiaryNeedsMigration` | `fun existingDiaryNeedsMigration(): Boolean = !isConfigured() && (` |
| 40 | `enroll` | `fun enroll(pin: String) {` |
| 54 | `verify` | `fun verify(pin: String): Check {` |
| 81 | `change` | `fun change(oldPin: String, newPin: String): Check {` |
| 94 | `sign` | `private fun sign(salt: ByteArray, pin: String): ByteArray {` |
| 102 | `hmacKey` | `private fun hmacKey(): SecretKey {` |
| 114 | `encode` | `private fun encode(value: ByteArray): String = Base64.encodeToString(value, Base64.NO_WRAP)` |
| 115 | `decode` | `private fun decode(value: String): ByteArray = Base64.decode(value, Base64.NO_WRAP)` |

## `app/src/main/java/ru/moodatlas/security/PinPolicy.kt`

Открыть: [`PinPolicy.kt`](../app/src/main/java/ru/moodatlas/security/PinPolicy.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 4 | `PinPolicy` | `object PinPolicy {` |
| 5 | `valid` | `fun valid(pin: String): Boolean = pin.length == 6 && pin.all { it in '0'..'9' }` |
| 6 | `lockoutMillis` | `fun lockoutMillis(failedAttempts: Int): Long = if (failedAttempts >= 5) 30_000L else 0L` |

## `app/src/main/java/ru/moodatlas/ui/AccessScreen.kt`

Открыть: [`AccessScreen.kt`](../app/src/main/java/ru/moodatlas/ui/AccessScreen.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 75 | `AccessScreen` | `internal fun AccessScreen(vm: DiaryViewModel, onBiometric: () -> Unit,` |
| 175 | `LocalPinField` | `internal fun LocalPinField(label: String, value: String, onValue: (String) -> Unit,` |

## `app/src/main/java/ru/moodatlas/ui/CalendarScreen.kt`

Открыть: [`CalendarScreen.kt`](../app/src/main/java/ru/moodatlas/ui/CalendarScreen.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 74 | `MonthSelector` | `internal fun MonthSelector(vm: DiaryViewModel) {` |
| 91 | `CalendarScreen` | `internal fun CalendarScreen(vm: DiaryViewModel) {` |
| 157 | `DayScreen` | `internal fun DayScreen(vm: DiaryViewModel) {` |

## `app/src/main/java/ru/moodatlas/ui/DiaryViewModel.kt`

Открыть: [`DiaryViewModel.kt`](../app/src/main/java/ru/moodatlas/ui/DiaryViewModel.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 42 | `DiaryViewModel` | `class DiaryViewModel(app: Application, private val handle: SavedStateHandle) : AndroidViewModel(app) {` |
| 52 | `approveLegacySetup` | `fun approveLegacySetup() { legacySetupApproved.value = true; pinFeedback.value = null }` |
| 55 | `createLocalPin` | `fun createLocalPin(pin: String, confirmation: String) {` |
| 84 | `signInWithPin` | `fun signInWithPin(pin: String) {` |
| 107 | `changeLocalPin` | `fun changeLocalPin(oldPin: String, newPin: String, repeated: String) {` |
| 150 | `evaluateModel` | `fun evaluateModel() {` |
| 173 | `trackDatabaseWork` | `private fun trackDatabaseWork(job: Job) {` |
| 179 | `setPage` | `fun setPage(next: String) {` |
| 183 | `changeMonth` | `fun changeMonth(offset: Int) { handle["month_offset"] = (monthOffset.value + offset).coerceIn(-60, 12) }` |
| 184 | `setSearch` | `fun setSearch(value: String) { handle["search"] = value }` |
| 185 | `setTagFilter` | `fun setTagFilter(value: String) { handle["tag_filter"] = value.trim().lowercase() }` |
| 186 | `setToneFilter` | `fun setToneFilter(value: Int) { handle["tone_filter"] = value }` |
| 188 | `back` | `fun back() {` |
| 197 | `openDay` | `fun openDay(day: String) {` |
| 202 | `openEditor` | `private fun openEditor(returnTo: String) {` |
| 208 | `signOut` | `fun signOut() {` |
| 247 | `Filter` | `private data class Filter(val r: DiaryRepository?, val query: String, val tag: String, val tone: Int)` |
| 250 | `unlock` | `fun unlock() {` |
| 293 | `lock` | `fun lock() {` |
| 322 | `setDraft` | `private fun setDraft(value: EntryDraft) {` |
| 329 | `queueDraftAutosave` | `private fun queueDraftAutosave() {` |
| 344 | `resumeDraft` | `fun resumeDraft() {` |
| 349 | `discardSavedDraft` | `fun discardSavedDraft() {` |
| 364 | `renameSavedTag` | `fun renameSavedTag(old: String, fresh: String, emoji: String) {` |
| 372 | `deleteSavedTag` | `fun deleteSavedTag(name: String) {` |
| 381 | `newEntry` | `fun newEntry(date: String = LocalDate.now().toString(), fromDay: Boolean = false) {` |
| 396 | `editEntry` | `fun editEntry(id: Long) {` |
| 412 | `updateDay` | `fun updateDay(value: String) { runCatching { LocalDate.parse(value) }.onSuccess { setDraft(draft.value.copy(day = it.toString())) } }` |
| 413 | `updateTags` | `fun updateTags(value: String) { setDraft(draft.value.copy(tags = MoodLogic.tagsCsv(value))) }` |
| 415 | `toggleDraftTag` | `fun toggleDraftTag(name: String) {` |
| 425 | `createCatalogTag` | `fun createCatalogTag(name: String, emoji: String) {` |
| 433 | `createSavedTag` | `fun createSavedTag(name: String, emoji: String) {` |
| 444 | `setManualTone` | `fun setManualTone(value: Int) { setDraft(draft.value.copy(tone = value, manualTone = true)) }` |
| 446 | `updateText` | `fun updateText(value: String) {` |
| 464 | `autoClassify` | `fun autoClassify() {` |
| 468 | `attachPhoto` | `fun attachPhoto(bytes: ByteArray) { setDraft(draft.value.copy(photoBytes = bytes, removePhoto = false)) }` |
| 469 | `removePhoto` | `fun removePhoto() { setDraft(draft.value.copy(photoBytes = null, removePhoto = true, photoFile = null)) }` |
| 471 | `save` | `fun save() {` |
| 498 | `remove` | `fun remove(id: Long) {` |
| 505 | `undo` | `fun undo(item: Entry) {` |
| 509 | `finalizeDelete` | `fun finalizeDelete(item: Entry) {` |
| 514 | `runBenchmark` | `fun runBenchmark() {` |
| 527 | `clearBenchmark` | `fun clearBenchmark() {` |
| 540 | `export` | `fun export(uri: Uri, phrase: String) = transfer("Экспортировано") { r -> r.export(uri, phrase.toCharArray()) }` |
| 541 | `import` | `fun import(uri: Uri, phrase: String) = transfer("Восстановлено") { r -> r.import(uri, phrase.toCharArray()) }` |
| 543 | `transfer` | `private fun transfer(verb: String, action: suspend (DiaryRepository) -> Int) {` |
| 554 | `dismissError` | `fun dismissError() { error.value = null; screenError.value = null }` |
| 555 | `dismissMessage` | `fun dismissMessage() { message.value = null }` |
| 556 | `loadPhoto` | `suspend fun loadPhoto(name: String?) = repo.value?.readPhoto(name)` |
| 557 | `modelSize` | `fun modelSize(): Int = runCatching { getApplication<Application>().assets.open("mood.onnx").use { it.readBytes().size } }.getOrDefault(` |
| 558 | `onCleared` | `override fun onCleared() { super.onCleared() }` |

## `app/src/main/java/ru/moodatlas/ui/Editor.kt`

Открыть: [`Editor.kt`](../app/src/main/java/ru/moodatlas/ui/Editor.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 75 | `Editor` | `internal fun Editor(vm: DiaryViewModel, pickPhoto: () -> Unit) {` |
| 191 | `SavedTagSelector` | `internal fun SavedTagSelector(vm: DiaryViewModel) {` |

## `app/src/main/java/ru/moodatlas/ui/HomeScreen.kt`

Открыть: [`HomeScreen.kt`](../app/src/main/java/ru/moodatlas/ui/HomeScreen.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 78 | `HomeScreen` | `internal fun HomeScreen(vm: DiaryViewModel) {` |
| 172 | `EntryCard` | `internal fun EntryCard(item: Entry, savedTags: List<SavedTag>, onOpen: () -> Unit, onDelete: () -> Unit) {` |
| 200 | `EmptyState` | `internal fun EmptyState(title: String, description: String) {` |

## `app/src/main/java/ru/moodatlas/ui/LanguageSettings.kt`

Открыть: [`LanguageSettings.kt`](../app/src/main/java/ru/moodatlas/ui/LanguageSettings.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 8 | `UiPreferences` | `object UiPreferences {` |
| 11 | `load` | `fun load(context: Context) {` |
| 16 | `setLanguage` | `fun setLanguage(context: Context, value: String) {` |
| 21 | `setTheme` | `fun setTheme(context: Context, value: String) {` |
| 187 | `tr` | `fun tr(russian: String): String = if (UiPreferences.language.value == "en") translated[russian] ?: russian else russian` |

## `app/src/main/java/ru/moodatlas/ui/MoodApp.kt`

Открыть: [`MoodApp.kt`](../app/src/main/java/ru/moodatlas/ui/MoodApp.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 80 | `colorFor` | `internal fun colorFor(tone: Int) = when(tone) { -1 -> negative; 1 -> positive; else -> neutral }` |
| 81 | `scoreColor` | `internal fun scoreColor(score: Double) = if (score > .25) positive else if (score < -.25) negative else neutral` |
| 82 | `readableMonth` | `internal fun readableMonth(month: YearMonth) = "${monthNames[month.monthValue - 1].replaceFirstChar { it.uppercase() }} ${month.year}"` |
| 86 | `MoodApp` | `fun MoodApp(vm: DiaryViewModel, onBiometric: () -> Unit, biometricStatus: Int,` |
| 124 | `onReceive` | `override fun onReceive(c: Context, intent: Intent) {` |

## `app/src/main/java/ru/moodatlas/ui/SettingsScreen.kt`

Открыть: [`SettingsScreen.kt`](../app/src/main/java/ru/moodatlas/ui/SettingsScreen.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 79 | `SettingsScreen` | `internal fun SettingsScreen(` |
| 93 | `resetTransfer` | `fun resetTransfer() {` |

## `app/src/main/java/ru/moodatlas/ui/StatsScreen.kt`

Открыть: [`StatsScreen.kt`](../app/src/main/java/ru/moodatlas/ui/StatsScreen.kt).

| Строка | Элемент | Объявление |
|---:|---|---|
| 74 | `MoodDistribution` | `internal fun MoodDistribution(label: String, count: Int, total: Int, tone: Int) {` |
| 88 | `InsightTile` | `internal fun InsightTile(caption: String, value: String, modifier: Modifier = Modifier) {` |
| 103 | `StatsScreen` | `internal fun StatsScreen(vm: DiaryViewModel) {` |
| 227 | `ChartPanel` | `internal fun ChartPanel(title: String, points: List<DailyAggregate>, start: LocalDate, count: Int) {` |

