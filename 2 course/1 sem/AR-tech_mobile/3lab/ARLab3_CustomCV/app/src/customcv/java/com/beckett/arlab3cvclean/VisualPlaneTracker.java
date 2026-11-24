package com.beckett.arlab3cvclean;

import org.opencv.calib3d.Calib3d;
import org.opencv.core.Core;
import org.opencv.core.CvType;
import org.opencv.core.DMatch;
import org.opencv.core.KeyPoint;
import org.opencv.core.Mat;
import org.opencv.core.MatOfDMatch;
import org.opencv.core.MatOfKeyPoint;
import org.opencv.core.MatOfPoint;
import org.opencv.core.MatOfPoint2f;
import org.opencv.core.Point;
import org.opencv.core.Rect;
import org.opencv.core.Scalar;
import org.opencv.features2d.DescriptorMatcher;
import org.opencv.features2d.ORB;
import org.opencv.imgproc.Imgproc;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * ЛАБОРАТОРНАЯ №3AR — собственный Surface Tracking без ARCore/Huawei WorldAR.
 *
 * Главная идея защиты:
 * 1) ORB находит характерные точки на выбранном участке физической поверхности.
 * 2) Дескрипторы сопоставляются между reference/keyframe и текущим кадром.
 * 3) RANSAC отбрасывает ложные совпадения и вычисляет homography.
 * 4) Homography переводит координаты одной и той же плоскости между кадрами.
 * 5) CustomARAnchor хранится в нормализованных координатах плоскости u/v.
 *
 * В этой версии алгоритм усилен:
 * - выравнивание гистограммы перед ORB (устойчивее к свету/теням);
 * - forward + reverse matching (mutual consistency);
 * - RANSAC + проверка spatial coverage inliers;
 * - защита от резких геометрических скачков;
 * - адаптивное сглаживание;
 * - автоматическое обновление keyframe при хорошем трекинге;
 * - исходный reference хранится отдельно и используется для повторного захвата.
 */
public final class VisualPlaneTracker {

    // -------------------- Настройки CV --------------------

    // 1600 признаков — хороший баланс для P Smart 2021: заметно устойчивее 1000,
    // но без чрезмерной нагрузки, как у 2500+.
    private static final int ORB_FEATURES = 1600;
    private static final int MIN_REFERENCE_FEATURES = 55;
    private static final int MIN_REFRESH_FEATURES = 50;
    private static final int MIN_GOOD_MATCHES = 14;
    private static final int MIN_MUTUAL_MATCHES = 11;
    private static final int MIN_INLIERS = 11;
    private static final int MIN_INLIER_CELLS = 3;

    // Lowe ratio test. Чем меньше число, тем строже фильтр.
    private static final float RATIO_TEST = 0.78f;
    private static final double RANSAC_REPROJECTION = 3.6;
    private static final int LOST_GRACE_FRAMES = 16;
    private static final int KEYFRAME_REFRESH_AGE = 42;
    private static final float MOVE_STEP = 0.032f;

    // Геометрия виртуального объекта задаётся прямо в координатах плоскости u/v.
    // Это не загруженная 3D-модель: форма строится процедурно в drawCube().
    private static final float OBJECT_HALF_SIZE_UV = 0.052f;
    private static final double OBJECT_COLLISION_RADIUS_UV = 0.073;
    private static final double OBJECT_HEIGHT_RATIO = 0.78;

    // Нормализованные координаты плоскости u/v отображаем на квадрат 1000x1000.
    // Большие координаты дают более устойчивую перспективную матрицу, чем 0..1.
    private static final double PLANE_SIZE = 1000.0;

    private final ORB orb = ORB.create(ORB_FEATURES);
    private final DescriptorMatcher matcher =
            DescriptorMatcher.create(DescriptorMatcher.BRUTEFORCE_HAMMING);

    // Текущий адаптивный keyframe.
    private MatOfKeyPoint referenceKeypoints = new MatOfKeyPoint();
    private Mat referenceDescriptors = new Mat();
    private Point[] referenceQuad;

    // Исходный кадр сохраняем отдельно. Если адаптивный keyframe потеряется,
    // можно повторно найти исходную поверхность.
    private MatOfKeyPoint originKeypoints = new MatOfKeyPoint();
    private Mat originDescriptors = new Mat();
    private Point[] originQuad;

    // Текущее положение поверхности на кадре.
    private Point[] currentQuad;

    // Преобразование НОРМАЛИЗОВАННАЯ ПЛОСКОСТЬ -> текущий кадр.
    // Оно не зависит от того, какой keyframe сейчас используется для matching.
    private Mat planeToCurrent = new Mat();

    private Rect referenceRoi;
    private int frameWidth;
    private int frameHeight;
    private int displayRotationDegrees = 90;

    private int lostFrames = 0;
    private int previewFeatureCount = 0;
    private int lastGoodMatches = 0;
    private int lastInliers = 0;
    private int lastCoverageCells = 0;
    private int qualityPercent = 0;
    private int frameCounter = 0;
    private int stableFrames = 0;
    private int keyframeAge = 0;

    private boolean captureRequested = false;
    private boolean planeCaptured = false;
    private boolean trackingGood = false;
    private boolean planeConfirmed = false;

    // Точки показываются пользователю как маленькие маркеры до фиксации поверхности.
    private final List<Point> previewPoints = new ArrayList<>();

    private final List<CustomARAnchor> anchors = new ArrayList<>();
    private int selectedIndex = -1;

    private volatile String status = "Наведи рамку на поверхность и зафиксируй её";

    /** Размер сырого camera frame. Он может быть landscape даже при portrait UI. */
    public synchronized void setFrameSize(int width, int height) {
        if (width <= 0 || height <= 0) return;
        if (frameWidth != width || frameHeight != height) {
            frameWidth = width;
            frameHeight = height;
            referenceRoi = makeCentralRoi(width, height);
            resetInternal(true);
        }
    }

    /** Нужен только для визуального 2.5D-куба: его высота должна идти вверх на экране. */
    public synchronized void setDisplayRotationDegrees(int degrees) {
        int d = ((degrees % 360) + 360) % 360;
        displayRotationDegrees = (d / 90) * 90;
    }

    /**
     * Нажатие «Найти плоскость» всегда начинает чистый захват нового участка.
     * Это удобнее отдельного Reset перед каждым повторным поиском.
     */
    public synchronized void requestCapturePlane() {
        resetInternal(true);
        captureRequested = true;
        status = "Фиксирую поверхность — держи телефон спокойно";
    }

    /** Полностью сбрасывает найденную поверхность, объекты и диагностическое состояние. */
    public synchronized void reset() {
        resetInternal(true);
        status = "Сброшено. Наведи рамку на поверхность";
    }

