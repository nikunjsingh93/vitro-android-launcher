package com.vitro.launcher.weather.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.vitro.launcher.weather.data.Sky
import kotlin.math.sin
import kotlin.random.Random

data class Palette(
    val top: Color, val bottom: Color,
    val far: Color, val near: Color, val water: Color,
    val card: Color = Color.White.copy(alpha = 0.14f),
)

fun paletteFor(sky: Sky): Palette = when (sky) {
    Sky.ClearDay -> Palette(Color(0xFF3B7FDB), Color(0xFF7DB5EE), Color(0xFF6FA3D9), Color(0xFF5E9B7A), Color(0xFF8CC4F0))
    Sky.CloudyDay -> Palette(Color(0xFF6F879E), Color(0xFF9DB2C4), Color(0xFF7F95A6), Color(0xFF6A8B78), Color(0xFFA4BACB))
    Sky.RainDay -> Palette(Color(0xFF7F95A6), Color(0xFF4F6E78), Color(0xFF6B8794), Color(0xFF4F7A5E), Color(0xFF7FA8B8))
    Sky.ClearNight -> Palette(Color(0xFF0E1838), Color(0xFF2D4170), Color(0xFF243560), Color(0xFF1B2B48), Color(0xFF34507E))
    Sky.CloudyNight -> Palette(Color(0xFF262E3E), Color(0xFF465166), Color(0xFF323C50), Color(0xFF263040), Color(0xFF4B5870))
    Sky.RainNight -> Palette(Color(0xFF232B3A), Color(0xFF3F4A5E), Color(0xFF2E384A), Color(0xFF223040), Color(0xFF45526A))
    Sky.Golden -> Palette(Color(0xFF5F6E8F), Color(0xFFE79B5C), Color(0xFF8A7F95), Color(0xFF6E6A7A), Color(0xFFE9B07F))
    Sky.Snow -> Palette(Color(0xFF8EA5BE), Color(0xFFCAD7E4), Color(0xFFB8C8D8), Color(0xFFE8EEF4), Color(0xFFD2DEEA))
    Sky.Storm -> Palette(Color(0xFF3E4A5A), Color(0xFF5E6B7A), Color(0xFF4A5666), Color(0xFF34473E), Color(0xFF66788A))
}

/** Full-bleed animated backdrop: gradient sky, sun or moon, drifting clouds, precipitation and a small landscape. */
@Composable
fun SkyScene(sky: Sky, scroll: Float, modifier: Modifier = Modifier) {
    val pal = paletteFor(sky)
    val t = rememberInfiniteTransition(label = "sky")
    val drift by t.animateFloat(0f, 1f, infiniteRepeatable(tween(60_000, easing = LinearEasing)), label = "drift")
    val fall by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1_100, easing = LinearEasing)), label = "fall")
    val twinkle by t.animateFloat(0.4f, 1f, infiniteRepeatable(tween(2_400), RepeatMode.Reverse), label = "tw")
    val seeds = remember { Random(7).let { r -> List(70) { Offset(r.nextFloat(), r.nextFloat()) } } }

    Canvas(modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(listOf(pal.top, pal.bottom)))
        val sceneH = size.height * 0.56f
        val fade = (1f - scroll / (sceneH * 0.9f)).coerceIn(0f, 1f)
        val lift = -scroll * 0.45f
        if (fade <= 0f) return@Canvas

        // stars
        if (sky == Sky.ClearNight) seeds.forEachIndexed { i, s ->
            val a = if (i % 3 == 0) twinkle else 0.7f
            drawCircle(Color.White.copy(alpha = a * 0.8f * fade), radius = if (i % 5 == 0) 2.6f else 1.6f,
                center = Offset(s.x * size.width, s.y * sceneH * 0.6f + lift))
        }
        // sun / moon
        val bodyC = Offset(size.width * 0.74f, sceneH * 0.22f + lift)
        when (sky) {
            Sky.ClearDay, Sky.CloudyDay -> {
                drawCircle(Color(0x33FFF3C4), radius = size.width * 0.16f, center = bodyC, alpha = fade)
                drawCircle(Color(0xFFFFD24A), radius = size.width * 0.075f, center = bodyC, alpha = fade)
            }
            Sky.Golden -> {
                val c = Offset(size.width * 0.3f, sceneH * 0.74f + lift)
                drawCircle(Color(0x55FFD8A8), radius = size.width * 0.2f, center = c, alpha = fade)
                drawCircle(Color(0xFFFFC27A), radius = size.width * 0.07f, center = c, alpha = fade)
            }
            Sky.ClearNight, Sky.CloudyNight, Sky.RainNight -> {
                drawCircle(Color(0x10FFFFFF), radius = size.width * 0.07f, center = bodyC, alpha = fade)
                drawCircle(Color(0xFFEEF1F8), radius = size.width * 0.045f, center = bodyC, alpha = fade)
                drawCircle(pal.top, radius = size.width * 0.042f, center = bodyC + Offset(size.width * 0.022f, -size.width * 0.014f), alpha = fade)
            }
            else -> Unit
        }
        // clouds
        val nClouds = when (sky) { Sky.ClearDay, Sky.ClearNight, Sky.Golden -> 2; Sky.CloudyDay, Sky.Snow -> 4; else -> 5 }
        val cloudCol = when (sky) {
            Sky.RainDay, Sky.Storm -> Color(0xFFB9C6D1); Sky.CloudyNight, Sky.ClearNight, Sky.RainNight -> Color(0xFF5A6680); else -> Color.White
        }
        for (i in 0 until nClouds) {
            val speed = 0.5f + (i % 3) * 0.35f
            val x = ((seeds[i].x + drift * speed) % 1.3f - 0.15f) * size.width
            val y = sceneH * (0.12f + 0.11f * i) + lift
            cloud(Offset(x, y), size.width * (0.16f + 0.05f * (i % 2)), cloudCol.copy(alpha = (0.55f + 0.1f * (i % 3)) * fade))
        }
        // landscape
        drawLandscape(pal, sceneH, lift, fade)
        // precipitation
        if (sky == Sky.RainDay || sky == Sky.RainNight || sky == Sky.Storm || sky == Sky.Snow) {
            val snow = sky == Sky.Snow
            seeds.forEachIndexed { i, s ->
                val y = ((s.y + fall * (if (snow) 0.25f else 1f) + i * 0.013f) % 1f) * sceneH
                val x = s.x * size.width + (if (snow) sin((fall + s.y) * 6.28f) * 6f else -y * 0.18f)
                if (snow) drawCircle(Color.White.copy(alpha = 0.85f * fade), 3.2f, Offset(x, y + lift))
                else drawLine(Color.White.copy(alpha = 0.45f * fade), Offset(x, y + lift), Offset(x - 7f, y + 26f + lift), 2.4f, StrokeCap.Round)
            }
        }
    }
}

