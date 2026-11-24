package com.example.arlocationanchors

import android.Manifest
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.AspectRatio
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.example.arlocationanchors.databinding.ActivityMainBinding
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.opencv.android.OpenCVLoader
import kotlin.math.atan

/**
 * Важный принцип: включённый GPS ≠ полученные координаты.
 * Системный LocationManager сообщает об обновлении координат асинхронно.
 * Пока геоданные выключены/сигнал старый/точность низкая, добавление запрещено.
 * 3D-модели рисуются GeoGlRenderer через OpenGL ES 2.0, а не Canvas.
 * Это CameraX/OpenCV fallback; отдельный ArCorePlaneActivity реализует нативные плоскости.
 */
class MainActivity : AppCompatActivity(), LocationListener {
    companion object {
        private const val LATEST_ANCHOR_COUNT = 5
        private const val DEFAULT_CUTOFF_METERS = 600
        private const val MIN_CUTOFF_METERS = 25
        private const val MAX_CUTOFF_METERS = 2000
        // Do not discard saved POIs just because more than ten exist nearby.
        private const val NEAREST_COUNT = Int.MAX_VALUE
        private const val MAX_SAVE_ACCURACY_METERS = FixQuality.MAX_SAVE_ACCURACY_M
        private const val MAX_SCENE_FPS = 25
    }

    private lateinit var binding: ActivityMainBinding
    private lateinit var locationManager: LocationManager
    private lateinit var database: AnchorDatabase
    private lateinit var geoZones: LocationZoneManager
    private val arPlacement = SurfacePlacementController()
    private lateinit var settings: AppSettings
    private var pendingNewAnchorId: Long? = null
    /** Only during placement do we draw a target; normal viewing shows rabbits alone. */
    private var placementModeActive = false
    private var manuallySelectedPoiId: Long? = null
    /** Screen-visible marker currently controlled by the LAB 6 action buttons. */
    private var lab6VisiblePoiId: Long? = null
    private var lab6VisibleIds: List<Long> = emptyList()
    // Координаты для рисунка сглажены отдельно: сохранение берёт только реальный GPS fix.
    private var visualLat: Double? = null
    private var visualLon: Double? = null
    private lateinit var headingProvider: SensorHeadingProvider
    private val mainHandler = Handler(Looper.getMainLooper())
    private var sceneQueued = false
    private var lastSceneFrameMs = 0L
    private var lastHeadingTextUpdateMs = 0L
    private var lastQuickSaveMs = 0L
    private val sceneUpdateTask = Runnable {
        sceneQueued = false
        lastSceneFrameMs = SystemClock.uptimeMillis()
        renderSceneNow()
    }

    private var currentLocation: Location? = null
    private var currentHeading: Float? = null
    private var currentBasis: CameraBasis? = null
    private var cameraPitchDegrees = 0f
    private var headingAccuracy = SensorManager.SENSOR_STATUS_UNRELIABLE
    private var anchors: List<GeoAnchor> = emptyList()
    private var cutoffMeters = DEFAULT_CUTOFF_METERS
    private var horizontalFovDegrees = 45.0
    private var cameraVerticalFovDegrees = 66.0
    // ORB/RANSAC для ЛОКАЛЬНОЙ плоскости, работает только если OpenCV загрузился.
    // Географическое позиционирование и GLES не зависят от этого режима.
    private var planeTracker: OptionalPlaneTracker? = null
    private var multiSurfaceTracker: MultiSurfaceTracker? = null
    private var lastNearbyPoiIds: Set<Long> = emptySet()
    private var loadedSurfaceSignature: List<Triple<Long, Double, Double>>? = null
    private val planeAnalysisExecutor = Executors.newSingleThreadExecutor()
    private var planeAnalysisSupported = false
    /** Temporary pairing, not a persistent SLAM world anchor: re-capture after restart. */
    private var planeAnchorId: Long? = null
    private var lastPlaneStatusUpdate = 0L
    private var cameraStarted = false
    private var cameraStarting = false
    private var cameraStreamActive = false
    private var cameraRetryCount = 0
    private var previewOnlyFallback = false
    private var activityResumed = false
    private val cameraWatchdog = object : Runnable {
        override fun run() {
            if (!activityResumed || cameraStreamActive || !hasCameraPermission()) return
            if (cameraRetryCount == 0 && cameraStarted) {
                cameraRetryCount++
                previewOnlyFallback = true
                binding.cameraStatusText.text = "Камера · восстанавливаем видеопоток (без анализа)"
                restartCamera()
            } else if (!cameraStreamActive) {
                binding.cameraStatusText.text =
                    "Камера не показывает видео. Проверь разрешение и нажми «Перезапуск камеры»"
            }
        }
    }
    private var receiverRegistered = false
    private var trackingActive = false
    private var locationError: String? = null
    private var lastProviderState: String? = null