    /** Внутренняя версия reset: позволяет отдельно решить, очищать ли список Anchor-ов. */
    private void resetInternal(boolean clearAnchors) {
        releaseReference();
        planeCaptured = false;
        planeConfirmed = false;
        trackingGood = false;
        captureRequested = false;
        lostFrames = 0;
        lastGoodMatches = 0;
        lastInliers = 0;
        lastCoverageCells = 0;
        previewFeatureCount = 0;
        qualityPercent = 0;
        stableFrames = 0;
        keyframeAge = 0;
        previewPoints.clear();
        if (clearAnchors) {
            anchors.clear();
            selectedIndex = -1;
        }
    }

    /** Главный camera loop. */
    public synchronized void process(Mat gray, Mat rgba) {
        if (gray == null || gray.empty() || rgba == null || rgba.empty()) {
            status = "Камера не отдала корректный кадр";
            return;
        }

        if (frameWidth != gray.cols() || frameHeight != gray.rows()) {
            frameWidth = gray.cols();
            frameHeight = gray.rows();
            referenceRoi = makeCentralRoi(frameWidth, frameHeight);
        }

        frameCounter++;

        // EqualizeHist сглаживает влияние теней и изменения экспозиции.
        Mat enhanced = new Mat();
        Imgproc.equalizeHist(gray, enhanced);

        try {
            if (!planeCaptured) {
                if (frameCounter % 5 == 0) {
                    analyzePreviewFeatures(enhanced);
                }
                drawSearchGuide(rgba);

                if (captureRequested) {
                    captureRequested = false;
                    captureReference(enhanced);
                }
                return;
            }

            trackReferencePlane(enhanced);

            if (currentQuad != null) {
                drawTrackedPlane(rgba);
                drawAnchors(rgba);
            }
            drawCenterReticle(rgba);
        } finally {
            enhanced.release();
        }
    }

    // -------------------- Захват reference --------------------

    /**
     * До фиксации плоскости считает ORB-точки внутри центральной рамки.
     * Это даёт пользователю подсказку READY/NEED TEXTURE ещё до нажатия кнопки.
     */
    private void analyzePreviewFeatures(Mat gray) {
        previewPoints.clear();
        if (referenceRoi == null) {
            previewFeatureCount = 0;
            return;
        }

        Mat mask = makeRectMask(gray, referenceRoi);
        MatOfKeyPoint kp = new MatOfKeyPoint();
        orb.detect(gray, kp, mask);
        List<KeyPoint> points = kp.toList();
        previewFeatureCount = points.size();

        // Для визуала достаточно ограниченного количества точек.
        int stride = Math.max(1, points.size() / 90);
        for (int i = 0; i < points.size(); i += stride) {
            previewPoints.add(points.get(i).pt);
            if (previewPoints.size() >= 100) break;
        }

        kp.release();
        mask.release();
    }

    /**
     * Фиксирует выбранный участок как эталонную плоскость: строит ROI-mask,
     * сохраняет ORB keypoints/descriptors и исходный четырёхугольник поверхности.
     */
    private void captureReference(Mat gray) {
        if (referenceRoi == null) {
            status = "Нет размера кадра";
            return;
        }

        Mat mask = makeRectMask(gray, referenceRoi);
        MatOfKeyPoint keypoints = new MatOfKeyPoint();
        Mat descriptors = new Mat();
        orb.detectAndCompute(gray, mask, keypoints, descriptors);
        mask.release();

        List<KeyPoint> points = keypoints.toList();
        int count = points.size();
        boolean distributed = hasGoodDistribution(points, referenceRoi, 7);

        if (descriptors.empty() || count < MIN_REFERENCE_FEATURES || !distributed) {
            keypoints.release();
            descriptors.release();
            status = "Недостаточно устойчивых точек (" + count
                    + "). Наведи на край полотенца, рисунок или фактуру без бликов.";
            return;
        }

        releaseReference();

        referenceKeypoints = keypoints;
        referenceDescriptors = descriptors;
        referenceQuad = rectToQuad(referenceRoi);

        // Сохраняем независимую копию начального reference для relocalization.
        originKeypoints = copyKeypoints(referenceKeypoints);
        originDescriptors = referenceDescriptors.clone();
        originQuad = cloneQuad(referenceQuad);

        currentQuad = cloneQuad(referenceQuad);
        updatePlaneHomography();

        planeCaptured = true;
        planeConfirmed = false;
        trackingGood = true;
        lostFrames = 0;
        stableFrames = 0;
        keyframeAge = 0;
        anchors.clear();
        selectedIndex = -1;
        qualityPercent = 35;

        status = "Поверхность зафиксирована: " + count
                + " ORB-точек. Медленно сдвинь телефон на 5–15 см.";
    }

    // -------------------- Трекинг --------------------

    /**
     * Основной markerless tracking после захвата: ищет текущие ORB-признаки,
     * строит homography к adaptive keyframe и при необходимости пробует origin reference.
     */
    private void trackReferencePlane(Mat gray) {
        MatOfKeyPoint currentKeypoints = new MatOfKeyPoint();
        Mat currentDescriptors = new Mat();
        Mat noMask = new Mat();
        orb.detectAndCompute(gray, noMask, currentKeypoints, currentDescriptors);
        noMask.release();

        if (currentDescriptors.empty() || referenceDescriptors.empty()) {
            currentKeypoints.release();
            currentDescriptors.release();
            registerTrackingFailure("нет descriptors");
            return;
        }

        MatchResult best = estimateModel(
                referenceKeypoints, referenceDescriptors, referenceQuad,
                currentKeypoints, currentDescriptors);
        boolean recoveredFromOrigin = false;

        // Если текущий адаптивный keyframe потерян, пробуем исходный reference.
        if (!best.valid && lostFrames >= 2 && originDescriptors != null && !originDescriptors.empty()) {
            MatchResult origin = estimateModel(
                    originKeypoints, originDescriptors, originQuad,
                    currentKeypoints, currentDescriptors);
            if (origin.valid || origin.score > best.score) {
                best = origin;
                recoveredFromOrigin = origin.valid;
            }
        }

        lastGoodMatches = best.matches;
        lastInliers = best.inliers;
        lastCoverageCells = best.coverageCells;

        if (best.valid) {
            double alpha = clampDouble(0.24 + best.inlierRatio * 0.42, 0.24, 0.62);
            if (lostFrames > 4) alpha = Math.max(alpha, 0.62);

            currentQuad = smoothQuad(currentQuad, best.quad, alpha);
            updatePlaneHomography();

            trackingGood = true;
            planeConfirmed = true;
            lostFrames = 0;
            stableFrames++;
            keyframeAge++;

            qualityPercent = calculateQuality(best);
            status = "Плоскость закреплена · качество " + qualityPercent + "%";

            // Adaptive keyframe: при хорошем стабильном tracking сохраняем более свежий
            // вид поверхности. Это позволяет дальше поворачивать/наклонять камеру,
            // не пытаясь всегда совпасть с самым первым кадром.
            boolean strong = best.inlierRatio >= 0.56f
                    && best.inliers >= 16
                    && (best.coverageCells >= 4 || (best.inliers >= 55 && best.inlierRatio >= 0.68f));
            if (strong && stableFrames >= 8
                    && (keyframeAge >= KEYFRAME_REFRESH_AGE || recoveredFromOrigin)
                    && isQuadMostlyVisible(currentQuad)) {
                refreshAdaptiveReference(gray);
            }
        } else {
            stableFrames = 0;
            qualityPercent = Math.max(0, qualityPercent - 7);
            registerTrackingFailure("matches=" + best.matches
                    + ", inliers=" + best.inliers
                    + ", coverage=" + best.coverageCells + "/12");
        }

        currentKeypoints.release();
        currentDescriptors.release();
    }

