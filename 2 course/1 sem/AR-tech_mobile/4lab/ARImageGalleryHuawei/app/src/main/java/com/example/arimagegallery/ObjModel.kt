package com.example.arimagegallery

import android.content.Context
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Одна вершина OBJ в локальной системе координат модели.
 *
 * Для этой лабораторной координаты заданы в метрах:
 * X/Y лежат в плоскости AR-метки, Z направлена "вверх" от неё.
 */
data class Vec3(
    val x: Double,
    val y: Double,
    val z: Double
)

/**
 * Один треугольник сетки.
 *
 * materialName — это имя после строки `usemtl` в OBJ.
 * Внешний .mtl-файл нам не нужен: ArOverlayView сам сопоставляет
 * простые имена материалов (`base`, `cage_outer`, `core`...) с цветами.
 *
 * Такой подход оставляет проект лёгким и полностью автономным:
 * никаких текстур, загрузчиков материалов и дополнительных зависимостей.
 */
data class MeshTriangle(
    val indices: IntArray,
    val materialName: String
)

/** Простая 3D-сетка: список вершин + список треугольников. */
data class Mesh3D(
    val vertices: List<Vec3>,
    val triangles: List<MeshTriangle>
)

/**
 * Минимальный Wavefront OBJ loader для лабораторной.
 *
 * Поддерживается только то, что реально используется проектом:
 *
 *   v x y z       — вершина;
 *   usemtl name   — символическое имя материала;
 *   f a b c ...   — грань.
 *
 * Полный OBJ также умеет normals, UV, groups, mtllib и многое другое,
 * но для учебного software-renderer поверх CameraX это избыточно.
 *
 * Если грань имеет 4+ вершин, она автоматически разбивается "веером":
 * (0,1,2), (0,2,3), (0,3,4) ...
 */
object ObjModel {

    /** Загружает OBJ из app/src/main/assets/. */
    fun load(context: Context, assetName: String): Mesh3D {
        val vertices = mutableListOf<Vec3>()
        val triangles = mutableListOf<MeshTriangle>()

        // Если в OBJ ещё не встретился usemtl, грани получают нейтральный материал.
        var currentMaterial = "default"

        context.assets.open(assetName).use { input ->
            BufferedReader(InputStreamReader(input)).useLines { lines ->
                lines.forEach { rawLine ->
                    val line = rawLine.trim()

                    when {
                        // Комментарии и пустые строки не несут геометрии.
                        line.isEmpty() || line.startsWith("#") -> Unit

                        // Пример: v 0.010 -0.020 0.050
                        line.startsWith("v ") -> {
                            val parts = line.split(Regex("\\s+"))
                            if (parts.size >= 4) {
                                val x = parts[1].toDoubleOrNull()
                                val y = parts[2].toDoubleOrNull()
                                val z = parts[3].toDoubleOrNull()

                                if (x != null && y != null && z != null) {
                                    vertices += Vec3(x, y, z)
                                }
                            }
                        }

                        /*
                         * Пример: usemtl core
                         *
                         * Мы не читаем .mtl-файл. Имя материала используется как тег:
                         * renderer сам решает, каким цветом рисовать эту часть модели.
                         */
                        line.startsWith("usemtl ") -> {
                            currentMaterial = line
                                .removePrefix("usemtl ")
                                .trim()
                                .ifEmpty { "default" }
                        }

                        // Пример: f 1 2 3 или f 1/5/2 2/6/2 3/7/2
                        line.startsWith("f ") -> {
                            val tokens = line.split(Regex("\\s+")).drop(1)

                            val indices = tokens.mapNotNull { token ->
                                // Из vertex/uv/normal нам нужен только первый номер — vertex.
                                val objIndex = token.substringBefore('/').toIntOrNull()
                                    ?: return@mapNotNull null

                                /*
                                 * OBJ использует индексы с 1.
                                 * Отрицательные индексы считаются от конца уже
                                 * прочитанного списка вершин.
                                 */
                                val zeroBased = if (objIndex > 0) {
                                    objIndex - 1
                                } else {
                                    vertices.size + objIndex
                                }

                                zeroBased.takeIf { it in vertices.indices }
                            }

                            // Fan triangulation для треугольников, quad и n-gon.
                            if (indices.size >= 3) {
                                for (i in 1 until indices.size - 1) {
                                    triangles += MeshTriangle(
                                        indices = intArrayOf(
                                            indices[0],
                                            indices[i],
                                            indices[i + 1]
                                        ),
                                        materialName = currentMaterial
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        /*
         * Если ассет повреждён, лучше получить понятную ошибку сразу,
         * чем молча увидеть работающую камеру без 3D-объекта.
         */
        require(vertices.isNotEmpty()) {
            "В OBJ нет корректных вершин: $assetName"
        }
        require(triangles.isNotEmpty()) {
            "В OBJ нет корректных граней: $assetName"
        }

        return Mesh3D(
            vertices = vertices,
            triangles = triangles
        )
    }
}
