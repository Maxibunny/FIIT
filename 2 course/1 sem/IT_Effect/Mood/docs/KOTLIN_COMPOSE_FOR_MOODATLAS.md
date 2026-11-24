# Kotlin, Compose и корутины на реальном коде MoodAtlas

## 1. `val` / `var`, типы, nullable

`val` нельзя переприсвоить, `var` можно. `String?` означает «строка или `null`». `?:` выбирает запасное значение. Например, в `DiaryViewModel` есть `val error = MutableStateFlow<String?>(null)`: сначала ошибки нет, позднее текст ошибки можно показать на экране.

`?.` вызывает метод только если объект не `null`. `?: return` в коде позволяет выйти, если репозиторий ещё не открыт: `val r = repo.value ?: return`.

## 2. `data class`, `copy`

`Entry` — `data class` с полями `id`, `day`, `text`, `tone`, `createdAt`, `tags`, `photoFile`. `entry.copy(text = "новый текст")` сохраняет остальные свойства и заменяет только одно. Этим пользуется обновление записи и переименование её тега.

`EntryDraft` отличается от `Entry`: дополнительно содержит временные `photoBytes`, `removePhoto`, `manualTone`. Черновик — ещё не обязательно строка `entries`.

## 3. Lambda (`{ ... }`) и callbacks

`Button(onClick = vm::save)` передаёт ссылку на функцию, которую Compose вызовет после касания. `onClick = { vm.newEntry() }` — эквивалентная лямбда с вызовом. UI не знает, как устроена база: он отправляет команду ViewModel.

`remember { mutableStateOf(false) }` хранит состояние *в рамках композиции* (например, открыто ли окно диалога). Это не способ хранить приватный текст после принудительного завершения процесса: для такого текста используется зашифрованная `DraftRow`.

## 4. `@Composable`, recomposition и StateFlow

`@Composable` помечает описательную функцию интерфейса. `collectAsStateWithLifecycle()` превращает Flow/ViewModel-состояние в наблюдаемое для Compose значение с учётом жизненного цикла.

Схема: Room меняет БД → Flow отправляет новый список → `entries` у ViewModel меняется → `HomeScreen` считывает новое значение → Compose перерисовывает зависимый UI. Не нужно вручную «обновлять экран» после каждого `INSERT`.

`Scaffold` в `MoodApp.kt` содержит верхнюю панель, нижнюю навигацию, кнопку создания записи и место для основного экрана.

## 5. `suspend`, `launch`, `withContext`

- `viewModelScope.launch { ... }` запускает корутину, связанную со сроком жизни ViewModel.
- `suspend fun` разрешает приостановку, но **не гарантирует** другой поток.
- `withContext(Dispatchers.IO)` в `DiaryRepository` и `PinGate` переключает выполнение операций ввода-вывода.
- `withContext(Dispatchers.Default)` в `RussianMoodModel.predict()` использует пул CPU-задач.
- `delay(550)` не блокирует UI, а откладывает анализ текста до паузы во вводе.
- `classificationJob?.cancel()` отменяет предыдущий ожидающий анализ, иначе старый текст мог бы перезаписать метку для нового.

### Практика

1. Найди `DiaryViewModel.updateText()`.
2. Объясни назначение `delay(550)`.
3. Объясни, почему `classificationJob?.cancel()` идёт **до** создания нового задания.
4. Найди проверку `draft.value.text == value` и объясни, почему она нужна даже при отмене.

## 6. `MutableStateFlow`, `combine`, `flatMapLatest`, `stateIn`

`MutableStateFlow` хранит текущее значение. `combine(repo, search, tagFilter, toneFilter)` получает новый набор параметров, если меняется любой фильтр. `flatMapLatest` переключается на новый запрос и перестаёт слушать старый. `stateIn(viewModelScope, ...)` предоставляет UI текущее значение с заданным начальным состоянием.

Это позволяет фильтровать записи SQL-запросом `EntryDao.observe()` вместо повторной загрузки всего списка и сортировки в Compose.

## 7. `remember` и `SavedStateHandle`: что нельзя сохранять открыто

`SavedStateHandle` служит для безопасных с точки зрения приватности параметров навигации: `page`, `month_offset`, `selected_day`, идентификатора редактируемой записи. В тексте ViewModel подчёркнуто, что **сам текст записи туда не помещают** — он идёт в `DraftRow`, таблицу внутри SQLCipher.

`remember` удобен для временного диалога и выбора чекбокса, но не для долговечного черновика. После завершения процесса временное состояние может пропасть.

## 8. `Room @Entity`, `@Dao`, `@Query`, `@Insert`

`@Entity(tableName = "entries")` задаёт таблицу. `@PrimaryKey(autoGenerate = true)` означает авто-ID: две записи за один день **не перезаписывают** друг друга. `@Query` описывает SQL-запрос, а `@Insert` — вставку. Room генерирует реализации DAO через KSP на этапе сборки.

`Flow<List<Entry>>` — наблюдаемый результат запроса; `suspend fun byId()` — единичное чтение.

## 9. Ошибки и обработка отмены

`try/catch` позволяет показать ошибку вместо аварийного завершения. `CancellationException` в корутинах нужно пробрасывать дальше: это не «поломка модели», а нормальная отмена работы. `finally` возвращает индикатор загрузки в неактивное состояние.

## 10. Тесты: что проверяют `assertEquals`, `assertThrows`, `@Test`

`@Test` помечает JUnit-метод. `assertEquals(expected, actual)` сравнивает значения; `assertTrue` проверяет условие. `runBlocking` используется в Android-инструментальных тестах для вызова `suspend`-методов.

**Важно:** автономные Python/SQLite smoke-тесты не являются Gradle `:app:testDebugUnitTest`. Для C10 нужна реальная команда Gradle и успешный вывод.

## 11. Три упражнения с поиском вызовов

- Найди `vm.renameSavedTag` в `SettingsScreen` → `DiaryViewModel` → `DiaryRepository.renameTag` → `EntryDao.updateExisting`.
- Найди `vm.openDay` в календаре → `selectedDay` → `observeDay()` → `DayScreen` → `vm.editEntry(id)`.
- Найди `QuickReplyReceiver.onReceive` → `RussianMoodModel.predict` → `DiaryRepository.save()`.