    /**
     * Строит homography для одного model/keyframe.
     * Здесь четыре уровня защиты от ложного захвата:
     * ratio test -> mutual matching -> RANSAC -> spatial/temporal validation.
     */
    private MatchResult estimateModel(
            MatOfKeyPoint modelKeypoints,
            Mat modelDescriptors,
            Point[] modelQuad,
            MatOfKeyPoint currentKeypoints,
            Mat currentDescriptors) {

        MatchResult result = new MatchResult();
        if (modelDescriptors == null || modelDescriptors.empty()
                || modelQuad == null || modelKeypoints == null || modelKeypoints.empty()) {
            return result;
        }

        List<DMatch> forward = ratioMatches(modelDescriptors, currentDescriptors);
        result.matches = forward.size();
        if (forward.size() < MIN_GOOD_MATCHES) return result;

        List<DMatch> reverse = ratioMatches(currentDescriptors, modelDescriptors);
        int[] reverseRefForCurrent = new int[currentDescriptors.rows()];
        Arrays.fill(reverseRefForCurrent, -1);
        for (DMatch m : reverse) {
            if (m.queryIdx >= 0 && m.queryIdx < reverseRefForCurrent.length) {
                reverseRefForCurrent[m.queryIdx] = m.trainIdx;
            }
        }

        List<DMatch> mutual = new ArrayList<>();
        for (DMatch m : forward) {
            if (m.trainIdx >= 0 && m.trainIdx < reverseRefForCurrent.length
                    && reverseRefForCurrent[m.trainIdx] == m.queryIdx) {
                mutual.add(m);
            }
        }

        // Если mutual-проверка оставила достаточно точек — используем её.
        // На очень бедной текстуре оставляем fallback на обычный Lowe ratio.
        List<DMatch> used = mutual.size() >= MIN_MUTUAL_MATCHES ? mutual : forward;
        result.matches = used.size();
        if (used.size() < MIN_GOOD_MATCHES) return result;

        List<KeyPoint> modelList = modelKeypoints.toList();
        List<KeyPoint> curList = currentKeypoints.toList();
        List<Point> srcPoints = new ArrayList<>();
        List<Point> dstPoints = new ArrayList<>();

        for (DMatch m : used) {
            if (m.queryIdx >= 0 && m.queryIdx < modelList.size()
                    && m.trainIdx >= 0 && m.trainIdx < curList.size()) {
                srcPoints.add(modelList.get(m.queryIdx).pt);
                dstPoints.add(curList.get(m.trainIdx).pt);
            }
        }
        if (srcPoints.size() < MIN_GOOD_MATCHES) return result;

        MatOfPoint2f src = new MatOfPoint2f();
        MatOfPoint2f dst = new MatOfPoint2f();
        src.fromList(srcPoints);
        dst.fromList(dstPoints);
        Mat inlierMask = new Mat();
        Mat h = Calib3d.findHomography(src, dst, Calib3d.RANSAC,
                RANSAC_REPROJECTION, inlierMask);

        int inliers = inlierMask.empty() ? 0 : Core.countNonZero(inlierMask);
        float ratio = used.isEmpty() ? 0f : (float) inliers / (float) used.size();
        int coverage = countInlierCoverage(srcPoints, inlierMask, modelQuad);

        Point[] transformed = h.empty() ? null : transformQuad(modelQuad, h);

        // Temporal-filter защищает от внезапного «телепорта» сетки. Но если RANSAC
        // подтверждён сотнями точек (как на реальном тесте 226/234, GRID 4/12),
        // такой кадр надёжнее самого temporal-предиктора. Поэтому очень сильный
        // консенсус может один раз пройти более резкий поворот камеры.
        boolean veryStrongConsensus = inliers >= 60 && ratio >= 0.72f && coverage >= 3;
        boolean temporalOk = transformed != null
                && (validateTemporalContinuity(transformed) || veryStrongConsensus);
        boolean geometryOk = transformed != null
                && validateQuad(transformed)
                && temporalOk;
        // Базово требуем распределение inliers минимум по 3 ячейкам.
        // Но если RANSAC дал очень много согласованных точек (например 50+ с ratio > 0.65),
        // разрешаем tracking даже при coverage=2: на однотонном столе признаки физически могут
        // находиться только на краях полотенца/рисунка. Это убирает ложный TRACKING WEAK при
        // 100+ inliers, сохраняя строгую проверку для слабых совпадений.
        boolean spatialOk = coverage >= MIN_INLIER_CELLS
                || (inliers >= 50 && ratio >= 0.65f && coverage >= 2);
        boolean qualityOk = inliers >= MIN_INLIERS
                && ratio >= 0.40f
                && spatialOk;

        result.inliers = inliers;
        result.inlierRatio = ratio;
        result.coverageCells = coverage;
        result.quad = transformed;
        result.valid = geometryOk && qualityOk;
        result.score = inliers * ratio * (0.65 + Math.min(1.0, coverage / 7.0));

        src.release();
        dst.release();
        inlierMask.release();
        h.release();
        return result;
    }

    /**
     * Выполняет KNN matching (k=2) и Lowe ratio test.
     * Возвращает только те descriptor-соответствия, где лучший кандидат заметно лучше второго.
     */
    private List<DMatch> ratioMatches(Mat query, Mat train) {
        List<MatOfDMatch> pairs = new ArrayList<>();
        matcher.knnMatch(query, train, pairs, 2);
        List<DMatch> out = new ArrayList<>();
        for (MatOfDMatch pair : pairs) {
            DMatch[] arr = pair.toArray();
            if (arr.length >= 2 && arr[0].distance < RATIO_TEST * arr[1].distance) {
                out.add(arr[0]);
            }
            pair.release();
        }
        return out;
    }

