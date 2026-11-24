package ru.moodatlas.ui

// Недельная и месячная статистика: диаграммы, подсчёты записей, сравнение месяцев и распределение настроений по тегам.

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
/** Показывает долю одной из тональностей с числом записей и полосой прогресса. */
internal fun MoodDistribution(label: String, count: Int, total: Int, tone: Int) {
    val share = if (total > 0) count.toFloat() / total else 0f
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text("$count · ${InsightLogic.percentage(count, total)}%", style = MaterialTheme.typography.labelLarge)
        }
        LinearProgressIndicator(progress = { share }, modifier = Modifier.fillMaxWidth().height(9.dp)
            .clip(RoundedCornerShape(10.dp)), color = colorFor(tone),
            trackColor = MaterialTheme.colorScheme.surfaceVariant)
    }
}

@Composable
/** Небольшая карточка числового показателя месяца. */
internal fun InsightTile(caption: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.70f)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary, maxLines = 1)
            Text(caption, style = MaterialTheme.typography.labelSmall,
                maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
/** Собирает SQL-агрегаты недели и месяца, сравнения, серии дней и распределения по тегам. */
internal fun StatsScreen(vm: DiaryViewModel) {
    val week by vm.week.collectAsStateWithLifecycle()
    val previous by vm.previousTotals.collectAsStateWithLifecycle()
    val weekdays by vm.weekday.collectAsStateWithLifecycle()
    val tagMoods by vm.tagMoods.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val totals by vm.totals.collectAsStateWithLifecycle()
    val insight by vm.insights.collectAsStateWithLifecycle()
    val offset by vm.monthOffset.collectAsStateWithLifecycle()
    val selected = YearMonth.now().plusMonths(offset.toLong())
    val recordedDays = month.map { it.day }
    // Серия дней рассчитывается по уникальным датам, а не по числу заметок: две записи за день учитываются как один день.
    val streak = remember(recordedDays) { InsightLogic.longestStreak(recordedDays) }
    val best = month.maxWithOrNull(compareBy<DailyAggregate> { it.score }.thenByDescending { it.day })
    val worst = month.minWithOrNull(compareBy<DailyAggregate> { it.score }.thenBy { it.day })
    val busiest = month.maxWithOrNull(compareBy<DailyAggregate> { it.count }.thenByDescending { it.day })
    // Доля активных дней не зависит от числа записей за каждый из этих дней.
    val coverage = InsightLogic.percentage(insight.activeDays, selected.lengthOfMonth())
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        MonthSelector(vm)
        Text("Ваш месяц в цифрах", style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InsightTile("Записей", "${insight.entriesCount}", Modifier.weight(1f))
            InsightTile("Дней с записями", "${insight.activeDays}", Modifier.weight(1f))
            InsightTile("Серия дней", "$streak", Modifier.weight(1f))
        }
        if (totals.total == 0) {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("В этом месяце ещё нет записей", style = MaterialTheme.typography.titleMedium)
                    Text(tr("Заполните календарь, чтобы увидеть динамику, настроение и активность."))
                    Button(onClick = { vm.newEntry() }) { Text(tr("Создать запись")) }
                }
            }
        } else {
            ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Количество каждой тональности уже подсчитано SQL-запросом, UI лишь строит индикаторы.
                    Text("Баланс настроений", style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold)
                    Text(InsightLogic.moodLabel(insight.averageTone),
                        style = MaterialTheme.typography.bodyMedium)
                    Text("Средняя оценка: ${"%+.2f".format(Locale.US, insight.averageTone)} из диапазона −1…+1",
                        style = MaterialTheme.typography.labelMedium)
                    MoodDistribution("😊 Позитивные", totals.positive, totals.total, 1)
                    MoodDistribution("😐 Нейтральные", totals.neutral, totals.total, 0)
                    MoodDistribution("😔 Негативные", totals.negative, totals.total, -1)
                }
            }
            ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Привычка вести дневник", style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold)
                    Text("Заполнено $coverage% календарных дней (${insight.activeDays} из ${selected.lengthOfMonth()})")
                    LinearProgressIndicator(progress = { coverage / 100f },
                        modifier = Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(8.dp)))
                    Text("Самая длинная серия дней с записями: $streak")
                    if (busiest != null) Text("Самый насыщенный день: ${busiest.day} (${busiest.count} зап.)")
                }
            }
        }
        ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (UiPreferences.language.value == "en") "Compared with the previous month" else "Сравнение с прошлым месяцем",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                val diff = totals.total - previous.total
                Text(if (previous.total == 0) "В прошлом месяце записей не было"
                    else "${if (diff > 0) "+" else ""}$diff записей относительно прошлого месяца (${previous.total})")
                Text("Сравнение количества записей, а не медицинского состояния.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        if (weekdays.isNotEmpty()) ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Настроение по дням недели", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                val names = listOf("Вс", "Пн", "Вт", "Ср", "Чт", "Пт", "Сб")
                weekdays.sortedBy { (it.weekday + 6) % 7 }.forEach { day ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(names[day.weekday], Modifier.width(35.dp), style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.width(6.dp))
                        LinearProgressIndicator(progress = { day.positive.toFloat() / day.total },
                            modifier = Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(8.dp)),
                            color = positive, trackColor = MaterialTheme.colorScheme.surfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        Text("${day.positive}/${day.total}", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Text("Зелёный = доля позитивных записей за соответствующий день недели.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        if (tagMoods.isNotEmpty()) ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Для тегов DAO заранее отдаёт количество положительных, нейтральных и отрицательных записей.
                Text("Теги и настроение", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                tagMoods.forEach { tag ->
                    Text("${tag.emoji} ${tag.name} · ${tag.count} записей", style = MaterialTheme.typography.bodyMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("😊 ${tag.positive}", style = MaterialTheme.typography.labelMedium)
                        Text("😐 ${tag.neutral}", style = MaterialTheme.typography.labelMedium)
                        Text("😔 ${tag.negative}", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        ChartPanel("Динамика за месяц", month, selected.atDay(1), selected.lengthOfMonth())
        if (month.isNotEmpty()) {
            ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Заметные дни", style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold)
                    if (best != null) Text("Наивысшая оценка: ${best.day} · средняя оценка ${"%+.2f".format(Locale.US, best.score)}")
                    if (worst != null) Text("Самая низкая оценка: ${worst.day} · средняя оценка ${"%+.2f".format(Locale.US, worst.score)}")
                    Text("Оценки основаны на записях, а не на медицинских показателях.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        ChartPanel("Текущая неделя (пн–вс)", week, MoodLogic.startOfWeek(LocalDate.now()), 7)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
/** Рисует график по уже агрегированным данным: вычисление статистики остаётся в SQL, не в Compose. */
internal fun ChartPanel(title: String, points: List<DailyAggregate>, start: LocalDate, count: Int) {
    // Карта day→агрегат позволяет рисовать график по датам без повторного перебора всех точек для каждого дня.
    val indexed = remember(points) { points.associateBy { it.day } }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            if (points.isEmpty()) Text("Нет записей для построения графика", style = MaterialTheme.typography.bodyMedium)
            else Canvas(Modifier.fillMaxWidth().height(146.dp)) {
                val w = size.width; val h = size.height
                val middle = h / 2
                drawLine(Color.Gray.copy(alpha = .45f), Offset(0f, middle), Offset(w, middle), strokeWidth = 2f)
                val path = Path(); var began = false
                repeat(count) { i ->
                    val date = start.plusDays(i.toLong()).toString()
                    val agg = indexed[date]
                    if (agg == null) { began = false }
                    else {
                        val x = if (count <= 1) 0f else i.toFloat() / (count - 1) * w
                        val y = middle - agg.score.coerceIn(-1.0, 1.0).toFloat() * (h * .40f)
                        if (!began) path.moveTo(x, y) else path.lineTo(x, y)
                        began = true
                        drawCircle(scoreColor(agg.score), 5.dp.toPx(), Offset(x, y))
                    }
                }
                drawPath(path, Color(0xFF4F9577), style = Stroke(width = 3.dp.toPx()))
            }
            Spacer(Modifier.height(6.dp))
            Text("Верх = позитивно · середина = нейтрально · низ = негативно", fontSize = 11.sp)
        }
    }
}

