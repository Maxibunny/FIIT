package com.example.arrabbitgarden.data

import com.example.arrabbitgarden.core.*

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Локальные UV-адреса и история; при включении опции — справочные GPS-поля. */
class GardenStorage(private val context: Context) {
    private val file: File get() = File(context.filesDir, "rabbit_garden.json")
    private val pref = context.getSharedPreferences("garden_settings", Context.MODE_PRIVATE)

    fun save(engine: GardenEngine) {
        val root = JSONObject()
        root.put("version", 2)
        // Номер последнего созданного кролика нельзя терять при удалении последнего.
        root.put("lastId", engine.lastIssuedRabbitId)
        root.put("events", JSONArray().apply {
            engine.events.takeLast(180).forEach { event -> put(JSONObject().apply {
                put("timestamp", event.timestampUtcMs)
                put("id", event.rabbitId)
                put("kind", event.kind.name)
            }) }
        })
        root.put("bunnies", JSONArray().apply {
            engine.rabbits.forEach { b -> put(JSONObject().apply {
                put("id", b.id)
                put("u", b.home.u)
                put("v", b.home.v)
                put("size", b.sizeMeters)
                put("fed", b.feedings)
                b.latitude?.let { put("lat", it) }
                b.longitude?.let { put("lon", it) }
                b.gpsAccuracyMeters?.let { put("gps_accuracy", it.toDouble()) }
                b.gpsTimeUtcMs?.let { put("gps_time", it) }
            }) }
        })
        // Атомарная замена защищает от обрыва во время записи.
        val tmp = File(context.filesDir, "rabbit_garden.tmp")
        tmp.writeText(root.toString())
        if (!tmp.renameTo(file)) { tmp.copyTo(file, overwrite = true); tmp.delete() }
    }

    /** Сохраняем даже удалённые номера, чтобы история не ссылалась на нового кролика. */
    fun loadLastRabbitId(): Long = try {
        if (!file.exists()) 0L
        else JSONObject(file.readText()).optLong("lastId", 0L).coerceAtLeast(0L)
    } catch (_: Exception) { 0L }

    /** Удаление происходит через то же хранилище, что использует AR-сессия. */
    /** Фото может дописаться, пока AR-экран находится на паузе.
     * Добавляем событие из актуального файла, чтобы не восстановить удалённого кролика.
     */
    fun rememberPhotoWhilePaused() {
        val engine = GardenEngine()
        engine.restore(load(), loadEvents(), loadLastRabbitId())
        engine.rememberPhoto()
        save(engine)
    }

    fun deleteRabbit(id: Long): Boolean {
        val engine = GardenEngine()
        engine.restore(load(), loadEvents(), loadLastRabbitId())
        if (!engine.deleteRabbit(id)) return false
        save(engine)
        return true
    }

    fun load(): List<Rabbit> {
        return try {
        if (!file.exists()) return emptyList()
        val array = JSONObject(file.readText()).optJSONArray("bunnies") ?: return emptyList()
        (0 until array.length()).mapNotNull { i ->
            val value = array.optJSONObject(i) ?: return@mapNotNull null
            val u = value.optDouble("u", Double.NaN)
            val v = value.optDouble("v", Double.NaN)
            val id = value.optLong("id", 0)
            if (id <= 0 || !u.isFinite() || !v.isFinite() || u !in GardenGrid.MIN_UV..GardenGrid.MAX_UV ||
                v !in GardenGrid.MIN_UV..GardenGrid.MAX_UV)
                return@mapNotNull null
            val home = PlaneUv(u, v)
            Rabbit(id, home, home,
                sizeMeters = value.optDouble("size", 0.105).coerceIn(0.08, 0.37),
                feedings = value.optInt("fed", 0).coerceAtLeast(0),
                stage = RabbitStage.RESTING,
                latitude = value.optDouble("lat", Double.NaN).takeIf { it.isFinite() && it in -90.0..90.0 },
                longitude = value.optDouble("lon", Double.NaN).takeIf { it.isFinite() && it in -180.0..180.0 },
                gpsAccuracyMeters = value.optDouble("gps_accuracy", Double.NaN)
                    .takeIf { it.isFinite() && it > 0.0 }?.toFloat(),
                gpsTimeUtcMs = value.optLong("gps_time", 0L).takeIf { it > 0 })
        }
        } catch (_: Exception) { emptyList() }
    }

    fun loadEvents(): List<GardenEvent> {
        return try {
            val items = JSONObject(file.readText()).optJSONArray("events") ?: return emptyList()
            (0 until items.length()).mapNotNull { index ->
                val entry = items.optJSONObject(index) ?: return@mapNotNull null
                val time = entry.optLong("timestamp", 0L)
                val id = entry.optLong("id", 0L)
                val kind = GardenEvent.Kind.entries.firstOrNull {
                    it.name == entry.optString("kind", "")
                }
                if (time <= 0 || kind == null) null else GardenEvent(time, id, kind)
            }.takeLast(180)
        } catch (_: Exception) { emptyList() }
    }

    fun clear() { file.delete(); File(context.filesDir, "surface_1.cvref").delete() }

    fun gridEnabled(): Boolean = pref.getBoolean("grid", true)
    fun geotagsEnabled(): Boolean = pref.getBoolean("geotags", false)
    fun speed(): Double = (pref.getInt("speed", 45) / 100.0 * 0.28 + 0.06)
    fun sizeScale(): Float = (pref.getInt("size", 40) / 100f * 0.65f + 0.72f)
    fun preferences() = pref
}
