package com.example.arlocationanchors

import android.opengl.GLES20
import android.opengl.Matrix
import android.os.SystemClock
import kotlin.math.tan

/**
 * НАСТОЯЩАЯ 3D-отрисовка: Wavefront OBJ -> FloatBuffer -> GLSL -> GLES20.glDrawArrays.
 * OpenCV здесь не нужен: гео-привязка выполнена по GPS/азимуту/наклону телефона.
 * Реальные расстояния определяют глубину объектов, а их размер адаптируется для
 * читаемости (это символические 3D-маяки, не физически масштабированные здания).
 */
class GeoGlRenderer(private val mesh: GlMesh, private val density: Float) {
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
            void main() {
                gl_FragColor = vec4(uColor.rgb * vLight, 1.0);
            }
        """
    }

    private val lock = Any()
    private var scene = GeoScene()
    private var pitchDegrees = 0f
    private var hfovDegrees = 62.0
    private var viewportWidth = 1
    private var viewportHeight = 1
    private var program = 0
    private var aPosition = -1
    private var aNormal = -1
    private var uMvp = -1
    private var uModelView = -1
    private var uColor = -1
    @Volatile var driverInfo = "OpenGL ES: инициализация"; private set
    @Volatile var glError = ""; private set
    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val model = FloatArray(16)
    private val modelView = FloatArray(16)
    private val mvp = FloatArray(16)
    private val planeMatrix = FloatArray(16)
    private val localMatrix = FloatArray(16)
    private val tint = FloatArray(4)
    // The renderer owns timestamps: no extra DB/GPS work for entrance animations.
    private val firstSeen = HashMap<Long, Long>()

    fun update(newScene: GeoScene, newPitchDegrees: Float, fovDegrees: Double) {
        synchronized(lock) {
            scene = newScene
            pitchDegrees = newPitchDegrees.coerceIn(-75f, 75f)
            hfovDegrees = fovDegrees.coerceIn(18.0, 100.0)
        }
    }
    fun hasVisibleObjects(): Boolean = synchronized(lock) { scene.visible.isNotEmpty() }

    /** Позволяет EGL-потоку сообщить ошибку без падения камеры. */
    fun setSurfaceError(message: String) { glError = message }

    fun onSurfaceCreated() {
        glError = ""
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        // Нет Canvas-треугольников: шейдеры и геометрия обрабатываются GPU.
        program = try { link(VS, FS) } catch (e: RuntimeException) {
            glError = e.message ?: "Ошибка GLSL"
            0
        }
        if (program != 0) {
            aPosition = GLES20.glGetAttribLocation(program, "aPosition")
            aNormal = GLES20.glGetAttribLocation(program, "aNormal")
            uMvp = GLES20.glGetUniformLocation(program, "uMvp")
            uModelView = GLES20.glGetUniformLocation(program, "uModelView")
            uColor = GLES20.glGetUniformLocation(program, "uColor")
        }
        driverInfo = "${GLES20.glGetString(GLES20.GL_VERSION) ?: "?"} · " +
            (GLES20.glGetString(GLES20.GL_RENDERER) ?: "?")
    }

    fun onSurfaceChanged(width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
    }

    fun onDrawFrame() {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        if (program == 0) return
        val (targets, fov) = synchronized(lock) { scene.visible to hfovDegrees }
        if (targets.isEmpty()) return

        val near = 0.075f
        val far = 2000f
        val right = near * tan(Math.toRadians(fov / 2)).toFloat()
        val top = right * viewportHeight / viewportWidth.toFloat()
        Matrix.frustumM(proj, 0, -right, right, -top, top, near, far)
        // Когда телефон смотрит вверх, точка на горизонте сдвигается вниз экрана.
        // В planCamera() координаты УЖЕ преобразованы ПОЛНОЙ 3D-матрицей
        // SensorManager в систему камеры. Второй поворот по pitch недопустим:
        // он дважды отклонил бы модель и уводил её за границы экрана.
        Matrix.setIdentityM(view, 0)
        GLES20.glUseProgram(program)
        mesh.positionBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aPosition)
        GLES20.glVertexAttribPointer(aPosition, 3, GLES20.GL_FLOAT, false, 12, mesh.positionBuffer)
        mesh.normalBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aNormal)
        GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, 12, mesh.normalBuffer)

        val nowMs = SystemClock.uptimeMillis()
        val elapsed = nowMs * 0.001f
        val activeIds = targets.mapTo(HashSet()) { it.anchor.id }
        firstSeen.keys.retainAll(activeIds)
        targets.forEachIndexed { index, target ->
            // Точная (для полученного GPS/компаса) перспективная 3D-позиция:
            // X вправо, Y вверх, camera.forward > 0 вперёд; OpenGL смотрит вдоль -Z.
            val cam = target.cameraPosition ?: return@forEachIndexed
            if (cam.forward <= near) return@forEachIndexed
            val zDepth = cam.forward.toFloat().coerceIn(near, far - 1f)
            // Видимый экранный размер символического 3D-маяка ограничен, хотя
            // положение его центра ВСЕГДА зависит от реального GPS-ENU-вектора.
            val targetPixels = (90f * density).coerceAtMost(viewportHeight * 0.20f)
            val halfTanV = top / near
            val visualHeight = if (target.onPlane) 0.10f else
                2f * zDepth * halfTanV * targetPixels / viewportHeight.toFloat()
            val birth = firstSeen.getOrPut(target.anchor.id) { nowMs }
            val progress = ((nowMs - birth) / 420f).coerceIn(0f, 1f)
            val eased = 1f - (1f - progress) * (1f - progress)
            val appearScale = 0.35f + 0.65f * eased
            val trackedPlane = target.planePose
            if (trackedPlane != null) {
                // Camera-facing true 3D orientation of the observed planar patch.
                // Columns of the model matrix: local X along plane; local Y normal to
                // plane; local Z opposite plane-down. Translation is tapped point.
                val x = trackedPlane.surfaceRight
                val y = trackedPlane.normalTowardsCamera
                val z = trackedPlane.surfaceDown * -1.0
                fun writeColumn(index: Int, v: Vec3) {
                    planeMatrix[index] = v.x.toFloat()
                    planeMatrix[index + 1] = v.y.toFloat()
                    planeMatrix[index + 2] = -v.z.toFloat()
                    planeMatrix[index + 3] = 0f
                }
                writeColumn(0,x); writeColumn(4,y); writeColumn(8,z)
                planeMatrix[12] = cam.right.toFloat()
                planeMatrix[13] = cam.up.toFloat()
                planeMatrix[14] = -zDepth
                planeMatrix[15] = 1f
                Matrix.setIdentityM(localMatrix, 0)
                // A world-anchored model does NOT spin continuously around its position.
                // Its stable orientation is relative to the tracked physical plane.
                Matrix.rotateM(localMatrix, 0, 15f, 0f, 1f, 0f)
                Matrix.scaleM(localMatrix, 0, visualHeight * appearScale,
                    visualHeight * appearScale, visualHeight * appearScale)
                Matrix.multiplyMM(model, 0, planeMatrix, 0, localMatrix, 0)
            } else {
                Matrix.setIdentityM(model, 0)
                Matrix.translateM(model, 0, cam.right.toFloat(),
                    cam.up.toFloat() - visualHeight * 0.48f, -zDepth)
                Matrix.rotateM(model, 0, (elapsed * 17f + index * 37f) % 360f, 0f, 1f, 0f)
                Matrix.scaleM(model, 0, visualHeight * appearScale,
                    visualHeight * appearScale, visualHeight * appearScale)
            }
            Matrix.multiplyMM(modelView, 0, view, 0, model, 0)
            Matrix.multiplyMM(mvp, 0, proj, 0, modelView, 0)
            val color = AnchorCategory.of(target.anchor.category).color
            tint[0] = android.graphics.Color.red(color) / 255f
            tint[1] = android.graphics.Color.green(color) / 255f
            tint[2] = android.graphics.Color.blue(color) / 255f
            tint[3] = 1f
            GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
            GLES20.glUniformMatrix4fv(uModelView, 1, false, modelView, 0)
            GLES20.glUniform4fv(uColor, 1, tint, 0)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, mesh.drawVertexCount)
        }
        GLES20.glDisableVertexAttribArray(aPosition)
        GLES20.glDisableVertexAttribArray(aNormal)
        val errorCode = GLES20.glGetError()
        if (errorCode != GLES20.GL_NO_ERROR) glError = "GLES20 code $errorCode"
    }

    private fun compile(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        if (shader == 0) throw IllegalStateException("Не удалось создать OpenGL shader")
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val message = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            throw IllegalStateException("GLSL compile: $message")
        }
        return shader
    }

    private fun link(vs: String, fs: String): Int {
        val vertex = compile(GLES20.GL_VERTEX_SHADER, vs)
        val fragment = compile(GLES20.GL_FRAGMENT_SHADER, fs)
        val handle = GLES20.glCreateProgram()
        if (handle == 0) throw IllegalStateException("Не удалось создать OpenGL program")
        GLES20.glAttachShader(handle, vertex)
        GLES20.glAttachShader(handle, fragment)
        GLES20.glLinkProgram(handle)
        val status = IntArray(1)
        GLES20.glGetProgramiv(handle, GLES20.GL_LINK_STATUS, status, 0)
        GLES20.glDeleteShader(vertex)
        GLES20.glDeleteShader(fragment)
        if (status[0] == 0) {
            val message = GLES20.glGetProgramInfoLog(handle)
            GLES20.glDeleteProgram(handle)
            throw IllegalStateException("GLSL link: $message")
        }
        return handle
    }
}
