package com.example.aioverlay

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {

    private lateinit var stOverlay: TextView
    private lateinit var stScreen: TextView
    private lateinit var stKey: TextView
    private lateinit var stTaps: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        stOverlay = findViewById(R.id.stOverlay)
        stScreen = findViewById(R.id.stScreen)
        stKey = findViewById(R.id.stKey)
        stTaps = findViewById(R.id.stTaps)

        findViewById<MaterialButton>(R.id.btnOverlay).setOnClickListener {
            if (Settings.canDrawOverlays(this)) toast("Уже разрешено ✓")
            else startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        }
        findViewById<MaterialButton>(R.id.btnCapture).setOnClickListener {
            toast("Подтвердите запись экрана в диалоге")
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 11)
            }
            startActivityForResult(
                (getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager)
                    .createScreenCaptureIntent(),
                42
            )
        }
        findViewById<MaterialButton>(R.id.btnKey).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnTaps).setOnClickListener {
            if (isAccessibilityOn()) toast("Уже включено ✓")
            else {
                toast("Один раз разрешите «ограниченные настройки», затем включите службу")
                openAccessibilityForService()
            }
        }
        findViewById<MaterialButton>(R.id.btnLaunch).setOnClickListener {
            when {
                !Settings.canDrawOverlays(this) -> {
                    toast("Сначала шаг 1: разрешение «поверх окон»")
                    startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                    )
                }
                else -> {
                    toast(
                        if (isAccessibilityOn()) "Запускаю… тапы активны"
                        else "Запускаю… ИИ видит экран и действует через меню, тапы выключены (шаг 4)"
                    )
                    startService(Intent(this, com.example.aioverlay.overlay.FloatingOverlayService::class.java))
                }
            }
        }
        findViewById<MaterialButton>(R.id.btnGame).setOnClickListener {
            startActivity(Intent(this, com.example.aioverlay.game.GameModeActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnChess).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                toast("Сначала шаг 1: разрешение «поверх окон»")
                startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                )
            } else {
                startForegroundService(
                    Intent(this, com.example.aioverlay.chess.ChessOverlayService::class.java)
                )
                toast("Шахматный бот запущен — работаю без интернета и API")
            }
        }
        findViewById<MaterialButton>(R.id.btnHelp).setOnClickListener { showHelp() }
    }

    private fun openAccessibilityForService() {
        val componentName = android.content.ComponentName(
            this, com.example.aioverlay.screen.ScreenControlService::class.java
        ).flattenToString()
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            putExtra(":settings:fragment_args_key", componentName)
            putExtra(
                ":settings:show_fragment_args",
                Bundle().apply { putString(":settings:fragment_args_key", componentName) }
            )
        }
        startActivity(intent)
    }

    override fun onResume() {
        super.onResume()
        try {
            val v = packageManager.getPackageInfo(packageName, 0).versionName
            findViewById<TextView>(R.id.subtitle).text = "ИИ-ассистент поверх приложений · v$v"
        } catch (e: Exception) { }
        val settings = com.example.aioverlay.settings.SettingsRepository(this)
        bind(stOverlay, "Поверх окон", Settings.canDrawOverlays(this))
        bind(stScreen, "Запись экрана (видит экран)", CaptureResultHolder.isReady)
        bind(stKey, "API-ключ", settings.apiKey.isNotBlank())
        bind(stTaps, "Тапы и свайпы", isAccessibilityOn())
        if (settings.apiKey.isNotBlank()) {
            val provider = com.example.aioverlay.settings.SettingsRepository.providerOfKey(settings.apiKey)
            stKey.text = "${mark(true)} API-ключ (${
                when (provider) {
                    "gemini" -> "Gemini"
                    "groq" -> "Groq"
                    "openrouter" -> "OpenRouter"
                    else -> "другой"
                }
            })"
        }
    }

    private fun mark(ok: Boolean): String = if (ok) "✓" else "✗"

    private fun bind(view: TextView, label: String, ok: Boolean) {
        view.text = "${mark(ok)}  $label"
        view.setTextColor(if (ok) Color.parseColor("#4CAF50") else Color.parseColor("#E57373"))
    }

    private fun showHelp() {
        val message = buildString {
            appendLine("Тапы в Android даёт только служба доступности — автокликеры из Play Market используют её же.")
            appendLine()
            appendLine("1. Настройки → Приложения → AI Overlay → меню «⋮» (три точки) → «Разрешить ограниченные настройки»")
            appendLine("2. Настройки → Спец. возможности → «AI Overlay Screen Control» → включить → «Разрешить»")
            appendLine()
            appendLine("ЕСЛИ ПЕРЕКЛЮЧАТЕЛЬ СЕРЫЙ (Redmi/Xiaomi/POCO):")
            appendLine("1. Настройки → О телефоне → 7 тапов по «Версия MIUI/HyperOS» → появятся «Для разработчиков»")
            appendLine("2. Для разработчиков → включите «Установка через USB» и «Отладка по USB (настройки безопасности)»")
            appendLine("   (нужна SIM-карта и вход в Mi-аккаунт; может быть таймер ~10 минут — это нормально)")
            appendLine()
            appendLine("Без тапов ИИ всё равно: видит экран, открывает приложения, сайты, панели Wi-Fi/Bluetooth, звонилку и меню отправки.")
        }
        AlertDialog.Builder(this)
            .setTitle("Как включить тапы")
            .setMessage(message)
            .setPositiveButton("Понятно", null)
            .show()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    private fun isAccessibilityOn(): Boolean {
        val expected = "$packageName/${com.example.aioverlay.screen.ScreenControlService::class.java.canonicalName}"
        return Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?.contains(expected) == true
    }

    override fun onDestroy() {
        if (isFinishing) {
            stopService(Intent(this, com.example.aioverlay.overlay.FloatingOverlayService::class.java))
        }
        super.onDestroy()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 42 && resultCode == RESULT_OK && data != null) {
            CaptureResultHolder.save(resultCode, data)
            toast("Запись экрана разрешена ✓")
        }
        onResume()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 11 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            toast("Микрофон разрешён ✓")
        }
    }
}
