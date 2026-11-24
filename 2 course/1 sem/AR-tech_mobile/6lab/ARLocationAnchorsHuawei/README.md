## Где находится код

| Назначение | Основные файлы |
|---|---|
| GPS / геозоны / расстояния | `AndroidZoneEventSource.kt`, `LocationZoneManager.kt`, `ZoneEngine.kt`, `GeoMath.kt` |
| SQLite и модели | `AnchorDatabase.kt`, `GeoAnchor.kt`, `AnchorCategory.kt` |
| Камера и экран | `MainActivity.kt`, `GeoArOverlayView.kt`, `PlaneOverlayView.kt` |
| Опоры OpenCV / многометочный режим | `OptionalPlaneTracker.kt`, `MultiSurfaceTracker.kt`, `PlaneGeometry.kt` |
| 3D рендер | `GeoScenePlanner.kt`, `ArEdgeGuide.kt`, `GeoGlRenderer.kt`, `GeoGlSurfaceView.kt`, `GeoObjMesh.kt` |
| Нативный ARCore | `ArCorePlaneActivity.kt`, `ArCorePlaneRenderer.kt` |
| Подписи, интерфейс и журнал | `AnchorGuideView.kt`, `AnchorGuidance.kt`, `JournalActivity.kt`, `AnchorEditorDialog.kt` |


## Новые файлы
ArEdgeGuide.kt -- Расчёт направления стрелок к AR-якорям

## Изменённые файлы
MainActivity.kt -- Управление поиском, подсказками и кнопками
GeoArOverlayView.kt -- Стрелки, рамки, визуальные подсказки
GeoScenePlanner.kt -- Поддержка расчёта положения объектов
ArCorePlaneActivity.kt -- UI для режима ARCore
ArCorePlaneRenderer.kt -- Определение направления к AR-якорям



### **1. Где реализованы стрелки**

| Файл                     | За что отвечает                                                |
| ------------------------ | -------------------------------------------------------------- |
| `ArEdgeGuide.kt`         | Рассчитывает точное направление стрелки относительно камеры.   |
| `GeoArOverlayView.kt`    | Рисует стрелки на экране и скрывает их при появлении объекта.  |
| `GeoScenePlanner.kt`     | Определяет, какие метки видны, а какие находятся вне кадра.    |
| `ArCorePlaneRenderer.kt` | Получает положение реальных ARCore-якорей относительно камеры. |
| `ArCorePlaneActivity.kt` | Показывает стрелки и кнопки в режиме ARCore.                   |

### **2. Как работают якоря**

| Файл                     | Назначение                                                 |
| ------------------------ | ---------------------------------------------------------- |
| `GeoAnchor.kt`           | Описывает метку: ID, координаты, название, тип привязки.   |
| `AnchorDatabase.kt`      | Сохраняет метки в SQLite.                                  |
| `MultiSurfaceTracker.kt` | Повторно распознаёт поверхности через OpenCV ORB.          |
| `GeoScenePlanner.kt`     | Вычисляет положение сохранённых меток относительно камеры. |
| `ArCorePlaneRenderer.kt` | Создаёт настоящие ARCore-якоря на обнаруженных плоскостях. |

**Главное про ID:** каждая сохранённая метка имеет уникальный `id` типа `Long`. По нему приложение связывает запись SQLite, 3D-кролика и стрелку.

**Важно:** GPS-метка — это географическая привязка, а не физический ARCore-якорь. Настоящие ARCore-якоря отслеживаются в пределах текущей AR-сессии.