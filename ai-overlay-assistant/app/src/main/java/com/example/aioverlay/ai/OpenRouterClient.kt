package com.example.aioverlay.ai

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class OpenRouterClient(private val settings: com.example.aioverlay.settings.SettingsRepository) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    data class Result(val assistantMessage: JSONObject, val usedModel: String)

    var lastError: String? = null
        private set

    /** Sends the conversation; returns null when no model could answer. */
    fun chat(messages: JSONArray, tools: JSONArray): Result? {
        lastError = null
        val models = settings.effectiveModels()
        if (models.isEmpty()) {
            lastError = "список моделей пуст — заполните его в настройках"
            return null
        }
        val startIdx = models.indexOf(settings.currentModel()).coerceAtLeast(0)
        var last = "нет ответа от сервера"
        for (i in 0 until models.size) {
            val model = models[(startIdx + i) % models.size]
            var tries = 0
            while (tries < 2) {
                val response = callOnce(model, messages, tools)
                if (response.code == 200) {
                    val body = JSONObject(response.body)
                    val choice = body.getJSONArray("choices").getJSONObject(0)
                    return Result(choice.getJSONObject("message"), model)
                }
                last = describeError(response, model)
                if (response.code == 401 || response.code == 403 || response.code == -1) return null
                if (response.code == 429 && tries == 0) {
                    tries++
                    try { Thread.sleep(4000) } catch (e: InterruptedException) { }
                    continue
                }
                break
            }
        }
        lastError = last
        return null
    }

    private fun describeError(response: Response, model: String): String {
        val host = try {
            java.net.URI(settings.effectiveUrl()).host ?: settings.effectiveUrl()
        } catch (e: Exception) {
            settings.effectiveUrl()
        }
        return when {
            response.code == 401 || response.code == 403 ->
                "ключ отклонён сервером $host (${response.code}) — проверьте ключ и убедитесь, что адрес API соответствует провайдеру ключа (Gemini → generativelanguage.googleapis.com, Groq → api.groq.com, OpenRouter → openrouter.ai)"
            response.code == 402 ->
                "нет средств на балансе (402) — используйте бесплатные модели с «:free» в названии или пополните баланс"
            response.code == 404 ->
                "модель '$model' не найдена (404) на сервере $host — проверьте название модели"
            response.code == 429 -> when {
                response.body.contains("insufficient_quota", true) ||
                    response.body.contains("exceeded your current quota", true) ->
                    "у ключа закончилась квота (429): у OpenAI бесплатного API нет — пополните баланс на platform.openai.com или возьмите бесплатный ключ Groq (gsk_…)"
                response.body.contains("exhausted", true) || response.body.contains("Resource has been", true) ->
                    "бесплатная квота Gemini перегружена (429) — это ограничение Google на бесплатном тарифе, не ошибка приложения. Подождите минуту и повторите, либо возьмите ключ Groq (gsk_…) за 30 секунд на console.groq.com/keys — приложение настроит его само"
                response.body.contains("free-models-per-day", true) ->
                    "дневной лимит бесплатных моделей OpenRouter исчерпан (429) — повторите завтра или возьмите бесплатный ключ Groq (gsk_…)"
                else ->
                    "лимит запросов (429) — подождите минуту или смените модель/провайдера"
            }
            response.code == -1 ->
                "нет связи с сервером — проверьте интернет"
            else -> "ошибка ${response.code}: ${response.body.take(150)}"
        }
    }

    fun test(): String {
        val model = settings.currentModel()
            ?: return "✗ Ошибка: список моделей пуст — укажите модели в настройках"
        val messages = JSONArray().put(
            JSONObject().put("role", "user").put("content", "ping")
        )
        val response = callOnce(model, messages, JSONArray())
        return if (response.code == 200) "✓ Работает! Модель '$model' отвечает на запросы."
        else "✗ ${describeError(response, model)}"
    }

    private fun isRateLimitError(code: Int, body: String): Boolean =
        code == 429 || code == 402 || code == 404 ||
            body.contains("rate limit", ignoreCase = true)

    private fun callOnce(model: String, messages: JSONArray, tools: JSONArray): Response {
        val payload = JSONObject().apply {
            put("model", model)
            put("messages", messages)
            if (tools.length() > 0) {
                put("tools", tools)
                put("tool_choice", "auto")
            }
        }
        val request = Request.Builder()
            .url("${settings.effectiveUrl()}/chat/completions")
            .header("Authorization", "Bearer ${settings.apiKey}")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return try {
            http.newCall(request).execute().use { r ->
                Response(r.code, r.body?.string() ?: "")
            }
        } catch (e: Exception) {
            Response(-1, e.message ?: "network error")
        }
    }

    private data class Response(val code: Int, val body: String)
}
