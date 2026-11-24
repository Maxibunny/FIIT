package com.example.arrabbitgarden.tracking

import com.example.arrabbitgarden.core.*

import android.os.SystemClock
import androidx.camera.core.ImageProxy
import org.opencv.calib3d.Calib3d
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDMatch
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfKeyPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.MatOfPoint3f
import org.opencv.core.Point
import org.opencv.core.Point3
import org.opencv.core.Scalar
import org.opencv.features2d.DescriptorMatcher
import org.opencv.features2d.ORB
import org.opencv.objdetect.ArucoDetector
import org.opencv.objdetect.DetectorParameters
import org.opencv.objdetect.Objdetect
import kotlin.math.tan
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Отслеживание фактурной плоскости OpenCV (НЕ полноценный SLAM).
 * 1. Захватываем опорный участок пола с выраженными признаками.
 * 2. ORB + RANSAC каждый кадр ищут его исходные ориентиры.
 * 3. solvePnP оценивает ориентацию поверхности для OpenGL-моделей.
 * 4. При потере отслеживания скрываем объекты, а не закрепляем их на экране.
 * Номинальный размер фактурной опоры — 0.8×0.56 м; это приблизительный масштаб.
 */
class OptionalPlaneTracker : AutoCloseable {
    data class State(
        val description: String,
        val observation: PlaneObservation? = null,
        val matched: Int = 0,
        val inliers: Int = 0,
        val hasReference: Boolean = false,
        val capturing: Boolean = false
    )

    @Volatile var state = State("Выбери текстурированную плоскость")
        private set
    @Volatile var verticalFovDegrees: Double = 66.0
    // Precise, repeatable mode: printed 4x4_50 ArUco #0 with 14 cm BLACK square.
    // Это отслеживаемый физический маркер, НЕ поиск произвольной поверхности пола.
    private val fiducial = ArucoDetector(
        Objdetect.getPredefinedDictionary(Objdetect.DICT_4X4_50),
        DetectorParameters().apply { set_cornerRefinementMethod(Objdetect.CORNER_REFINE_SUBPIX) }
    )
    private var precisionVisible = false
    private val orb = ORB.create(1600)
    private val matcher = DescriptorMatcher.create(DescriptorMatcher.BRUTEFORCE_HAMMING)
    private var referencePositions: Array<Point> = emptyArray()
    private var referenceDescriptors = Mat()
    private var referenceCorners = MatOfPoint2f()
    @Volatile private var autoCapture = false
    private var lastAutoCaptureMs = 0L
    private var captureRequested = false
    private var active = false
    private var lastAnalyzedMs = 0L
    private var selectedUv = PlaneUv(0.5, 0.5)
    private var stabilized: PlaneObservation? = null

    /** Восстанавливаем положение точки на физическом маркере после перезапуска. */
    @Synchronized fun restoreSelection(u: Double, v: Double) {
        selectedUv = PlaneUv(u.coerceIn(0.0, 1.0), v.coerceIn(0.0, 1.0))
        stabilized = stabilized?.copy(placedAt = selectedUv)
        state = state.copy(observation = state.observation?.copy(placedAt = selectedUv))
    }

    /** GPS не используется для поиска поверхности и никогда не передаётся в OpenCV. */
    @Synchronized fun setAutoCaptureEnabled(enabled: Boolean) {
        autoCapture = enabled
        if (!enabled) lastAutoCaptureMs = 0L
    }

    @Synchronized fun capture() {
        captureRequested = true
        active = false
        stabilized = null
        state = State("Захват: удерживай камеру над фактурной поверхностью",capturing=true)
    }

    @Synchronized fun reset() {
        captureRequested = false
        active = false
        precisionVisible = false
        selectedUv = PlaneUv(0.5, 0.5)
        stabilized = null
        state = State("Плоскость сброшена")
        referencePositions = emptyArray()
        referenceDescriptors.release(); referenceDescriptors = Mat()
        referenceCorners.release(); referenceCorners = MatOfPoint2f()
    }

    /** Выбираем координату исходной плоскости, а не пиксель экрана. */
    @Synchronized fun selectAtView(x: Float, y: Float, viewW: Int, viewH: Int): Boolean {
        val observation = state.observation ?: return false
        val imagePixel = PlaneViewMapping.viewToImage(
            PlanePixel(x.toDouble(), y.toDouble()), observation.frameWidth,
            observation.frameHeight, viewW, viewH
        )
        val uv = observation.quad.uvAt(imagePixel) ?: return false
        selectedUv = uv
        stabilized = stabilized?.copy(placedAt = uv)
        state = state.copy(observation = observation.copy(placedAt = uv),
            description = "Точка на плоскости выбрана · создай или привяжи GPS-метку")
        return true
    }

