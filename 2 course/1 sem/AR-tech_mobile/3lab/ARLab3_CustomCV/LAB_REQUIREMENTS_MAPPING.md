# Соответствие проекта заданию лабораторной №3AR

| Требование лабораторной | Статус | Где реализовано |
|---|---|---|
| Распознавание плоскости | Выполнено | `captureReference()`, `trackReferencePlane()`, `estimateModel()`, `updatePlaneHomography()` |
| Расположение объекта на плоскости через Anchor | Выполнено концептуально через собственный Anchor | `CustomARAnchor`, `placeAtCenter()`, `currentPixelToUv()`, `projectUv()` |
| Удаление указанного объекта | Выполнено | `deleteSelected()` |
| Поворот указанного объекта | Выполнено | `rotateSelected()` |
| Масштаб указанного объекта | Выполнено | `scaleSelected()` |
| Изменение положения объекта | Выполнено | `moveSelected()`, `moveLeft/Right/Up/Down()` |
| Запрет пересечения объектов | Выполнено | `intersectsOther()` |
| Соединение близких объектов | Не реализовано | Не требуется, так как дополнительные возможности уже выполнены другими пунктами |
| Движение по траектории/за курсором-камерой | Не реализовано | Не требуется |
| Изменение внешнего вида при взаимодействии | Выполнено | `drawCube(..., selected)` |

## Почему Anchor собственный

Изначально были проверены два штатных пути:

1. **Google ARCore** — на используемом Huawei не удалось использовать нормальный Google Play Services for AR runtime.
2. **Huawei AR Engine** — AREngineServer и WorldAR удалось запустить, но в реальном тесте на этом устройстве нужные плоскости не выдавались (`Planes: 0`).

Поэтому была реализована независимая от vendor AR runtime система:

```text
ORB -> Matching -> RANSAC -> Homography -> CustomARAnchor
```

`CustomARAnchor` хранит постоянную точку `u/v` в системе координат найденной плоскости. По функции это Anchor planar tracker-а: виртуальный объект остаётся связан с одним и тем же местом реальной поверхности при движении камеры.

Если проверка требует буквально `com.google.ar.core.Anchor` или Huawei `ARAnchor`, для такого варианта нужно устройство с реально работающим соответствующим World Tracking SDK.

## Основная последовательность программы

```text
MainActivity.onCreate()
  -> OpenCVLoader.initLocal()
  -> VisualPlaneTracker()
  -> CAMERA permission
  -> JavaCameraView
  -> MainActivity.onCameraFrame()
  -> VisualPlaneTracker.process()
```

## Последовательность распознавания поверхности

```text
requestCapturePlane()
  -> captureReference()
  -> ORB keypoints/descriptors
  -> trackReferencePlane()
  -> ratioMatches()
  -> mutual matching
  -> RANSAC findHomography()
  -> validateQuad()/coverage/temporal checks
  -> updatePlaneHomography()
```

## Последовательность установки объекта

```text
placeAtCenter()
  -> currentPixelToUv()
  -> new CustomARAnchor(u, v)
  -> intersectsOther()
  -> anchors.add()
  -> drawAnchors()
  -> drawCube()
```
