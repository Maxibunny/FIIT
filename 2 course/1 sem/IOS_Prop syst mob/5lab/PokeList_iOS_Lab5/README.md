# Лабораторная работа №5 (iOS) — The List / PokéList

**Тема:** REST API, список элементов, получение подробных данных, обработка отсутствия сети.
**Технологии:** Swift 5, SwiftUI, Foundation (`URLSession`), Network (`NWPathMonitor`), `Codable`, `async/await`, `UserDefaults`, файловый JSON-кеш.
**Платформа:** iOS 16.0 и новее. **Проект:** `PokeList.xcodeproj`.

Проект написан специально для задания **Assignment #5: The List**. Используется **PokéAPI**: https://pokeapi.co/docs/v2. Нет платных сервисов, ключей API, зависимостей CocoaPods/SPM или Firebase.

## 1. Как открыть и запустить

1. Распаковать ZIP целиком (не вынимать отдельно только файлы `.swift`).
2. На Mac открыть `PokeList.xcodeproj` двойным нажатием в Xcode 15 или новее.
3. В левом верхнем углу выбрать схему **PokeList** и любой iPhone Simulator, доступный в вашей версии Xcode.
4. Нажать **▶ Run** или `Cmd + R`.
5. Для запуска на физическом iPhone открыть **TARGETS → PokeList → Signing & Capabilities**, выбрать свою **Team** и при необходимости изменить **Bundle Identifier** `com.example.pokelistlab5` на уникальный.
6. Первый запуск требует интернет. После успешной загрузки список можно просматривать офлайн.

> На Linux проверить настоящую сборку iOS-приложения нельзя: нужен macOS, Xcode и iOS Simulator/устройство. Код проверен статически, но **успешную сборку и работу в Xcode без запуска на Mac подтвердить нельзя**.

### Если Xcode пишет Signing for PokeList requires a development team

Для симулятора обычно достаточно выбрать симулятор как Destination. Для телефона укажите Apple Team в `Signing & Capabilities`. Бесплатная персональная команда Apple ID тоже подходит для локальной установки с обычными ограничениями Apple.

## 2. Что реализовано

| Условие задания | Где реализовано |
|---|---|
| Получить данные из REST API | `Networking/PokemonAPI.swift`: GET `/pokemon/` |
| Динамически показать список | `Views/CatalogView.swift`: `List` + `ForEach` из ответа сервера |
| Показать подробности выбранной записи | `Views/PokemonDetailView.swift`: GET `/pokemon/{id}/`, `NavigationLink` |
| Сообщить пользователю об отсутствии интернета | `Networking/NetworkMonitor.swift` + `Views/SharedViews.swift`: `NetworkBanner`; ошибки `URLSession` |

Дополнительно реализованы: поиск по всему загруженному каталогу (имя/номер), сортировка по имени/номеру, свайп вниз для обновления, индикаторы загрузки, экран ошибки и кнопка повторной попытки, оформление типов покемонов, статистика, рост, вес, способности, изображения, вкладка избранного, сохранение списка и открытых карточек на устройстве.

## 3. Как проверить приложение по шагам

1. Включить сеть, открыть **Покедекс**. Появится индикатор, затем имена и изображения покемонов.
2. Прокрутить список: строки созданы из JSON PokéAPI, а не прописаны вручную.
3. В поиске ввести `pikachu` либо `25`. Можно найти элемент, даже если он был далеко в списке.
4. Нажать **Pikachu**: откроется детальная карточка с изображением, типом, ростом, весом, статистикой и способностями.
5. Нажать звезду справа сверху, перейти во вкладку **Избранное**. Покемон сохранён.
6. Вернуться в каталог и потянуть список вниз: это новый запрос к серверу.
7. **Проверка без интернета:** после того, как загрузились каталог и карточка, выключить Wi-Fi и сотовую сеть в симуляторе/на устройстве (или отключить сеть на Mac, если используется симулятор). Откройте приложение повторно. Появится плашка «Нет соединения...», но сохранённый список останется доступным. Откройте ранее просмотренную карточку: её текстовые поля сохранены.
8. **Первый запуск без интернета:** чтобы проверить пустое состояние, удалите приложение с симулятора, установите заново, отключите интернет и запустите. Появятся понятная ошибка и кнопка «Повторить».

**Ограничение офлайна:** на диск сохраняются **JSON списка и ранее открытых деталей**. Фотографии подгружаются отдельно через HTTPS (`AsyncImage`) и не гарантируются при отсутствии сети: вместо них показывается системная заглушка. Новые карточки без предварительной загрузки тоже требуют интернет. `NWPathMonitor` проверяет доступность сетевого маршрута, а не гарантирует доступность серверов PokéAPI; поэтому ошибки запроса показываются отдельно.

## 4. Структура файлов

```text
PokeList_iOS_Lab5/
├── PokeList.xcodeproj/           — проект Xcode и общая схема запуска
├── PokeList/
│   ├── App/
│   │   └── PokeListApp.swift     — точка входа, общие сервисы
│   ├── Models/
│   │   └── Pokemon.swift         — модели JSON каталога и карточки
│   ├── Networking/
│   │   ├── PokemonAPI.swift      — HTTP-запросы + ошибки
│   │   └── NetworkMonitor.swift  — наблюдение за наличием сети
│   ├── Persistence/
│   │   ├── PokemonCache.swift    — кеш JSON на диске
│   │   └── FavoritesStore.swift  — избранное через UserDefaults
│   ├── ViewModels/
│   │   ├── CatalogViewModel.swift
│   │   └── PokemonDetailViewModel.swift
│   ├── Views/
│   │   ├── RootView.swift
│   │   ├── CatalogView.swift
│   │   ├── FavoritesView.swift
│   │   ├── PokemonDetailView.swift
│   │   ├── SharedViews.swift
│   │   └── PokemonAppearance.swift
│   └── Resources/Assets.xcassets/  — значок и цвет приложения
├── PokeListTests/
│   └── PokeListTests.swift       — тесты разбора JSON и моделей
├── docs/
│   └── DEFENSE.md               — объяснение и вопросы для защиты
└── README.md
```

