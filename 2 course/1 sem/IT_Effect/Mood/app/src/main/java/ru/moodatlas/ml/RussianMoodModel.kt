package ru.moodatlas.ml

// Локальная оценка русских и английских фраз: преобразование текста в числовые признаки, запуск ONNX Runtime и резервная эвристика при сбое модели.

import android.content.Context
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.FloatBuffer
import java.util.Locale

/** Создаёт локальную ONNX-сессию для определения тональности без интернет-запросов; при ошибке применяет резервную эвристику. */
class RussianMoodModel(private val context: Context) {
    /** Три поля результата: тональность, миллисекунды инференса и реально использованный механизм. */
    data class Prediction(val tone: Int, val milliseconds: Double, val engine: String)
    // Mutex сериализует обращения к ONNX-сессии, чтобы параллельные запросы не мешали друг другу.
    private val mutex = Mutex()
    private var onnxUnavailable = false
    private val lexicon by lazy {
        context.assets.open("vocab.txt").bufferedReader().use { it.readLines().filter(String::isNotBlank) }
    }
    val modelBytes: Long by lazy { context.assets.open("mood.onnx").use { it.readBytes().size.toLong() } }
    private val env by lazy { OrtEnvironment.getEnvironment() }
    private val session: OrtSession by lazy {
        context.assets.open("mood.onnx").use { env.createSession(it.readBytes(), OrtSession.SessionOptions()) }
    }

    /** Строит FloatArray фиксированного размера по словарю vocab.txt; порядок соответствует тому, с которым создавали модель. */
    fun features(text: String): FloatArray {
        val words = Regex("[a-zа-яё]+", RegexOption.IGNORE_CASE)
            .findAll(text.lowercase(Locale.ROOT)).map { it.value }.toList()
        val result = FloatArray(lexicon.size)
        for (i in 0 until lexicon.lastIndex) {
            if (words.any { lexicon[i] in it }) result[i] = 1f
        }
        if (words.any { it in setOf("не", "нет", "not", "no", "never", "don't", "dont") }) {
            result[lexicon.lastIndex] = 1f
        }
        return result
    }

    /** Резервное правило по ключевым словам; точность такой эвристики не равна точности ONNX. */
    private fun fallback(text: String): Int {
        val words = Regex("[a-zа-яё]+", RegexOption.IGNORE_CASE)
            .findAll(text.lowercase(Locale.ROOT)).map { it.value }.toList()
        val good = listOf("счаст", "рад", "хорош", "отлич", "любл", "прият", "весел", "прекрас", "спокой", "довол",
            "happy", "great", "good", "love", "joy", "wonder", "excellent", "beautiful", "fun", "calm")
        val bad = listOf("ужас", "груст", "плох", "устал", "тревог", "страш", "злю", "боль", "одиноч", "обид",
            "sad", "awful", "terrible", "bad", "tired", "stress", "angry", "worri", "anxious", "lonely", "upset")
        val pos = words.count { word -> good.any { word.contains(it) } }
        val neg = words.count { word -> bad.any { word.contains(it) } }
        return when { pos > neg -> 1; neg > pos -> -1; else -> 0 }
    }

    /** В Dispatchers.Default запускает ONNX под Mutex, измеряет время и сообщает пользователю, когда вместо модели сработал резерв. */
    suspend fun predict(text: String): Prediction = withContext(Dispatchers.Default) {
        mutex.withLock {
            val start = System.nanoTime()
            try {
                if (onnxUnavailable) return@withLock Prediction(fallback(text),
                    (System.nanoTime() - start) / 1_000_000.0, "Офлайн-резерв")
                val input = features(text)
                OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, input.size.toLong())).use { tensor ->
                    session.run(mapOf("features" to tensor)).use { results ->
                        val logits = (results[0].value as Array<*>)[0] as FloatArray
                        val index = logits.indices.maxByOrNull { logits[it] } ?: 1
                        Prediction(index - 1, (System.nanoTime() - start) / 1_000_000.0, "ONNX (RU/EN)")
                    }
                }
            } catch (e: Exception) {
                onnxUnavailable = true

                Prediction(fallback(text), (System.nanoTime() - start) / 1_000_000.0, "Офлайн-резерв")
            }
        }
    }
}