    /** Автоматически превращает текущий хороший кадр в новый adaptive keyframe. */
    private void refreshAdaptiveReference(Mat gray) {
        if (currentQuad == null) return;

        Mat mask = Mat.zeros(gray.size(), CvType.CV_8UC1);
        MatOfPoint polygon = new MatOfPoint(currentQuad);
        Imgproc.fillConvexPoly(mask, polygon, new Scalar(255), Imgproc.LINE_8, 0);

        MatOfKeyPoint kp = new MatOfKeyPoint();
        Mat desc = new Mat();
        orb.detectAndCompute(gray, mask, kp, desc);

        Rect bounds = boundingRectClamped(currentQuad);
        List<KeyPoint> points = kp.toList();
        boolean good = !desc.empty()
                && points.size() >= MIN_REFRESH_FEATURES
                && bounds != null
                && hasGoodDistribution(points, bounds, 5);

        mask.release();
        polygon.release();

        if (!good) {
            kp.release();
            desc.release();
            return;
        }

        if (referenceKeypoints != null) referenceKeypoints.release();
        if (referenceDescriptors != null) referenceDescriptors.release();
        referenceKeypoints = kp;
        referenceDescriptors = desc;
        referenceQuad = cloneQuad(currentQuad);
        keyframeAge = 0;
    }

    /**
     * Централизованно обрабатывает плохой кадр: увеличивает lostFrames,
     * держит короткий grace-period и формирует понятный статус для HUD.
     */
    private void registerTrackingFailure(String reason) {
        lostFrames++;
        trackingGood = false;
        if (lostFrames <= LOST_GRACE_FRAMES) {
            status = "Трекинг нестабилен · " + reason + " · двигай камеру медленнее";
        } else {
            status = "Поверхность потеряна · верни камеру на зафиксированный участок";
        }
    }

    // -------------------- Visual Anchor / объекты --------------------

    /**
     * Создание объекта / нашего Custom AR Anchor.
     *
     * Шаги:
     * 1) берём центр RAW camera frame — это место экранного прицела;
     * 2) currentPixelToUv() применяет ОБРАТНУЮ homography и переводит пиксель
     *    в постоянные координаты найденной плоскости u/v;
     * 3) создаём CustomARAnchor(u, v);
     * 4) проверяем пересечение с уже существующими объектами;
     * 5) сохраняем Anchor. Его форма появится позже в drawCube() на каждом кадре.
     */
    public synchronized boolean placeAtCenter() {
        if (!planeCaptured || planeToCurrent == null || planeToCurrent.empty()) {
            status = "Сначала зафиксируй поверхность";
            return false;
        }
        if (!planeConfirmed) {
            status = "Слегка сдвинь камеру — нужно подтвердить плоскость RANSAC";
            return false;
        }
        if (!trackingGood) {
            status = "Дождись устойчивого трекинга перед установкой объекта";
            return false;
        }

        Point uv = currentPixelToUv(new Point(frameWidth * 0.5, frameHeight * 0.5));
        if (uv == null || uv.x < 0.04 || uv.x > 0.96 || uv.y < 0.04 || uv.y > 0.96) {
            status = "Прицел вне найденной поверхности";
            return false;
        }

        CustomARAnchor candidate = new CustomARAnchor((float) uv.x, (float) uv.y);
        if (intersectsOther(candidate, -1)) {
            status = "Объект не поставлен: здесь уже занят участок поверхности";
            return false;
        }

        anchors.add(candidate);
        selectedIndex = anchors.size() - 1;
        status = "Объект #" + (selectedIndex + 1) + " закреплён на поверхности";
        return true;
    }

    /** Удаляет выбранный CustomARAnchor и корректирует индекс выделения. */
    public synchronized void deleteSelected() {
        if (!hasSelection()) {
            status = "Нет выбранного объекта";
            return;
        }
        anchors.remove(selectedIndex);
        if (anchors.isEmpty()) selectedIndex = -1;
        else if (selectedIndex >= anchors.size()) selectedIndex = anchors.size() - 1;
        status = "Объект удалён · осталось " + anchors.size();
    }

    /** Выбирает следующий объект по кругу. */
    public synchronized void selectNext() {
        if (anchors.isEmpty()) {
            status = "Объектов пока нет";
            return;
        }
        selectedIndex = (selectedIndex + 1 + anchors.size()) % anchors.size();
        status = "Выбран объект #" + (selectedIndex + 1);
    }

    /** Выбирает предыдущий объект по кругу. */
    public synchronized void selectPrevious() {
        if (anchors.isEmpty()) {
            status = "Объектов пока нет";
            return;
        }
        selectedIndex = (selectedIndex - 1 + anchors.size()) % anchors.size();
        status = "Выбран объект #" + (selectedIndex + 1);
    }

    /** Поворачивает выбранный процедурный объект вокруг его Anchor на deltaDeg градусов. */
    public synchronized void rotateSelected(float deltaDeg) {
        if (!hasSelection()) {
            status = "Нет выбранного объекта";
            return;
        }
        CustomARAnchor a = anchors.get(selectedIndex);
        a.rotationDeg = normalizeDegrees(a.rotationDeg + deltaDeg);
        status = "Объект #" + (selectedIndex + 1) + " · поворот "
                + Math.round(a.rotationDeg) + "°";
    }

    /**
     * Меняет масштаб выбранного объекта. Перед применением проверяет,
     * не начнёт ли объект пересекаться с соседним Anchor-объектом.
     */
    public synchronized void scaleSelected(float factor) {
        if (!hasSelection()) {
            status = "Нет выбранного объекта";
            return;
        }
        CustomARAnchor a = anchors.get(selectedIndex);
        float old = a.scale;
        a.scale = clamp(a.scale * factor, 0.55f, 2.0f);
        if (intersectsOther(a, selectedIndex)) {
            a.scale = old;
            status = "Масштаб отменён: объекты пересеклись бы";
            return;
        }
        status = "Объект #" + (selectedIndex + 1) + " · масштаб "
                + Math.round(a.scale * 100f) + "%";
    }

    /**
     * Перемещает выбранный Anchor в нормализованных координатах плоскости u/v.
     * Движение ограничено границами поверхности и collision-check.
     */
    public synchronized void moveSelected(float du, float dv) {
        if (!hasSelection()) {
            status = "Нет выбранного объекта";
            return;
        }
        CustomARAnchor a = anchors.get(selectedIndex);
        float oldU = a.u;
        float oldV = a.v;
        a.u = clamp(a.u + du, 0.07f, 0.93f);
        a.v = clamp(a.v + dv, 0.07f, 0.93f);

        if (intersectsOther(a, selectedIndex)) {
            a.u = oldU;
            a.v = oldV;
            status = "Перемещение отменено: объекты пересеклись бы";
            return;
        }
        status = "Объект #" + (selectedIndex + 1) + " перемещён";
    }

