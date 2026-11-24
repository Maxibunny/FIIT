package com.beckett.arlab3cvclean;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.hardware.Camera;
import android.os.Bundle;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.opencv.android.CameraBridgeViewBase;
import org.opencv.android.OpenCVLoader;
import org.opencv.core.Mat;

/**
 * MainActivity — точка входа Android-приложения и связующее звено между UI и OpenCV.
 *
 * ВАЖНО ДЛЯ ПОНИМАНИЯ ПРОЕКТА:
 * - MainActivity НЕ ищет плоскость математически. Этим занимается VisualPlaneTracker.
 * - MainActivity загружает OpenCV, получает кадры камеры и отдаёт их tracker-у.
 * - VisualPlaneTracker рисует сетку/объекты прямо в RGBA Mat.
 * - Этот же Mat возвращается JavaCameraView и показывается на экране.
 *
 * Почему в этой версии только ОДИН camera-preview:
 * предыдущая сборка одновременно показывала JavaCameraView и второй ImageView с тем же
 * кадром. Второй слой был повернут, поэтому на экране появлялся прямоугольный «артефакт».
 * Теперь второй display-слой полностью удалён: камера рисуется только JavaCameraView.
 * Это убирает дублирование и не меняет zoom/FOV/размер входного кадра.
 *
 * Общий запуск программы:
 * onCreate()
 *   -> OpenCVLoader.initLocal()
 *   -> new VisualPlaneTracker()
 *   -> разрешение CAMERA
 *   -> startCameraIfReady()
 *   -> onCameraViewStarted()
 *   -> onCameraFrame() много раз в секунду
 *   -> tracker.process(gray, rgba)
 *   -> return rgba
 */
@SuppressWarnings("deprecation")
public class MainActivity extends Activity implements CameraBridgeViewBase.CvCameraViewListener2 {

    /** Тег используется для сообщений в Logcat. */
    private static final String TAG = "ARLab3CustomCV";

    /** Код системного запроса разрешения на камеру. */
    private static final int CAMERA_PERMISSION_REQUEST = 1001;

    /** Единственный реальный preview камеры. Он же источник кадров для OpenCV. */
    private CameraBridgeViewBase cameraView;

    /** Панель трансформаций скрывается, пока на плоскости нет объектов. */
    private LinearLayout objectControls;

    /** Элементы верхнего диагностического HUD. */
    private TextView stateText;
    private TextView statusText;
    private TextView metricsText;
    private TextView selectionText;
    private ProgressBar qualityBar;

    /** Кнопки обязательной и дополнительной функциональности лабораторной. */
    private Button btnDetect;
    private Button btnPlace;
    private Button btnPrev;
    private Button btnNext;
    private Button btnDelete;
    private Button btnReset;
    private Button btnLeft;
    private Button btnRight;
    private Button btnUp;
    private Button btnDown;
    private Button btnRotLeft;
    private Button btnRotRight;
    private Button btnScaleDown;
    private Button btnScaleUp;

    /** Вся математика plane tracking и CustomARAnchor находится в этом объекте. */
    private VisualPlaneTracker tracker;

    /** Флаг не даёт запускать camera pipeline до настройки tracker-а. */
    private boolean cameraConfigured = false;

    /** Ориентация сенсора нужна tracker-у только для визуальной высоты 2.5D-куба. */
    private int cameraSensorOrientationDegrees = 90;

    /** HUD обновляется не на каждом кадре, чтобы не нагружать UI thread. */
    private int statusFrameCounter = 0;

