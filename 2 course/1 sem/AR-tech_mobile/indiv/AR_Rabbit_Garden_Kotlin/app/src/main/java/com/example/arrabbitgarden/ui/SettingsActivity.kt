package com.example.arrabbitgarden.ui

import com.example.arrabbitgarden.core.*
import com.example.arrabbitgarden.graphics.*
import com.example.arrabbitgarden.tracking.OptionalPlaneTracker
import com.example.arrabbitgarden.data.GardenStorage
import com.example.arrabbitgarden.geo.OptionalGeoRecorder

import android.os.Bundle
import android.widget.SeekBar
import androidx.appcompat.app.AppCompatActivity
import com.example.arrabbitgarden.databinding.ActivitySettingsBinding
import java.util.Locale

/** Настройки сохраняются в SharedPreferences и сразу применяются при открытии AR. */
class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val settings = GardenStorage(this)
        val pref = settings.preferences()
        binding.gridCheck.isChecked = settings.gridEnabled()
        binding.gridCheck.setOnCheckedChangeListener { _, checked ->
            pref.edit().putBoolean("grid", checked).apply()
        }
        binding.geotagCheck.isChecked = settings.geotagsEnabled()
        binding.geotagCheck.setOnCheckedChangeListener { _, checked ->
            pref.edit().putBoolean("geotags", checked).apply()
        }
        binding.speedBar.progress = pref.getInt("speed", 45)
        binding.sizeBar.progress = pref.getInt("size", 40)
        fun redraw() {
            binding.speedLabel.text = String.format(Locale.getDefault(), "Скорость: %.2f м/с", settings.speed())
            binding.sizeLabel.text = String.format(Locale.getDefault(), "Масштаб: %.2f×", settings.sizeScale())
        }
        fun listen(key: String) = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) pref.edit().putInt(key, progress).apply()
                redraw()
            }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        }
        binding.speedBar.setOnSeekBarChangeListener(listen("speed"))
        binding.sizeBar.setOnSeekBarChangeListener(listen("size"))
        redraw()
        binding.doneButton.setOnClickListener { finish() }
    }
}
