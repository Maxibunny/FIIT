package ru.moodatlas.security

// Правила PIN и задержки после неудачных попыток. Чистая Kotlin-логика, пригодная для тестов без Android.

/** Чистая проверка формата PIN и задержки после неправильных попыток. */
object PinPolicy {
    /** Принимает только шесть десятичных цифр. */
    fun valid(pin: String): Boolean = pin.length == 6 && pin.all { it in '0'..'9' }
    /** После пяти и более ошибок возвращает 30000 мс паузы. */
    fun lockoutMillis(failedAttempts: Int): Long = if (failedAttempts >= 5) 30_000L else 0L
}
