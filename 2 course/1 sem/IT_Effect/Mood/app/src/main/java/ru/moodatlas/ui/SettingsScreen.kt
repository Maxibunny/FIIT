package ru.moodatlas.ui

// Настройки дневника: язык, тема, теги, PIN, биометрия, резервные копии, диагностика модели и напоминания.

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
/** Собирает секции: тема/язык, теги, приватность, биометрия, модель, уведомления, экспорт/импорт и диагностика производительности. */
internal fun SettingsScreen(
    vm: DiaryViewModel,
    export: (String) -> Unit,
    import: (String) -> Unit,
    biometricStatus: Int,
    onSetupBiometric: () -> Unit
) {
    val context = LocalContext.current
    
    var transferAction by remember { mutableStateOf<String?>(null) } 
    // Парольная фраза держится лишь во временном состоянии текущего диалога и очищается при закрытии.
    var transferPhrase by remember { mutableStateOf("") }
    var repeatPhrase by remember { mutableStateOf("") }
    var revealPhrase by remember { mutableStateOf(false) }
    var replaceAgreed by remember { mutableStateOf(false) }
    /** Очищает временные поля парольной фразы и закрывает окно экспорта/импорта после действия или отмены. */
    fun resetTransfer() {
        transferAction = null
        transferPhrase = ""
        repeatPhrase = ""
        revealPhrase = false
        replaceAgreed = false
    }
    var changePinDialog by remember { mutableStateOf(false) }
    var oldPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var repeatPin by remember { mutableStateOf("") }
    val pinFeedback by vm.pinFeedback.collectAsStateWithLifecycle()
    val pinBusy by vm.pinBusy.collectAsStateWithLifecycle()
    val changeMessage by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(changeMessage) {
        if (changeMessage == "PIN изменён") {
            changePinDialog = false
            oldPin = ""; newPin = ""; repeatPin = ""
        }
    }
    // Диалог смены PIN требует старый код, новый код и повтор; криптографический ключ SQLCipher остаётся прежним.
    if (changePinDialog) {
        AlertDialog(
            onDismissRequest = { if (!pinBusy) changePinDialog = false },
            title = { Text(tr("Сменить PIN приложения")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LocalPinField("Текущий PIN", oldPin, { oldPin = it }, !pinBusy, {})
                    LocalPinField("Новый PIN", newPin, { newPin = it }, !pinBusy, {})
                    LocalPinField("Повторите новый PIN", repeatPin, { repeatPin = it }, !pinBusy, {})
                    if (!pinFeedback.isNullOrBlank()) Text(pinFeedback!!,
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.changeLocalPin(oldPin, newPin, repeatPin) },
                    enabled = !pinBusy && oldPin.length == 6 && newPin.length == 6 && repeatPin.length == 6) {
                    Text(tr("Сохранить"))
                }
            },
            dismissButton = { TextButton(onClick = { changePinDialog = false }, enabled = !pinBusy) { Text(tr("Отмена")) } }
        )
    }
    // Один диалог обслуживает экспорт и импорт, но разрешает действие только после проверки пароля либо подтверждения замены дневника.
    if (transferAction != null) {
        val exporting = transferAction == "export"
        val valid = BackupPassphrasePolicy.valid(transferPhrase)
        val canProceed = valid && (if (exporting) BackupPassphrasePolicy.matches(transferPhrase, repeatPhrase) else replaceAgreed)
        AlertDialog(
            onDismissRequest = { resetTransfer() },
            icon = { Icon(if (exporting) Icons.Default.Upload else Icons.Default.Download, contentDescription = null) },
            title = { Text(if (exporting) "Создать резервную копию" else "Восстановить из копии") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (exporting) "Архив будет зашифрован парольной фразой. Она понадобится для восстановления на другом устройстве."
                         else "Выберите ранее созданный архив .mae. Текущий дневник и каталог тегов будут заменены содержимым архива.",
                        style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(
                        value = transferPhrase, onValueChange = { transferPhrase = it },
                        label = { Text(if (exporting) "Придумайте парольную фразу" else "Парольная фраза архива") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                        visualTransformation = if (revealPhrase) VisualTransformation.None else PasswordVisualTransformation()
                    )
                    if (exporting) {
                        OutlinedTextField(
                            value = repeatPhrase, onValueChange = { repeatPhrase = it },
                            label = { Text(tr("Повторите парольную фразу")) },
                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                            visualTransformation = if (revealPhrase) VisualTransformation.None else PasswordVisualTransformation()
                        )
                        if (repeatPhrase.isNotEmpty() && !BackupPassphrasePolicy.matches(transferPhrase, repeatPhrase)) {
                            Text("Парольные фразы не совпадают (минимум 8 символов).",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = revealPhrase, onCheckedChange = { revealPhrase = it })
                        Text("Показать пароль", modifier = Modifier.clickable { revealPhrase = !revealPhrase })
                    }
                    if (!exporting) {
                        Row(verticalAlignment = Alignment.Top) {
                            Checkbox(checked = replaceAgreed, onCheckedChange = { replaceAgreed = it })
                            Text("Понимаю, что восстановление заменит мои текущие записи. Перед продолжением я сохранил нужные данные.",
                                modifier = Modifier.padding(top = 10.dp).clickable { replaceAgreed = !replaceAgreed },
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text("Забытый пароль восстановить нельзя. Храните его отдельно от файла архива.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = canProceed, onClick = {
                    val phrase = transferPhrase
                    resetTransfer()
                    if (exporting) export(phrase) else import(phrase)
                }) { Text(if (exporting) "Выбрать место сохранения" else "Выбрать архив") }
            },
            dismissButton = { TextButton(onClick = { resetTransfer() }) { Text(tr("Отмена")) } }
        )
    }
    var reminders by remember { mutableStateOf(Reminders.enabled(context)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) { Reminders.setEnabled(context, true); reminders = true }
    }
    var chosenHour by remember { mutableIntStateOf(Reminders.hour(context)) }
    var chosenMinute by remember { mutableIntStateOf(Reminders.minute(context)) }
    var chosenDays by remember { mutableStateOf(Reminders.days(context)) }
    val savedTags by vm.savedTags.collectAsStateWithLifecycle()
    var editingTag by remember { mutableStateOf<ru.moodatlas.data.SavedTag?>(null) }
    var confirmTagDelete by remember { mutableStateOf<ru.moodatlas.data.SavedTag?>(null) }
    // Режим добавления тега в настройках не прикрепляет его к незавершённой записи.
    var creatingTag by remember { mutableStateOf(false) }
    var changedTagName by remember { mutableStateOf("") }
    var changedEmoji by remember { mutableStateOf("🏷️") }
    val timing by vm.inferenceTime.collectAsStateWithLifecycle()
    val report by vm.selfTestReport.collectAsStateWithLifecycle()
    val runningTest by vm.selfTestRunning.collectAsStateWithLifecycle()
    // Редактирование тега меняет его имя и эмодзи в справочнике; репозиторий обновляет связи с записями.
    if (editingTag != null) AlertDialog(onDismissRequest = { editingTag = null },
        title = { Text(tr("Изменить тег")) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(changedTagName, { changedTagName = it.take(24) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Название")) })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TagCatalog.emojiChoices.forEach { icon ->
                        FilterChip(selected = icon == changedEmoji, onClick = { changedEmoji = icon }, label = { Text(icon) })
                    }
                }
            }
        }, confirmButton = {
            Button(enabled = ru.moodatlas.data.TagRules.validName(changedTagName), onClick = {
                editingTag?.let { vm.renameSavedTag(it.name, changedTagName, changedEmoji) }
                editingTag = null
            }) { Text(tr("Сохранить")) }
        }, dismissButton = { TextButton(onClick = { editingTag = null }) { Text(tr("Отмена")) } })
    // Удаление тега требует подтверждения: исчезают связи, но не тексты и не фото.
    if (confirmTagDelete != null) AlertDialog(onDismissRequest = { confirmTagDelete = null },
        title = { Text(tr("Удалить тег?")) },
        text = { Text(tr("Тег будет удалён и отвязан от существующих записей. Тексты и фотографии останутся.")) },
        confirmButton = { TextButton(onClick = {
            confirmTagDelete?.let { vm.deleteSavedTag(it.name) }; confirmTagDelete = null
        }) { Text(tr("Удалить")) } },
        dismissButton = { TextButton(onClick = { confirmTagDelete = null }) { Text(tr("Отмена")) } })
    // Создание собственного тега сохраняет его в общем каталоге; пользователь сможет выбирать его в новых записях.
    if (creatingTag) {
        var tagName by remember { mutableStateOf("") }
        var emoji by remember { mutableStateOf("✨") }
        val valid = TagCatalog.normalizedName(tagName).isNotBlank() &&
            tagName.none { it == ',' || it == ';' || it == '#' || it == '\n' }
        AlertDialog(onDismissRequest = { creatingTag = false },
            title = { Text(tr("Новый тег")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Тег сохранится в каталоге и станет доступен в редакторе записи и в фильтрах.",
                        style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = tagName, onValueChange = { tagName = it.take(24) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(tr("Название")) }, placeholder = { Text(tr("Например, прогулка")) })
                    Text("Выберите эмодзи", style = MaterialTheme.typography.titleSmall)
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TagCatalog.emojiChoices.forEach { option ->
                            FilterChip(selected = emoji == option, onClick = { emoji = option },
                                label = { Text(option) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { vm.createCatalogTag(tagName, emoji); creatingTag = false }, enabled = valid) {
                    Text(tr("Создать"))
                }
            },
            dismissButton = { TextButton(onClick = { creatingTag = false }) { Text(tr("Отмена")) } }
        )
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Язык и тема — настройки интерфейса; личные записи не переводятся и не пересохраняются.
            Text("Язык и оформление", style = MaterialTheme.typography.titleMedium)
            Text("Interface language / Язык интерфейса", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("ru" to "Русский", "en" to "English").forEach { (code, label) ->
                    FilterChip(selected = UiPreferences.language.value == code,
                        onClick = { UiPreferences.setLanguage(context, code) }, label = { Text(label) })
                }
            }
            Text("Тема оформления", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("system" to "Системная", "light" to "Светлая", "dark" to "Тёмная").forEach { (code, label) ->
                    FilterChip(selected = UiPreferences.theme.value == code,
                        onClick = { UiPreferences.setTheme(context, code) }, label = { Text(label) })
                }
            }
            Text("Данные дневника не меняются при переключении языка и темы.", style = MaterialTheme.typography.bodySmall)
        } }
        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Этот блок позволяет создать, изменить эмодзи/название и удалить повторно используемый тег.
            Text("Управление тегами", style = MaterialTheme.typography.titleMedium)
            Text("Здесь можно создать тег так же, как в редакторе записи, а потом менять его название и эмодзи.",
                style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { creatingTag = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr("Добавить тег"))
            }
            if (savedTags.isEmpty()) Text(tr("Теги пока не созданы"))
            savedTags.forEach { tag ->
                ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${tag.emoji} ${tag.name}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        IconButton(onClick = { changedTagName = tag.name; changedEmoji = tag.emoji; editingTag = tag }) {
                            Icon(Icons.Default.Edit, contentDescription = "Изменить тег")
                        }
                        IconButton(onClick = { confirmTagDelete = tag }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Удалить тег")
                        }
                    }
                }
            }
        } }
        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Здесь показаны свойства защиты данных и действие ручной блокировки дневника.
            Text("Приватность", style = MaterialTheme.typography.titleMedium)
            Text(tr("Нет разрешения INTERNET. База SQLCipher, ключ обёрнут Android Keystore (AES-GCM). Фото зашифрованы отдельно."))
            Text(tr("Скриншоты и содержимое окна недоступны в списке последних приложений (FLAG_SECURE)."))
            Text(tr("Вход: локальный PIN MoodAtlas (6 цифр), при наличии — биометрия Android. PIN не хранится в открытом виде; его проверяет HMAC-ключ Android Keystore. 5 ошибок — пауза 30 секунд."))
            OutlinedButton(onClick = { vm.pinFeedback.value = null; changePinDialog = true }) {
                Text(tr("Изменить PIN"))
            }
            Button(onClick = vm::signOut, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Default.Lock, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr("Выйти и заблокировать дневник"))
            }
            Text("Повторный вход — по PIN или биометрии. Записи остаются зашифрованными на телефоне.",
                style = MaterialTheme.typography.bodySmall)
        } }
        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.Fingerprint, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                // BiometricManager сообщает, настроен ли отпечаток; его регистрацию проводит только система Android.
                Text("Биометрия", style = MaterialTheme.typography.titleMedium)
            }
            val statusText = when (biometricStatus) {
                BiometricManager.BIOMETRIC_SUCCESS -> "Настроена — доступен биометрический вход"
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "Не настроена — добавьте отпечаток в Android"
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "Датчик отпечатка недоступен на этом устройстве"
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "Датчик временно недоступен"
                BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> "Требуется обновление безопасности устройства"
                else -> "Не удалось определить готовность биометрии"
            }
            Text("Статус: $statusText")
            Text("PIN MoodAtlas останется доступным. Для отпечатка Android может попросить установить отдельный системный PIN.",
                style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = onSetupBiometric, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Default.Fingerprint, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (biometricStatus == BiometricManager.BIOMETRIC_SUCCESS) "Открыть настройки отпечатка" else "Настроить отпечаток")
            }
            Text("Эмулятор: после регистрации откройте ⋮ → Fingerprint → Finger 1 → Touch Sensor.",
                style = MaterialTheme.typography.bodySmall)
        } }
        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Результат самопроверки отличает реальный ONNX-инференс от резервного классификатора.
            Text("Локальная модель", style = MaterialTheme.typography.titleMedium)
            Text("ONNX · русский и английский · ${vm.modelSize()} байт · 3 класса")
            val engine by vm.modelEngine.collectAsStateWithLifecycle()
            Text("Активный механизм: ${engine ?: "ещё не запускался"}")
            Text("Инференс: ${timing?.let { "%.2f мс".format(Locale.US, it) } ?: "нет замера"}")
            Text("Лёгкая модель по признакам слов. При проблеме ONNX используется офлайн-резерв; его результат не выдаётся за ONNX. Не медицинская диагностика.", fontSize = 12.sp)
            OutlinedButton(onClick = vm::evaluateModel, enabled = !runningTest) {
                Text(if (runningTest) "Проверка 60 фраз…" else "Проверить модель на 60 фразах")
            }
            if (report != null) {
                val result = report!!
                Text("На устройстве: ${result.correct}/${result.total} (${(result.correct * 100.0 / result.total).toInt()}%), ONNX: ${result.onnx}, резерв: ${result.fallback}")
                Text("Среднее время: %.2f мс · только синтетические примеры".format(java.util.Locale.US, result.averageMs),
                    style = MaterialTheme.typography.bodySmall)
            }
        } }
        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Настройки времени и дней передаются в WorkManager; уведомление может появиться приблизительно по расписанию.
            Text("Напоминание", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Около %02d:%02d, по выбранным дням".format(chosenHour, chosenMinute), Modifier.weight(1f))
                Switch(checked = reminders, onCheckedChange = { next ->
                    if (next && Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else { Reminders.setEnabled(context, next); reminders = next }
                })
            }
            Text("Время напоминания (WorkManager может задержать уведомление)", style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Часы", style = MaterialTheme.typography.labelMedium)
                IconButton(onClick = { chosenHour = (chosenHour + 23) % 24 }) { Icon(Icons.Default.Remove, "Минус час") }
                Text("%02d".format(chosenHour), style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = { chosenHour = (chosenHour + 1) % 24 }) { Icon(Icons.Default.Add, "Плюс час") }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Минуты", style = MaterialTheme.typography.labelMedium)
                IconButton(onClick = { chosenMinute = (chosenMinute + 55) % 60 }) { Icon(Icons.Default.Remove, "Минус пять минут") }
                Text("%02d".format(chosenMinute), style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = { chosenMinute = (chosenMinute + 5) % 60 }) { Icon(Icons.Default.Add, "Плюс пять минут") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс").forEachIndexed { index, name ->
                    val day = index + 1
                    FilterChip(selected = day in chosenDays, onClick = {
                        chosenDays = if (day in chosenDays && chosenDays.size > 1) chosenDays - day else chosenDays + day
                    }, label = { Text(name) })
                }
            }
            OutlinedButton(onClick = {
                Reminders.setSchedule(context, chosenHour, chosenMinute, chosenDays)
                vm.message.value = "Расписание напоминаний сохранено"
            }, modifier = Modifier.fillMaxWidth()) { Text(tr("Сохранить расписание")) }
            Text("Уведомление позволяет быстро записать текст без открытия приложения.", fontSize = 12.sp)
            OutlinedButton(onClick = { Reminders.show(context) }, enabled = reminders) {
                Text(tr("Показать тестовое уведомление сейчас"))
            }
        } }
        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // 1000 синтетических записей измеряют работу SQL на устройстве, но сами по себе не подтверждают плавность интерфейса.
            Text("Тест производительности", style = MaterialTheme.typography.titleMedium)
            Text("Добавляет 1000 тестовых записей с тегом benchmark и измеряет время вставки и SQL-агрегации. Используйте на тестовом устройстве.", fontSize = 12.sp)
            OutlinedButton(onClick = vm::runBenchmark) { Text(tr("Создать 1000 записей и измерить")) }
            TextButton(onClick = vm::clearBenchmark) { Text(tr("Удалить демонстрационные записи")) }
        } }
        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Upload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                // Экспорт предлагает выбрать системный файл и защищает содержимое парольной фразой.
                Text("Создать резервную копию", style = MaterialTheme.typography.titleMedium)
            }
            Text("Сохранить записи, фотографии и теги в один зашифрованный файл .mae.",
                style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { resetTransfer(); transferAction = "export" }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(tr("Создать резервную копию"))
            }
        } }
        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                // Импорт заменяет текущие записи только после отдельного согласия пользователя.
                Text("Восстановить из копии", style = MaterialTheme.typography.titleMedium)
            }
            Text("Импорт заменяет текущий дневник. Потребуются файл архива и парольная фраза.",
                style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = { resetTransfer(); transferAction = "import" }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(tr("Восстановить из копии"))
            }
            Text("Забытый пароль восстановить нельзя. Все операции выполняются без интернета.",
                style = MaterialTheme.typography.bodySmall)
        } }
    }
}
