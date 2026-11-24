package ru.moodatlas.data

// Правила названий тегов, общие для формы создания, хранилища и тестов: очистка пробелов, ограничение длины, запрет разделителей.

import java.util.Locale

/** Набор чистых правил для пользовательских тегов без Android API. */
object TagRules {
    val emojis = listOf("❤️", "📚", "💼", "🏃", "🌿", "☀️", "🎨", "✈️", "🎮", "🏡", "🐾", "🎵", "🍵", "✨", "💡", "🧘", "🫂", "💬", "📷", "🎉")
    /** Приводит название к нижнему регистру, схлопывает пробелы и ограничивает длину 24 символами. */
    fun normalizedName(raw: String) = raw.trim().lowercase(Locale.ROOT)
        .replace(Regex("\\s+"), " ").take(24)
    /** Запрещает пустое имя, разделители CSV и перевод строки. */
    fun validName(raw: String): Boolean {
        val cleaned = normalizedName(raw)
        return cleaned.isNotBlank() && cleaned.none { it == ',' || it == ';' || it == '#' || it == '\n' }
    }
}
