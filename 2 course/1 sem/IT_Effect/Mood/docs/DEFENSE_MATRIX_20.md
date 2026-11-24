# Матрица всех 20 критериев — где код, как работает, чем подтверждать

Итого: 3 F + 3 T + 2 S + 12 C = **20 пунктов**. Баллы по исходному заданию: 15 F + 15 T + 10 S + 20 C = 60. Звёздочные баллы доступны, только если F+T ≥ 25/30. Ниже статус «в коде» не означает, что функция уже прошла тест на телефоне.

| Пункт | Механизм и главные файлы | Что показать преподавателю | Что объяснить и где риск |
|---|---|---|---|
| **F1 (5)** | `Editor.kt`, `DiaryViewModel.updateText/save`, `RussianMoodModel.predict`, `EntryDao.insertNew` | RU/EN текст → авто тон → ручная поправка → сохранить | debounce 550 мс, ручной `manualTone`, итоговый инференс; модель ошибается |
| **F2 (5)** | `CalendarScreen`, `StatsScreen`, `EntryDao.daily/totals/observe` | календарь, графики недели/месяца, фильтры | SQL AVG/COUNT, отличия числа записей и дней, фильтр по тону/тегу |
| **F3 (5)** | `Editor`, `HomeScreen`, `SavedTagSelector`, `LocalVault`, `EntryDao`, `StatsScreen` | тег/эмодзи, 1 фото, поиск, редактирование, Undo и итоги | фото AES-GCM; ID защищает другие записи; Snackbar Undo |
| **T1 (5)** | `RussianMoodModel`, `ModelEvaluation`, `AndroidManifest.xml` | авиарежим, `ONNX (RU/EN)`, время и размер | Default-диспетчер, no INTERNET, локальные assets; fallback ≠ ONNX |
| **T2 (5)** | `MainActivity`, `PinGate`, `LocalVault`, `BackupCodec` | PIN/биометрия/Recents, объяснить ключи | AES Keystore-обёртка, SQLCipher, FLAG_SECURE, разница UI-gate и крипто-авторизации |
| **T3 (5)** | `EntryDao.daily/totals/insights`, `DiaryRepository.benchmarkThousand`, Android-тесты | 1000 записей, быстрая статистика, тест миграции | SQL-агрегаты, диспетчер IO, миграция и её фактический результат |
| **S1 (5)** | `SettingsScreen`, `BackupCodec`, `DiaryRepository.import/export` | архив → удалить приложение → поставить → импортировать | `.mae` защищён отдельным паролем, заменяет текущие записи; проверить фото |
| **S2 (5)** | `Reminders`, `ReminderWorker`, `QuickReplyReceiver` | локальное уведомление и ввод из шторки | WorkManager может задержать уведомление; это выбранная ветвь «или» |
| **C1 (2)** | Git + `README`, Gradle wrapper, CI | чистый `git clone`/Gradle, `git log` | история реальных коммитов — ответственность пользователя, не генерируется ZIP |
| **C2 (1)** | `README.md`, `docs/*` | открыть обзор, архитектуру и ограничения | объяснить цель, сборку, зависимости |
| **C3 (1)** | `docs/AGENT_LOG.md` | 3–5 настоящих промптов и реальный случай исправления ошибки | не приписывать ИИ тесты, которых он не запускал |
| **C4 (1)** | `MoodApp`, `DiaryViewModel.back` | 4 вкладки, редактор/день, Back | экран `page`, маршруты home→calendar→day→edit→day |
| **C5 (1)** | Room/SQLCipher/`LocalVault` | запись → перезапуск → запись осталась | Flow читает базу, не только UI-состояние |
| **C6 (3)** | `MoodApp`, `HomeScreen`, `DayScreen`, ViewModel | loading/empty/error + авиарежим | отдельно проверить каждый главный экран на устройстве |
| **C7 (2)** | `DiaryViewModel`, `DraftRow`, `MainActivity.onStop` | черновик и фото → фон/поворот → восстановление | SavedStateHandle только для навигации; текст в SQLCipher; риск последних 450 мс |
| **C8 (1)** | Compose `FlowRow`, адаптивные поля, Theme | тёмная тема и шрифт 1,3× | UI-тест нужен на устройстве; не обещать неподтверждённое |
| **C9 (3)** | `Editor` → VM → Repo → DAO | нажатие «Сохранить» по цепочке вызовов | ответственность каждого слоя; меньше связи UI с БД |
| **C10 (3)** | `MoodLogicTest`, Gradle | запустить `:app:testDebugUnitTest` | объяснить один содержательный тест и предотвращённый баг |
| **C11 (1)** | `.gitignore`, `AndroidManifest`, `Dispatchers.IO/Default` | проверить секреты и потоки, merged manifest | отсутствие паролей в Git; main thread без блокирующих операций |
| **C12 (1)** | `README`, `CODE_GUIDE`, защита устно | почему Compose/Room/SQLCipher/Keystore/ONNX | назвать альтернативы и ограничения, не только достоинства |

## Приоритет фактических проверок

1. **Действительно собери приложение** с Gradle (C1/C10).
2. **Выполни** тест Android миграций и открой реальную зашифрованную базу (T3).
3. **Зайди по отпечатку** и покажи Recents (T2).
4. **Восстанови** архив после удаления приложения (S1); перед этим сделай безопасную копию.
5. **Пройди** проверку шрифта 1,3×, поворота, фона, ошибок (C6–C8).
6. **Замерь** модель и базу на телефоне; сохрани значения и устройство (T1/T3).
