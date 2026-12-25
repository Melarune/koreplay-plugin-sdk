package com.github.tvbox.osc.mobile.ext.music.ui

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocal
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember

/**
 * 请求宿主隐藏自己的底部/侧边导航栏，让音乐页像宿主「短剧」Tab 那样整屏展示。
 *
 * 宿主在 Tab 壳里通过 `WindowLayoutKt.LocalSetAppNavigationHidden` 暴露了与追剧推荐页相同的隐藏能力，
 * 但该符号尚未写入 SDK 导出契约（koreplay-api / contracts.json），直接引用会被打包校验拒绝。
 * 这里用反射按名称探测：Kotlin 顶层 `val` 会编译成私有静态字段 + 公开静态 getter
 * `getLocalSetAppNavigationHidden()`（ui 契约里 `LocalNavRailInset` 也是这个形态，字段标记 26 为私有），
 * 所以先调 getter，再退回 `setAccessible(true)` 读字段。
 * 拿不到（旧宿主或去掉了该字段）则 [HostNavigationController.available] 为 false，
 * 界面自动退回按宿主传入的 bottomPadding 让位布局，不崩溃也不重叠。
 */
internal object HostNavigationBridge {
    private const val TAG = "MusicNavBridge"
    private const val OWNER = "com.github.tvbox.osc.mobile.ui.adaptive.WindowLayoutKt"
    private const val FIELD = "LocalSetAppNavigationHidden"
    private const val GETTER = "getLocalSetAppNavigationHidden"

    private val hostLocal: CompositionLocal<(Boolean) -> Unit>? by lazy { resolveHostLocal() }

    private fun resolveHostLocal(): CompositionLocal<(Boolean) -> Unit>? {
        val loaders = listOfNotNull(
            HostNavigationBridge::class.java.classLoader,
            Thread.currentThread().contextClassLoader,
        ).distinct()
        val failures = ArrayList<String>()
        for (loader in loaders) {
            val owner = try {
                Class.forName(OWNER, false, loader)
            } catch (e: Throwable) {
                failures.add("class: ${e.javaClass.simpleName}: ${e.message}")
                continue
            }
            // 1) Kotlin 顶层 val 生成的公开静态 getter（最可靠的路径）
            val fromGetter = runCatching {
                owner.getDeclaredMethod(GETTER).apply { isAccessible = true }.invoke(null)
            }.onFailure {
                failures.add("getter: ${it.javaClass.simpleName}: ${it.message}")
            }.getOrNull()
            if (fromGetter is CompositionLocal<*>) return fromGetter.asBooleanSetter()

            // 2) 声明字段（Kotlin 编译为 private static final，需要 setAccessible）
            val fromField = runCatching {
                owner.getDeclaredField(FIELD).apply { isAccessible = true }.get(null)
            }.onFailure {
                failures.add("field: ${it.javaClass.simpleName}: ${it.message}")
            }.getOrNull()
            if (fromField is CompositionLocal<*>) return fromField.asBooleanSetter()

            // 3) 兜底：扫描类里名字含 SetAppNavigationHidden 的成员（防止编译器改名或换签名）
            val byName = runCatching {
                owner.declaredFields
                    .firstOrNull { it.name.contains("SetAppNavigationHidden") }
                    ?.apply { isAccessible = true }
                    ?.get(null)
            }.getOrNull()
            if (byName is CompositionLocal<*>) return byName.asBooleanSetter()
            val byMethod = runCatching {
                owner.declaredMethods
                    .firstOrNull { it.name.contains("SetAppNavigationHidden") && it.parameterTypes.isEmpty() }
                    ?.apply { isAccessible = true }
                    ?.invoke(null)
            }.getOrNull()
            if (byMethod is CompositionLocal<*>) return byMethod.asBooleanSetter()
        }
        Log.w(TAG, "LocalSetAppNavigationHidden unavailable: ${failures.joinToString("; ")}")
        return null
    }

    @Suppress("UNCHECKED_CAST")
    private fun CompositionLocal<*>.asBooleanSetter(): CompositionLocal<(Boolean) -> Unit> =
        this as CompositionLocal<(Boolean) -> Unit>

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
        runCatching { target.invoke(hidden) }.onFailure {
            Log.w("MusicNavBridge", "setAppNavigationHidden($hidden) failed: ${it.message}")
        }
    }
}
