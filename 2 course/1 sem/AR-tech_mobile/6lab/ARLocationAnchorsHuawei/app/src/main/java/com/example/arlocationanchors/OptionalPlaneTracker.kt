package com.example.arlocationanchors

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
 * Visual plane tracking, ported from the principles of Lab 3. Not general SLAM.
 * 1. User captures a TEXTURED region in the central rectangle.
 * 2. ORB + ratio test + RANSAC track that *same region* between camera frames.
 * 3. solvePnP estimates its camera pose, which drives the 3D model orientation.
 * 4. If tracking is lost, NO pose is published: the model does NOT follow the camera.
 *
 * The reference rectangle has an assumed physical size, 0.8 x 0.56 m; without
 * calibration this is only an approximate metric scale. GeoAnchor GPS remains in SQLite.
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
    // This is a tracked fiducial plane, NOT automatic discovery of an arbitrary floor.
    private val fiducial = ArucoDetector(
        Objdetect.getPredefinedDictionary(Objdetect.DICT_4X4_50),
        DetectorParameters().apply { set_cornerRefinementMethod(Objdetect.CORNER_REFINE_SUBPIX) }
    )
    private var precisionVisible = false
    private val orb = ORB.create(1000)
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

    /** Restores the point chosen on the physical marker, across app restarts. */
    @Synchronized fun restoreSelection(u: Double, v: Double) {
        selectedUv = PlaneUv(u.coerceIn(0.0, 1.0), v.coerceIn(0.0, 1.0))
        stabilized = stabilized?.copy(placedAt = selectedUv)
        state = state.copy(observation = state.observation?.copy(placedAt = selectedUv))
    }

    /** GPS zone events enable scanning; OpenCV never receives GPS coordinates. */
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

    /** Select a position on the *original plane*, not a pixel frozen to the display. */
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
                // Always search for the uniquely identifiable printed marker first.
                // On reappearance, its ID relocalizes the original anchor without
                // guessing which random floor texture was observed previously.
                if (detectPrecisionMarker(gray)) {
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
            } finally {
                // Share the SAME rotated camera frame with multi-POI relocalization.
                // Each analyzer owns its OpenCV Mats; ImageProxy is closed exactly once.
                try { onGrayFrame?.invoke(gray) } catch (_: RuntimeException) { }
                gray.release()
            }
        } catch (e: Exception) {
            state = State("Плоскость: ошибка ${e.message ?: "анализа"}", hasReference = active)
        } finally { image.close() }
    }

    /** Fast, deterministic relocalization using a real printed planar reference. */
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
            // A device/OpenCV build that cannot use ArUco may still use ORB mode.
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
        // Reduce Huawei CPU load: search around last valid plane first, expand generously.
        // Once lost, search the full frame again to recover when camera returns.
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
                val good = matches.mapNotNull { candidate ->
                    val p = candidate.toArray()
                    if (p.size >= 2 && p[0].distance < 0.75f * p[1].distance) p[0] else null
                }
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
                    if (inliers < 12 || inliers.toDouble() / good.size < 0.50) {
                        lost("Слабый трекинг: $inliers/${good.size}", good.size, inliers); return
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
        // HIDE geometry and contour; never keep the old screen-fixed CameraPoint.
        stabilized = null
        state = State(text, null, matched, inliers, hasReference = active)
    }

    private fun estimatePose(q: PlaneQuad, width: Int, height: Int,
                             physicalWidth: Double = 0.80, physicalHeight: Double = 0.56): PlanePose? {
        // Coordinates follow the reference crop: X right, Y down, Z out of the plane.
        // Dimensions are nominal; absolute metric scale requires a measured reference.
        val x = physicalWidth / 2.0; val y = physicalHeight / 2.0
        val src = MatOfPoint3f(Point3(-x,-y,0.0),Point3(x,-y,0.0),
            Point3(x,y,0.0),Point3(-x,y,0.0))
        val dst = MatOfPoint2f(*q.corners.map { Point(it.x,it.y) }.toTypedArray())
        val K = Mat.eye(3, 3, CvType.CV_64FC1)
        // Portrait frame and nominal calibrated vertical FOV; same aspect as the GLES output.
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
