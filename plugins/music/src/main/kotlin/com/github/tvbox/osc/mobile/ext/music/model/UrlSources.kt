package com.github.tvbox.osc.mobile.ext.music.model

/** 音源类型：API 接口或 LX 脚本。 */
enum class UrlSourceKind(val label: String) {
    API("API 接口"),
    LX("LX 脚本"),
}

/** 一个可单独开关的播放取链音源，对应参考网页「音源管理」中的条目。 */
data class UrlSourceDef(
    val id: String,
    val name: String,
    val kind: UrlSourceKind,
    val description: String,
    val platforms: List<Platform> = Platform.entries,
    val builtin: Boolean = true,
) {
    fun supports(platform: Platform): Boolean = platforms.contains(platform)

    fun platformsLabel(): String = platforms.joinToString(" / ") { it.label.removeSuffix("音乐") }
}

/**
 * 参考网页内置的 4 个音源（默认全部启用，可在设置中逐个关闭）。
 * 导入的自定义 LX 脚本不在此列，由 [com.github.tvbox.osc.mobile.ext.music.lx.ImportedLxScripts] 动态提供，
 * 每个导入脚本都是独立音源，可单独开关与移除。
 */
object BuiltinUrlSources {
    const val NIANXIN = "nianxin"
    const val CHANGQING = "changqing"
    const val YUXI = "yuxi"
    const val CX = "cx"

    val builtin: List<UrlSourceDef> = listOf(
        UrlSourceDef(
            id = NIANXIN,
            name = "松间听雨",
            kind = UrlSourceKind.API,
            description = "念心多平台接口，直接返回音频流地址",
        ),
        UrlSourceDef(
            id = CHANGQING,
            name = "淡月疏星",
            kind = UrlSourceKind.LX,
            description = "Hei Music 聚合源",
        ),
        UrlSourceDef(
            id = YUXI,
            name = "雾隐青山",
            kind = UrlSourceKind.LX,
            description = "星海音乐源，全平台 24bit",
        ),
        UrlSourceDef(
            id = CX,
            name = "星河入梦",
            kind = UrlSourceKind.LX,
            description = "屿溪 · 沉音，母带优先",
        ),
    )

    val builtinIds: List<String> = builtin.map { it.id }

    val builtinLxIds: List<String> = listOf(CHANGQING, YUXI, CX)

    val defaultEnabledIds: Set<String> = builtinIds.toSet()

    fun find(id: String): UrlSourceDef? = builtin.firstOrNull { it.id == id }
}
