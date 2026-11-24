package com.example.arimagegallery

import android.Manifest
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.os.Bundle
import android.os.SystemClock
import android.util.Size
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.example.arimagegallery.databinding.ActivityMainBinding
import org.opencv.android.OpenCVLoader
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : AppCompatActivity() {

    /** Результат успешного bind камеры вместе с режимом, которым она была запущена. */
    private data class BoundCamera(
        val camera: Camera,
        val analysis: ImageAnalysis,
        val compatibilityMode: Boolean
    )

    companion object {
        /**
         * ORB не обязан обрабатывать 30 кадров/с. Ограничение примерно до 12.5 FPS
         * снижает нагрев/нагрузку Kirin 710A, а Preview при этом остаётся плавным.
         */
        private const val ANALYSIS_INTERVAL_MS = 80L

        /** Сколько подряд плохих кадров терпим перед скрытием последней 3D-позы. */
        private const val LOST_FRAME_TOLERANCE = 4
    }

    private lateinit var binding: ActivityMainBinding

    /** Один последовательный поток для OpenCV: ORB/Mat не гоняются параллельно. */
    private lateinit var cameraExecutor: ExecutorService

    /** Наш собственный Image Tracker. */
    private lateinit var tracker: ImageTracker

    /** CameraProvider сохраняем, чтобы корректно отвязать use cases при уничтожении Activity. */
    private var cameraProvider: ProcessCameraProvider? = null

    /** Реальная либо fallback-калибровка текущей задней камеры. */
    @Volatile
    private var calibrationSource: CameraCalibrationSource = CameraCalibrationSource.approximate()

    /** true, если пришлось использовать более консервативный bind без заданного разрешения. */
    @Volatile
    private var compatibilityMode = false

    /** Чтобы повторное открытие intro-экрана не создавало вторую камеру. */
    @Volatile
    private var cameraStarted = false

    /** Счётчик подряд потерянных кадров для защиты от мерцания модели. */
    private val missedFrames = AtomicInteger(0)

    /** Время последнего реально обработанного OpenCV кадра. Используется только analyzer-потоком. */
    private var lastAnalysisAtMs = 0L

    /**
     * Современный permission launcher. После ответа пользователя либо запускаем камеру,
     * либо оставляем понятное сообщение вместо падения/чёрного экрана.
     */
    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                startCamera()
            } else {
                binding.statusText.text = "Нужно разрешение на камеру"
                showIntro(fromCamera = false)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // ViewBinding генерируется из activity_main.xml и убирает findViewById/cast ошибки.
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        configurePreviewView()
        configureUiButtons()

        cameraExecutor = Executors.newSingleThreadExecutor()

        // OpenCV упакован в APK через Maven AAR. Отдельный OpenCV Manager на телефоне не нужен.
        if (!OpenCVLoader.initLocal()) {
            binding.statusText.text = "Ошибка инициализации OpenCV"
            binding.debugText.text = "OpenCVLoader.initLocal() вернул false"
            return
        }

        // Эталонная метка и её ORB descriptors загружаются один раз здесь.
        tracker = ImageTracker(this)
        binding.debugText.text = "OpenGL ES 2.0 • ${binding.arOverlay.modelSummary} • ORB ${tracker.templateFeatureCount}"

        // На старте показываем пользователю саму метку и назначение приложения.
        // Камера запускается только после кнопки — так поведение очевиднее.
        showIntro(fromCamera = false)
    }

    /** Настройки PreviewView обязаны совпадать с расчётами OpenGL projection matrix. */
    private fun configurePreviewView() {
        // FIT_CENTER: весь кадр виден целиком, возможны чёрные полосы, но нет crop.
        binding.previewView.scaleType = PreviewView.ScaleType.FIT_CENTER

        // COMPATIBLE обычно использует TextureView и предсказуемее на vendor-прошивках Huawei.
        binding.previewView.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
    }

    /** Связываем кнопки интерфейса с действиями приложения. */
    private fun configureUiButtons() {
        binding.startCameraButton.setOnClickListener {
            hideIntro()
            requestPermissionOrStartCamera()
        }

        binding.showMarkerButton.setOnClickListener {
            showIntro(fromCamera = true)
        }

        binding.backToCameraButton.setOnClickListener {
            hideIntro()
        }

        binding.resetModelButton.setOnClickListener {
            binding.arOverlay.resetModelInteraction()
            binding.debugText.text = "OpenGL 3D: вращение/наклон/масштаб/цвет сброшены"
        }
    }

    /**
     * Показывает образец метки поверх приложения.
     * fromCamera=true означает, что камера уже запущена и нужна кнопка «Вернуться».
     */
    private fun showIntro(fromCamera: Boolean) {
        binding.introPanel.visibility = View.VISIBLE
        binding.startCameraButton.visibility = if (fromCamera) View.GONE else View.VISIBLE
        binding.backToCameraButton.visibility = if (fromCamera) View.VISIBLE else View.GONE
    }

    private fun hideIntro() {
        binding.introPanel.visibility = View.GONE
    }

    /** Проверяем permission только в момент, когда пользователь действительно хочет открыть камеру. */
    private fun requestPermissionOrStartCamera() {
        if (cameraStarted) return

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    /**
     * Получает ProcessCameraProvider и пытается привязать Preview + ImageAnalysis.
     * Сначала — оптимальный режим 640x480, затем Huawei/vendor fallback.
     */
    private fun startCamera() {
        if (cameraStarted) return
        binding.statusText.text = "Запуск камеры…"

        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            val provider = try {
                providerFuture.get()
            } catch (e: Exception) {
                binding.statusText.text =
                    "Не удалось открыть CameraX: ${e.message ?: e.javaClass.simpleName}"
                return@addListener
            }

            cameraProvider = provider

            // Часть Huawei Camera2 драйверов не принимает конкретную комбинацию stream sizes.
            // Поэтому основной bind обёрнут в fallback без жёсткого ResolutionSelector.
            val bound = try {
                bindPreferredCamera(provider)
            } catch (_: Exception) {
                try {
                    bindCompatibilityCamera(provider)
                } catch (fallbackError: Exception) {
                    binding.statusText.text =
                        "Ошибка камеры: ${fallbackError.message ?: fallbackError.javaClass.simpleName}"
                    binding.debugText.text = "CameraX bind завершился ошибкой"
                    return@addListener
                }
            }

            cameraStarted = true
            compatibilityMode = bound.compatibilityMode

            // Считываем реальные Camera2 intrinsics. Если vendor их не отдаёт — не падаем,
            // а используем приблизительную pinhole-модель из TrackingModels.kt.
            calibrationSource = readCameraCalibration(bound.camera)
            updateWaitingStatus()

            // Analyzer работает в cameraExecutor, а UI обновляется только через runOnUiThread.
            bound.analysis.setAnalyzer(cameraExecutor) { image ->
                val now = SystemClock.elapsedRealtime()

                // Пропускаем лишние кадры без копирования Y-plane: Preview при этом не тормозит.
                if (now - lastAnalysisAtMs < ANALYSIS_INTERVAL_MS) {
                    image.close()
                    return@setAnalyzer
                }
                lastAnalysisAtMs = now

                try {
                    val output = tracker.process(image, calibrationSource)
                    val result = output.result

                    if (result != null) {
                        // Успешный кадр мгновенно подтверждает трекинг.
                        missedFrames.set(0)
                        runOnUiThread {
                            binding.arOverlay.setTrackingResult(result)
                            binding.statusText.text =
                                "Метка ${MarkerConfig.DISPLAY_NAME} найдена • " +
                                    "${result.inliers}/${result.goodMatches} RANSAC"
                            binding.debugText.text = output.diagnostics.toUiText()
                        }
                    } else {
                        val misses = missedFrames.incrementAndGet()

                        runOnUiThread {
                            // Диагностику обновляем сразу: она помогает правильно навести камеру.
                            binding.debugText.text = output.diagnostics.toUiText()
                        }

                        // Но 3D не скрываем после одного плохого кадра: иначе оно будет мерцать.
                        if (misses >= LOST_FRAME_TOLERANCE) {
                            tracker.resetSmoothing()
                            runOnUiThread {
                                binding.arOverlay.clearTracking()
                                updateWaitingStatus(output.diagnostics)
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Последняя страховка: один vendor/codec кадр не должен остановить анализ.
                    tracker.resetSmoothing()
                    runOnUiThread {
                        binding.debugText.text =
                            TrackingDiagnostics(TrackingStage.INTERNAL_ERROR).toUiText()
                    }
                } finally {
                    image.close()
                }
            }
        }, ContextCompat.getMainExecutor(this))
    }

    /**
     * Основной режим камеры: около 640x480 достаточно для ORB и существенно дешевле 1080p.
     * CameraX имеет право выбрать ближайшее поддерживаемое разрешение.
     */
    private fun bindPreferredCamera(provider: ProcessCameraProvider): BoundCamera {
        val resolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(640, 480),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
            .build()

        val preview = Preview.Builder()
            .setResolutionSelector(resolutionSelector)
            .build()
            .also { it.setSurfaceProvider(binding.previewView.surfaceProvider) }

        val analysis = createAnalysis(resolutionSelector)

        provider.unbindAll()
        val camera = provider.bindToLifecycle(
            this,
            CameraSelector.DEFAULT_BACK_CAMERA,
            preview,
            analysis
        )
        return BoundCamera(camera, analysis, compatibilityMode = false)
    }

    /**
     * Huawei/vendor fallback: разрешение вообще не задаётся вручную.
     * CameraX выбирает сочетание Preview + Analysis, которое драйвер согласен открыть.
     */
    private fun bindCompatibilityCamera(provider: ProcessCameraProvider): BoundCamera {
        val preview = Preview.Builder()
            .build()
            .also { it.setSurfaceProvider(binding.previewView.surfaceProvider) }

        val analysis = createAnalysis(null)

        provider.unbindAll()
        val camera = provider.bindToLifecycle(
            this,
            CameraSelector.DEFAULT_BACK_CAMERA,
            preview,
            analysis
        )
        return BoundCamera(camera, analysis, compatibilityMode = true)
    }

    /** Создаёт поток кадров для OpenCV, не блокируя Preview. */
    private fun createAnalysis(resolutionSelector: ResolutionSelector?): ImageAnalysis {
        val builder = ImageAnalysis.Builder()
            // Если OpenCV не успел, старый кадр не копится в очереди — берём только свежий.
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            // Оставляем YUV: ImageTracker берёт дешёвый Y-plane вместо RGB-конвертации.
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)

        if (resolutionSelector != null) {
            builder.setResolutionSelector(resolutionSelector)
        }
        return builder.build()
    }

    /**
     * Главная строка ожидания. Диагностика передаётся необязательно: fallback-состояние
     * камеры важнее показывать отдельно от конкретного неуспешного CV-кадра.
     */
    private fun updateWaitingStatus(diagnostics: TrackingDiagnostics? = null) {
        binding.statusText.text = when (diagnostics?.stage) {
            TrackingStage.NO_FEATURES ->
                "Не вижу ${MarkerConfig.DISPLAY_NAME} • приблизьте и уберите блики"

            TrackingStage.TOO_FEW_MATCHES ->
                "Ищу ${MarkerConfig.DISPLAY_NAME} • покажите метку целиком"

            TrackingStage.TOO_FEW_INLIERS,
            TrackingStage.BAD_QUADRILATERAL ->
                "Почти найдено • держите камеру ровнее"

            else -> when {
                compatibilityMode && calibrationSource.isApproximate ->
                    "Наведите на ${MarkerConfig.DISPLAY_NAME} • Huawei fallback"

                compatibilityMode ->
                    "Наведите на ${MarkerConfig.DISPLAY_NAME} • camera fallback"

                calibrationSource.isApproximate ->
                    "Наведите на ${MarkerConfig.DISPLAY_NAME} • calibration fallback"

                else -> "Наведите камеру на ${MarkerConfig.DISPLAY_NAME}"
            }
        }
    }

    /**
     * Из Camera2 пытаемся достать focal length и физический размер сенсора.
     * @OptIn нужен только для CameraX Camera2 interop API, а не для ARCore.
     */
    @androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
    private fun readCameraCalibration(camera: Camera): CameraCalibrationSource {
        return try {
            val camera2Info = Camera2CameraInfo.from(camera.cameraInfo)
            val focalLengths = camera2Info.getCameraCharacteristic(
                CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS
            )
            val sensorSize = camera2Info.getCameraCharacteristic(
                CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE
            )

            val focal = focalLengths?.firstOrNull()?.toDouble()
            if (
                focal == null || sensorSize == null || focal <= 0.0 ||
                sensorSize.width <= 0f || sensorSize.height <= 0f
            ) {
                CameraCalibrationSource.approximate()
            } else {
                CameraCalibrationSource(
                    focalLengthMm = focal,
                    sensorWidthMm = sensorSize.width.toDouble(),
                    sensorHeightMm = sensorSize.height.toDouble()
                )
            }
        } catch (_: Exception) {
            // Неполные Camera2 metadata на конкретной прошивке — нормальная fallback-ветка.
            CameraCalibrationSource.approximate()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::binding.isInitialized) {
            binding.arOverlay.onResume()
        }
    }

    override fun onPause() {
        if (::binding.isInitialized) {
            binding.arOverlay.onPause()
        }
        super.onPause()
    }

    override fun onDestroy() {
        // Сначала прекращаем CameraX callbacks. После unbind новый ImageProxy уже не должен
        // приходить, но последний анализ мог ещё выполняться в cameraExecutor.
        cameraProvider?.unbindAll()

        if (::cameraExecutor.isInitialized) {
            cameraExecutor.shutdown()
            try {
                // Коротко ждём завершения текущего OpenCV кадра, чтобы не вызвать release()
                // одновременно с orb.detectAndCompute() на другом потоке.
                if (!cameraExecutor.awaitTermination(400, TimeUnit.MILLISECONDS)) {
                    cameraExecutor.shutdownNow()
                }
            } catch (_: InterruptedException) {
                cameraExecutor.shutdownNow()
                Thread.currentThread().interrupt()
            }
        }

        if (::tracker.isInitialized) tracker.release()
        super.onDestroy()
    }
}
