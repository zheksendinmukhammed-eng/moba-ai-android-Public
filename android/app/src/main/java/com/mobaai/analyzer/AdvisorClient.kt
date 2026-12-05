package com.mobaai.analyzer

import android.util.Log
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Клиент советника: отправляет состояние экрана в Termux (127.0.0.1)
 * и получает текстовую подсказку. Никаких команд ввода.
 */
class AdvisorClient(private val port: Int, private val timeoutMs: Int = 800) {

    fun ask(state: JSONObject): JSONObject? {
        var socket: Socket? = null
        return try {
            socket = Socket()
            socket.connect(InetSocketAddress("127.0.0.1", port), timeoutMs)
            socket.soTimeout = timeoutMs
            val writer = OutputStreamWriter(socket.outputStream, Charsets.UTF_8)
            writer.write(state.toString() + "\n")
            writer.flush()
            val reader = BufferedReader(InputStreamReader(socket.inputStream, Charsets.UTF_8))
            val line = reader.readLine() ?: return null
            JSONObject(line)
        } catch (e: Exception) {
            Log.w("MobaAi", "Советник недоступен: ${e.message}")
            null
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
        }
    }

    fun close() {
    }
}
