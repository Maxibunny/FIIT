package com.example.arrabbitgarden.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream

/**
 * Фотографии живут в каталоге приложения для надёжной встроенной галереи.
 * На Android 10+ дополнительно публикуем копию в общей галерее MediaStore.
 */
class PhotoRepository(private val context: Context) {
    data class Result(val file: File, val publishedToGallery: Boolean)

    private fun directory(): File {
        val parent = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
        return File(parent, "RabbitGarden").apply { if (!exists()) mkdirs() }
    }

    fun list(): List<File> = directory().listFiles { file ->
        file.isFile && file.extension.lowercase() in setOf("jpg", "jpeg")
    }?.sortedByDescending { it.lastModified() } ?: emptyList()

    /** Вызывать в фоновом потоке: кодирует JPEG и выполняет I/O. */
    fun save(bitmap: Bitmap, label: String): Result {
        val safe = label.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val file = File(directory(), "RabbitAR_${System.currentTimeMillis()}_${System.nanoTime() and 0xFFFFFF}_${safe}.jpg")
        try {
            FileOutputStream(file).use { out ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 91, out)) { "Сжатие JPEG не удалось" }
            }
            val published = if (Build.VERSION.SDK_INT >= 29) publishCopy(file) else {
                // Доступ к файлам приложения не требует разрешения на внешнее хранилище.
                MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf("image/jpeg"), null)
                false
            }
            return Result(file, published)
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }

    private fun publishCopy(file: File): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        var uri: android.net.Uri? = null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/RabbitGarden")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return false
            context.contentResolver.openOutputStream(requireNotNull(uri))?.use { output ->
                file.inputStream().use { input -> input.copyTo(output) }
            } ?: error("MediaStore не открыл поток")
            context.contentResolver.update(requireNotNull(uri), ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }, null, null)
            true
        } catch (_: Exception) {
            uri?.let { context.contentResolver.delete(it, null, null) }
            false // Основной файл остаётся в галерее самого приложения.
        }
    }

    /** Читаем уменьшенные версии, чтобы десятки фотографий не занимали всю память. */
    fun decode(file: File, maxSide: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxSide &&
            bounds.outHeight / (sample * 2) >= maxSide) sample *= 2
        BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        })
    } catch (_: Exception) { null }
}
