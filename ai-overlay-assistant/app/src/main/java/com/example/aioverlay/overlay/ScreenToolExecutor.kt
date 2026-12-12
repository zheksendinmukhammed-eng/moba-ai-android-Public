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