    /** Локальный снимок ORB-опорных признаков: безопасная попытка relocalization после перезапуска. */
    @Synchronized fun saveReference(dir: File, id: Long): Boolean {
        if (id <= 0 || !active || referenceDescriptors.empty() || referencePositions.isEmpty()) return false
        val file = File(dir, "surface_${id}.cvref")
        val temp = File(dir, "surface_${id}.cvref.tmp")
        return try {
            val rows = referenceDescriptors.rows()
            val cols = referenceDescriptors.cols()
            if (cols != 32 || rows != referencePositions.size || rows !in 20..1200) return false
            val bytes = ByteArray(rows * cols)
            referenceDescriptors.get(0, 0, bytes)
            DataOutputStream(FileOutputStream(temp)).use { out ->
                out.writeInt(0x43565231) // CVR1
                out.writeInt(rows); out.writeInt(cols)
                referenceCorners.toArray().forEach { p -> out.writeDouble(p.x); out.writeDouble(p.y) }
                referencePositions.forEach { p -> out.writeDouble(p.x); out.writeDouble(p.y) }
                out.write(bytes)
            }
            if (!temp.renameTo(file)) {
                temp.copyTo(file, overwrite = true)
                temp.delete()
            }
            true
        } catch (_: Exception) {
            temp.delete()
            false
        }
    }

    /** Никогда не привязываем старый объект к НОВОЙ произвольной плоскости. */
    @Synchronized fun loadReference(dir: File, id: Long): Boolean {
        if (id <= 0) return false
        val file = File(dir, "surface_${id}.cvref")
        if (!file.isFile || file.length() > 90_000L) return false
        return try {
            DataInputStream(FileInputStream(file)).use { input ->
                if (input.readInt() != 0x43565231) return false
                val rows = input.readInt(); val cols = input.readInt()
                if (rows !in 20..1200 || cols != 32) return false
                val corners = Array(4) { Point(input.readDouble(), input.readDouble()) }
                val positions = Array(rows) { Point(input.readDouble(), input.readDouble()) }
                if ((corners.asList() + positions.asList()).any {
                        !it.x.isFinite() || !it.y.isFinite() || it.x < 0.0 || it.y < 0.0 || it.x > 8000 || it.y > 8000
                    }) return false
                val bytes = ByteArray(rows * cols)
                input.readFully(bytes)
                reset()
                referenceCorners.release()
                referenceCorners = MatOfPoint2f(*corners)
                referencePositions = positions
                referenceDescriptors = Mat(rows, cols, CvType.CV_8UC1).also { it.put(0, 0, bytes) }
                active = true
                autoCapture = false
                state = State("Ищем сохранённую поверхность · наведи камеру на прежнее место", hasReference = true)
                true
            }
        } catch (_: Exception) { false }
    }

    fun currentObservation(): PlaneObservation? {
        val observation = state.observation ?: return null
        // An old pose must never be rendered after the camera turns away.
        return observation.takeIf {
            SystemClock.uptimeMillis() - it.observedElapsedMs in 0L..650L
        }
    }

    @Synchronized fun analyze(image: ImageProxy, onGrayFrame: ((Mat) -> Unit)? = null) {
        try {
            val now = SystemClock.uptimeMillis()
            if (!captureRequested && now - lastAnalyzedMs < 95L) return
            lastAnalyzedMs = now
            val gray = rotatedLuma(image)
            try {
                // ЛР3: выравниваем яркость перед выделением признаков на фактуре.
                val enhanced = Mat()
                try {
                    org.opencv.imgproc.Imgproc.equalizeHist(gray, enhanced)
                    analyzeEnhanced(enhanced, now)
                } finally { enhanced.release() }
            } finally {
                try { onGrayFrame?.invoke(gray) } catch (_: RuntimeException) { }
                gray.release()
            }
        } catch (e: Exception) {
            state = State("Плоскость: ошибка ${e.message ?: "анализа"}", hasReference = active)
        } finally { image.close() }
    }

