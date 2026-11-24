# Лабораторная №4AR — Image Tracking + настоящий OpenGL ES 3D

Приложение распознаёт заранее известную плоскую метку камерой Android, вычисляет её 3D pose через OpenCV и после распознавания **реально рендерит OBJ-модель через OpenGL ES 2.0 / GPU**.

Проект рассчитан в том числе на Huawei P Smart 2021 и не требует ARCore / Google Play Services for AR.

## Что изменено относительно старой версии

Старая версия вручную проектировала вершины OBJ в пиксели и рисовала полигоны через Android `Canvas`. Эта схема полностью убрана.

Теперь цепочка такая:

```text
CameraX
  ↓
ImageAnalysis (Y-plane)
  ↓
OpenCV: ORB -> BFMatcher -> RANSAC/Homography -> solvePnP
  ↓
TrackingResult (R, t, fx, fy, cx, cy)
  ↓
OpenGlArView (GLSurfaceView + EGL context)
  ↓
ArOpenGlRenderer
  ↓
OpenGL ES 2.0 shaders + depth buffer
  ↓
GLES20.glDrawArrays(GL_TRIANGLES, ...)
  ↓
GPU
```

Для модели **не используется `Canvas.drawPath()` или другой Android 2D renderer**.

## 3D-модель

Используется отдельный внешний OBJ:

```text
app/src/main/assets/stanford_bunny_opengl.obj
```

Это упрощённый Stanford Bunny:

- 2503 исходные вершины;
- 4968 треугольников;
- средняя сложность для мобильной лабораторной;
- модель не генерируется приложением.

Источник и пояснение лежат в:

```text
docs/MODEL_SOURCE.md
```

`ObjGlMesh.kt` читает OBJ, центрирует его, ставит нижнюю точку на плоскость метки и приводит модель примерно к 10.5 см по высоте. Для каждого треугольника вычисляется нормаль, после чего позиции и нормали помещаются в `FloatBuffer`.

## Где находится настоящий OpenGL

### `OpenGlArView.kt`

Создаёт настоящий `GLSurfaceView` и EGL/OpenGL ES context:

```kotlin
setEGLContextClientVersion(2)
setRenderer(arRenderer)
```

View прозрачный и расположен поверх CameraX preview.

### `ArOpenGlRenderer.kt`

Главный OpenGL renderer. Здесь находятся:

- vertex shader;
- fragment shader;
- depth test;
- projection matrix из параметров реальной камеры;
- преобразование OpenCV pose -> OpenGL coordinates;
- пользовательские matrix rotate/scale;
- передача `FloatBuffer` в vertex attributes;
- настоящий draw call:

```kotlin
GLES20.glDrawArrays(
    GLES20.GL_TRIANGLES,
    0,
    mesh.drawVertexCount
)
```

Это ключевая строка, подтверждающая GPU/OpenGL-отрисовку модели.

### `ObjGlMesh.kt`

Загружает `stanford_bunny_opengl.obj` и подготавливает vertex/normal buffers для OpenGL.

## Image Tracking

### `MainActivity.kt`

Запускает CameraX, получает кадры, передаёт их в `ImageTracker` и отправляет успешный `TrackingResult` в `OpenGlArView`.

### `ImageTracker.kt`

Выполняет:

1. ORB keypoints/descriptors;
2. BFMatcher + Lowe ratio test;
3. RANSAC + Homography;
4. нахождение четырёх углов метки;
5. `solvePnP`;
6. получение rotation/translation метки относительно камеры.

### `TrackingModels.kt`

Содержит `TrackingResult`, включая:

```text
rotation
translation
fx, fy, cx, cy
frameWidth / frameHeight
```

Эти данные используются OpenGL renderer для построения настоящих 3D-матриц.

## Управление

Когда метка распознана:

- горизонтальный свайп — вращение модели;
- вертикальный свайп — наклон;
- pinch — масштаб;
- тап — смена цвета материала;
- кнопка `Сброс 3D` — исходное состояние.

Все пользовательские повороты/масштаб выполняются через `android.opengl.Matrix` перед `glDrawArrays`.

## Главные файлы

```text
MainActivity.kt
    CameraX + передача TrackingResult в OpenGL

ImageTracker.kt
    ORB / Homography / solvePnP

OpenGlArView.kt
    GLSurfaceView, EGL context, touch interaction

ArOpenGlRenderer.kt
    shaders, projection, depth test, GLES20.glDrawArrays

ObjGlMesh.kt
    OBJ -> FloatBuffer

TrackingModels.kt
    pose/intrinsics между OpenCV и OpenGL

MarkerConfig.kt
    физический размер метки

assets/marker_target.png
    эталон Image Tracking

assets/stanford_bunny_opengl.obj
    внешняя 3D-модель
```

## Что сказать преподавателю

> В предыдущей версии модель вручную проецировалась и рисовалась через Android Canvas. Я заменил этот renderer на настоящий OpenGL ES 2.0. CameraX и OpenCV по-прежнему отвечают за распознавание метки и solvePnP, но полученная pose теперь преобразуется в OpenGL model-view/projection matrices. OBJ загружается в FloatBuffer, проходит vertex и fragment shaders и отправляется на GPU вызовом GLES20.glDrawArrays(GL_TRIANGLES). Для проверки используется отдельная модель Stanford Bunny на 2503 вершины и 4968 треугольников.
