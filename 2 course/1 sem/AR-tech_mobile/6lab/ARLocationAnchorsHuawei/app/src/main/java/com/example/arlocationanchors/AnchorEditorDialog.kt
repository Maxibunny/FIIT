package com.example.arlocationanchors

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

/**
 * Общий редактор для создания и изменения меток.
 * onSave возвращает false, если GPS устарел или БД не смогла записать данные.
 */
object AnchorEditorDialog {
    fun show(
        context: Context,
        original: GeoAnchor?,
        defaultName: (AnchorCategory) -> String,
        details: String,
        onSave: (name: String, category: AnchorCategory, description: String, hidden: Boolean) -> Boolean
    ) {
        val density = context.resources.displayMetrics.density
        fun dp(px: Int) = (px * density).toInt()
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), 0)
        }
        fun addLabel(text: String) {
            root.addView(TextView(context).apply {
                this.text = text
                textSize = 13f
                setTextColor(0xFFB9CED9.toInt())
                setPadding(0, dp(9), 0, dp(4))
            })
        }
        if (details.isNotBlank()) root.addView(TextView(context).apply {
            text = details
            setTextColor(0xFFB9CED9.toInt())
            textSize = 12f
        })
        addLabel("Категория")
        val categories = AnchorCategory.entries.toList()
        val spinner = Spinner(context).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, categories.map { it.label })
            setSelection(categories.indexOf(AnchorCategory.of(original?.category)).coerceAtLeast(0))
        }
        root.addView(spinner)
        addLabel("Название")
        val nameField = EditText(context).apply {
            setSingleLine(true)
            setText(original?.name ?: defaultName(categories[spinner.selectedItemPosition.coerceIn(0, categories.lastIndex)]))
            setSelectAllOnFocus(true)
            textSize = 16f
        }
        root.addView(nameField)
        addLabel("Описание (необязательно)")
        val descriptionField = EditText(context).apply {
            setText(original?.description ?: "")
            hint = "Зачем нужна эта метка?"
            minLines = 2
            maxLines = 3
        }
        root.addView(descriptionField)
        val hiddenCheck = CheckBox(context).apply {
            text = "Скрывать в AR (оставить в журнале)"
            isChecked = original?.hidden ?: false
            setTextColor(Color.WHITE)
        }
        root.addView(hiddenCheck)
        val dialog = AlertDialog.Builder(context)
            .setTitle(if (original == null) "Новая гео-метка" else "Редактировать метку")
            .setView(root)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить", null)
            .create()

        // Менять предлагаемое имя только если пользователь его сам не переписывал.
        var previousDefault = defaultName(categories[spinner.selectedItemPosition.coerceIn(0, categories.lastIndex)])
        spinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                if (original == null && nameField.text.toString() == previousDefault) {
                    nameField.setText(defaultName(categories[position]))
                }
                previousDefault = defaultName(categories[position])
            }
        }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = nameField.text.toString().trim()
                if (name.isEmpty()) {
                    nameField.error = "Введите название"
                    return@setOnClickListener
                }
                val category = categories[spinner.selectedItemPosition]
                val ok = onSave(name.take(60), category, descriptionField.text.toString().trim().take(500), hiddenCheck.isChecked)
                if (ok) dialog.dismiss() else Toast.makeText(context, "Не удалось сохранить метку", Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
    }
}
