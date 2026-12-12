package com.example.aioverlay.screen

import android.content.Context
import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

object ShizukuControl {

    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

    fun binderAlive(): Boolean = try {
        Shizuku.pingBinder()
    } catch (e: Throwable) {
        false
    }

    fun granted(): Boolean = try {
        binderAlive() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Throwable) {
        false
    }

    fun requestPermission() {
        if (binderAlive()) Shizuku.requestPermission(0)
    }

    fun openManager(context: Context): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
        return if (intent != null) {
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } else false
    }

    fun available(): Boolean = granted()

    private fun exec(vararg cmd: String): String = try {
        val method = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java, Array<String>::class.java, String::class.java
        )
        method.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val process = method.invoke(null, cmd, null, null) as Process
        val output = process.inputStream.use { stream ->
            stream.bufferedReader(Charsets.UTF_8).readText()
        }
        val err = process.errorStream.use { stream ->
            stream.bufferedReader(Charsets.UTF_8).readText()
        }
        process.waitFor()
        (output + err).trim()
    } catch (e: Throwable) {
        "shizuku-exec-error: ${e.message}"
    }

    fun tap(x: Int, y: Int): String = exec("input", "tap", x.toString(), y.toString())

    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long): String =
        exec("input", "swipe", x1.toString(), y1.toString(), x2.toString(), y2.toString(), durationMs.toString())

    fun typeText(text: String): String = exec("input", "text", text)

    fun keyevent(code: Int): String = exec("input", "keyevent", code.toString())

    fun screenState(): String {
        exec("rm", "-f", "/sdcard/ai_overlay_dump.xml")
        val dumpResult = exec("uiautomator", "dump", "/sdcard/ai_overlay_dump.xml")
        if (!dumpResult.contains("dumped", ignoreCase = true)) {
            return "Не удалось снять дамп экрана: $dumpResult"
        }
        val xml = exec("cat", "/sdcard/ai_overlay_dump.xml")
        exec("rm", "-f", "/sdcard/ai_overlay_dump.xml")
        return parseDump(xml).ifBlank { "На экране нет текстовых элементов" }
    }

    private val nodeRegex =
        Regex("""text="([^"]{1,120})"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"""")
    private val descRegex =
        Regex("""content-desc="([^"]{1,80})"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"""")

    private fun parseDump(xml: String): String {
        val lines = StringBuilder()
        nodeRegex.findAll(xml).take(150).forEach { m ->
            val (text, x1, y1, x2, y2) = m.destructured
            lines.append("text='$text' @(${(x1.toInt() + x2.toInt()) / 2},${(y1.toInt() + y2.toInt()) / 2})\n")
        }
        descRegex.findAll(xml).take(50).forEach { m ->
            val (desc, x1, y1, x2, y2) = m.destructured
            lines.append("desc='$desc' @(${(x1.toInt() + x2.toInt()) / 2},${(y1.toInt() + y2.toInt()) / 2})\n")
        }
        return lines.toString()
    }
}
