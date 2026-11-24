package no.realitylab.arface

import android.content.Context
import android.content.res.Configuration
import android.util.AttributeSet
import android.util.Log
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import com.huawei.hms.mlsdk.common.LensEngine
import kotlin.math.max
import kotlin.math.min

/**
 * Camera preview container based on the same layout pattern used by Huawei/ML Kit samples.
 *
 * The important part is that BOTH the camera SurfaceView and FaceOverlayView are laid out
 * with exactly the same oversize + center-crop rectangle. Because of that, ML Kit face
 * coordinates can be scaled directly into the overlay without guessing crop offsets.
 */
class LensEnginePreview @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : ViewGroup(context, attrs, defStyleAttr) {

    companion object {
        private const val TAG = "LensEnginePreview"
    }

    private val surfaceView = SurfaceView(context)
    private var surfaceAvailable = false
    private var startRequested = false

    private var lensEngine: LensEngine? = null
    private var overlay: FaceOverlayView? = null

    init {
        surfaceView.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                surfaceAvailable = true
                startIfReady()
            }

            override fun surfaceChanged(
                holder: SurfaceHolder,
                format: Int,
                width: Int,
                height: Int
            ) = Unit

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                surfaceAvailable = false
            }
        })

        // Surface must be the first child. The XML overlay is added after it.
        addView(surfaceView)
    }

    fun start(engine: LensEngine, faceOverlay: FaceOverlayView) {
        lensEngine = engine
        overlay = faceOverlay
        startRequested = true

        // The child rectangle depends on the real LensEngine preview dimensions.
        requestLayout()
        startIfReady()
    }

    fun release() {
        startRequested = false
        try {
            lensEngine?.release()
        } catch (_: Exception) {
        }
        lensEngine = null
    }

    private fun startIfReady() {
        val engine = lensEngine ?: return
        if (!startRequested || !surfaceAvailable) return

        try {
            engine.run(surfaceView.holder)

            val size = engine.displayDimension
            val sourceW = max(1, size.width)
            val sourceH = max(1, size.height)

            // ML Kit returns points in the orientation of the displayed preview.
            // Portrait preview is the camera buffer rotated by 90 degrees.
            val previewW: Int
            val previewH: Int
            if (isPortraitMode()) {
                previewW = min(sourceW, sourceH)
                previewH = max(sourceW, sourceH)
            } else {
                previewW = max(sourceW, sourceH)
                previewH = min(sourceW, sourceH)
            }

            overlay?.setCameraInfo(previewW, previewH, engine.lensType)
            overlay?.clearFaces()

            startRequested = false
        } catch (e: Exception) {
            Log.e(TAG, "Could not start LensEngine.", e)
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val engine = lensEngine

        var previewWidth = 640
        var previewHeight = 480

        if (engine != null) {
            val size = engine.displayDimension
            if (size.width > 0 && size.height > 0) {
                previewWidth = size.width
                previewHeight = size.height
            }
        }

        // Camera buffer is rotated 90 degrees on portrait screens.
        if (isPortraitMode()) {
            val tmp = previewWidth
            previewWidth = previewHeight
            previewHeight = tmp
        }

        val viewWidth = r - l
        val viewHeight = b - t

        if (viewWidth <= 0 || viewHeight <= 0 || previewWidth <= 0 || previewHeight <= 0) {
            return
        }

        val widthRatio = viewWidth.toFloat() / previewWidth.toFloat()
        val heightRatio = viewHeight.toFloat() / previewHeight.toFloat()

        val childWidth: Int
        val childHeight: Int
        var childXOffset = 0
        var childYOffset = 0

        // Same center-crop rule used by production camera previews:
        // fill the whole view, preserve aspect ratio, crop one dimension.
        if (widthRatio > heightRatio) {
            childWidth = viewWidth
            childHeight = (previewHeight * widthRatio).toInt()
            childYOffset = (childHeight - viewHeight) / 2
        } else {
            childWidth = (previewWidth * heightRatio).toInt()
            childHeight = viewHeight
            childXOffset = (childWidth - viewWidth) / 2
        }

        // This is the key: camera AND overlay receive the IDENTICAL rectangle.
        for (i in 0 until childCount) {
            getChildAt(i).layout(
                -childXOffset,
                -childYOffset,
                childWidth - childXOffset,
                childHeight - childYOffset
            )
        }

        startIfReady()
    }

    private fun isPortraitMode(): Boolean {
        return resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
    }
}