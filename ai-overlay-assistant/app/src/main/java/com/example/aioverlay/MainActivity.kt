package com.example.aioverlay

import android.Manifest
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
import android.widget.Toast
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
        root.addView(button("2. Служба доступности (или Shizuku ниже)") {
            if (isAccessibilityOn()) toast("Уже включено ✓")
            else {
                toast("Найдите «AI Overlay Screen Control» и включите; если переключатель заблокирован — см. подсказку внизу")
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        })
        root.addView(button("2b. Shizuku — управление экраном БЕЗ доступности") {
            when {
                com.example.aioverlay.screen.ShizukuControl.granted() -> toast("Shizuku подключён ✓")
                com.example.aioverlay.screen.ShizukuControl.binderAlive() -> {
                    toast("Выдаю разрешение Shizuku…")
                    com.example.aioverlay.screen.ShizukuControl.requestPermission()
                }
                else -> {
                    if (!com.example.aioverlay.screen.ShizukuControl.openManager(this)) {
                        toast("Установите Shizuku (github.com/RikkaApps/Shizuku → Releases), запустите его через «Беспроводная отладка», затем вернитесь")
                        startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/RikkaApps/Shizuku/releases"))
                        )
                    }
                }
            }
        })
        root.addView(button("3. Запись экрана и микрофон") {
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
        root.addView(button("4. API-ключ OpenRouter") {
            startActivity(Intent(this, SettingsActivity::class.java))
        })
        root.addView(button("❓ ПОДРОБНАЯ ИНСТРУКЦИЯ: как включить тапы") { showHelp() })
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
                    val screenControl = isAccessibilityOn() || com.example.aioverlay.screen.ShizukuControl.available()
                    toast(
                        if (screenControl) "Запускаю… управление экраном активно"
                        else "Запускаю… чат-режим (без управления экраном)"
                    )
                    startService(Intent(this, com.example.aioverlay.overlay.FloatingOverlayService::class.java))
                }
            }
        })
        root.addView(hint())
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        status.text = buildString {
            append("Поверх окон: ").append(if (Settings.canDrawOverlays(this@MainActivity)) "✓" else "✗").append('\n')
            append("Доступность: ").append(if (isAccessibilityOn()) "✓" else "✗").append('\n')
            append("Shizuku: ").append(
                if (com.example.aioverlay.screen.ShizukuControl.granted()) "✓"
                else if (com.example.aioverlay.screen.ShizukuControl.binderAlive()) "запущен, нужно разрешение"
                else "не установлен"
            ).append('\n')
            append("Экран: ").append(if (CaptureResultHolder.isReady) "✓" else "✗").append('\n')
            append("API-ключ: ").append(
                if (com.example.aioverlay.settings.SettingsRepository(this@MainActivity).apiKey.isNotBlank()) "✓" else "✗"
            )
        }
    }

    private fun showHelp() {
        val message = buildString {
            appendLine("ТАПЫ работают через Шизуку или службу доступности — другого способа в Android нет.")
            appendLine()
            appendLine("СПОСОБ 1 — ШИЗУКУ (рекомендую, только телефон, без ПК):")
            appendLine("1. Установите Shizuku: github.com/RikkaApps/Shizuku/releases (файл shizuku-…apk)")
            appendLine("2. Настройки → О телефоне → 7 раз тапните «Номер сборки» → появятся «Для разработчиков»")
            appendLine("3. Для разработчиков → включите «Беспроводная отладка»")
            appendLine("4. Откройте Shizuku → «Запуск через беспроводную отладку» → «Сопряжение»")
            appendLine("5. Телефон покажет код из 6 цифр — введите его в Shizuku (появится уведомление или окно ввода)")
            appendLine("6. После сопряжения в Shizuku нажмите «Запустить»")
            appendLine("7. Вернитесь сюда, нажмите «2b. Shizuku» → «Разрешить» → статус Shizuku ✓")
            appendLine()
            appendLine("СПОСОБ 2 — СЛУЖБА ДОСТУПНОСТИ:")
            appendLine("1. Настройки → Приложения → AI Overlay → меню «⋮» → «Разрешить ограниченные настройки»")
            appendLine("2. Настройки → Спец. возможности (Специальные возможности) → «AI Overlay Screen Control» → включить → «Разрешить»")
            appendLine()
            appendLine("ЕСЛИ У ВАС XIAOMI / REDMI / POCO:")
            appendLine("В «Для разработчиков» также включите «Установка через USB» и «Отладка по USB (настройки безопасности)» — иначе Шизуку и доступность будут блокироваться.")
            appendLine()
            appendLine("После любого способа нажмите «ЗАПУСТИТЬ АССИСТЕНТА» — статус покажет «управление экраном активно».")
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Как включить управление экраном")
            .setMessage(message)
            .setPositiveButton("Понятно", null)
            .show()
    }

    private fun hint(): TextView = TextView(this).apply {
        text = "Если переключатель доступности серый и появляется «Ограниченная настройка»:\n" +
            "Настройки → Приложения → AI Overlay → меню «⋮» вверху → «Разрешить ограниченные настройки», затем повторите шаг 2."
        setPadding(0, 32, 0, 0)
        textSize = 13f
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
