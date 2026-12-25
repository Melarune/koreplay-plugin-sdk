package com.github.tvbox.osc.mobile.ext.music.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.github.tvbox.osc.mobile.ext.music.model.Platform

/**
 * 音乐插件设计套件：对齐参考网页（iOS / Apple Music 风格）的浅/暗色变量，
 * 深色判定跟随宿主主题背景（与宿主给出的系统栏图标明暗一致）。
 */
@Immutable
internal data class MusicPalette(
    val dark: Boolean,
    /** 页面底色（浅 #f3f3f6 / 暗 #000） */
    val bg: Color,
    /** 卡片/分组底色（浅 #fafafc / 暗 #1c1c1e） */
    val bgPure: Color,
    val surface: Color,
    val surface2: Color,
    val fill: Color,
    val fill2: Color,
    val fillStrong: Color,
    val separator: Color,
    val label: Color,
    val secondary: Color,
    val tertiary: Color,
    /** 品牌粉（--pink #fa2d48） */
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    /** 液态玻璃渐变与描边 */
    val glassTop: Color,
    val glassBottom: Color,
    val glassBorder: Color,
    val glassMenu: Color,
    /** 播放页底色与歌词高亮 */
    val npBg: Color,
    val npAccent: Color,
    val npLyricOn: Color,
    // 兼容旧字段
    val card: Color = bgPure,
    val backdropTop: Color = bg,
    val backdropBottom: Color = bg,
)

private fun rgba(r: Int, g: Int, b: Int, a: Float): Color =
    Color(red = r / 255f, green = g / 255f, blue = b / 255f, alpha = a)

@Composable
@ReadOnlyComposable
internal fun musicPalette(): MusicPalette {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.4f
    return if (dark) {
        MusicPalette(
            dark = true,
            bg = Color(0xFF000000),
            bgPure = Color(0xFF1C1C1E),
            surface = Color(0xFF1C1C1E),
            surface2 = Color(0xFF2C2C2E),
            fill = rgba(120, 120, 128, 0.32f),
            fill2 = rgba(120, 120, 128, 0.24f),
            fillStrong = rgba(120, 120, 128, 0.42f),
            separator = rgba(84, 84, 88, 0.65f),
            label = Color(0xFFF5F5F7),
            secondary = rgba(235, 235, 245, 0.68f),
            tertiary = rgba(235, 235, 245, 0.45f),
            accent = Color(0xFFFA2D48),
            onAccent = Color.White,
            accentSoft = rgba(250, 45, 72, 0.22f),
            glassTop = rgba(44, 44, 46, 0.86f),
            glassBottom = rgba(28, 28, 30, 0.74f),
            glassBorder = rgba(255, 255, 255, 0.12f),
            glassMenu = rgba(44, 44, 46, 0.94f),
            npBg = Color(0xFF000000),
            npAccent = Color(0xFFC45A6C),
            npLyricOn = Color(0xFFC45A6C),
        )
    } else {
        MusicPalette(
            dark = false,
            bg = Color(0xFFF3F3F6),
            bgPure = Color(0xFFFAFAFC),
            surface = Color(0xFFFAFAFC),
            surface2 = Color(0xFFEEEEEF),
            fill = rgba(120, 120, 128, 0.12f),
            fill2 = rgba(120, 120, 128, 0.08f),
            fillStrong = rgba(120, 120, 128, 0.20f),
            separator = rgba(60, 60, 67, 0.18f),
            label = Color(0xFF1C1C1E),
            secondary = rgba(60, 60, 67, 0.72f),
            tertiary = rgba(60, 60, 67, 0.55f),
            accent = Color(0xFFFA2D48),
            onAccent = Color.White,
            accentSoft = rgba(250, 45, 72, 0.12f),
            glassTop = rgba(255, 255, 255, 0.78f),
            glassBottom = rgba(255, 255, 255, 0.62f),
            glassBorder = rgba(255, 255, 255, 0.55f),
            glassMenu = rgba(255, 255, 255, 0.94f),
            npBg = Color(0xFFFAFAFC),
            npAccent = Color(0xFFB83A4E),
            npLyricOn = Color(0xFFB83A4E),
        )
    }
}