    /**
     * Android вызывает этот метод первым при открытии приложения.
     * Здесь выполняется весь безопасный bootstrap: OpenCV -> layout -> tracker -> камера.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        /*
         * ORB и другие классы OpenCV используют native libopencv_java4.so.
         * Поэтому OpenCV обязательно загружается ДО создания VisualPlaneTracker.
         */
        final boolean openCvLoaded;
        try {
            openCvLoaded = OpenCVLoader.initLocal();
        } catch (Throwable t) {
            Log.e(TAG, "OpenCV initialization crash", t);
            Toast.makeText(this, "Ошибка загрузки OpenCV", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        if (!openCvLoaded) {
            Toast.makeText(this, "OpenCV не загрузился", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        // Не даём экрану гаснуть во время демонстрации AR/CV.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        // После этой строки доступны View из activity_main.xml.
        setContentView(R.layout.activity_main);
        bindViews();

        try {
            // Здесь создаются ORB и DescriptorMatcher, поэтому это строго после initLocal().
            tracker = new VisualPlaneTracker();
        } catch (Throwable t) {
            Log.e(TAG, "Tracker initialization failed", t);
            statusText.setText("Не удалось создать CV-трекер: " + t.getClass().getSimpleName());
            return;
        }

        bindButtons();
        refreshUi();

        // На Android 6+ камера требует runtime permission.
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            statusText.setText("Разреши доступ к камере");
            requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA_PERMISSION_REQUEST);
        } else {
            scheduleCameraStart();
        }
    }

    /**
     * Один раз связывает поля Java с id из activity_main.xml.
     * Никакой CV-логики здесь нет — только получение ссылок на элементы интерфейса.
     */
    private void bindViews() {
        cameraView = findViewById(R.id.camera_view);
        objectControls = findViewById(R.id.object_controls);
        stateText = findViewById(R.id.state_text);
        statusText = findViewById(R.id.status_text);
        metricsText = findViewById(R.id.metrics_text);
        selectionText = findViewById(R.id.selection_text);
        qualityBar = findViewById(R.id.quality_bar);

        btnDetect = findViewById(R.id.btn_detect);
        btnPlace = findViewById(R.id.btn_place);
        btnPrev = findViewById(R.id.btn_prev);
        btnNext = findViewById(R.id.btn_next);
        btnDelete = findViewById(R.id.btn_delete);
        btnReset = findViewById(R.id.btn_reset);
        btnLeft = findViewById(R.id.btn_left);
        btnRight = findViewById(R.id.btn_right);
        btnUp = findViewById(R.id.btn_up);
        btnDown = findViewById(R.id.btn_down);
        btnRotLeft = findViewById(R.id.btn_rot_left);
        btnRotRight = findViewById(R.id.btn_rot_right);
        btnScaleDown = findViewById(R.id.btn_scale_down);
        btnScaleUp = findViewById(R.id.btn_scale_up);
    }

    /**
     * Назначает обработчики всех кнопок.
     * Каждая кнопка вызывает ровно один понятный метод VisualPlaneTracker.
     */
    private void bindButtons() {
        btnDetect.setOnClickListener(v -> {
            haptic(v);
            tracker.requestCapturePlane();
            refreshUi();
        });

        btnPlace.setOnClickListener(v -> {
            haptic(v);
            if (!tracker.placeAtCenter()) {
                Toast.makeText(this, tracker.getStatus(), Toast.LENGTH_SHORT).show();
            }
            refreshUi();
        });

        btnPrev.setOnClickListener(v -> { haptic(v); tracker.selectPrevious(); refreshUi(); });
        btnNext.setOnClickListener(v -> { haptic(v); tracker.selectNext(); refreshUi(); });
        btnDelete.setOnClickListener(v -> { haptic(v); tracker.deleteSelected(); refreshUi(); });
        btnReset.setOnClickListener(v -> { haptic(v); tracker.reset(); refreshUi(); });

        btnLeft.setOnClickListener(v -> { haptic(v); tracker.moveLeft(); refreshUi(); });
        btnRight.setOnClickListener(v -> { haptic(v); tracker.moveRight(); refreshUi(); });
        btnUp.setOnClickListener(v -> { haptic(v); tracker.moveUp(); refreshUi(); });
        btnDown.setOnClickListener(v -> { haptic(v); tracker.moveDown(); refreshUi(); });

        btnRotLeft.setOnClickListener(v -> { haptic(v); tracker.rotateSelected(-15f); refreshUi(); });
        btnRotRight.setOnClickListener(v -> { haptic(v); tracker.rotateSelected(15f); refreshUi(); });
        btnScaleDown.setOnClickListener(v -> { haptic(v); tracker.scaleSelected(0.85f); refreshUi(); });
        btnScaleUp.setOnClickListener(v -> { haptic(v); tracker.scaleSelected(1.15f); refreshUi(); });
    }

    /** Добавляет короткую виброотдачу, чтобы нажатия на экран ощущались явно. */
    private void haptic(View v) {
        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
    }

    /**
     * Откладывает настройку камеры до момента, когда Android уже разложил View по экрану.
     * В отличие от предыдущей версии здесь нет второго ImageView и нет rotation preview.
     */
    private void scheduleCameraStart() {
        if (cameraView == null) return;
        cameraView.post(() -> {
            configureCameraForPortraitUi();
            startCameraIfReady();
        });
    }

    /**
     * Настраивает только логическую ориентацию для 2.5D-объекта.
     * Сам JavaCameraView НЕ поворачиваем, НЕ масштабируем и НЕ дублируем.
     * Поэтому экран показывает один непрерывный camera frame без бокового артефакта.
     */
    private void configureCameraForPortraitUi() {
        cameraSensorOrientationDegrees = getBackCameraSensorOrientation();
        if (cameraSensorOrientationDegrees != 0
                && cameraSensorOrientationDegrees != 90
                && cameraSensorOrientationDegrees != 180
                && cameraSensorOrientationDegrees != 270) {
            cameraSensorOrientationDegrees = 90;
        }

        cameraView.setRotation(0f);
        cameraView.setScaleX(1f);
        cameraView.setScaleY(1f);
        cameraView.setAlpha(1f);

        // Это влияет только на направление визуальной «высоты» процедурного куба.
        tracker.setDisplayRotationDegrees(cameraSensorOrientationDegrees);
        cameraConfigured = true;
    }

    /**
     * Читает orientation заднего camera sensor через старый Camera API.
     * JavaCameraView OpenCV тоже построен вокруг этого API, поэтому это согласованный источник.
     */
    private int getBackCameraSensorOrientation() {
        try {
            int count = Camera.getNumberOfCameras();
            Camera.CameraInfo info = new Camera.CameraInfo();
            for (int i = 0; i < count; i++) {
                Camera.getCameraInfo(i, info);
                if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) {
                    return ((info.orientation % 360) + 360) % 360;
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "Cannot query camera orientation", t);
        }
        return 90;
    }

    /**
     * Запускает единственный camera pipeline.
     * 800x600 оставлено намеренно: это баланс детализации ORB и скорости на устройстве.
     */
    private void startCameraIfReady() {
        if (cameraView == null || tracker == null || !cameraConfigured) return;
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;

        cameraView.setVisibility(View.VISIBLE);
        cameraView.setCameraIndex(CameraBridgeViewBase.CAMERA_ID_BACK);
        cameraView.setMaxFrameSize(800, 600);
        cameraView.setCvCameraViewListener(this);
        cameraView.setCameraPermissionGranted();
        cameraView.enableView();
    }

    /** Android возвращает сюда результат системного окна разрешения CAMERA. */
    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == CAMERA_PERMISSION_REQUEST) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                scheduleCameraStart();
            } else {
                statusText.setText("Без доступа к камере лабораторная работать не может");
            }
        }
    }

    /**
     * OpenCV вызывает этот callback после успешного открытия камеры.
     * Здесь tracker узнаёт реальные размеры raw frame.
     */
    @Override
    public void onCameraViewStarted(int width, int height) {
        Log.i(TAG, "Camera frame: " + width + "x" + height
                + ", sensor orientation=" + cameraSensorOrientationDegrees);
        if (tracker != null) tracker.setFrameSize(width, height);
    }

    /** Callback OpenCV при остановке camera surface. Дополнительных буферов больше нет. */
    @Override
    public void onCameraViewStopped() {
        Log.i(TAG, "Camera view stopped");
    }

    /**
     * ГЛАВНЫЙ ЦИКЛ ПРИЛОЖЕНИЯ.
     * Вызывается для каждого кадра камеры.
     *
     * inputFrame.gray() — изображение для ORB/RANSAC;
     * inputFrame.rgba() — цветной кадр, на который tracker рисует сетку и объекты.
     *
     * После tracker.process() мы просто return rgba. Именно этот Mat JavaCameraView
     * показывает на экране. Второй display-слой отсутствует, поэтому дублирования нет.
     */
    @Override
    public Mat onCameraFrame(CameraBridgeViewBase.CvCameraViewFrame inputFrame) {
        Mat gray = inputFrame.gray();
        Mat rgba = inputFrame.rgba();
        if (tracker == null) return rgba;

        tracker.process(gray, rgba);

        // HUD обновляем примерно раз в три кадра — этого визуально достаточно.
        statusFrameCounter++;
        if (statusFrameCounter % 3 == 0) {
            runOnUiThread(this::refreshUi);
        }

        return rgba;
    }

    /**
     * Собирает состояние tracker-а в верхний HUD и включает/выключает кнопки.
     * Вся математика остаётся в VisualPlaneTracker, поэтому UI-код легко читать отдельно.
     */
    private void refreshUi() {
        if (tracker == null || statusText == null) return;

        String state = tracker.getStateLabel();
        stateText.setText(state);
        statusText.setText(tracker.getStatus());
        metricsText.setText(tracker.getMetrics());
        qualityBar.setProgress(tracker.getQualityPercent());

        // Цвет chip сразу показывает качество tracking без чтения текста.
        int chipColor;
        if ("TRACKING LOCKED".equals(state)) chipColor = Color.parseColor("#24C997");
        else if ("SURFACE LOST".equals(state)) chipColor = Color.parseColor("#E85D68");
        else if ("TRACKING WEAK".equals(state)) chipColor = Color.parseColor("#F4A949");
        else chipColor = Color.parseColor("#5D718C");
        stateText.setBackgroundTintList(ColorStateList.valueOf(chipColor));

        // Поставить объект можно только когда плоскость подтверждена и сейчас отслеживается.
        setButtonEnabled(btnPlace, tracker.canPlace());

        // Панель трансформаций не занимает экран до появления хотя бы одного объекта.
        boolean hasObjects = tracker.hasObjects();
        objectControls.setVisibility(hasObjects ? View.VISIBLE : View.GONE);
        if (hasObjects) selectionText.setText(tracker.getSelectedSummary());

        setButtonEnabled(btnPrev, hasObjects);
        setButtonEnabled(btnNext, hasObjects);
        setButtonEnabled(btnDelete, hasObjects);
        setButtonEnabled(btnLeft, hasObjects);
        setButtonEnabled(btnRight, hasObjects);
        setButtonEnabled(btnUp, hasObjects);
        setButtonEnabled(btnDown, hasObjects);
        setButtonEnabled(btnRotLeft, hasObjects);
        setButtonEnabled(btnRotRight, hasObjects);
        setButtonEnabled(btnScaleDown, hasObjects);
        setButtonEnabled(btnScaleUp, hasObjects);

        btnDetect.setText(tracker.isPlaneCaptured()
                ? "↻  Новая поверхность"
                : "1  Найти поверхность");
    }

    /** Визуально приглушает кнопку и одновременно запрещает обработку её нажатия. */
    private void setButtonEnabled(Button button, boolean enabled) {
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1.0f : 0.42f);
    }

    /** Возвращаясь в приложение, повторно включаем camera view, если permission уже есть. */
    @Override
    protected void onResume() {
        super.onResume();
        if (cameraView != null && cameraConfigured && tracker != null
                && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            cameraView.setCameraPermissionGranted();
            cameraView.enableView();
        }
    }

    /** При сворачивании приложения обязательно освобождаем камеру. */
    @Override
    protected void onPause() {
        if (cameraView != null) cameraView.disableView();
        super.onPause();
    }

    /** Финальное освобождение camera resources при уничтожении Activity. */
    @Override
    protected void onDestroy() {
        if (cameraView != null) cameraView.disableView();
        super.onDestroy();
    }
}
