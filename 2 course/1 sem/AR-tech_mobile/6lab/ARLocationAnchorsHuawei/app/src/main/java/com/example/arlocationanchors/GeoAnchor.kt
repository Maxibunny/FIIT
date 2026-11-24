package com.example.arlocationanchors

/**
 * Сохранённая географическая метка (не ARCore Anchor).
 * Координаты неизменяемы после создания: редактирование меняет только описание/тип/название.
 * hidden выключает её отображение в камере, но сохраняет в журнале.
 */
data class GeoAnchor(
    val id: Long = 0L,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val altitude: Double?,
    val createdAt: Long,
    val accuracyMeters: Float? = null,
    val category: String = AnchorCategory.PLACE.key,
    val description: String = "",
    val hidden: Boolean = false,
    /** Персональный радиус зоны, в которой разрешён тап по поверхности. */
    val zoneRadiusMeters: Double = 80.0,
    /** Тип содержимого POI, пока один реальный OBJ-кролик. */
    val contentKey: String = "geo_bunny.obj",
    /** Был ли пользовательский тап на найденной поверхности. */
    val placed: Boolean = false,
    /** texture — ORB; aruco — маркер; arcore — нативный Plane Anchor (в сессии). */
    val placementKind: String = "",
    val placementU: Double = 0.5,
    val placementV: Double = 0.5,
    /** Направление виртуальной GPS-опоры при создании: НЕ физический ARCore Anchor. */
    val previewBearingDegrees: Double? = null,
    val previewElevationDegrees: Double? = null
)
