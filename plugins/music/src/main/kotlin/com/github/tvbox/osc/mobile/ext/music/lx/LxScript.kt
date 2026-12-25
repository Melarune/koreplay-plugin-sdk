package com.github.tvbox.osc.mobile.ext.music.lx

import java.io.ByteArrayInputStream
import java.util.Base64
import java.util.zip.GZIPInputStream

internal data class LxScriptMeta(
    val name: String = "未命名 LX 脚本",
    val version: String = "",
    val author: String = "",
    val description: String = "",
) {
    fun displayName(): String = if (version.isBlank()) name else "$name $version"
}

internal object LxScript {
    private val META_REGEX = Regex("""^\s*\*?\s*@(name|version|author|description)\s+(.+?)\s*$""")

    /** 解码随插件分发的内置 LX 脚本（GZIP + Base64）。 */
    fun decodeBuiltin(): String {
        val raw = Base64.getDecoder().decode(BuiltinLxScript.CODE_GZIP_BASE64)
        GZIPInputStream(ByteArrayInputStream(raw)).use { input ->
            return input.readBytes().toString(Charsets.UTF_8)
        }
    }

    /** 解析脚本头部注释中的 @name / @version / @author / @description。 */
    fun parseMeta(code: String): LxScriptMeta {
        var name = ""
        var version = ""
        var author = ""
        var description = ""
        code.lineSequence().take(40).forEach { line ->
            val match = META_REGEX.find(line) ?: return@forEach
            when (match.groupValues[1]) {
                "name" -> if (name.isBlank()) name = match.groupValues[2]
                "version" -> if (version.isBlank()) version = match.groupValues[2]
                "author" -> if (author.isBlank()) author = match.groupValues[2]
                "description" -> if (description.isBlank()) description = match.groupValues[2]
            }
        }
        return LxScriptMeta(
            name = name.ifBlank { "未命名 LX 脚本" },
            version = version,
            author = author,
            description = description,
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
