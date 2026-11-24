package com.example.arlocationanchors

import android.os.SystemClock
import org.opencv.calib3d.Calib3d
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDMatch
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfKeyPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.MatOfPoint3f
import org.opencv.core.Point
import org.opencv.core.Point3
import org.opencv.features2d.DescriptorMatcher
import org.opencv.features2d.ORB
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import kotlin.math.tan

/**
 * OpenCV multi-POI relocalization for the CameraX/Huawei fallback.
 *
 * One camera frame is converted to ORB features once, then the references saved
 * by OptionalPlaneTracker are matched independently. No GPS/SQLite dependency:
 * the owner supplies already distance-filtered GeoAnchor snapshots.
 *
 * This is feature-based visual relocalization, NOT SLAM or ARCore world anchors.
 * A surface is rendered only after real ORB/RANSAC and pose estimation succeed.
 */
class MultiSurfaceTracker(private val referenceDir: File) : AutoCloseable {
    private class Reference(
        var poi: GeoAnchor,
        val positions: Array<Point>,
        val corners: MatOfPoint2f,
        val descriptors: Mat
    ) {
        fun release() { corners.release(); descriptors.release() }
    }

    companion object {
        private const val MAGIC = 0x43565231 // Existing CVR1 on-disk format.
        private const val MIN_MATCHES = 16
        private const val MIN_INLIERS = 13
        private const val ANALYZE_INTERVAL_MS = 170L
        private const val OBSERVATION_TTL_MS = 850L
        // Keep the camera usable on Huawei: round-robin over candidates.
        private const val REFERENCES_PER_FRAME = 4
    }

    private val orb = ORB.create(950)
    private val matcher = DescriptorMatcher.create(DescriptorMatcher.BRUTEFORCE_HAMMING)
    private val references = LinkedHashMap<Long, Reference>()
    @Volatile private var snapshot: Map<Long, PlaneObservation> = emptyMap()
    @Volatile var verticalFovDegrees: Double = 66.0
    @Volatile var targetCount: Int = 0
        private set
    private var lastAnalyzedMs = 0L
    private var nextIndex = 0
    private var closed = false

    /** Caller chooses candidates with Haversine, visibility radius and hidden flag. */
    @Synchronized fun updateTargets(targets: List<GeoAnchor>) {
        if (closed) return
        val wanted = targets.asSequence()
            .filter { !it.hidden && it.placed && it.placementKind == "texture" }
            .distinctBy { it.id }.associateBy { it.id }
        val obsolete = references.keys.filter { it !in wanted }
        obsolete.forEach { id -> references.remove(id)?.release() }
        for ((id, poi) in wanted) {
            val existing = references[id]
            if (existing != null) existing.poi = poi
            else load(id, poi)?.let { references[id] = it }
        }
        targetCount = references.size
        snapshot = snapshot.filterKeys { it in wanted && it in references }
        nextIndex = if (references.isEmpty()) 0 else nextIndex % references.size
    }

    /** Called after a POI is re-placed, to discard its OLD ORB features and pose. */
    @Synchronized fun invalidate(id: Long) {
        if (closed) return
        references.remove(id)?.release()
        snapshot = snapshot.filterKeys { it != id }
        targetCount = references.size
        nextIndex = if (references.isEmpty()) 0 else nextIndex % references.size
    }

    /** Immutable snapshot; never render a stale pose when the camera turns away. */
    fun observations(): Map<Long, PlaneObservation> {
        val now = SystemClock.uptimeMillis()
        return snapshot.filterValues { now - it.observedElapsedMs in 0L..OBSERVATION_TTL_MS }
    }

    /** Called from CameraX's existing single background analysis thread. Does NOT own gray. */
    @Synchronized fun analyzeGray(gray: Mat) {
        if (closed || references.isEmpty() || gray.empty()) return
        val now = SystemClock.uptimeMillis()
        if (now - lastAnalyzedMs < ANALYZE_INTERVAL_MS) return
        lastAnalyzedMs = now
        val keypoints = MatOfKeyPoint()
        val descriptors = Mat()
        val emptyMask = Mat()
        try {
            orb.detectAndCompute(gray, emptyMask, keypoints, descriptors)
            if (descriptors.empty() || keypoints.rows() < MIN_MATCHES) {
                snapshot = emptyMap()
                return
            }
            val observedKeypoints = keypoints.toArray()
            val entries = references.values.toList()
            val next = LinkedHashMap(snapshot.filterValues {
                now - it.observedElapsedMs in 0L..OBSERVATION_TTL_MS
            })
            val count = minOf(entries.size, REFERENCES_PER_FRAME)
            repeat(count) { offset ->
                val item = entries[(nextIndex + offset) % entries.size]
                val result = try {
                    match(item, observedKeypoints, descriptors, gray.cols(), gray.rows(), now)
                } catch (_: RuntimeException) { null }
                if (result == null) next.remove(item.poi.id)
                else next[item.poi.id] = PlaneTrackSmoother.push(next[item.poi.id], result)
            }
            nextIndex = (nextIndex + count) % entries.size
            snapshot = next.toMap()
        } finally {
            keypoints.release()
            descriptors.release()
            emptyMask.release()
        }
    }

