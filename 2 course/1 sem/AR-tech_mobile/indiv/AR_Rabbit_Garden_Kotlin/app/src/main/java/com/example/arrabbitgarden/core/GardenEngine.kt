package com.example.arrabbitgarden.core

import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/** Координаты существуют в единичном квадрате захваченной физической плоскости. */
enum class RabbitStage { APPEARING, RESTING, TO_GRASS, EATING, GOING_HOME }

data class Rabbit(
    val id: Long,
    val home: PlaneUv,
    var location: PlaneUv,
    var sizeMeters: Double = 0.105,
    var feedings: Int = 0,
    var stage: RabbitStage = RabbitStage.APPEARING,
    var stageSinceMs: Long = 0L,
    var headingDegrees: Float = 15f,
    var destination: PlaneUv? = null,
    // GPS-метаданные справочные; сцена всегда закреплена через UV/OpenCV.
    var latitude: Double? = null,
    var longitude: Double? = null,
    var gpsAccuracyMeters: Float? = null,
    var gpsTimeUtcMs: Long? = null
) {
    /** Реальный процент роста: от 0% при появлении до 100% при максимальном размере. */
    val growthPercent: Int get() = (((sizeMeters - 0.105) / (0.37 - 0.105)) * 100)
        .roundToInt().coerceIn(0, 100)
}


data class Grass(
    val uv: PlaneUv,
    val assignedRabbitId: Long,
    val launchedAtMs: Long,
    var consumed: Boolean = false
)

/** События истории хранят UTC-время, а движение использует монотонное время сессии. */
data class GardenEvent(val timestampUtcMs: Long, val rabbitId: Long, val kind: Kind) {
    enum class Kind { SPAWN, GRASS, FED, RETURNED, PHOTO, DELETE }
}

/** Механика не зависит от Android, GPS и движения камеры. Её можно тестировать на JVM. */
class GardenEngine {
    val events: MutableList<GardenEvent> = mutableListOf()
    private fun remember(id: Long, kind: GardenEvent.Kind) {
        events.add(GardenEvent(System.currentTimeMillis(), id, kind))
        while (events.size > 180) events.removeAt(0)
    }
    fun rememberPhoto() { remember(0, GardenEvent.Kind.PHOTO) }
    val rabbits: MutableList<Rabbit> = mutableListOf()
    var grass: Grass? = null
        private set
    private var sequence = 0L
    /** Последний выданный номер сохраняется даже после удаления всех кроликов. */
    val lastIssuedRabbitId: Long get() = sequence
    var speedMetersPerSecond = 0.14
    var maxRabbits = 8

    fun addRabbit(uv: PlaneUv, now: Long): Rabbit? {
        if (rabbits.size >= maxRabbits || !GardenGrid.contains(uv)) return null
        sequence = (sequence + 1).coerceAtLeast((rabbits.maxOfOrNull { it.id } ?: 0L) + 1L)
        return Rabbit(sequence, uv, uv, stageSinceMs = now).also {
            rabbits.add(it)
            remember(it.id, GardenEvent.Kind.SPAWN)
        }
    }

    /** Новую траву получает ближайший свободный кролик (при необходимости — подождать). */
    fun throwGrass(uv: PlaneUv, now: Long): Boolean {
        if (grass != null || rabbits.isEmpty() || !GardenGrid.contains(uv)) return false
        // Выбираем именно ближайшего среди ВСЕХ. Если он занят — новую траву не ставим.
        val candidate = rabbits.minByOrNull { distanceMeters(it.location, uv) } ?: return false
        if (candidate.stage != RabbitStage.RESTING && candidate.stage != RabbitStage.APPEARING) return false
        grass = Grass(uv, candidate.id, now)
        remember(candidate.id, GardenEvent.Kind.GRASS)
        candidate.destination = uv
        // Не прерываем появление маленького кролика, если корм положили сразу.
        if (candidate.stage != RabbitStage.APPEARING) {
            candidate.stage = RabbitStage.TO_GRASS
            candidate.stageSinceMs = now
        }
        return true
    }

