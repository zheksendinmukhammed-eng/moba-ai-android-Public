package com.example.aioverlay.settings

import android.content.Context
import android.content.SharedPreferences

class SettingsRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("ai_overlay_settings", Context.MODE_PRIVATE)

    var apiKey: String
        get() = prefs.getString(KEY_API_KEY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_API_KEY, value).apply()

    var models: List<String>
        get() {
            val raw = prefs.getString(KEY_MODELS, DEFAULT_MODELS) ?: DEFAULT_MODELS
            return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        }
        set(value) = prefs.edit().putString(KEY_MODELS, value.joinToString(",")).apply()

    var activeModelIndex: Int
        get() = prefs.getInt(KEY_ACTIVE_MODEL, 0)
        set(value) = prefs.edit().putInt(KEY_ACTIVE_MODEL, value).apply()

    var systemPrompt: String
        get() = prefs.getString(
            KEY_SYSTEM_PROMPT,
            "Ты ассистент, встроенный поверх приложений Android. Помогай текстом и голосом: отвечай, пиши, переводи, объясняй. " +
                "Если доступно управление экраном — сначала делай скриншот, чтобы понять контекст, затем тапай и свайпай пошагово. " +
                "Если инструменты экрана недоступны — не пытайся ими пользоваться, просто помогай текстом."
        ) ?: ""
        set(value) = prefs.edit().putString(KEY_SYSTEM_PROMPT, value).apply()

    fun currentModel(): String? = models.getOrNull(activeModelIndex)

    fun advanceModel(): String? {
        val next = activeModelIndex + 1
        if (next >= models.size) return null
        activeModelIndex = next
        return models[next]
    }

    fun resetModelFallback() {
        activeModelIndex = 0
    }

    companion object {
        private const val KEY_API_KEY = "openrouter_api_key"
        private const val KEY_MODELS = "models"
        private const val KEY_ACTIVE_MODEL = "active_model_index"
        private const val KEY_SYSTEM_PROMPT = "system_prompt"
        private const val DEFAULT_MODELS =
            "openai/gpt-4o-mini,anthropic/claude-3.5-haiku,google/gemini-flash-1.5,meta-llama/llama-3.1-8b-instruct"
    }
}
