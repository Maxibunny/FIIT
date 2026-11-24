package com.example.arrabbitgarden.graphics

import com.example.arrabbitgarden.core.*

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.util.AttributeSet
import android.view.TextureView
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Прозрачный OpenGL ES 2.0 слой поверх CameraX.
 *
 * ИСПРАВЛЕНИЕ ЧЁРНОГО ЭКРАНА (v4 -> v5): раньше 3D создавался через
 * GLSurfaceView (отдельную SurfaceView-поверхность), тогда как CameraX
 * COMPATIBLE работает через TextureView. На некоторых Huawei системный
 * композитор неправильно совмещает эти поверхности.
 *
 * Теперь оба видеослоя — TextureView в ОДНОМ обычном Android View-дереве.
 * GL рендерит в собственный SurfaceTexture через настоящий EGL14 + GLES20,
 * на отдельном HandlerThread, без Canvas-отрисовки геометрии.
 * isOpaque=false и EGL_ALPHA_SIZE=8 позволяют видеть камеру сквозь GL.
 */
class GeoGlSurfaceView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : TextureView(context, attrs), TextureView.SurfaceTextureListener {

    private val mesh = GeoObjMesh.load(context, "geo_bunny.obj")
    private val renderer = GeoGlRenderer(mesh, GeoObjMesh.load(context, "grass.obj"), resources.displayMetrics.density)
    private var isResumed = false
    private var activeSession: RenderSession? = null

    init {
        isOpaque = false
        surfaceTextureListener = this
        isClickable = false
        isFocusable = false
    }

    val diagnosticInfo: String get() = renderer.driverInfo
    val diagnosticError: String get() = renderer.glError
    val triangleCount: Int get() = mesh.triangleCount

    fun setGeoScene(scene: GardenRenderScene, horizontalFovDegrees: Double) {
        renderer.update(scene, horizontalFovDegrees)
        activeSession?.requestFrame()
    }

    /** Activity вызывает эти методы синхронно со своим жизненным циклом. */
    fun onResume() {
        isResumed = true
        if (isAvailable) surfaceTexture?.let { startSession(it, width, height) }
    }

    fun onPause() {
        isResumed = false
        stopSession()
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        if (isResumed) startSession(surface, width, height)
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        activeSession?.resize(width, height)
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        // EGL должен отпустить producer до освобождения SurfaceTexture в TextureView.
        stopSession()
        return true
    }

    private fun startSession(surface: SurfaceTexture, width: Int, height: Int) {
        if (activeSession != null || width <= 0 || height <= 0) return
        activeSession = RenderSession(surface, width, height, renderer).also { it.start() }
    }

    private fun stopSession() {
        val old = activeSession ?: return
        activeSession = null
        old.close()
    }

    /**
     * EGL-контекст существует только на RenderThread. Все GLES вызовы — на нём.
     * Не используем тот же поток, где Android потребляет кадры TextureView,
     * чтобы не блокировать SurfaceTexture BufferQueue.
     */
    private class RenderSession(
        private val texture: SurfaceTexture,
        private var targetWidth: Int,
        private var targetHeight: Int,
        private val renderer: GeoGlRenderer
    ) {
        private val thread = HandlerThread("GeoAR-EGL-Thread")
        private lateinit var handler: Handler
        private val closed = AtomicBoolean(false)
        private var initialized = false
        private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var context: EGLContext = EGL14.EGL_NO_CONTEXT
        private var window: EGLSurface = EGL14.EGL_NO_SURFACE

        private val drawTask = object : Runnable {
            override fun run() {
                if (closed.get()) return
                try {
                    if (initialized) {
                        renderer.onDrawFrame()
                        if (!EGL14.eglSwapBuffers(display, window)) {
                            throw RuntimeException("eglSwapBuffers: 0x${Integer.toHexString(EGL14.eglGetError())}")
                        }
                    }
                } catch (e: Exception) {
                    renderer.setSurfaceError("Ошибка EGL/кадра: ${e.message ?: e.javaClass.simpleName}")
                    closed.set(true)
                    cleanup()
                    thread.quitSafely()
                    return
                }
                // Постоянно перерисовывать нужно только вращающуюся 3D-модель.
                if (renderer.hasVisibleObjects()) handler.postDelayed(this, 50L)
            }
        }

        fun start() {
            thread.start()
            handler = Handler(thread.looper)
            handler.post {
                if (closed.get()) return@post
                try {
                    initialize()
                    handler.post(drawTask) // сначала очищаем RGBA до прозрачного
                } catch (e: Exception) {
                    renderer.setSurfaceError("Ошибка EGL: ${e.message ?: e.javaClass.simpleName}")
                    cleanup()
                    closed.set(true)
                    thread.quitSafely()
                }
            }
        }

        fun requestFrame() {
            if (closed.get()) return
            handler.removeCallbacks(drawTask)
            handler.post(drawTask)
        }

        fun resize(width: Int, height: Int) {
            if (closed.get()) return
            handler.post {
                targetWidth = width.coerceAtLeast(1)
                targetHeight = height.coerceAtLeast(1)
                if (initialized) renderer.onSurfaceChanged(targetWidth, targetHeight)
            }
            requestFrame()
        }

        fun close() {
            if (!closed.compareAndSet(false, true)) return
            handler.removeCallbacks(drawTask)
            handler.post {
                cleanup()
                thread.quitSafely()
            }
            // TextureView может уничтожить SurfaceTexture сразу после callback;
            // даём EGL-потоку закончить работу перед его освобождением.
            if (Thread.currentThread() !== thread) {
                try {
                    thread.join(1500L)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
        }

        private fun initialize() {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            check(display !== EGL14.EGL_NO_DISPLAY) { "eglGetDisplay" }
            val version = IntArray(2)
            check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize" }
            val spec = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,  // обязательно: прозрачный фон камеры
                EGL14.EGL_DEPTH_SIZE, 16,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            check(EGL14.eglChooseConfig(display, spec, 0, configs, 0, 1, count, 0) && count[0] > 0) {
                "Прозрачный EGLConfig RGBA8888/Depth16 недоступен"
            }
            val config = requireNotNull(configs[0])
            context = EGL14.eglCreateContext(
                display, config, EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
            )
            check(context !== EGL14.EGL_NO_CONTEXT) { "eglCreateContext" }
            window = EGL14.eglCreateWindowSurface(
                display, config, texture, intArrayOf(EGL14.EGL_NONE), 0
            )
            check(window !== EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface" }
            check(EGL14.eglMakeCurrent(display, window, window, context)) { "eglMakeCurrent" }
            renderer.onSurfaceCreated()
            renderer.onSurfaceChanged(targetWidth, targetHeight)
            initialized = true
        }

        private fun cleanup() {
            initialized = false
            if (display !== EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(
                    display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT
                )
                if (window !== EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, window)
                if (context !== EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
                EGL14.eglTerminate(display)
            }
            display = EGL14.EGL_NO_DISPLAY
            context = EGL14.EGL_NO_CONTEXT
            window = EGL14.EGL_NO_SURFACE
        }
    }
}