    /** Удаление освобождает место; если кролик ел, его траву также убираем. */
    fun deleteRabbit(id: Long): Boolean {
        val index = rabbits.indexOfFirst { it.id == id }
        if (index < 0) return false
        rabbits.removeAt(index)
        if (grass?.assignedRabbitId == id) grass = null
        remember(id, GardenEvent.Kind.DELETE)
        return true
    }

    fun update(now: Long, dtSeconds: Double) {
        val dt = dtSeconds.coerceIn(0.0, 0.12)
        for (rabbit in rabbits) {
            when (rabbit.stage) {
                RabbitStage.APPEARING -> if (now - rabbit.stageSinceMs >= 1250) {
                    rabbit.stage = if (grass?.assignedRabbitId == rabbit.id)
                        RabbitStage.TO_GRASS else RabbitStage.RESTING
                    rabbit.stageSinceMs = now
                }
                RabbitStage.TO_GRASS -> {
                    // Полёт травы длится 650 мс: кролик начинает идти после посадки.
                    val food = grass
                    if (food != null && now - food.launchedAtMs >= 650 &&
                        moveTowards(rabbit, rabbit.destination ?: rabbit.home, dt)) {
                        rabbit.stage = RabbitStage.EATING
                        rabbit.stageSinceMs = now
                    }
                }
                RabbitStage.EATING -> if (now - rabbit.stageSinceMs >= 1400) {
                    rabbit.feedings++
                    remember(rabbit.id, GardenEvent.Kind.FED)
                    rabbit.sizeMeters = min(0.37, rabbit.sizeMeters + 0.035)
                    grass = null
                    rabbit.destination = rabbit.home
                    rabbit.stage = RabbitStage.GOING_HOME
                    rabbit.stageSinceMs = now
                }
                RabbitStage.GOING_HOME -> if (moveTowards(rabbit, rabbit.home, dt)) {
                    // Всегда возвращаем ТОЧНО исходные UV, без накопления ошибки.
                    rabbit.location = rabbit.home
                    rabbit.destination = null
                    rabbit.stage = RabbitStage.RESTING
                    rabbit.stageSinceMs = now
                    remember(rabbit.id, GardenEvent.Kind.RETURNED)
                }
                RabbitStage.RESTING -> Unit
            }
        }
    }

    private fun moveTowards(rabbit: Rabbit, target: PlaneUv, dt: Double): Boolean {
        val du = (target.u - rabbit.location.u) * 0.80
        val dv = (target.v - rabbit.location.v) * 0.56
        val remaining = hypot(du, dv)
        if (remaining < 0.008) { rabbit.location = target; return true }
        val step = speedMetersPerSecond.coerceIn(0.03, 0.55) * dt
        if (remaining <= step) { rabbit.location = target; return true }
        val fraction = step / remaining
        rabbit.location = PlaneUv(
            (rabbit.location.u + (target.u - rabbit.location.u) * fraction).coerceIn(GardenGrid.MIN_UV, GardenGrid.MAX_UV),
            (rabbit.location.v + (target.v - rabbit.location.v) * fraction).coerceIn(GardenGrid.MIN_UV, GardenGrid.MAX_UV)
        )
        rabbit.headingDegrees = Math.toDegrees(atan2(du, -dv)).toFloat()
        return false
    }

    companion object {
        /** Номинальный масштаб участка из ЛР6: 0,8 × 0,56 м. */
        fun distanceMeters(a: PlaneUv, b: PlaneUv): Double =
            hypot((a.u - b.u) * 0.80, (a.v - b.v) * 0.56)
    }

    fun restore(saved: List<Rabbit>, savedEvents: List<GardenEvent> = emptyList(),
                lastRabbitId: Long = 0L) {
        events.clear()
        events.addAll(savedEvents.takeLast(180))
        rabbits.clear()
        rabbits.addAll(saved.take(maxRabbits).map {
            it.copy(location = it.home, stage = RabbitStage.RESTING,
                destination = null, stageSinceMs = 0L)
        })
        grass = null
        // Не переиспользуем номер удалённого кролика после перезапуска приложения.
        sequence = maxOf(lastRabbitId, rabbits.maxOfOrNull { it.id } ?: 0L,
            events.maxOfOrNull { it.rabbitId } ?: 0L)
    }

    fun clear() {
        rabbits.clear(); grass = null; sequence = 0L; events.clear()
    }
}
