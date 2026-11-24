package ru.moodatlas.security

// Формат переносимого зашифрованного архива: парольная фраза преобразуется в ключ PBKDF2, а JSON шифруется AES-GCM с проверкой целостности.

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Переносимая копия: PBKDF2-HMAC-SHA256 выводит ключ из парольной фразы, AES-GCM шифрует содержимое и проверяет целостность. */
object BackupCodec {
    private val MAGIC = "MOODATLAS1".toByteArray(Charsets.US_ASCII)
    private const val ITERATIONS = 210_000
    private const val MAX_SIZE = 64 * 1024 * 1024

    /** Использует 210000 итераций PBKDF2 и случайную соль для получения 256-битного AES-ключа из фразы. */
    private fun derive(passphrase: CharArray, salt: ByteArray): SecretKeySpec {
        require(passphrase.size >= 8) { "Парольная фраза: минимум 8 символов" }
        val spec = PBEKeySpec(passphrase, salt, ITERATIONS, 256)
        return try {
            SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally { spec.clearPassword() }
    }
    
    /** Собирает заголовок MAGIC + число итераций + соль + IV, а затем добавляет аутентифицированный шифртекст. */
    fun encrypt(data: ByteArray, phrase: CharArray): ByteArray {
        require(data.size <= MAX_SIZE) { "Архив превышает 64 МБ" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val key = derive(phrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        
        val header = MAGIC + ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(ITERATIONS).array() + salt + iv
        cipher.updateAAD(header)
        return header + cipher.doFinal(data)
    }
    
    /** Проверяет формат, размер, заголовок и тег AES-GCM, прежде чем вернуть расшифрованные данные. */
    fun decrypt(data: ByteArray, phrase: CharArray): ByteArray {
        val headerSize = MAGIC.size + 4 + 16 + 12
        require(data.size > headerSize + 16 && data.size <= MAX_SIZE + 1024) { "Недопустимый размер архива" }
        val header = data.copyOfRange(0, headerSize)
        require(header.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) { "Это не архив MoodAtlas v1" }
        val iterations = ByteBuffer.wrap(header, MAGIC.size, 4).order(ByteOrder.BIG_ENDIAN).int
        require(iterations == ITERATIONS) { "Неподдерживаемая версия KDF" }
        val salt = header.copyOfRange(MAGIC.size + 4, MAGIC.size + 20)
        val iv = header.copyOfRange(MAGIC.size + 20, headerSize)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, derive(phrase, salt), GCMParameterSpec(128, iv))
        cipher.updateAAD(header)
        return cipher.doFinal(data, headerSize, data.size - headerSize)
    }
}
