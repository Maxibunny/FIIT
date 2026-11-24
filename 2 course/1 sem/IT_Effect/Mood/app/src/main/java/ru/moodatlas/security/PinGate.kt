package ru.moodatlas.security

// Проверка шестизначного PIN без сервера. Соль и проверочный HMAC находятся в приватных настройках, секрет HMAC — в Android Keystore.

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/** Локальный шлюз PIN: хранит соль и проверочный HMAC, а секрет HMAC — в Android Keystore, без передачи в сеть. */
class PinGate(private val context: Context) {
    private val prefs = context.getSharedPreferences("moodatlas_pin_gate", Context.MODE_PRIVATE)
    private val alias = "moodatlas.pin.hmac.v1"

    /** Возвращает успешность ввода, оставшееся время блокировки и число попыток. */
    data class Check(val accepted: Boolean, val waitSeconds: Long = 0, val attemptsLeft: Int = 5)

    /** Проверяет, была ли создана локальная защита PIN для дневника. */
    fun isConfigured(): Boolean = prefs.contains("pin_mac") || prefs.contains("pin_salt")

    /** Определяет старую установленную версию дневника, где ещё не существовало отдельного PIN. */
    fun existingDiaryNeedsMigration(): Boolean = !isConfigured() && (
        context.getSharedPreferences("vault_meta", Context.MODE_PRIVATE)
            .contains("wrapped_db_password") || context.getDatabasePath("moodatlas.db").exists()
    )

    /** Создаёт новую соль и HMAC-проверку PIN при первичной настройке, не сохраняя сам PIN. */
    fun enroll(pin: String) {
        require(PinPolicy.valid(pin)) { "PIN должен содержать ровно 6 цифр" }
        check(!isConfigured()) { "PIN уже настроен" }
        val salt = ByteArray(32).also(SecureRandom()::nextBytes)
        val verifier = sign(salt, pin)
        check(prefs.edit().putString("pin_salt", encode(salt))
            .putString("pin_mac", encode(verifier)).putInt("failures", 0)
            .remove("blocked_until").commit()) { "Не удалось сохранить PIN" }
        salt.fill(0)
        verifier.fill(0)
    }

    /** Проверяет HMAC в постоянное время, считает неверные попытки и включает паузу после пяти ошибок. */
    fun verify(pin: String): Check {
        check(isConfigured()) { "PIN ещё не настроен" }
        val until = prefs.getLong("blocked_until", 0L)
        val wait = until - System.currentTimeMillis()
        if (wait > 0) return Check(false, (wait + 999L) / 1000L, 0)

        val storedSalt = prefs.getString("pin_salt", null) ?: error("Повреждены данные PIN")
        val storedMac = prefs.getString("pin_mac", null) ?: error("Повреждены данные PIN")
        val salt = decode(storedSalt)
        val expected = decode(storedMac)
        val actual = sign(salt, pin)
        val accepted = MessageDigest.isEqual(expected, actual) && PinPolicy.valid(pin)
        actual.fill(0)
        salt.fill(0)
        if (accepted) {
            prefs.edit().putInt("failures", 0).remove("blocked_until").commit()
            return Check(true)
        }
        val failures = prefs.getInt("failures", 0) + 1
        val waitMillis = PinPolicy.lockoutMillis(failures)
        val edit = prefs.edit().putInt("failures", failures)
        if (waitMillis > 0) edit.putLong("blocked_until", System.currentTimeMillis() + waitMillis)
        edit.commit()
        return Check(false, waitMillis / 1000, (5 - failures).coerceAtLeast(0))
    }

    /** После подтверждения прежнего PIN записывает новую соль и проверочное значение. */
    fun change(oldPin: String, newPin: String): Check {
        require(PinPolicy.valid(newPin)) { "Новый PIN должен содержать 6 цифр" }
        val result = verify(oldPin)
        if (!result.accepted) return result
        val salt = ByteArray(32).also(SecureRandom()::nextBytes)
        val signature = sign(salt, newPin)
        check(prefs.edit().putString("pin_salt", encode(salt))
            .putString("pin_mac", encode(signature)).commit()) { "Не удалось обновить PIN" }
        salt.fill(0)
        signature.fill(0)
        return Check(true)
    }

    /** Вычисляет HMAC-SHA256 для соли и PIN с ключом, который хранится только в Keystore. */
    private fun sign(salt: ByteArray, pin: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(hmacKey())
        mac.update(salt)
        return mac.doFinal(pin.toByteArray(Charsets.UTF_8))
    }

    /** Получает или впервые создаёт HMAC-ключ; при утрате уже используемого ключа не подменяет его автоматически. */
    private fun hmacKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }

        check(!isConfigured()) { "Ключ PIN утерян. Потребуется переустановка и импорт зашифрованного архива." }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
            .setDigests(KeyProperties.DIGEST_SHA256).setKeySize(256).build())
        return generator.generateKey()
    }

    /** Кодирует двоичный HMAC/соль в Base64 для хранения в настройках. */
    private fun encode(value: ByteArray): String = Base64.encodeToString(value, Base64.NO_WRAP)
    /** Восстанавливает двоичный массив из Base64. */
    private fun decode(value: String): ByteArray = Base64.decode(value, Base64.NO_WRAP)
}
