package com.example.aioverlay

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import com.example.aioverlay.settings.SettingsRepository

class SettingsActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = SettingsRepository(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }

        val apiUrl = EditText(this).apply {
            hint = "Адрес API (OpenRouter, Gemini, Groq…)"
            setText(settings.apiUrl)
        }
        val apiKey = EditText(this).apply {
            hint = "API-ключ провайдера"
            setText(settings.apiKey)
        }
        val models = EditText(this).apply {
            hint = "Модели через запятую (порядок = приоритет)"
            setText(settings.models.joinToString(","))
        }
        val systemPrompt = EditText(this).apply {
            hint = "Системный промпт"
            setText(settings.systemPrompt)
        }

        root.addView(apiUrl)
        root.addView(apiKey)
        root.addView(models)
        root.addView(systemPrompt)
        root.addView(Button(this).apply {
            text = "Сохранить"
            setOnClickListener {
                settings.apiUrl = apiUrl.text.toString().trim()
                settings.apiKey = apiKey.text.toString().trim()
                settings.models = models.text.toString().split(",").map { it.trim() }.filter { it.isNotEmpty() }
                settings.resetModelFallback()
                settings.systemPrompt = systemPrompt.text.toString()
                finish()
            }
        })
        setContentView(root)
    }
}
