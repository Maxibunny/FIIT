package ru.moodatlas.ui

// Календарь месяца и экран выбранного дня. Цвет и число записей берутся из SQL-агрегатов; открытие даты не создаёт запись автоматически.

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
/** Рисует переключатель месяцев и меняет смещение даты во ViewModel. */
internal fun MonthSelector(vm: DiaryViewModel) {
    val offset by vm.monthOffset.collectAsStateWithLifecycle()
    val month = YearMonth.now().plusMonths(offset.toLong())
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        IconButton(onClick = { vm.changeMonth(-1) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Предыдущий месяц") }
        Text(readableMonth(month), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = { vm.changeMonth(1) }, enabled = offset < 12) { Icon(Icons.Default.ArrowForward, "Следующий месяц") }
    }
}

@Composable
/** Строит сетку месяца из SQL-агрегатов: цвет средней тональности, число записей, обводка текущего дня. */
internal fun CalendarScreen(vm: DiaryViewModel) {
    val offset by vm.monthOffset.collectAsStateWithLifecycle()
    val month = YearMonth.now().plusMonths(offset.toLong())
    val data by vm.month.collectAsStateWithLifecycle()
    val scores = remember(data) { data.associateBy { it.day } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        MonthSelector(vm)
        Text("Нажмите на дату, чтобы посмотреть записи или добавить новую",
            style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth()) { listOf("Пн","Вт","Ср","Чт","Пт","Сб","Вс").forEach {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(it, style = MaterialTheme.typography.labelSmall) }
        } }
        // Количество пустых ячеек в начале месяца зависит от дня недели первого числа; понедельник = начало строки.
        val start = month.atDay(1).dayOfWeek.value - 1
        val days = month.lengthOfMonth()
        val cells = start + days
        repeat((cells + 6) / 7) { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(7) { col ->
                    val day = row * 7 + col - start + 1
                    val dayString = if (day in 1..days) month.atDay(day).toString() else ""
                    val agg = scores[dayString]
                    val isToday = dayString == LocalDate.now().toString()
                    val shape = RoundedCornerShape(11.dp)
                    val fill = when {
                        dayString.isEmpty() -> MaterialTheme.colorScheme.surface
                        agg != null -> scoreColor(agg.score).copy(alpha = .72f)
                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .22f)
                    }
                    val outline = when {
                        isToday -> MaterialTheme.colorScheme.primary
                        agg != null -> MaterialTheme.colorScheme.outline.copy(alpha = .55f)
                        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = .85f)
                    }
                    // Для сегодняшнего дня более толстая рамка; для остальных дат ровный контур 1 dp независимо от наличия записи.
                    val outlineWidth = if (isToday) 2.dp else 1.dp
                    Box(Modifier.weight(1f).height(52.dp)
                        .clip(shape)
                        .border(outlineWidth, outline, shape)
                        .background(fill)
                        .then(if (dayString.isNotEmpty()) Modifier.clickable { vm.openDay(dayString) } else Modifier),
                        contentAlignment = Alignment.Center) {
                        if (dayString.isNotEmpty()) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(day.toString(), color = if (agg != null) Color(0xFF202D28) else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (dayString == LocalDate.now().toString()) FontWeight.Bold else FontWeight.Normal)
                            if (agg != null) Text("${agg.count}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF202D28))
                        }
                    }
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(-1 to "Плохо", 0 to "Нейтрально", 1 to "Хорошо").forEach { (tone, caption) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).background(colorFor(tone), CircleShape))
                    Spacer(Modifier.width(5.dp)); Text(caption, fontSize = 11.sp)
                }
            }
        }
        if (data.isEmpty()) EmptyState("За этот месяц пока нет записей", "Выберите дату на календаре")
    }
}

@Composable
/** Открывает все записи выбранного числа; редактирование работает по ID, кнопка добавления создаёт новую строку. */
internal fun DayScreen(vm: DiaryViewModel) {
    val day by vm.selectedDay.collectAsStateWithLifecycle()
    val rows by vm.dayEntries.collectAsStateWithLifecycle()
    val savedTags by vm.savedTags.collectAsStateWithLifecycle()
    val busy by vm.loading.collectAsStateWithLifecycle()
    val friendly = remember(day) {
        runCatching { LocalDate.parse(day).format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ru"))) }
            .getOrDefault(day)
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(friendly, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(if (rows.isEmpty()) "За этот день ещё нет записей" else
                    "Записей за день: ${rows.size}. Нажмите на любую, чтобы отредактировать только её.",
                    style = MaterialTheme.typography.bodyMedium)
                Button(onClick = { vm.newEntry(day, fromDay = true) }, enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Icon(Icons.Default.Add, null)
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Добавить ещё запись"))
                }
            }
        }
        if (rows.isEmpty()) {
            EmptyState("Пока пусто", "Добавьте воспоминание или вернитесь в календарь")
        } else {
            Text("Все записи за выбранный день", style = MaterialTheme.typography.titleSmall)
            LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(rows, key = { it.id }) { row ->
                    EntryCard(row, savedTags, onOpen = { vm.editEntry(row.id) }, onDelete = { vm.remove(row.id) })
                }
            }
        }
    }
}

