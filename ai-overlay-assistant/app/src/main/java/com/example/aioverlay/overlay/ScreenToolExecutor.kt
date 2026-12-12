package com.example.aioverlay.overlay

import android.content.Context
import com.example.aioverlay.ai.AgentSession
import com.example.aioverlay.ai.ToolExecutor
import com.example.aioverlay.screen.ScreenCaptureManager
import com.example.aioverlay.screen.ScreenControlService
import com.example.aioverlay.screen.ShizukuControl
import com.example.aioverlay.settings.SettingsRepository
import org.json.JSONObject

class ScreenToolExecutor(
    private val context: Context,
    private val capture: ScreenCaptureManager,
    private val onScreenshot: (JSONObject) -> Unit
) : ToolExecutor {

    private val settings = SettingsRepository(context)

    override fun execute(name: String, args: JSONObject): String {
        return when (name) {
            "screenshot" -> {
                val bitmap = capture.capture()
                if (bitmap == null) "Не удалось сделать скриншот. Проверьте разрешение записи экрана."
                else {
                    onScreenshot(args)
                    "Скриншот сделан.\n${describeScreen()}"
                }
            }
            "screen_state" -> describeScreen()
            "tap" -> {
                val x = args.getInt("x"); val y = args.getInt("y")
                ScreenControlService.instance?.let {
                    it.tap(x.toFloat(), y.toFloat())
                    "Тап выполнен: ($x, $y)"
                } ?: shizukuOnly { ShizukuControl.tap(x, y); "Тап выполнен: ($x, $y)" }
            }
            "swipe" -> {
                val x1 = args.getInt("x1"); val y1 = args.getInt("y1")
                val x2 = args.getInt("x2"); val y2 = args.getInt("y2")
                val dur = args.optLong("durationMs", 300)
                ScreenControlService.instance?.let {
                    it.swipe(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat(), dur)
                    "Свайп выполнен"
                } ?: shizukuOnly { ShizukuControl.swipe(x1, y1, x2, y2, dur); "Свайп выполнен" }
            }
            "type_text" -> {
                val text = args.getString("text")
                ScreenControlService.instance?.let {
                    if (it.typeText(text)) "Текст введён" else "Не удалось ввести текст: нет фокуса в поле ввода"
                } ?: shizukuOnly { ShizukuControl.typeText(text); "Текст введён (через input)" }
            }
            "press" -> {
                val button = args.optString("button")
                val code = if (button == "home") 3 else 4
                ScreenControlService.instance?.let {
                    if (button == "home") it.pressHome() else it.pressBack()
                    "Нажата кнопка $button"
                } ?: shizukuOnly { ShizukuControl.keyevent(code); "Нажата кнопка $button" }
            }
            "done" -> "Задача завершена: ${args.optString("summary")}"
            else -> "Неизвестный инструмент: $name"
        }
    }

    private fun shizukuOnly(action: () -> String): String = when {
        ShizukuControl.available() -> action()
        ShizukuControl.binderAlive() -> "Shizuku запущен, но разрешение не выдано. Откройте приложение и нажмите кнопку Shizuku."
        else -> "Управление экраном недоступно: включите Shizuku (шаг «Shizuku» в приложении) или службу доступности."
    }

    private fun describeScreen(): String {
        ScreenControlService.instance?.let {
            return "Текущий экран:\n" + it.screenDescription().take(4000)
        }
        if (ShizukuControl.available()) return "Текущий экран:\n" + ShizukuControl.screenState().take(6000)
        return "Чтение экрана недоступно: включите Shizuku или службу доступности"
    }
}
