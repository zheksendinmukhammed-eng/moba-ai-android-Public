package com.example.aioverlay.ai

import android.graphics.Bitmap
import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream

class AgentSession(
    private val settings: com.example.aioverlay.settings.SettingsRepository,
    private val executor: ToolExecutor,
    private val onAssistantText: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val onThinking: (Boolean) -> Unit
) {
    private val client = OpenRouterClient(settings)
    private val messages = JSONArray()
    private val scope = CoroutineScope(Dispatchers.Main)
    private var lastScreenshot: Bitmap? = null

    init {
        messages.put(
            JSONObject().put("role", "system").put("content", settings.systemPrompt)
        )
    }

    fun sendUserText(text: String) {
        messages.put(JSONObject().put("role", "user").put("content", text))
        runTurn()
    }

    fun attachScreenshot(bitmap: Bitmap) {
        lastScreenshot = bitmap
    }

    private fun runTurn() {
        scope.launch {
            onThinking(true)
            try {
                var guard = 0
                while (guard++ < 12) {
                    val result = withContext(Dispatchers.IO) {
                        client.chat(messages, ToolRegistry.schemas())
                    } ?: run {
                        onError(
                            "Модели недоступны: ${client.lastError ?: "неизвестная ошибка"}.\n" +
                                "Проверьте настройки (шаг 3): адрес API должен соответствовать вашему ключу " +
                                "(Gemini, Groq или OpenRouter), а модели — быть указаны верно."
                        )
                        return@launch
                    }
                    val msg = result.assistantMessage
                    messages.put(JSONObject().put("role", "assistant").put("content", msg.optString("content", "")))

                    val toolCalls = msg.optJSONArray("tool_calls")
                    if (toolCalls == null || toolCalls.length() == 0) {
                        val text = msg.optString("content", "")
                        if (text.isNotBlank()) onAssistantText(text)
                        break
                    }
                    for (i in 0 until toolCalls.length()) {
                        val call = toolCalls.getJSONObject(i)
                        val fn = call.getJSONObject("function")
                        val args = JSONObject(fn.optString("arguments", "{}"))
                        val output = executor.execute(fn.getString("name"), args)
                        messages.put(
                            JSONObject()
                                .put("role", "tool")
                                .put("tool_call_id", call.getString("id"))
                                .put("content", output)
                        )
                    }
                }
            } catch (e: Exception) {
                onError("Ошибка: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                onThinking(false)
            }
        }
    }

    fun screenshotAsBase64(): String? {
        val bitmap = lastScreenshot ?: return null
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 60, stream)
        return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
    }
}
