package ru.moodatlas.data

// Каталог предустановленных тегов и доступных эмодзи. Проверка нового тега не добавляет его автоматически к конкретной записи.

/** Определяет начальный набор тегов и допустимые эмодзи для повторного использования. */
object TagCatalog {
    val initial = listOf(
        SavedTag("семья", "❤️"), SavedTag("учёба", "📚"), SavedTag("работа", "💼"),
        SavedTag("друзья", "🫂"), SavedTag("спорт", "🏃"), SavedTag("здоровье", "🌿"),
        SavedTag("хобби", "🎨"), SavedTag("отдых", "☀️"), SavedTag("путешествия", "✈️"),
        SavedTag("дом", "🏡")
    )
    val emojiChoices = TagRules.emojis
    /** Нормализует пользовательское название общими правилами TagRules. */
    fun normalizedName(raw: String) = TagRules.normalizedName(raw)
    
    /** Проверяет корректность названия/эмодзи и создаёт объект каталога; сохранение выполняет репозиторий. */
    fun create(name: String, emoji: String): SavedTag {
        require(TagRules.validName(name)) { "Название тега не должно содержать запятых, # или ;" }
        require(emoji in emojiChoices) { "Выберите эмодзи" }
        return SavedTag(normalizedName(name), emoji)
    }
}
