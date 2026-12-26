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
 * 参考网页 am-4u2.pages.dev 内置的 7 个音源（与网页顺序、名称、支持平台一致，默认全部启用）。
 * 导入的自定义 LX 脚本不在此列，由 [com.github.tvbox.osc.mobile.ext.music.lx.ImportedLxScripts] 动态提供，
 * 每个导入脚本都是独立音源，可单独开关与移除。
 */
object BuiltinUrlSources {
    const val FISH = "fish"
    const val NIANXIN = "nianxin"
    const val CHANGQING = "changqing"
    const val XINGHAI = "xinghai"
    const val JIEXIANG = "jiexiang"
    const val DOUBAO = "doubao"
    const val QIXIAN = "qixian"

    private val PLATFORMS_ALL = listOf(Platform.QQ, Platform.NETEASE, Platform.KUGOU, Platform.KUWO, Platform.MIGU)
    private val PLATFORMS_NO_NETEASE = listOf(Platform.QQ, Platform.KUGOU, Platform.KUWO, Platform.MIGU)

    val builtin: List<UrlSourceDef> = listOf(
        UrlSourceDef(
            id = FISH,
            name = "鱼声浮波",
            kind = UrlSourceKind.LX,
            description = "fish_music 聚合源",
            platforms = PLATFORMS_ALL,
        ),
        UrlSourceDef(
            id = NIANXIN,
            name = "松间听雨",
            kind = UrlSourceKind.API,
            description = "念心多平台接口，直接返回音频流地址",
            platforms = PLATFORMS_ALL,
        ),
        UrlSourceDef(
            id = CHANGQING,
            name = "淡月疏星",
            kind = UrlSourceKind.LX,
            description = "Hei Music 聚合源",
            platforms = PLATFORMS_ALL,
        ),
        UrlSourceDef(
            id = XINGHAI,
            name = "星海听涛",
            kind = UrlSourceKind.LX,
            description = "星海音乐源 v3.2.23",
            platforms = PLATFORMS_ALL,
        ),
        UrlSourceDef(
            id = JIEXIANG,
            name = "杰岸听风",
            kind = UrlSourceKind.LX,
            description = "杰翔聚合音源",
            platforms = PLATFORMS_ALL,
        ),
        UrlSourceDef(
            id = DOUBAO,
            name = "溯川听雪",
            kind = UrlSourceKind.LX,
            description = "豆包定制聚合音源",
            platforms = PLATFORMS_NO_NETEASE,
        ),
        UrlSourceDef(
            id = QIXIAN,
            name = "栖弦晚风",
            kind = UrlSourceKind.LX,
            description = "栖弦 Dev 多源音源",
            platforms = PLATFORMS_NO_NETEASE,
        ),
    )

    val builtinIds: List<String> = builtin.map { it.id }

    val builtinLxIds: List<String> = listOf(FISH, CHANGQING, XINGHAI, JIEXIANG, DOUBAO, QIXIAN)

    val defaultEnabledIds: Set<String> = builtinIds.toSet()

    fun find(id: String): UrlSourceDef? = builtin.firstOrNull { it.id == id }
}
