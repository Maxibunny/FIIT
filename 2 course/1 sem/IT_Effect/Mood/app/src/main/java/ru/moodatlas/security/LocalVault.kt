package ru.moodatlas.security

// Локальное шифрование: неэкспортируемый ключ AES Android Keystore защищает случайный пароль SQLCipher и зашифрованные фотографии.

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.room.Room
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import ru.moodatlas.data.DiaryDatabase
import ru.moodatlas.data.MIGRATION_1_2
import ru.moodatlas.data.MIGRATION_2_3
import ru.moodatlas.data.MIGRATION_3_4
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Хранит ключ AES в Android Keystore; он защищает пароль SQLCipher и отдельные зашифрованные фотографии. Биометрия в этой реализации — экранный вход, а не обязательная криптографическая операция для каждого чтения. */
class LocalVault(private val context: Context) {
    private val preferences = context.getSharedPreferences("vault_meta", Context.MODE_PRIVATE)
    private val alias = "moodatlas.v1.aes"
    private val random = SecureRandom()

    /** Получает уже существующий ключ либо генерирует его при первичной установке; при потере ключа для имеющейся базы требует восстановление архива. */
    private fun secret(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(alias, null) as? SecretKey
        if (existing != null) return existing

        // Не создаём другой Keystore-ключ поверх прежней базы: это сделало бы старые зашифрованные записи недоступными.
        if (preferences.contains("wrapped_db_password") || context.getDatabasePath("moodatlas.db").exists()) {
            error("Ключ Android Keystore отсутствует. Восстановите данные из зашифрованного экспорта.")
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(false)
            .build())
        return generator.generateKey()
    }

    /** Шифрует массив байтов AES-GCM с новым IV и записывает IV перед шифртекстом. */
    fun encrypt(bytes: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secret())
        // Формат данных: 12-байтовый IV + шифртекст с 16-байтовым GCM-тегом.
        return cipher.iv + cipher.doFinal(bytes) 
    }

    /** Читает IV из префикса и проверяет тег подлинности перед выдачей данных. */
    fun decrypt(ciphertext: ByteArray): ByteArray {
        require(ciphertext.size >= 28) { "Неверный формат зашифрованных данных" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, ciphertext.copyOfRange(0, 12)))
        return cipher.doFinal(ciphertext, 12, ciphertext.size - 12)
    }

    /** Создаёт случайный 256-битный пароль SQLCipher и сохраняет в приватных настройках только его зашифрованную версию. */
    private fun databasePassword(): ByteArray {
        val stored = preferences.getString("wrapped_db_password", null)
        if (stored != null) return decrypt(Base64.decode(stored, Base64.NO_WRAP))
        require(!context.getDatabasePath("moodatlas.db").exists()) { "База без ключа: требуется импорт" }
        val password = ByteArray(32).also(random::nextBytes)
        val committed = preferences.edit()
            .putString("wrapped_db_password", Base64.encodeToString(encrypt(password), Base64.NO_WRAP))
            .commit()
        check(committed) { "Не удалось сохранить обёрнутый ключ базы данных" }
        return password
    }

    /** Подключает SQLCipher к Room и регистрирует миграции 1→2→3→4; временный массив пароля очищается. */
    fun openDatabase(): DiaryDatabase {
        System.loadLibrary("sqlcipher")
        val password = databasePassword()
        return try {
            Room.databaseBuilder(context, DiaryDatabase::class.java, "moodatlas.db")
                .openHelperFactory(SupportOpenHelperFactory(password.clone()))
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
        } finally {
            password.fill(0)
        }
    }

    /** Создаёт уникальный .enc файл фото во внутреннем хранилище и записывает только его имя в базу. */
    fun storePhoto(data: ByteArray): String {
        val name = "photo_${java.util.UUID.randomUUID()}.enc"
        File(context.filesDir, name).writeBytes(encrypt(data))
        return name
    }
    /** Проверяет допустимый шаблон имени файла и расшифровывает содержимое при наличии файла. */
    fun readPhoto(name: String?): ByteArray? {
        if (name == null || !name.matches(Regex("photo_[a-f0-9\\-]+\\.enc"))) return null
        val file = File(context.filesDir, name)
        return if (file.exists()) decrypt(file.readBytes()) else null
    }
    /** Удаляет только файлы с ожидаемым безопасным форматом имени. */
    fun removePhoto(name: String?) {
        if (name != null && name.matches(Regex("photo_[a-f0-9\\-]+\\.enc"))) File(context.filesDir, name).delete()
    }
}
