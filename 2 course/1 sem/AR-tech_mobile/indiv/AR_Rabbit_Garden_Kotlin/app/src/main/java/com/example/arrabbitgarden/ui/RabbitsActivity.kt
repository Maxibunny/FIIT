package com.example.arrabbitgarden.ui

import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.arrabbitgarden.R
import com.example.arrabbitgarden.core.GardenGrid
import com.example.arrabbitgarden.core.Rabbit
import com.example.arrabbitgarden.data.GardenStorage
import com.example.arrabbitgarden.databinding.ActivityRabbitsBinding
import java.util.Locale

/** Карточки кроликов: касание карточки открывает подтверждение удаления. */
class RabbitsActivity : AppCompatActivity() {
    private lateinit var binding: ActivityRabbitsBinding
    private lateinit var storage: GardenStorage

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRabbitsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        storage = GardenStorage(this)
        binding.doneButton.setOnClickListener { finish() }
        showRabbits()
    }

    /** После подтверждения перечитываем JSON и перестраиваем список. */
    private fun showRabbits() {
        val rabbits = storage.load().sortedBy { it.id }
        binding.rabbitList.removeAllViews()
        binding.summaryText.text = if (rabbits.isEmpty())
            "Кроликов пока нет. Вернись в AR, нажми «+ Кролик» и выбери квадрат сетки."
        else "Кроликов: ${rabbits.size} из 8. Нажми на карточку кролика, чтобы удалить его."
        for (rabbit in rabbits) binding.rabbitList.addView(buildCard(rabbit))
    }

    private fun buildCard(rabbit: Rabbit): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setBackgroundResource(R.drawable.panel)
            isClickable = true
            isFocusable = true
            contentDescription = "Кролик номер ${rabbit.id}. Нажми для удаления"
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
            setOnClickListener { confirmDelete(rabbit.id) }
        }
        val title = TextView(this).apply {
            text = "Кролик №${rabbit.id} · ${GardenGrid.cellAt(rabbit.home)?.title ?: "без клетки"}"
            textSize = 19f
            setTextColor(0xFFE7FFF4.toInt())
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        val details = TextView(this).apply {
            text = buildString {
                append(String.format(Locale.getDefault(), "Дом: U = %.4f, V = %.4f\n", rabbit.home.u, rabbit.home.v))
                append(String.format(Locale.getDefault(), "Примерно X = %.2f м, Y = %.2f м\n",
                    rabbit.home.u * 0.80, rabbit.home.v * 0.56))
                append("Рост: ${rabbit.growthPercent}% · Кормлений: ${rabbit.feedings}")
                if (rabbit.latitude != null && rabbit.longitude != null) {
                    append(String.format(Locale.getDefault(), "\nGPS (справочно): %.6f, %.6f",
                        rabbit.latitude, rabbit.longitude))
                }
            }
            textSize = 14f
            setTextColor(0xFFBBDCCD.toInt())
            setPadding(0, dp(7), 0, dp(8))
        }
        val remove = Button(this).apply {
            text = "Удалить кролика №${rabbit.id}"
            isAllCaps = false
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundResource(R.drawable.secondary)
            setOnClickListener { confirmDelete(rabbit.id) }
        }
        card.addView(title)
        card.addView(details)
        card.addView(remove, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(45)))
        return card
    }

    /** Случайное касание не удаляет персонажа — всегда требуется подтверждение. */
    private fun confirmDelete(id: Long) {
        AlertDialog.Builder(this)
            .setTitle("Удалить кролика №$id?")
            .setMessage("Кролик исчезнет из AR-сада, а место освободится для нового. " +
                "Его фотографии и записи в истории останутся. " +
                "Если кролик был занят кормлением, оно отменится.")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Удалить") { _, _ ->
                if (!storage.deleteRabbit(id)) {
                    android.widget.Toast.makeText(this, "Кролик уже удалён", android.widget.Toast.LENGTH_SHORT).show()
                }
                showRabbits()
            }.show()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
