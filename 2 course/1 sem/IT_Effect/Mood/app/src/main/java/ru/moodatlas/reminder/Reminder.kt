package ru.moodatlas.reminder

// Напоминания о дневнике через WorkManager. Уведомление поддерживает быстрый ответ RemoteInput, который сохраняется в локальной базе без сети.

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ru.moodatlas.MainActivity
import ru.moodatlas.R
import ru.moodatlas.data.EntryDraft
import ru.moodatlas.data.DiaryRepository
import ru.moodatlas.ml.RussianMoodModel
import ru.moodatlas.security.LocalVault
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/** Настройки расписания уведомлений и отправка системного напоминания без сетевых запросов. */
object Reminders {
    const val REPLY = "mood.reply"
    private const val WORK = "daily_mood_reminder"
    private const val CHANNEL = "moodatlas_daily"
    /** Открывает приватные настройки времени и дней недели; текст личных записей сюда не записывается. */
    private fun prefs(context: Context) = context.getSharedPreferences("reminder", Context.MODE_PRIVATE)
    /** Читает флаг включённых напоминаний. */
    fun enabled(context: Context) = prefs(context).getBoolean("enabled", false)
    /** Получает часы уведомления с ограничением диапазона 0–23. */
    fun hour(context: Context) = prefs(context).getInt("hour", 20).coerceIn(0, 23)
    /** Получает минуты уведомления с ограничением диапазона 0–59. */
    fun minute(context: Context) = prefs(context).getInt("minute", 0).coerceIn(0, 59)
    
    /** Возвращает выбранные ISO-дни недели (понедельник=1, воскресенье=7). */
    fun days(context: Context): Set<Int> = prefs(context).getString("days", "1,2,3,4,5,6,7")!!
        .split(',').mapNotNull { it.toIntOrNull()?.takeIf { n -> n in 1..7 } }.toSet()
    
    /** Сохраняет время и дни недели, затем обновляет задание WorkManager при включённых напоминаниях. */
    fun setSchedule(context: Context, hour: Int, minute: Int, selectedDays: Set<Int>) {
        require(hour in 0..23 && minute in 0..59 && selectedDays.isNotEmpty())
        require(selectedDays.all { it in 1..7 })
        prefs(context).edit().putInt("hour", hour).putInt("minute", minute)
            .putString("days", selectedDays.sorted().joinToString(",")).apply()
        if (enabled(context)) schedule(context)
    }
    
    /** Включает периодическое задание или отменяет его при выключении. */
    fun setEnabled(context: Context, yes: Boolean) {
        prefs(context).edit().putBoolean("enabled", yes).apply()
        if (yes) schedule(context) else WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }
    
    /** Вычисляет ближайшее время запуска и ставит периодическую задачу; Android может отложить её ради экономии энергии. */
    private fun schedule(context: Context) {
        val now = LocalDateTime.now()
        val today = now.toLocalDate().atTime(LocalTime.of(hour(context), minute(context)))
        val next = if (now.isBefore(today)) today else today.plusDays(1)
        // WorkManager обеспечивает периодичность, но не гарантирует запуск ровно в выбранную минуту.
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(Duration.between(now, next)).build()
        
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }
    
    /** Создаёт локальное уведомление с кнопкой быстрого ответа RemoteInput и скрытым текстом на экране блокировки. */
    fun show(context: Context) {
        if (!enabled(context) || (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)) return
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        notificationManager.createNotificationChannel(NotificationChannel(CHANNEL, "Напоминание о настроении", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val replyIntent = Intent(context, QuickReplyReceiver::class.java)
        val reply = PendingIntent.getBroadcast(context, 1, replyIntent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val remote = RemoteInput.Builder(REPLY).setLabel("Короткая запись...").build()
        val action = NotificationCompat.Action.Builder(android.R.drawable.ic_menu_edit, "Записать", reply)
            .addRemoteInput(remote).build()
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_edit)
            .setContentTitle("Как прошёл день?")
            .setContentText("Запись можно сделать прямо из уведомления")
            .setContentIntent(open).setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .addAction(action).build()
        notificationManager.notify(216, notification)
    }
}

/** Фоновый исполнитель WorkManager: сверяет текущий день недели с настройками. */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    
    /** При совпадении дня показывает уведомление и возвращает успешный результат WorkManager. */
    override suspend fun doWork(): Result {
        if (LocalDateTime.now().dayOfWeek.value in Reminders.days(applicationContext))
            Reminders.show(applicationContext)
        return Result.success()
    }
}

/** Принимает текст быстрого ответа непосредственно из системного уведомления. */
class QuickReplyReceiver : BroadcastReceiver() {
    
    /** Получает до 1000 символов, через goAsync сохраняет запись в SQLCipher и локально определяет её настроение. */
    override fun onReceive(context: Context, intent: Intent) {
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Reminders.REPLY)?.toString()?.trim()
            ?.take(1000).orEmpty()
        if (text.isEmpty()) return
        // BroadcastReceiver передаёт работу корутине; goAsync не даёт системе завершить приём до сохранения записи.
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val vault = LocalVault(context)
                val db = vault.openDatabase()
                try {
                    val prediction = RussianMoodModel(context).predict(text)
                    DiaryRepository(context, vault, db).save(EntryDraft(text = text, tone = prediction.tone))
                } finally { db.close() }
                context.getSystemService(NotificationManager::class.java).cancel(216)
            } catch (_: Exception) {
                
            } finally { result.finish() }
        }
    }
}
