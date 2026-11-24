package com.example.arimagegallery

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Прозрачный AR-слой, который лежит ПОВЕРХ PreviewView.
 *
 * Здесь важно понимать отличие от обычной «наклейки PNG поверх камеры»:
 * - end_crystal.obj содержит реальные 3D-вершины и несколько материалов;
 * - ImageTracker отдаёт pose распознанной плоскости;
 * - каждая вершина OBJ переводится из координат модели -> координаты камеры -> пиксели;
 * - треугольники сортируются по глубине и получают простое освещение.
 *
 * Поэтому при наклоне метки меняются перспектива и видимые грани модели.
 */
class ArOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    /**
     * Одна 3D-вершина после projection.
     * x/y — координаты на Android View, cameraX/Y/Z нужны для depth и освещения.
     */
    private data class ProjectedVertex(
        val x: Float,
        val y: Float,
        val cameraX: Double,
        val cameraY: Double,
        val cameraZ: Double
    )

    /** Подготовленный к отрисовке треугольник модели. */
    private data class DrawableTriangle(
        val a: ProjectedVertex,
        val b: ProjectedVertex,
        val c: ProjectedVertex,
        val depth: Double,
        val brightness: Double,
        val materialName: String
    )

    /** OBJ читается один раз при создании View, а не на каждом кадре. */
    private val mesh: Mesh3D = ObjModel.load(context, "end_crystal.obj")

    // Paint для заливки полигонов модели.
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    // Тонкий контур делает low-poly форму визуально понятнее на реальной камере.
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density * 1.1f
        color = Color.argb(115, 20, 20, 20)
    }

    // Зелёный контур показывает преподавателю, что трекер действительно нашёл метку.
    private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density * 2.2f
        color = Color.rgb(76, 230, 130)
    }

    // Центральная белая точка — дополнительный визуальный ориентир pose.
    private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }

    /**
     * Последний подтверждённый TrackingResult приходит из analyzer-потока.
     * @Volatile нужен, потому что чтение происходит UI-потоком внутри onDraw().
     */
    @Volatile
    private var tracking: TrackingResult? = null

    // Пользовательские преобразования 3D-модели. Они НЕ влияют на сам Image Tracking.
    //
    // modelYawDeg   — свободное вращение на 360° вокруг локальной оси Z
    //                 (нормаль к метке). Управляется горизонтальным свайпом.
    // modelPitchDeg — наклон вокруг локальной оси X. Управляется вертикальным
    //                 свайпом и ограничен, чтобы модель не переворачивалась
    //                 полностью сквозь плоскость метки.
    private var modelYawDeg = 0.0
    private var modelPitchDeg = 0.0
    private var modelScale = 1.0
    private var energyColorIndex = 0

    /** Максимальный пользовательский наклон вперёд/назад. */
    private val maxPitchDeg = 70.0

    /**
     * Tap меняет только "энергию" сердцевины кристалла.
     * Каркас и основание при этом сохраняют свои материалы.
     *
     * Первый цвет — характерный яркий розово-пурпурный,
     * остальные нужны для наглядной демонстрации интерактивности на защите.
     */
    private val crystalEnergyPalette = intArrayOf(
        Color.rgb(242, 86, 218),
        Color.rgb(163, 96, 255),
        Color.rgb(72, 204, 255),
        Color.rgb(106, 236, 167)
    )

    /**
     * Экранный bounding box последней нарисованной модели.
     * Жесты начинаются только если ACTION_DOWN попал внутрь этого прямоугольника.
     */
    private var modelBounds = RectF()
    private var dragActive = false
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var accumulatedMovement = 0f

    /** Pinch gesture меняет только scale модели, не scale камеры/PreviewView. */
    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                modelScale = (modelScale * detector.scaleFactor).coerceIn(0.55, 1.8)
                invalidate()
                return true
            }
        }
    )

    /** Вызывается MainActivity после успешного кадра ImageTracker. */
    fun setTrackingResult(result: TrackingResult) {
        tracking = result
        postInvalidateOnAnimation()
    }

    /** Вызывается после нескольких подряд неудачных кадров: скрываем старую pose. */
    fun clearTracking() {
        tracking = null
        modelBounds.setEmpty()
        postInvalidateOnAnimation()
    }

    /** Кнопка «Сброс 3D» возвращает объект к исходному виду. */
    fun resetModelInteraction() {
        modelYawDeg = 0.0
        modelPitchDeg = 0.0
        modelScale = 1.0
        energyColorIndex = 0
        invalidate()
    }

    /**
     * Главный render-pass.
     * Canvas здесь используется как лёгкий учебный software renderer поверх камеры.
     */
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val result = tracking ?: return
        if (width == 0 || height == 0) return

        /*
         * ImageTracker работает в координатах анализируемого CameraX кадра,
         * а Canvas — в координатах View. PreviewView настроен FIT_CENTER,
         * поэтому применяем ту же формулу масштаба и центрирования.
         */
        val previewScale = min(
            width.toDouble() / result.frameWidth.toDouble(),
            height.toDouble() / result.frameHeight.toDouble()
        )
        val offsetX = (width - result.frameWidth * previewScale) / 2.0
        val offsetY = (height - result.frameHeight * previewScale) / 2.0

        // Сначала рисуем подтверждённые границы самой метки.
        drawMarkerBorder(canvas, result, previewScale, offsetX, offsetY)

        // Синус/косинус пользовательских поворотов одинаковы для всех вершин,
        // поэтому считаем их один раз на кадр, а не внутри map для каждой вершины.
        val yawRad = Math.toRadians(modelYawDeg)
        val pitchRad = Math.toRadians(modelPitchDeg)
        val cosYaw = cos(yawRad)
        val sinYaw = sin(yawRad)
        val cosPitch = cos(pitchRad)
        val sinPitch = sin(pitchRad)

        // Переводим все OBJ-вершины в экранные координаты.
        val transformed = mesh.vertices.map { vertex ->
            // 1. Пользовательский масштаб. Начало координат OBJ находится у основания,
            // поэтому оно одновременно служит естественным pivot для наклона.
            val scaledX = vertex.x * modelScale
            val scaledY = vertex.y * modelScale
            val scaledZ = vertex.z * modelScale

            /*
             * 2. Вертикальный свайп: наклон вокруг локальной оси X.
             *
             * Матрица Rx:
             *   x' = x
             *   y' = y*cos(a) - z*sin(a)
             *   z' = y*sin(a) + z*cos(a)
             *
             * Так пользователь может увидеть верх/низ и объём кристалла.
             */
            val pitchedX = scaledX
            val pitchedY = scaledY * cosPitch - scaledZ * sinPitch
            val pitchedZ = scaledY * sinPitch + scaledZ * cosPitch

            /*
             * 3. Горизонтальный свайп: вращение вокруг локальной Z-оси.
             * Оно остаётся неограниченным и может проходить полные 360°.
             *
             * Сначала применяется pitch, затем yaw. Такое разделение делает
             * диагональный свайп комбинацией двух независимых движений.
             */
            val modelX = pitchedX * cosYaw - pitchedY * sinYaw
            val modelY = pitchedX * sinYaw + pitchedY * cosYaw
            val modelZ = pitchedZ

            // 4. Pose метки + pinhole projection камеры.
            toCameraAndProject(
                modelX,
                modelY,
                modelZ,
                result,
                previewScale,
                offsetX,
                offsetY
            )
        }

        // Если хотя бы одна вершина оказалась за камерой/некорректной — пропускаем кадр.
        if (transformed.any { it == null }) return
        val projected = transformed.filterNotNull()

        // Создаём список видимых треугольников с depth и освещением.
        val triangles = mesh.triangles.mapNotNull { face ->
            val indices = face.indices

            if (indices.size != 3 || indices.any { it !in projected.indices }) {
                return@mapNotNull null
            }

            val a = projected[indices[0]]
            val b = projected[indices[1]]
            val c = projected[indices[2]]

            // cameraZ <= 0 означает точку позади камеры.
            if (a.cameraZ <= 0 || b.cameraZ <= 0 || c.cameraZ <= 0) {
                return@mapNotNull null
            }

            DrawableTriangle(
                a = a,
                b = b,
                c = c,
                depth = (a.cameraZ + b.cameraZ + c.cameraZ) / 3.0,
                brightness = faceBrightness(a, b, c),
                materialName = face.materialName
            )
        }.sortedByDescending { it.depth }
        // Painter's algorithm: дальние полигоны рисуются раньше ближних.

        if (triangles.isEmpty()) return

        // Bounds одновременно строится во время render и затем используется touch hit-test.
        val bounds = RectF(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)

        triangles.forEach { triangle ->
            val path = Path().apply {
                moveTo(triangle.a.x, triangle.a.y)
                lineTo(triangle.b.x, triangle.b.y)
                lineTo(triangle.c.x, triangle.c.y)
                close()
            }

            /*
             * Цвет выбирается по символическому материалу из OBJ.
             * Так сердцевина, два каркаса и основание читаются как разные детали,
             * хотя внешнего .mtl-файла и текстур в проекте нет.
             */
            val baseColor = materialColor(triangle.materialName)
            fillPaint.color = shadeColor(baseColor, triangle.brightness)
            canvas.drawPath(path, fillPaint)
            canvas.drawPath(path, edgePaint)

            include(bounds, triangle.a.x, triangle.a.y)
            include(bounds, triangle.b.x, triangle.b.y)
            include(bounds, triangle.c.x, triangle.c.y)
        }

        if (bounds.left != Float.MAX_VALUE) {
            modelBounds = bounds
        }
    }

    /** Рисует зелёный TL->TR->BR->BL контур, найденный через homography. */
    private fun drawMarkerBorder(
        canvas: Canvas,
        result: TrackingResult,
        scale: Double,
        offsetX: Double,
        offsetY: Double
    ) {
        if (result.corners.size != 8) return

        val path = Path()
        for (i in 0 until 4) {
            val x = (result.corners[i * 2] * scale + offsetX).toFloat()
            val y = (result.corners[i * 2 + 1] * scale + offsetY).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        canvas.drawPath(path, markerPaint)

        // Центр четырёхугольника — простая средняя точка четырёх вершин.
        val centerX = (0 until 4).sumOf { result.corners[it * 2].toDouble() } / 4.0
        val centerY = (0 until 4).sumOf { result.corners[it * 2 + 1].toDouble() } / 4.0
        canvas.drawCircle(
            (centerX * scale + offsetX).toFloat(),
            (centerY * scale + offsetY).toFloat(),
            resources.displayMetrics.density * 3.0f,
            centerPaint
        )
    }

    /**
     * Полный путь одной вершины:
     * model coordinates -> camera coordinates -> image pixels -> Android View pixels.
     */
    private fun toCameraAndProject(
        x: Double,
        y: Double,
        z: Double,
        result: TrackingResult,
        previewScale: Double,
        offsetX: Double,
        offsetY: Double
    ): ProjectedVertex? {
        val rotation = result.rotation
        val translation = result.translation
        if (rotation.size != 9 || translation.size != 3) return null

        // R * X + t: из системы координат метки в систему координат камеры.
        val cameraX = rotation[0] * x + rotation[1] * y + rotation[2] * z + translation[0]
        val cameraY = rotation[3] * x + rotation[4] * y + rotation[5] * z + translation[1]
        val cameraZ = rotation[6] * x + rotation[7] * y + rotation[8] * z + translation[2]
        if (cameraZ <= 1e-6) return null

        // Pinhole camera: u = fx*X/Z + cx, v = fy*Y/Z + cy.
        val k = result.intrinsics
        val frameX = k.fx * cameraX / cameraZ + k.cx
        val frameY = k.fy * cameraY / cameraZ + k.cy

        // Финальный переход из координат analysis-кадра в координаты Overlay View.
        return ProjectedVertex(
            x = (frameX * previewScale + offsetX).toFloat(),
            y = (frameY * previewScale + offsetY).toFloat(),
            cameraX = cameraX,
            cameraY = cameraY,
            cameraZ = cameraZ
        )
    }

    /**
     * Простое Lambert-подобное освещение без текстур/шейдеров.
     * Оно нужно, чтобы плоские грани low-poly End Crystal читались как объём.
     */
    private fun faceBrightness(
        a: ProjectedVertex,
        b: ProjectedVertex,
        c: ProjectedVertex
    ): Double {
        val ux = b.cameraX - a.cameraX
        val uy = b.cameraY - a.cameraY
        val uz = b.cameraZ - a.cameraZ
        val vx = c.cameraX - a.cameraX
        val vy = c.cameraY - a.cameraY
        val vz = c.cameraZ - a.cameraZ

        // Cross product двух рёбер треугольника = normal.
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx

        val length = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-9)
        nx /= length
        ny /= length
        nz /= length

        // Условный источник света чуть выше/левее камеры.
        val lightX = -0.35
        val lightY = -0.45
        val lightZ = -0.82
        val dot = abs(nx * lightX + ny * lightY + nz * lightZ)

        // Не даём тёмным граням исчезнуть полностью.
        return (0.48 + 0.52 * dot).coerceIn(0.42, 1.0)
    }

    /**
     * Превращает имя `usemtl` из end_crystal.obj в Android Color.
     *
     * Это намеренно простой учебный "material system":
     * - base/base_top — тёмное основание;
     * - cage_outer/cage_inner — два контрастных каркаса;
     * - core/core_bright — изменяемая пользователем сердцевина.
     *
     * Если в OBJ появится неизвестное имя, используется нейтральный серый.
     */
    private fun materialColor(materialName: String): Int {
        val energy = crystalEnergyPalette[
            energyColorIndex % crystalEnergyPalette.size
        ]

        return when (materialName) {
            "base" -> Color.rgb(31, 25, 39)
            "base_top" -> Color.rgb(50, 38, 63)
            "cage_outer" -> Color.argb(220, 87, 65, 112)
            "cage_inner" -> Color.argb(225, 132, 101, 160)

            // Основной кристалл использует выбранный energy-color.
            "core" -> energy

            // Внутренняя часть делается светлее того же оттенка.
            "core_bright" -> Color.argb(
                255,
                ((Color.red(energy) + 255) / 2).coerceIn(0, 255),
                ((Color.green(energy) + 255) / 2).coerceIn(0, 255),
                ((Color.blue(energy) + 255) / 2).coerceIn(0, 255)
            )

            else -> Color.rgb(170, 170, 180)
        }
    }

    /** Умножает RGB-компоненты базового цвета на brightness, сохраняя alpha. */
    private fun shadeColor(color: Int, factor: Double): Int {
        val f = factor.coerceIn(0.0, 1.0)
        val r = (Color.red(color) * f).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * f).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * f).toInt().coerceIn(0, 255)
        return Color.argb(Color.alpha(color), r, g, b)
    }

    /** Расширяет прямоугольник так, чтобы он включал очередную экранную точку. */
    private fun include(bounds: RectF, x: Float, y: Float) {
        bounds.left = min(bounds.left, x)
        bounds.top = min(bounds.top, y)
        bounds.right = max(bounds.right, x)
        bounds.bottom = max(bounds.bottom, y)
    }

    /** Держим угол в диапазоне [0, 360), чтобы значения не росли бесконечно. */
    private fun normalizeAngle(value: Double): Double {
        val remainder = value % 360.0
        return if (remainder < 0.0) remainder + 360.0 else remainder
    }

    /**
     * Все touch-жесты реализованы здесь, потому что именно Overlay знает,
     * где на экране сейчас реально находится 3D-модель.
     */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        // ScaleGestureDetector параллельно отслеживает multi-touch pinch.
        scaleDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastX = event.x
                lastY = event.y
                accumulatedMovement = 0f

                // Вращать разрешаем только если пользователь начал жест на модели.
                dragActive = !modelBounds.isEmpty && modelBounds.contains(event.x, event.y)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (dragActive && event.pointerCount == 1 && !scaleDetector.isInProgress) {
                    val dx = event.x - lastX
                    val dy = event.y - lastY

                    // Горизонтальное движение -> полный yaw вокруг Z.
                    modelYawDeg = normalizeAngle(modelYawDeg + dx * 0.65)

                    // Вертикальное движение -> pitch вокруг X.
                    // Ограничение ±70° не даёт модели полностью перевернуться
                    // и сильно уйти под плоскость AR-метки.
                    modelPitchDeg = (modelPitchDeg - dy * 0.50)
                        .coerceIn(-maxPitchDeg, maxPitchDeg)

                    // Для отличия tap от drag учитываем движение по ОБЕИМ осям.
                    accumulatedMovement += sqrt(dx * dx + dy * dy)
                    lastX = event.x
                    lastY = event.y
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (dragActive) {
                    val totalDx = event.x - downX
                    val totalDy = event.y - downY
                    val tapDistance = sqrt(totalDx * totalDx + totalDy * totalDy)

                    // Короткий tap должен визуально отличаться от drag:
                    // поворот на 45° + следующий цвет энергии сердцевины.
                    if (
                        tapDistance < resources.displayMetrics.density * 18f &&
                        accumulatedMovement < 20f
                    ) {
                        modelYawDeg = normalizeAngle(modelYawDeg + 45.0)
                        energyColorIndex =
                            (energyColorIndex + 1) % crystalEnergyPalette.size
                        performClick()
                        invalidate()
                    }
                }

                dragActive = false
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                dragActive = false
                return true
            }
        }

        return true
    }

    /** Нужен Android accessibility framework для корректного click-события. */
    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
