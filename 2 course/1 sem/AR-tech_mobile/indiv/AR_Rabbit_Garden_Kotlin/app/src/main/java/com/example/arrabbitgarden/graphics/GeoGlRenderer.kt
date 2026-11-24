package com.example.arrabbitgarden.graphics

import com.example.arrabbitgarden.core.*

import android.opengl.GLES20
import android.opengl.Matrix
import kotlin.math.tan

/** Тот же физический GLES20 рендер, что в ЛР6, но с двумя OBJ и анимацией. */
class GeoGlRenderer(
    private val bunnyMesh: GlMesh,
    private val grassMesh: GlMesh,
    private val density: Float
) {
    companion object {
        private const val VS = """
            uniform mat4 uMvp;
            uniform mat4 uModelView;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            varying float vLight;
            void main() {
                vec3 normalEye = normalize((uModelView * vec4(aNormal, 0.0)).xyz);
                vec3 sun = normalize(vec3(-0.36, 0.72, 0.61));
                vLight = 0.30 + 0.70 * abs(dot(normalEye, sun));
                gl_Position = uMvp * vec4(aPosition, 1.0);
            }
        """
        private const val FS = """
            precision mediump float;
            uniform vec4 uColor;
            varying float vLight;
            void main() { gl_FragColor = vec4(uColor.rgb * vLight, uColor.a); }
        """
    }

    private val lock = Any()
    private var scene = GardenRenderScene()
    private var hfov = 62.0
    private var viewportWidth = 1
    private var viewportHeight = 1
    private var program = 0
    private var position = -1
    private var normal = -1
    private var mvpUniform = -1
    private var mvUniform = -1
    private var colorUniform = -1
    private val projection = FloatArray(16)
    private val model = FloatArray(16)
    private val local = FloatArray(16)
    private val plane = FloatArray(16)
    private val mv = FloatArray(16)
    private val mvp = FloatArray(16)
    @Volatile var driverInfo = "OpenGL ES: инициализация"
        private set
    @Volatile var glError = ""
        private set

    fun update(newScene: GardenRenderScene, horizontalFovDegrees: Double) = synchronized(lock) {
        scene = newScene; hfov = horizontalFovDegrees.coerceIn(18.0, 100.0)
    }
    fun hasVisibleObjects(): Boolean = synchronized(lock) { scene.objects.isNotEmpty() }
    fun setSurfaceError(message: String) { glError = message }

    fun onSurfaceCreated() {
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        program = try { link(VS, FS) } catch (e: Exception) {
            glError = e.message ?: "GLSL error"; 0
        }
        if (program != 0) {
            position = GLES20.glGetAttribLocation(program, "aPosition")
            normal = GLES20.glGetAttribLocation(program, "aNormal")
            mvpUniform = GLES20.glGetUniformLocation(program, "uMvp")
            mvUniform = GLES20.glGetUniformLocation(program, "uModelView")
            colorUniform = GLES20.glGetUniformLocation(program, "uColor")
        }
        driverInfo = "${GLES20.glGetString(GLES20.GL_VERSION)} · ${GLES20.glGetString(GLES20.GL_RENDERER)}"
    }

    fun onSurfaceChanged(width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
    }

    fun onDrawFrame() {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        if (program == 0) return
        val (objects, fov) = synchronized(lock) { Pair(scene.objects, hfov) }
        if (objects.isEmpty()) return
        val near = 0.075f
        val right = near * tan(Math.toRadians(fov / 2)).toFloat()
        val top = right * viewportHeight / viewportWidth
        Matrix.frustumM(projection, 0, -right, right, -top, top, near, 80f)
        GLES20.glUseProgram(program)
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glEnableVertexAttribArray(normal)

        for (o in objects) {
            val p = o.pose
            val eye = p.position
            if (eye.forward <= 0.08 || !eye.forward.isFinite()) continue
            val x = p.surfaceRight
            val y = p.normalTowardsCamera
            val z = p.surfaceDown * -1.0
            fun column(offset: Int, v: Vec3) {
                plane[offset] = v.x.toFloat()
                plane[offset + 1] = v.y.toFloat()
                plane[offset + 2] = -v.z.toFloat()
                plane[offset + 3] = 0f
            }
            column(0, x); column(4, y); column(8, z)
            plane[12] = eye.right.toFloat()
            plane[13] = eye.up.toFloat()
            plane[14] = -eye.forward.toFloat()
            plane[15] = 1f
            if (o.kind == RenderObject.Kind.GRASS && o.flying < 1f) {
                // Парабола от оси камеры до исходного 3D-якоря.
                val t = o.flying.coerceIn(0f, 1f)
                plane[12] = plane[12] * t
                plane[13] = -0.06f * (1f - t) + plane[13] * t + 0.13f * 4f*t*(1f-t)
                plane[14] = -0.23f * (1f - t) + plane[14] * t
            }
            Matrix.setIdentityM(local, 0)
            Matrix.rotateM(local, 0, o.rotationDegrees, 0f, 1f, 0f)
            val launchScale = if (o.kind == RenderObject.Kind.GRASS)
                (0.15f + 0.85f * o.flying.coerceIn(0f, 1f)) else 1f
            val scale = o.height * o.appearing.coerceIn(0.2f, 1f) * launchScale
            Matrix.scaleM(local, 0, scale, scale, scale)
            Matrix.multiplyMM(model, 0, plane, 0, local, 0)
            System.arraycopy(model, 0, mv, 0, 16)
            Matrix.multiplyMM(mvp, 0, projection, 0, mv, 0)
            GLES20.glUniformMatrix4fv(mvpUniform, 1, false, mvp, 0)
            GLES20.glUniformMatrix4fv(mvUniform, 1, false, mv, 0)
            val mesh = if (o.kind == RenderObject.Kind.RABBIT) bunnyMesh else grassMesh
            val color = if (o.kind == RenderObject.Kind.RABBIT) {
                // Тот же оттенок PLACE из ЛР6 (AnchorCategory.PLACE).
                floatArrayOf(0x62 / 255f, 0xD7 / 255f, 0xCF / 255f, 1f)
            } else floatArrayOf(0.26f, 0.82f, 0.29f, 1f)
            GLES20.glUniform4fv(colorUniform, 1, color, 0)
            mesh.positionBuffer.position(0)
            mesh.normalBuffer.position(0)
            GLES20.glVertexAttribPointer(position, 3, GLES20.GL_FLOAT, false, 12, mesh.positionBuffer)
            GLES20.glVertexAttribPointer(normal, 3, GLES20.GL_FLOAT, false, 12, mesh.normalBuffer)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, mesh.drawVertexCount)
        }
        GLES20.glDisableVertexAttribArray(position)
        GLES20.glDisableVertexAttribArray(normal)
        val error = GLES20.glGetError()
        if (error != GLES20.GL_NO_ERROR) glError = "OpenGL ES error: $error"
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        require(shader != 0)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            val info = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            error("Shader: $info")
        }
        return shader
    }
    private fun link(vertex: String, fragment: String): Int {
        val v = compile(GLES20.GL_VERTEX_SHADER, vertex)
        val f = compile(GLES20.GL_FRAGMENT_SHADER, fragment)
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, v); GLES20.glAttachShader(p, f)
        GLES20.glLinkProgram(p)
        GLES20.glDeleteShader(v); GLES20.glDeleteShader(f)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) {
            val info = GLES20.glGetProgramInfoLog(p)
            GLES20.glDeleteProgram(p)
            error("Link: $info")
        }
        return p
    }
}
