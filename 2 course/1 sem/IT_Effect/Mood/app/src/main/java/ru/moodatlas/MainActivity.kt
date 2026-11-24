package ru.moodatlas

// Точка входа Android. Здесь находятся системные диалоги выбора файлов, обработка фотографии, биометрия и жизненный цикл окна. Главный интерфейс построен отдельно в Compose.

import android.app.KeyguardManager
import android.content.res.Configuration
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableIntStateOf
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.moodatlas.ui.DiaryViewModel
import ru.moodatlas.ui.MoodApp
import java.io.ByteArrayOutputStream

/** Создаёт экран Android, связывает системные действия с ViewModel и включает защиту содержимого окна от снимков и просмотра в списке последних приложений. */
class MainActivity : FragmentActivity() {
    private val vm: DiaryViewModel by viewModels()
    private var pendingPhrase: String? = null
    private var promptOpen = false
    
    // Статус отпечатка обновляется в onResume после возвращения из настроек Android.
    private val biometricStatus = mutableIntStateOf(BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE)
    /** Хранит выбранный URI и парольную фразу, пока пользователь повторно не разблокирует дневник после системного файлового диалога. */
    private data class DeferredTransfer(val uri: Uri, val phrase: String, val importing: Boolean)
    private var deferredTransfer: DeferredTransfer? = null
    private var deferredPhoto: Uri? = null

