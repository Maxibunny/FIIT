# MoodAtlas — как читать код и что за что отвечает

## 1. Основной маршрут данных

Пример самого важного пользовательского действия — сохранение записи:

1. `ui/Editor.kt` — пользователь нажимает кнопку **Сохранить**.
2. `ui/DiaryViewModel.kt` — вызывается `save()`.
3. `data/DiaryRepository.kt` — метод `save(...)` подготавливает фото, теги и запись.
4. `data/DiaryDatabase.kt` / `EntryDao` — `insertNew()` или `updateExisting()` записывает данные в SQLCipher Room-базу.
5. После успеха ViewModel обновляет список записей, календарь и экран выбранного дня через Flow.

Это хороший пример для пункта **C9 (UI, логика и данные разделены)**.

## 2. Где лежит каждая крупная функция

### Вход, PIN, биометрия
- `MainActivity.kt` — биометрический prompt и системные activity-result.
- `security/PinGate.kt` — проверка доступа и временная блокировка после ошибок.
- `ui/AccessScreen.kt` — экран создания PIN и повторного входа.
- `ui/SettingsScreen.kt` — кнопка перехода к настройке отпечатка.

### Записи, календарь, итоги
- `ui/HomeScreen.kt` — список записей, поиск, фильтры, продолжение черновика.
- `ui/Editor.kt` — создание/редактирование записи, фото, ручная тональность, выбор тегов.
- `ui/CalendarScreen.kt` — месячная сетка и экран записей конкретного дня.
- `ui/StatsScreen.kt` — недельная/месячная статистика и итоги месяца.

### Данные и шифрование
- `data/DiaryDatabase.kt` — сущности Room, DAO, SQL-агрегации, миграции.
- `data/DiaryRepository.kt` — транзакции, импорт/экспорт, каталог тегов, фото.
- `security/LocalVault.kt` — ключ, шифрование фото, работа с Keystore.
- `security/BackupCodec.kt` — шифрование `.mae`-архива парольной фразой.

### Локальная модель
- `ml/RussianMoodModel.kt` — ONNX Runtime и fallback-классификатор.
- `ml/ModelEvaluation.kt` — прогон 60 размеченных фраз и измерение времени.
- `app/src/main/assets/mood.onnx` — модель.
- `app/src/main/assets/evaluation_60.tsv` — контрольный набор для проверки.

### Напоминания
- `reminder/Reminder.kt` — планирование уведомлений через WorkManager и быстрый ответ.

## 3. Как объяснять основные пункты задания

### F1 — запись и автоматическая метка
- Пользователь пишет текст в `Editor.kt`.
- `DiaryViewModel.updateText()` через задержку запускает локальную модель, чтобы не анализировать текст на каждый символ.
- Тональность можно вручную изменить крупными карточками.

### F2 — графики, календарь, фильтрация
- Графики и календарь строятся не по сырым данным в UI, а по SQL-запросам `daily()`, `totals()`, `insights()`, `weekdays()`, `tagMoodStats()`.
- Это важно для **T3**: агрегация идёт в базе, а не в Compose.

### F3 — теги, фото, поиск, редактирование, удаление, итоги месяца
- Фото: `LocalVault` + `DiaryRepository`.
- Теги: `saved_tags` + CSV в записи.
- Поиск: SQL `LIKE` в DAO.
- Удаление: временное Undo в UI.
- Итоги месяца: `StatsScreen.kt`.

### T1 — модель офлайн
- Нет разрешения `INTERNET` в `AndroidManifest.xml`.
- Модель в assets, значит работает локально.
- `ModelEvaluation.kt` даёт время инференса и результат на контрольных 60 фразах.

### T2 — биометрия, PIN, SQLCipher, Keystore
- SQLCipher-пароль не лежит в чистом виде.
- Он создаётся один раз и хранится зашифрованным через Android Keystore.
- `FLAG_SECURE` ставится в `MainActivity.kt`.
- PIN — отдельная локальная защита входа в дневник.

### T3 — производительность и миграции
- Для 1000 записей есть отдельный тестовый сценарий в настройках.
- Миграции описаны в `DiaryDatabase.kt`.
- Инструментальные тесты: `DiaryMigrationTest.kt`, `EncryptedDiaryTest.kt`, `MultipleEntriesDayTest.kt`.

## 4. Что обязательно показать на защите

1. Сохранение записи.
2. Две записи в один день.
3. Вход по PIN и по биометрии.
4. Экспорт/импорт архива.
5. Запуск локальной проверки модели.
6. Экран итогов месяца.
7. Место в коде, где идёт SQL-агрегация.

## 5. Какие файлы удобнее открыть

- `README.md` — общее описание и сборка.
- `docs/DEFENSE_2_0.md` — соответствие критериям.
- `docs/CODE_GUIDE.md` — быстрый проводник по коду.
- `app/src/main/java/ru/moodatlas/ui/DiaryViewModel.kt`
- `app/src/main/java/ru/moodatlas/data/DiaryDatabase.kt`
- `app/src/main/java/ru/moodatlas/data/DiaryRepository.kt`
- `app/src/main/java/ru/moodatlas/ml/RussianMoodModel.kt`
