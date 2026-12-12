package com.example.aioverlay.overlay

import android.content.Context
import com.example.aioverlay.ai.AgentSession
import com.example.aioverlay.ai.ToolExecutor
import com.example.aioverlay.screen.ScreenCaptureManager
import com.example.aioverlay.screen.ScreenControlService
import com.example.aioverlay.settings.SettingsRepository
import org.json.JSONObject

class ScreenToolExecutor(
    private val context: Context,
    private val capture: ScreenCaptureManager,
    private val onScreenshot: (JSONObject) -> Unit
) : ToolExecutor {

    private val settings = SettingsRepository(context)

    override fun execute(name: String, args: JSONObject): String {
        val screen = ScreenControlService.instance
        return when (name) {
            "screenshot" -> {
                val bitmap = capture.capture()
                if (bitmap == null) "Не удалось сделать скриншот. Проверьте разрешение записи экрана."
                else {
                    val desc = describeScreen()
                    onScreenshot(args)
                    "Скриншот сделан.\n$desc"
                }
            }
            "screen_state" -> describeScreen()
            "tap" -> {
                if (screen == null) "Служба доступности не включена"
                else {
                    screen.tap(args.getInt("x").toFloat(), args.getInt("y").toFloat())
                    "Тап выполнен: (${args.getInt("x")}, ${args.getInt("y")})"
                }
            }
            "swipe" -> {
                if (screen == null) "Служба доступности не включена"
                else {
                    screen.swipe(
                        args.getInt("x1").toFloat(), args.getInt("y1").toFloat(),
                        args.getInt("x2").toFloat(), args.getInt("y2").toFloat(),
                        args.optLong("durationMs", 300)
                    )
                    "Свайп выполнен"
                }
            }
            "type_text" -> {
                if (screen?.typeText(args.getString("text")) == true) "Текст введён"
                else "Не удалось ввести текст: нет фокуса в поле ввода"
            }
            "press" -> {
                val button = args.optString("button")
                if (button == "home") screen?.pressHome() else screen?.pressBack()
                "Нажата кнопка $button"
            }
            "done" -> "Задача завершена: ${args.optString("summary")}"
            else -> "Неизвестный инструмент: $name"
        }
    }

    private fun describeScreen(): String {
        val screen = ScreenControlService.instance ?: return "Служба доступности не включена"
        return "Текущий экран:\n" + screen.screenDescription().take(4000)
    }
}
