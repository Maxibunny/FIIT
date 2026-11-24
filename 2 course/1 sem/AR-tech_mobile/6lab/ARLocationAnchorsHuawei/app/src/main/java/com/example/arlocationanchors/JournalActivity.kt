package com.example.arlocationanchors

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import com.example.arlocationanchors.databinding.ActivityJournalBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Журнал всех меток: поиск, категории, подробности, фокус для AR, редактирование и удаление. */
class JournalActivity : AppCompatActivity() {
    companion object { const val EXTRA_ANCHOR_ID = "open_anchor_id" }
    private lateinit var binding: ActivityJournalBinding
    private lateinit var database: AnchorDatabase
    private lateinit var settings: AppSettings
    private val rows = mutableListOf<GeoAnchor>()
    private val date = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
    private lateinit var adapter: ArrayAdapter<GeoAnchor>
    private var all = emptyList<GeoAnchor>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityJournalBinding.inflate(layoutInflater)
        setContentView(binding.root)
        database = AnchorDatabase(this)
        settings = AppSettings(this)
        binding.backButton.setOnClickListener { finish() }

        adapter = object : ArrayAdapter<GeoAnchor>(this, android.R.layout.simple_list_item_1, rows) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val item = getItem(position)!!
                val root = (convertView as? LinearLayout) ?: createCard()
                val title = root.findViewWithTag<TextView>("title")
                val subtitle = root.findViewWithTag<TextView>("subtitle")
                val type = AnchorCategory.of(item.category)
                val focused = settings.selectedId == item.id
                title.text = "${type.symbol}  ${item.name}" + if (focused) "  ·  В ФОКУСЕ" else ""
                title.setTextColor(type.color)
                subtitle.text = "${type.label} · ${date.format(Date(item.createdAt))}" +
                    (if (item.hidden) " · скрыта в AR" else "") +
                    " · зона %.0f м".format(Locale.US, item.zoneRadiusMeters) +
                    " · ${when {
                        item.placementKind == "arcore" -> "ARCore привязка (сессия)"
                        item.placed -> "кролик сохранён"
                        else -> "ожидает размещения"
                    }}" +
                    "\n%.6f, %.6f".format(Locale.US, item.latitude, item.longitude)
                root.backgroundTintList = android.content.res.ColorStateList.valueOf(
                    if (focused) 0xFF233D48.toInt() else 0xFF192831.toInt()
                )
                return root
            }
        }
        binding.journalList.adapter = adapter
        binding.journalList.setOnItemClickListener { _, _, position, _ -> showDetails(rows[position]) }
        binding.searchField.doAfterTextChanged { applyFilter() }
        binding.filterSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            listOf("Все категории") + AnchorCategory.entries.map { it.label })
        binding.filterSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) = applyFilter()
        }
        binding.clearFocusButton.setOnClickListener {
            settings.selectedId = -1L
            reload()
        }
        reload()
        // Камера может передать ID нажатого пина; сразу открываем подробную карточку.
        val opened = intent.getLongExtra(EXTRA_ANCHOR_ID, -1L)
        if (opened != -1L) database.getById(opened)?.let { a ->
            binding.journalList.post { showDetails(a) }
        }
    }

    private fun createCard(): LinearLayout {
        val padding = (13 * resources.displayMetrics.density).toInt()
        val margin = (5 * resources.displayMetrics.density).toInt()
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
            val params = android.widget.AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            layoutParams = params
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = padding.toFloat()
                setColor(0xFF192831.toInt())
            }
            addView(TextView(context).apply {
                tag = "title"; textSize = 16f; typeface = Typeface.DEFAULT_BOLD
            })
            addView(TextView(context).apply {
                tag = "subtitle"; textSize = 12f; setTextColor(0xFFB4C9D5.toInt())
                setPadding(0, margin, 0, 0)
            })
        }
    }

    private fun reload() {
        all = database.getAll()
        if (settings.selectedId != -1L && all.none { it.id == settings.selectedId }) settings.selectedId = -1L
        applyFilter()
    }

    /** Фильтрация производится локально, без запроса координат или интернета. */
    private fun applyFilter() {
        if (!::adapter.isInitialized) return
        val query = binding.searchField.text.toString().trim()
        val selectedIndex = binding.filterSpinner.selectedItemPosition
        val selectedCategory = AnchorCategory.entries.getOrNull(selectedIndex - 1)
        rows.clear()
        rows.addAll(all.filter { a ->
            (query.isEmpty() || a.name.contains(query, true) || a.description.contains(query, true)) &&
                (selectedCategory == null || a.category == selectedCategory.key)
        })
        adapter.notifyDataSetChanged()
        binding.countText.text = "Найдено: ${rows.size} · Всего: ${all.size}"
        binding.emptyText.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        binding.clearFocusButton.visibility = if (settings.selectedId == -1L) View.GONE else View.VISIBLE
    }

    private fun showDetails(a: GeoAnchor) {
        val type = AnchorCategory.of(a.category)
        val details = buildString {
            append("Категория: ${type.label}\n")
            append("Создана: ${date.format(Date(a.createdAt))}\n")
            append("Широта: %.7f\nДолгота: %.7f".format(Locale.US, a.latitude, a.longitude))
            a.altitude?.let { append("\nВысота: %.1f м".format(Locale.US, it)) }
            a.accuracyMeters?.let { append("\nТочность сохранения: ±%.0f м".format(Locale.US, it)) }
                ?: append("\nТочность сохранения: не указана")
            append("\nAR: ${if (a.hidden) "скрыта" else "видна"}")
            append("\nГеозона: %.0f м".format(Locale.US, a.zoneRadiusMeters))
            append("\nКонтент: ${a.contentKey}")
            append("\nРазмещение: ${if (a.placed) "сохранено (${a.placementKind})" else "ещё не установлено"}")
            if (a.description.isNotBlank()) append("\n\n${a.description}")
        }
        val actions = arrayOf(
            if (settings.selectedId == a.id) "Показывать все POI в AR" else "Найти эту метку в AR",
            "Редактировать название / категорию / описание",
            "Радиус геозоны",
            "Скопировать координаты", "Удалить"
        )
        AlertDialog.Builder(this).setTitle(a.name)
            .setItems(actions) { _, index -> when (index) {
                0 -> {
                    if (a.hidden) {
                        Toast.makeText(this, "Метка скрыта: сначала включи её в редактировании", Toast.LENGTH_LONG).show()
                    } else {
                        settings.selectedId = if (settings.selectedId == a.id) -1L else a.id
                        settings.guideTargetId = if (settings.selectedId == -1L) -1L else a.id
                        finish()  // Back to the camera; no extra navigation step.
                    }
                }
                1 -> AnchorEditorDialog.show(this, a, { database.nextDefaultName(it) }, "Координаты при редактировании не меняются.")
                    { name, type, description, hidden ->
                        val saved = database.update(a.copy(name = name, category = type.key, description = description, hidden = hidden))
                        if (saved) reload()
                        saved
                    }
                2 -> showZoneRadiusEditor(a)
                3 -> {
                    val coords = "%.7f, %.7f".format(Locale.US, a.latitude, a.longitude)
                    (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("GPS метка", coords))
                    Toast.makeText(this, "Координаты скопированы", Toast.LENGTH_SHORT).show()
                }
                4 -> confirmDelete(a)
            } }
            .setNeutralButton("Подробности") { _, _ ->
                AlertDialog.Builder(this).setTitle(a.name).setMessage(details)
                    .setPositiveButton("Закрыть", null).show()
            }
            .setNegativeButton("Закрыть", null).show()
    }

    private fun showZoneRadiusEditor(a: GeoAnchor) {
        val textView = TextView(this).apply { textSize = 16f; setPadding(32, 18, 24, 12) }
        val slider = android.widget.SeekBar(this).apply {
            max = 280
            progress = (a.zoneRadiusMeters.toInt() - 20).coerceIn(0, 280)
        }
        fun updateLabel() { textView.text = "Радиус входа: ${slider.progress + 20} м" }
        slider.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) = updateLabel()
            override fun onStartTrackingTouch(bar: android.widget.SeekBar?) = Unit
            override fun onStopTrackingTouch(bar: android.widget.SeekBar?) = Unit
        })
        updateLabel()
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(textView)
            addView(slider)
        }
        AlertDialog.Builder(this).setTitle("Геозона «${a.name}»")
            .setMessage("Внутри этого радиуса разрешается размещать кролика. Радиус видимости задаётся отдельно в меню камеры.")
            .setView(content)
            .setPositiveButton("Сохранить") { _, _ ->
                if (database.setZoneRadius(a.id, (slider.progress + 20).toDouble())) reload()
            }.setNegativeButton("Отмена", null).show()
    }

    private fun confirmDelete(a: GeoAnchor) {
        AlertDialog.Builder(this).setTitle("Удалить «${a.name}»?")
            .setMessage("Метка исчезнет из журнала и AR. Восстановить её нельзя.")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Удалить") { _, _ ->
                if (database.delete(a.id)) {
                    java.io.File(filesDir, "surface_${a.id}.cvref").delete()
                    if (settings.selectedId == a.id) settings.selectedId = -1L
                    if (settings.guideTargetId == a.id) settings.guideTargetId = -1L
                    if (settings.precisionAnchorId == a.id) settings.precisionAnchorId = -1L
                    reload()
                }
            }.show()
    }

    override fun onDestroy() {
        database.close()
        super.onDestroy()
    }
}
