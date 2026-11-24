## Где находится код

| Назначение | Основные файлы |
|---|---|
| GPS / геозоны / расстояния | `AndroidZoneEventSource.kt`, `LocationZoneManager.kt`, `ZoneEngine.kt`, `GeoMath.kt` |
| SQLite и модели | `AnchorDatabase.kt`, `GeoAnchor.kt`, `AnchorCategory.kt` |
| Камера и экран | `MainActivity.kt`, `GeoArOverlayView.kt`, `PlaneOverlayView.kt` |
| Опоры OpenCV / многометочный режим | `OptionalPlaneTracker.kt`, `MultiSurfaceTracker.kt`, `PlaneGeometry.kt` |
| 3D рендер | `GeoScenePlanner.kt`, `GeoGlRenderer.kt`, `GeoGlSurfaceView.kt`, `GeoObjMesh.kt` |
| Нативный ARCore | `ArCorePlaneActivity.kt`, `ArCorePlaneRenderer.kt` |
| Подписи, интерфейс и журнал | `AnchorGuideView.kt`, `AnchorGuidance.kt`, `JournalActivity.kt`, `AnchorEditorDialog.kt` |
