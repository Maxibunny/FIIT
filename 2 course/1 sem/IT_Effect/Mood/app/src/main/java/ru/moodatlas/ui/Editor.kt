package ru.moodatlas.ui

// Compose-редактор записи: текст, выбор настроения, фото, тегов и сохранение. Для новой записи используется ID=0, для редактирования — ID существующей строки.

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
/** Экран создания/редактирования: состояние текста, настроение, автоматический анализ, фото, теги и кнопка сохранения. */
internal fun Editor(vm: DiaryViewModel, pickPhoto: () -> Unit) {
    // Редактор наблюдает StateFlow из ViewModel: после изменения текста или настроения Compose обновляет только нужный интерфейс.
    val draft by vm.draft.collectAsStateWithLifecycle()
    val classifying by vm.classifying.collectAsStateWithLifecycle()
    val timing by vm.inferenceTime.collectAsStateWithLifecycle()
    val engine by vm.modelEngine.collectAsStateWithLifecycle()
    val authorized by vm.authorized.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    // Асинхронная загрузка фото не должна блокировать главный поток интерфейса.
    val photoBytes by produceState<ByteArray?>(initialValue = null, draft.photoFile, draft.photoBytes, authorized) {
        value = draft.photoBytes ?: vm.loadPhoto(draft.photoFile)
    }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(Icons.Default.DateRange, null, Modifier.padding(10.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Column {
                Text("${if (draft.id == 0L) "Новая запись" else "Редактирование"} · ${draft.day}", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                Text("Другую дату можно выбрать в календаре", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Текст ограничен 1000 символами; автоматический анализ после набора можно отменить ручным выбором настроения.
                Text("Как прошёл ваш день?", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                OutlinedTextField(value = draft.text, onValueChange = vm::updateText,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 170.dp),
                    shape = RoundedCornerShape(16.dp), minLines = 5, maxLines = 10,
                    placeholder = { Text(tr("Напишите несколько предложений на русском или английском…")) },
                    supportingText = { Text("${draft.text.length}/1000 · остаётся на телефоне") })
            }
        }
        ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Крупные варианты тональности записывают -1, 0 или +1 и отмечают ручной выбор.
                    Text("Настроение", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold)
                    Icon(Icons.Default.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary)
                }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(Triple(-1, "😔", "Плохо"), Triple(0, "😐", "Ровно"), Triple(1, "😊", "Хорошо"))
                        .forEach { (score, emoji, name) ->
                            val selected = draft.tone == score
                            Surface(modifier = Modifier.widthIn(min = 92.dp).heightIn(min = 82.dp)
                                .clickable { vm.setManualTone(score) },
                                shape = RoundedCornerShape(18.dp),
                                color = if (selected) colorFor(score).copy(alpha = .25f) else MaterialTheme.colorScheme.surfaceVariant,
                                border = androidx.compose.foundation.BorderStroke(
                                    if (selected) 2.dp else 1.dp,
                                    if (selected) colorFor(score) else MaterialTheme.colorScheme.outlineVariant)) {
                                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(emoji, fontSize = 25.sp)
                                    Text(tr(name), style = MaterialTheme.typography.labelLarge)
                                    if (selected) Icon(Icons.Default.CheckCircle, null,
                                        modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                }
                Text(if (classifying) "Анализируем на устройстве…" else if (draft.manualTone)
                    "Вы выбрали настроение вручную" else "Настроение определено автоматически",
                    style = MaterialTheme.typography.bodySmall)
                if (timing != null) Text("${engine ?: "Локально"} · %.2f мс".format(Locale.US, timing),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = vm::autoClassify, enabled = draft.text.isNotBlank()) {
                    Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("Определить по тексту заново"))
                }
            }
        }
        SavedTagSelector(vm)
        ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // У записи не более одного фото. Перед попаданием в хранилище оно шифруется через LocalVault.
                Text("Фото на память", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                Text("До одной фотографии, хранится зашифрованной", style = MaterialTheme.typography.bodySmall)
                val thumbnail by produceState<ImageBitmap?>(initialValue = null, photoBytes) {
                    value = withContext(Dispatchers.Default) {
                        photoBytes?.let { bytes -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
                    }
                }
                if (thumbnail != null) {
                    androidx.compose.foundation.Image(bitmap = thumbnail!!, contentDescription = "Фото записи",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(176.dp).clip(RoundedCornerShape(16.dp)))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = pickPhoto) {
                        Icon(Icons.Default.Image, null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (photoBytes == null) "Выбрать фото" else "Заменить фото")
                    }
                    if (draft.photoFile != null || draft.photoBytes != null) {
                        TextButton(onClick = vm::removePhoto) { Text(tr("Убрать фото")) }
                    }
                }
            }
        }
        // Сохранение новой записи и редактирование используют один экран, но разные операции DAO по ID.
        Button(onClick = vm::save, enabled = draft.text.isNotBlank() && !loading,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = RoundedCornerShape(18.dp)) {
            Icon(Icons.Default.Check, null)
            Spacer(Modifier.width(8.dp))
            Text(if (loading) "Сохранение…" else if (draft.id == 0L) "Добавить запись" else "Сохранить изменения")
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
/** Отображает каталог тегов как переключаемые чипы; позволяет создать новый тег с эмодзи и выбрать его для текущей записи. */
internal fun SavedTagSelector(vm: DiaryViewModel) {
    // Каталог тегов реактивно поступает из Room; выбранные теги текущей записи хранятся отдельно в черновике.
    val savedTags by vm.savedTags.collectAsStateWithLifecycle()
    val draft by vm.draft.collectAsStateWithLifecycle()
    val selected = remember(draft.tags) { MoodLogic.tags(draft.tags) }
    var showCreateDialog by remember { mutableStateOf(false) }
    ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Теги", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                Text("${selected.size}/8", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium)
            }
            Text("Выберите подходящие или создайте свой — вводить их каждый раз не нужно",
                style = MaterialTheme.typography.bodySmall)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                savedTags.forEach { tag ->
                    FilterChip(selected = tag.name in selected,
                        onClick = { vm.toggleDraftTag(tag.name) },
                        label = { Text("${tag.emoji} ${tag.name}") }, shape = RoundedCornerShape(14.dp))
                }
            }
            OutlinedButton(onClick = { showCreateDialog = true }) {
                Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr("Создать свой тег"))
            }
        }
    }
    // Созданный здесь тег будет сразу выбран для текущей записи; создание тега из настроек так не делает.
    if (showCreateDialog) {
        var tagName by remember { mutableStateOf("") }
        var emoji by remember { mutableStateOf("✨") }
        val valid = TagCatalog.normalizedName(tagName).isNotBlank() &&
            tagName.none { it == ',' || it == ';' || it == '#' || it == '\n' }
        AlertDialog(onDismissRequest = { showCreateDialog = false },
            title = { Text(tr("Новый тег")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(value = tagName, onValueChange = { tagName = it.take(24) },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                        label = { Text(tr("Название")) }, placeholder = { Text(tr("Например, прогулка")) })
                    Text("Выберите эмодзи", style = MaterialTheme.typography.titleSmall)
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TagCatalog.emojiChoices.forEach { option ->
                            FilterChip(selected = emoji == option, onClick = { emoji = option },
                                label = { Text(option, fontSize = 20.sp) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { vm.createSavedTag(tagName, emoji); showCreateDialog = false },
                    enabled = valid) { Text(tr("Создать")) }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text(tr("Отмена")) } }
        )
    }
}

