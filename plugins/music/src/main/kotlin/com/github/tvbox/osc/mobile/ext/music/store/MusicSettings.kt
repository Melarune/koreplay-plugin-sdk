package com.github.tvbox.osc.mobile.ext.music.store

import android.content.Context
import com.github.tvbox.osc.mobile.ext.music.model.Platform
import com.github.tvbox.osc.mobile.ext.music.model.Quality

/** 取链所需的配置快照，由设置页写入，可单独在单测中构造。 */
internal data class ResolverConfig(
    val hywApi: String = MusicSettings.DEFAULT_HYW_API,
    val hywKey: String = MusicSettings.DEFAULT_HYW_KEY,
    val vkeysApi: String = MusicSettings.DEFAULT_VKEYS_API,
    val cyapiApi: String = MusicSettings.DEFAULT_CYAPI_API,
    val kwMobiApi: String = MusicSettings.DEFAULT_KW_MOBI_API,
    val wyOfficial: Boolean = true,
)

/** 音乐插件设置（SharedPreferences）。键名带前缀避免与宿主设置冲突。 */
internal class MusicSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var quality: Quality
        get() = Quality.of(prefs.getString(KEY_QUALITY, null))
        set(value) = prefs.edit().putString(KEY_QUALITY, value.key).apply()

    var defaultPlatform: Platform
        get() = Platform.of(prefs.getString(KEY_PLATFORM, null))
        set(value) = prefs.edit().putString(KEY_PLATFORM, value.key).apply()

    /** LX 音源脚本总开关，默认关闭。 */
    var lxEnabled: Boolean
        get() = prefs.getBoolean(KEY_LX_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_LX_ENABLED, value).apply()

    /** true 使用导入的自定义脚本，false 使用内置脚本（内置脚本同样仅在 lxEnabled 时生效）。 */
    var lxUseCustom: Boolean
        get() = prefs.getBoolean(KEY_LX_CUSTOM_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_LX_CUSTOM_MODE, value).apply()

    var lxCustomScript: String
        get() = prefs.getString(KEY_LX_CUSTOM_SCRIPT, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_LX_CUSTOM_SCRIPT, value).apply()

    /** 后台播放时是否展示媒体会话与常驻通知（锁屏/通知栏控制依赖它）。 */
    var mediaSessionEnabled: Boolean
        get() = prefs.getBoolean(KEY_MEDIA_SESSION, true)
        set(value) = prefs.edit().putBoolean(KEY_MEDIA_SESSION, value).apply()

    var hywApi: String
        get() = prefs.getString(KEY_HYW_API, DEFAULT_HYW_API).orEmpty().ifBlank { DEFAULT_HYW_API }
        set(value) = prefs.edit().putString(KEY_HYW_API, value.trim()).apply()

    var hywKey: String
        get() = prefs.getString(KEY_HYW_KEY, DEFAULT_HYW_KEY).orEmpty()
        set(value) = prefs.edit().putString(KEY_HYW_KEY, value.trim()).apply()

    var vkeysApi: String
        get() = prefs.getString(KEY_VKEYS_API, DEFAULT_VKEYS_API).orEmpty().ifBlank { DEFAULT_VKEYS_API }
        set(value) = prefs.edit().putString(KEY_VKEYS_API, value.trim()).apply()

    var cyapiApi: String
        get() = prefs.getString(KEY_CYAPI_API, DEFAULT_CYAPI_API).orEmpty().ifBlank { DEFAULT_CYAPI_API }
        set(value) = prefs.edit().putString(KEY_CYAPI_API, value.trim()).apply()

    var kwMobiApi: String
        get() = prefs.getString(KEY_KW_MOBI_API, DEFAULT_KW_MOBI_API).orEmpty().ifBlank { DEFAULT_KW_MOBI_API }
        set(value) = prefs.edit().putString(KEY_KW_MOBI_API, value.trim()).apply()

    var wyOfficial: Boolean
        get() = prefs.getBoolean(KEY_WY_OFFICIAL, true)
        set(value) = prefs.edit().putBoolean(KEY_WY_OFFICIAL, value).apply()

    fun resolverConfig(): ResolverConfig = ResolverConfig(
        hywApi = hywApi,
        hywKey = hywKey,
        vkeysApi = vkeysApi,
        cyapiApi = cyapiApi,
        kwMobiApi = kwMobiApi,
        wyOfficial = wyOfficial,
    )

    fun resetResolverDefaults() {
        prefs.edit()
            .remove(KEY_HYW_API).remove(KEY_HYW_KEY).remove(KEY_VKEYS_API)
            .remove(KEY_CYAPI_API).remove(KEY_KW_MOBI_API).remove(KEY_WY_OFFICIAL)
            .apply()
    }

    companion object {
        const val PREFS_NAME = "jingplay_music"

        const val DEFAULT_HYW_API = "http://103.79.184.97/api/music/url"
        const val DEFAULT_HYW_KEY = "6C1F-53W0-GRKI-EVFG"
        const val DEFAULT_VKEYS_API = "https://api.vkeys.cn/music/tencent/song/link"
        const val DEFAULT_CYAPI_API =
            "https://cyapi.top/API/qq_music.php?apikey=1ffdf5733f5d538760e63d7e46ba17438d9f7b9dfc18c51be1109386fd74c3a1&type=json"
        const val DEFAULT_KW_MOBI_API =
            "http://nmobi.kuwo.cn/mobi.s?f=web&user=0&source=kwplayerhd_ar_6.6.6.6_tianbao_T1A_qirui.apk&type=convert_url_with_sign"

        private const val KEY_QUALITY = "music_quality"
        private const val KEY_PLATFORM = "music_default_platform"
        private const val KEY_LX_ENABLED = "music_lx_enabled"
        private const val KEY_LX_CUSTOM_MODE = "music_lx_custom_mode"
        private const val KEY_LX_CUSTOM_SCRIPT = "music_lx_custom_script"
        private const val KEY_MEDIA_SESSION = "music_media_session"
        private const val KEY_HYW_API = "music_hyw_api"
        private const val KEY_HYW_KEY = "music_hyw_key"
        private const val KEY_VKEYS_API = "music_vkeys_api"
        private const val KEY_CYAPI_API = "music_cyapi_api"
        private const val KEY_KW_MOBI_API = "music_kw_mobi_api"
        private const val KEY_WY_OFFICIAL = "music_wy_official"
    }
}