    /** Один улучшенный монохромный кадр для всех этапов ORB и ArUco. */
    private fun analyzeEnhanced(gray: Mat, now: Long) {
                // Сначала ищем известный напечатанный маркер. Его ID позволяет
                // восстановить ту же опору после потери трекинга без догадок.
                if ((!active || precisionVisible) && detectPrecisionMarker(gray)) {
                    captureRequested = false
                    return
                }
                if (precisionVisible) {
                    precisionVisible = false
                    stabilized = null
                    state = State("ArUco 0 вышел из кадра — модель скрыта; наведи снова",
                        hasReference = active)
                }
                if (captureRequested || (autoCapture && !active && now - lastAutoCaptureMs >= 2_000L)) {
                    captureRequested = false
                    lastAutoCaptureMs = now
                    captureReference(gray)
                    if (active) track(gray)
                } else if (active) track(gray)
                else if (state.observation != null) state = State("Наведи камеру на фактурную поверхность")
    }

    /** Повторная локализация по физическому печатному маркеру. */
    private fun detectPrecisionMarker(gray: Mat): Boolean {
        val corners = ArrayList<Mat>()
        val ids = Mat()
        try {
            fiducial.detectMarkers(gray, corners, ids)
            val found = (0 until ids.rows()).firstOrNull { ids.get(it, 0)?.firstOrNull()?.toInt() == 0 }
                ?: return false
            val polygon = corners[found]
            if (polygon.total() != 4L) return false
            val points = (0..3).map { i ->
                val data = polygon.get(0, i) ?: return false
                PlanePixel(data[0], data[1])
            }
            val quad = PlaneQuad(points)
            // Small but readable printed tags should work at reasonable distances.
            val area2 = kotlin.math.abs(points.indices.sumOf { i ->
                val a = points[i]; val b = points[(i + 1) % 4]
                a.x * b.y - b.x * a.y
            })
            if (area2 < gray.cols() * gray.rows() * 0.0012 ||
                points.any { !it.x.isFinite() || !it.y.isFinite() }) return false
            val pose = estimatePose(quad, gray.cols(), gray.rows(), 0.14, 0.14) ?: return false
            val observation = PlaneObservation(quad, gray.cols(), gray.rows(), selectedUv,
                pose, 4, 4, SystemClock.uptimeMillis(), 0.14, 0.14, precisionMarker = true)
            val smooth = PlaneTrackSmoother.push(stabilized?.takeIf { it.precisionMarker }, observation)
            stabilized = smooth
            precisionVisible = true
            state = State("ArUco 0 найден · точная опорная плоскость 14×14 см · выбери точку",
                smooth, 4, 4, hasReference = true)
            return true
        } catch (_: RuntimeException) {
            // Если ArUco недоступен, продолжаем попытки распознавания через ORB.
            return false
        } finally {
            ids.release()
            corners.forEach { it.release() }
        }
    }

    private fun captureReference(gray: Mat) {
        val w = gray.cols(); val h = gray.rows()
        val x0 = (w * 0.25).toInt(); val x1 = (w * 0.75).toInt()
        val y0 = (h * 0.32).toInt(); val y1 = (h * 0.68).toInt()
        val mask = Mat.zeros(gray.size(), CvType.CV_8UC1)
        val kp = MatOfKeyPoint(); val desc = Mat()
        try {
            org.opencv.imgproc.Imgproc.rectangle(mask, Point(x0.toDouble(), y0.toDouble()),
                Point(x1.toDouble(), y1.toDouble()), Scalar(255.0), -1)
            orb.detectAndCompute(gray, mask, kp, desc)
            if (kp.rows() < 45 || desc.empty()) {
                state = State("Недостаточно текстуры (${kp.rows()} ORB). Наведи на плитку, ковёр, асфальт")
                return
            }
            referenceDescriptors.release(); referenceCorners.release()
            referencePositions = kp.toArray().map { it.pt }.toTypedArray()
            referenceDescriptors = desc.clone()
            referenceCorners = MatOfPoint2f(
                Point(x0.toDouble(), y0.toDouble()), Point(x1.toDouble(), y0.toDouble()),
                Point(x1.toDouble(), y1.toDouble()), Point(x0.toDouble(), y1.toDouble()))
            selectedUv = PlaneUv(0.5, 0.5)
            active = true
            state = State("Участок захвачен (${kp.rows()} точек); отслеживаем…", hasReference = true)
        } finally { mask.release(); kp.release(); desc.release() }
    }

