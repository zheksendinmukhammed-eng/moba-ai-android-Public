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
    private val experience: ExperienceStore,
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
        val normalized = ExperienceStore.normalize(text)
        val saved = experience.find(normalized)
        if (saved != null && replayIsSafe(saved)) {
            replay(normalized, saved, text)
        } else {
            messages.put(JSONObject().put("role", "user").put("content", text))
            runTurn(normalized)
        }
    }

    private fun replay(normalized: String, saved: ExperienceStore.Entry, originalText: String) {
        scope.launch {
            onThinking(true)
            var ok = true
            val firstLine = StringBuilder()
            try {
                for (i in 0 until saved.calls.length()) {
                    val call = saved.calls.getJSONObject(i)
                    val output = executor.execute(
                        call.optString("n"),
                        call.optJSONObject("a") ?: JSONObject()
                    )
                    if (firstLine.isEmpty()) firstLine.append(output)
                    if (output.contains("выключено") || output.contains("Не удалось") ||
                        output.contains("не найдено", ignoreCase = true)
                    ) {
                        ok = false
                        break
                    }
                }
            } catch (e: Exception) {
                ok = false
            }
            if (ok) {
                experience.markOk(normalized)
                onAssistantText("Выполнил из памяти (офлайн, без ИИ и лимитов): $firstLine")
            } else {
                experience.markFail(normalized)
                onAssistantText("Мой прошлый способ для этого не сработал — спрошу у ИИ…")
                messages.put(JSONObject().put("role", "user").put("content", originalText))
                runTurn(normalized)
            }
            onThinking(false)
        }
    }

    private fun replayIsSafe(entry: ExperienceStore.Entry): Boolean {
        var touchesScreen = false
        for (i in 0 until entry.calls.length()) {
            when (entry.calls.getJSONObject(i).optString("n")) {
                "tap", "swipe", "type_text" -> touchesScreen = true
            }
        }
        if (!touchesScreen) return true
        val context = foregroundPackage()
        return context.isNotEmpty() && entry.context == context
    }

    private fun foregroundPackage(): String = try {
        com.example.aioverlay.screen.ScreenControlService.instance
            ?.rootInActiveWindow?.packageName?.toString() ?: ""
    } catch (e: Exception) {
        ""
    }

    fun attachScreenshot(bitmap: Bitmap) {
        lastScreenshot = bitmap
    }

    private fun runTurn(normalizedCommand: String) {
        scope.launch {
            onThinking(true)
            val executedCalls = JSONArray()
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
                    val assistantMsg = JSONObject()
                        .put("role", "assistant")
                        .put("content", msg.optString("content", ""))
                    msg.optJSONArray("tool_calls")?.let { assistantMsg.put("tool_calls", it) }
                    messages.put(assistantMsg)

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
                        val name = fn.getString("name")
                        val output = executor.execute(name, args)
                        if (name != "done") {
                            executedCalls.put(
                                JSONObject().put("n", name).put("a", args)
                            )
                        }
                        messages.put(
                            JSONObject()
                                .put("role", "tool")
                                .put("tool_call_id", call.getString("id"))
                                .put("content", output)
                        )
                    }
                }
                if (executedCalls.length() > 0) {
                    experience.remember(normalizedCommand, executedCalls, foregroundPackage())
                    onAssistantText("Запомнил, как это делается — в следующий раз выполню мгновенно и офлайн.")
                }
                while (messages.length() > 41) {
                    messages.remove(1)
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
