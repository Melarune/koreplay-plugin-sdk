package com.github.tvbox.osc.mobile.ext.music.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.unit.dp

/**
 * 播放模式图标（列表循环 / 单曲循环 / 随机播放）。
 *
 * 宿主运行期只保留少量 material-icons-extended 图标类（契约中无 RepeatOne / Shuffle），
 * 因此按 Material Rounded 标准路径自绘，保证三个模式的图形互不混淆：
 * 循环双箭头、循环双箭头 + 数字 1、交叉双箭头。
 */
internal object PlayModeIcons {

    val Repeat: ImageVector by lazy {
        icon("PlayModeRepeat") {
            moveTo(7.0f, 7.0f)
            horizontalLineToRelative(10.0f)
            verticalLineToRelative(1.79f)
            curveToRelative(0.0f, 0.45f, 0.54f, 0.67f, 0.85f, 0.35f)
            lineToRelative(2.79f, -2.79f)
            curveToRelative(0.2f, -0.2f, 0.2f, -0.51f, 0.0f, -0.71f)
            lineToRelative(-2.79f, -2.79f)
            curveToRelative(-0.31f, -0.31f, -0.85f, -0.09f, -0.85f, 0.36f)
            lineTo(17.0f, 5.0f)
            lineTo(6.0f, 5.0f)
            curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
            verticalLineToRelative(4.0f)
            curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
            reflectiveCurveToRelative(1.0f, -0.45f, 1.0f, -1.0f)
            lineTo(7.0f, 7.0f)
            close()
            moveTo(17.0f, 17.0f)
            lineTo(7.0f, 17.0f)
            verticalLineToRelative(-1.79f)
            curveToRelative(0.0f, -0.45f, -0.54f, -0.67f, -0.85f, -0.35f)
            lineToRelative(-2.79f, 2.79f)
            curveToRelative(-0.2f, 0.2f, -0.2f, 0.51f, 0.0f, 0.71f)
            lineToRelative(2.79f, 2.79f)
            curveToRelative(0.31f, 0.31f, 0.85f, 0.09f, 0.85f, -0.36f)
            lineTo(7.0f, 19.0f)
            horizontalLineToRelative(11.0f)
            curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
            verticalLineToRelative(-4.0f)
            curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
            reflectiveCurveToRelative(-1.0f, 0.45f, -1.0f, 1.0f)
            verticalLineToRelative(3.0f)
            close()
        }
    }

    val RepeatOne: ImageVector by lazy {
        icon("PlayModeRepeatOne") {
            moveTo(7.0f, 7.0f)
            horizontalLineToRelative(10.0f)
            verticalLineToRelative(1.79f)
            curveToRelative(0.0f, 0.45f, 0.54f, 0.67f, 0.85f, 0.35f)
            lineToRelative(2.79f, -2.79f)
            curveToRelative(0.2f, -0.2f, 0.2f, -0.51f, 0.0f, -0.71f)
            lineToRelative(-2.79f, -2.79f)
            curveToRelative(-0.31f, -0.31f, -0.85f, -0.09f, -0.85f, 0.36f)
            lineTo(17.0f, 5.0f)
            lineTo(6.0f, 5.0f)
            curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
            verticalLineToRelative(4.0f)
            curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
            reflectiveCurveToRelative(1.0f, -0.45f, 1.0f, -1.0f)
            lineTo(7.0f, 7.0f)
            close()
            moveTo(17.0f, 17.0f)
            lineTo(7.0f, 17.0f)
            verticalLineToRelative(-1.79f)
            curveToRelative(0.0f, -0.45f, -0.54f, -0.67f, -0.85f, -0.35f)
            lineToRelative(-2.79f, 2.79f)
            curveToRelative(-0.2f, 0.2f, -0.2f, 0.51f, 0.0f, 0.71f)
            lineToRelative(2.79f, 2.79f)
            curveToRelative(0.31f, 0.31f, 0.85f, 0.09f, 0.85f, -0.36f)
            lineTo(7.0f, 19.0f)
            horizontalLineToRelative(11.0f)
            curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
            verticalLineToRelative(-4.0f)
            curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
            reflectiveCurveToRelative(-1.0f, 0.45f, -1.0f, 1.0f)
            verticalLineToRelative(3.0f)
            close()
            // 中间的数字 1，和列表循环的纯双箭头区分开
            moveTo(13.0f, 14.25f)
            lineTo(13.0f, 9.81f)
            curveToRelative(0.0f, -0.45f, -0.36f, -0.81f, -0.81f, -0.81f)
            curveToRelative(-0.13f, 0.0f, -0.25f, 0.03f, -0.36f, 0.09f)
            lineToRelative(-1.49f, 0.74f)
            curveToRelative(-0.21f, 0.1f, -0.34f, 0.32f, -0.34f, 0.55f)
            curveToRelative(0.0f, 0.34f, 0.28f, 0.62f, 0.62f, 0.62f)
            horizontalLineToRelative(0.88f)
            verticalLineToRelative(3.25f)
            curveToRelative(0.0f, 0.41f, 0.34f, 0.75f, 0.75f, 0.75f)
            reflectiveCurveToRelative(0.75f, -0.34f, 0.75f, -0.75f)
            close()
        }
    }

    val Shuffle: ImageVector by lazy {
        icon("PlayModeShuffle") {
            moveTo(10.59f, 9.17f)
            lineTo(6.12f, 4.7f)
            curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0.0f)
            curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0.0f, 1.41f)
            lineToRelative(4.46f, 4.46f)
            lineToRelative(1.42f, -1.4f)
            close()
            moveTo(15.35f, 4.85f)
            lineToRelative(1.19f, 1.19f)
            lineTo(4.7f, 17.88f)
            curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0.0f, 1.41f)
            curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0.0f)
            lineTo(17.96f, 7.46f)
            lineToRelative(1.19f, 1.19f)
            curveToRelative(0.31f, 0.31f, 0.85f, 0.09f, 0.85f, -0.36f)
            lineTo(20.0f, 4.5f)
            curveToRelative(0.0f, -0.28f, -0.22f, -0.5f, -0.5f, -0.5f)
            horizontalLineToRelative(-3.79f)
            curveToRelative(-0.45f, 0.0f, -0.67f, 0.54f, -0.36f, 0.85f)
            close()
            moveTo(14.83f, 13.41f)
            lineToRelative(-1.41f, 1.41f)
            lineToRelative(3.13f, 3.13f)
            lineToRelative(-1.2f, 1.2f)
            curveToRelative(-0.31f, 0.31f, -0.09f, 0.85f, 0.36f, 0.85f)
            horizontalLineToRelative(3.79f)
            curveToRelative(0.28f, 0.0f, 0.5f, -0.22f, 0.5f, -0.5f)
            verticalLineToRelative(-3.79f)
            curveToRelative(0.0f, -0.45f, -0.54f, -0.67f, -0.85f, -0.35f)
            lineToRelative(-1.19f, 1.19f)
            lineToRelative(-3.13f, -3.14f)
            close()
        }
    }

    private fun icon(name: String, path: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).addPath(
            pathData = PathBuilder().apply(path).nodes,
            fill = SolidColor(Color(0xFF000000)),
        ).build()
}
