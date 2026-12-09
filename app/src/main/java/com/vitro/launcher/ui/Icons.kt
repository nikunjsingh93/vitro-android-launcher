package com.vitro.launcher.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vitro.launcher.AppRepository
import com.vitro.launcher.LauncherApp

/** Liquid Glass "clear" washes: milky white in light mode, smoky in dark mode. */
val ClearLightTint = Color(0x4DFFFFFF)
val ClearDarkTint = Color(0x4D000000)

/** Bitmap style for an icon style: 0 normal, 1 dark, 2 glyph (clear and tinted). */
private fun renderStyle(iconStyle: Int) = when (iconStyle) { 1 -> 1; 2, 3 -> 2; else -> 0 }

@Composable
fun rememberIcon(key: String, iconStyle: Int = 0): ImageBitmap? {
    val repo: AppRepository = LauncherApp.instance.apps
    val rs = renderStyle(iconStyle)
    val epoch = repo.iconEpoch
    val v by produceState(initialValue = repo.cachedIcon(key, rs), key, rs, epoch) { value = repo.icon(key, rs) }
    return v
}

/** The thin specular rim Liquid Glass puts on icons: bright top-left, faint bottom-right. */
fun Modifier.iconRim(enabled: Boolean, strength: Float = 1f, shape: androidx.compose.ui.graphics.Shape = SquircleShape): Modifier = if (!enabled) this else drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val w = size.minDimension
    val brush = Brush.linearGradient(
        0f to Color.White.copy(alpha = 0.55f * strength),
        0.35f to Color.White.copy(alpha = 0.08f * strength),
        0.65f to Color.White.copy(alpha = 0.04f * strength),
        1f to Color.White.copy(alpha = 0.28f * strength),
        start = Offset.Zero, end = Offset(w, w),
    )
    val stroke = Stroke(width = (w * 0.022f).coerceAtLeast(1.2f))
    onDrawWithContent {
        drawContent()
        drawOutline(outline, brush, style = stroke)
    }
}

/** iOS jiggle: small rotation wobble with a per-item phase. */
@Composable
fun Modifier.jiggle(enabled: Boolean, seed: String): Modifier {
    if (!enabled) return this
    // Animations off: a still, slightly tilted icon instead of an endless wobble.
    if (!com.vitro.launcher.Motion.enabled) return this.graphicsLayer { rotationZ = if (seed.hashCode() % 2 == 0) -1f else 1f }
    val t = rememberInfiniteTransition(label = "jiggle")
    val phase = remember(seed) { (seed.hashCode() and 0xff) % 260 }
    val r by t.animateFloat(
        initialValue = -1.6f, targetValue = 1.6f,
        animationSpec = infiniteRepeatable(tween(130, easing = LinearEasing), RepeatMode.Reverse, StartOffset(phase)),
        label = "r",
    )
    val y by t.animateFloat(
        initialValue = -0.6f, targetValue = 0.6f,
        animationSpec = infiniteRepeatable(tween(170, easing = LinearEasing), RepeatMode.Reverse, StartOffset(phase / 2)),
        label = "y",
    )
    return this.graphicsLayer { rotationZ = r; translationY = y * density }
}

@Composable
fun IconImage(key: String, size: Dp, modifier: Modifier = Modifier) {
    val style = LocalIconStyle.current
    val liquid = LocalLiquid.current
    val dark = LocalDarkMode.current
    val img = rememberIcon(key, style)
    Box(modifier.size(size).iconRim(liquid, if (style >= 2) 1.2f else 0.9f)) {
        when {
            img == null -> Box(Modifier.fillMaxSize().clip(SquircleShape).background(Color(0x33FFFFFF)))
            LauncherApp.instance.apps.isPacked(key) -> Image(img, null, Modifier.fillMaxSize())
            style == 2 -> {
                // Clear (iOS 26): milky glass in light mode, smoky glass in dark mode, dual-tone white glyph.
                Box(Modifier.fillMaxSize().glass(SquircleShape, tint = if (dark) ClearDarkTint else ClearLightTint, frost = 0.8f))
                Image(img, null, Modifier.fillMaxSize(), alpha = 0.95f)
            }
            style == 3 -> {
                // Tinted: dark glass squircle, glyph in the chosen tint (or the wallpaper's accent).
                val accent = tintColor()
                Box(Modifier.fillMaxSize().glass(SquircleShape, tint = Color(0x8C000000), frost = 0.6f, dark = true))
                Image(img, null, Modifier.fillMaxSize(), colorFilter = ColorFilter.tint(accent, BlendMode.SrcIn))
            }
            else -> Image(img, null, Modifier.fillMaxSize())
        }
    }
}