    /** Вызывается системой, когда пользователь включает или отключает геолокацию. */
    private val providerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == LocationManager.PROVIDERS_CHANGED_ACTION ||
                intent?.action == LocationManager.MODE_CHANGED_ACTION
            ) {
                // Android может прислать оба broadcast подряд. Перезапускаем один раз.
                val nextState = providerSignature()
                if (nextState != lastProviderState) {
                    // Do not discard a fresh GPS fix just because NETWORK went down.
                    // If all system location is off, syncLocationTracking clears it.
                    syncLocationTracking(forceRestart = true, keepFreshFix = true)
                } else {
                    updateLocationUi()
                }
            }
        }
    }

    /** Раз в секунду обновляем состояние «координаты свежие / устарели». */
    private val heartbeat = object : Runnable {
        override fun run() {
            updateZoneEvents()
            updateLocationUi()
            updateOverlay()
            val glStatus = "3D · ${binding.geoGlSurface.diagnosticInfo}" +
                if (binding.geoGlSurface.diagnosticError.isNotBlank())
                    " · ${binding.geoGlSurface.diagnosticError}" else ""
            if (binding.glStatusText.text.toString() != glStatus)
                binding.glStatusText.text = glStatus
            mainHandler.postDelayed(this, 1000L)
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (hasCameraPermission()) startCamera()
        syncLocationTracking(forceRestart = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        database = AnchorDatabase(this)
        geoZones = LocationZoneManager(database)
        settings = AppSettings(this)
        // Upgrade old single-marker binding to an entry in the new per-POI schema.
        settings.precisionAnchorId.takeIf { it > 0 }?.let { legacyId ->
            database.getById(legacyId)?.takeIf { !it.placed || it.placementKind == "geo" }?.let {
                database.markPlaced(legacyId, "aruco", settings.precisionU.toDouble(), settings.precisionV.toDouble())
            }
        }
        geoZones.reload()
        // Stored fiducial linkage can be reacquired whenever the same print is visible.
        planeAnchorId = settings.precisionAnchorId.takeIf { it > 0 }
        cutoffMeters = settings.cutoffMeters
        // Пока CameraX не показал первый поток, OpenGL не включаем.
        // Так чёрный EGL-буфер не сможет перекрыть первоначальный запуск камеры.
        binding.geoGlSurface.visibility = View.GONE
        // FIT_CENTER: без боковой обрезки кадра, важно для ориентирования меток.
        binding.previewView.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        // Полный экран без letterbox: CameraX FILL_CENTER и рассчитанный ниже FOV
        // соответствуют одной и той же области камеры. Задняя камера без зеркалирования.
        binding.previewView.scaleType = PreviewView.ScaleType.FILL_CENTER
        binding.previewView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateOverlay()
        }
        // CameraX COMPATIBLE принудительно использует TextureView, как и наш EGL-слой.
        // Отдельный статус исключает путаницу между GPS, компасом и камерой.
        binding.previewView.previewStreamState.observe(this) { state ->
            cameraStreamActive = state == PreviewView.StreamState.STREAMING
            if (cameraStreamActive) mainHandler.removeCallbacks(cameraWatchdog)
            binding.geoGlSurface.visibility = if (cameraStreamActive && settings.show3d) {
                View.VISIBLE
            } else View.GONE
            binding.cameraStatusText.text = if (cameraStreamActive) {
                "Камера · видеопоток работает"
            } else if (hasCameraPermission()) {
                "Камера · ожидание видеопотока"
            } else {
                "Камера · нет разрешения"
            }
        }

        // CameraX ImageAnalysis is enabled by GPS zone events, not by UI toggles.
        // Outside zones the preview remains lightweight on Huawei.
        binding.planeOverlay.visibility = View.GONE
        binding.planeStatusText.text = "AR заблокирован: войди в зону сохранённой метки"
        binding.capturePlaneButton.isEnabled = planeTracker != null
        binding.resetPlaneButton.isEnabled = planeTracker != null
        binding.attachAnchorButton.isEnabled = planeTracker != null
        binding.planeOverlay.onPlaneTap = { x, y, viewW, viewH ->
            placeAtTrackedSurface(x, y, viewW, viewH)
        }


        headingProvider = SensorHeadingProvider(this) { heading, pitch, accuracy, basis ->
            currentBasis = basis
            cameraPitchDegrees = pitch
            currentHeading = heading
            headingAccuracy = accuracy
            // Keep the scene responsive, but avoid triggering a TextView layout 50+ times/sec.
            val now = SystemClock.uptimeMillis()
            if (now - lastHeadingTextUpdateMs >= 200) {
                lastHeadingTextUpdateMs = now
                binding.headingText.text = describeHeading(heading, accuracy)
                val inaccurate = accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE ||
                    accuracy == SensorManager.SENSOR_STATUS_ACCURACY_LOW
                binding.compassWarningText.visibility = if (inaccurate) View.VISIBLE else View.GONE
            }
            updateOverlay()
        }

        if (!headingProvider.available) {
            binding.headingText.text = "Компас недоступен — метки есть в журнале, AR-направление не работает"
        }
        // Отрисованный пин и стрелка кликабельны: открывают запись из журнала.
        binding.geoOverlay.onMarkerClick = { ids -> openMarkerDetails(ids) }
        configureControls()
        refreshAnchors()
        requestMissingPermissions()
    }

    override fun onResume() {
        super.onResume()
        activityResumed = true
        binding.geoGlSurface.onResume()
        headingProvider.start()
        // Before starting CameraX, first restore zone events for a still-fresh fix.
        if (settings.selectedId > 0 && settings.selectedId != manuallySelectedPoiId) {
            manuallySelectedPoiId = null // пользователь переключил фокус в журнале
        }
        updateZoneEvents()
        // Restores saved ORB references even when no POI zone is currently active.
        if (settings.showAllArMarkers) ensurePrecisionTracker()
        if (hasCameraPermission()) {
            startCamera()
            if (cameraStarted && !cameraStreamActive) {
                mainHandler.removeCallbacks(cameraWatchdog)
                mainHandler.postDelayed(cameraWatchdog, 7_000L)
            }
        } else binding.cameraStatusText.text = "Камера · разрешение не предоставлено"
        registerProviderReceiver()
        // Reuse a still-fresh GPS fix on quick app return; stale fixes cannot be saved.
        syncLocationTracking(forceRestart = !trackingActive, keepFreshFix = true)
        refreshAnchors() // После редактирования или удаления обновляем все POI и события зон.
        val pending = pendingNewAnchorId?.let { database.getById(it) }
        if (pending?.placed == true && pending.placementKind == "arcore") {
            placementModeActive = false
            pendingNewAnchorId = null
        }
        mainHandler.removeCallbacks(heartbeat)
        mainHandler.post(heartbeat)
    }

    override fun onPause() {
        activityResumed = false
        mainHandler.removeCallbacks(cameraWatchdog)
        mainHandler.removeCallbacks(heartbeat)
        mainHandler.removeCallbacks(sceneUpdateTask)
        sceneQueued = false
        binding.lab6FoundPanel.visibility = View.GONE
        binding.lab6SearchPanel.visibility = View.GONE
        if (receiverRegistered) {
            unregisterReceiver(providerReceiver)
            receiverRegistered = false
        }
        headingProvider.stop()
        binding.geoGlSurface.onPause()
        stopLocationUpdates()
        super.onPause()
    }

    override fun onDestroy() {
        planeAnalysisExecutor.shutdown()
        try {
            if (!planeAnalysisExecutor.awaitTermination(1500, TimeUnit.MILLISECONDS)) {
                planeAnalysisExecutor.shutdownNow()
                planeAnalysisExecutor.awaitTermination(500, TimeUnit.MILLISECONDS)
            }
        } catch (_: InterruptedException) {
            planeAnalysisExecutor.shutdownNow()
            Thread.currentThread().interrupt()
        }
        multiSurfaceTracker?.close()
        planeTracker?.close()
        database.close()
        super.onDestroy()
    }

    private fun configureControls() {
        // Pokémon GO-like uncluttered camera: primary actions are always on screen.
        // Rarely needed controls live in one menu; the compass card is clickable.
        binding.hudToggleButton.setOnClickListener { showQuickMenu() }
        binding.anchorGuide.setOnClickListener { chooseGuideTarget() }
        binding.lab6OpenButton.setOnClickListener {
            val id = lab6VisiblePoiId ?: return@setOnClickListener
            if (id in lab6VisibleIds) openMarkerDetails(listOf(id))
        }
        binding.lab6EditButton.setOnClickListener {
            val id = lab6VisiblePoiId ?: return@setOnClickListener
            if (id in lab6VisibleIds) editVisiblePoi(id)
        }
        binding.lab6NextButton.setOnClickListener {
            if (lab6VisibleIds.size < 2) return@setOnClickListener
            val index = lab6VisibleIds.indexOf(lab6VisiblePoiId).coerceAtLeast(0)
            lab6VisiblePoiId = lab6VisibleIds[(index + 1) % lab6VisibleIds.size]
            settings.guideTargetId = lab6VisiblePoiId ?: -1L
            updateOverlay()
        }
        binding.statusText.setOnClickListener { showLocationHelp() }
        binding.planeOverlay.showGrid = settings.showPlaneGrid
        binding.quickCaptureButton.setOnClickListener { binding.capturePlaneButton.performClick() }
        binding.quickPlaceButton.setOnClickListener { binding.addAnchorButton.performClick() }
        binding.cameraCreateButton.setOnClickListener { startCameraCreation() }
        binding.quickAttachButton.setOnClickListener { binding.attachAnchorButton.performClick() }
        binding.cutoffSeekBar.max = MAX_CUTOFF_METERS - MIN_CUTOFF_METERS
        binding.cutoffSeekBar.progress = cutoffMeters - MIN_CUTOFF_METERS
        binding.cutoffText.text = "Радиус: $cutoffMeters м"
        binding.cutoffSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                cutoffMeters = progress + MIN_CUTOFF_METERS
                binding.cutoffText.text = "Радиус: $cutoffMeters м"
                if (fromUser) settings.cutoffMeters = cutoffMeters
                refreshAnchorsSummary()
                updateOverlay()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        binding.locationSettingsButton.setOnClickListener {
            // Android не разрешает приложению самовольно включать геолокацию.
            // Открываем системные настройки: выбор делает сам пользователь.
            try {
                if (!systemLocationEnabled()) {
                    startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                } else if (!hasFineLocationPermission()) {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = android.net.Uri.fromParts("package", packageName, null)
                    }
                    startActivity(intent)
                } else {
                    startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                }
            } catch (_: Exception) {
                Toast.makeText(this, "Откройте Геоданные в настройках телефона", Toast.LENGTH_LONG).show()
            }
        }
        binding.refreshGpsButton.setOnClickListener {
            currentLocation = null
            visualLat = null
            visualLon = null
            syncLocationTracking(forceRestart = true)
            Toast.makeText(this, "Ищем новые координаты…", Toast.LENGTH_SHORT).show()
        }
        // One tap = save immediately. Long-press lets the user name the point first.
        binding.addAnchorButton.setOnClickListener { quickAddAnchor() }
        binding.addAnchorButton.setOnLongClickListener { showAddAnchorDialog(); true }
        binding.clearFocusButton.setOnClickListener {
            settings.selectedId = -1L
            refreshAnchors()
        }
        binding.diagnosticsButton.setOnClickListener { showDiagnostics() }
        binding.restartCameraButton.setOnClickListener {
            cameraRetryCount = 0
            previewOnlyFallback = false
            restartCamera()
        }
        binding.toggle3dButton.text = if (settings.show3d) "3D: ВКЛ" else "3D: ВЫКЛ"
        binding.toggle3dButton.setOnClickListener {
            settings.show3d = !settings.show3d
            binding.geoGlSurface.visibility = if (settings.show3d && cameraStreamActive) View.VISIBLE else View.GONE
            binding.toggle3dButton.text = if (settings.show3d) "3D: ВКЛ" else "3D: ВЫКЛ"
            // Камера не перезапускается при скрытии 3D, можно изолировать причину чёрного экрана.
            if (settings.show3d) updateOverlay()
        }
        binding.capturePlaneButton.setOnClickListener {
            if (!arPlacement.insideAnyZone) {
                Toast.makeText(this, "Вне геозоны размещение запрещено", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val engine = planeTracker
            if (engine == null || !planeAnalysisSupported) {
                Toast.makeText(this, "Нужен CameraX ImageAnalysis + OpenCV", Toast.LENGTH_LONG).show()
            } else {
                // Уже сохранённая привязка останется в SQLite; это только новый поиск.
                placementModeActive = true
                planeAnchorId = null
                engine.capture()
                updateOverlay()
                binding.planeStatusText.text = "Наведи центральную часть камеры на текстурированную плоскость…"
                Toast.makeText(this, "Держи телефон спокойно над плиткой/асфальтом", Toast.LENGTH_SHORT).show()
            }
        }
        binding.resetPlaneButton.setOnClickListener {
            if (!arPlacement.insideAnyZone) return@setOnClickListener
            planeTracker?.reset()
            planeTracker?.setAutoCaptureEnabled(true)
            placementModeActive = true
            planeAnchorId = null
            binding.planeStatusText.text = "Повторный поиск поверхности; размещённые POI сохранены"
            updateOverlay()
        }
        binding.attachAnchorButton.setOnClickListener {
            val inside = geoZones.all().filter { it.id in arPlacement.allowedPoiIds && !it.hidden }
            if (inside.isEmpty()) {
                Toast.makeText(this, "Сначала войди в геозону метки", Toast.LENGTH_LONG).show()
            } else AlertDialog.Builder(this).setTitle("Какую метку разместить?")
                .setItems(inside.map { it.name }.toTypedArray()) { _, index ->
                    arPlacement.select(inside[index].id)
                    manuallySelectedPoiId = inside[index].id
                    prepareSurfaceForActivePoi()
                    updateSimpleHint()
                }.setNegativeButton("Отмена", null).show()
        }
        binding.openJournalButton.setOnClickListener {
            startActivity(Intent(this, JournalActivity::class.java))
        }
    }

    /** Настройки размещения и геозон доступны без разработческого HUD. */
    private fun showQuickMenu() {
        val entries = arrayOf(
            "Дальность видимости · $cutoffMeters м",
            "Выбрать метку для наведения",
            "Выбрать POI для размещения (в зоне)",
            "Повторить поиск поверхности (в зоне)",
            if (settings.showGpsMarkers) "Скрыть GPS-указатели" else "Показать GPS-указатели",
            "Геоданные и разрешения",
            "Перезапустить камеру",
            "Диагностика",
            "Как пользоваться",
            "ARCore · настоящее обнаружение плоскостей (если поддерживается)",
            if (settings.showAllArMarkers) "Все метки в AR · ВКЛ (нажми, чтобы выключить)"
            else "Все метки в AR · ВЫКЛ (нажми, чтобы включить)"
        )
        AlertDialog.Builder(this).setTitle("Настройки и помощь")
            .setItems(entries) { _, which -> when (which) {
                0 -> showRadiusDialog()
                1 -> chooseGuideTarget()
                2 -> binding.attachAnchorButton.performClick()
                3 -> binding.resetPlaneButton.performClick()
                4 -> { settings.showGpsMarkers = !settings.showGpsMarkers; updateOverlay() }
                5 -> showLocationHelp()
                6 -> binding.restartCameraButton.performClick()
                7 -> showDiagnostics()
                8 -> showHowToUse()
                9 -> openNativePlaneDetection()
                10 -> {
                    settings.showAllArMarkers = !settings.showAllArMarkers
                    loadedSurfaceSignature = null
                    refreshAnchors()
                    if (settings.showAllArMarkers) ensurePrecisionTracker()
                    if (cameraStarted) restartCamera()
                    Toast.makeText(this, if (settings.showAllArMarkers)
                        "Все метки в AR включены" else "Режим одной метки", Toast.LENGTH_SHORT).show()
                }
            } }.setNegativeButton("Закрыть", null).show()
    }

    /** Реальный ARCore Plane Detection с AR Anchor доступен только на сертифицированных устройствах. */
    private fun openNativePlaneDetection() {
        if (!hasCameraPermission() || !hasFineLocationPermission()) {
            Toast.makeText(this, "Разреши камеру и точную геолокацию", Toast.LENGTH_LONG).show()
            requestMissingPermissions()
            return
        }
        val availability = try {
            com.google.ar.core.ArCoreApk.getInstance().checkAvailability(this)
        } catch (e: Exception) {
            Toast.makeText(this, "Невозможно проверить ARCore: ${e.message}", Toast.LENGTH_LONG).show()
            return
        }
        if (availability.isUnsupported) {
            AlertDialog.Builder(this).setTitle("ARCore недоступен")
                .setMessage("Данное устройство не сертифицировано для ARCore Plane Detection. " +
                    "Основной CameraX/OpenCV режим остаётся доступен для поиска фактурных плоскостей и ArUco.")
                .setPositiveButton("Понятно", null).show()
            return
        }
        if (!availability.isSupported) {
            Toast.makeText(this, "Поддержка ARCore ещё проверяется. Повтори попытку позже.", Toast.LENGTH_LONG).show()
            return
        }
        // CameraX и ARCore не должны одновременно владеть задней камерой.
        // Явно освобождаем CameraX ДО запуска второго Activity.
        val id = arPlacement.activePoiId ?: -1L
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                future.get().unbindAll()
                cameraStarted = false
                cameraStreamActive = false
                mainHandler.removeCallbacks(cameraWatchdog)
                binding.geoGlSurface.visibility = View.GONE
                startActivity(Intent(this, ArCorePlaneActivity::class.java).apply {
                    putExtra(ArCorePlaneActivity.EXTRA_POI_ID, id)
                })
            } catch (e: Exception) {
                Toast.makeText(this, "Не удалось освободить камеру: ${e.message}", Toast.LENGTH_LONG).show()
                startCamera()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun showHowToUse() {
        AlertDialog.Builder(this).setTitle("ЛР №5: размещение GPS-меток")
            .setMessage("1. Разреши точные геоданные и камеру. Дождись GPS ±50 м или точнее.\n\n" +
                "2. «Создать здесь» и «Через камеру»: метка и настоящий 3D-кролик появляются сразу, без касания поверхности.\n\n" +
                "3. Вблизи GPS-точки кролик отображается в сохранённом направлении примерно в двух метрах: это приблизительная привязка, не физический якорь.\n\n" +
                "4. Для точной привязки выбери в меню захват поверхности, наведи на фактурный участок и коснись контура.\n\n" +
                "5. Выйдя из зоны, ты не можешь ставить новые модели. Сохранённые POI не удаляются.\n\n" +
                "6. Режим «Все метки в AR» включён по умолчанию. Меню ⋯ позволяет переключить его. Все ближайшие сохранённые текстурные опоры ищутся по ORB независимо.\n\n" +
                "7. GPS-кролики сохраняются после перезапуска. Для кроликов, закреплённых через ORB, нужно снова распознать поверхность. Название и расстояние показываются рядом.\n\n" +
                "OpenCV не выполняет полноценную SLAM-картографию. На однотонной поверхности и при сильных изменениях освещения повторное нахождение не гарантируется. ArUco #0 — один общий маркер и не отличает разные распечатки.")
            .setPositiveButton("Понятно", null).show()
    }

    /** Avoid an implicit system settings redirect for every transient GPS state. */
    private fun showLocationHelp() {
        val description = when {
            !hasLocationPermission() -> "Нет разрешения на местоположение. Разреши его в настройках приложения."
            !systemLocationEnabled() -> "Геоданные выключены. Включи их в настройках телефона."
            !hasFineLocationPermission() -> "Разрешено только примерное местоположение. Для меток нужно точное."
            validLocationForSave() == null -> "Геоданные включены, но свежей точной позиции пока нет. Для первого GPS fix выйди на открытое место."
            else -> "GPS работает. Можно создавать метки. Показанная точность — оценка Android, а не гарантия точного положения."
        }
        AlertDialog.Builder(this).setTitle("Геоданные")
            .setMessage(description)
            .setPositiveButton("Настройки") { _, _ -> binding.locationSettingsButton.performClick() }
            .setNeutralButton("Обновить GPS") { _, _ -> binding.refreshGpsButton.performClick() }
            .setNegativeButton("Закрыть", null).show()
    }

    /** Optional, explicit ArUco session; the normal CameraX preview stays lightweight. */
    private fun ensurePrecisionTracker(): Boolean {
        if (planeTracker != null) return true
        return try {
            if (!OpenCVLoader.initLocal()) return false
            planeTracker = OptionalPlaneTracker().also {
                it.restoreSelection(settings.precisionU.toDouble(), settings.precisionV.toDouble())
            }
            multiSurfaceTracker = MultiSurfaceTracker(filesDir)
            loadedSurfaceSignature = null
            refreshSurfaceTargets()
            true
        } catch (_: Throwable) { false }
    }

    /** Подсказка отражает именно состояние зон и анализа, а не старый GPS-азимут. */
    private fun updateSimpleHint() {
        val active = arPlacement.activePoiId?.let { id -> geoZones.all().firstOrNull { it.id == id } }
        val near = geoZones.lastResult.nearestVisible.firstOrNull()
        val msg = when {
            !hasFineLocationPermission() || !systemLocationEnabled() ->
                "Разреши точную геолокацию · нажми статус GPS"
            validLocationForSave() == null -> "Ищем свежую точную позицию (±50 м или точнее)"
            active == null -> if (near == null) "Вне зоны: создай метку здесь или подойди к существующей" else
                "За пределами геозоны. До ближайшей метки %.0f м".format(Locale.US, near.meters)
            active.placed && active.placementKind == "geo" && !placementModeActive ->
                "«${active.name}»: 3D-кролик уже создан · GPS-привязка приблизительная"
            !planeAnalysisSupported -> if (cameraStarting || !cameraStreamActive)
                "В зоне «${active.name}» · запускаем анализ поверхности" else
                "Трекинг поверхности недоступен · проверь диагностику камеры"
            planeTracker?.currentObservation() == null ->
                "В зоне «${active.name}» · наведи камеру на фактурную поверхность"
            active.placed && active.placementKind == "arcore" ->
                "«${active.name}» · нативный якорь ARCore доступен в ARCore-сессии"
            active.placed && !placementModeActive ->
                "«${active.name}» сохранён · для переноса открой меню ⋯"
            else -> "Поверхность найдена · коснись её для точной привязки кролика"
        }
        if (binding.actionHintText.text.toString() != msg) binding.actionHintText.text = msg
    }

    private fun showRadiusDialog() {
        val slider = SeekBar(this).apply {
            max = MAX_CUTOFF_METERS - MIN_CUTOFF_METERS
            progress = cutoffMeters - MIN_CUTOFF_METERS
        }
        val label = android.widget.TextView(this).apply {
            setPadding(32, 12, 24, 12)
            textSize = 16f
            text = "Радиус: $cutoffMeters м"
        }
        val content = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(16, 16, 16, 8)
            addView(label)
            addView(slider)
        }
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                label.text = "Радиус: ${progress + 25} м"
            }
            override fun onStartTrackingTouch(bar: SeekBar?) = Unit
            override fun onStopTrackingTouch(bar: SeekBar?) = Unit
        })
        AlertDialog.Builder(this).setTitle("Отсечение GPS-меток")
            .setView(content)
            .setPositiveButton("Сохранить") { _, _ ->
                val newCutoff = slider.progress + MIN_CUTOFF_METERS
                // Programmatic SeekBar changes have fromUser=false; persist explicitly.
                settings.cutoffMeters = newCutoff
                binding.cutoffSeekBar.progress = slider.progress
                cutoffMeters = newCutoff
                updateZoneEvents()
                refreshAnchorsSummary()
                updateOverlay()
            }.setNegativeButton("Отмена", null).show()
    }

    /** Выбор цели не удаляет другие POI и не меняет локальные GPS-координаты. */
    private fun chooseGuideTarget() {
        val available = anchors.filter { !it.hidden }
        if (available.isEmpty()) {
            Toast.makeText(this, "Сначала создай GPS-метку", Toast.LENGTH_SHORT).show()
            return
        }
        val location = currentLocation?.takeIf { isFresh(it) && systemLocationEnabled() }
        val names = available.map { anchor ->
            val d = location?.let {
                AnchorGuidance.meters(GeoMath.distanceMeters(
                    it.latitude, it.longitude, anchor.latitude, anchor.longitude))
            } ?: "GPS недоступен"
            "${anchor.name} · $d"
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle("К какой метке направиться?")
            .setSingleChoiceItems(names, available.indexOfFirst { it.id == settings.guideTargetId }) { dialog, index ->
                settings.guideTargetId = available[index].id
                manuallySelectedPoiId = available[index].id
                dialog.dismiss()
                updateZoneEvents()
                updateOverlay()
            }.setNeutralButton("Ближайшая автоматически") { _, _ ->
                settings.guideTargetId = -1L
                manuallySelectedPoiId = null
                updateZoneEvents()
                updateOverlay()
            }.setNegativeButton("Отмена", null).show()
    }

    private fun requestMissingPermissions() {
        val missing = mutableListOf<String>()
        if (!hasCameraPermission()) missing += Manifest.permission.CAMERA
        if (!hasFineLocationPermission()) {
            missing += Manifest.permission.ACCESS_FINE_LOCATION
            missing += Manifest.permission.ACCESS_COARSE_LOCATION
        }
        if (missing.isNotEmpty()) permissionLauncher.launch(missing.toTypedArray())
    }

    private fun registerProviderReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
            addAction(LocationManager.MODE_CHANGED_ACTION)
        }
        // Это системные broadcasts; в Android 14+ ContextCompat назначает флаг receiver.
        ContextCompat.registerReceiver(
            this, providerReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED
        )
        receiverRegistered = true
    }

    /** Подпись включённых провайдеров нужна для устранения повторных broadcast. */
    private fun providerSignature(): String = try {
        "${systemLocationEnabled()}-${locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)}-" +
            "${locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)}"
    } catch (_: Exception) { "unavailable" }

    /** Геоданные выключены системно, даже если приложение имеет разрешение. */
    private fun systemLocationEnabled(): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            locationManager.isLocationEnabled
        } else {
            locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }
    } catch (_: Exception) { false }

    /**
     * Включение геоданных → обновление отслеживания → ожидание нового fix.
     * Не используем старый getLastKnownLocation: это был источник ложного «GPS найден».
     */
    private fun syncLocationTracking(forceRestart: Boolean, keepFreshFix: Boolean = false) {
        lastProviderState = providerSignature()
        if (!hasLocationPermission() || !systemLocationEnabled()) {
            stopLocationUpdates()
            currentLocation = null
            visualLat = null
            visualLon = null
            locationError = null
            updateZoneEvents()
            updateLocationUi()
            updateOverlay()
            return
        }
        if (trackingActive && !forceRestart) {
            updateLocationUi()
            return
        }
        stopLocationUpdates()
        if (forceRestart && !keepFreshFix) {
            currentLocation = null
            visualLat = null
            visualLon = null
        }
        locationError = null
        var requests = 0

        // GPS даёт точные координаты на улице, но первый fix может занять время.
        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try {
                if (!locationManager.isProviderEnabled(provider)) continue
                locationManager.requestLocationUpdates(
                    provider, 1000L, 0f, this, Looper.getMainLooper()
                )
                requests++
            } catch (e: SecurityException) {
                locationError = "Нет разрешения на определение координат"
            } catch (e: IllegalArgumentException) {
                locationError = "Провайдер $provider недоступен"
            } catch (e: RuntimeException) {
                locationError = "Ошибка провайдера $provider: ${e.message ?: "неизвестная"}"
            }
        }
        trackingActive = requests > 0
        if (!trackingActive && locationError == null) {
            locationError = "Источники GPS и Network недоступны"
        }
        updateLocationUi()
        updateOverlay()
    }

    private fun stopLocationUpdates() {
        try {
            locationManager.removeUpdates(this)
        } catch (_: SecurityException) {
            // Разрешение может быть отозвано во время работы приложения.
        }
        trackingActive = false
    }

    override fun onLocationChanged(location: Location) {
        if (!systemLocationEnabled()) return
        // Некоторые Android-провайдеры могут прислать кеш после включения GPS.
        if (!location.hasAccuracy() || !isFresh(location) ||
            (if (Build.VERSION.SDK_INT >= 31) location.isMock else location.isFromMockProvider)) return
        val old = currentLocation
        val accept = FixQuality.shouldReplace(
            old?.elapsedRealtimeNanos, old?.accuracy,
            location.elapsedRealtimeNanos, location.accuracy,
            SystemClock.elapsedRealtimeNanos()
        )
        if (!accept) return

        currentLocation = Location(location) // Snapshot: providers may reuse mutable objects.
        // Мягкое сглаживание небольшого GPS-дрожания только для РИСУНКА.
        // Для перемещения >20 м используем высокий коэффициент, чтобы метки не отставали.
        val prevLat = visualLat
        val prevLon = visualLon
        if (prevLat == null || prevLon == null) {
            visualLat = location.latitude
            visualLon = location.longitude
        } else {
            val shift = GeoMath.distanceMeters(prevLat, prevLon, location.latitude, location.longitude)
            val alpha = if (shift > 20.0) 0.75 else 0.24
            visualLat = prevLat + alpha * (location.latitude - prevLat)
            visualLon = prevLon + alpha * (location.longitude - prevLon)
        }
        headingProvider.updateLocation(location)
        updateZoneEvents()
        updateLocationUi()
        refreshAnchorsSummary()
        updateOverlay()
    }

    override fun onProviderEnabled(provider: String) {
        // Some firmware versions dispatch the callback before the broadcast.
        if (!trackingActive && systemLocationEnabled())
            syncLocationTracking(forceRestart = true, keepFreshFix = true)
        else updateLocationUi()
    }

    override fun onProviderDisabled(provider: String) {
        // NETWORK can turn off while GPS remains active (and vice versa).
        // Only invalidate the position when system location is actually disabled.
        if (!systemLocationEnabled()) {
            currentLocation = null
            visualLat = null
            visualLon = null
        }
        updateZoneEvents()
        updateLocationUi()
        updateOverlay()
    }

    @Deprecated("Legacy LocationListener callback")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    /** Измерения старше 15 секунд считаем устаревшими. */
    private fun isFresh(location: Location): Boolean =
        FixQuality.isFresh(SystemClock.elapsedRealtimeNanos(), location.elapsedRealtimeNanos)

    /** Единственное место, где разрешается/запрещается сохранение гео-меток. */
    private fun validLocationForSave(): Location? {
        if (!hasLocationPermission() || !systemLocationEnabled()) return null
        if (!hasFineLocationPermission()) return null
        return currentLocation?.takeIf {
            isFresh(it) && it.hasAccuracy() && it.accuracy <= MAX_SAVE_ACCURACY_METERS &&
                !(if (Build.VERSION.SDK_INT >= 31) it.isMock else it.isFromMockProvider)
        }
    }

    private fun updateLocationUi() {
        val gpsEnabled = systemLocationEnabled()
        val permission = hasLocationPermission()
        val location = currentLocation?.takeIf { isFresh(it) }
        val ready = validLocationForSave() != null
        val fineGranted = hasFineLocationPermission()

        // Пользователь видит РАЗНИЦУ между включённым GPS и готовой координатой.
        binding.statusText.text = when {
            !permission -> "Геоданные · разреши доступ"
            !gpsEnabled -> "Геоданные · выключены"
            !fineGranted -> "Геоданные · нужна точность"
            !trackingActive -> "GPS · источник недоступен"
            location == null -> "GPS · поиск позиции…"
            !ready -> "GPS · ±${location.accuracy.toInt()} м · уточняем"
            else -> "GPS · ±${location.accuracy.toInt()} м · готово"
        }
        binding.statusText.setTextColor(
            if (ready) 0xFF80E2B8.toInt() else 0xFFFFFFFF.toInt()
        )
        binding.locationText.text = when {
            !permission -> "Разреши доступ к местоположению в настройках приложения"
            !gpsEnabled -> "Нажми «Включить геоданные»"
            !fineGranted -> "Разрешено лишь приблизительное местоположение"
            location == null -> "Ожидание свежего GPS/Network fix. Лучше выйти на улицу."
            else -> "%.6f, %.6f · ±%.0f м · %s".format(
                Locale.US, location.latitude, location.longitude,
                location.accuracy, location.provider ?: "?"
            )
        }
        binding.accuracyText.setTextColor(when {
            location == null -> 0xFFBECBD2.toInt()
            location.accuracy <= 15f -> 0xFF85E5BC.toInt()  // хорошая точность
            location.accuracy <= MAX_SAVE_ACCURACY_METERS -> 0xFFFFCB79.toInt() // средняя
            else -> 0xFFFF858B.toInt() // грубая позиция
        })
        binding.accuracyText.text = when {
            !permission || !gpsEnabled -> "Для AR нужна геолокация"
            !fineGranted -> "В настройках приложения разреши точное местоположение"
            location == null -> "Метка будет доступна после определения координат"
            !ready -> "Нужно ±${MAX_SAVE_ACCURACY_METERS.toInt()} м или точнее. Сейчас ±${location.accuracy.toInt()} м."
            else -> "Точность подходит. В журнале сохранятся координаты этой точки."
        }
        binding.addAnchorButton.isEnabled = ready
        binding.cameraCreateButton.isEnabled = ready
        updateSimpleHint()
        binding.refreshGpsButton.isEnabled = gpsEnabled && permission
        binding.locationSettingsButton.text = when {
            !gpsEnabled -> "Включить геоданные"
            !permission || !fineGranted -> "Доступ к GPS"
            else -> "Геоданные: ВКЛ"
        }
    }

    /** Сразу создаём GPS-POI с видимой 3D-моделью — без отдельного тапа. */
    private fun quickAddAnchor() {
        val now = SystemClock.uptimeMillis()
        if (now - lastQuickSaveMs < 1_500L) return
        val fix = validLocationForSave() ?: run {
            Toast.makeText(this, "Дождись статуса «GPS · готово»", Toast.LENGTH_LONG).show()
            return
        }
        val name = database.nextDefaultName(AnchorCategory.PLACE)
        if (saveAnchorAt(fix, name, AnchorCategory.PLACE, "", false)) lastQuickSaveMs = now
    }

    /** Быстрое создание с экрана камеры: такой же немедленный 3D-кролик. */
    private fun startCameraCreation() {
        val now = SystemClock.uptimeMillis()
        if (now - lastQuickSaveMs < 1_500L) return
        val fix = validLocationForSave() ?: run {
            Toast.makeText(this, "Для установки через камеру необходим свежий GPS fix", Toast.LENGTH_LONG).show()
            return
        }
        val name = database.nextDefaultName(AnchorCategory.PLACE)
        if (saveAnchorAt(fix, name, AnchorCategory.PLACE, "", false)) {
            lastQuickSaveMs = now
        }
    }

    /** Long press on + Создать opens optional name, category and description. */
    private fun showAddAnchorDialog() {
        val location = validLocationForSave() ?: run {
            Toast.makeText(this, "Дождись свежих точных координат GPS", Toast.LENGTH_LONG).show()
            return
        }
        val info = "GPS: %.6f, %.6f · ±%.0f м".format(
            Locale.US, location.latitude, location.longitude, location.accuracy)
        AnchorEditorDialog.show(this, null, { database.nextDefaultName(it) }, info) { name, category, description, hidden ->
            val fresh = validLocationForSave()
            if (fresh == null) {
                Toast.makeText(this, "GPS устарел — обнови координаты", Toast.LENGTH_LONG).show()
                false
            } else saveAnchorAt(fresh, name, category, description, hidden)
        }
    }

    /** Shared, single write path: never save smoothed visual coordinates to SQLite. */
    private fun saveAnchorAt(
        fix: Location, name: String, category: AnchorCategory,
        description: String, hidden: Boolean
    ): Boolean = try {
        // Confirm freshness once more immediately before committing the record.
        val current = validLocationForSave()
        if (current == null || current.elapsedRealtimeNanos != fix.elapsedRealtimeNanos) {
            Toast.makeText(this, "Координаты изменились — нажми ещё раз", Toast.LENGTH_LONG).show()
            false
        } else {
            // Сохраняем настоящий GPS fix; виртуальная 3D-позиция использует
            // лишь направление камеры в момент создания, а не выдуманные координаты.
            val sameSpot = geoZones.all().count { other ->
                !other.hidden && other.placed && other.placementKind == "geo" &&
                    GeoMath.distanceMeters(current.latitude, current.longitude,
                        other.latitude, other.longitude) < 5.0
            }
            val basis = currentBasis
            val heading = basis?.headingDegrees?.let {
                CameraBasis.normalize360(it + GeoInstantPlacement.bearingOffset(sameSpot))
            }
            val saved = geoZones.addHere(GeoAnchor(
                name = name, category = category.key, description = description, hidden = hidden,
                latitude = current.latitude, longitude = current.longitude,
                altitude = if (current.hasAltitude()) current.altitude else null,
                accuracyMeters = current.accuracy, createdAt = System.currentTimeMillis(),
                placed = true, placementKind = "geo",
                previewBearingDegrees = heading,
                previewElevationDegrees = basis?.elevationDegrees
            ))
            // Ровно эта GPS-точка сразу становится текущим основанием для сцены;
            // не ждём, пока сглаженные визуальные координаты догонят новый fix.
            visualLat = saved.latitude
            visualLon = saved.longitude
            settings.selectedId = -1L
            settings.guideTargetId = saved.id
            pendingNewAnchorId = null
            manuallySelectedPoiId = saved.id
            placementModeActive = false
            // У пользователя может быть вручную выключен OpenGL. Включаем его,
            // иначе созданный кролик был бы сохранён, но невидим.
            settings.show3d = true
            binding.toggle3dButton.text = "3D: ВКЛ"
            binding.geoGlSurface.visibility = if (cameraStreamActive) View.VISIBLE else View.GONE
            refreshAnchors()
            Toast.makeText(this,
                if (hidden) "«$name» сохранена скрытой. Включи видимость в журнале."
                else "«$name»: 3D-кролик создан сразу. GPS-позиция приблизительная; точная опора — через меню.",
                Toast.LENGTH_LONG).show()
            true
        }
    } catch (e: Exception) {
        Toast.makeText(this, e.message ?: "Не удалось сохранить метку", Toast.LENGTH_LONG).show()
        false
    }

    /** Обновление меток/геозон из SQLite; при этом AR не получает координат. */
    private fun refreshAnchors() {
        val all = geoZones.reload()
        val focus = settings.selectedId
        val one = if (focus == -1L) null else all.firstOrNull { it.id == focus }
        if (focus != -1L && one == null) settings.selectedId = -1L
        anchors = if (settings.showAllArMarkers || one == null) all else listOf(one)
        binding.focusText.text = if (settings.showAllArMarkers) "Все метки в AR · GPS + ORB"
            else if (one != null) "В фокусе: ${one.name}"
            else "Режим: все POI в радиусе"
        binding.clearFocusButton.visibility = if (one == null) View.GONE else View.VISIBLE
        updateZoneEvents()
        refreshAnchorsSummary()
        updateSimpleHint()
        updateOverlay()
    }

    /** Независимый GPS-модуль порождает события, AR-контроллер получает ТОЛЬКО IDs. */
    private fun updateZoneEvents() {
        if (!::geoZones.isInitialized) return
        val fix = validLocationForSave()
        val previouslyAnalyzingSaved = shouldAnalyzeSavedSurfaces()
        val update = if (fix != null) geoZones.updateLocation(
            fix.latitude, fix.longitude, cutoffMeters.toDouble(), NEAREST_COUNT
        ) else geoZones.locationUnavailable()
        // Haversine shortlist is independent from the AR surface matcher.
        if (fix != null) lastNearbyPoiIds = update.nearestVisible.mapTo(LinkedHashSet()) { it.poi.id }
        refreshSurfaceTargets()
        val before = arPlacement.insideAnyZone
        val preferred = listOfNotNull(
            pendingNewAnchorId,
            manuallySelectedPoiId,
            settings.selectedId.takeIf { it > 0 },
            settings.guideTargetId.takeIf { it > 0 },
            if (arPlacement.activePoiId == null)
                update.nearestVisible.firstOrNull { it.poi.id in update.insideIds }?.poi?.id else null
        ).firstOrNull { it in update.insideIds }
        val changed = arPlacement.accept(update.events, preferred)
        val after = arPlacement.insideAnyZone
        if (!after && before) {
            pendingNewAnchorId = null
            manuallySelectedPoiId = null
            placementModeActive = false
            // Выход из геозоны запрещает НОВЫЕ размещения, но уже существующий
            // AR anchor остаётся в текущей сессии и в SQLite.
            planeTracker?.setAutoCaptureEnabled(false)
            if (planeAnchorId == null) planeTracker?.reset()
        } else if (changed) {
            prepareSurfaceForActivePoi()
        }
        binding.planeOverlay.visibility = if (after && placementModeActive) View.VISIBLE else View.GONE
        binding.capturePlaneButton.isEnabled = after && planeTracker != null
        binding.resetPlaneButton.isEnabled = after && planeTracker != null
        binding.attachAnchorButton.isEnabled = after && planeTracker != null
        if (before != after && activityResumed && cameraStarted) {
            if (after && !ensurePrecisionTracker()) {
                binding.planeStatusText.text = "OpenCV недоступен: определить поверхность нельзя"
            }
            // При выходе сохраняем ImageAnalysis, если уже отслеживается объект.
            // Иначе повторный bind уничтожил бы текущую физическую опору.
            if (after || planeAnchorId == null) {
                previewOnlyFallback = false
                cameraRetryCount = 0
                restartCamera()
            }
        }
        // The user may approach a saved POI without entering its placement zone.
        // Preview-only must switch to ImageAnalysis as soon as its reference is nearby.
        if (before == after && previouslyAnalyzingSaved != shouldAnalyzeSavedSurfaces() &&
            activityResumed && cameraStarted && !cameraStarting) {
            previewOnlyFallback = false
            restartCamera()
        }
        if (before != after || changed || update.events.isNotEmpty()) {
            updateSimpleHint()
            updateOverlay()
        }
    }

    /** Existing surface references can be tracked outside the placement geozone. */
    private fun shouldAnalyzeSavedSurfaces(): Boolean = settings.showAllArMarkers &&
        ((multiSurfaceTracker?.targetCount ?: 0) > 0 || geoZones.all().any {
            it.id in lastNearbyPoiIds && it.placed && !it.hidden && it.placementKind == "aruco"
        })

    /**
     * Reload only when the nearest textured POI set (or its UV) actually changes.
     * If GPS temporarily disappears, keep already recognized surfaces on screen;
     * geozones still revoke ALL permissions to place new ones.
     */
    private fun refreshSurfaceTargets() {
        val scanner = multiSurfaceTracker ?: return
        val records = if (settings.showAllArMarkers) geoZones.all().filter {
            it.id in lastNearbyPoiIds && it.placed && !it.hidden && it.placementKind == "texture"
        } else emptyList()
        val signature = records.map { Triple(it.id, it.placementU, it.placementV) }
        if (signature != loadedSurfaceSignature) {
            loadedSurfaceSignature = signature
            scanner.updateTargets(records)
        }
    }

    /** Переключаем ORB-опору исключительно на активную POI. */
    private fun prepareSurfaceForActivePoi(preservePlacementMode: Boolean = false) {
        val id = arPlacement.activePoiId ?: return
        if (planeTracker == null && !ensurePrecisionTracker()) return
        val engine = planeTracker ?: return
        engine.reset()
        val poi = geoZones.all().firstOrNull { it.id == id }
        engine.restoreSelection(poi?.placementU ?: 0.5, poi?.placementV ?: 0.5)
        planeAnchorId = if (poi?.placed == true &&
            poi.placementKind in setOf("texture", "aruco")) id else null
        // Старая GPS-метка с kind=geo ещё НЕ размещалась на физической опоре.
        if (!preservePlacementMode) placementModeActive = poi?.placed != true
        val restored = poi?.placementKind == "texture" && engine.loadReference(filesDir, id)
        engine.restoreSelection(poi?.placementU ?: 0.5, poi?.placementV ?: 0.5)
        // КРИТИЧНО: если файл старой texture-опоры утрачен, нельзя привязать
        // существующего кролика к произвольной новой плоскости.
        engine.setAutoCaptureEnabled(placementModeActive)
        if (poi?.placed == true && poi.placementKind == "texture" && !restored) {
            binding.planeStatusText.text =
                "Сохранённая поверхность не найдена. Выбери повторное размещение вручную"
        }
    }

    /** Сохраняет поверхностную точку только после настоящего тапа в активной геозоне. */
    private fun placeAtTrackedSurface(x: Float, y: Float, width: Int, height: Int) {
        updateZoneEvents() // GPS может устареть между кадром и нажатием
        val id = arPlacement.activePoiId
        if (!arPlacement.canPlace(id) || !placementModeActive) {
            Toast.makeText(this, "Размещение вне геозоны запрещено", Toast.LENGTH_LONG).show()
            return
        }
        val engine = planeTracker ?: return
        if (!planeAnalysisSupported || !engine.selectAtView(x, y, width, height)) {
            Toast.makeText(this, "Плоскость не найдена. Наведи камеру на поверхность", Toast.LENGTH_LONG).show()
            return
        }
        val observation = engine.currentObservation() ?: return
        if (id == null) return
        val kind = if (observation.precisionMarker) "aruco" else "texture"
        if (kind == "texture" && !engine.saveReference(filesDir, id)) {
            Toast.makeText(this, "Не получилось сохранить опору ORB", Toast.LENGTH_LONG).show()
            return
        }
        val uv = observation.placedAt
        if (!database.markPlaced(id, kind, uv.u, uv.v)) {
            Toast.makeText(this, "Не удалось сохранить привязку в SQLite", Toast.LENGTH_LONG).show()
            return
        }
        planeAnchorId = id
        placementModeActive = false
        pendingNewAnchorId = null
        if (kind == "aruco") {
            settings.precisionAnchorId = id
            settings.precisionU = uv.u.toFloat()
            settings.precisionV = uv.v.toFloat()
        } else if (settings.precisionAnchorId == id) settings.precisionAnchorId = -1L
        // Не переключаем текущую опору в процессе отрисовки: обновляем только POI.
        geoZones.reload()
        anchors = if (!settings.showAllArMarkers && settings.selectedId > 0)
            geoZones.all().filter { it.id == settings.selectedId } else geoZones.all()
        multiSurfaceTracker?.invalidate(id) // Old feature set must NEVER move the new bunny.
        loadedSurfaceSignature = null
        refreshSurfaceTargets()
        Toast.makeText(this, "Кролик закреплён и сохранён в SQLite", Toast.LENGTH_SHORT).show()
        updateSimpleHint()
        refreshAnchorsSummary()
        updateOverlay()
    }

    /** Открыть журнал на конкретной метке при нажатии на AR-пин/стрелку. */
    private fun openMarkerDetails(ids: List<Long>) {
        if (ids.size == 1) {
            startActivity(Intent(this, JournalActivity::class.java).apply {
                putExtra(JournalActivity.EXTRA_ANCHOR_ID, ids.first())
            })
            return
        }
        val group = ids.mapNotNull { database.getById(it) }
        AlertDialog.Builder(this).setTitle("Метки в одном направлении")
            .setItems(group.map { it.name }.toTypedArray()) { _, index ->
                startActivity(Intent(this, JournalActivity::class.java).apply {
                    putExtra(JournalActivity.EXTRA_ANCHOR_ID, group[index].id)
                })
            }.setNegativeButton("Закрыть", null).show()
    }

    /** Edit the exact visible marker. SQLite coordinates and surface poses are unchanged. */
    private fun editVisiblePoi(id: Long) {
        val original = database.getById(id)?.takeIf { !it.hidden && it.placed } ?: return
        AnchorEditorDialog.show(this, original, { database.nextDefaultName(it) },
            "ЛР6: редактирование найденного AR-объекта. GPS-координаты не изменяются.") {
                name, category, description, hidden ->
            val saved = database.update(original.copy(name = name, category = category.key,
                description = description, hidden = hidden))
            if (saved) {
                if (hidden && lab6VisiblePoiId == id) lab6VisiblePoiId = null
                refreshAnchors()
            }
            saved
        }
    }

    /** LAB 6 HUD state is derived only from real camera/scene/tracking state. */
    private fun updateLab6Ui(scene: GeoScene, location: Location?) {
        // Buttons are tied to *currently visible* placed 3D models only.
        val visible = if (cameraStreamActive && settings.show3d && !placementModeActive)
            scene.visible.filter { it.anchor.placed && !it.anchor.hidden } else emptyList()
        lab6VisibleIds = visible.map { it.anchor.id }.distinct()
        if (lab6VisibleIds.none { it == lab6VisiblePoiId }) {
            lab6VisiblePoiId = lab6VisibleIds.firstOrNull { it == settings.guideTargetId }
                ?: lab6VisibleIds.firstOrNull()
        }
        binding.lab6FoundPanel.visibility = if (lab6VisiblePoiId != null) View.VISIBLE else View.GONE
        binding.lab6NextButton.visibility = if (lab6VisibleIds.size > 1) View.VISIBLE else View.GONE
        val selected = visible.firstOrNull { it.anchor.id == lab6VisiblePoiId }
        if (selected != null) {
            val label = selected.anchor.name + " · " + (if (selected.distanceMeters.isFinite())
                AnchorGuidance.meters(selected.distanceMeters) else "опора обнаружена")
            if (binding.lab6FoundName.text.toString() != label) binding.lab6FoundName.text = label
        }
        // Hide search UI immediately after an anchor appears; re-show on tracking loss.
        if (selected != null) {
            binding.lab6SearchPanel.visibility = View.GONE
            return
        }
        val candidates = anchors.filter { !it.hidden && it.placed }
        val eligibleCandidates = candidates.filter { it.id in lastNearbyPoiIds }
        val hasSurfaceTargets = eligibleCandidates.any { it.placementKind in setOf("texture", "aruco") }
        val canPoint = scene.offscreen.isNotEmpty() &&
            (headingAccuracy != SensorManager.SENSOR_STATUS_UNRELIABLE || scene.offscreen.any { it.onPlane })
        val message: String
        val loading: Boolean
        when {
            !hasCameraPermission() -> { message = "Нужен доступ к камере. Разреши его для AR."; loading = false }
            cameraStarting || !cameraStreamActive -> { message = "Подключаем камеру и настраиваем AR-сессию…"; loading = true }
            candidates.isEmpty() -> { message = "AR-якорей пока нет. Нажми «Создать здесь»."; loading = false }
            location == null && !scene.offscreen.any { it.onPlane } -> {
                message = "Ищем координаты GPS для сохранённых меток…"; loading = true
            }
            canPoint -> {
                message = "Объект вне кадра. Поворачивай и наклоняй камеру по стрелке."; loading = false
            }
            eligibleCandidates.isEmpty() && location != null -> {
                message = "Нет сохранённых AR-меток ближе $cutoffMeters м. Подойди к метке."; loading = false
            }
            hasSurfaceTargets && !planeAnalysisSupported -> {
                message = "Для точных опор нужен OpenCV-анализ камеры. Проверь меню ⋯."; loading = false
            }
            hasSurfaceTargets -> {
                message = "Поиск сохранённых AR-опор (ORB/ArUco)… Наведи камеру на изображение."; loading = true
            }
            headingAccuracy == SensorManager.SENSOR_STATUS_UNRELIABLE -> {
                message = "Уточняем направление компаса. Отойди от металла и поверни телефон."; loading = true
            }
            else -> {
                message = "AR-объект пока не найден. Проверь расстояние и направление."; loading = false
            }
        }
        if (binding.lab6SearchText.text.toString() != message) binding.lab6SearchText.text = message
        binding.lab6SearchProgress.visibility = if (loading) View.VISIBLE else View.GONE
        binding.lab6SearchPanel.visibility = View.VISIBLE
    }

    /** Диагностика: значения измерений, качество компаса и причины запрета сохранения. */
    private fun showDiagnostics() {
        val location = currentLocation
        val age = location?.let {
            FixQuality.ageMillis(SystemClock.elapsedRealtimeNanos(), it.elapsedRealtimeNanos)
        }
        val gps = try { locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) } catch (_: Exception) { false }
        val net = try { locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) } catch (_: Exception) { false }
        val message = buildString {
            append("Системные геоданные: ${if (systemLocationEnabled()) "ВКЛ" else "ВЫКЛ"}\n")
            append("GPS provider: $gps · Network provider: $net\n")
            append("Разрешение точных координат: ${hasFineLocationPermission()}\n")
            append("Получаем обновления: $trackingActive\n")
            append("Провайдер последней точки: ${location?.provider ?: "—"}\n")
            append("Координаты: ${location?.latitude ?: "—"}, ${location?.longitude ?: "—"}\n")
            append("Точность: ${location?.accuracy?.let { "±${it.toInt()} м" } ?: "—"}\n")
            append("Возраст измерения: ${age?.let { "${it / 1000} с" } ?: "—"}\n")
            append("Можно сохранить: ${validLocationForSave() != null}\n")
            append("Азимут: ${currentHeading?.let { "${it.toInt()}°" } ?: "—"}\n")
            append("Точность магнитометра: ${when (headingAccuracy) {
                SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "HIGH"
                SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "MEDIUM"
                SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "LOW"
                else -> "UNRELIABLE"
            }}\n")
            append("Компас доступен: ${headingProvider.available}\n")
            append("Наклон камеры: %.1f°\n".format(Locale.US, cameraPitchDegrees))
            append("3D CameraBasis: ${currentBasis != null} (ENU -> задняя камера)\n")
            append("Планарный трекер: ${planeTracker?.state?.description ?: "не поддерживается"}\n")
            append("Совпадения/inliers: ${planeTracker?.state?.matched ?: 0}/${planeTracker?.state?.inliers ?: 0}\n")
            append("Визуальный Anchor: ${planeAnchorId ?: "не выбран"}\n")
            append("Плоскость сейчас отслеживается: ${planeTracker?.currentObservation() != null}\n")
            append("Режим поверхности: ${if (planeTracker?.currentObservation()?.precisionMarker == true) "ArUco 0 (14 см)" else "ORB/не найдена"}\n")
            append("Привязка ArUco сохранена: ${settings.precisionAnchorId} · UV ${settings.precisionU}/${settings.precisionV}\n")
            append("CameraX Preview: ${binding.cameraStatusText.text}\n")
            append("3D слой: ${if (settings.show3d) "ВКЛ" else "ВЫКЛ"} (прозрачный TextureView + EGL14)\n")
            append("OpenGL ES: ${binding.geoGlSurface.diagnosticInfo}\n")
            append("OBJ: ${binding.geoGlSurface.triangleCount} треугольников\n")
            if (binding.geoGlSurface.diagnosticError.isNotEmpty())
                append("Ошибка OpenGL: ${binding.geoGlSurface.diagnosticError}\n")
            append("Видимый FOV: %.1f° (CameraX FILL_CENTER)\n".format(Locale.US, horizontalFovDegrees))
            append("Радиус видимости: $cutoffMeters м; ${geoZones.lastResult.nearestVisible.size} ближайших POI\n")
            append("Активные геозоны: ${arPlacement.allowedPoiIds.joinToString()}\n")
            append("Текущая POI: ${arPlacement.activePoiId ?: "—"}\n")
            append("Размещение: ${if (arPlacement.insideAnyZone) "разрешено" else "запрещено"}")
            if (locationError != null) append("\nОшибка: $locationError")
        }
        AlertDialog.Builder(this).setTitle("Диагностика GPS / AR")
            .setMessage(message)
            .setPositiveButton("Закрыть", null)
            .setNeutralButton("Как улучшить компас") { _, _ ->
                AlertDialog.Builder(this).setTitle("Калибровка компаса")
                    .setMessage("Убери телефон от металла, магнитов и чехла с магнитом. На улице медленно поводи телефоном восьмёркой и поворачивай его по разным осям. Проверь обновление качества датчика в диагностике.")
                    .setPositiveButton("Понятно", null).show()
            }.show()
    }

    /** Объясняем пользователю, куда повернуть камеру до ближайшей метки. */
    private fun refreshNearestHint() {
        // Подсказка помогает найти метку, даже когда она сейчас вне кадра.
        val location = currentLocation?.takeIf {
            hasLocationPermission() && isFresh(it) && systemLocationEnabled()
        }
        binding.nearestText.text = if (location == null || anchors.isEmpty()) {
            "Ближайшая метка: —"
        } else {
            val nearest = geoZones.lastResult.nearestVisible.firstOrNull()?.poi
            if (nearest == null) {
                binding.nearestText.text = "Ближайшая метка: — (метки скрыты)"
                return
            }
            val distance = GeoMath.distanceMeters(
                location.latitude, location.longitude, nearest.latitude, nearest.longitude
            )
            val relative = currentHeading?.let {
                GeoMath.signedAngleDifference(
                    GeoMath.bearingDegrees(
                        location.latitude, location.longitude, nearest.latitude, nearest.longitude
                    ), it.toDouble()
                )
            }
            val where = if (relative == null) "компас недоступен" else when {
                distance < 5.0 -> "ты рядом с точкой"
                relative > 16.0 -> "поверни камеру вправо"
                relative < -16.0 -> "поверни камеру влево"
                else -> "метка перед тобой"
            }
            "Ближайшая: ${nearest.name} · %.0f м · $where".format(Locale.US, distance)
        }
    }

    /** Краткая сводка последних 5; полный список открывается кнопкой «Журнал». */
    private fun refreshAnchorsSummary() {
        val location = currentLocation?.takeIf {
            hasLocationPermission() && isFresh(it) && systemLocationEnabled()
        }
        refreshNearestHint()
        binding.anchorsText.text = if (anchors.isEmpty()) {
            "Последних меток нет — создай первую"
        } else {
            anchors.take(LATEST_ANCHOR_COUNT).mapIndexed { index, anchor ->
                val suffix = if (location == null) {
                    "координаты сохранены"
                } else {
                    val meters = GeoMath.distanceMeters(
                        location.latitude, location.longitude, anchor.latitude, anchor.longitude
                    )
                    "%.0f м · %s".format(Locale.US, meters,
                        if (meters <= cutoffMeters) "в радиусе" else "за радиусом")
                }
                "${index + 1}. ${anchor.name} — $suffix"
            }.joinToString("\n")
        }
        binding.openJournalButton.text = "Метки"
        val valid = geoZones.lastResult.nearestVisible.size
        binding.visibleCountText.text = "$valid в радиусе; ${multiSurfaceTracker?.targetCount ?: 0} ORB-опор; ${arPlacement.allowedPoiIds.size} геозон"
    }

    /** Coalesce sensor/location/plane events; never build the 3D scene more than 25fps. */
    private fun updateOverlay() {
        if (sceneQueued) return
        sceneQueued = true
        val delay = (lastSceneFrameMs + 1000L / MAX_SCENE_FPS - SystemClock.uptimeMillis())
            .coerceAtLeast(0L)
        mainHandler.postDelayed(sceneUpdateTask, delay)
    }

    private fun renderSceneNow() {
        if (isFinishing || isDestroyed) return
        val location = currentLocation?.takeIf {
            hasLocationPermission() && isFresh(it) && systemLocationEnabled()
        }
        val aspect = if (binding.previewView.width > 0 && binding.previewView.height > 0) {
            binding.previewView.width.toDouble() / binding.previewView.height
        } else resources.displayMetrics.widthPixels.toDouble() /
            resources.displayMetrics.heightPixels.coerceAtLeast(1)
        horizontalFovDegrees = CameraProjection.visibleHorizontalFovFromVertical(
            cameraVerticalFovDegrees, aspect)
        val planeObservation = if (planeAnalysisSupported) planeTracker?.currentObservation() else null
        val effectivePlaneAnchorId = planeAnchorId
        binding.planeOverlay.visibility = if (arPlacement.insideAnyZone && placementModeActive)
            View.VISIBLE else View.GONE
        binding.planeOverlay.showPlane(if (placementModeActive) planeObservation else null,
            arPlacement.insideAnyZone && placementModeActive && planeAnalysisSupported && planeObservation == null)
        binding.centerCrosshair.visibility = View.GONE

        val viewWidth = binding.previewView.width.coerceAtLeast(1)
        val viewHeight = binding.previewView.height.coerceAtLeast(1)
        val nearby = lastNearbyPoiIds
        val surfacePoses = LinkedHashMap<Long, PlanePose>()
        val detectedImages = LinkedHashMap<Long, PlaneObservation>()
        if (settings.showAllArMarkers) {
            // Every reference is matched independently. The renderer receives
            // a separate camera-space 6DoF pose for every recognized POI.
            multiSurfaceTracker?.observations()?.forEach { (id, observation) ->
                if (id in nearby) {
                    observation.screenAlignedPose(horizontalFovDegrees, aspect,
                        viewWidth, viewHeight)?.let {
                        surfacePoses[id] = it
                        detectedImages[id] = observation
                    }
                }
            }
            if (planeObservation?.precisionMarker == true) {
                anchors.filter { it.id in nearby && it.placed && !it.hidden &&
                    it.placementKind == "aruco" }.forEach { poi ->
                    planeObservation.copy(placedAt = PlaneUv(poi.placementU, poi.placementV))
                        .screenAlignedPose(horizontalFovDegrees, aspect, viewWidth, viewHeight)
                        ?.let {
                            surfacePoses[poi.id] = it
                            detectedImages[poi.id] = planeObservation
                        }
                }
            }
        }
        val activeRecord = effectivePlaneAnchorId?.let { id ->
            geoZones.all().firstOrNull { it.id == id }
        }
        val planePose = planeObservation?.takeIf { activeRecord?.placed == true &&
            ((activeRecord.placementKind == "aruco" && it.precisionMarker) ||
             (activeRecord.placementKind == "texture" && !it.precisionMarker))
        }?.copy(placedAt = PlaneUv(activeRecord?.placementU ?: 0.5,
            activeRecord?.placementV ?: 0.5))?.screenAlignedPose(horizontalFovDegrees,
            aspect, viewWidth, viewHeight)
        if (planePose != null && effectivePlaneAnchorId != null) {
            surfacePoses[effectivePlaneAnchorId] = planePose
            if (planeObservation != null) detectedImages[effectivePlaneAnchorId] = planeObservation
        }
        val scene = GeoScenePlanner.planCamera(
            latitude = if (location == null) null else visualLat ?: location.latitude,
            longitude = if (location == null) null else visualLon ?: location.longitude,
            accuracyMeters = location?.accuracy,
            basis = currentBasis,
            anchors = anchors.filter { a -> a.placed &&
                (a.id in nearby || a.id in surfacePoses || a.id == effectivePlaneAnchorId) },
            cutoffMeters = cutoffMeters.toDouble(),
            horizontalFovDegrees = horizontalFovDegrees,
            viewportAspect = aspect,
            focusedId = if (settings.showAllArMarkers) -1L else settings.selectedId,
            currentAltitude = location?.takeIf { it.hasAltitude() }?.altitude,
            planePlacement = planePose,
            planeAnchorId = effectivePlaneAnchorId,
            planePlacements = surfacePoses
        )
        // Географическая подсказка существует отдельно от реальной 3D-сцены.
        val guide = AnchorGuidance.select(
            anchors, location?.latitude, location?.longitude,
            location?.accuracy,
            currentHeading.takeUnless { headingAccuracy == SensorManager.SENSOR_STATUS_UNRELIABLE },
            cutoffMeters.toDouble(), settings.guideTargetId, effectivePlaneAnchorId,
            scene.visible.any { it.onPlane && it.anchor.id == effectivePlaneAnchorId },
            planeObservation != null, arPlacement.insideAnyZone
        )
        // Always render the actual GPS/plane scene. There is no fake camera-fixed demo.
        binding.geoGlSurface.setGeoScene(scene, cameraPitchDegrees, horizontalFovDegrees)
        // При просмотре — кролики; вспомогательные GPS-подписи включаются явно.
        binding.geoOverlay.visibility = if (!placementModeActive && cameraStreamActive)
            View.VISIBLE else View.GONE
        val hudScene = if (headingAccuracy == SensorManager.SENSOR_STATUS_UNRELIABLE)
            scene.copy(offscreen = scene.offscreen.filter { it.onPlane }) else scene
        binding.geoOverlay.setScene(hudScene, detectedImages,
            labels = settings.showAllArMarkers || settings.showGpsMarkers)
        binding.anchorGuide.setGuide(guide)
        updateLab6Ui(hudScene, location)
        // Не занимаем место кнопкой привязки, пока физическая опора не найдена.
        binding.attachAnchorButton.visibility = View.GONE // выбор есть в меню, 3 кнопки без тесноты
        // Hint text is updated by GPS heartbeat or ArUco events, not at 25 FPS.
    }

    private fun describeHeading(heading: Float, accuracy: Int): String {
        val direction = when {
            heading < 22.5f || heading >= 337.5f -> "С"
            heading < 67.5f -> "СВ"
            heading < 112.5f -> "В"
            heading < 157.5f -> "ЮВ"
            heading < 202.5f -> "Ю"
            heading < 247.5f -> "ЮЗ"
            heading < 292.5f -> "З"
            else -> "СЗ"
        }
        val quality = when (accuracy) {
            SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "точный"
            SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "средний"
            SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "неточный"
            else -> "нужна калибровка"
        }
        return "Компас: %.0f° $direction · $quality".format(Locale.US, heading)
    }

    /** Ручное восстановление CameraX, не затрагивает GPS и SQLite. */
    private fun restartCamera() {
        cameraStarted = false
        cameraStarting = false
        cameraStreamActive = false
        binding.cameraStatusText.text = "Камера · перезапуск…"
        try {
            val future = ProcessCameraProvider.getInstance(this)
            future.addListener({
                try { future.get().unbindAll() } catch (_: Exception) { }
                startCamera()
            }, ContextCompat.getMainExecutor(this))
        } catch (e: Exception) {
            binding.cameraStatusText.text = "Камера · ${e.message ?: "ошибка"}"
        }
    }

    private fun startCamera() {
        if (cameraStarted || cameraStarting) return
        if (!hasCameraPermission()) {
            binding.cameraStatusText.text = "Камера · требуется разрешение"
            return
        }
        cameraStarting = true
        binding.cameraStatusText.text = "Камера · подключение…"
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            cameraStarting = false
            val provider = try { future.get() } catch (e: Exception) {
                binding.cameraStatusText.text = "Камера · ${e.message ?: "ошибка запуска"}"
                return@addListener
            }
            try {
                provider.unbindAll()
                // Reset only the placement tracker. The multi-POI ORB reference
                // cache remains valid across CameraX restarts.
                planeTracker?.reset()
                if (arPlacement.insideAnyZone) {
                    prepareSurfaceForActivePoi(preservePlacementMode = true)
                } else {
                    // Воссоздаём прежнюю визуальную опору после рестарта CameraX.
                    // Размещение при этом остаётся заблокированным.
                    val lastId = planeAnchorId
                    val existing = lastId?.let { database.getById(it) }
                    if (existing?.placed == true && existing.placementKind in setOf("texture", "aruco")) {
                        planeTracker?.restoreSelection(existing.placementU, existing.placementV)
                        if (existing.placementKind == "texture") {
                            planeTracker?.loadReference(filesDir, existing.id)
                        }
                        planeTracker?.restoreSelection(existing.placementU, existing.placementV)
                        planeTracker?.setAutoCaptureEnabled(false)
                    } else planeAnchorId = null
                }
                binding.planeOverlay.showPlane(null, false)
                // Для Huawei важно, чтобы CameraX рендерил через TextureView.
                // Таким образом 3D и видео компонуются обычным Android View-деревом.
                val preview = Preview.Builder().setTargetAspectRatio(AspectRatio.RATIO_16_9).build().also {
                    it.setSurfaceProvider(binding.previewView.surfaceProvider)
                }
                // Планарный трекер использует кадры ImageAnalysis из CameraX.
                // ВАЖНО ДЛЯ HUAWEI: если устройство не поддерживает одновременные
                // Preview+Analysis, не теряем камеру: переключаемся на Preview-only.
                val canRestoreSaved = shouldAnalyzeSavedSurfaces()
                val camera = if ((arPlacement.insideAnyZone || planeAnchorId != null || canRestoreSaved) &&
                    planeTracker != null && !previewOnlyFallback) {
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setTargetAspectRatio(AspectRatio.RATIO_16_9).build()
                    analysis.setAnalyzer(planeAnalysisExecutor) { image ->
                        val tracker = planeTracker
                        if (tracker == null) image.close()
                        else {
                            tracker.analyze(image) { gray ->
                                if (settings.showAllArMarkers) multiSurfaceTracker?.analyzeGray(gray)
                            } // analyze ВСЕГДА закрывает ImageProxy
                            val now = SystemClock.uptimeMillis()
                            val showStatus = now - lastPlaneStatusUpdate >= 450L
                            if (showStatus) lastPlaneStatusUpdate = now
                            val status = if (showStatus) tracker.state.description else null
                            // Every analyzed frame updates polygon and 3D pose (~12 FPS max).
                            // TextView updates less frequently so they do not stall UI.
                            runOnUiThread {
                                if (status != null) {
                                    binding.planeStatusText.text = "Опора: $status"
                                    updateSimpleHint()
                                }
                                updateOverlay()
                            }
                        }
                    }
                    try {
                        // Share CameraX's viewport to align the analysis crop with PreviewView.
                        // The plane overlay additionally applies the portrait frame center crop.
                        val group = UseCaseGroup.Builder().addUseCase(preview).addUseCase(analysis)
                        binding.previewView.viewPort?.let { group.setViewPort(it) }
                        val result = provider.bindToLifecycle(
                            this, CameraSelector.DEFAULT_BACK_CAMERA, group.build())
                        planeAnalysisSupported = true
                        binding.capturePlaneButton.isEnabled = true
                        result
                    } catch (_: Exception) {
                        analysis.clearAnalyzer()
                        provider.unbindAll()
                        planeAnalysisSupported = false
                        binding.planeStatusText.text = "Плоскость недоступна в режиме камеры Huawei"
                        binding.capturePlaneButton.isEnabled = false
                        val safePreview = Preview.Builder().build().also {
                            it.setSurfaceProvider(binding.previewView.surfaceProvider)
                        }
                        provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, safePreview)
                    }
                } else {
                    planeAnalysisSupported = false
                    if (previewOnlyFallback) {
                        binding.capturePlaneButton.isEnabled = false
                        binding.planeStatusText.text = "Плоскость отключена для устойчивой камеры"
                    }
                    provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview)
                }
                cameraVerticalFovDegrees = readVerticalFov(camera)
                planeTracker?.verticalFovDegrees = cameraVerticalFovDegrees
                multiSurfaceTracker?.verticalFovDegrees = cameraVerticalFovDegrees
                cameraStarted = true
                if (!cameraStreamActive) {
                    binding.cameraStatusText.text = "Камера · запуск потока…"
                    mainHandler.removeCallbacks(cameraWatchdog)
                    mainHandler.postDelayed(cameraWatchdog, 7_000L)
                }
                updateOverlay()
            } catch (e: Exception) {
                cameraStarted = false
                mainHandler.removeCallbacks(cameraWatchdog)
                binding.cameraStatusText.text = "Камера · ${e.message ?: "не запущена"}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    /**
     * Камера выводится через FILL_CENTER: вертикальный угол обзора определяет
     * масштаб при заполнении экрана, фактический горизонтальный угол
     * вычисляем через aspect View прямо в updateOverlay().
     * Camera2 физические характеристики могут быть неточны при кропе/зуме;
     * это геометрическое приближение, не калибровка ARCore.
     */
    @androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
    private fun readVerticalFov(camera: Camera): Double = try {
        val info = Camera2CameraInfo.from(camera.cameraInfo)
        val focal = info.getCameraCharacteristic(
            CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS
        )?.firstOrNull()?.toDouble()
        val size = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        if (focal == null || focal <= 0.0 || size == null || size.width <= 0f) 66.0
        else Math.toDegrees(2.0 * atan(size.width.toDouble() / (2.0 * focal))).coerceIn(35.0, 100.0)
    } catch (_: Exception) { 66.0 }

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    private fun hasFineLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
}
