package no.realitylab.arface

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.huawei.hms.mlsdk.MLAnalyzerFactory
import com.huawei.hms.mlsdk.common.LensEngine
import com.huawei.hms.mlsdk.common.MLAnalyzer
import com.huawei.hms.mlsdk.face.MLFace
import com.huawei.hms.mlsdk.face.MLFaceAnalyzer
import com.huawei.hms.mlsdk.face.MLFaceAnalyzerSetting
import java.io.IOException
import kotlin.random.Random

class FaceEffectActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_EFFECT = "effect"

        const val EFFECT_MAKEUP = "makeup"
        const val EFFECT_GLASSES = "glasses"
        const val EFFECT_QUIZ = "quiz"
        const val EFFECT_LANDMARKS = "landmarks"

        private const val CAMERA_REQUEST = 2001
    }

    private lateinit var preview: LensEnginePreview
    private lateinit var overlay: FaceOverlayView

    private lateinit var titleText: TextView
    private lateinit var descriptionText: TextView

    private lateinit var actionButton: Button
    private lateinit var toggleButton: Button

    private var analyzer: MLFaceAnalyzer? = null
    private var lensEngine: LensEngine? = null

    private var effectVisible = true

    private lateinit var effect: String

    private val handler =
        Handler(
            Looper.getMainLooper()
        )

    private var quizRunning = false

    private val animals =
        listOf(
            "Dog",
            "Cat",
            "Tiger",
            "Frog",
            "Zebra",
            "Monkey",
            "Lion"
        )

    override fun onCreate(
        savedInstanceState: Bundle?
    ) {
        super.onCreate(
            savedInstanceState
        )

        setContentView(
            R.layout.activity_face_effect
        )

        effect =
            intent.getStringExtra(
                EXTRA_EFFECT
            ) ?: EFFECT_GLASSES

        preview =
            findViewById(
                R.id.cameraPreview
            )

        overlay =
            findViewById(
                R.id.faceOverlay
            )

        titleText =
            findViewById(
                R.id.effectTitle
            )

        descriptionText =
            findViewById(
                R.id.effectDescription
            )

        actionButton =
            findViewById(
                R.id.actionButton
            )

        toggleButton =
            findViewById(
                R.id.toggleEffectButton
            )

        overlay.setEffect(
            effect
        )

        configureUi()

        toggleButton.setOnClickListener {
            effectVisible =
                !effectVisible

            overlay.setEffectVisible(
                effectVisible
            )

            toggleButton.text =
                if (effectVisible) {
                    "Скрыть эффект"
                } else {
                    "Показать эффект"
                }
        }

        actionButton.setOnClickListener {

            when (effect) {

                EFFECT_GLASSES -> {

                    overlay.nextGlassesStyle()

                    actionButton.text =
                        if (
                            overlay.glassesStyle ==
                            0
                        ) {
                            "Сменить очки: чёрные"
                        } else {
                            "Сменить очки: жёлтые"
                        }
                }

                EFFECT_QUIZ -> {
                    runQuiz()
                }
            }
        }
    }

    private fun configureUi() {

        actionButton.visibility =
            View.GONE

        when (effect) {

            EFFECT_MAKEUP -> {

                titleText.text =
                    "Try-On makeup with Augmented Faces"

                descriptionText.text =
                    "Huawei ML Kit: макияж привязан к реальным контурам глаз, губ и лица."
            }

            EFFECT_GLASSES -> {

                titleText.text =
                    "Try-On glasses with Augmented Faces"

                descriptionText.text =
                    "Очки привязаны к реальным контурам глаз."

                actionButton.visibility =
                    View.VISIBLE

                actionButton.text =
                    "Сменить очки"
            }

            EFFECT_QUIZ -> {

                titleText.text =
                    "Which ... are you?"

                descriptionText.text =
                    "Карточка привязана к области над обнаруженным лицом."

                actionButton.visibility =
                    View.VISIBLE

                actionButton.text =
                    "Запустить"

                overlay.setQuizText(
                    "What animal are you?"
                )
            }

            EFFECT_LANDMARKS -> {

                titleText.text =
                    "Face Landmarks"

                descriptionText.text =
                    "Контуры лица + исходные star_eye.png и mustache.png."
            }
        }
    }

    private fun createAnalyzer() {

        if (analyzer != null) {
            return
        }

        val settings =
            MLFaceAnalyzerSetting
                .Factory()
                .setFeatureType(
                    MLFaceAnalyzerSetting.TYPE_FEATURES
                )
                .setShapeType(
                    MLFaceAnalyzerSetting.TYPE_SHAPES
                )
                .setPerformanceType(
                    MLFaceAnalyzerSetting.TYPE_SPEED
                )
                .allowTracing()
                .create()

        val faceAnalyzer =
            MLAnalyzerFactory
                .getInstance()
                .getFaceAnalyzer(
                    settings
                )

        faceAnalyzer.setTransactor(
            object :
                MLAnalyzer.MLTransactor<MLFace> {

                override fun transactResult(
                    results:
                    MLAnalyzer.Result<MLFace>
                ) {
                    overlay.setFaceResults(
                        results.analyseList
                    )
                }

                override fun destroy() {
                    overlay.clearFaces()
                }
            }
        )

        analyzer =
            faceAnalyzer
    }

    private fun createLensEngine() {

        if (lensEngine != null) {
            return
        }

        createAnalyzer()

        val faceAnalyzer =
            analyzer
                ?: return

        lensEngine =
            LensEngine.Creator(
                applicationContext,
                faceAnalyzer
            )
                .setLensType(
                    LensEngine.FRONT_LENS
                )
                .applyDisplayDimension(
                    640,
                    480
                )
                .applyFps(
                    25.0f
                )
                .enableAutomaticFocus(
                    true
                )
                .create()
    }

    private fun startCamera() {

        if (
            ContextCompat
                .checkSelfPermission(
                    this,
                    Manifest.permission.CAMERA
                ) !=
            PackageManager.PERMISSION_GRANTED
        ) {

            ActivityCompat
                .requestPermissions(
                    this,
                    arrayOf(
                        Manifest.permission.CAMERA
                    ),
                    CAMERA_REQUEST
                )

            return
        }

        createLensEngine()

        val engine =
            lensEngine
                ?: return

        try {

            preview.start(
                engine,
                overlay
            )

        } catch (e: Exception) {

            Toast.makeText(
                this,
                "Не удалось запустить камеру ML Kit: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun stopCamera() {

        preview.release()

        lensEngine =
            null

        analyzer?.let {

            try {
                it.stop()
            } catch (_: IOException) {
            }
        }

        analyzer =
            null

        overlay.clearFaces()
    }

    private fun runQuiz() {

        if (quizRunning) {
            return
        }

        quizRunning =
            true

        actionButton.isEnabled =
            false

        var tick = 0

        val finalAnimal =
            animals[
                Random.nextInt(
                    animals.size
                )
            ]

        val animation =
            object : Runnable {

                override fun run() {

                    if (tick < 24) {

                        overlay.setQuizText(
                            animals[
                                tick %
                                        animals.size
                            ]
                        )

                        tick++

                        handler.postDelayed(
                            this,
                            100L
                        )

                    } else {

                        overlay.setQuizText(
                            finalAnimal
                        )

                        actionButton.text =
                            "Ещё раз"

                        actionButton.isEnabled =
                            true

                        quizRunning =
                            false
                    }
                }
            }

        handler.post(
            animation
        )
    }

    override fun onResume() {
        super.onResume()

        startCamera()
    }

    override fun onPause() {

        handler.removeCallbacksAndMessages(
            null
        )

        quizRunning =
            false

        stopCamera()

        super.onPause()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {

        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        if (
            requestCode ==
            CAMERA_REQUEST &&
            grantResults.isNotEmpty() &&
            grantResults[0] ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        }
    }
}