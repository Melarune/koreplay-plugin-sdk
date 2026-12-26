package com.github.tvbox.osc.mobile.ext.music.lx

import com.github.tvbox.osc.mobile.ext.music.model.BuiltinUrlSources
import java.io.ByteArrayInputStream
import java.util.Base64
import java.util.zip.GZIPInputStream

internal data class LxScriptMeta(
    val name: String = "未命名 LX 脚本",
    val version: String = "",
    val author: String = "",
    val description: String = "",
    val homepage: String = "",
) {
    fun displayName(): String = if (version.isBlank()) name else "$name $version"
}

internal object LxScript {
    private val META_REGEX = Regex("""^\s*\*?\s*@(name|version|author|description|homepage|link)\s+(.+?)\s*$""")

    /** 解码随插件分发的内置 LX 脚本（GZIP + Base64 分片）；未知来源返回 null。 */
    fun decodeBuiltin(sourceId: String): String? {
        val encoded = when (sourceId) {
            BuiltinUrlSources.FISH -> BuiltinLxScript.FISH_GZIP_BASE64
            BuiltinUrlSources.CHANGQING -> BuiltinLxScript.CHANGQING_GZIP_BASE64
            BuiltinUrlSources.XINGHAI -> BuiltinLxScript.XINGHAI_GZIP_BASE64
            BuiltinUrlSources.JIEXIANG -> BuiltinLxScript.JIEXIANG_GZIP_BASE64
            BuiltinUrlSources.DOUBAO -> BuiltinLxScript.DOUBAO_GZIP_BASE64
            BuiltinUrlSources.QIXIAN -> BuiltinLxScript.QIXIAN_GZIP_BASE64
            else -> return null
        }
        val raw = Base64.getDecoder().decode(encoded.joinToString(""))
        GZIPInputStream(ByteArrayInputStream(raw)).use { input ->
            return input.readBytes().toString(Charsets.UTF_8)
        }
    }

    fun decodeAllBuiltins(): Map<String, String> =
        BuiltinUrlSources.builtinIds.mapNotNull { id -> decodeBuiltin(id)?.let { id to it } }.toMap()

    /**
     * 解析脚本头部注释中的元信息。
     * homepage 与 link 都会写入 currentScriptInfo，部分脚本（如屿溪 · 沉音）会校验其中的 homepage 字符串。
     */
    fun parseMeta(code: String): LxScriptMeta {
        var name = ""
        var version = ""
        var author = ""
        var description = ""
        var homepage = ""
        var link = ""
        code.lineSequence().take(40).forEach { line ->
            val match = META_REGEX.find(line) ?: return@forEach
            val value = match.groupValues[2]
            when (match.groupValues[1]) {
                "name" -> if (name.isBlank()) name = value
                "version" -> if (version.isBlank()) version = value
                "author" -> if (author.isBlank()) author = value
                "description" -> if (description.isBlank()) description = value
                "homepage" -> if (homepage.isBlank()) homepage = value
                "link" -> if (link.isBlank()) link = value
            }
        }
        return LxScriptMeta(
            name = name.ifBlank { "未命名 LX 脚本" },
            version = version,
            author = author,
            description = description,
            homepage = homepage.ifBlank { link },
        )
    }

    /** 导入前的基本校验，返回错误提示文案，合法时返回 null。 */
    fun validate(code: String): String? {
        val trimmed = code.trim()
        if (trimmed.isEmpty()) return "脚本内容为空"
        if (trimmed.length < 40) return "脚本内容过短，不像有效的 LX 音源脚本"
        if (!trimmed.contains("lx") && !trimmed.contains("EVENT_NAMES")) {
            return "未找到 globalThis.lx 相关调用，可能不是 LX 音源脚本"
        }
        return null
    }
}
