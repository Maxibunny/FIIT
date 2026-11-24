package no.realitylab.arface

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * Main menu of the laboratory.
 *
 * The original ARCore project exposed four tutorials. This Huawei build keeps
 * the same four entry points, but tracks facial contours with HUAWEI ML Kit,
 * so Google Play Services for AR is not required.
 */
class MainActivity : AppCompatActivity() {

    companion object {
        private const val CAMERA_REQUEST = 1001
    }

    private lateinit var statusText: TextView
    private var pendingEffect: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main_huawei)

        statusText = findViewById(R.id.statusText)

        findViewById<Button>(R.id.makeupButton).setOnClickListener {
            openEffect(FaceEffectActivity.EFFECT_MAKEUP)
        }
        findViewById<Button>(R.id.glassesButton).setOnClickListener {
            openEffect(FaceEffectActivity.EFFECT_GLASSES)
        }
        findViewById<Button>(R.id.quizButton).setOnClickListener {
            openEffect(FaceEffectActivity.EFFECT_QUIZ)
        }
        findViewById<Button>(R.id.landmarksButton).setOnClickListener {
            openEffect(FaceEffectActivity.EFFECT_LANDMARKS)
        }

        updateHmsStatus()
    }

    private fun updateHmsStatus() {
        val version = try {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo("com.huawei.hwid", 0).versionName ?: "installed"
        } catch (_: Exception) {
            null
        }

        statusText.text = if (version != null) {
            "HMS Core найден: $version\nHuawei ML Kit Face Detection"
        } else {
            "HMS Core не найден. Установите/обновите HMS Core через AppGallery."
        }
    }

    private fun openEffect(effect: String) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            launchEffect(effect)
        } else {
            pendingEffect = effect
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.CAMERA),
                CAMERA_REQUEST
            )
        }
    }

    private fun launchEffect(effect: String) {
        startActivity(
            Intent(this, FaceEffectActivity::class.java)
                .putExtra(FaceEffectActivity.EXTRA_EFFECT, effect)
        )
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != CAMERA_REQUEST) return

        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            pendingEffect?.let(::launchEffect)
        } else {
            Toast.makeText(
                this,
                "Для AR-фильтров нужен доступ к фронтальной камере.",
                Toast.LENGTH_LONG
            ).show()
        }
        pendingEffect = null
    }
}
