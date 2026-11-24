package ru.moodatlas.ml

// Тестирование локального классификатора на размеченных примерах, включённых в ресурсы приложения. Результат показывает и точность, и факт использования ONNX либо резерва.

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Запускает тестовый набор фраз именно через работающий на устройстве классификатор. */
object ModelEvaluation {
    /** Результат проверки: верные ответы, всего примеров, сколько обработал ONNX/резерв, среднее время. */
    data class Report(val correct: Int, val total: Int, val onnx: Int, val fallback: Int, val averageMs: Double)
    
    /** Читает размеченные примеры из assets и измеряет классификацию каждой фразы на Dispatchers.Default. */
    suspend fun run(context: Context, model: RussianMoodModel): Report = withContext(Dispatchers.Default) {
        val lines = context.assets.open("evaluation_60.tsv").bufferedReader(Charsets.UTF_8).use { it.readLines() }
        require(lines.size >= 50) { "Не хватает размеченных записей для проверки" }
        var correct = 0
        var onnx = 0
        var fallback = 0
        var sumMs = 0.0
        lines.forEach { line ->
            val pieces = line.split('\t', limit = 2)
            require(pieces.size == 2)
            val expected = pieces[0].toInt()
            require(expected in -1..1)
            val actual = model.predict(pieces[1])
            if (actual.tone == expected) correct++
            if (actual.engine.startsWith("ONNX")) onnx++ else fallback++
            sumMs += actual.milliseconds
        }
        Report(correct, lines.size, onnx, fallback, sumMs / lines.size)
    }
}