    public void moveLeft()  { moveSelected(-MOVE_STEP, 0); }
    public void moveRight() { moveSelected( MOVE_STEP, 0); }
    public void moveUp()    { moveSelected(0, -MOVE_STEP); }
    public void moveDown()  { moveSelected(0,  MOVE_STEP); }

    // -------------------- Данные для современного UI --------------------

    public synchronized String getStatus() { return status; }

    /** Возвращает короткое состояние для status-chip: SCANNING/LOCKED/WEAK/LOST. */
    public synchronized String getStateLabel() {
        if (!planeCaptured) return "СКАНИРОВАНИЕ";
        if (!planeConfirmed) return "ПРОВЕРКА ПЛОСКОСТИ";
        if (trackingGood) return "TRACKING LOCKED";
        if (lostFrames <= LOST_GRACE_FRAMES) return "TRACKING WEAK";
        return "SURFACE LOST";
    }

    /** Формирует строку ORB/MATCH/INLIERS/GRID/OBJ для верхнего HUD. */
    public synchronized String getMetrics() {
        if (!planeCaptured) {
            return "ORB  " + previewFeatureCount + "   •   нужно ≥ " + MIN_REFERENCE_FEATURES;
        }
        return "M " + lastGoodMatches
                + "   I " + lastInliers
                + "   GRID " + lastCoverageCells + "/12"
                + "   OBJ " + anchors.size();
    }

    /** Возвращает 0..100 для полосы качества tracking. */
    public synchronized int getQualityPercent() {
        if (!planeCaptured) {
            return Math.min(100, previewFeatureCount * 100 / Math.max(1, MIN_REFERENCE_FEATURES));
        }
        return qualityPercent;
    }

    /** Разрешает установку объекта только при подтверждённой и текущей tracked-плоскости. */
    public synchronized boolean canPlace() {
        return planeConfirmed && trackingGood && planeToCurrent != null && !planeToCurrent.empty();
    }

    public synchronized boolean hasObjects() { return !anchors.isEmpty(); }

    /** Короткая подпись для нижней панели UI: какой AR Anchor сейчас выбран. */
    public synchronized String getSelectedSummary() {
        if (!hasSelection()) return "Объект не выбран";
        return "Объект " + (selectedIndex + 1) + " / " + anchors.size();
    }

    public synchronized boolean isPlaneCaptured() { return planeCaptured; }

    // -------------------- Геометрия --------------------

    /** Строит центральную прямоугольную область, которую пользователь видит как рамку захвата. */
    private Rect makeCentralRoi(int width, int height) {
        // После поворота CameraView эта область остаётся в центре портретного экрана.
        int w = Math.max(140, (int) (width * 0.64));
        int h = Math.max(110, (int) (height * 0.58));
        int x = (width - w) / 2;
        int y = (height - h) / 2;
        return new Rect(x, y, w, h);
    }

    /** Создаёт бинарную OpenCV-mask: белое внутри ROI, чёрное вне ROI. */
    private Mat makeRectMask(Mat gray, Rect roi) {
        Mat mask = Mat.zeros(gray.size(), CvType.CV_8UC1);
        Imgproc.rectangle(mask, roi.tl(), roi.br(), new Scalar(255), -1);
        return mask;
    }

    /** Требуем распределение feature points по многим ячейкам, а не одной кучей. */
    private boolean hasGoodDistribution(List<KeyPoint> points, Rect roi, int requiredCells) {
        if (roi == null || roi.width <= 0 || roi.height <= 0) return false;
        int[] cells = new int[12]; // 4 x 3
        for (KeyPoint kp : points) {
            double nx = (kp.pt.x - roi.x) / roi.width;
            double ny = (kp.pt.y - roi.y) / roi.height;
            if (nx < 0 || nx >= 1 || ny < 0 || ny >= 1) continue;
            int cx = Math.min(3, (int) (nx * 4));
            int cy = Math.min(2, (int) (ny * 3));
            cells[cy * 4 + cx]++;
        }
        int occupied = 0;
        for (int count : cells) if (count >= 2) occupied++;
        return occupied >= requiredCells;
    }

    /**
     * Делит эталонную поверхность на сетку 4x3 и считает, сколько ячеек содержит RANSAC-inliers.
     * Это защищает от ложной homography, построенной по точкам одного маленького объекта.
     */
    private int countInlierCoverage(List<Point> srcPoints, Mat inlierMask, Point[] modelQuad) {
        if (inlierMask == null || inlierMask.empty() || modelQuad == null) return 0;
        Rect b = boundingRect(modelQuad);
        if (b == null || b.width <= 0 || b.height <= 0) return 0;
        boolean[] occupied = new boolean[12];
        int n = Math.min(srcPoints.size(), inlierMask.rows());
        for (int i = 0; i < n; i++) {
            double[] value = inlierMask.get(i, 0);
            if (value == null || value.length == 0 || value[0] == 0) continue;
            Point p = srcPoints.get(i);
            double nx = (p.x - b.x) / b.width;
            double ny = (p.y - b.y) / b.height;
            if (nx < 0 || nx >= 1 || ny < 0 || ny >= 1) continue;
            int cx = Math.min(3, (int) (nx * 4));
            int cy = Math.min(2, (int) (ny * 3));
            occupied[cy * 4 + cx] = true;
        }
        int count = 0;
        for (boolean x : occupied) if (x) count++;
        return count;
    }

    /** Применяет homography H к четырём углам поверхности. */
    private Point[] transformQuad(Point[] quad, Mat h) {
        if (quad == null || h == null || h.empty()) return null;
        MatOfPoint2f src = new MatOfPoint2f(quad);
        MatOfPoint2f dst = new MatOfPoint2f();
        Core.perspectiveTransform(src, dst, h);
        Point[] out = dst.toArray();
        src.release();
        dst.release();
        return out.length == 4 ? out : null;
    }

    /** Проверяет геометрию найденной поверхности: площадь, выпуклость и разумные длины сторон. */
    private boolean validateQuad(Point[] q) {
        if (q == null || q.length != 4) return false;
        for (Point p : q) {
            if (!Double.isFinite(p.x) || !Double.isFinite(p.y)) return false;
            if (p.x < -frameWidth * 0.35 || p.x > frameWidth * 1.35
                    || p.y < -frameHeight * 0.35 || p.y > frameHeight * 1.35) return false;
        }

        MatOfPoint contour = new MatOfPoint(q);
        double area = Math.abs(Imgproc.contourArea(contour));
        boolean convex = Imgproc.isContourConvex(contour);
        contour.release();
        double frameArea = (double) frameWidth * frameHeight;
        if (!convex || area < frameArea * 0.012 || area > frameArea * 1.12) return false;

        double minSide = Double.MAX_VALUE;
        double maxSide = 0;
        for (int i = 0; i < 4; i++) {
            double d = distance(q[i], q[(i + 1) % 4]);
            minSide = Math.min(minSide, d);
            maxSide = Math.max(maxSide, d);
        }
        return minSide > 16 && maxSide / Math.max(1.0, minSide) < 13.0;
    }

