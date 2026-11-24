# FindIt — исправленный Xcode-проект (indiv)

## Что исправлено

В присланном архиве **не было ни одного файла с `@main`**, поэтому Xcode выдавал `Undefined symbol: _main` при линковке.
В `indiv/indivApp.swift` добавлена одна точка входа `@main struct indivApp: App`, создающая `ContentView()`.
Исходный `indiv.xcodeproj` сохранён (не пересоздавался), поскольку его структура синхронизируемой папки корректна.
Добавлена переносимая схема `indiv` (`xcshareddata/xcschemes`). Минимальная iOS снижена с 26.2 до 17.0.
В настройки Info.plist добавлены описания доступа к камере, геолокации, фото и локальной сети.
Python-сервер вынесен из папки исходников iOS в корень проекта `backend/`.

## Быстрый запуск

1. Скопируй папку `indiv` из архива на Mac (лучше в новую директорию, чтобы не смешать со старыми файлами).
2. Открой `indiv/indiv.xcodeproj` двойным нажатием.
3. В Xcode выбери **Scheme: indiv**, **Destination: iPhone Simulator**.
4. Выполни **Product → Clean Build Folder** (`⇧⌘K`), потом **Product → Build** (`⌘B`) и **Run** (`⌘R`).
5. Если Xcode предложит Signing: для симулятора подпись обычно не нужна; для реального iPhone укажи свой Team в **Signing & Capabilities**.

Если проект не видно в списке схем, открой **Product → Scheme → Manage Schemes** и проверь схему `indiv`.

В `indiv/indivApp.swift` находится запуск приложения; `ContentView.swift` создаёт `DataStore`, `08_UI/RootView.swift` показывает четыре вкладки.

## Проверка сборки на Mac

Из корня (где `indiv.xcodeproj`):

```bash
chmod +x check_build.command
./check_build.command
```

Скрипт запустит проверку конфигурации Xcode и настоящую сборку под iOS Simulator без подписи. Лог будет сохранён как `build-check.log`.

## Модули

- `01_Domain` — объявления, фильтры и валидация.
- `02_Services` — геолокация, сеть, уведомления.
- `03_Security` — идентификатор устройства и Keychain.
- `04_Store` — центральный `DataStore`, хранение и синхронизация.
- `05_Network` — REST-клиент и `URLSessionDelegate`.
- `06_Persistence` — Core Data, JPEG-кэш, избранное, необязательный iCloud.
- `07_Design` — цвета и общие UI-элементы.
- `08_UI` — лента, карта, избранное, профиль, формы.
- `backend/server.py` — отдельный учебный Python-сервер.

## Запуск учебного сервера (необязательно)

В отдельном Terminal из корня проекта:

```bash
python3 backend/server.py --host 127.0.0.1 --port 8765 --data backend/data
```

Для симулятора серверный адрес в настройках приложения: `http://127.0.0.1:8765/api`.
Сервер не нужен для создания и просмотра локальных объявлений. Для публикации в сети используйте HTTPS.

### Если HTTP на localhost блокируется ATS

В Xcode в **TARGETS → indiv → Info** добавь `App Transport Security Settings` (Dictionary) и внутри `Allow Local Networking` = YES. Не включай `Allow Arbitrary Loads` для всех доменов. Если клиент использует только HTTPS, это не требуется.

## Ограничения проверок

Синтаксический разбор Swift и проверка структуры Xcode не заменяют компиляцию под iOS SDK. В среде подготовки архива нет Xcode, поэтому итоговую сборку и запуск проверяет `check_build.command` на твоём Mac.
По умолчанию iCloud KVS отключён, чтобы приложение работало без Cloud entitlements; его нужно отдельно подключить для получения соответствующего балла.