    private fun match(reference: Reference, current: Array<org.opencv.core.KeyPoint>,
                      currentDescriptors: Mat, width: Int, height: Int, now: Long): PlaneObservation? {
        val pairs = ArrayList<MatOfDMatch>()
        try {
            matcher.knnMatch(reference.descriptors, currentDescriptors, pairs, 2)
            val good = pairs.mapNotNull { match ->
                val candidates = match.toArray()
                val best = candidates.firstOrNull() ?: return@mapNotNull null
                if (candidates.size < 2 || best.distance >= 0.72f * candidates[1].distance ||
                    best.queryIdx !in reference.positions.indices || best.trainIdx !in current.indices
                ) null else best
            }
            if (good.size < MIN_MATCHES) return null
            val original = MatOfPoint2f(*good.map { reference.positions[it.queryIdx] }.toTypedArray())
            val observed = MatOfPoint2f(*good.map { current[it.trainIdx].pt }.toTypedArray())
            val mask = Mat()
            try {
                val homography = Calib3d.findHomography(original, observed, Calib3d.RANSAC, 3.0, mask)
                try {
                    if (homography.empty() || mask.empty()) return null
                    val flags = ByteArray(good.size)
                    mask.get(0, 0, flags)
                    val inliers = flags.count { it.toInt() != 0 }
                    if (inliers < MIN_INLIERS || inliers.toDouble() / good.size < 0.55) return null
                    val mapped = MatOfPoint2f()
                    try {
                        org.opencv.core.Core.perspectiveTransform(reference.corners, mapped, homography)
                        val quad = PlaneQuad(mapped.toArray().map { PlanePixel(it.x, it.y) })
                        if (!quad.isValid(width, height)) return null
                        val pose = solvePose(quad, width, height) ?: return null
                        return PlaneObservation(
                            quad, width, height,
                            PlaneUv(reference.poi.placementU, reference.poi.placementV),
                            pose, good.size, inliers, now
                        )
                    } finally { mapped.release() }
                } finally { homography.release() }
            } finally { original.release(); observed.release(); mask.release() }
        } finally { pairs.forEach { it.release() } }
    }

    /** Same nominal 0.80 x 0.56m reference used by OptionalPlaneTracker. */
    private fun solvePose(quad: PlaneQuad, width: Int, height: Int): PlanePose? {
        val src = MatOfPoint3f(
            Point3(-0.40, -0.28, 0.0), Point3(0.40, -0.28, 0.0),
            Point3(0.40, 0.28, 0.0), Point3(-0.40, 0.28, 0.0)
        )
        val dst = MatOfPoint2f(*quad.corners.map { Point(it.x, it.y) }.toTypedArray())
        val camera = Mat.eye(3, 3, CvType.CV_64FC1)
        val distortion = MatOfDouble(0.0, 0.0, 0.0, 0.0)
        val rvec = Mat(); val tvec = Mat(); val rotation = Mat()
        try {
            val focal = height / (2.0 * tan(Math.toRadians(verticalFovDegrees.coerceIn(35.0, 100.0) / 2)))
            camera.put(0, 0, focal); camera.put(1, 1, focal)
            camera.put(0, 2, width / 2.0); camera.put(1, 2, height / 2.0)
            if (!Calib3d.solvePnP(src, dst, camera, distortion, rvec, tvec, false, Calib3d.SOLVEPNP_IPPE)) return null
            Calib3d.Rodrigues(rvec, rotation)
            val t = DoubleArray(3); tvec.get(0, 0, t)
            if (t.any { !it.isFinite() } || t[2] !in 0.12..20.0) return null
            fun axis(index: Int): Vec3 = Vec3(rotation.get(0, index)[0],
                -rotation.get(1, index)[0], rotation.get(2, index)[0]).normalized()
            val right = axis(0); val down = axis(1)
            val normal = right.cross(down).normalized()
            if (right.norm() < 0.5 || down.norm() < 0.5 || normal.norm() < 0.5) return null
            return PlanePose(CameraPoint(t[0], -t[1], t[2]), right, down, normal)
        } finally {
            src.release(); dst.release(); camera.release(); distortion.release()
            rvec.release(); tvec.release(); rotation.release()
        }
    }

    private fun load(id: Long, poi: GeoAnchor): Reference? {
        val file = File(referenceDir, "surface_${id}.cvref")
        if (!file.isFile || file.length() !in 1L..90_000L) return null
        return try {
            DataInputStream(FileInputStream(file)).use { input ->
                if (input.readInt() != MAGIC) return null
                val rows = input.readInt(); val cols = input.readInt()
                if (rows !in 20..1200 || cols != 32) return null
                val corners = Array(4) { Point(input.readDouble(), input.readDouble()) }
                val positions = Array(rows) { Point(input.readDouble(), input.readDouble()) }
                if ((corners.asList() + positions.asList()).any { p ->
                        !p.x.isFinite() || !p.y.isFinite() || p.x !in 0.0..8000.0 || p.y !in 0.0..8000.0
                    }) return null
                val bytes = ByteArray(rows * cols)
                input.readFully(bytes)
                Reference(poi, positions, MatOfPoint2f(*corners),
                    Mat(rows, cols, CvType.CV_8UC1).also { it.put(0, 0, bytes) })
            }
        } catch (_: Exception) { null }
    }

    @Synchronized override fun close() {
        if (closed) return
        closed = true
        references.values.forEach { it.release() }
        references.clear()
        snapshot = emptyMap()
        targetCount = 0
        orb.clear()
        matcher.clear()
    }
}
