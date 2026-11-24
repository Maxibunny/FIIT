package com.example.arlocationanchors

/**
 * Общая для OpenGL и Android HUD логика привязки объектов к географическим точкам.
 * Отсюда обе поверхности получают ОДИНАКОВЫЕ цели, углы и отсечение.
 * Это GPS+компасная привязка по азимуту, а не шестистепенный ARCore Anchor.
 */
data class GeoSceneMarker(
    val anchor: GeoAnchor,
    val ids: List<Long>,
    val distanceMeters: Double,
    val relativeBearingDegrees: Double,
    /** Позиция В СИСТЕМЕ координат задней камеры (метры), +Z = вперёд. */
    val cameraPosition: CameraPoint? = null,
    /** Те же координаты, но после перспективной проекции, доли ширины/высоты. */
    val screenPoint: ScreenPoint? = null,
    /** Привязка к временной CV-плоскости из ЛР №3, не мировой GPS anchor. */
    val onPlane: Boolean = false,
    /** Rotation and normal of a LIVE tracked visual patch; never cached when tracking is lost. */
    val planePose: PlanePose? = null
)

data class GeoScene(
    val visible: List<GeoSceneMarker> = emptyList(),
    val offscreen: List<GeoSceneMarker> = emptyList(),
    val offscreenLeft: GeoSceneMarker? = null,
    val offscreenRight: GeoSceneMarker? = null,
    val offscreenAbove: GeoSceneMarker? = null,
    val offscreenBelow: GeoSceneMarker? = null,
    val status: String = ""
)

