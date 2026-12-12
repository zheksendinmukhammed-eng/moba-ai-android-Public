package com.example.aioverlay

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }
        status = TextView(this).apply { text = "Настройте разрешения и запустите ассистента" }
        root.addView(status)

        fun button(label: String, action: () -> Unit): Button =
            Button(this).apply { text = label; setOnClickListener { action() } }

        root.addView(button("1. Разрешить поверх других окон") { requestOverlay() })
        root.addView(button("2. Включить службу доступности") { openAccessibility() })
        root.addView(button("3. Разрешить запись экрана") { requestScreenCapture() })
        root.addView(button("4. API-ключ OpenRouter") { startActivity(Intent(this, SettingsActivity::class.java)) })
        root.addView(button("Запустить ассистента") { startOverlay() })
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        status.text = buildString {
            append("Overlay: ${if (Settings.canDrawOverlays(this@MainActivity)) "ok" else "нет"}\n")
            append("Доступность: ${if (isAccessibilityOn()) "ok" else "нет"}")
        }
    }

    private fun requestOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        }
    }

    private fun openAccessibility() {
        if (!isAccessibilityOn()) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
    }

    private fun requestScreenCapture() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 11)
            startActivityForResult(
                (getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager)
                    .createScreenCaptureIntent(),
                42
            )
        }
    }

    private fun startOverlay() {
        if (!Settings.canDrawOverlays(this)) { requestOverlay(); return }
        startService(Intent(this, com.example.aioverlay.overlay.FloatingOverlayService::class.java))
    }

    private fun isAccessibilityOn(): Boolean {
        val expected = "$packageName/${com.example.aioverlay.screen.ScreenControlService::class.java.canonicalName}"
        return Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?.contains(expected) == true
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 42 && resultCode == RESULT_OK && data != null) {
            CaptureResultHolder.save(resultCode, data)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 11 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            // микрофон разрешён — голосовой режим готов
        }
    }
}

object CaptureResultHolder {
    var resultCode: Int = Int.MIN_VALUE
        private set
    var data: Intent? = null
        private set

    fun save(code: Int, intent: Intent) {
        resultCode = code
        data = intent
    }

    val isReady: Boolean get() = data != null
}
