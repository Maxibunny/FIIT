package com.example.arlocationanchors

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Локальная SQLite-база без интернета / GMS.
 * Обновление до v5 использует ALTER TABLE: существующие метки не стираются.
 */
class AnchorDatabase(context: Context) : SQLiteOpenHelper(context, "location_anchors.db", null, 5) {
    private val referenceDirectory = context.applicationContext.filesDir
    private val table = "anchors"
    private val projection = arrayOf("id", "name", "latitude", "longitude", "altitude", "created_at", "accuracy_m", "category", "description", "hidden", "zone_radius_m", "content_key", "placed", "placement_kind", "placement_u", "placement_v", "preview_bearing_deg", "preview_elevation_deg")

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE anchors (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            name TEXT NOT NULL,
            latitude REAL NOT NULL,
            longitude REAL NOT NULL,
            altitude REAL,
            created_at INTEGER NOT NULL,
            accuracy_m REAL,
            category TEXT NOT NULL DEFAULT 'place',
            description TEXT NOT NULL DEFAULT '',
            hidden INTEGER NOT NULL DEFAULT 0,
            zone_radius_m REAL NOT NULL DEFAULT 80.0,
            content_key TEXT NOT NULL DEFAULT 'geo_bunny.obj',
            placed INTEGER NOT NULL DEFAULT 0,
            placement_kind TEXT NOT NULL DEFAULT '',
            placement_u REAL NOT NULL DEFAULT 0.5,
            placement_v REAL NOT NULL DEFAULT 0.5,
            preview_bearing_deg REAL,
            preview_elevation_deg REAL
        )""".trimIndent())
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE anchors ADD COLUMN accuracy_m REAL")
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE anchors ADD COLUMN category TEXT NOT NULL DEFAULT 'place'")
            db.execSQL("ALTER TABLE anchors ADD COLUMN description TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE anchors ADD COLUMN hidden INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE anchors ADD COLUMN zone_radius_m REAL NOT NULL DEFAULT 80.0")
            db.execSQL("ALTER TABLE anchors ADD COLUMN content_key TEXT NOT NULL DEFAULT 'geo_bunny.obj'")
            db.execSQL("ALTER TABLE anchors ADD COLUMN placed INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE anchors ADD COLUMN placement_kind TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE anchors ADD COLUMN placement_u REAL NOT NULL DEFAULT 0.5")
            db.execSQL("ALTER TABLE anchors ADD COLUMN placement_v REAL NOT NULL DEFAULT 0.5")
            // Исторические GPS-объекты были видимы без тапа. Сохраняем их GPS-отображение,
            // но НЕ выдаём за устойчивые 6DoF surface anchors.
            db.execSQL("UPDATE anchors SET placed = 1, placement_kind = 'geo'")
        }
        if (oldVersion < 5) {
            // Старые POI останутся на месте; NULL означает отсутствие данных о направлении.
            db.execSQL("ALTER TABLE anchors ADD COLUMN preview_bearing_deg REAL")
            db.execSQL("ALTER TABLE anchors ADD COLUMN preview_elevation_deg REAL")
        }
    }

    fun insert(anchor: GeoAnchor): Long = writableDatabase.insertOrThrow(table, null, values(anchor, includeGeo = true))

    /** Обновлять позицию GPS нельзя: редактируем только пользовательские поля. */
    fun update(anchor: GeoAnchor): Boolean = writableDatabase.update(
        table, values(anchor, includeGeo = false), "id = ?", arrayOf(anchor.id.toString())
    ) > 0

    /** Атомарно сохраняем привязанный контент, не трогая GPS-координаты. */
    fun markPlaced(id: Long, kind: String, u: Double, v: Double): Boolean {
        require(kind in setOf("texture", "aruco", "arcore"))
        require(u.isFinite() && v.isFinite() && u in 0.0..1.0 && v in 0.0..1.0)
        val updated = writableDatabase.update(table, ContentValues().apply {
            put("placed", 1)
            put("placement_kind", kind)
            put("placement_u", u)
            put("placement_v", v)
        }, "id = ?", arrayOf(id.toString())) > 0
        // If the user re-attaches to an ArUco/ARCore plane, the old texture
        // reference must not remain a misleading, orphaned relocalization file.
        if (updated && kind != "texture") removeReference(id)
        return updated
    }

    fun setZoneRadius(id: Long, meters: Double): Boolean = writableDatabase.update(
        table, ContentValues().apply { put("zone_radius_m", meters.coerceIn(20.0, 300.0)) },
        "id = ?", arrayOf(id.toString())
    ) > 0

    fun delete(id: Long): Boolean {
        val deleted = writableDatabase.delete(table, "id = ?", arrayOf(id.toString())) > 0
        if (deleted) removeReference(id)
        return deleted
    }
    private fun removeReference(id: Long) {
        if (id <= 0L) return
        java.io.File(referenceDirectory, "surface_${id}.cvref").delete()
        java.io.File(referenceDirectory, "surface_${id}.cvref.tmp").delete()
    }
    fun deleteNewest(): Boolean = getLatest(1).firstOrNull()?.let { delete(it.id) } ?: false
    fun getLatest(limit: Int = 5): List<GeoAnchor> = read(limit.coerceAtLeast(1).toString())
    fun getAll(): List<GeoAnchor> = read(null)
    fun getById(id: Long): GeoAnchor? = readableDatabase.query(
        table, projection, "id = ?", arrayOf(id.toString()), null, null, null, "1"
    ).use { c -> if (c.moveToFirst()) parse(c) else null }

    /** Удобный счётчик последовательных имён: Место 001, Место 002... */
    fun nextDefaultName(category: AnchorCategory): String {
        val regex = Regex("^${Regex.escape(category.label)} (\\d+)$")
        val last = getAll().mapNotNull { regex.matchEntire(it.name)?.groupValues?.get(1)?.toIntOrNull() }.maxOrNull() ?: 0
        return "${category.label} %03d".format(java.util.Locale.US, last + 1)
    }

    private fun values(a: GeoAnchor, includeGeo: Boolean) = ContentValues().apply {
        put("name", a.name.take(60))
        put("category", AnchorCategory.of(a.category).key)
        put("description", a.description.take(500))
        put("hidden", if (a.hidden) 1 else 0)
        if (includeGeo) {
            put("zone_radius_m", a.zoneRadiusMeters.coerceIn(20.0, 300.0))
            put("content_key", a.contentKey)
            put("placed", if (a.placed) 1 else 0)
            put("placement_kind", a.placementKind)
            put("placement_u", a.placementU.coerceIn(0.0, 1.0))
            put("placement_v", a.placementV.coerceIn(0.0, 1.0))
            if (a.previewBearingDegrees?.isFinite() == true)
                put("preview_bearing_deg", a.previewBearingDegrees)
            else putNull("preview_bearing_deg")
            if (a.previewElevationDegrees?.isFinite() == true)
                put("preview_elevation_deg", a.previewElevationDegrees)
            else putNull("preview_elevation_deg")
        }
        if (includeGeo) {
            put("latitude", a.latitude)
            put("longitude", a.longitude)
            if (a.altitude == null) putNull("altitude") else put("altitude", a.altitude)
            put("created_at", a.createdAt)
            if (a.accuracyMeters == null) putNull("accuracy_m") else put("accuracy_m", a.accuracyMeters)
        }
    }

    private fun read(limit: String?): List<GeoAnchor> = readableDatabase.query(
        table, projection, null, null, null, null, "created_at DESC, id DESC", limit
    ).use { c -> buildList { while (c.moveToNext()) add(parse(c)) } }

    private fun parse(c: Cursor) = GeoAnchor(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        name = c.getString(c.getColumnIndexOrThrow("name")),
        latitude = c.getDouble(c.getColumnIndexOrThrow("latitude")),
        longitude = c.getDouble(c.getColumnIndexOrThrow("longitude")),
        altitude = c.getColumnIndexOrThrow("altitude").let { if (c.isNull(it)) null else c.getDouble(it) },
        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at")),
        accuracyMeters = c.getColumnIndexOrThrow("accuracy_m").let { if (c.isNull(it)) null else c.getFloat(it) },
        category = c.getString(c.getColumnIndexOrThrow("category")) ?: "place",
        description = c.getString(c.getColumnIndexOrThrow("description")) ?: "",
        hidden = c.getInt(c.getColumnIndexOrThrow("hidden")) != 0,
        zoneRadiusMeters = c.getDouble(c.getColumnIndexOrThrow("zone_radius_m")),
        contentKey = c.getString(c.getColumnIndexOrThrow("content_key")) ?: "geo_bunny.obj",
        placed = c.getInt(c.getColumnIndexOrThrow("placed")) != 0,
        placementKind = c.getString(c.getColumnIndexOrThrow("placement_kind")) ?: "",
        placementU = c.getDouble(c.getColumnIndexOrThrow("placement_u")),
        placementV = c.getDouble(c.getColumnIndexOrThrow("placement_v")),
        previewBearingDegrees = c.getColumnIndexOrThrow("preview_bearing_deg")
            .let { if (c.isNull(it)) null else c.getDouble(it) },
        previewElevationDegrees = c.getColumnIndexOrThrow("preview_elevation_deg")
            .let { if (c.isNull(it)) null else c.getDouble(it) }
    )
}
