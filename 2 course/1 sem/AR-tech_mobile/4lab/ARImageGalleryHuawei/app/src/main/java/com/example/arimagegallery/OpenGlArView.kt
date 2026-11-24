package com.example.arimagegallery

import android.content.Context
import android.graphics.PixelFormat
import android.opengl.GLSurfaceView
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import kotlin.math.hypot

/**
 * Прозрачный GLSurfaceView поверх CameraX PreviewView.
 *
 * Это уже не Android Canvas: Surface создаёт EGL/OpenGL ES context, а ArOpenGlRenderer
 * отправляет вершины модели на GPU через GLES20.
 */
class OpenGlArView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : GLSurfaceView(context, attrs) {

    companion object {
        const val MODEL_ASSET = "stanford_bunny_opengl.obj"
    }

    private val mesh = ObjGlMesh.load(context, MODEL_ASSET)
    private val arRenderer = ArOpenGlRenderer(mesh)

    val modelSummary: String
        get() = "$MODEL_ASSET • ${mesh.sourceVertexCount} вершин • ${mesh.triangleCount} треугольников"

    private var lastX = 0f
    private var lastY = 0f
    private var downX = 0f
    private var downY = 0f
    private var dragDistance = 0f

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                arRenderer.multiplyScale(detector.scaleFactor)
                requestRender()
                return true
            }
        }
    )

    init {
        // Прозрачный EGL surface нужен, чтобы CameraX оставался виден под OpenGL.
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        setZOrderOnTop(true)
        setPreserveEGLContextOnPause(true)

        setRenderer(arRenderer)

        // Рисуем только после нового pose или жеста. Так GPU не крутится впустую 60 FPS.
        renderMode = RENDERMODE_WHEN_DIRTY
        isClickable = true
        isFocusable = true
    }

    fun setTrackingResult(result: TrackingResult) {
        arRenderer.setTrackingResult(result)
        requestRender()
    }

    fun clearTracking() {
        arRenderer.clearTracking()
        // Важно отрисовать пустой прозрачный кадр, иначе предыдущая модель останется на Surface.
        requestRender()
    }

    fun resetModelInteraction() {
        arRenderer.resetInteraction()
        requestRender()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Пока метка не найдена, не перехватываем бессмысленные жесты.
        if (!arRenderer.hasTracking()) return false

        scaleDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastX = event.x
                lastY = event.y
                dragDistance = 0f
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount == 1 && !scaleDetector.isInProgress) {
                    val dx = event.x - lastX
                    val dy = event.y - lastY
                    dragDistance += hypot(dx, dy)

                    // Горизонталь -> yaw вокруг нормали метки, вертикаль -> pitch.
                    arRenderer.rotate(
                        deltaYaw = dx * 0.35f,
                        deltaPitch = -dy * 0.30f
                    )
                    lastX = event.x
                    lastY = event.y
                    requestRender()
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                val total = hypot(event.x - downX, event.y - downY)
                if (total < 18f && dragDistance < 22f) {
                    // Тап меняет цвет материала — простой наглядный touch interaction.
                    arRenderer.nextColor()
                    requestRender()
                    performClick()
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> return true
        }

        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
