package ru.moodatlas.ui

// Корневой Compose-интерфейс: MaterialTheme, навигация между экранами, общие уведомления об ошибках и блокировка дневника.

import android.app.Activity
import android.Manifest
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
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

internal val positive = Color(0xFF73B694)
internal val neutral = Color(0xFFF2C86A)
internal val negative = Color(0xFFE38B85)
internal val monthNames = listOf("январь","февраль","март","апрель","май","июнь","июль","август","сентябрь","октябрь","ноябрь","декабрь")
/** Возвращает цвет отрицательного, нейтрального либо положительного настроения. */
internal fun colorFor(tone: Int) = when(tone) { -1 -> negative; 1 -> positive; else -> neutral }
/** Определяет цвет среднего значения на основе порогов ±0,25. */
internal fun scoreColor(score: Double) = if (score > .25) positive else if (score < -.25) negative else neutral
/** Форматирует заголовок месяца и года для календаря. */
internal fun readableMonth(month: YearMonth) = "${monthNames[month.monthValue - 1].replaceFirstChar { it.uppercase() }} ${month.year}"

@Composable
/** Создаёт MaterialTheme, основную навигацию, общий экран ошибки и экран авторизации при блокировке. */
fun MoodApp(vm: DiaryViewModel, onBiometric: () -> Unit, biometricStatus: Int,
            onSetupBiometric: () -> Unit, onLegacyVerify: () -> Unit, pickPhoto: () -> Unit,
            export: (String) -> Unit, import: (String) -> Unit) {
    val contextForPreferences = LocalContext.current
    // Настройки языка и темы читаются один раз, когда контекст Android становится доступным.
    LaunchedEffect(contextForPreferences) { UiPreferences.load(contextForPreferences) }
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val dark = when (UiPreferences.theme.value) {
        "dark" -> true; "light" -> false; else -> systemDark
    }
    val currentView = LocalView.current
    SideEffect {
        (contextForPreferences as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, currentView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(colorScheme = if (dark) darkColorScheme(
        primary = Color(0xFF90D3B5), primaryContainer = Color(0xFF204939),
        surface = Color(0xFF14211B), background = Color(0xFF101A16),
        surfaceVariant = Color(0xFF24362D))
        else lightColorScheme(
            primary = Color(0xFF237B5A), primaryContainer = Color(0xFFDDF2E7),
            surface = Color(0xFFFFFDF9), background = Color(0xFFF5F6F1),
            surfaceVariant = Color(0xFFEAF1EA))) {
        // Экран навигации зависит от авторизации: пока дневник закрыт, личные компоненты не рисуются.
        val auth by vm.authorized.collectAsStateWithLifecycle()
        val loading by vm.loading.collectAsStateWithLifecycle()
        val page by vm.page.collectAsStateWithLifecycle()
        val error by vm.error.collectAsStateWithLifecycle()
        val screenError by vm.screenError.collectAsStateWithLifecycle()
        val message by vm.message.collectAsStateWithLifecycle()
        val snackbarHost = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        var airplane by remember { mutableStateOf(Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0) }
        DisposableEffect(context) {
            val receiver = object : BroadcastReceiver() {
                /** Реагирует на сообщение Android о выключенном/включённом авиарежиме и обновляет индикатор. */
                override fun onReceive(c: Context, intent: Intent) {
                    airplane = Settings.Global.getInt(c.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
                }
            }
            ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_AIRPLANE_MODE_CHANGED), ContextCompat.RECEIVER_EXPORTED)
            onDispose { context.unregisterReceiver(receiver) }
        }
        // Общие ошибки показываются через Snackbar и снимаются из ViewModel после отображения.
        LaunchedEffect(error) { error?.let { snackbarHost.showSnackbar(it, withDismissAction = true); vm.dismissError() } }
        LaunchedEffect(message) { message?.let { snackbarHost.showSnackbar(it); vm.dismissMessage() } }
        LaunchedEffect(vm) {
            vm.deleted.collect { item ->
                if (snackbarHost.showSnackbar("Запись удалена", "Отменить", withDismissAction = true,
                        duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) vm.undo(item)
                else vm.finalizeDelete(item)
            }
        }
        BackHandler(enabled = auth && page != "home") { vm.back() }
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHost) },
            topBar = {
                Surface(tonalElevation = 1.dp, color = MaterialTheme.colorScheme.surface) {
                    Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (page in listOf("edit", "day") && auth) IconButton(onClick = vm::back) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                        }
                        Column(Modifier.weight(1f)) {
                            Text(tr(if (!auth) "MoodAtlas" else when(page) {
                                "edit" -> "Запись"; "day" -> "Записи за день"; "calendar" -> "Календарь"; "stats" -> "Итоги месяца";
                                "settings" -> "Приватность"; else -> "Мой дневник"
                            }), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (auth && page == "home") Text("Всё остаётся на этом устройстве", style = MaterialTheme.typography.labelSmall)
                        }
                        if (auth && page != "edit") IconButton(onClick = vm::signOut) {
                            Icon(Icons.Default.Lock, contentDescription = "Заблокировать дневник",
                                tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            },
            bottomBar = {
                // Нижнее меню показывается только после входа и вне редактора; кнопка «Назад» имеет отдельный маршрут.
                if (auth && page != "edit") NavigationBar {
                    val tabs = listOf(Triple("home", "Записи", Icons.Default.Book),
                        Triple("calendar", "Календарь", Icons.Default.DateRange),
                        Triple("stats", "Итоги", Icons.Default.BarChart),
                        Triple("settings", "Настройки", Icons.Default.Settings))
                    tabs.forEach { (key, label, icon) ->
                        NavigationBarItem(selected = page == key || (key == "calendar" && page == "day"), onClick = { vm.setPage(key) },
                            icon = { Icon(icon, contentDescription = label) }, label = { Text(tr(label), fontSize = 11.sp) })
                    }
                }
            },
            floatingActionButton = {
                if (auth && page == "home") FloatingActionButton(onClick = { vm.newEntry() }) {
                    Icon(Icons.Default.Add, contentDescription = "Новая запись")
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(padding)) {
                if (!auth) {
                    AccessScreen(vm, onBiometric, biometricStatus == BiometricManager.BIOMETRIC_SUCCESS, onLegacyVerify)
                } else when(page) {
                    "edit" -> Editor(vm, pickPhoto)
                    "calendar" -> CalendarScreen(vm)
                    "day" -> DayScreen(vm)
                    "stats" -> StatsScreen(vm)
                    "settings" -> SettingsScreen(vm, export, import, biometricStatus, onSetupBiometric)
                    else -> HomeScreen(vm)
                }
                if (auth && screenError != null && page == "home") {
                    ElevatedCard(Modifier.fillMaxWidth().padding(12.dp).align(Alignment.TopCenter)) {
                        Column(Modifier.padding(14.dp)) {
                            Text("Ошибка: $screenError", color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = vm::dismissError) { Text(tr("Закрыть")) }
                        }
                    }
                }
                if (airplane && auth) Surface(Modifier.align(Alignment.TopCenter).fillMaxWidth(), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text("Авиарежим: приложение работает полностью офлайн", Modifier.padding(6.dp),
                        style = MaterialTheme.typography.labelSmall)
                }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
        }
    }
}