    /** Не даём одной ошибочной homography телепортировать поверхность через экран. */
    private boolean validateTemporalContinuity(Point[] q) {
        if (currentQuad == null || lostFrames > 1) return true;
        double oldArea = quadArea(currentQuad);
        double newArea = quadArea(q);
        if (oldArea <= 1 || newArea <= 1) return false;
        double ratio = newArea / oldArea;
        if (ratio < 0.42 || ratio > 2.45) return false;

        Point a = quadCenter(currentQuad);
        Point b = quadCenter(q);
        double jump = distance(a, b);
        double diagonal = Math.sqrt((double) frameWidth * frameWidth
                + (double) frameHeight * frameHeight);
        return jump < diagonal * 0.31;
    }

    /** Сглаживает четыре угла между кадрами, уменьшая визуальное дрожание сетки. */
    private Point[] smoothQuad(Point[] oldQ, Point[] newQ, double alpha) {
        if (oldQ == null || oldQ.length != 4) return cloneQuad(newQ);
        Point[] out = new Point[4];
        for (int i = 0; i < 4; i++) {
            out[i] = new Point(
                    oldQ[i].x * (1.0 - alpha) + newQ[i].x * alpha,
                    oldQ[i].y * (1.0 - alpha) + newQ[i].y * alpha);
        }
        return out;
    }

    /**
     * Строит матрицу PLANE(u/v) -> CURRENT FRAME.
     * Именно эта матрица нужна для проекции CustomARAnchor в текущий кадр.
     */
    private void updatePlaneHomography() {
        if (currentQuad == null) return;
        MatOfPoint2f src = new MatOfPoint2f(
                new Point(0, 0),
                new Point(PLANE_SIZE, 0),
                new Point(PLANE_SIZE, PLANE_SIZE),
                new Point(0, PLANE_SIZE));
        MatOfPoint2f dst = new MatOfPoint2f(currentQuad);
        Mat h = Imgproc.getPerspectiveTransform(src, dst);
        src.release();
        dst.release();
        if (planeToCurrent != null) planeToCurrent.release();
        planeToCurrent = h;
    }

    /** Переводит постоянные координаты Anchor u/v в пиксель текущего camera frame. */
    private Point projectUv(float u, float v) {
        if (planeToCurrent == null || planeToCurrent.empty()) return null;
        MatOfPoint2f src = new MatOfPoint2f(new Point(u * PLANE_SIZE, v * PLANE_SIZE));
        MatOfPoint2f dst = new MatOfPoint2f();
        Core.perspectiveTransform(src, dst, planeToCurrent);
        Point[] arr = dst.toArray();
        src.release();
        dst.release();
        return arr.length == 1 ? arr[0] : null;
    }

    /**
     * Обратное преобразование: пиксель текущего кадра -> координаты u/v найденной плоскости.
     * Используется при создании и перемещении CustomARAnchor.
     */
    private Point currentPixelToUv(Point pixel) {
        if (planeToCurrent == null || planeToCurrent.empty()) return null;
        Mat inverse = planeToCurrent.inv();
        if (inverse.empty()) return null;
        MatOfPoint2f src = new MatOfPoint2f(pixel);
        MatOfPoint2f dst = new MatOfPoint2f();
        Core.perspectiveTransform(src, dst, inverse);
        Point[] arr = dst.toArray();
        src.release();
        dst.release();
        inverse.release();
        if (arr.length != 1) return null;
        return new Point(arr[0].x / PLANE_SIZE, arr[0].y / PLANE_SIZE);
    }

    // -------------------- Отрисовка --------------------

    /** Рисует рамку захвата, ORB preview-points и подсказку до фиксации поверхности. */
    private void drawSearchGuide(Mat rgba) {
        if (referenceRoi == null) return;
        boolean ready = previewFeatureCount >= MIN_REFERENCE_FEATURES;
        Scalar color = ready
                ? new Scalar(40, 232, 176, 255)
                : new Scalar(255, 183, 77, 255);

        // Небольшие точки показывают, ЧТО ИМЕННО ORB видит на поверхности.
        for (Point p : previewPoints) {
            Imgproc.circle(rgba, p, 2, color, -1, Imgproc.LINE_AA, 0);
        }

        // Вместо дешёвой рамки — четыре AR-corner brackets.
        drawCornerBrackets(rgba, referenceRoi, color);
        drawCenterReticle(rgba);
    }

    /** Рисует полупрозрачную сетку и границы текущей tracked-плоскости. */
    private void drawTrackedPlane(Mat rgba) {
        if (currentQuad == null) return;
        Scalar border = trackingGood
                ? new Scalar(44, 231, 183, 255)
                : new Scalar(255, 190, 70, 255);

        MatOfPoint poly = new MatOfPoint(currentQuad);

        // Полупрозрачная заливка: пользователь сразу видит площадь найденной поверхности.
        Mat overlay = rgba.clone();
        Imgproc.fillConvexPoly(overlay, poly,
                new Scalar(25, 205, 165, 255), Imgproc.LINE_AA, 0);
        Core.addWeighted(overlay, 0.15, rgba, 0.85, 0.0, rgba);
        overlay.release();

        List<MatOfPoint> list = new ArrayList<>();
        list.add(poly);
        Imgproc.polylines(rgba, list, true, border, 4, Imgproc.LINE_AA, 0);

        // Более плотная перспективная сетка выглядит как реальный AR plane visualization.
        for (int i = 1; i <= 5; i++) {
            float t = i / 6.0f;
            Point a = projectUv(t, 0f);
            Point b = projectUv(t, 1f);
            Point c = projectUv(0f, t);
            Point d = projectUv(1f, t);
            int thickness = i == 3 ? 2 : 1;
            if (a != null && b != null) Imgproc.line(rgba, a, b, border, thickness, Imgproc.LINE_AA, 0);
            if (c != null && d != null) Imgproc.line(rgba, c, d, border, thickness, Imgproc.LINE_AA, 0);
        }

        for (Point p : currentQuad) {
            Imgproc.circle(rgba, p, 7, border, -1, Imgproc.LINE_AA, 0);
            Imgproc.circle(rgba, p, 11, border, 2, Imgproc.LINE_AA, 0);
        }
        poly.release();
    }