    // Результат системного выбора изображения — URI. Во время выбора приложение может уйти в фон и заблокироваться: до нового входа URI хранится в deferredPhoto.
    private val photoPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            if (vm.authorized.value) attachSelectedPhoto(uri)
            else {
                deferredPhoto = uri
                vm.pinFeedback.value = "Войдите по PIN, чтобы прикрепить выбранное фото"
            }
        }
    }

    /** Читает выбранное изображение в Dispatchers.IO, уменьшает его и добавляет в черновик только при действующей авторизации. */
    private fun attachSelectedPhoto(uri: Uri) {
        lifecycleScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) { shrinkImage(uri) }
                if (vm.authorized.value && vm.page.value == "edit") vm.attachPhoto(bytes)
                else deferredPhoto = uri
            } catch (e: Exception) {
                vm.error.value = "Не удалось обработать фото: ${e.message}"
            }
        }
    }
    
    // CreateDocument возвращает URI вне приватного каталога приложения: резервную копию можно сохранить отдельно и перенести после переустановки.
    private val exportPicker = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val phrase = pendingPhrase; pendingPhrase = null
        if (uri != null && phrase != null) submitTransfer(uri, phrase, importing = false)
    }
    
    // OpenDocument не возвращает обычный путь к файлу: данные читаются через ContentResolver по разрешённому URI.
    private val importPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val phrase = pendingPhrase; pendingPhrase = null
        if (uri != null && phrase != null) submitTransfer(uri, phrase, importing = true)
    }
    private val legacyCredentialPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { response ->
        promptOpen = false
        if (response.resultCode == RESULT_OK) vm.approveLegacySetup()
        else vm.pinFeedback.value = "Подтверждение отменено. Ваш прежний дневник остаётся защищён."
    }

    /** Устанавливает FLAG_SECURE и режим рисования до системных панелей; передаёт в Compose обратные вызовы выбора файлов, фото и биометрии. */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // FLAG_SECURE запрещает снимки содержимого окна и скрывает его в списке последних приложений.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        // Рисуем интерфейс до системных панелей, а Compose сам учитывает необходимые insets/отступы.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        window.isNavigationBarContrastEnforced = false
        val light = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
        setContent {
            MoodApp(vm,
                onBiometric = { requestBiometric() },
                biometricStatus = biometricStatus.intValue,
                onSetupBiometric = { openBiometricEnrollment() },
                onLegacyVerify = { requestLegacyCredential() },
                pickPhoto = { photoPicker.launch("image/*") },
                export = { phrase -> pendingPhrase = phrase; exportPicker.launch("moodatlas-backup.mae") },
                import = { phrase -> pendingPhrase = phrase; importPicker.launch(arrayOf("*/*")) })
        }

        lifecycleScope.launch {
            // Отложенные действия с фото и архивом возобновляются только после повторной авторизации.
            vm.authorized.collect { unlocked ->
                if (unlocked) {
                    val photo = deferredPhoto
                    deferredPhoto = null
                    if (photo != null && vm.page.value == "edit") attachSelectedPhoto(photo)
                    val transfer = deferredTransfer
                    deferredTransfer = null
                    transfer?.let {
                        if (it.importing) vm.import(it.uri, it.phrase)
                        else vm.export(it.uri, it.phrase)
                    }
                }
            }
        }

    }

    /** Повторно проверяет доступность биометрии: отпечаток мог быть добавлен или удалён в системных настройках Android. */
    override fun onResume() {
        super.onResume()
        
        biometricStatus.intValue = BiometricManager.from(this).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK)
    }

    /** Открывает системный экран регистрации биометрии, а при отсутствии такого экрана предлагает обычные настройки безопасности. */
    private fun openBiometricEnrollment() {
        
        val action = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> Settings.ACTION_BIOMETRIC_ENROLL
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> Settings.ACTION_FINGERPRINT_ENROLL
            else -> Settings.ACTION_SECURITY_SETTINGS
        }
        val intent = Intent(action)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            intent.putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                BiometricManager.Authenticators.BIOMETRIC_WEAK)
        }
        try {
            startActivity(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            try { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
            catch (_: Exception) {
                vm.message.value = "Не удалось открыть настройки. Найдите «Отпечаток» через поиск в настройках Android."
            }
        }
    }

    /** При уходе приложения в фон закрывает доступ к дневнику; при повороте конфигурации не блокирует его преждевременно. */
    override fun onStop() {
        super.onStop()

        if (!isChangingConfigurations) vm.lock()
    }

    /** Если файл выбран после блокировки приложения, откладывает экспорт/импорт до подтверждения PIN или биометрии. */
    private fun submitTransfer(uri: Uri, phrase: String, importing: Boolean) {
        if (vm.authorized.value) {
            if (importing) vm.import(uri, phrase) else vm.export(uri, phrase)
        } else {
            deferredTransfer = DeferredTransfer(uri, phrase, importing)
            
            vm.pinFeedback.value = "Введите PIN приложения для завершения переноса"
        }
    }

    /** Запускает стандартный BiometricPrompt только когда устройство поддерживает биометрию и приложение ожидает входа. */
    private fun requestBiometric() {
        if (!vm.pinConfigured.value || vm.authorized.value || vm.loading.value || promptOpen) return
        if (BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            != BiometricManager.BIOMETRIC_SUCCESS) {
            vm.pinFeedback.value = "Биометрия не настроена. Войдите по PIN приложения."
            return
        }
        promptOpen = true
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Открыть MoodAtlas")
            .setSubtitle("Личный дневник остаётся на устройстве")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .setNegativeButtonText("Войти по PIN приложения")
            .build()
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            /** Сигнал об успешной проверке отпечатка: разрешает ViewModel открыть зашифрованную базу. */
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                promptOpen = false
                vm.unlock()
            }
            /** Сбрасывает флаг активного диалога и показывает сообщение о причине отмены либо ошибки. */
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                promptOpen = false
                if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                    errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                    errorCode != BiometricPrompt.ERROR_CANCELED)
                    vm.pinFeedback.value = "Биометрия: $errString. Можно войти по PIN."
            }
        })
        try { prompt.authenticate(promptInfo) }
        catch (e: Exception) {
            promptOpen = false
            vm.pinFeedback.value = "Биометрия недоступна. Войдите по PIN приложения."
        }
    }

    @Suppress("DEPRECATION")
    /** Для ранней версии без отдельного PIN запрашивает прежнюю системную блокировку, чтобы нельзя было присвоить уже существующий дневник. */
    private fun requestLegacyCredential() {
        if (!vm.legacySetupRequired || vm.legacySetupApproved.value || promptOpen) return
        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (!keyguard.isDeviceSecure) {
            vm.pinFeedback.value = "Для перехода со старой версии требуется прежний PIN/пароль экрана Android."
            return
        }
        val intent = keyguard.createConfirmDeviceCredentialIntent(
            "Подтвердить старый дневник", "Один раз подтвердите системный PIN, затем задайте PIN MoodAtlas")
        if (intent != null) {
            promptOpen = true
            legacyCredentialPicker.launch(intent)
        } else vm.pinFeedback.value = "Не удалось запустить системную проверку"
    }

    /** Декодирует фото с уменьшением разрешения, учитывает поворот EXIF и возвращает компактный JPEG, не загружая полное изображение без необходимости. */
    private fun shrinkImage(uri: Uri): ByteArray {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, opts) }
        require(opts.outWidth > 0 && opts.outHeight > 0) { "Некорректное изображение" }
        var scale = 1
        while (opts.outWidth / scale > 1280 || opts.outHeight / scale > 1280) scale *= 2
        opts.inJustDecodeBounds = false; opts.inSampleSize = scale

        val orientation = runCatching {
            contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        val bitmap = requireNotNull(contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, opts) }) {
            "Не удалось прочитать изображение"
        }
        val rotation = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val corrected = try {
            if (rotation == 0f) bitmap else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width,
                bitmap.height, Matrix().apply { postRotate(rotation) }, true)
        } catch (e: Exception) {
            bitmap.recycle()
            throw e
        }
        return try {
            ByteArrayOutputStream().use { output ->
                check(corrected.compress(Bitmap.CompressFormat.JPEG, 80, output)) { "Ошибка сжатия фото" }
                output.toByteArray().also { require(it.size <= 5 * 1024 * 1024) { "Фото больше 5 МБ" } }
            }
        } finally {
            if (corrected !== bitmap) corrected.recycle()
            bitmap.recycle()
        }
    }
}
