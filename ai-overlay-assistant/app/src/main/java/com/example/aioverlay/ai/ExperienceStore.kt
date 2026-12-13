package com.example.aioverlay.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class ExperienceStore(context: Context) {

    data class Entry(
        val command: String,
        val calls: JSONArray,
        val context: String,
        var ok: Int,
        var fail: Int
    )

    private val file = File(context.filesDir, "experience.json")
    private val items = mutableListOf<Entry>()

    init {
        load()
    }

    private fun load() {
        try {
            if (!file.exists()) return
            val arr = JSONArray(file.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                items.add(
                    Entry(
                        o.getString("c"),
                        o.getJSONArray("calls"),
                        o.optString("ctx"),
                        o.optInt("ok"),
                        o.optInt("fail")
                    )
                )
            }
        } catch (e: Exception) {
            items.clear()
        }
    }

    private fun save() {
        try {
            val arr = JSONArray()
            for (e in items) {
                arr.put(
                    JSONObject()
                        .put("c", e.command)
                        .put("calls", e.calls)
                        .put("ctx", e.context)
                        .put("ok", e.ok)
                        .put("fail", e.fail)
                )
            }
            file.writeText(arr.toString())
        } catch (e: Exception) {
        }
    }

    fun find(normalizedCommand: String): Entry? =
        items.lastOrNull { it.command == normalizedCommand }

    fun remember(normalizedCommand: String, calls: JSONArray, context: String) {
        if (calls.length() == 0) return
        items.removeAll { it.command == normalizedCommand }
        items.add(Entry(normalizedCommand, calls, context, 0, 0))
        if (items.size > 200) items.removeAt(0)
        save()
    }

    fun markOk(normalizedCommand: String) {
        items.lastOrNull { it.command == normalizedCommand }?.let { it.ok++; save() }
    }

    fun markFail(normalizedCommand: String) {
        items.lastOrNull { it.command == normalizedCommand }?.let { it.fail++; save() }
    }

    fun size(): Int = items.size

    companion object {
        fun normalize(text: String): String = text.lowercase()
            .replace('ё', 'е')
            .replace(Regex("[^a-zа-я0-9\\s]"), "")
            .trim()
    }
}
