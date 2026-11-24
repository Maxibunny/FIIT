package com.example.arimagegallery

import android.content.Context
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.sqrt

/**
 * Геометрия, уже подготовленная именно для OpenGL ES.
 *
 * В отличие от старого Canvas-renderer здесь нет 2D-проекции треугольников вручную.
 * OBJ разбирается один раз, после чего позиции и нормали кладутся в FloatBuffer и
 * передаются GPU через GLES20.glVertexAttribPointer()/glDrawArrays().
 */
data class GlMesh(
    val positionBuffer: FloatBuffer,
    val normalBuffer: FloatBuffer,
    val drawVertexCount: Int,
    val sourceVertexCount: Int,
    val triangleCount: Int
)

private data class RawVec3(val x: Float, val y: Float, val z: Float)

/** Минимальный, но нормальный OBJ-loader для учебного OpenGL ES renderer. */
object ObjGlMesh {

    /**
     * Загружает Wavefront OBJ из assets.
     *
     * Поддерживаются:
     *  - v x y z
     *  - f 1 2 3
     *  - f 1/2/3 2/3/4 3/4/5
     *  - f 1//3 2//4 3//5
     *  - отрицательные индексы
     *  - quad/n-gon через fan triangulation
     *
     * Нормали вычисляются заново по треугольникам. Это специально сделано,
     * потому что используемая Stanford Bunny хранит вершины и faces без vn.
     */
    fun load(
        context: Context,
        assetName: String,
        targetHeightMeters: Float = 0.105f
    ): GlMesh {
        val vertices = ArrayList<RawVec3>(4096)
        val faces = ArrayList<IntArray>(8192)

        context.assets.open(assetName).use { input ->
            BufferedReader(InputStreamReader(input)).useLines { lines ->
                lines.forEach { raw ->
                    val line = raw.trim()
                    when {
                        line.isEmpty() || line.startsWith("#") -> Unit

                        line.startsWith("v ") -> {
                            val p = line.split(Regex("\\s+"))
                            if (p.size >= 4) {
                                val x = p[1].toFloatOrNull()
                                val y = p[2].toFloatOrNull()
                                val z = p[3].toFloatOrNull()
                                if (x != null && y != null && z != null) {
                                    vertices += RawVec3(x, y, z)
                                }
                            }
                        }

                        line.startsWith("f ") -> {
                            val tokens = line.split(Regex("\\s+")).drop(1)
                            val indices = tokens.mapNotNull { token ->
                                val rawIndex = token.substringBefore('/').toIntOrNull()
                                    ?: return@mapNotNull null

                                val index = if (rawIndex > 0) {
                                    rawIndex - 1
                                } else {
                                    vertices.size + rawIndex
                                }

                                index.takeIf { it in vertices.indices }
                            }

                            if (indices.size >= 3) {
                                for (i in 1 until indices.size - 1) {
                                    faces += intArrayOf(indices[0], indices[i], indices[i + 1])
                                }
                            }
                        }
                    }
                }
            }
        }

        require(vertices.isNotEmpty()) { "OBJ $assetName: не найдены вершины" }
        require(faces.isNotEmpty()) { "OBJ $assetName: не найдены грани" }

        /*
         * Stanford Bunny в исходном OBJ использует Y как вертикальную ось.
         * Для нашей AR-метки плоскость лежит в XY, а +Z направлен из метки к камере.
         * Поэтому делаем преобразование:
         *   source X -> marker X
         *   source Z -> marker Y
         *   source Y -> marker Z (высота над меткой)
         *
         * Одновременно центрируем модель и приводим её к физической высоте ~10.5 см.
         */
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY

        vertices.forEach { v ->
            if (v.x < minX) minX = v.x
            if (v.y < minY) minY = v.y
            if (v.z < minZ) minZ = v.z
            if (v.x > maxX) maxX = v.x
            if (v.y > maxY) maxY = v.y
            if (v.z > maxZ) maxZ = v.z
        }

        val sourceHeight = (maxY - minY).coerceAtLeast(1e-6f)
        val scale = targetHeightMeters / sourceHeight
        val centerX = (minX + maxX) * 0.5f
        val centerZ = (minZ + maxZ) * 0.5f

        fun transform(v: RawVec3): RawVec3 = RawVec3(
            x = (v.x - centerX) * scale,
            // Минус нужен только для удобной ориентации bunny относительно камеры.
            y = -(v.z - centerZ) * scale,
            // Низ модели лежит прямо на плоскости метки z = 0.
            z = (v.y - minY) * scale
        )

        val outPositions = FloatArray(faces.size * 9)
        val outNormals = FloatArray(faces.size * 9)
        var p = 0
        var n = 0

        faces.forEach { tri ->
            val a = transform(vertices[tri[0]])
            val b = transform(vertices[tri[1]])
            val c = transform(vertices[tri[2]])

            val ux = b.x - a.x
            val uy = b.y - a.y
            val uz = b.z - a.z
            val vx = c.x - a.x
            val vy = c.y - a.y
            val vz = c.z - a.z

            var nx = uy * vz - uz * vy
            var ny = uz * vx - ux * vz
            var nz = ux * vy - uy * vx
            val length = sqrt(nx * nx + ny * ny + nz * nz)
            if (length > 1e-8f) {
                nx /= length
                ny /= length
                nz /= length
            } else {
                nx = 0f
                ny = 0f
                nz = 1f
            }

            val triangleVertices = arrayOf(a, b, c)
            triangleVertices.forEach { v ->
                outPositions[p++] = v.x
                outPositions[p++] = v.y
                outPositions[p++] = v.z

                outNormals[n++] = nx
                outNormals[n++] = ny
                outNormals[n++] = nz
            }
        }

        return GlMesh(
            positionBuffer = floatBuffer(outPositions),
            normalBuffer = floatBuffer(outNormals),
            drawVertexCount = faces.size * 3,
            sourceVertexCount = vertices.size,
            triangleCount = faces.size
        )
    }

    private fun floatBuffer(values: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(values.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(values)
                position(0)
            }
}
