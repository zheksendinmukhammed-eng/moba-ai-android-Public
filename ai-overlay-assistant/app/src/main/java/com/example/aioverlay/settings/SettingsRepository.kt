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

    fun effectiveUrl(): String = when {
        providerOfKey(apiKey) == "gemini" && !apiUrl.contains("generativelanguage") -> URL_GEMINI
        providerOfKey(apiKey) == "groq" && !apiUrl.contains("groq") -> URL_GROQ
        providerOfKey(apiKey) == "openai" && !apiUrl.contains("api.openai.com") -> URL_OPENAI
        else -> apiUrl
    }

    fun effectiveModels(): List<String> = when {
        providerOfKey(apiKey) == "gemini" && models.none { it.startsWith("gemini") } -> MODELS_GEMINI
        providerOfKey(apiKey) == "groq" && models.none { it.contains("llama") } -> MODELS_GROQ
        providerOfKey(apiKey) == "openai" && models.none { it.startsWith("gpt") } -> MODELS_OPENAI
        else -> models
    }

    fun currentModel(): String? = effectiveModels().getOrNull(activeModelIndex)

    fun advanceModel(): String? {
        val next = activeModelIndex + 1
        if (next >= effectiveModels().size) return null
        activeModelIndex = next
        return effectiveModels()[next]
    }

    fun resetModelFallback() {
        activeModelIndex = 0
    }

    companion object {
        private const val KEY_API_URL = "api_url"
        private const val KEY_API_KEY = "openrouter_api_key"

        const val URL_GEMINI = "https://generativelanguage.googleapis.com/v1beta/openai"
        const val URL_GROQ = "https://api.groq.com/openai/v1"
        const val URL_OPENROUTER = "https://openrouter.ai/api/v1"
        const val URL_OPENAI = "https://api.openai.com/v1"

        val MODELS_GEMINI = listOf("gemini-2.5-flash-lite", "gemini-2.0-flash", "gemini-2.5-flash")
        val MODELS_GROQ = listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant")
        val MODELS_OPENAI = listOf("gpt-4o-mini", "gpt-4.1-mini", "gpt-4o")

        fun providerOfKey(key: String): String = when {
            key.startsWith("AIza") || key.startsWith("AQ.") -> "gemini"
            key.startsWith("gsk_") -> "groq"
            key.startsWith("sk-or-") -> "openrouter"
            key.startsWith("sk-") -> "openai"
            else -> "unknown"
        }

        private const val KEY_MODELS = "models"
        private const val KEY_ACTIVE_MODEL = "active_model_index"
        private const val KEY_SYSTEM_PROMPT = "system_prompt"
        private const val DEFAULT_MODELS =
            "meta-llama/llama-3.3-70b-instruct:free,deepseek/deepseek-chat-v3-0324:free,qwen/qwen-2.5-72b-instruct:free,google/gemini-2.0-flash-exp:free"
    }
}
