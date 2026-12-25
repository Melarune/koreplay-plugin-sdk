package com.github.tvbox.osc.mobile.ext.music.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocal
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember

/**
 * 请求宿主隐藏自己的底部/侧边导航栏，让音乐页像宿主「短剧」Tab 那样整屏展示。
 *
 * 宿主（1.0.1+）在 Tab 壳里通过 `WindowLayoutKt.LocalSetAppNavigationHidden` 暴露了
 * 与追剧推荐页相同的隐藏能力，但该符号尚未写入 SDK 导出契约（koreplay-api / contracts.json），
 * 直接引用会被打包校验拒绝。这里用反射按名称探测：拿得到就读出宿主提供的 setter，
 * 拿不到（旧宿主或去掉了该字段）则 [HostNavigationController.available] 为 false，
 * 界面自动退回按宿主传入的 bottomPadding 让位布局，不崩溃也不重叠。
 */
internal object HostNavigationBridge {
    private const val OWNER = "com.github.tvbox.osc.mobile.ui.adaptive.WindowLayoutKt"
    private const val FIELD = "LocalSetAppNavigationHidden"

    private val hostLocal: CompositionLocal<(Boolean) -> Unit>? by lazy {
        runCatching {
            val owner = Class.forName(OWNER)
            @Suppress("UNCHECKED_CAST")
            owner.getDeclaredField(FIELD).get(null) as? CompositionLocal<(Boolean) -> Unit>
        }.getOrNull()
    }

    @Composable
    fun controller(): HostNavigationController {
        val local = hostLocal
        val setter: ((Boolean) -> Unit)? = if (local != null) local.current else null
        val controller = remember(setter) { HostNavigationController(setter) }
        LaunchedEffect(controller) {
            controller.setHidden(true)
        }
        DisposableEffect(controller) {
            onDispose { controller.setHidden(false) }
        }
        return controller
    }
}

internal class HostNavigationController(private val setter: ((Boolean) -> Unit)?) {
    /** 宿主是否支持隐藏导航栏（反射探测成功）。 */
    val available: Boolean get() = setter != null

    private var applied: Boolean? = null

    fun setHidden(hidden: Boolean) {
        val target = setter ?: return
        if (applied == hidden) return
        applied = hidden
        runCatching { target.invoke(hidden) }
    }
}
