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
                val key = apiKey.text.toString().trim()
                var url = apiUrl.text.toString().trim()
                var modelList = models.text.toString().split(",").map { it.trim() }.filter { it.isNotEmpty() }
                var autoFixed = false
                when (com.example.aioverlay.settings.SettingsRepository.providerOfKey(key)) {
                    "gemini" -> if (!url.contains("generativelanguage")) {
                        url = com.example.aioverlay.settings.SettingsRepository.URL_GEMINI
                        modelList = com.example.aioverlay.settings.SettingsRepository.MODELS_GEMINI
                        autoFixed = true
                    }
                    "groq" -> if (!url.contains("groq")) {
                        url = com.example.aioverlay.settings.SettingsRepository.URL_GROQ
                        modelList = com.example.aioverlay.settings.SettingsRepository.MODELS_GROQ
                        autoFixed = true
                    }
                }
                settings.apiUrl = url
                settings.apiKey = key
                settings.models = modelList
                settings.resetModelFallback()
                settings.systemPrompt = systemPrompt.text.toString()
                if (autoFixed) {
                    android.widget.Toast.makeText(
                        this@SettingsActivity,
                        "Определил провайдера по ключу — адрес и модели обновлены автоматически",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
                finish()
            }
        })
        setContentView(root)
    }
}