    private fun track(gray: Mat) {
        val kp = MatOfKeyPoint(); val desc = Mat()
        // Для снижения нагрузки Huawei ищем признаки вокруг прошлой опоры.
        // После потери трекинга расширяем поиск на весь кадр.
        val lastQuad = state.observation?.quad
        val regionMask = if (lastQuad == null) Mat() else Mat.zeros(gray.size(), CvType.CV_8UC1)
        try {
            if (lastQuad != null) {
                val xs = lastQuad.corners.map { it.x }; val ys = lastQuad.corners.map { it.y }
                val x0 = (xs.minOrNull()!! - gray.cols() * 0.22).coerceAtLeast(0.0)
                val x1 = (xs.maxOrNull()!! + gray.cols() * 0.22).coerceAtMost(gray.cols().toDouble())
                val y0 = (ys.minOrNull()!! - gray.rows() * 0.22).coerceAtLeast(0.0)
                val y1 = (ys.maxOrNull()!! + gray.rows() * 0.22).coerceAtMost(gray.rows().toDouble())
                if (x1 > x0 && y1 > y0) org.opencv.imgproc.Imgproc.rectangle(
                    regionMask, Point(x0,y0), Point(x1,y1), Scalar(255.0), -1)
            }
            orb.detectAndCompute(gray, regionMask, kp, desc)
            if (desc.empty() || kp.rows() < 12) {
                lost("Плоскость потеряна · верни камеру к фактурному участку"); return
            }
            val matches = ArrayList<MatOfDMatch>()
            try {
                matcher.knnMatch(referenceDescriptors, desc, matches, 2)
                val forward = matches.mapNotNull { candidate ->
                    val p = candidate.toArray()
                    if (p.size >= 2 && p[0].distance < 0.78f * p[1].distance) p[0] else null
                }
                // ЛР3: двунаправленная проверка дескрипторов снижает ложные якоря.
                val reverseMatches = ArrayList<MatOfDMatch>()
                val reverse = IntArray(desc.rows()) { -1 }
                try {
                    matcher.knnMatch(desc, referenceDescriptors, reverseMatches, 2)
                    reverseMatches.forEach { result ->
                        val pair = result.toArray()
                        if (pair.size >= 2 && pair[0].distance < 0.78f * pair[1].distance &&
                            pair[0].queryIdx in reverse.indices) {
                            reverse[pair[0].queryIdx] = pair[0].trainIdx
                        }
                    }
                } finally { reverseMatches.forEach { it.release() } }
                val mutual = forward.filter { match ->
                    match.trainIdx in reverse.indices && reverse[match.trainIdx] == match.queryIdx
                }
                val good = if (mutual.size >= 11) mutual else forward
                if (good.size < 14) { lost("Поиск плоскости (${good.size} совпадений)", good.size); return }
                val a = referencePositions; val b = kp.toArray()
                val reference = MatOfPoint2f(*good.map { match -> a[match.queryIdx] }.toTypedArray())
                val observed = MatOfPoint2f(*good.map { b[it.trainIdx].pt }.toTypedArray())
                val inlierMask = Mat()
                val h = try {
                    Calib3d.findHomography(reference, observed, Calib3d.RANSAC, 3.0, inlierMask)
                } finally { reference.release(); observed.release() }
                try {
                    if (h.empty() || inlierMask.empty()) { lost("RANSAC: мало достоверных точек", good.size); return }
                    val values = ByteArray(good.size)
                    inlierMask.get(0, 0, values)
                    val inliers = values.count { it.toInt() != 0 }
                    // ЛР3: проверяем, что RANSAC подтверждён в разных частях плоскости.
                    // Одна группа совпадений в углу не должна телепортировать кролика.
                    val cornerPoints = referenceCorners.toArray()
                    val minX = cornerPoints.minOf { it.x }; val maxX = cornerPoints.maxOf { it.x }
                    val minY = cornerPoints.minOf { it.y }; val maxY = cornerPoints.maxOf { it.y }
                    val coveredCells = HashSet<Int>()
                    if (maxX - minX > 1.0 && maxY - minY > 1.0) {
                        good.forEachIndexed { index, match ->
                            if (index < values.size && values[index].toInt() != 0) {
                                val point = a[match.queryIdx]
                                val col = (((point.x - minX)/(maxX - minX))*4).toInt().coerceIn(0,3)
                                val row = (((point.y - minY)/(maxY - minY))*3).toInt().coerceIn(0,2)
                                coveredCells.add(row*4 + col)
                            }
                        }
                    }
                    if (inliers < 12 || inliers.toDouble() / good.size < 0.50 ||
                        (coveredCells.size < 3 && inliers < 50)) {
                        lost("Слабый трекинг: $inliers/${good.size}, сетка ${coveredCells.size}/12",
                            good.size, inliers)
                        return
                    }
                    val transformed = MatOfPoint2f()
                    try {
                        Core.perspectiveTransform(referenceCorners, transformed, h)
                        val q = PlaneQuad(transformed.toArray().map { PlanePixel(it.x, it.y) })
                        if (!q.isValid(gray.cols(), gray.rows())) {
                            lost("Контур плоскости некорректен", good.size, inliers); return
                        }
                        val pose = estimatePose(q, gray.cols(), gray.rows())
                        if (pose == null) { lost("Плоскость: 3D-поза не определена", good.size, inliers); return }
                        val obs = PlaneObservation(q, gray.cols(), gray.rows(), selectedUv,
                            pose, good.size, inliers, SystemClock.uptimeMillis())
                        val smooth = PlaneTrackSmoother.push(stabilized, obs)
                        stabilized = smooth
                        state = State("Плоскость найдена · $inliers уверенных точек · коснись поверхности",
                            smooth, good.size, inliers, hasReference = true)
                    } finally { transformed.release() }
                } finally { h.release(); inlierMask.release() }
            } finally { matches.forEach { it.release() } }
        } finally { kp.release(); desc.release(); regionMask.release() }
    }

