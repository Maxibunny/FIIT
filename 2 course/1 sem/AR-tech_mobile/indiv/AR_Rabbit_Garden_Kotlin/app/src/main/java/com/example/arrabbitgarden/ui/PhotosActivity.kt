package com.example.arrabbitgarden.ui

import android.os.Bundle
import android.widget.ImageView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.arrabbitgarden.data.PhotoRepository
import com.example.arrabbitgarden.databinding.ActivityPhotosBinding
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** Галерея фото, сделанных автоматически при размещении и вручную по кнопке. */
class PhotosActivity : AppCompatActivity() {
    private lateinit var binding: ActivityPhotosBinding
    private lateinit var photos: PhotoRepository
    private val io = Executors.newFixedThreadPool(2)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPhotosBinding.inflate(layoutInflater)
        setContentView(binding.root)
        photos = PhotoRepository(this)
        binding.doneButton.setOnClickListener { finish() }
        renderGallery()
    }

    private fun renderGallery() {
        binding.grid.removeAllViews()
        val files = photos.list()
        binding.summaryText.text = if (files.isEmpty())
            "Фотографий пока нет. Установи кролика или траву в AR — фото появится здесь автоматически."
        else "Сохранено фотографий: ${files.size}. Нажми на снимок для просмотра."
        val cellWidth = resources.displayMetrics.widthPixels / 3 - dp(14)
        for (file in files) {
            val view = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(0xFF253C31.toInt())
                contentDescription = "Открыть фото ${file.name}"
                layoutParams = android.widget.GridLayout.LayoutParams().apply {
                    width = cellWidth; height = cellWidth
                    setMargins(dp(3), dp(3), dp(3), dp(3))
                }
                setOnClickListener { openPhoto(file) }
            }
            binding.grid.addView(view)
            io.execute {
                val thumb = photos.decode(file, 320)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && view.parent != null && thumb != null)
                        view.setImageBitmap(thumb)
                    else thumb?.recycle()
                }
            }
        }
    }

    private fun openPhoto(file: File) {
        io.execute {
            val bitmap = photos.decode(file, 1600)
            runOnUiThread {
                if (isFinishing || isDestroyed) { bitmap?.recycle(); return@runOnUiThread }
                if (bitmap == null) {
                    android.widget.Toast.makeText(this, "Не удалось прочитать снимок", android.widget.Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                val image = ImageView(this).apply {
                    setImageBitmap(bitmap)
                    adjustViewBounds = true
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                }
                val date = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault())
                    .format(Date(file.lastModified()))
                AlertDialog.Builder(this)
                    .setTitle(date)
                    .setView(image)
                    .setPositiveButton("Закрыть", null)
                    .show()
                    .setOnDismissListener { image.setImageDrawable(null); bitmap.recycle() }
            }
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    override fun onDestroy() { io.shutdownNow(); super.onDestroy() }
}
