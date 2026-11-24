package ru.moodatlas.ui

// Главный экран: список последних записей, поиск, фильтры, восстановление черновика, удаление с возможностью отмены.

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
/** Отображает последние записи, строку поиска, фильтр тональности/тегов и предложение восстановить черновик. */
internal fun HomeScreen(vm: DiaryViewModel) {
    // Список приходит из SQL с уже применёнными фильтрами; Compose не перебирает всю базу для поиска.
    val entries by vm.entries.collectAsStateWithLifecycle()
    val week by vm.week.collectAsStateWithLifecycle()
    val hasDraft by vm.hasSavedDraft.collectAsStateWithLifecycle()
    val screenError by vm.screenError.collectAsStateWithLifecycle()
    val search by vm.search.collectAsStateWithLifecycle()
    val filter by vm.toneFilter.collectAsStateWithLifecycle()
    val selectedTag by vm.tagFilter.collectAsStateWithLifecycle()
    val savedTags by vm.savedTags.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        // Незавершённый черновик можно продолжить или явно удалить; он не подменяет готовые записи.
        if (hasDraft) {
            var confirmDiscard by remember { mutableStateOf(false) }
            ElevatedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.EditNote, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (UiPreferences.language.value == "en") "An unsaved draft was found" else "Есть незавершённый черновик",
                            style = MaterialTheme.typography.titleSmall)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = vm::resumeDraft) { Text(if (UiPreferences.language.value == "en") "Continue" else "Продолжить") }
                        TextButton(onClick = { confirmDiscard = true }) { Text(if (UiPreferences.language.value == "en") "Discard" else "Удалить черновик") }
                    }
                }
            }
            if (confirmDiscard) AlertDialog(onDismissRequest = { confirmDiscard = false },
                title = { Text(tr("Удалить черновик?")) },
                text = { Text(tr("Несохранённый текст и выбранное фото будут удалены.")) },
                confirmButton = { TextButton(onClick = { vm.discardSavedDraft(); confirmDiscard = false }) { Text(tr("Удалить")) } },
                dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(tr("Отмена")) } })
        }

        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Spa, null, tint = MaterialTheme.colorScheme.primary)
                    Text("Место для ваших мыслей", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                Text("${week.size} из 7 дней этой недели с записями · локальное хранение",
                    style = MaterialTheme.typography.labelMedium)
                Text(tr("Как вы себя чувствуете сегодня? Запишите пару строк — только для себя."),
                    style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { vm.newEntry() }, contentPadding = PaddingValues(0.dp)) {
                    Text(tr("Новая запись")); Spacer(Modifier.width(4.dp))
                    Icon(Icons.Default.ArrowForward, null, Modifier.size(16.dp))
                }
            }
        }
        OutlinedTextField(value = search, onValueChange = vm::setSearch,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            shape = RoundedCornerShape(16.dp), singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, null) },
            placeholder = { Text(tr("Найти запись на любом языке")) })
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(99 to "Все", 1 to "Хорошо", 0 to "Ровно", -1 to "Плохо").forEach { (value, label) ->
                FilterChip(selected = filter == value, onClick = { vm.setToneFilter(value) },
                    label = { Text(tr(label)) }, shape = RoundedCornerShape(14.dp))
            }
        }
        if (savedTags.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = selectedTag.isEmpty(), onClick = { vm.setTagFilter("") },
                    label = { Text(tr("Все теги")) })
                savedTags.forEach { tag ->
                    FilterChip(selected = selectedTag == tag.name,
                        onClick = { vm.setTagFilter(if (selectedTag == tag.name) "" else tag.name) },
                        label = { Text("${tag.emoji} ${tag.name}") })
                }
            }
        }
        // При пустом результате экран показывает подсказку вместо пустого контейнера.
        if (entries.isEmpty()) {
            EmptyState(tr("Записей не найдено"), tr("Создайте первую запись или измените фильтр"))
        } else {
            Text("Мои записи · ${entries.size}", Modifier.padding(start = 18.dp, top = 12.dp, bottom = 6.dp),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(entries, key = { it.id }) { item ->
                    EntryCard(item, savedTags, onOpen = { vm.editEntry(item.id) }, onDelete = { vm.remove(item.id) })
                }
            }
        }
    }
}

@Composable
/** Показывает одну запись по уникальному ID и действия просмотра/удаления. */
internal fun EntryCard(item: Entry, savedTags: List<SavedTag>, onOpen: () -> Unit, onDelete: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen), shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.Top) {
            Box(Modifier.width(5.dp).height(70.dp).clip(CircleShape).background(colorFor(item.tone)))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item.day, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(10.dp))
                    Text(tr(MoodLogic.toneText(item.tone)), color = colorFor(item.tone), fontSize = 12.sp)
                }
                Spacer(Modifier.height(6.dp))
                Text(item.text, maxLines = 4, overflow = TextOverflow.Ellipsis)
                if (item.tags.isNotBlank()) {
                    val labels = MoodLogic.tags(item.tags).joinToString("  ") { name ->
                        "${savedTags.firstOrNull { it.name == name }?.emoji ?: "🏷️"} $name"
                    }
                    Text(labels, style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary)
                }
                if (item.photoFile != null) Text("Фото прикреплено", style = MaterialTheme.typography.labelSmall)
            }
            IconButton(onClick = onDelete) { Icon(Icons.Default.DeleteOutline, "Удалить") }
        }
    }
}

@Composable
/** Единое сообщение для пустого списка с понятной подсказкой пользователю. */
internal fun EmptyState(title: String, description: String) {
    Column(Modifier.fillMaxWidth().padding(42.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.Spa, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(description, style = MaterialTheme.typography.bodyMedium)
    }
}