    /** Рисует центральный прицел; его центр используется placeAtCenter(). */
    private void drawCenterReticle(Mat rgba) {
        Point c = new Point(frameWidth * 0.5, frameHeight * 0.5);
        Scalar color = canPlace()
                ? new Scalar(55, 240, 188, 255)
                : new Scalar(245, 247, 250, 255);
        Imgproc.circle(rgba, c, 16, color, 2, Imgproc.LINE_AA, 0);
        Imgproc.circle(rgba, c, 3, color, -1, Imgproc.LINE_AA, 0);
        Imgproc.line(rgba, new Point(c.x - 26, c.y), new Point(c.x - 9, c.y), color, 2, Imgproc.LINE_AA, 0);
        Imgproc.line(rgba, new Point(c.x + 9, c.y), new Point(c.x + 26, c.y), color, 2, Imgproc.LINE_AA, 0);
        Imgproc.line(rgba, new Point(c.x, c.y - 26), new Point(c.x, c.y - 9), color, 2, Imgproc.LINE_AA, 0);
        Imgproc.line(rgba, new Point(c.x, c.y + 9), new Point(c.x, c.y + 26), color, 2, Imgproc.LINE_AA, 0);
    }

    /** Рисует четыре L-образных уголка рамки без закрытия центральной части изображения. */
    private void drawCornerBrackets(Mat rgba, Rect r, Scalar color) {
        int l = Math.max(18, Math.min(r.width, r.height) / 8);
        int x1 = r.x, y1 = r.y, x2 = r.x + r.width, y2 = r.y + r.height;
        int t = 4;
        Imgproc.line(rgba, new Point(x1, y1), new Point(x1 + l, y1), color, t, Imgproc.LINE_AA, 0);
        Imgproc.line(rgba, new Point(x1, y1), new Point(x1, y1 + l), color, t, Imgproc.LINE_AA, 0);
        Imgproc.line(rgba, new Point(x2, y1), new Point(x2 - l, y1), color, t, Imgproc.LINE_AA, 0);
        Imgproc.line(rgba, new Point(x2, y1), new Point(x2, y1 + l), color, t, Imgproc.LINE_AA, 0);
        Imgproc.line(rgba, new Point(x1, y2), new Point(x1 + l, y2), color, t, Imgproc.LINE_AA, 0);
        Imgproc.line(rgba, new Point(x1, y2), new Point(x1, y2 - l), color, t, Imgproc.LINE_AA, 0);
        Imgproc.line(rgba, new Point(x2, y2), new Point(x2 - l, y2), color, t, Imgproc.LINE_AA, 0);
        Imgproc.line(rgba, new Point(x2, y2), new Point(x2, y2 - l), color, t, Imgproc.LINE_AA, 0);
    }

    /** Проходит по всем CustomARAnchor и рисует соответствующие виртуальные объекты. */
    private void drawAnchors(Mat rgba) {
        for (int i = 0; i < anchors.size(); i++) {
            drawCube(rgba, anchors.get(i), i == selectedIndex);
        }
    }

    /**
     * Здесь СОЗДАЁТСЯ ФОРМА объекта. Никакого .obj/.fbx/.glb файла нет.
     * Мы процедурно строим 2.5D-куб:
     * 1) вокруг Anchor(u,v) создаём квадрат основания в координатах плоскости;
     * 2) поворачиваем его на rotationDeg;
     * 3) projectUv() через homography переводит 4 точки основания в пиксели;
     * 4) из размера основания вычисляем высоту и строим 4 верхние вершины;
     * 5) fillFace() закрашивает грани, drawPoly() рисует рёбра.
     *
     * Чтобы сделать другую форму, менять нужно в первую очередь этот метод и
     * массив local. Например, 3 вершины дадут треугольное основание, 6 — шестигранник.
     */
    private void drawCube(Mat rgba, CustomARAnchor a, boolean selected) {
        double angle = Math.toRadians(a.rotationDeg);
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        float s = OBJECT_HALF_SIZE_UV * a.scale;

        // 4 вершины квадратного основания относительно центра Anchor.
        float[][] local = new float[][] {{-s,-s},{s,-s},{s,s},{-s,s}};
        Point[] base = new Point[4];
        for (int i = 0; i < 4; i++) {
            double dx = local[i][0] * cos - local[i][1] * sin;
            double dy = local[i][0] * sin + local[i][1] * cos;
            base[i] = projectUv((float)(a.u + dx), (float)(a.v + dy));
            if (base[i] == null) return;
        }

        double basePx = (distance(base[0], base[1]) + distance(base[1], base[2])) * 0.5;
        double height = Math.max(20.0, basePx * OBJECT_HEIGHT_RATIO);
        Point extrusion = screenUpVector(height);
        Point[] top = new Point[4];
        for (int i = 0; i < 4; i++) {
            top[i] = new Point(base[i].x + extrusion.x, base[i].y + extrusion.y);
        }

        Scalar edge = selected
                ? new Scalar(255, 190, 70, 255)
                : new Scalar(91, 210, 255, 255);
        Scalar topColor = selected
                ? new Scalar(255, 205, 105, 255)
                : new Scalar(110, 226, 255, 255);
        Scalar sideA = selected
                ? new Scalar(224, 148, 40, 255)
                : new Scalar(42, 151, 205, 255);
        Scalar sideB = selected
                ? new Scalar(190, 114, 30, 255)
                : new Scalar(27, 111, 170, 255);

        fillFace(rgba, new Point[]{base[0], base[1], top[1], top[0]}, sideA);
        fillFace(rgba, new Point[]{base[1], base[2], top[2], top[1]}, sideB);
        fillFace(rgba, top, topColor);

        drawPoly(rgba, base, edge, selected ? 4 : 3);
        drawPoly(rgba, top, edge, selected ? 4 : 3);
        for (int i = 0; i < 4; i++) {
            Imgproc.line(rgba, base[i], top[i], edge, selected ? 4 : 3, Imgproc.LINE_AA, 0);
        }

        if (selected) {
            Point c = projectUv(a.u, a.v);
            if (c != null) {
                Imgproc.circle(rgba, c, (int)Math.max(18, basePx * 0.72),
                        new Scalar(255,255,255,255), 2, Imgproc.LINE_AA, 0);
            }
        }
    }

    /** Возвращает вектор «вверх экрана» с учётом ориентации camera sensor. */
    private Point screenUpVector(double length) {
        // CameraView поворачивается целиком. Поэтому «вверх экрана» в raw frame
        // зависит от rotation view.
        if (displayRotationDegrees == 90) return new Point(-length, 0);
        if (displayRotationDegrees == 270) return new Point(length, 0);
        if (displayRotationDegrees == 180) return new Point(0, length);
        return new Point(0, -length);
    }

    /** Заполняет одну грань процедурного 2.5D-куба цветом. */
    private void fillFace(Mat rgba, Point[] points, Scalar color) {
        MatOfPoint poly = new MatOfPoint(points);
        Imgproc.fillConvexPoly(rgba, poly, color, Imgproc.LINE_AA, 0);
        poly.release();
    }