@Composable
fun Badge(count: Int, iconSize: Dp, modifier: Modifier = Modifier) {
    if (count <= 0) return
    val h = (iconSize.value * 0.36f).coerceIn(18f, 26f).dp
    Box(
        modifier
            .defaultMinSize(minWidth = h)
            .height(h)
            .clip(CircleShape)
            .background(IOS.Red)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (count > 99) "99+" else "$count", color = Color.White, fontSize = (h.value * 0.58f).sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
fun MinusBadge(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(24.dp)
            .shadow(2.dp, CircleShape)
            .clip(CircleShape)
            .background(Color(0xFFE5E5EA))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(10.dp, 2.dp)) {
            drawLine(Color(0xFF1C1C1E), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = size.height * 1.2f, cap = StrokeCap.Round)
        }
    }
}

/** Icon + optional label with badge, jiggle, minus button and press feedback. */
@Composable
fun IconCell(
    iconSize: Dp,
    label: String?,
    labelSize: TextUnit,
    jiggleSeed: String?,
    badge: Int,
    pressed: Boolean,
    onMinus: (() -> Unit)?,
    hidden: Boolean = false,
    folderHover: Boolean = false,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
) {
    val scale by animateFloatAsState(if (pressed) 0.9f else if (folderHover) 1.08f else 1f, spring(0.6f, 600f), label = "press")
    val dim by animateFloatAsState(if (pressed) 0.75f else 1f, label = "dim")
    Column(
        modifier.graphicsLayer { alpha = if (hidden) 0f else 1f },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.jiggle(jiggleSeed != null, jiggleSeed ?: "")) {
            if (folderHover) {
                Box(Modifier.size(iconSize).graphicsLayer { scaleX = 1.22f; scaleY = 1.22f }.glass(SquircleShape))
            }
            Box(Modifier.size(iconSize).graphicsLayer { scaleX = scale; scaleY = scale; alpha = dim }) { icon() }
            if (badge > 0 && onMinus == null) Badge(badge, iconSize, Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-6).dp))
            if (onMinus != null) MinusBadge(onMinus, Modifier.align(Alignment.TopStart).offset(x = (-8).dp, y = (-8).dp))
        }
        if (label != null) {
            Spacer(Modifier.height(5.dp))
            Text(
                label,
                style = labelStyle(labelSize),
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                modifier = Modifier.width(iconSize + 22.dp),
            )
        }
    }
}

/** Folder icon: frosted squircle with a 3×3 grid of tiny icons. */
@Composable
fun FolderIconView(keys: List<String>, size: Dp, modifier: Modifier = Modifier) {
    val pad = size * 0.13f
    val gap = size * 0.055f
    val mini = (size - pad * 2 - gap * 2) / 3
    Box(modifier.size(size).glass(SquircleShape).iconRim(LocalLiquid.current)) {
        Column(Modifier.padding(pad), verticalArrangement = Arrangement.spacedBy(gap)) {
            for (r in 0 until 3) Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (c in 0 until 3) {
                    val k = keys.getOrNull(r * 3 + c)
                    if (k != null) IconImage(k, mini) else Spacer(Modifier.size(mini))
                }
            }
        }
    }
}