## 5. Как устроен поток данных

```text
Пользователь запускает приложение
        |
        v
PokeListApp -> RootView -> CatalogView
        |                       |
        |                       v
        |                 CatalogViewModel
        |                  |           |
        v                  v           v
NetworkMonitor        PokemonCache  PokemonAPI
  (NWPathMonitor)      (JSON с диска)  |
        |                  |           v
        |                  |        URLSession
        |                  |           |
        |                  |           v
        |                  |     HTTPS PokéAPI /pokemon/
        |                  |           |
        |                  <------ PokemonPage
        |                       |
        +----> NetworkBanner    v
                         @Published items -> List/ForEach
                                          |
                                          v
                                       нажатие
                                          |
                                          v
                                   PokemonDetailView
                                          |
                                          v
                                PokemonDetailViewModel
                                          |
                               кеш + /pokemon/{id}/
                                          |
                                          v
                                PokemonDetails -> карточка
```

- `struct`-модели соответствуют полям JSON; `JSONDecoder` автоматически заполняет поля. Там, где имена отличаются (`base_experience`, `front_default`, `official-artwork`), используются `CodingKeys`.
- `ViewModel` с `@MainActor` отвечает за изменения `@Published` переменных; SwiftUI перестраивает нужные участки интерфейса при их изменении.
- `URLSession.data(for:) async throws` выполняет запрос асинхронно, не блокируя главный поток; `try/await` позволяет одновременно обрабатывать ошибки.
- `NavigationLink(value:)` передаёт `PokemonSummary` выбранной строки; `.navigationDestination(for:)` создаёт `PokemonDetailView`.
- `.task` начинает начальную загрузку при показе экрана, `.refreshable` делает повторный запрос при свайпе вниз.
- `NetworkMonitor` подписывается на системные изменения сети; в обработчике `Task { @MainActor ... }` безопасно изменяет состояние, наблюдаемое UI.
- `PokemonCache` хранит копию *полученных данных*, а не подменяет запрос к API. Сбой не удаляет ранее сохранённые сведения.
- `FavoritesStore` обновляет массив избранного и сохраняет его через `UserDefaults`; `.environmentObject(...)` делает единое избранное доступным всем экранам.

## 6. REST API и примеры запросов

**Каталог:**

```http
GET https://pokeapi.co/api/v2/pokemon/?offset=0&limit=2000
```

Поля: `results[]` (поля `name`, `url`), `next` (адрес следующей страницы или `null`). Если `next` есть, `CatalogViewModel` загрузит следующую страницу. Значение 2000 — размер страницы, **не фиксированное количество покемонов**.

**Один покемон:**

```http
GET https://pokeapi.co/api/v2/pokemon/25/
```

Читаются: `id`, `name`, `height` (дециметры), `weight` (гектограммы), `base_experience`, `types`, `abilities`, `stats`, `sprites`. Например, перевод единиц измерения делается в модели: `height / 10` даёт метры, `weight / 10` даёт килограммы.

**Спрайты списка:** `https://raw.githubusercontent.com/PokeAPI/sprites/master/sprites/pokemon/25.png`.
Ссылка на изображения: https://github.com/PokeAPI/sprites .

## 7. Тесты

В Xcode выбрать **Product → Test** (`Cmd + U`). Файл `PokeListTests/PokeListTests.swift` содержит тесты преобразования ссылок в номера, декодирования ответа каталога и карточки, а также сохранения структуры JSON. Тесты не делают запросов в интернет.

## 8. Почему приложенные примеры не скопированы

- `schedule 5.zip` иллюстрирует табличное представление и загрузку данных на более старом UIKit-подходе.
- `firebase-test.zip` показывает работу с Firebase; **для данного задания Firebase не требуется**, поэтому в этот проект не перенесены никакие ключи, конфигурации и приватные настройки.
- Здесь использованы современные нативные API, совместимые с описанным заданием, без сторонних зависимостей.

## 9. Документация и источники

- PokéAPI — API, объекты Pokémon и пагинация: https://pokeapi.co/docs/v2
- PokéAPI sprites — источник миниатюр: https://github.com/PokeAPI/sprites
- Apple — загрузка URL: https://developer.apple.com/documentation/foundation/urlsession
- Apple — мониторинг сети: https://developer.apple.com/documentation/network/nwpathmonitor
- Apple — навигация SwiftUI: https://developer.apple.com/documentation/swiftui/navigationstack
- Apple — Swift Concurrency: https://developer.apple.com/documentation/swift/concurrency

## 10. Что можно изменить

- Цвет интерфейса: `Assets.xcassets/AccentColor.colorset/Contents.json`.
- Названия и оформление типов: `Views/PokemonAppearance.swift`.
- Количество записей в одном сетевом запросе: `pageSize` в `CatalogViewModel.swift`.
- Логику и текст ошибки сети: `Networking/NetworkMonitor.swift` и `Networking/PokemonAPI.swift`.
- Дизайн строк/карточки: `Views/PokemonRow` в `SharedViews.swift` и `PokemonDetailView.swift`.

Все исходники снабжены поясняющими комментариями **на русском языке**.