internal object MusicTokens {
    val CardRadius = 16.dp
    val FieldRadius = 12.dp
    val LargeTitle = 24.sp
    val Title = 22.sp
    val Body = 17.sp
    val Subhead = 15.sp
    val Footnote = 13.sp
    val Tiny = 11.sp
}

/** 各平台品牌色，用于平台胶囊圆点与封面兜底渐变。 */
internal fun platformAccent(platform: Platform): Color = when (platform) {
    Platform.QQ -> Color(0xFF31C27C)
    Platform.NETEASE -> Color(0xFFEC4141)
    Platform.KUWO -> Color(0xFFFF6A00)
    Platform.KUGOU -> Color(0xFF2CA2F9)
    Platform.MIGU -> Color(0xFFED4141)
}

/** 平台短名（胶囊/徽标用）。 */
internal fun platformShort(platform: Platform): String = when (platform) {
    Platform.QQ -> "QQ"
    Platform.NETEASE -> "网易"
    Platform.KUWO -> "酷我"
    Platform.KUGOU -> "酷狗"
    Platform.MIGU -> "咪咕"
}

@Composable
internal fun MusicBackdrop(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val palette = musicPalette()
    Box(modifier = modifier.background(palette.bg), content = content)
}

/** 液态玻璃容器：上浅下深的半透明渐变 + 0.5dp 高光描边。 */
@Composable
internal fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(999.dp),
    border: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val palette = musicPalette()
    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(palette.glassTop, palette.glassBottom)))
            .then(if (border) Modifier.border(0.5.dp, palette.glassBorder, shape) else Modifier),
        content = content,
    )
}

// ---------------------------------------------------------------- 交互

internal fun Modifier.pressScale(source: MutableInteractionSource, pressed: Float = 0.96f): Modifier = composed {
    val isPressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (isPressed) pressed else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "musicPressScale",
    )
    graphicsLayer { scaleX = scale; scaleY = scale }
}

@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.musicClick(
    enabled: Boolean = true,
    pressed: Float = 0.95f,
    role: Role? = Role.Button,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    pressScale(source, pressed).combinedClickable(
        interactionSource = source,
        indication = null,
        enabled = enabled,
        role = role,
        onLongClick = onLongClick,
        onClick = onClick,
    )
}

internal fun Modifier.rowClick(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val isPressed by source.collectIsPressedAsState()
    val palette = musicPalette()
    val bg by animateColorAsState(
        if (isPressed) palette.fillStrong else Color.Transparent,
        tween(if (isPressed) 0 else 220),
        label = "musicRowPress",
    )
    background(bg).clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
}

// ---------------------------------------------------------------- 控件

