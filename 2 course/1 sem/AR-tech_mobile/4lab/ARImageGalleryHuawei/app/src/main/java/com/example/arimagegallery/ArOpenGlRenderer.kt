package com.example.arimagegallery

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.min

/**
 * Настоящий GPU-renderer OpenGL ES 2.0.
 *
 * Старого Android Canvas здесь нет вообще. Модель проходит стандартный pipeline:
 * OBJ -> FloatBuffer -> vertex shader -> rasterizer/depth buffer -> fragment shader -> экран.
 */
class ArOpenGlRenderer(
    private val mesh: GlMesh
) : GLSurfaceView.Renderer {

    companion object {
        private const val NEAR = 0.015f
        private const val FAR = 5.0f

        private const val VERTEX_SHADER = """
            uniform mat4 uMvp;
            uniform mat4 uModelView;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            varying float vLight;

            void main() {
                vec3 normalEye = normalize((uModelView * vec4(aNormal, 0.0)).xyz);
                vec3 lightDir = normalize(vec3(-0.35, 0.60, 0.72));
                float diffuse = abs(dot(normalEye, lightDir));
                vLight = 0.30 + 0.70 * diffuse;
                gl_Position = uMvp * vec4(aPosition, 1.0);
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform vec4 uColor;
            varying float vLight;

            void main() {
                gl_FragColor = vec4(uColor.rgb * vLight, uColor.a);
            }
        """
    }

    private val stateLock = Any()
    private var tracking: TrackingResult? = null
    private var yawDeg = 0f
    private var pitchDeg = 0f
    private var userScale = 1f
    private var colorIndex = 0

    private var viewportWidth = 1
    private var viewportHeight = 1

    private var program = 0
    private var aPosition = -1
    private var aNormal = -1
    private var uMvp = -1
    private var uModelView = -1
    private var uColor = -1

    private val projection = FloatArray(16)
    private val pose = FloatArray(16)
    private val model = FloatArray(16)
    private val modelView = FloatArray(16)
    private val mvp = FloatArray(16)

    private val colors = arrayOf(
        floatArrayOf(0.22f, 0.72f, 1.00f, 1.0f),
        floatArrayOf(0.95f, 0.67f, 0.23f, 1.0f),
        floatArrayOf(0.55f, 0.90f, 0.44f, 1.0f),
        floatArrayOf(0.86f, 0.43f, 0.91f, 1.0f)
    )

    fun setTrackingResult(result: TrackingResult) {
        synchronized(stateLock) {
            tracking = result.copy(
                corners = result.corners.clone(),
                rotation = result.rotation.clone(),
                translation = result.translation.clone()
            )
        }
    }

    fun clearTracking() {
        synchronized(stateLock) {
            tracking = null
        }
    }

    fun rotate(deltaYaw: Float, deltaPitch: Float) {
        synchronized(stateLock) {
            yawDeg = wrapDegrees(yawDeg + deltaYaw)
            pitchDeg = (pitchDeg + deltaPitch).coerceIn(-70f, 70f)
        }
    }

    fun multiplyScale(factor: Float) {
        synchronized(stateLock) {
            userScale = (userScale * factor).coerceIn(0.55f, 1.8f)
        }
    }

    fun nextColor() {
        synchronized(stateLock) {
            colorIndex = (colorIndex + 1) % colors.size
        }
    }

    fun resetInteraction() {
        synchronized(stateLock) {
            yawDeg = 0f
            pitchDeg = 0f
            userScale = 1f
            colorIndex = 0
        }
    }

    fun hasTracking(): Boolean = synchronized(stateLock) { tracking != null }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        program = createProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        aPosition = GLES20.glGetAttribLocation(program, "aPosition")
        aNormal = GLES20.glGetAttribLocation(program, "aNormal")
        uMvp = GLES20.glGetUniformLocation(program, "uMvp")
        uModelView = GLES20.glGetUniformLocation(program, "uModelView")
        uColor = GLES20.glGetUniformLocation(program, "uColor")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        val snapshot: RenderSnapshot? = synchronized(stateLock) {
            tracking?.let { t ->
                RenderSnapshot(
                    tracking = t,
                    yawDeg = yawDeg,
                    pitchDeg = pitchDeg,
                    scale = userScale,
                    color = colors[colorIndex].clone()
                )
            }
        }
        if (snapshot == null) return

        buildProjection(snapshot.tracking)
        buildPose(snapshot.tracking)
        buildModel(snapshot.yawDeg, snapshot.pitchDeg, snapshot.scale)

        Matrix.multiplyMM(modelView, 0, pose, 0, model, 0)
        Matrix.multiplyMM(mvp, 0, projection, 0, modelView, 0)

        GLES20.glUseProgram(program)

        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(uModelView, 1, false, modelView, 0)
        GLES20.glUniform4fv(uColor, 1, snapshot.color, 0)

        mesh.positionBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aPosition)
        GLES20.glVertexAttribPointer(
            aPosition,
            3,
            GLES20.GL_FLOAT,
            false,
            3 * 4,
            mesh.positionBuffer
        )

        mesh.normalBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aNormal)
        GLES20.glVertexAttribPointer(
            aNormal,
            3,
            GLES20.GL_FLOAT,
            false,
            3 * 4,
            mesh.normalBuffer
        )

        // Вот главный момент для защиты: треугольники реально уходят в OpenGL ES/GPU.
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, mesh.drawVertexCount)

        GLES20.glDisableVertexAttribArray(aPosition)
        GLES20.glDisableVertexAttribArray(aNormal)
    }

    /**
     * Строит OpenGL projection matrix непосредственно из CameraX/OpenCV intrinsics.
     * PreviewView использует FIT_CENTER, поэтому сначала переносим fx/fy/cx/cy
     * из координат анализируемого кадра в координаты GLSurfaceView.
     */
    private fun buildProjection(result: TrackingResult) {
        val previewScale = min(
            viewportWidth.toFloat() / result.frameWidth.toFloat(),
            viewportHeight.toFloat() / result.frameHeight.toFloat()
        )
        val offsetX = (viewportWidth - result.frameWidth * previewScale) * 0.5f
        val offsetY = (viewportHeight - result.frameHeight * previewScale) * 0.5f

        val fx = (result.intrinsics.fx * previewScale).toFloat()
        val fy = (result.intrinsics.fy * previewScale).toFloat()
        val cx = (offsetX + result.intrinsics.cx * previewScale).toFloat()
        val cy = (offsetY + result.intrinsics.cy * previewScale).toFloat()

        val w = viewportWidth.toFloat()
        val h = viewportHeight.toFloat()

        projection.fill(0f)
        projection[0] = 2f * fx / w
        projection[5] = 2f * fy / h
        projection[8] = 1f - 2f * cx / w
        projection[9] = 2f * cy / h - 1f
        projection[10] = -(FAR + NEAR) / (FAR - NEAR)
        projection[11] = -1f
        projection[14] = -(2f * FAR * NEAR) / (FAR - NEAR)
    }

    /**
     * OpenCV camera coordinates: +X right, +Y down, +Z forward.
     * OpenGL eye coordinates:     +X right, +Y up,   -Z forward.
     *
     * Поэтому перед GPU применяем C = diag(1, -1, -1).
     */
    private fun buildPose(result: TrackingResult) {
        val r = result.rotation
        val t = result.translation

        pose[0] = r[0].toFloat()
        pose[1] = (-r[3]).toFloat()
        pose[2] = (-r[6]).toFloat()
        pose[3] = 0f

        pose[4] = r[1].toFloat()
        pose[5] = (-r[4]).toFloat()
        pose[6] = (-r[7]).toFloat()
        pose[7] = 0f

        pose[8] = r[2].toFloat()
        pose[9] = (-r[5]).toFloat()
        pose[10] = (-r[8]).toFloat()
        pose[11] = 0f

        pose[12] = t[0].toFloat()
        pose[13] = (-t[1]).toFloat()
        pose[14] = (-t[2]).toFloat()
        pose[15] = 1f
    }

    /** Пользовательские поворот/наклон/масштаб выполняются матрицами OpenGL. */
    private fun buildModel(yaw: Float, pitch: Float, scale: Float) {
        Matrix.setIdentityM(model, 0)
        Matrix.rotateM(model, 0, yaw, 0f, 0f, 1f)
        Matrix.rotateM(model, 0, pitch, 1f, 0f, 0f)
        Matrix.scaleM(model, 0, scale, scale, scale)
    }

    private fun createProgram(vertexSource: String, fragmentSource: String): Int {
        val vertex = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource)
        val fragment = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, vertex)
        GLES20.glAttachShader(p, fragment)
        GLES20.glLinkProgram(p)

        val link = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, link, 0)
        if (link[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(p)
            GLES20.glDeleteProgram(p)
            error("OpenGL program link error: $log")
        }

        GLES20.glDeleteShader(vertex)
        GLES20.glDeleteShader(fragment)
        return p
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)

        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            error("OpenGL shader compile error: $log")
        }
        return shader
    }

    private fun wrapDegrees(value: Float): Float {
        var v = value % 360f
        if (v < 0f) v += 360f
        return v
    }

    private data class RenderSnapshot(
        val tracking: TrackingResult,
        val yawDeg: Float,
        val pitchDeg: Float,
        val scale: Float,
        val color: FloatArray
    )
}
