package com.example.aioverlay

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 48)
        }
        status = TextView(this).apply { textSize = 16f }
        root.addView(status)
        root.addView(space())

        root.addView(button("1. Поверх других окон") {
            if (Settings.canDrawOverlays(this)) toast("Уже разрешено ✓")
            else startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        })
        root.addView(button("2. Разрешить запись экрана") {
            toast("Подтвердите запись экрана в диалоге")
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 11)
            }
            startActivityForResult(
                (getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager)
                    .createScreenCaptureIntent(),
                42
            )
        })
        root.addView(button("3. API-ключ OpenRouter") {
            startActivity(Intent(this, SettingsActivity::class.java))
        })
        root.addView(button("4. ВКЛЮЧИТЬ ТАПЫ (как у автокликера)") {
            if (isAccessibilityOn()) toast("Уже включено ✓")
            else {
                toast("Один раз разрешите «ограниченные настройки», затем включите службу")
                openAccessibilityForService()
            }
        })
        root.addView(space())
        root.addView(button("ЗАПУСТИТЬ АССИСТЕНТА") {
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
        })
        root.addView(button("❓ Почему не включаются тапы") { showHelp() })
        setContentView(root)
    }

    private fun openAccessibilityForService() {
        val service = com.example.aioverlay.screen.ScreenControlService::class.java
        val componentName = android.content.ComponentName(this, service).flattenToString()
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
        status.text = buildString {
            append("Поверх окон: ").append(if (Settings.canDrawOverlays(this@MainActivity)) "✓" else "✗").append('\n')
            append("Экран: ").append(if (CaptureResultHolder.isReady) "✓" else "✗").append('\n')
            append("API-ключ: ").append(
                if (com.example.aioverlay.settings.SettingsRepository(this@MainActivity).apiKey.isNotBlank()) "✓" else "✗"
            ).append('\n')
            append("Тапы (доступность): ").append(if (isAccessibilityOn()) "✓" else "✗")
        }
    }

    private fun showHelp() {
        val message = buildString {
            appendLine("Тапы в Android даёт только служба доступности — автокликеры из Play Market используют её же.")
            appendLine()
            appendLine("1. Настройки → Приложения → AI Overlay → меню «⋮» (три точки) → «Разрешить ограниченные настройки»")
            appendLine("2. Здесь: Настройки → Дополнительно → Спец. возможности (Настройки → Специальные возможности)")
            appendLine("3. Найдите «AI Overlay Screen Control» → включить → «Разрешить»")
            appendLine()
            appendLine("ЕСЛИ ПЕРЕКЛЮЧАТЕЛЬ СЕРЫЙ (Redmi/Xiaomi/POCO):")
            appendLine("1. Настройки → О телефоне → 7 тапов по «Версия MIUI/HyperOS» → появятся «Для разработчиков»")
            appendLine("2. Для разработчиков → включите «Установка через USB» и «Отладка по USB (настройки безопасности)»")
            appendLine("   (нужна SIM-карта и вход в Mi-аккаунт; может быть таймер ~10 минут — это нормально)")
            appendLine("3. После этого переключатель доступности разблокируется")
            appendLine()
            appendLine("Без тапов ИИ всё равно: видит экран (скриншоты), открывает приложения, сайты, панели Wi-Fi/Bluetooth, звонилку и меню отправки.")
        }
        AlertDialog.Builder(this)
            .setTitle("Как включить тапы")
            .setMessage(message)
            .setPositiveButton("Понятно", null)
            .show()
    }

    private fun space(): TextView = TextView(this).apply { setPadding(0, 16, 0, 16) }

    private fun button(label: String, action: () -> Unit): Button =
        Button(this).apply { text = label; setOnClickListener { action() } }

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
