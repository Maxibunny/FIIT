package com.example.arrabbitgarden.ui

import com.example.arrabbitgarden.core.*
import com.example.arrabbitgarden.graphics.*
import com.example.arrabbitgarden.tracking.OptionalPlaneTracker
import com.example.arrabbitgarden.data.GardenStorage
import com.example.arrabbitgarden.geo.OptionalGeoRecorder

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.arrabbitgarden.databinding.ActivityMainBinding

/** Главное меню, отдельное от камеры — AR-сессия гарантированно завершается при выходе. */
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.startArButton.setOnClickListener { startActivity(Intent(this, ArActivity::class.java)) }
        binding.settingsButton.setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        binding.photosButton.setOnClickListener { startActivity(Intent(this, PhotosActivity::class.java)) }
        binding.rabbitsButton.setOnClickListener { startActivity(Intent(this, RabbitsActivity::class.java)) }
        binding.helpPageButton.setOnClickListener { startActivity(Intent(this, HelpActivity::class.java)) }
        binding.historyButton.setOnClickListener { startActivity(Intent(this, HistoryActivity::class.java)) }
    }
}