    private fun lost(text: String, matched: Int = 0, inliers: Int = 0) {
        // Скрываем 3D и контур: нельзя оставлять старую координату на экране.
        stabilized = null
        state = State(text, null, matched, inliers, hasReference = active)
    }

    private fun estimatePose(q: PlaneQuad, width: Int, height: Int,
                             physicalWidth: Double = 0.80, physicalHeight: Double = 0.56): PlanePose? {
        // Оси опорной поверхности: X вправо, Y вниз, Z из поверхности.
        // Dimensions are nominal; absolute metric scale requires a measured reference.
        val x = physicalWidth / 2.0; val y = physicalHeight / 2.0
        val src = MatOfPoint3f(Point3(-x,-y,0.0),Point3(x,-y,0.0),
            Point3(x,y,0.0),Point3(-x,y,0.0))
        val dst = MatOfPoint2f(*q.corners.map { Point(it.x,it.y) }.toTypedArray())
        val K = Mat.eye(3, 3, CvType.CV_64FC1)
        // Портретная камера и вертикальный FOV для согласования с OpenGL.
        val focal = height / (2.0 * tan(Math.toRadians(verticalFovDegrees.coerceIn(35.0,100.0) / 2)))
        K.put(0,0,focal); K.put(1,1,focal)
        K.put(0,2,width/2.0); K.put(1,2,height/2.0)
        val distortion = MatOfDouble(0.0,0.0,0.0,0.0)
        val rvec = Mat(); val tvec = Mat(); val matrix = Mat()
        try {
            val ok = Calib3d.solvePnP(src,dst,K,distortion,rvec,tvec,false,Calib3d.SOLVEPNP_IPPE)
            if (!ok) return null
            Calib3d.Rodrigues(rvec,matrix)
            val t = DoubleArray(3); tvec.get(0,0,t)
            if (t.any { !it.isFinite() } || t[2] !in 0.12..20.0) return null
            fun axis(column:Int):Vec3 = Vec3(matrix.get(0,column)[0],
                -matrix.get(1,column)[0],matrix.get(2,column)[0]).normalized()
            val basisX = axis(0); val basisY = axis(1)
            val n = basisX.cross(basisY).normalized() // surface normal towards visible camera
            if (basisX.norm() < .5 || basisY.norm() < .5 || n.norm() < .5) return null
            return PlanePose(CameraPoint(t[0],-t[1],t[2]),basisX,basisY,n)
        } finally {
            src.release();dst.release();K.release();distortion.release()
            rvec.release();tvec.release();matrix.release()
        }
    }

    private fun rotatedLuma(image: ImageProxy): Mat {
        val w=image.width; val h=image.height; val plane=image.planes[0]
        val bytes=ByteArray(w*h); val buffer=plane.buffer
        val stride=plane.rowStride; val pixelStride=plane.pixelStride
        for(row in 0 until h) for(col in 0 until w)
            bytes[row*w+col]=buffer.get(row*stride+col*pixelStride)
        val raw=Mat(h,w,CvType.CV_8UC1); raw.put(0,0,bytes)
        val rotation = when(image.imageInfo.rotationDegrees) {
            90 -> Core.ROTATE_90_CLOCKWISE
            180 -> Core.ROTATE_180
            270 -> Core.ROTATE_90_COUNTERCLOCKWISE
            else -> return raw
        }
        val rotated=Mat(); Core.rotate(raw,rotated,rotation);raw.release();return rotated
    }

    @Synchronized override fun close() {
        reset(); orb.clear(); matcher.clear(); fiducial.clear()
    }
}
