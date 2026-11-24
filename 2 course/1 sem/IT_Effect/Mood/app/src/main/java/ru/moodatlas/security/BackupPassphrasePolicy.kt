package ru.moodatlas.security

// Правила ввода и подтверждения парольной фразы при экспорте. Пароль не сохраняется в настройках.

/** Проверяет парольную фразу для экспорта: минимум восемь символов и совпадение с повтором. */
object BackupPassphrasePolicy {
    /** Проверяет минимальную длину и отсутствие полностью пустого ввода. */
    fun valid(phrase: String): Boolean = phrase.length >= 8 && phrase.isNotBlank()
    /** Разрешает экспорт только когда фраза валидна и точно совпадает с подтверждением. */
    fun matches(phrase: String, confirmation: String): Boolean =
        valid(phrase) && phrase == confirmation
}
