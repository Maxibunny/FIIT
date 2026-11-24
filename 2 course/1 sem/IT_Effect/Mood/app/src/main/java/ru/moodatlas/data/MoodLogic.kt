package ru.moodatlas.data

// Чистые функции бизнес-логики: тональности, нормализация тегов, даты и расчёты итогов. Они не зависят от Android и доступны обычным модульным тестам.

import java.time.LocalDate
import java.time.YearMonth

/** Общие правила дневника: значения -1/0/1 и обработка дат, тегов, текста. */
object MoodLogic {
    /** Проверяет, что настроение представлено ровно одним из трёх допустимых чисел. */
    fun validTone(value: Int) = value in -1..1
    /** Преобразует числовую оценку в читаемое название. */
    fun toneText(value: Int) = when (value) { -1 -> "Негативное"; 1 -> "Позитивное"; else -> "Нейтральное" }
    
    /** Делит строку на теги, удаляет повторы и пустые значения, ограничивает список восемью тегами. */
    fun tags(raw: String): List<String> = raw.split(',', '#', ';')
        .map { it.trim().lowercase() }.filter { it.isNotBlank() }.distinct().take(8)
    /** Приводит произвольный ввод тегов к единой CSV-строке. */
    fun tagsCsv(raw: String) = tags(raw).joinToString(",")
    /** Проверяет принадлежность одного нормализованного тега конкретной записи. */
    fun tagContains(csv: String, tag: String) = tags(csv).contains(tag.trim().lowercase())
    /** Находит понедельник недели выбранной даты. */
    fun startOfWeek(day: LocalDate): LocalDate = day.minusDays((day.dayOfWeek.value - 1).toLong())
    /** Создаёт последовательность всех дат месяца. */
    fun monthDays(month: YearMonth) = (1..month.lengthOfMonth()).map { month.atDay(it) }
    /** Возвращает среднюю оценку списка или ноль для пустого списка. */
    fun average(scores: List<Int>): Double = if (scores.isEmpty()) 0.0 else scores.average()
    /** Выбирает дату с максимальной средней оценкой настроения. */
    fun bestDay(scores: Map<String, Double>): String? = scores.maxWithOrNull(compareBy<Map.Entry<String, Double>> { it.value }.thenByDescending { it.key })?.key
    /** Обрезает пробелы и ограничивает длину поискового запроса. */
    fun safeSearch(query: String) = query.trim().take(80)
    /** Обрезает пробелы и ограничивает длину записи 1000 символами. */
    fun clampText(text: String) = text.trim().take(1000)
}

/** Готовый результат SQL для дня: дата, средняя тональность, количество записей. */
data class DailyAggregate(val day: String, val score: Double, val count: Int)
/** Сводные количества настроений за выбранный период. */
data class MonthTotals(val total: Int, val positive: Int, val neutral: Int, val negative: Int) {
    val predominant: Int? get() = if (total == 0) null else listOf(1 to positive, 0 to neutral, -1 to negative).maxBy { it.second }.first
}

/** Сводка месяца: число записей, активных дней и средняя тональность. */
data class MonthInsights(val entriesCount: Int, val activeDays: Int, val averageTone: Double)

/** Небольшие расчёты по уже агрегированным датам, без загрузки всех текстов. */
object InsightLogic {
    
    /** Находит самую длинную последовательность соседних дат, когда были записи; несколько записей в день считаются одним днём. */
    fun longestStreak(days: List<String>): Int {
        var best = 0
        var streak = 0
        var prev: LocalDate? = null
        for (day in days.map(LocalDate::parse).distinct().sorted()) {
            streak = if (prev != null && prev.plusDays(1) == day) streak + 1 else 1
            best = maxOf(best, streak)
            prev = day
        }
        return best
    }
    
    /** Пересчитывает долю в целые проценты и обрабатывает пустой период без деления на ноль. */
    fun percentage(count: Int, total: Int): Int =
        if (total <= 0) 0 else ((count * 100.0) / total).toInt().coerceIn(0, 100)
    /** Превращает среднюю оценку в текстовую характеристику преобладающего настроения. */
    fun moodLabel(score: Double): String = when {
        score > 0.25 -> "Преимущественно позитивное"
        score < -0.25 -> "Преимущественно негативное"
        else -> "Преимущественно нейтральное"
    }
}

/** Результат группировки SQL по дню недели; SQLite считает воскресенье нулём. */
data class WeekdayAggregate(val weekday: Int, val total: Int, val positive: Int, val neutral: Int, val negative: Int)

/** Вспомогательный подсчёт популярности тегов за уже выбранный набор записей. */
object TagInsights {
    /** Группирует теги, сортирует по частоте и возвращает ограниченное число наиболее популярных. */
    fun top(tagStrings: List<String>, max: Int = 5): List<Pair<String, Int>> =
        tagStrings.flatMap(MoodLogic::tags).groupingBy { it }.eachCount()
            .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(max).map { it.key to it.value }
}

/** Результат SQL с распределением трёх настроений и числом записей для одного тега. */
data class TagMoodAggregate(val name: String, val emoji: String, val count: Int,
    val positive: Int, val neutral: Int, val negative: Int)
