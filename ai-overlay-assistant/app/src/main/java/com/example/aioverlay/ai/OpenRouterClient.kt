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

    /** Sends the conversation; returns null when every model is exhausted. */
    fun chat(messages: JSONArray, tools: JSONArray): Result? {
        var model = settings.currentModel() ?: return null
        repeat(settings.models.size) {
            val response = callOnce(model, messages, tools)
            val ok = response.optInt("code", -1)
            if (ok == 200) {
                val body = JSONObject(response.getString("body"))
                val choice = body.getJSONArray("choices").getJSONObject(0)
                return Result(choice.getJSONObject("message"), model)
            }
            if (!isRateLimitError(ok, response.optString("body"))) return null
            model = settings.advanceModel() ?: return null
        }
        return null
    }

    private fun isRateLimitError(code: Int, body: String): Boolean =
        code == 429 || code == 402 ||
            body.contains("rate limit", ignoreCase = true) ||
            body.contains("insufficient", ignoreCase = true)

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
            .url("https://openrouter.ai/api/v1/chat/completions")
            .header("Authorization", "Bearer ${settings.apiKey}")
            .header("HTTP-Referer", "https://github.com/ai-overlay-assistant")
            .header("X-Title", "AI Overlay Assistant")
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
