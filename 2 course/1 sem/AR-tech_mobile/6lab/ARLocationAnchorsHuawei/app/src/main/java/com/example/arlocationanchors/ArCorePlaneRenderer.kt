package com.example.arlocationanchors

import android.app.Activity
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import com.google.ar.core.Anchor
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Config
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Настоящий ARCore: камера ARCore, Plane Detection, hitTest, Trackable Anchor.
 * Здесь НЕТ GPS, Haversine, SQLite-схемы или Android LocationManager.
 * ID доступной POI поступает только от внешнего контроллера событий геозон.
 */
/** One current ARCore world anchor expressed in rear-camera coordinates. */
data class NativeAnchorScreen(
    val id: Long,
    val camera: CameraPoint,
    val screen: ScreenPoint,
    val distanceMeters: Double
)

class ArCorePlaneRenderer(
    private val activity: Activity,
    private val onPlaced: (Long) -> Boolean,
    private val onStatus: (String) -> Unit,
    private val onFrameGuides: (List<NativeAnchorScreen>) -> Unit
) : GLSurfaceView.Renderer {
    private var session: Session? = null
    private var placementPoiId: Long? = null
    private val anchors = LinkedHashMap<Long, Anchor>()
    private val bunny = GeoObjMesh.load(activity, "geo_bunny.obj", 1f)
    private var cameraTexture = 0
    private var backgroundProgram = 0
    private var modelProgram = 0
    private var planeProgram = 0
    private var planeDetectionEnabled: Boolean? = null
    // Reused direct buffer: don't allocate arrays in the camera render loop.
    private val planeVertices = ByteBuffer.allocateDirect(256 * 3 * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()
    private var width = 1
    private var height = 1
    private var lastFrameTime = 0L
    private var lastGuidesTime = 0L
    private var lastInfoTime = 0L
    private var lastInfo = ""
    private var tap: Pair<Float, Float>? = null
    private val projection = FloatArray(16)
    private val cameraView = FloatArray(16)
    private val model = FloatArray(16)
    private val modelView = FloatArray(16)
    private val mvp = FloatArray(16)
    private val square = buffer(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val uv = buffer(FloatArray(8))

    companion object {
        private const val CAMERA_VERTEX = """
            attribute vec2 aPosition;
            attribute vec2 aUv;
            varying vec2 vUv;
            void main(){ gl_Position=vec4(aPosition,0.0,1.0); vUv=aUv; }
        """
        private const val CAMERA_FRAGMENT = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vUv;
            uniform samplerExternalOES uCamera;
            void main(){ gl_FragColor=texture2D(uCamera,vUv); }
        """
        private const val PLANE_VERTEX = """
            uniform mat4 uMvp;
            attribute vec3 aPosition;
            void main() { gl_Position = uMvp * vec4(aPosition, 1.0); }
        """
        private const val PLANE_FRAGMENT = """
            precision mediump float;
            void main() { gl_FragColor = vec4(0.24, 0.94, 0.72, 1.0); }
        """
        private const val MODEL_VERTEX = """
            uniform mat4 uMvp;
            uniform mat4 uMv;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            varying float vLight;
            void main(){
                vec3 n=normalize((uMv*vec4(aNormal,0.0)).xyz);
                vLight=0.40+0.60*abs(dot(n,normalize(vec3(0.3,0.8,0.7))));
                gl_Position=uMvp*vec4(aPosition,1.0);
            }
        """
        private const val MODEL_FRAGMENT = """
            precision mediump float;
            varying float vLight;
            void main(){gl_FragColor=vec4(vec3(0.33,0.88,0.75)*vLight,1.0);}
        """
        private fun buffer(data: FloatArray): FloatBuffer = ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(data); position(0) }
    }

    /** Called when GL is paused or before GL starts. */
    fun useSession(value: Session) { session = value }

    /** Called ONLY by Activity's event adapter through GLSurfaceView.queueEvent(). */
    fun allowPlacementFor(poiId: Long?) { placementPoiId = poiId }

    /** GL thread only. Never cache screen taps outside the current camera frame. */
    fun tap(x: Float, y: Float) { tap = Pair(x, y) }

    /** Anchors remain alive on zone exit. They are detached only when scene is destroyed. */
    /** Mutations of live ARCore anchors run exclusively on the GL thread. */
    fun forgetAnchor(id: Long) { anchors.remove(id)?.detach() }

    fun releaseAnchors() {
        anchors.values.forEach { try { it.detach() } catch (_: Exception) {} }
        anchors.clear()
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        cameraTexture = textures[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexture)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        backgroundProgram = link(CAMERA_VERTEX, CAMERA_FRAGMENT)
        modelProgram = link(MODEL_VERTEX, MODEL_FRAGMENT)
        planeProgram = link(PLANE_VERTEX, PLANE_FRAGMENT)
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w.coerceAtLeast(1)
        height = h.coerceAtLeast(1)
        GLES20.glViewport(0, 0, width, height)
    }

    @Suppress("DEPRECATION")
    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val arSession = session ?: return
        if (cameraTexture == 0) return
        try {
            // Outside all zones the *placement mode* is revoked. If there are
            // already live anchors, keep plane tracking for their stability.
            // With no live anchors and no allowed POI, stop scanning for planes.
            val wantDetection = placementPoiId != null || anchors.isNotEmpty()
            if (planeDetectionEnabled != wantDetection) {
                val configuration = arSession.config
                configuration.planeFindingMode = if (wantDetection)
                    Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                else Config.PlaneFindingMode.DISABLED
                arSession.configure(configuration)
                planeDetectionEnabled = wantDetection
            }
            // ARCore владеет камерой; CameraX здесь не запущен.
            arSession.setCameraTextureName(cameraTexture)
            arSession.setDisplayGeometry(activity.windowManager.defaultDisplay.rotation, width, height)
            val frame = arSession.update()
            val camera = frame.camera
            square.position(0)
            uv.position(0)
            frame.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,
                square, Coordinates2d.TEXTURE_NORMALIZED, uv)
            drawBackground()

            val now = SystemClock.uptimeMillis()
            if (camera.trackingState != TrackingState.TRACKING) {
                tap = null
                tell("ARCore отслеживает движение камеры…", now)
                if (now - lastGuidesTime >= 180L) {
                    lastGuidesTime = now
                    onFrameGuides(emptyList()) // Never show stale/imagined direction.
                }
                return
            }
            // Hit-test строго внутри ARCore Plane polygon, а не по произвольному пикселю.
            val pendingTap = tap
            tap = null
            if (pendingTap != null) {
                val id = placementPoiId
                if (id == null) tell("Вне геозоны: размещение запрещено", now, true)
                else {
                    val hit = frame.hitTest(pendingTap.first, pendingTap.second)
                        .firstOrNull { result ->
                            val plane = result.trackable as? Plane
                            plane != null && plane.trackingState == TrackingState.TRACKING &&
                                plane.isPoseInPolygon(result.hitPose)
                        }
                    if (hit == null) tell("Плоскость не найдена в точке касания", now, true)
                    else {
                        val newAnchor = hit.createAnchor()
                        if (onPlaced(id)) {
                            anchors.put(id, newAnchor)?.detach()
                            tell("3D-кролик закреплён на ARCore Anchor и POI сохранена", now, true)
                        } else {
                            newAnchor.detach()
                            tell("Не удалось сохранить POI в SQLite", now, true)
                        }
                    }
                }
            }
            camera.getProjectionMatrix(projection, 0, 0.08f, 100f)
            camera.getViewMatrix(cameraView, 0)
            if (placementPoiId != null) drawPlaneContours(arSession)
            drawModels()
            if (now - lastGuidesTime >= 180L) {
                lastGuidesTime = now
                onFrameGuides(projectTrackedAnchors())
            }
            if (now - lastInfoTime > 950L) {
                val planes = arSession.getAllTrackables(Plane::class.java)
                    .count { it.trackingState == TrackingState.TRACKING && it.subsumedBy == null }
                tell("Обнаружено плоскостей: $planes · 3D-якорей: ${anchors.size}", now)
            }
            lastFrameTime = now
        } catch (e: Exception) {
            val now = SystemClock.uptimeMillis()
            if (now - lastFrameTime > 1000L) tell("ARCore: ${e.javaClass.simpleName}: ${e.message ?: "ошибка кадра"}", now)
        }
    }

    /** True ARCore camera pose and projection; no GPS or approximated AR pointer. */
    private fun projectTrackedAnchors(): List<NativeAnchorScreen> = buildList {
        val world = FloatArray(4)
        val camera = FloatArray(4)
        val clip = FloatArray(4)
        for ((id, anchor) in anchors) {
            if (anchor.trackingState != TrackingState.TRACKING) continue
            val pose = anchor.pose
            world[0] = pose.tx(); world[1] = pose.ty(); world[2] = pose.tz(); world[3] = 1f
            Matrix.multiplyMV(camera, 0, cameraView, 0, world, 0)
            // OpenGL camera is -Z forward; shared LAB6 camera convention is +Z.
            val point = CameraPoint(camera[0].toDouble(), camera[1].toDouble(), -camera[2].toDouble())
            val distance = kotlin.math.sqrt(point.right*point.right + point.up*point.up + point.forward*point.forward)
            if (!distance.isFinite()) continue
            Matrix.multiplyMV(clip, 0, projection, 0, camera, 0)
            val screen = if (clip[3] > 1e-4f) ScreenPoint(
                0.5 + clip[0] / (2.0 * clip[3]),
                0.5 - clip[1] / (2.0 * clip[3]), true)
            else ScreenPoint(Double.NaN, Double.NaN, false)
            add(NativeAnchorScreen(id, point, screen, distance))
        }
    }

    private fun drawBackground() {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glUseProgram(backgroundProgram)
        val pos = GLES20.glGetAttribLocation(backgroundProgram, "aPosition")
        val tex = GLES20.glGetAttribLocation(backgroundProgram, "aUv")
        square.position(0); uv.position(0)
        GLES20.glEnableVertexAttribArray(pos)
        GLES20.glEnableVertexAttribArray(tex)
        GLES20.glVertexAttribPointer(pos, 2, GLES20.GL_FLOAT, false, 0, square)
        GLES20.glVertexAttribPointer(tex, 2, GLES20.GL_FLOAT, false, 0, uv)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexture)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(backgroundProgram, "uCamera"), 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(pos)
        GLES20.glDisableVertexAttribArray(tex)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT)
    }

    /** Live ARCore plane polygon outlines: guides the touch to a real hit-testable plane. */
    private fun drawPlaneContours(arSession: Session) {
        val planes = arSession.getAllTrackables(Plane::class.java)
        GLES20.glUseProgram(planeProgram)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glLineWidth(2.5f)
        val pos = GLES20.glGetAttribLocation(planeProgram, "aPosition")
        val locMvp = GLES20.glGetUniformLocation(planeProgram, "uMvp")
        GLES20.glEnableVertexAttribArray(pos)
        for (plane in planes) {
            if (plane.trackingState != TrackingState.TRACKING || plane.subsumedBy != null) continue
            val polygon = plane.polygon
            polygon.rewind()
            val count = polygon.remaining() / 2
            if (count !in 3..256) continue
            planeVertices.clear()
            repeat(count) {
                planeVertices.put(polygon.get()) // plane-local X
                planeVertices.put(0f)          // plane-local Y
                planeVertices.put(polygon.get()) // plane-local Z
            }
            planeVertices.flip()
            plane.centerPose.toMatrix(model, 0)
            Matrix.multiplyMM(modelView, 0, cameraView, 0, model, 0)
            Matrix.multiplyMM(mvp, 0, projection, 0, modelView, 0)
            GLES20.glUniformMatrix4fv(locMvp, 1, false, mvp, 0)
            GLES20.glVertexAttribPointer(pos, 3, GLES20.GL_FLOAT, false, 0, planeVertices)
            GLES20.glDrawArrays(GLES20.GL_LINE_LOOP, 0, count)
        }
        GLES20.glDisableVertexAttribArray(pos)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    private fun drawModels() {
        GLES20.glUseProgram(modelProgram)
        val pos = GLES20.glGetAttribLocation(modelProgram, "aPosition")
        val normal = GLES20.glGetAttribLocation(modelProgram, "aNormal")
        val locMvp = GLES20.glGetUniformLocation(modelProgram, "uMvp")
        val locMv = GLES20.glGetUniformLocation(modelProgram, "uMv")
        bunny.positionBuffer.position(0)
        bunny.normalBuffer.position(0)
        GLES20.glEnableVertexAttribArray(pos)
        GLES20.glEnableVertexAttribArray(normal)
        GLES20.glVertexAttribPointer(pos, 3, GLES20.GL_FLOAT, false, 0, bunny.positionBuffer)
        GLES20.glVertexAttribPointer(normal, 3, GLES20.GL_FLOAT, false, 0, bunny.normalBuffer)
        for (anchor in anchors.values) {
            if (anchor.trackingState != TrackingState.TRACKING) continue
            anchor.pose.toMatrix(model, 0)
            // World Y axis of OBJ points away from the detected horizontal plane.
            Matrix.scaleM(model, 0, 0.22f, 0.22f, 0.22f)
            Matrix.multiplyMM(modelView, 0, cameraView, 0, model, 0)
            Matrix.multiplyMM(mvp, 0, projection, 0, modelView, 0)
            GLES20.glUniformMatrix4fv(locMvp, 1, false, mvp, 0)
            GLES20.glUniformMatrix4fv(locMv, 1, false, modelView, 0)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, bunny.drawVertexCount)
        }
        GLES20.glDisableVertexAttribArray(pos)
        GLES20.glDisableVertexAttribArray(normal)
    }

    private fun tell(message: String, now: Long, force: Boolean = false) {
        if (force || (message != lastInfo && now - lastInfoTime > 650L)) {
            lastInfoTime = now
            lastInfo = message
            onStatus(message)
        }
    }

    private fun compile(type: Int, code: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, code.trimIndent())
        GLES20.glCompileShader(shader)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            val error = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            error("GLSL compile: $error")
        }
        return shader
    }

    private fun link(vertexCode: String, fragmentCode: String): Int {
        val vertex = compile(GLES20.GL_VERTEX_SHADER, vertexCode)
        val fragment = compile(GLES20.GL_FRAGMENT_SHADER, fragmentCode)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vertex)
        GLES20.glAttachShader(program, fragment)
        GLES20.glLinkProgram(program)
        GLES20.glDeleteShader(vertex)
        GLES20.glDeleteShader(fragment)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) {
            val error = GLES20.glGetProgramInfoLog(program)
            GLES20.glDeleteProgram(program)
            error("GLSL link: $error")
        }
        return program
    }
}
