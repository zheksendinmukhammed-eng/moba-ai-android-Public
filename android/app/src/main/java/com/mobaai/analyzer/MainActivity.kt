package com.mobaai.analyzer

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

/**
 * Главный экран анализатора. Приложение ТОЛЬКО читает экран и показывает
 * подсказки: оно не нажимает кнопки и не управляет Mobile Legends.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var status: TextView
    private lateinit var hint: TextView
    private var captureGranted: Boolean = false

    private val projectionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == Activity.RESULT_OK && data != null) {
                captureGranted = true
                status.text = "Разрешение получено. Нажмите «Запустить анализ»."
                ScreenAnalyzerService.pendingResultCode = result.resultCode
                ScreenAnalyzerService.pendingData = data
            } else {
                status.text = "Разрешение на запись экрана не выдано."
            }
        }

    private val notificationsLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                Toast.makeText(this, "Без уведомлений сервис покажет меньше статусов.", Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        status = findViewById(R.id.status)
        hint = findViewById(R.id.hint)

        if (android.os.Build.VERSION.SDK_INT >= 33) {
            notificationsLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }

        findViewById<Button>(R.id.btn_capture).setOnClickListener {
            val manager = getSystemService(android.media.projection.MediaProjectionManager::class.java)
            projectionLauncher.launch(manager.createScreenCaptureIntent())
        }

        findViewById<Button>(R.id.btn_start).setOnClickListener {
            if (!captureGranted || ScreenAnalyzerService.pendingData == null) {
                status.text = "Сначала разрешите запись экрана (шаг 1)."
                return@setOnClickListener
            }
            val intent = Intent(this, ScreenAnalyzerService::class.java)
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            status.text = "Анализ запущен: кадры обрабатываются OpenCV, подсказки приходят из Termux."
        }

        findViewById<Button>(R.id.btn_stop).setOnClickListener {
            stopService(Intent(this, ScreenAnalyzerService::class.java))
            status.text = getString(R.string.status_idle)
            hint.text = ""
        }
    }
}
