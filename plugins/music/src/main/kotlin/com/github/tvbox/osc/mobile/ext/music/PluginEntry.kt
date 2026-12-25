package com.github.tvbox.osc.mobile.ext.music

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.github.tvbox.osc.mobile.ext.music.ui.MusicAppState
import com.github.tvbox.osc.mobile.ext.music.ui.MusicRoot
import com.github.tvbox.osc.mobile.ext.music.ui.MusicSettingsPage
import com.github.tvbox.osc.mobile.extension.ExtensionPage
import com.github.tvbox.osc.mobile.extension.ExtensionRegistry
import com.github.tvbox.osc.mobile.extension.LocalExtensionNavigator
import com.github.tvbox.osc.mobile.extension.MobileExtension
import com.github.tvbox.osc.mobile.extension.NavTab
import com.github.tvbox.osc.mobile.extension.SettingsEntry

/** 音乐插件入口：底部导航「音乐」+ 设置 → 其他 →「音乐」独立设置页。 */
class PluginEntry : MobileExtension {
    private var appState: MusicAppState? = null

    private fun state(context: Context): MusicAppState {
        return appState ?: MusicAppState(context.applicationContext).also { appState = it }
    }

    override fun register(registry: ExtensionRegistry) {
        registry.navTab(NavTab(
            id = "music.tab",
            label = "音乐",
            icon = Icons.Rounded.MusicNote,
            activeIcon = Icons.Rounded.MusicNote,
            order = 55,
        ) { bottomPadding ->
            val context = LocalContext.current
            val navigator = LocalExtensionNavigator.current
            val state = remember { state(context) }
            MusicRoot(state, bottomPadding) { navigator.openPage(SETTINGS_PAGE) }
        })
        registry.page(ExtensionPage(id = SETTINGS_PAGE, wallpaper = false) { onBack ->
            val context = LocalContext.current
            val state = remember { state(context) }
            MusicSettingsPage(state, onBack)
        })
        registry.settingsEntry(SettingsEntry(
            id = SETTINGS_PAGE,
            group = "其他",
            title = "音乐",
            icon = Icons.Rounded.MusicNote,
            iconColor = Color(0xFFE5534B),
            order = 35,
            value = {
                val current = appState
                if (current == null) {
                    "QQ / 酷我 / 网易 / 酷狗 / 咪咕聚合 · 多源取链"
                } else {
                    "${current.quality.label} · LX 脚本${if (current.lxEnabled) "已启用" else "未启用"}"
                }
            },
            onClick = { navigator -> navigator.openPage(SETTINGS_PAGE) },
        ))
    }

    companion object {
        const val SETTINGS_PAGE = "music.page.settings"
    }
}
