package ru.moodatlas.ui

// Экран первичной настройки PIN, повторного входа и подтверждения старой системной блокировки при обновлении ранних версий.

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.moodatlas.data.DailyAggregate
import ru.moodatlas.data.Entry
import ru.moodatlas.data.InsightLogic
import ru.moodatlas.data.MoodLogic
import ru.moodatlas.data.SavedTag
import ru.moodatlas.data.TagCatalog
import ru.moodatlas.reminder.Reminders
import ru.moodatlas.security.BackupPassphrasePolicy
import androidx.biometric.BiometricManager
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
/** Показывает создание PIN при первом запуске или ввод PIN при повторном входе; дополнительно поддерживает переход со старой схемы входа. */
internal fun AccessScreen(vm: DiaryViewModel, onBiometric: () -> Unit,
                         biometricAvailable: Boolean, onLegacyVerify: () -> Unit) {
    // Первый запуск требует создания PIN, а следующий — ввода существующего; системный PIN Android не равен PIN приложения.
    val configured by vm.pinConfigured.collectAsStateWithLifecycle()
    val approved by vm.legacySetupApproved.collectAsStateWithLifecycle()
    val feedback by vm.pinFeedback.collectAsStateWithLifecycle()
    val pinBusy by vm.pinBusy.collectAsStateWithLifecycle()
    val opening by vm.loading.collectAsStateWithLifecycle()
    var firstPin by remember { mutableStateOf("") }  
    var secondPin by remember { mutableStateOf("") }
    var loginPin by remember { mutableStateOf("") }
    var confirmStep by remember { mutableStateOf(false) }
    BackHandler(enabled = !configured && confirmStep) {
        secondPin = ""
        confirmStep = false
    }
    // При проверке PIN или открытии базы повторная авторизация блокируется, чтобы не запускать её параллельно.
    val busy = pinBusy || opening

    Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 420.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(if (configured) Icons.Default.Lock else Icons.Default.Shield,
                contentDescription = null, modifier = Modifier.size(52.dp),
                tint = MaterialTheme.colorScheme.primary)
            Text(if (configured) "С возвращением" else "Создайте личный дневник",
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                maxLines = 2)

            when {
                !configured && vm.legacySetupRequired && !approved -> {
                    Text("На телефоне найден дневник предыдущей версии. Сначала подтвердите прежнюю системную блокировку Android — записи сохранятся.",
                        style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = onLegacyVerify, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                        Text(tr("Подтвердить прежний доступ"))
                    }
                }
                !configured -> {
                    Text(if (confirmStep) "Повторите PIN, чтобы избежать ошибки."
                         else "Придумайте PIN из 6 цифр. Регистрация локальная: аккаунт и интернет не нужны.",
                        style = MaterialTheme.typography.bodyMedium)
                    if (!confirmStep) {
                        LocalPinField("Новый PIN", firstPin, { firstPin = it }, enabled = !busy,
                            onDone = { if (firstPin.length == 6) confirmStep = true })
                        Button(onClick = { confirmStep = true }, enabled = firstPin.length == 6 && !busy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                            Text(tr("Далее"))
                        }
                    } else {
                        LocalPinField("Подтвердите PIN", secondPin, { secondPin = it }, enabled = !busy,
                            onDone = { if (secondPin.length == 6) vm.createLocalPin(firstPin, secondPin) })
                        Button(onClick = { vm.createLocalPin(firstPin, secondPin) },
                            enabled = secondPin.length == 6 && !busy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                            Text(tr("Создать дневник"))
                        }
                        TextButton(onClick = { secondPin = ""; confirmStep = false }, enabled = !busy) {
                            Text(tr("Изменить первый PIN"))
                        }
                    }
                    Text("Не забывайте PIN. Для переноса на новый телефон предусмотрен зашифрованный архив.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> {
                    Text("Введите PIN MoodAtlas. Ваши записи хранятся на этом устройстве.",
                        style = MaterialTheme.typography.bodyMedium)
                    LocalPinField("PIN приложения", loginPin, { loginPin = it }, enabled = !busy,
                        onDone = { if (loginPin.length == 6) vm.signInWithPin(loginPin) })
                    Button(onClick = { vm.signInWithPin(loginPin) }, enabled = loginPin.length == 6 && !busy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                        Text(if (busy) "Открываем…" else "Войти по PIN")
                    }
                    if (biometricAvailable) {
                        OutlinedButton(onClick = onBiometric, enabled = !busy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                            Icon(Icons.Default.Fingerprint, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Войти по биометрии"))
                        }
                    } else {
                        Text("Отпечаток не настроен или недоступен. Войдите по PIN, затем откройте «Настройки» → «Биометрия».",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("Забыли PIN? Попробуйте биометрию. После переустановки восстановление возможно только из заранее созданного зашифрованного архива.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (!feedback.isNullOrBlank()) Text(feedback!!,
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

@Composable
/** Отдельное защищённое поле ввода только для шестизначного PIN без сохранения в системном состоянии Activity. */
internal fun LocalPinField(label: String, value: String, onValue: (String) -> Unit,
                          enabled: Boolean, onDone: () -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = { onValue(it.filter { c -> c in '0'..'9' }.take(6)) },
        modifier = Modifier.fillMaxWidth(), label = { Text(label) },
        placeholder = { Text(tr("6 цифр")) }, enabled = enabled,
        singleLine = true, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        supportingText = { Text("${value.length} из 6") }
    )
}

