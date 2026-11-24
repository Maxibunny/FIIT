package com.example.arlocationanchors

import android.Manifest
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Session

/**
 * Native Plane Detection. Геолокация полностью изолирована в AndroidZoneEventSource.
 * Activity и GLSurface renderer получают только события геозон и ID меток, без GPS.
 * На устройствах без сертифицированной поддержки ARCore остаётся CameraX/OpenCV.
 */
class ArCorePlaneActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_POI_ID = "arcore_poi_id"
    }

    private lateinit var database: AnchorDatabase
    private lateinit var zones: LocationZoneManager
    private lateinit var locationEvents: AndroidZoneEventSource
    private lateinit var gl: GLSurfaceView
    private lateinit var renderer: ArCorePlaneRenderer
    private lateinit var header: TextView
    private lateinit var info: TextView
    private lateinit var chooseButton: Button
    private val placement = SurfacePlacementController()
    private var preferredId = -1L
    private var installRequested = false
    private var session: Session? = null
    private var runningGl = false
    private var lastArMessage = "Наведи камеру на поверхность"
    private var activityVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferredId = intent.getLongExtra(EXTRA_POI_ID, -1L)
        database = AnchorDatabase(this)
        zones = LocationZoneManager(database).also { it.reload() }
        locationEvents = AndroidZoneEventSource(this, zones) { result ->
            // AR only consumes geographic *events* and IDs, never GPS coordinates.
            val prefer = preferredId.takeIf { it in result.insideIds }
            placement.accept(result.events, prefer)
            val active = placement.activePoiId
            if (runningGl) gl.queueEvent { renderer.allowPlacementFor(active) }
            refreshStatus()
        }
        renderer = ArCorePlaneRenderer(
            this,
            onPlaced = { id -> database.markPlaced(id, "arcore", 0.5, 0.5) },
            onStatus = { text -> runOnUiThread {
                lastArMessage = text
                if (!isFinishing && !isDestroyed) refreshStatus()
            } }
        )
        gl = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    val x = event.x
                    val y = event.y
                    queueEvent { renderer.tap(x, y) }
                    true
                } else event.actionMasked == MotionEvent.ACTION_DOWN
            }
        }
        header = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.WHITE)
            setBackgroundColor(0xC9001722.toInt())
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        info = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.WHITE)
            setBackgroundColor(0xD4001722.toInt())
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        chooseButton = Button(this).apply {
            text = "Выбрать POI"
            setOnClickListener { choosePoi() }
        }
        val back = Button(this).apply {
            text = "Назад"
            setOnClickListener { finish() }
        }
        val frame = FrameLayout(this).apply {
            addView(gl, FrameLayout.LayoutParams(-1, -1))
            val top = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(back, LinearLayout.LayoutParams(dp(100), dp(54)))
                addView(header, LinearLayout.LayoutParams(0, -2, 1f))
            }
            addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
            val bottom = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(info, LinearLayout.LayoutParams(-1, -2))
                addView(chooseButton, LinearLayout.LayoutParams(-1, dp(56)))
            }
            addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        }
        setContentView(frame)
        refreshStatus()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + .5f).toInt()

    override fun onResume() {
        super.onResume()
        activityVisible = true
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            showUnavailable("Требуется разрешение на камеру и точное местоположение. Вернись в основной экран и разреши доступ.")
            return
        }
        startArSession()
    }

    private fun startArSession(supportChecked: Boolean = false) {
        if (!activityVisible || isFinishing || runningGl) return
        try {
            val ar = ArCoreApk.getInstance()
            if (!supportChecked) {
                val availability = ar.checkAvailability(this)
                if (availability.isUnsupported) {
                    showUnavailable("Устройство не поддерживает ARCore Plane Detection. Используй основной режим CameraX/OpenCV.")
                    return
                }
                if (availability.isUnknown) {
                    info.text = "Определяем поддержку ARCore…"
                    ar.checkAvailabilityAsync(this) { result -> runOnUiThread {
                        if (!activityVisible || isFinishing || isDestroyed) return@runOnUiThread
                        if (result.isSupported) startArSession(supportChecked = true)
                        else showUnavailable("ARCore не подтвердил поддержку на этом устройстве: $result")
                    } }
                    return
                }
            }
            when (ar.requestInstall(this, !installRequested)) {
                ArCoreApk.InstallStatus.INSTALL_REQUESTED -> {
                    installRequested = true
                    info.text = "Необходим Google Play Services for AR"
                    return
                }
                ArCoreApk.InstallStatus.INSTALLED -> Unit
            }
            if (session == null) {
                session = Session(this).also { arSession ->
                    val config = Config(arSession).apply {
                        planeFindingMode = Config.PlaneFindingMode.DISABLED
                        updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
                        focusMode = Config.FocusMode.AUTO
                    }
                    arSession.configure(config)
                }
            }
            val arSession = session ?: return
            arSession.resume()
            renderer.useSession(arSession)
            gl.onResume()
            runningGl = true
            // Start only after a live ARCore session exists, preventing camera races.
            locationEvents.start()
        } catch (e: Exception) {
            showUnavailable("ARCore не запустился: ${e.javaClass.simpleName}: ${e.message ?: "ошибка"}")
        }
    }

    override fun onPause() {
        activityVisible = false
        locationEvents.stop()
        if (runningGl) {
            gl.onPause()
            runningGl = false
        }
        try { session?.pause() } catch (_: Exception) { }
        super.onPause()
    }

    override fun onDestroy() {
        // detach anchors AFTER the GL render loop has been paused
        renderer.releaseAnchors()
        session?.close()
        database.close()
        super.onDestroy()
    }

    private fun choosePoi() {
        val choices = locationEvents.pois().filter { it.id in placement.allowedPoiIds && !it.hidden }
        if (choices.isEmpty()) {
            AlertDialog.Builder(this).setMessage("Вне зоны меток. Новое размещение заблокировано.")
                .setPositiveButton("Понятно", null).show()
            return
        }
        AlertDialog.Builder(this).setTitle("Активная геометка")
            .setItems(choices.map { it.name }.toTypedArray()) { _, index ->
                val id = choices[index].id
                preferredId = id
                placement.select(id)
                if (runningGl) gl.queueEvent { renderer.allowPlacementFor(id) }
                refreshStatus()
            }.setNegativeButton("Отмена", null).show()
    }

    private fun refreshStatus() {
        if (!::header.isInitialized || !::info.isInitialized) return
        val active = placement.activePoiId?.let { id -> locationEvents.pois().firstOrNull { it.id == id } }
        header.text = "ARCore · ${active?.name ?: "Вне геозоны"}"
        info.text = if (active == null)
            "Размещение запрещено вне зоны. Уже установленные 3D-якоря остаются на месте до конца AR-сессии.\n$lastArMessage"
        else "Наведи камеру на пол/стол, дождись обнаружения плоскости и коснись её.\n$lastArMessage"
        chooseButton.isEnabled = active != null
    }

    private fun showUnavailable(message: String) {
        AlertDialog.Builder(this)
            .setTitle("ARCore Plane Detection недоступен")
            .setMessage(message)
            .setPositiveButton("Вернуться") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }
}
