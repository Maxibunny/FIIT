package com.example.arrabbitgarden.ui

import com.example.arrabbitgarden.core.*
import com.example.arrabbitgarden.graphics.*
import com.example.arrabbitgarden.tracking.OptionalPlaneTracker
import com.example.arrabbitgarden.data.GardenStorage
import com.example.arrabbitgarden.geo.OptionalGeoRecorder

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.arrabbitgarden.databinding.ActivityHistoryBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** История показывает реальные сохранённые счётчики, не демонстрационные данные. */
class HistoryActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val storage = GardenStorage(this)
        val rabbits = storage.load()
        val events = storage.loadEvents()
        val total = rabbits.sumOf { it.feedings }
        // Даже после удаления всех кроликов история продолжает отображаться.
        binding.historyText.text = buildString {
            append("Кроликов сейчас: ${rabbits.size}\nВсего кормлений текущих кроликов: $total\n\n")
            if (rabbits.isEmpty()) append("Сейчас кроликов нет. Добавь нового в AR.\n\n")
            rabbits.forEach {
                append("Кролик №${it.id}\n")
                append("  Кормлений: ${it.feedings}\n")
                if (it.latitude != null && it.longitude != null)
                    append("  GPS-метка: ${"%.6f".format(it.latitude)}, ${"%.6f".format(it.longitude)}\n")
                append("  Дом: u=${"%.3f".format(it.home.u)}, v=${"%.3f".format(it.home.v)}\n\n")
            }
            append("История действий (последние 30 событий):\n")
            val formatter = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
            if (events.isEmpty()) append("Событий пока нет.\n")
            events.takeLast(30).asReversed().forEach { event ->
                val action = when (event.kind) {
                    GardenEvent.Kind.SPAWN -> "поставлен кролик №${event.rabbitId}"
                    GardenEvent.Kind.GRASS -> "брошена трава для кролика №${event.rabbitId}"
                    GardenEvent.Kind.FED -> "покормлен кролик №${event.rabbitId}"
                    GardenEvent.Kind.RETURNED -> "кролик №${event.rabbitId} вернулся домой"
                    GardenEvent.Kind.PHOTO -> "сохранено AR-фото"
                    GardenEvent.Kind.DELETE -> "удалён кролик №${event.rabbitId}"
                }
                append("${formatter.format(Date(event.timestampUtcMs))} — $action\n")
            }
        }
        binding.doneButton.setOnClickListener { finish() }
    }
}
