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
                val screen = ScreenControlService.instance
                if (screen == null) noScreenControl()
                else {
                    screen.tap(args.getInt("x").toFloat(), args.getInt("y").toFloat())
                    "Тап выполнен: (${args.getInt("x")}, ${args.getInt("y")})"
                }
            }
            "swipe" -> {
                val screen = ScreenControlService.instance
                if (screen == null) noScreenControl()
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
                val screen = ScreenControlService.instance
                if (screen?.typeText(args.getString("text")) == true) "Текст введён"
                else "Не удалось ввести текст: включите тапы (шаг 4 в приложении) или используйте действия open_app/open_settings"
            }
            "press" -> {
                val button = args.optString("button")
                val screen = ScreenControlService.instance
                if (screen == null) noScreenControl()
                else {
                    if (button == "home") screen.pressHome() else screen.pressBack()
                    "Нажата кнопка $button"
                }
            }
            "done" -> "Задача завершена: ${args.optString("summary")}"
            "open_app" -> openApp(args.getString("name"))
            "open_url" -> {
                val url = args.getString("url")
                val fixed = if (!url.startsWith("http")) "https://$url" else url
                context.startActivity(
                    android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(fixed))
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                "Открываю $fixed"
            }
            "open_settings" -> {
                val panel = when (args.optString("panel")) {
                    "wifi" -> android.provider.Settings.Panel.ACTION_WIFI
                    "bluetooth" -> "android.settings.BLUETOOTH_SETTINGS"
                    "internet" -> android.provider.Settings.Panel.ACTION_INTERNET_CONNECTIVITY
                    "volume" -> android.provider.Settings.Panel.ACTION_VOLUME
                    "nfc" -> android.provider.Settings.Panel.ACTION_NFC
                    else -> null
                }
                if (panel == null || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) {
                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    "Открыл настройки"
                } else {
                    context.startActivity(android.content.Intent(panel)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    if (panel.startsWith("android.settings.panel")) "Открыл панель настроек — подтвердите одним тапом"
                    else "Открыл настройки"
                }
            }
            "share_text" -> {
                context.startActivity(
                    android.content.Intent(android.content.Intent.ACTION_SEND)
                        .putExtra(android.content.Intent.EXTRA_TEXT, args.getString("text"))
                        .setType("text/plain")
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                "Открыл меню отправки текста"
            }
            "dial" -> {
                context.startActivity(
                    android.content.Intent(
                        android.content.Intent.ACTION_DIAL,
                        android.net.Uri.parse("tel:${args.getString("number")}")
                    ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                "Открыл звонилку"
            }
            else -> "Неизвестный инструмент: $name"
        }
    }

    private fun openApp(query: String): String {
        val pm = context.packageManager
        val apps = pm.getInstalledApplications(0)
        val q = query.trim().lowercase()
        var fallback: android.content.Intent? = null
        for (app in apps) {
            if (pm.getLaunchIntentForPackage(app.packageName) == null) continue
            val label = pm.getApplicationLabel(app).toString().lowercase()
            if (label.contains(q)) {
                val intent = pm.getLaunchIntentForPackage(app.packageName)
                    ?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return "Открыл приложение «$query»"
            }
        }
        return "Приложение «$query» не найдено. Скажите точное название из списка приложений."
    }

    private fun noScreenControl(): String =
        "Управление экраном выключено. Включите тапы (шаг 4 в приложении) или решайте задачу действиями open_app, open_settings, open_url, share_text, dial."

    private fun describeScreen(): String {
        val screen = ScreenControlService.instance
            ?: return "Чтение экрана недоступно (нужны тапы, шаг 4 в приложении)."
        return "Текущий экран:\n" + screen.screenDescription().take(4000)
    }
}