object GeoScenePlanner {
    /**
     * Основной планировщик новой ЛР №5: реальные ENU-векторы превращаются в 3D
     * координаты камеры её ПОЛНОЙ матрицей ориентации из SensorManager.
     * При очень малом расстоянии показывает приблизительный 3D-предпросмотр:
     * GPS не определяет физическое место на столе; используется сохранённое направление.
     */
    fun planCamera(
        latitude: Double?, longitude: Double?, accuracyMeters: Float?,
        basis: CameraBasis?, anchors: List<GeoAnchor>, cutoffMeters: Double,
        horizontalFovDegrees: Double, viewportAspect: Double, focusedId: Long,
        currentAltitude: Double? = null,
        planePlacement: PlanePose? = null,
        planeAnchorId: Long? = null,
        planePlacements: Map<Long, PlanePose> = emptyMap()
    ): GeoScene {
        // GPS нужен для ДАЛЬНИХ географических маяков, но не для 3D-опоры,
        // которая уже отслеживается локально камерой после выхода из зоны.
        if ((latitude == null || longitude == null) && planePlacement == null && planePlacements.isEmpty())
            return GeoScene(status = "Ожидание GPS")
        val selected = anchors.filter { !it.hidden && (focusedId == -1L || focusedId == it.id) }
        if (selected.isEmpty()) return GeoScene(status = "Создай метку или открой журнал")
        val raw = selected.mapNotNull { anchor ->
            val trackedPose = planePlacements[anchor.id] ?:
                if (planeAnchorId == anchor.id) planePlacement else null
            val onPlane = trackedPose != null
            // A persisted texture/ArUco/ARCore record is NOT a GPS billboard.
            // Never put a surface rabbit at an invented GPS-only camera position.
            if (!onPlane && anchor.placementKind in setOf("texture", "aruco", "arcore")) return@mapNotNull null
            val distance = if (latitude != null && longitude != null)
                GeoMath.distanceMeters(latitude, longitude, anchor.latitude, anchor.longitude)
                else Double.NaN
            if (!onPlane && (!distance.isFinite() || distance > cutoffMeters)) return@mapNotNull null
            val bearing = if (anchor.placementKind == "geo" && distance.isFinite() &&
                distance < FixQuality.nearRadiusMeters(accuracyMeters, anchor.accuracyMeters))
                anchor.previewBearingDegrees ?: basis?.headingDegrees ?: 0.0
            else if (distance.isFinite() && latitude != null && longitude != null)
                GeoMath.bearingDegrees(latitude, longitude, anchor.latitude, anchor.longitude)
            else 0.0
            val relative = if (basis != null) GeoMath.signedAngleDifference(bearing, basis.headingDegrees) else 0.0
            val nearby = distance.isFinite() && distance < FixQuality.nearRadiusMeters(accuracyMeters, anchor.accuracyMeters)
            // The selected marker belongs to ONE plane-local position in the captured patch.
            // If the plane moves outside the frame or ORB loses it, HIDE the marker.
            // For a genuine surface record never substitute the GPS preview.
            val local = if (onPlane) {
                trackedPose!!.position
            } else if (nearby && anchor.placementKind == "geo" && anchor.placed) {
                // The POI and the camera can have identical GPS coordinates. In that
                // case show an APPROXIMATE 3D GPS preview at the saved look direction.
                // Never misrepresent it as a physical OpenCV/ARCore surface anchor.
                GeoInstantPlacement.cameraPoint(anchor, basis)
            } else if (nearby) {
                // No invented position for a surface-linked, not-yet-placed POI.
                return@mapNotNull null
            } else {
                if (basis == null || latitude == null || longitude == null) return@mapNotNull null
                val dz = if (currentAltitude != null && anchor.altitude != null &&
                    kotlin.math.abs(anchor.altitude - currentAltitude) < 12.0) {
                    anchor.altitude - currentAltitude - 1.35
                } else -1.35
                val enu = CameraProjection.enuMeters(latitude, longitude,
                    anchor.latitude, anchor.longitude, dz)
                basis.toCamera(enu)
            }
            val projected = CameraProjection.project(local, horizontalFovDegrees, viewportAspect)
            GeoSceneMarker(anchor, listOf(anchor.id), distance, relative, local, projected,
                onPlane = onPlane,
                planePose = trackedPose)
        }
        if (raw.isEmpty()) return GeoScene(status = if (selected.any {
                it.placementKind == "texture" || it.placementKind == "aruco"
            }) "Наведи камеру на сохранённые поверхности: объекты появятся после совпадения ORB"
            else "Для близких меток захвати плоскость; дальних в радиусе нет")
        val visible = raw.filter { it.screenPoint?.within(0.03) == true }
            .sortedBy { it.screenPoint!!.xFraction }
        // Every individually placed bunny is a real GLES object. Do NOT collapse
        // neighbors into one group (the old HUD clustering hid other rabbits).
        val grouped = visible
        val outside = raw.filter { it.screenPoint?.within(0.03) != true }
        // Outside frame can be vertical as well as horizontal. Show a direction
        // cue when the anchor is above/below the camera rather than disappearing.
        val left = outside.filter { it.screenPoint?.inFront == true &&
            it.screenPoint.xFraction < 0.0 }.minByOrNull { -it.screenPoint!!.xFraction }
        val right = outside.filter { it.screenPoint?.inFront == true &&
            it.screenPoint.xFraction > 1.0 }.minByOrNull { it.screenPoint!!.xFraction }
        val above = outside.filter { it.screenPoint?.inFront == true &&
            it.screenPoint.yFraction < 0.0 && it.screenPoint.xFraction in 0.0..1.0 }
            .minByOrNull { -it.screenPoint!!.yFraction }
        val below = outside.filter { it.screenPoint?.inFront == true &&
            it.screenPoint.yFraction > 1.0 && it.screenPoint.xFraction in 0.0..1.0 }
            .minByOrNull { it.screenPoint!!.yFraction }
        // Behind-camera markers still get a left/right turn prompt.
        val behind = outside.filter { it.screenPoint?.inFront != true }
        val fallbackLeft = behind.filter { it.relativeBearingDegrees < 0 }
            .minByOrNull { kotlin.math.abs(it.relativeBearingDegrees) }
        val fallbackRight = behind.filter { it.relativeBearingDegrees >= 0 }
            .minByOrNull { kotlin.math.abs(it.relativeBearingDegrees) }
        val status = when {
            grouped.isNotEmpty() -> when {
                grouped.any { it.onPlane } -> "3D закреплено на отслеживаемой плоскости (ORB)"
                grouped.any { it.anchor.placementKind == "geo" } ->
                    "GPS-кролик виден сразу · положение приблизительное"
                else -> ""
            }
            selected.any { a -> a.placementKind in setOf("texture", "aruco") } &&
                grouped.none { it.onPlane } -> "Плоскости вне кадра — верни камеру к сохранённым меткам"
            raw.isEmpty() -> "Метка рядом — захвати плоскость и закрепи на ней модель"
            basis == null -> "Ожидание компаса"
            outside.any { it.screenPoint?.inFront == true } -> "Поверни или наклони камеру к метке"
            else -> "Разверни камеру в сторону метки"
        }
        return GeoScene(visible = grouped, offscreen = outside,
            offscreenLeft = left ?: fallbackLeft,
            offscreenRight = right ?: fallbackRight,
            offscreenAbove = above, offscreenBelow = below, status = status)
    }
}
