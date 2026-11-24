package no.realitylab.arface

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.util.AttributeSet
import android.util.SparseArray
import android.view.View
import com.huawei.hms.mlsdk.common.LensEngine
import com.huawei.hms.mlsdk.face.MLFace
import com.huawei.hms.mlsdk.face.MLFaceShape
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min

class FaceOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    data class FaceSnapshot(
        val border: RectF,
        val shapes: Map<Int, List<PointF>>
    )

    private var faces: List<FaceSnapshot> = emptyList()

    private var effect: String = FaceEffectActivity.EFFECT_GLASSES
    private var effectVisible = true

    private var cameraWidth = 720
    private var cameraHeight = 1280
    private var lensType = LensEngine.FRONT_LENS

    var glassesStyle: Int = 0
        private set

    private var quizText: String = "What animal are you?"

    private val starBitmap: Bitmap =
        BitmapFactory.decodeResource(resources, R.drawable.star_eye)

    private val mustacheBitmap: Bitmap =
        BitmapFactory.decodeResource(resources, R.drawable.mustache)

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(3f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textAlign = Paint.Align.CENTER
        textSize = dp(18f)
        isFakeBoldText = true
    }

    fun setEffect(effect: String) {
        this.effect = effect
        invalidate()
    }

    fun setEffectVisible(visible: Boolean) {
        effectVisible = visible
        invalidate()
    }

    fun nextGlassesStyle() {
        glassesStyle = (glassesStyle + 1) % 2
        invalidate()
    }

    fun setQuizText(text: String) {
        quizText = text
        postInvalidate()
    }

    fun setCameraInfo(
        width: Int,
        height: Int,
        lensType: Int
    ) {
        cameraWidth = max(1, width)
        cameraHeight = max(1, height)
        this.lensType = lensType

        postInvalidate()
    }

    fun clearFaces() {
        faces = emptyList()
        postInvalidate()
    }

    fun setFaceResults(items: SparseArray<MLFace>) {
        val snapshots = ArrayList<FaceSnapshot>(items.size())

        for (i in 0 until items.size()) {
            val face = items.valueAt(i)

            val shapeMap =
                HashMap<Int, List<PointF>>()

            for (shape in face.faceShapeList) {
                shapeMap[shape.faceShapeType] =
                    shape.points.map {
                        PointF(it.x, it.y)
                    }
            }

            val border = face.border

            snapshots.add(
                FaceSnapshot(
                    RectF(
                        border.left.toFloat(),
                        border.top.toFloat(),
                        border.right.toFloat(),
                        border.bottom.toFloat()
                    ),
                    shapeMap
                )
            )
        }

        faces = snapshots
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (!effectVisible) {
            return
        }

        for (face in faces) {
            when (effect) {
                FaceEffectActivity.EFFECT_MAKEUP ->
                    drawMakeup(canvas, face)

                FaceEffectActivity.EFFECT_GLASSES ->
                    drawGlasses(canvas, face)

                FaceEffectActivity.EFFECT_QUIZ ->
                    drawQuiz(canvas, face)

                FaceEffectActivity.EFFECT_LANDMARKS ->
                    drawLandmarks(canvas, face)
            }
        }
    }

    private fun drawMakeup(
        canvas: Canvas,
        face: FaceSnapshot
    ) {
        val leftEye =
            translatedShape(
                face,
                MLFaceShape.TYPE_LEFT_EYE
            )

        val rightEye =
            translatedShape(
                face,
                MLFaceShape.TYPE_RIGHT_EYE
            )

        val upperLipTop =
            translatedShape(
                face,
                MLFaceShape.TYPE_TOP_OF_UPPER_LIP
            )

        val upperLipBottom =
            translatedShape(
                face,
                MLFaceShape.TYPE_BOTTOM_OF_UPPER_LIP
            )

        val lowerLipTop =
            translatedShape(
                face,
                MLFaceShape.TYPE_TOP_OF_LOWER_LIP
            )

        val lowerLipBottom =
            translatedShape(
                face,
                MLFaceShape.TYPE_BOTTOM_OF_LOWER_LIP
            )

        fillPaint.color =
            Color.argb(
                85,
                105,
                48,
                160
            )

        drawClosedShape(
            canvas,
            leftEye,
            fillPaint
        )

        drawClosedShape(
            canvas,
            rightEye,
            fillPaint
        )

        strokePaint.color =
            Color.argb(
                210,
                35,
                15,
                45
            )

        strokePaint.strokeWidth =
            dp(3f)

        drawPolyline(
            canvas,
            leftEye,
            true,
            strokePaint
        )

        drawPolyline(
            canvas,
            rightEye,
            true,
            strokePaint
        )

        strokePaint.color =
            Color.argb(
                220,
                190,
                35,
                75
            )

        strokePaint.strokeWidth =
            dp(5f)

        listOf(
            upperLipTop,
            upperLipBottom,
            lowerLipTop,
            lowerLipBottom
        ).forEach {

            drawPolyline(
                canvas,
                it,
                false,
                strokePaint
            )
        }

        val rect =
            translatedRect(
                face.border
            )

        val radius =
            rect.width() *
                    0.085f

        fillPaint.color =
            Color.argb(
                70,
                245,
                70,
                105
            )

        canvas.drawCircle(
            rect.left +
                    rect.width() *
                    0.27f,
            rect.top +
                    rect.height() *
                    0.61f,
            radius,
            fillPaint
        )

        canvas.drawCircle(
            rect.right -
                    rect.width() *
                    0.27f,
            rect.top +
                    rect.height() *
                    0.61f,
            radius,
            fillPaint
        )
    }

    private fun drawGlasses(
        canvas: Canvas,
        face: FaceSnapshot
    ) {
        val leftPoints =
            translatedShape(
                face,
                MLFaceShape.TYPE_LEFT_EYE
            )

        val rightPoints =
            translatedShape(
                face,
                MLFaceShape.TYPE_RIGHT_EYE
            )

        val left =
            bounds(leftPoints)
                ?: return

        val right =
            bounds(rightPoints)
                ?: return

        val faceRect =
            translatedRect(
                face.border
            )

        val frameHeight =
            max(
                left.height(),
                right.height()
            ) * 2.5f

        val frameWidth =
            max(
                left.width(),
                right.width()
            ) * 1.8f

        val leftCenterX =
            left.centerX()

        val rightCenterX =
            right.centerX()

        val centerY =
            (
                    left.centerY() +
                            right.centerY()
                    ) / 2f

        val angle =
            Math.toDegrees(
                atan2(
                    (
                            right.centerY() -
                                    left.centerY()
                            ).toDouble(),

                    (
                            rightCenterX -
                                    leftCenterX
                            ).toDouble()
                )
            ).toFloat()

        canvas.save()

        canvas.rotate(
            angle,
            (
                    leftCenterX +
                            rightCenterX
                    ) / 2f,
            centerY
        )

        val frameColor =
            if (glassesStyle == 0) {
                Color.rgb(
                    20,
                    20,
                    24
                )
            } else {
                Color.rgb(
                    240,
                    195,
                    35
                )
            }

        val lensColor =
            if (glassesStyle == 0) {
                Color.argb(
                    120,
                    25,
                    35,
                    55
                )
            } else {
                Color.argb(
                    95,
                    115,
                    80,
                    15
                )
            }

        val leftFrame =
            RectF(
                leftCenterX -
                        frameWidth / 2f,

                centerY -
                        frameHeight / 2f,

                leftCenterX +
                        frameWidth / 2f,

                centerY +
                        frameHeight / 2f
            )

        val rightFrame =
            RectF(
                rightCenterX -
                        frameWidth / 2f,

                centerY -
                        frameHeight / 2f,

                rightCenterX +
                        frameWidth / 2f,

                centerY +
                        frameHeight / 2f
            )

        fillPaint.color =
            lensColor

        canvas.drawRoundRect(
            leftFrame,
            frameHeight *
                    0.28f,
            frameHeight *
                    0.28f,
            fillPaint
        )

        canvas.drawRoundRect(
            rightFrame,
            frameHeight *
                    0.28f,
            frameHeight *
                    0.28f,
            fillPaint
        )

        strokePaint.color =
            frameColor

        strokePaint.strokeWidth =
            max(
                dp(4f),
                faceRect.width() *
                        0.012f
            )

        canvas.drawRoundRect(
            leftFrame,
            frameHeight *
                    0.28f,
            frameHeight *
                    0.28f,
            strokePaint
        )

        canvas.drawRoundRect(
            rightFrame,
            frameHeight *
                    0.28f,
            frameHeight *
                    0.28f,
            strokePaint
        )

        canvas.drawLine(
            leftFrame.right,
            centerY,
            rightFrame.left,
            centerY,
            strokePaint
        )

        canvas.drawLine(
            leftFrame.left,
            centerY,
            leftFrame.left -
                    faceRect.width() *
                    0.12f,
            centerY -
                    frameHeight *
                    0.08f,
            strokePaint
        )

        canvas.drawLine(
            rightFrame.right,
            centerY,
            rightFrame.right +
                    faceRect.width() *
                    0.12f,
            centerY -
                    frameHeight *
                    0.08f,
            strokePaint
        )

        canvas.restore()
    }

    private fun drawQuiz(
        canvas: Canvas,
        face: FaceSnapshot
    ) {
        val rect =
            translatedRect(
                face.border
            )

        val cardWidth =
            min(
                width *
                        0.70f,
                rect.width() *
                        1.15f
            )

        val cardHeight =
            dp(76f)

        val centerX =
            rect.centerX()

        var bottom =
            rect.top -
                    dp(18f)

        if (
            bottom <
            cardHeight +
            dp(8f)
        ) {
            bottom =
                rect.top +
                        cardHeight
        }

        val card =
            RectF(
                centerX -
                        cardWidth / 2f,

                bottom -
                        cardHeight,

                centerX +
                        cardWidth / 2f,

                bottom
            )

        fillPaint.color =
            Color.argb(
                235,
                255,
                255,
                255
            )

        canvas.drawRoundRect(
            card,
            dp(16f),
            dp(16f),
            fillPaint
        )

        strokePaint.color =
            Color.argb(
                230,
                25,
                25,
                25
            )

        strokePaint.strokeWidth =
            dp(2f)

        canvas.drawRoundRect(
            card,
            dp(16f),
            dp(16f),
            strokePaint
        )

        textPaint.textSize =
            min(
                dp(22f),
                cardHeight *
                        0.34f
            )

        canvas.drawText(
            quizText,
            card.centerX(),
            card.centerY() -
                    (
                            textPaint.ascent() +
                                    textPaint.descent()
                            ) / 2f,
            textPaint
        )
    }

    private fun drawLandmarks(
        canvas: Canvas,
        face: FaceSnapshot
    ) {
        val trackedTypes =
            listOf(
                MLFaceShape.TYPE_FACE,
                MLFaceShape.TYPE_LEFT_EYE,
                MLFaceShape.TYPE_RIGHT_EYE,

                MLFaceShape.TYPE_TOP_OF_LEFT_EYEBROW,
                MLFaceShape.TYPE_BOTTOM_OF_LEFT_EYEBROW,

                MLFaceShape.TYPE_TOP_OF_RIGHT_EYEBROW,
                MLFaceShape.TYPE_BOTTOM_OF_RIGHT_EYEBROW,

                MLFaceShape.TYPE_TOP_OF_UPPER_LIP,
                MLFaceShape.TYPE_BOTTOM_OF_UPPER_LIP,

                MLFaceShape.TYPE_TOP_OF_LOWER_LIP,
                MLFaceShape.TYPE_BOTTOM_OF_LOWER_LIP,

                MLFaceShape.TYPE_BRIDGE_OF_NOSE,
                MLFaceShape.TYPE_BOTTOM_OF_NOSE
            )

        fillPaint.color =
            Color.argb(
                230,
                0,
                230,
                255
            )

        val pointRadius =
            dp(2.5f)

        for (type in trackedTypes) {
            translatedShape(
                face,
                type
            ).forEach { point ->

                canvas.drawCircle(
                    point.x,
                    point.y,
                    pointRadius,
                    fillPaint
                )
            }
        }

        val leftEye =
            centerOf(
                translatedShape(
                    face,
                    MLFaceShape.TYPE_LEFT_EYE
                )
            )

        val rightEye =
            centerOf(
                translatedShape(
                    face,
                    MLFaceShape.TYPE_RIGHT_EYE
                )
            )

        val nose =
            centerOf(
                translatedShape(
                    face,
                    MLFaceShape.TYPE_BOTTOM_OF_NOSE
                )
            )

        val upperLip =
            centerOf(
                translatedShape(
                    face,
                    MLFaceShape.TYPE_TOP_OF_UPPER_LIP
                )
            )

        val faceRect =
            translatedRect(
                face.border
            )

        val starSize =
            faceRect.width() *
                    0.18f

        leftEye?.let {
            drawBitmapCentered(
                canvas,
                starBitmap,
                it,
                starSize,
                starSize
            )
        }

        rightEye?.let {
            drawBitmapCentered(
                canvas,
                starBitmap,
                it,
                starSize,
                starSize
            )
        }

        if (
            nose != null &&
            upperLip != null
        ) {

            val moustacheCenter =
                PointF(
                    (
                            nose.x +
                                    upperLip.x
                            ) / 2f,

                    nose.y +
                            (
                                    upperLip.y -
                                            nose.y
                                    ) * 0.75f
                )

            val moustacheWidth =
                faceRect.width() *
                        0.34f

            val moustacheHeight =
                moustacheWidth *
                        mustacheBitmap.height /
                        mustacheBitmap.width.toFloat()

            drawBitmapCentered(
                canvas,
                mustacheBitmap,
                moustacheCenter,
                moustacheWidth,
                moustacheHeight
            )
        }
    }

    private fun translatedShape(
        face: FaceSnapshot,
        type: Int
    ): List<PointF> {

        return face
            .shapes[type]
            .orEmpty()
            .map { point ->

                PointF(
                    tx(point.x),
                    ty(point.y)
                )
            }
    }

    private fun translatedRect(
        rect: RectF
    ): RectF {

        val x1 =
            tx(rect.left)

        val x2 =
            tx(rect.right)

        return RectF(
            min(x1, x2),
            ty(rect.top),
            max(x1, x2),
            ty(rect.bottom)
        )
    }

    private fun tx(x: Float): Float {
        val scaled =
            x *
                    width.toFloat() /
                    cameraWidth.toFloat()

        return if (
            lensType ==
            LensEngine.FRONT_LENS
        ) {
            width -
                    scaled
        } else {
            scaled
        }
    }

    private fun ty(y: Float): Float {
        return y *
                height.toFloat() /
                cameraHeight.toFloat()
    }

    private fun drawPolyline(
        canvas: Canvas,
        points: List<PointF>,
        close: Boolean,
        paint: Paint
    ) {
        if (points.size < 2) {
            return
        }

        val path =
            Path()

        path.moveTo(
            points[0].x,
            points[0].y
        )

        for (
        i in 1
                until
                points.size
        ) {
            path.lineTo(
                points[i].x,
                points[i].y
            )
        }

        if (close) {
            path.close()
        }

        canvas.drawPath(
            path,
            paint
        )
    }

    private fun drawClosedShape(
        canvas: Canvas,
        points: List<PointF>,
        paint: Paint
    ) {
        if (points.size < 3) {
            return
        }

        val path =
            Path()

        path.moveTo(
            points[0].x,
            points[0].y
        )

        for (
        i in 1
                until
                points.size
        ) {
            path.lineTo(
                points[i].x,
                points[i].y
            )
        }

        path.close()

        canvas.drawPath(
            path,
            paint
        )
    }

    private fun bounds(
        points: List<PointF>
    ): RectF? {

        if (points.isEmpty()) {
            return null
        }

        var minX =
            points[0].x

        var maxX =
            points[0].x

        var minY =
            points[0].y

        var maxY =
            points[0].y

        for (point in points) {
            minX =
                min(
                    minX,
                    point.x
                )

            maxX =
                max(
                    maxX,
                    point.x
                )

            minY =
                min(
                    minY,
                    point.y
                )

            maxY =
                max(
                    maxY,
                    point.y
                )
        }

        return RectF(
            minX,
            minY,
            maxX,
            maxY
        )
    }

    private fun centerOf(
        points: List<PointF>
    ): PointF? {

        if (points.isEmpty()) {
            return null
        }

        var x = 0f
        var y = 0f

        points.forEach {
            x += it.x
            y += it.y
        }

        return PointF(
            x / points.size,
            y / points.size
        )
    }

    private fun drawBitmapCentered(
        canvas: Canvas,
        bitmap: Bitmap,
        center: PointF,
        width: Float,
        height: Float
    ) {
        val destination =
            RectF(
                center.x -
                        width / 2f,

                center.y -
                        height / 2f,

                center.x +
                        width / 2f,

                center.y +
                        height / 2f
            )

        canvas.drawBitmap(
            bitmap,
            null,
            destination,
            null
        )
    }

    private fun dp(
        value: Float
    ): Float {

        return value *
                resources
                    .displayMetrics
                    .density
    }
}