@Composable
internal fun MusicIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = 20.dp,
    tint: Color = musicPalette().label,
    filled: Boolean = true,
    enabled: Boolean = true,
) {
    val palette = musicPalette()
    Box(
        modifier
            .size(size)
            .musicClick(enabled = enabled, pressed = 0.88f, onClick = onClick)
            .clip(CircleShape)
            .background(if (filled) palette.fill else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.35f),
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
internal fun MusicPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    filled: Boolean = true,
    enabled: Boolean = true,
    height: Dp = 42.dp,
) {
    val palette = musicPalette()
    val bg = when {
        !enabled -> palette.fill
        filled -> palette.accent
        else -> palette.fill
    }
    val fg = when {
        !enabled -> palette.tertiary
        filled -> palette.onAccent
        else -> palette.label
    }
    Row(
        modifier
            .height(height)
            .musicClick(enabled = enabled, pressed = 0.95f, onClick = onClick)
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = fg, fontSize = MusicTokens.Subhead, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
internal fun MusicSelectPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = musicPalette()
    Box(
        modifier
            .height(32.dp)
            .musicClick(pressed = 0.94f, onClick = onClick)
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) palette.accent else palette.fill)
            .padding(horizontal = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (selected) palette.onAccent else palette.secondary,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
internal fun MusicTag(text: String, color: Color? = null) {
    val palette = musicPalette()
    val tint = color ?: palette.accent
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(tint.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text, color = tint, fontSize = MusicTokens.Tiny, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** iOS 风格开关：宿主 Material3 Switch 默认吃宿主配色，这里统一用品牌粉。 */
@Composable
internal fun MusicSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = musicPalette()
    val offset by animateFloatAsState(
        if (checked) 1f else 0f,
        spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        label = "musicSwitch",
    )
    val track = when {
        !enabled -> palette.fill
        checked -> palette.accent
        else -> palette.fillStrong
    }
    Box(
        modifier
            .size(width = 46.dp, height = 28.dp)
            .musicClick(enabled = enabled, pressed = 0.96f, onClick = { onCheckedChange(!checked) })
            .clip(RoundedCornerShape(999.dp))
            .background(track)
            .padding(2.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .size(24.dp)
                .graphicsLayer { translationX = offset * 18.dp.toPx() }
                .shadow(2.dp, CircleShape)
                .clip(CircleShape)
                .background(if (enabled) Color.White else Color.White.copy(alpha = 0.7f)),
        )
    }
}

@Composable
internal fun MusicCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val palette = musicPalette()
    Box(
        modifier
            .clip(RoundedCornerShape(MusicTokens.CardRadius))
            .background(palette.bgPure)
            .border(0.5.dp, palette.separator.copy(alpha = 0.35f), RoundedCornerShape(MusicTokens.CardRadius))
            .padding(15.dp),
    ) {
        content()
    }
}

@Composable
internal fun MusicDivider(modifier: Modifier = Modifier, start: Dp = 0.dp, end: Dp = 0.dp) {    Box(
        modifier
            .fillMaxWidth()
            .padding(start = start, end = end)
            .height(0.5.dp)
            .background(musicPalette().separator),
    )
}

@Composable
internal fun CoverArt(
    url: String,
    modifier: Modifier = Modifier,
    corner: Dp = 12.dp,
    iconSize: Dp = 22.dp,
) {
    val palette = musicPalette()
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(palette.surface2),
        contentAlignment = Alignment.Center,
    ) {
        if (url.isNotBlank()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Icon(
                Icons.Rounded.MusicNote,
                null,
                tint = palette.tertiary,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

@Composable
internal fun MusicLabeledField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = 1,
    isError: Boolean = false,
) {
    val palette = musicPalette()
    val borderColor = if (isError) Color(0xFFFF3B30).copy(alpha = 0.55f) else Color.Transparent
    Column(modifier.fillMaxWidth()) {
        Text(
            label,
            color = if (isError) Color(0xFFFF3B30) else palette.secondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(MusicTokens.FieldRadius))
                .background(palette.fill)
                .border(1.dp, borderColor, RoundedCornerShape(MusicTokens.FieldRadius))
                .padding(horizontal = 13.dp, vertical = 12.dp),
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                minLines = minLines,
                maxLines = maxLines,
                textStyle = TextStyle(color = palette.label, fontSize = 15.sp),
                cursorBrush = SolidColor(palette.accent),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    Box {
                        if (value.isEmpty()) {
                            Text(placeholder, color = palette.tertiary, fontSize = 15.sp)
                        }
                        inner()
                    }
                },
            )
        }
    }
}

@Composable
internal fun EmptyHint(text: String, modifier: Modifier = Modifier) {
    val palette = musicPalette()
    Box(modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 36.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            color = palette.tertiary,
            fontSize = 15.sp,
            lineHeight = 21.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun SectionHeader(title: String, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    val palette = musicPalette()
    Row(
        modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            color = palette.label,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) trailing()
    }
}

internal fun formatTime(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L)) / 1000L
    val minutes = totalSec / 60L
    val seconds = totalSec % 60L
    return minutes.toString() + ":" + (if (seconds < 10L) "0$seconds" else seconds.toString())
}
