package com.example.arlocationanchors

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location

/**
 * Вычисляет направление камеры БЕЗ гироскопа и без ARCore.
 *
 * Источники:
 * - TYPE_ACCELEROMETER -> направление силы тяжести;
 * - TYPE_MAGNETIC_FIELD -> направление магнитного поля;
 * - SensorManager.getRotationMatrix/getOrientation -> ориентация устройства.
 *
 * Для телефона без одного из этих датчиков provider просто сообщает available=false,
 * приложение при этом не падает: GPS/БД продолжат работать.
 */
class SensorHeadingProvider(
    context: Context,
    private val onHeadingChanged: (headingTrueNorth: Float, cameraPitchDegrees: Float, sensorAccuracy: Int, cameraBasis: CameraBasis) -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magnetometer = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    private val gravity = FloatArray(3)
    private val geomagnetic = FloatArray(3)
    private var haveGravity = false
    private var haveMagnetic = false
    private var magneticAccuracy = SensorManager.SENSOR_STATUS_UNRELIABLE

    /** Магнитное склонение переводит магнитный север в истинный. */
    private var declinationDegrees = 0f

    /** Сглаженное значение снижает дрожание карточек на экране. */
    private val orientationFilter = CameraBasisFilter()

    val available: Boolean
        get() = accelerometer != null && magnetometer != null

    fun start() {
        haveGravity = false
        haveMagnetic = false
        orientationFilter.reset()
        accelerometer?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        magnetometer?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    /** Обновляем склонение при новой геопозиции пользователя. */
    fun updateLocation(location: Location) {
        val altitude = if (location.hasAltitude()) location.altitude.toFloat() else 0f
        val field = GeomagneticField(
            location.latitude.toFloat(),
            location.longitude.toFloat(),
            altitude,
            System.currentTimeMillis()
        )
        declinationDegrees = field.declination
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                if (!haveGravity) event.values.copyInto(gravity, 0, 0, 3)
                else lowPass(event.values, gravity)
                haveGravity = true
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                if (!haveMagnetic) event.values.copyInto(geomagnetic, 0, 0, 3)
                else lowPass(event.values, geomagnetic)
                haveMagnetic = true
            }
        }

        if (!haveGravity || !haveMagnetic) return

        val rotation = FloatArray(9)
        val inclination = FloatArray(9)
        if (!SensorManager.getRotationMatrix(rotation, inclination, gravity, geomagnetic)) return

        // Наиболее важное исправление ЛР №5: получаем ВСЕ три оси задней камеры,
        // а не угадываем положение метки по одному азимуту + приблизительному pitch.
        // Матрица R преобразует Android device -> магнитный ENU. Коррекция
        // магнитного склонения переводит ориентацию в истинный географический ENU.
        val basis = orientationFilter.push(
            CameraBasis.fromAndroidRotation(rotation, declinationDegrees.toDouble())
        )
        onHeadingChanged(basis.headingDegrees.toFloat(),
            basis.elevationDegrees.toFloat().coerceIn(-89f, 89f), magneticAccuracy, basis)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (sensor?.type == Sensor.TYPE_MAGNETIC_FIELD) {
            magneticAccuracy = accuracy
        }
    }

    private fun lowPass(input: FloatArray, output: FloatArray) {
        val alpha = 0.18f
        for (i in 0..2) {
            output[i] += alpha * (input[i] - output[i])
        }
    }

}
