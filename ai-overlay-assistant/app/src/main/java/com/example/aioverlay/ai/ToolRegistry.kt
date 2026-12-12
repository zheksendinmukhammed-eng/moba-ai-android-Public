package com.example.aioverlay.ai

import org.json.JSONArray
import org.json.JSONObject

interface ToolExecutor {
    fun execute(name: String, args: JSONObject): String
}

object ToolRegistry {

    private fun tool(name: String, description: String, properties: JSONObject, required: JSONArray): JSONObject =
        JSONObject().put("type", "function").put(
            "function", JSONObject()
                .put("name", name)
                .put("description", description)
                .put(
                    "parameters", JSONObject()
                        .put("type", "object")
                        .put("properties", properties)
                        .put("required", required)
                )
        )

    fun schemas(): JSONArray = JSONArray()
        .put(
            tool(
                "screenshot",
                "Сделать скриншот текущего экрана, чтобы увидеть, что происходит",
                JSONObject(),
                JSONArray()
            )
        )
        .put(
            tool(
                "tap",
                "Тапнуть по координатам экрана (в пикселях)",
                JSONObject()
                    .put("x", JSONObject().put("type", "integer"))
                    .put("y", JSONObject().put("type", "integer")),
                JSONArray().put("x").put("y")
            )
        )
        .put(
            tool(
                "swipe",
                "Свайп от точки к точке",
                JSONObject()
                    .put("x1", JSONObject().put("type", "integer"))
                    .put("y1", JSONObject().put("type", "integer"))
                    .put("x2", JSONObject().put("type", "integer"))
                    .put("y2", JSONObject().put("type", "integer"))
                    .put("durationMs", JSONObject().put("type", "integer")),
                JSONArray().put("x1").put("y1").put("x2").put("y2")
            )
        )
        .put(
            tool(
                "type_text",
                "Ввести текст в активное поле ввода",
                JSONObject().put("text", JSONObject().put("type", "string")),
                JSONArray().put("text")
            )
        )
        .put(
            tool(
                "screen_state",
                "Прочитать структуру активного окна: тексты, id и координаты кликабельных элементов",
                JSONObject(),
                JSONArray()
            )
        )
        .put(
            tool(
                "press",
                "Системная кнопка: back или home",
                JSONObject().put(
                    "button",
                    JSONObject().put("type", "string")
                        .put("enum", JSONArray().put("back").put("home"))
                ),
                JSONArray().put("button")
            )
        )
        .put(
            tool(
                "done",
                "Задача выполнена, сообщить результат пользователю",
                JSONObject().put("summary", JSONObject().put("type", "string")),
                JSONArray().put("summary")
            )
        )
}
