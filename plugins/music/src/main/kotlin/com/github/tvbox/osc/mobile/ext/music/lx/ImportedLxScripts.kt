package com.github.tvbox.osc.mobile.ext.music.lx

import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.UrlSourceDef
import com.github.tvbox.osc.mobile.ext.music.model.UrlSourceKind
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.security.MessageDigest

/** 通过文件或 URL 导入的一个 LX 音源脚本，每个脚本独立成为一个可开关的取链音源。 */
internal data class ImportedLxScript(
    val id: String,
    val name: String,
    val version: String = "",
    val origin: String = "",
    val code: String,
) {
    fun displayName(): String = if (version.isBlank()) name else "$name $version"
}

/** 导入脚本列表的纯数据操作与持久化编解码（不依赖 Android，便于单测）。 */
internal object ImportedLxScripts {
    const val ID_PREFIX = "imported-"

    fun isImportedId(sourceId: String): Boolean = sourceId.startsWith(ID_PREFIX)

    fun idFor(code: String): String = ID_PREFIX + md5Hex(code.trim().removePrefix("\uFEFF").trim()).take(12)

    /**
     * 根据源码创建或更新一个导入条目：内容相同（id 相同）时替换并保留原位置，否则追加到末尾。
     * 返回新列表与对应条目。
     */
    fun upsert(
        existing: List<ImportedLxScript>,
        code: String,
        origin: String,
        fallbackName: String = "",
    ): Pair<List<ImportedLxScript>, ImportedLxScript> {
        val cleaned = code.trim().removePrefix("\uFEFF").trim()
        val meta = LxScript.parseMeta(cleaned)
        val id = idFor(cleaned)
        val name = meta.name.takeIf { it.isNotBlank() && it != "未命名 LX 脚本" }
            ?: fallbackName.trim().takeIf { it.isNotBlank() }
            ?: "导入音源 ${existing.size + 1}"
        val item = ImportedLxScript(
            id = id,
            name = name,
            version = meta.version,
            origin = origin.trim(),
            code = cleaned,
        )
        val index = existing.indexOfFirst { it.id == id }
        val next = if (index >= 0) {
            existing.toMutableList().also { it[index] = item }
        } else {
            existing + item
        }
        return next to item
    }

    fun remove(existing: List<ImportedLxScript>, id: String): List<ImportedLxScript> =
        existing.filterNot { it.id == id }

    fun sourceDef(script: ImportedLxScript): UrlSourceDef = UrlSourceDef(
        id = script.id,
        name = script.name,
        kind = UrlSourceKind.LX,
        description = script.origin.takeIf { it.isNotBlank() }?.let { "导入自 $it" } ?: "通过文件或 URL 导入的 LX 脚本",
        platforms = Platform.entries,
        builtin = false,
    )

    fun sourceDefs(scripts: List<ImportedLxScript>): List<UrlSourceDef> = scripts.map(::sourceDef)

    fun encode(scripts: List<ImportedLxScript>): String {
        val array = JsonArray()
        scripts.forEach { script ->
            val obj = JsonObject()
            obj.addProperty("id", script.id)
            obj.addProperty("name", script.name)
            obj.addProperty("version", script.version)
            obj.addProperty("origin", script.origin)
            obj.addProperty("code", script.code)
            array.add(obj)
        }
        return array.toString()
    }

    fun decode(raw: String?): List<ImportedLxScript> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { JsonParser().parse(raw) }.getOrNull()
            ?.takeIf { it.isJsonArray }
            ?.asJsonArray
            ?: return emptyList()
        val out = ArrayList<ImportedLxScript>(array.size())
        for (element in array) {
            if (!element.isJsonObject) continue
            val obj = element.asJsonObject
            val code = obj.get("code")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            if (code.isBlank()) continue
            val id = obj.get("id")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() } ?: idFor(code)
            val name = obj.get("name")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }
                ?: LxScript.parseMeta(code).name
            out.add(
                ImportedLxScript(
                    id = id,
                    name = name,
                    version = obj.get("version")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty(),
                    origin = obj.get("origin")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty(),
                    code = code,
                ),
            )
        }
        return out.distinctBy { it.id }
    }

    private fun md5Hex(text: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
        val out = StringBuilder(digest.size * 2)
        for (byte in digest) {
            val value = byte.toInt() and 0xFF
            if (value < 0x10) out.append('0')
            out.append(Integer.toHexString(value))
        }
        return out.toString()
    }
}
