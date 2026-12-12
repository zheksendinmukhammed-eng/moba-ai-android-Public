package com.example.aioverlay.settings

import android.content.Context
import android.content.SharedPreferences

class SettingsRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("ai_overlay_settings", Context.MODE_PRIVATE)

    var apiUrl: String
        get() = prefs.getString(
            KEY_API_URL,
            "https://openrouter.ai/api/v1"
        ) ?: "https://openrouter.ai/api/v1"
        set(value) = prefs.edit().putString(KEY_API_URL, value.trim().trimEnd('/')).apply()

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
                "Действия open_app, open_url, open_settings, share_text, dial работают всегда — используй их для реальных задач: " +
                "«включи вайфай» → open_settings wifi, «открой ютуб» → open_app YouTube. " +
                "Если доступно управление экраном (tap/swipe) — сначала делай скриншот, затем действуй пошагово. " +
                "Если tap/swipe недоступны — не пытайся ими пользоваться, решай задачу действиями и подсказками."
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
        private const val KEY_API_URL = "api_url"
        private const val KEY_API_KEY = "openrouter_api_key"
        private const val KEY_MODELS = "models"
        private const val KEY_ACTIVE_MODEL = "active_model_index"
        private const val KEY_SYSTEM_PROMPT = "system_prompt"
        private const val DEFAULT_MODELS =
            "meta-llama/llama-3.3-70b-instruct:free,deepseek/deepseek-chat-v3-0324:free,qwen/qwen-2.5-72b-instruct:free,google/gemini-2.0-flash-exp:free"
    }
}
