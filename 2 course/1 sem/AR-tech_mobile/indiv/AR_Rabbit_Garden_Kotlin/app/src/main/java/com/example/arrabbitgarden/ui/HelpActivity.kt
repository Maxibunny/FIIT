package com.example.arrabbitgarden.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.arrabbitgarden.databinding.ActivityHelpBinding

/** Постоянная страница обучения. Доступна и из главного меню, и из AR. */
class HelpActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityHelpBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.doneButton.setOnClickListener { finish() }
    }
}