    /** Рисует замкнутый контур многоугольника — используется для граней и выделения. */
    private void drawPoly(Mat rgba, Point[] points, Scalar color, int thickness) {
        MatOfPoint poly = new MatOfPoint(points);
        List<MatOfPoint> list = new ArrayList<>();
        list.add(poly);
        Imgproc.polylines(rgba, list, true, color, thickness, Imgproc.LINE_AA, 0);
        poly.release();
    }

    // -------------------- Collision / helpers --------------------

    /**
     * Реализует дополнительное условие лабораторной «запрет пересечения объектов».
     * Сравнивает расстояния Anchor-ов в координатах поверхности с их collision-radius.
     */
    private boolean intersectsOther(CustomARAnchor candidate, int ignoreIndex) {
        double candidateRadius = OBJECT_COLLISION_RADIUS_UV * candidate.scale;
        for (int i = 0; i < anchors.size(); i++) {
            if (i == ignoreIndex) continue;
            CustomARAnchor other = anchors.get(i);
            double otherRadius = OBJECT_COLLISION_RADIUS_UV * other.scale;
            double du = candidate.u - other.u;
            double dv = candidate.v - other.v;
            if (Math.sqrt(du * du + dv * dv) < candidateRadius + otherRadius) return true;
        }
        return false;
    }

    /** Проверяет, что selectedIndex действительно указывает на существующий объект. */
    private boolean hasSelection() {
        return selectedIndex >= 0 && selectedIndex < anchors.size();
    }

    /** Превращает RANSAC-метрики в понятный пользователю процент качества 0..100. */
    private int calculateQuality(MatchResult r) {
        double inlierStrength = Math.min(1.0, r.inliers / 26.0);
        double coverageStrength = Math.min(1.0, r.coverageCells / 7.0);
        double q = 100.0 * (0.48 * r.inlierRatio
                + 0.30 * inlierStrength
                + 0.22 * coverageStrength);
        return (int) clampDouble(q, 0, 100);
    }

    /** Проверяет, что большая часть найденной поверхности всё ещё находится около camera frame. */
    private boolean isQuadMostlyVisible(Point[] q) {
        if (q == null) return false;
        int inside = 0;
        for (Point p : q) {
            if (p.x >= 0 && p.x <= frameWidth && p.y >= 0 && p.y <= frameHeight) inside++;
        }
        return inside >= 3;
    }

    /** Возвращает bounding box поверхности, безопасно ограниченный размерами кадра. */
    private Rect boundingRectClamped(Point[] q) {
        Rect r = boundingRect(q);
        if (r == null) return null;
        int x1 = Math.max(0, r.x);
        int y1 = Math.max(0, r.y);
        int x2 = Math.min(frameWidth, r.x + r.width);
        int y2 = Math.min(frameHeight, r.y + r.height);
        if (x2 <= x1 || y2 <= y1) return null;
        return new Rect(x1, y1, x2 - x1, y2 - y1);
    }

    /** Вычисляет обычный bounding box четырёх точек без ограничения кадром. */
    private Rect boundingRect(Point[] q) {
        if (q == null || q.length == 0) return null;
        double minX = q[0].x, maxX = q[0].x, minY = q[0].y, maxY = q[0].y;
        for (Point p : q) {
            minX = Math.min(minX, p.x); maxX = Math.max(maxX, p.x);
            minY = Math.min(minY, p.y); maxY = Math.max(maxY, p.y);
        }
        return new Rect((int)Math.floor(minX), (int)Math.floor(minY),
                Math.max(1, (int)Math.ceil(maxX - minX)),
                Math.max(1, (int)Math.ceil(maxY - minY)));
    }

    /** Конвертирует Rect в массив из четырёх углов в согласованном порядке. */
    private Point[] rectToQuad(Rect r) {
        return new Point[]{
                new Point(r.x, r.y),
                new Point(r.x + r.width, r.y),
                new Point(r.x + r.width, r.y + r.height),
                new Point(r.x, r.y + r.height)
        };
    }

    /** Создаёт независимую копию keypoints для хранения origin/adaptive reference. */
    private MatOfKeyPoint copyKeypoints(MatOfKeyPoint src) {
        MatOfKeyPoint dst = new MatOfKeyPoint();
        src.copyTo(dst);
        return dst;
    }

    /** Считает площадь четырёхугольника формулой «шнуровки». */
    private double quadArea(Point[] q) {
        MatOfPoint contour = new MatOfPoint(q);
        double area = Math.abs(Imgproc.contourArea(contour));
        contour.release();
        return area;
    }

    /** Возвращает среднюю точку четырёх углов поверхности. */
    private Point quadCenter(Point[] q) {
        double x = 0, y = 0;
        for (Point p : q) { x += p.x; y += p.y; }
        return new Point(x / q.length, y / q.length);
    }

    /** Освобождает native OpenCV Mat/KeyPoint ресурсы reference-кадров. */
    private void releaseReference() {
        if (referenceKeypoints != null) referenceKeypoints.release();
        if (referenceDescriptors != null) referenceDescriptors.release();
        if (originKeypoints != null) originKeypoints.release();
        if (originDescriptors != null) originDescriptors.release();
        if (planeToCurrent != null) planeToCurrent.release();
        referenceKeypoints = new MatOfKeyPoint();
        referenceDescriptors = new Mat();
        originKeypoints = new MatOfKeyPoint();
        originDescriptors = new Mat();
        planeToCurrent = new Mat();
        referenceQuad = null;
        originQuad = null;
        currentQuad = null;
    }

    /** Глубоко копирует массив Point[], чтобы keyframe-геометрия не менялась по ссылке. */
    private static Point[] cloneQuad(Point[] q) {
        if (q == null) return null;
        Point[] out = new Point[q.length];
        for (int i = 0; i < q.length; i++) out[i] = new Point(q[i].x, q[i].y);
        return out;
    }

    /** Евклидово расстояние между двумя 2D-точками. */
    private static double distance(Point a, Point b) {
        double dx = a.x - b.x, dy = a.y - b.y;
        return Math.sqrt(dx * dx + dy * dy);
    }

    /** Ограничивает float диапазоном [min, max]. */
    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    /** Ограничивает double диапазоном [min, max]. */
    private static double clampDouble(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    /** Нормализует угол в диапазон 0..360 градусов. */
    private static float normalizeDegrees(float deg) {
        float d = deg % 360f;
        return d < 0 ? d + 360f : d;
    }

    private static final class MatchResult {
        boolean valid = false;
        int matches = 0;
        int inliers = 0;
        int coverageCells = 0;
        float inlierRatio = 0f;
        double score = 0;
        Point[] quad = null;
    }
}