private fun DrawScope.cloud(c: Offset, w: Float, col: Color) {
    val h = w * 0.32f
    drawCircle(col, h * 0.75f, c + Offset(-w * 0.25f, h * 0.15f))
    drawCircle(col, h, c)
    drawCircle(col, h * 0.8f, c + Offset(w * 0.27f, h * 0.12f))
    drawRoundRect(col, c + Offset(-w * 0.48f, h * 0.05f), Size(w * 0.98f, h * 0.85f),
        androidx.compose.ui.geometry.CornerRadius(h * 0.5f))
}

private fun DrawScope.drawLandscape(pal: Palette, sceneH: Float, lift: Float, fade: Float) {
    val w = size.width
    val base = sceneH + lift
    val far = Path().apply {
        moveTo(0f, base - sceneH * 0.16f)
        cubicTo(w * 0.2f, base - sceneH * 0.26f, w * 0.35f, base - sceneH * 0.12f, w * 0.55f, base - sceneH * 0.18f)
        cubicTo(w * 0.75f, base - sceneH * 0.25f, w * 0.88f, base - sceneH * 0.14f, w, base - sceneH * 0.2f)
        lineTo(w, base); lineTo(0f, base); close()
    }
    drawPath(far, pal.far, alpha = 0.9f * fade)
    // lake strip
    drawRect(pal.water, Offset(0f, base - sceneH * 0.12f), Size(w, sceneH * 0.06f), alpha = 0.8f * fade)
    val near = Path().apply {
        moveTo(0f, base - sceneH * 0.07f)
        cubicTo(w * 0.3f, base - sceneH * 0.12f, w * 0.6f, base - sceneH * 0.02f, w, base - sceneH * 0.08f)
        lineTo(w, base + sceneH * 0.4f); lineTo(0f, base + sceneH * 0.4f); close()
    }
    drawPath(near, Brush.verticalGradient(listOf(pal.near, pal.near, pal.bottom), startY = base - sceneH * 0.12f, endY = base + sceneH * 0.4f), alpha = fade)
    // a lone tree on the hill
    val tx = w * 0.83f
    val ty = base - sceneH * 0.075f
    drawLine(pal.near.copy(alpha = fade).darker(), Offset(tx, ty), Offset(tx, ty - sceneH * 0.07f), 6f, StrokeCap.Round)
    drawCircle(pal.near.darker(0.82f), sceneH * 0.045f, Offset(tx, ty - sceneH * 0.1f), alpha = fade)
    drawCircle(pal.near.darker(0.9f), sceneH * 0.035f, Offset(tx - sceneH * 0.03f, ty - sceneH * 0.075f), alpha = fade)
}

private fun Color.darker(f: Float = 0.75f) = Color(red * f, green * f, blue * f, alpha)
