package com.github.tvbox.osc.mobile.ext.music.data

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

internal fun parseObject(text: String): JsonObject {
    val element: JsonElement = JsonParser.parseString(text)
    if (!element.isJsonObject) throw IllegalArgumentException("响应不是 JSON 对象")
    return element.asJsonObject
}

internal fun parseArray(text: String): JsonArray {
    val element: JsonElement = JsonParser.parseString(text)
    if (!element.isJsonArray) throw IllegalArgumentException("响应不是 JSON 数组")
    return element.asJsonArray
}

internal fun JsonObject.obj(key: String): JsonObject? {
    val element = get(key) ?: return null
    return if (element.isJsonObject) element.asJsonObject else null
}

internal fun JsonObject.arr(key: String): JsonArray? {
    val element = get(key) ?: return null
    return if (element.isJsonArray) element.asJsonArray else null
}

internal fun JsonObject.str(key: String, default: String = ""): String {
    val element = get(key) ?: return default
    if (element.isJsonNull) return default
    if (element.isJsonPrimitive) return element.asString
    return default
}

internal fun JsonObject.lng(key: String, default: Long = 0L): Long {
    val element = get(key) ?: return default
    if (!element.isJsonPrimitive) return default
    val primitive = element.asJsonPrimitive
    if (primitive.isNumber) return runCatching { primitive.asLong }.getOrDefault(default)
    return primitive.asString.trim().toLongOrNull() ?: default
}

internal fun JsonObject.int(key: String, default: Int = 0): Int {
    val value = lng(key, Long.MIN_VALUE)
    return if (value == Long.MIN_VALUE) default else value.toInt()
}

internal fun JsonObject.bool(key: String, default: Boolean = false): Boolean {
    val element = get(key) ?: return default
    if (!element.isJsonPrimitive) return default
    val primitive = element.asJsonPrimitive
    if (primitive.isBoolean) return primitive.asBoolean
    return when (primitive.asString.lowercase()) {
        "true", "1" -> true
        "false", "0" -> false
        else -> default
    }
}

internal fun JsonObject.intList(key: String): List<Long> {
    val array = arr(key) ?: return emptyList()
    return array.mapNotNull { element ->
        if (element.isJsonPrimitive) element.asString.trim().toLongOrNull() else null
    }
}

/** 把 "MUSIC_228908" 或数字统一成纯数字 rid 字符串。 */
internal fun cleanNumericId(raw: String): String = raw.substringAfterLast('_').trim()
