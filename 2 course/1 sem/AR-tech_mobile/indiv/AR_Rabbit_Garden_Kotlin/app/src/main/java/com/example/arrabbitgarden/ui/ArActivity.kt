package com.example.arrabbitgarden.ui

import com.example.arrabbitgarden.R
import com.example.arrabbitgarden.core.*
import com.example.arrabbitgarden.graphics.*
import com.example.arrabbitgarden.tracking.OptionalPlaneTracker
import com.example.arrabbitgarden.data.GardenStorage
import com.example.arrabbitgarden.data.PhotoRepository
import android.content.Intent
import android.widget.Button
import com.example.arrabbitgarden.geo.OptionalGeoRecorder

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.hardware.camera2.CameraCharacteristics
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.example.arrabbitgarden.databinding.ActivityArBinding
import org.opencv.android.OpenCVLoader
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.atan

/** Одна AR-сессия: CameraX -> OpenCV -> UV-якоря -> OpenGL + HUD. */
class ArActivity : AppCompatActivity() {
    private lateinit var binding: ActivityArBinding
    private lateinit var tracker: OptionalPlaneTracker
    private lateinit var storage: GardenStorage
    private lateinit var geoRecorder: OptionalGeoRecorder
    private lateinit var photoRepository: PhotoRepository
    private var placementMode = PlacementMode.VIEW
    private val photoExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val engine = GardenEngine()
    private val ui = Handler(Looper.getMainLooper())
    private val cameraExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null
    private var cameraStartRequested = false
    private var cameraVerticalFov = 66.0
    private var started = false
    private var referenceSaved = false
    private var lastTickMs = 0L
    private var lastInfoMs = 0L

    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) { startCamera(); startOptionalGeotags() } else {
            displayStatus("Нужен доступ к камере. Разреши его в настройках Android.")
            binding.captureButton.isEnabled = false
        }
    }

    private val geoPermission = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.any { it } && started && storage.geotagsEnabled()) geoRecorder.start()
    }

    /** После экрана координат перечитываем удалённых кроликов из JSON.
     * Без этого старая AR-сессия могла заново записать удалённого кролика.
     */
    private val rabbitEditor = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        engine.restore(storage.load(), storage.loadEvents(), storage.loadLastRabbitId())
        updateCounters()
        displayStatus("Список кроликов обновлён. Свободные места можно использовать повторно.")
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!started) return
            val now = SystemClock.uptimeMillis()
            val dt = if (lastTickMs == 0L) 0.0 else (now - lastTickMs) / 1000.0
            lastTickMs = now
            engine.update(now, dt)
            renderFrame(now)
            ui.postDelayed(this, 40L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityArBinding.inflate(layoutInflater)
        setContentView(binding.root)
        storage = GardenStorage(this)
        geoRecorder = OptionalGeoRecorder(this)
        photoRepository = PhotoRepository(this)
        engine.restore(storage.load(), storage.loadEvents(), storage.loadLastRabbitId())
        applySettings()
        binding.previewView.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        binding.previewView.scaleType = PreviewView.ScaleType.FILL_CENTER
        binding.backButton.setOnClickListener { finish() }
        binding.photoButton.setOnClickListener { capturePhoto("manual") }
        binding.rabbitsInfoButton.setOnClickListener {
            storage.save(engine)
            rabbitEditor.launch(Intent(this, RabbitsActivity::class.java))
        }
        binding.helpButton.setOnClickListener { startActivity(Intent(this, HelpActivity::class.java)) }
        binding.viewPlaneButton.setOnClickListener { selectMode(PlacementMode.VIEW) }
        binding.addRabbitButton.setOnClickListener { selectMode(PlacementMode.RABBIT) }
        binding.grassButton.setOnClickListener { selectMode(PlacementMode.GRASS) }
        binding.captureButton.setOnClickListener {
            if (engine.rabbits.isNotEmpty()) {
                displayStatus("Опора уже закреплена. Для другой поверхности сначала сбрось сад.")
            } else {
                tracker.capture()
                displayStatus("Удерживай фактурную поверхность в кадре для поиска ORB")
            }
        }
        binding.newSurfaceButton.setOnClickListener {
            AlertDialog.Builder(this).setTitle("Сбросить сад?")
                .setMessage("Удалятся кролики, история и сохранённая OpenCV-опора. Фото останутся в галерее.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Сбросить") { _, _ ->
                    engine.clear(); storage.clear(); referenceSaved = false
                    tracker.reset(); tracker.setAutoCaptureEnabled(true)
                    selectMode(PlacementMode.VIEW)
                    updateCounters()
                    displayStatus("Сад сброшен. Наведи на фактурную поверхность.")
                }.show()
        }
        // Нажатие на клетку — ЕДИНСТВЕННЫЙ способ размещения. В VIEW касание бездействует.
        binding.planeOverlay.onCellTap = { cell ->
            when (placementMode) {
                PlacementMode.RABBIT -> placeRabbit(cell)
                PlacementMode.GRASS -> placeGrass(cell)
                PlacementMode.VIEW -> Unit
            }
        }
        selectMode(PlacementMode.VIEW)
        // ЛР6: инициализируем нативную OpenCV до создания ORB/ArucoDetector.
        val cvReady = try { OpenCVLoader.initLocal() } catch (_: Throwable) { false }
        if (!cvReady) {
            displayStatus("Ошибка загрузки OpenCV: проверь зависимость и ABI телефона")
            binding.captureButton.isEnabled = false
            binding.addRabbitButton.isEnabled = false
            binding.grassButton.isEnabled = false
            binding.newSurfaceButton.isEnabled = false
            return
        }
        tracker = OptionalPlaneTracker()
        val loaded = if (engine.rabbits.isNotEmpty()) tracker.loadReference(filesDir, 1L) else false
        referenceSaved = loaded
        // Если на диске остались кролики, новую СЛУЧАЙНУЮ поверхность не захватываем.
        tracker.setAutoCaptureEnabled(engine.rabbits.isEmpty())
        updateCounters()
    }

    override fun onResume() {
        super.onResume()
        if (!::tracker.isInitialized) return
        applySettings()
        binding.glView.onResume()
        started = true
        lastTickMs = 0L
        ui.post(tick)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
            startOptionalGeotags()
        } else cameraPermission.launch(Manifest.permission.CAMERA)
    }

    override fun onPause() {
        started = false
        ui.removeCallbacks(tick)
        provider?.unbindAll()
        cameraStartRequested = false
        if (::tracker.isInitialized) {
            val observation = tracker.currentObservation()
            if (observation != null && !referenceSaved) referenceSaved = tracker.saveReference(filesDir, 1L)
        }
        binding.glView.onPause()
        if (::geoRecorder.isInitialized) geoRecorder.stop()
        if (::storage.isInitialized) storage.save(engine)
        super.onPause()
    }

    override fun onDestroy() {
        provider?.unbindAll()
        cameraExecutor.shutdown()
        photoExecutor.shutdown()
        if (::tracker.isInitialized) tracker.close()
        super.onDestroy()
    }

    private fun applySettings() {
        if (::storage.isInitialized) {
            engine.speedMetersPerSecond = storage.speed()
            binding.planeOverlay.showGrid = storage.gridEnabled()
        }
    }

    private fun startOptionalGeotags() {
        if (!storage.geotagsEnabled()) return
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (fine || coarse) geoRecorder.start()
        else geoPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    /** Frame анализирует только один поток; ImageProxy закрывает OptionalPlaneTracker. */
    private fun startCamera() {
        if (cameraStartRequested || !started) return
        cameraStartRequested = true
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (!started || isFinishing || isDestroyed) { cameraStartRequested = false; return@addListener }
            try {
                provider = future.get()
                val p = requireNotNull(provider)
                p.unbindAll()
                val preview = Preview.Builder().setTargetAspectRatio(AspectRatio.RATIO_16_9).build()
                preview.setSurfaceProvider(binding.previewView.surfaceProvider)
                val analysis = ImageAnalysis.Builder()
                    .setTargetAspectRatio(AspectRatio.RATIO_16_9)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(cameraExecutor) { image ->
                    tracker.analyze(image)
                    // Только один короткий UI-callback, не копируем кадры камеры.
                }
                try {
                    val group = UseCaseGroup.Builder()
                        .addUseCase(preview).addUseCase(analysis)
                    binding.previewView.viewPort?.let { group.setViewPort(it) }
                    val camera = p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, group.build())
                    cameraVerticalFov = readVerticalFov(camera)
                    tracker.verticalFovDegrees = cameraVerticalFov
                    displayStatus("Поиск поверхности · удерживай камеру над фактурой")
                    binding.captureButton.isEnabled = true
                } catch (e: Exception) {
                    // Huawei: если Preview+Analysis не поддерживается, сохраняем хотя бы камеру.
                    analysis.clearAnalyzer(); p.unbindAll()
                    val safe = Preview.Builder().build()
                    safe.setSurfaceProvider(binding.previewView.surfaceProvider)
                    p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, safe)
                    binding.captureButton.isEnabled = false
                    displayStatus("Камера работает, но CameraX ImageAnalysis недоступен: ${e.message}")
                }
            } catch (e: Exception) {
                displayStatus("Камера не запустилась: ${e.message ?: e.javaClass.simpleName}")
            } finally { cameraStartRequested = false }
        }, ContextCompat.getMainExecutor(this))
    }

    /** ЛР6: берём вертикальный FOV из Camera2, если драйвер его предоставляет. */
    @androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
    private fun readVerticalFov(camera: Camera): Double = try {
        val info = Camera2CameraInfo.from(camera.cameraInfo)
        val focal = info.getCameraCharacteristic(
            CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()?.toDouble()
        val size = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        if (focal == null || focal <= 0 || size == null || size.width <= 0f) 66.0
        else Math.toDegrees(2 * atan(size.width / (2.0 * focal))).coerceIn(35.0, 100.0)
    } catch (_: Exception) { 66.0 }

    /** В режиме Плоскость нажатия не создают объекты. Выбор — только инструмент. */
    private fun selectMode(next: PlacementMode) {
        placementMode = next
        binding.planeOverlay.mode = next
        fun style(button: Button, active: Boolean) {
            button.setBackgroundResource(if (active) R.drawable.action else R.drawable.secondary)
            button.setTextColor(if (active) 0xFF173326.toInt() else 0xFFFFFFFF.toInt())
        }
        style(binding.viewPlaneButton, next == PlacementMode.VIEW)
        style(binding.addRabbitButton, next == PlacementMode.RABBIT)
        style(binding.grassButton, next == PlacementMode.GRASS)
        binding.hintText.text = when (next) {
            PlacementMode.VIEW -> "Просмотр: сетка и все кролики видны. Касание ничего не создаёт."
            PlacementMode.RABBIT -> "Кролик: коснись клетки сетки — новый кролик появится в её центре."
            PlacementMode.GRASS -> "Трава: коснись клетки — к ней пойдёт только ближайший кролик."
        }
    }

    private fun placeRabbit(cell: GardenGrid.Cell) {
        if (tracker.currentObservation() == null) {
            displayStatus("Плоскость не отслеживается. Наведи камеру на сохранённую опору.")
            return
        }
        val rabbit = engine.addRabbit(cell.center, SystemClock.uptimeMillis())
        if (rabbit == null) { displayStatus("Достигнут лимит: ${engine.maxRabbits} кроликов"); return }
        // GPS — необязательные сведения о точке, но не средство отслеживания сцены.
        if (storage.geotagsEnabled()) geoRecorder.currentFix()?.let { location ->
            rabbit.latitude = location.latitude
            rabbit.longitude = location.longitude
            rabbit.gpsAccuracyMeters = location.accuracy
            rabbit.gpsTimeUtcMs = location.time
        }
        tracker.setAutoCaptureEnabled(false)
        if (!referenceSaved) referenceSaved = tracker.saveReference(filesDir, 1L)
        storage.save(engine)
        updateCounters()
        displayStatus("Кролик №${rabbit.id} установлен в клетку ${cell.title}. Фото автоматически сохраняется.")
        scheduleAutoPhoto("rabbit_${rabbit.id}", 300L)
    }

    private fun placeGrass(cell: GardenGrid.Cell) {
        if (tracker.currentObservation() == null) {
            displayStatus("Найди плоскость, прежде чем ставить траву.")
            return
        }
        val assigned = engine.rabbits.minByOrNull { GardenEngine.distanceMeters(it.location, cell.center) }
        if (!engine.throwGrass(cell.center, SystemClock.uptimeMillis())) {
            displayStatus(if (engine.rabbits.isEmpty()) "Сначала поставь кролика."
                else "Ближайший кролик занят или трава уже поставлена. Дождись возвращения.")
            return
        }
        storage.save(engine)
        displayStatus("Трава в клетке ${cell.title}: к ней идёт кролик №${assigned?.id}. Сохраняю фото.")
        scheduleAutoPhoto("grass_${assigned?.id ?: 0}", 720L)
    }

    /** Снимок выполняется ПОСЛЕ следующей отрисовки OpenGL, иначе 3D нет в кадре. */
    private fun scheduleAutoPhoto(label: String, delayMs: Long) {
        ui.postDelayed({ if (started && !isFinishing) capturePhoto(label) }, delayMs)
    }

    private fun renderFrame(now: Long) {
        val observation = tracker.currentObservation()
        val w = binding.previewView.width.coerceAtLeast(1)
        val h = binding.previewView.height.coerceAtLeast(1)
        val aspect = w.toDouble()/h
        val hfov = CameraProjection.visibleHorizontalFovFromVertical(cameraVerticalFov, aspect)
        binding.planeOverlay.showPlane(observation, true)

        if (observation == null) {
            binding.glView.setGeoScene(GardenRenderScene(), hfov)
            binding.gardenHud.showScene(emptyList(), emptyList())
            if (now - lastInfoMs > 700) {
                lastInfoMs = now
                val message = tracker.state.description
                if (binding.statusText.text.toString() != message) displayStatus(message)
            }
            return
        }

        if (!referenceSaved && engine.rabbits.isNotEmpty() && !observation.precisionMarker) {
            referenceSaved = tracker.saveReference(filesDir, 1L)
        }
        val objects = ArrayList<RenderObject>(engine.rabbits.size + 1)
        val arrows = ArrayList<RouteHudArrow>()
        val labels = ArrayList<RabbitHudLabel>()
        for (rabbit in engine.rabbits) {
            val pose = observation.copy(placedAt = rabbit.location).screenAlignedPose(hfov, aspect, w, h)
                ?: continue
            val appearing = if (rabbit.stage == RabbitStage.APPEARING)
                (0.35f + 0.65f * ((now - rabbit.stageSinceMs) / 1250f).coerceIn(0f, 1f)) else 1f
            val size = (rabbit.sizeMeters * storage.sizeScale()).toFloat()
            val eating = if (rabbit.stage == RabbitStage.EATING) {
                val time = (now - rabbit.stageSinceMs) / 180f
                (1 - 0.09 * kotlin.math.abs(kotlin.math.sin(time.toDouble()))).toFloat()
            } else 1f
            // Подпись следует за головой в той же системе координат, что и GLES-модель.
            val normal = pose.normalTowardsCamera
            val head = CameraPoint(
                pose.position.right + normal.x * size * 1.48,
                pose.position.up + normal.y * size * 1.48,
                pose.position.forward + normal.z * size * 1.48
            )
            labels.add(RabbitHudLabel(rabbit.id, rabbit.growthPercent,
                CameraProjection.project(head, hfov, aspect)))
            // Две стрелки: к еде и обратно на домашнюю клетку.
            val destination = when (rabbit.stage) {
                RabbitStage.TO_GRASS -> rabbit.destination
                RabbitStage.GOING_HOME -> rabbit.home
                else -> null
            }
            destination?.let { target ->
                observation.copy(placedAt = target).screenAlignedPose(hfov, aspect, w, h)?.let { destPose ->
                    arrows.add(RouteHudArrow(
                        CameraProjection.project(pose.position, hfov, aspect),
                        CameraProjection.project(destPose.position, hfov, aspect),
                        rabbit.stage == RabbitStage.GOING_HOME
                    ))
                }
            }
            objects.add(RenderObject(RenderObject.Kind.RABBIT, pose, size * eating,
                rotationDegrees = if (rabbit.stage == RabbitStage.TO_GRASS ||
                    rabbit.stage == RabbitStage.GOING_HOME) rabbit.headingDegrees else 15f,
                appearing = appearing))
        }
        engine.grass?.let { grass ->
            val pose = observation.copy(placedAt = grass.uv).screenAlignedPose(hfov, aspect, w, h)
            if (pose != null) {
                val flight = ((now - grass.launchedAtMs) / 650f).coerceIn(0f, 1f)
                objects.add(RenderObject(RenderObject.Kind.GRASS, pose,
                    height = 0.09f * storage.sizeScale(), flying = flight))

            }
        }
        binding.glView.setGeoScene(GardenRenderScene(objects), hfov)
        binding.gardenHud.showScene(arrows, labels)
        if (now - lastInfoMs > 700) {
            lastInfoMs = now
            val tracked = "Опора: ${tracker.state.inliers} точек RANSAC"
            val detail = if (engine.grass != null) " · кормление" else " · режим: ${placementMode.name}"
            val status = tracked + detail
            if (binding.statusText.text.toString() != status) displayStatus(status)
            updateCounters()
        }
    }

    private fun updateCounters() {
        if (!::binding.isInitialized) return
        binding.countText.text = "Кроликов: ${engine.rabbits.size} · Кормлений: ${engine.rabbits.sumOf { it.feedings }}"
    }
    private fun displayStatus(message: String) { binding.statusText.text = message }

    /** PixelCopy включает и камеру, и 3D TextureView, и HUD с именами. */
    private fun capturePhoto(label: String) {
        val width = binding.root.width
        val height = binding.root.height
        if (width < 50 || height < 50) { displayStatus("Камера ещё не готова"); return }
        val bitmap = try { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888) }
        catch (_: OutOfMemoryError) { displayStatus("Не хватает памяти для фото"); return }
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                PixelCopy.request(window, bitmap, { status ->
                    if (status == PixelCopy.SUCCESS) savePhotoAsync(bitmap, label)
                    else { bitmap.recycle(); displayStatus("PixelCopy: ошибка $status") }
                }, ui)
            } catch (error: IllegalArgumentException) {
                bitmap.recycle()
                displayStatus("Снимок не готов: ${error.message}")
            }
        } else {
            // На Android 7.0/7.1 CameraX COMPATIBLE использует TextureView.
            binding.root.draw(Canvas(bitmap))
            savePhotoAsync(bitmap, label)
        }
    }

    /** JPEG/MediaStore кодируется за пределами UI и CameraX-потоков. */
    private fun savePhotoAsync(bitmap: Bitmap, label: String) {
        if (photoExecutor.isShutdown) { bitmap.recycle(); return }
        photoExecutor.execute {
            val result = try { photoRepository.save(bitmap, label) }
            catch (e: Exception) { null }
            finally { bitmap.recycle() }
            ui.post {
                if (result != null) {
                    if (started) {
                        engine.rememberPhoto()
                        storage.save(engine)
                    } else {
                        // Не сохраняем старый список кроликов поверх правок из экрана координат.
                        storage.rememberPhotoWhilePaused()
                    }
                    displayStatus("Фото сохранено: ${result.file.name}")
                } else displayStatus("Ошибка записи AR-фото; проверь свободное место")
            }
        }
    }
}
