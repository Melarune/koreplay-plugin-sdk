package com.github.tvbox.osc.mobile.ext.music.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

/** 与 webpages 插件同源的精简设计套件：跟随宿主主题，按 iOS 风格重绘列表与按钮。 */
@Immutable
internal data class MusicPalette(
    val dark: Boolean,
    val card: Color,
    val fill: Color,
    val fillStrong: Color,
    val separator: Color,
    val label: Color,
    val secondary: Color,
    val tertiary: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val backdropTop: Color,
    val backdropBottom: Color,
)

@Composable
@ReadOnlyComposable
internal fun musicPalette(): MusicPalette {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.4f
    val base = if (dark) Color.White else Color.Black
    val accent = scheme.primary
    return MusicPalette(
        dark = dark,
        card = scheme.surface,
        fill = base.copy(alpha = if (dark) 0.10f else 0.055f),
        fillStrong = base.copy(alpha = if (dark) 0.20f else 0.10f),
        separator = base.copy(alpha = if (dark) 0.14f else 0.09f),
        label = scheme.onSurface,
        secondary = scheme.onSurface.copy(alpha = 0.62f),
        tertiary = scheme.onSurface.copy(alpha = 0.38f),
        accent = accent,
        onAccent = scheme.onPrimary,
        accentSoft = accent.copy(alpha = if (dark) 0.22f else 0.12f),
        backdropTop = if (dark) scheme.background else scheme.background,
        backdropBottom = if (dark) blend(scheme.background, accent, 0.10f) else blend(scheme.background, accent, 0.06f),
    )
}

private fun blend(first: Color, second: Color, ratio: Float): Color = Color(
    red = first.red + (second.red - first.red) * ratio,
    green = first.green + (second.green - first.green) * ratio,
    blue = first.blue + (second.blue - first.blue) * ratio,
    alpha = 1f,
)

internal object MusicTokens {
    val CardRadius = 18.dp
    val FieldRadius = 14.dp
    val LargeTitle = 22.sp
    val Title = 17.sp
    val Body = 15.sp
    val Subhead = 14.sp
    val Footnote = 12.sp
    val Tiny = 11.sp
}

@Composable
internal fun MusicBackdrop(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val palette = musicPalette()
    Box(
        modifier = modifier.background(
            Brush.verticalGradient(
                0f to palette.backdropTop,
                0.55f to palette.backdropTop,
                1f to palette.backdropBottom,
            ),
        ),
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
    size: Dp = 38.dp,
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
            .musicClick(enabled = enabled, onClick = onClick)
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
            .height(34.dp)
            .musicClick(pressed = 0.94f, onClick = onClick)
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) palette.accent else palette.fill)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (selected) palette.onAccent else palette.secondary,
            fontSize = MusicTokens.Footnote,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
internal fun MusicTag(text: String, color: Color? = null) {
    val palette = musicPalette()
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background((color ?: palette.accent).copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text, color = color ?: palette.accent, fontSize = MusicTokens.Tiny, fontWeight = FontWeight.SemiBold, maxLines = 1)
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
            .background(palette.fill)
            .border(1.dp, palette.separator, RoundedCornerShape(MusicTokens.CardRadius))
            .padding(14.dp),
    ) {
        content()
    }
}

@Composable
internal fun MusicDivider(modifier: Modifier = Modifier, start: Dp = 0.dp) {
    Box(modifier.fillMaxWidth().padding(start = start).height(0.6.dp).background(musicPalette().separator))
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
            .background(palette.fill),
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
    val borderColor = if (isError) Color(0xFFFF3B30).copy(alpha = 0.55f) else palette.separator
    Column(modifier.fillMaxWidth()) {
        Text(
            label,
            color = if (isError) Color(0xFFFF3B30) else palette.secondary,
            fontSize = MusicTokens.Footnote,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(MusicTokens.FieldRadius))
                .background(palette.fill)
                .border(1.dp, borderColor, RoundedCornerShape(MusicTokens.FieldRadius))
                .padding(horizontal = 13.dp, vertical = 11.dp),
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                minLines = minLines,
                maxLines = maxLines,
                textStyle = TextStyle(color = palette.label, fontSize = MusicTokens.Body),
                cursorBrush = SolidColor(palette.accent),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    Box {
                        if (value.isEmpty()) {
                            Text(placeholder, color = palette.tertiary, fontSize = MusicTokens.Body)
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
    Box(modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
        Text(text, color = palette.tertiary, fontSize = MusicTokens.Subhead, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
internal fun SectionHeader(title: String, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    val palette = musicPalette()
    Row(
        modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = palette.label, fontSize = MusicTokens.Title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (trailing != null) trailing()
    }
}

internal fun formatTime(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L)) / 1000L
    val minutes = totalSec / 60L
    val seconds = totalSec % 60L
    return minutes.toString() + ":" + (if (seconds < 10L) "0$seconds" else seconds.toString())
}
