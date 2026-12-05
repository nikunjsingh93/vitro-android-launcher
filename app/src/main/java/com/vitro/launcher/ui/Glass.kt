package com.vitro.launcher.ui

import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.vitro.launcher.Wall
import kotlin.math.max
import kotlin.math.min

/*
 * Liquid Glass, after iOS 26.
 *
 * The material is a lens, not a blur: the middle of a surface shows what is behind it almost
 * unchanged (lightly frosted), while a band along the rim bends the background inward like the
 * curved edge of a thick piece of glass. On top of that sit a specular highlight that follows the
 * rim (lit from the top left, with a weaker reflection opposite), a hairline bright edge, a little
 * chromatic dispersion where the bending is strongest, and a vibrancy boost so colours stay rich.
 *
 * Everything is computed per pixel in an AGSL shader from a signed-distance field of the
 * surface's rounded rectangle. The backdrop is the wallpaper (sharp, softly blurred and heavily
 * blurred copies), sampled at screen coordinates so every surface lines up with the real
 * wallpaper behind it. Needs Android 13 (API 33); older versions fall back to frosted glass.
 */
private const val LIQUID_GLASS_SRC = """
uniform shader img;
uniform shader soft;
uniform shader blur;
uniform float2 size;
uniform float2 origin;
uniform float radius;
uniform float band;
uniform float amount;
uniform float frost;
uniform float dim;
uniform float4 tint;
uniform float darkness;

float sdRound(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - r;
}

float3 tap(float2 sp) {
    if (frost < 0.5) return mix(float3(img.eval(sp).rgb), float3(soft.eval(sp).rgb), frost * 2.0);
    return mix(float3(soft.eval(sp).rgb), float3(blur.eval(sp).rgb), frost * 2.0 - 1.0);
}

half4 main(float2 fc) {
    float2 h = size * 0.5;
    float r = min(radius, min(h.x, h.y));
    float2 p = fc - h;
    float d = sdRound(p, h, r);
    float2 g = float2(sdRound(p + float2(1.0, 0.0), h, r) - sdRound(p - float2(1.0, 0.0), h, r),
                      sdRound(p + float2(0.0, 1.0), h, r) - sdRound(p - float2(0.0, 1.0), h, r));
    float gl = length(g);
    float2 n = gl > 0.0001 ? g / gl : float2(0.0);

    // 0 in the flat middle, 1 at the rim. A circular profile makes the bend climb steeply at the edge.
    float x = clamp(1.0 + d / band, 0.0, 1.0);
    float bend = 1.0 - sqrt(max(1.0 - x * x, 0.0));
    float2 sp = origin + fc - n * bend * amount;

    float disp = bend * amount * 0.10;
    float3 col = float3(tap(sp - n * disp).r, tap(sp).g, tap(sp + n * disp).b);

    float l = dot(col, float3(0.2126, 0.7152, 0.0722));
    col = clamp(mix(float3(l), col, 1.22), 0.0, 1.0);
    col *= 1.0 - dim;
    col = mix(col, tint.rgb, tint.a);

    float2 L = normalize(float2(-0.55, -0.85));
    float f = dot(n, L);
    float rim = pow(x, 5.0);
    float spec = rim * (max(f, 0.0) * 0.5 + max(-f, 0.0) * 0.22);
    float edge = smoothstep(-1.5, 0.0, d) * 0.18;
    col += (spec + edge) * (1.0 - 0.45 * darkness);
    col *= 1.0 - 0.05 * x;
    return half4(half3(col), 1.0);
}
"""

/** The wallpaper copies as screen-mapped bitmap shaders, shared by every glass surface. */
@RequiresApi(33)
private object Backdrop {
    private var key: Any? = null
    lateinit var img: BitmapShader
    lateinit var soft: BitmapShader
    lateinit var blur: BitmapShader

    fun update(wall: Wall, screen: Size) {
        val k = Triple(wall, screen.width, screen.height)
        if (k == key) return
        img = shaderFor(wall.sharp!!, screen)
        soft = shaderFor(wall.soft!!, screen)
        blur = shaderFor(wall.blurred!!, screen)
        key = k
    }

    private fun shaderFor(b: ImageBitmap, screen: Size): BitmapShader {
        val bmp = b.asAndroidBitmap()
        val s = max(screen.width / bmp.width, screen.height / bmp.height)
        val m = Matrix().apply {
            setScale(s, s)
            postTranslate((screen.width - bmp.width * s) / 2f, (screen.height - bmp.height * s) / 2f)
        }
        return BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(m)
            filterMode = BitmapShader.FILTER_MODE_LINEAR
        }
    }
}

private fun cornerPx(shape: Shape, size: Size, density: Density): Float = when (shape) {
    is CornerBasedShape -> shape.topStart.toPx(size, density)
    SquircleShape -> min(size.width, size.height) * 0.3f
    else -> 0f
}

/**
 * The launcher's glass material. Liquid Glass by default (see above); classic frosted glass
 * (blurred wallpaper + tint) when the user picks it, on Android 12 and older, or when the
 * wallpaper can't be read.
 *
 * [tint] overrides the default wash; [dark] forces a dark or light wash; [frost] goes from
 * 0 (clear, only the rim bends) to 1 (fully frosted) and defaults by size: small controls stay
 * clear like the dock, large panels frost more so their content reads.
 */
fun Modifier.glass(shape: Shape, tint: Color? = null, dark: Boolean? = null, frost: Float? = null): Modifier = composed {
    val wall = LocalWall.current
    val screen = LocalScreenPx.current
    val isDark = dark ?: LocalDarkGlass.current
    val dim = LocalWallDim.current
    // In dark appearance a light wash (meant for light mode) becomes a dark one of similar strength.
    val tint = if (dark == null && LocalDarkMode.current && tint != null && tint.red > 0.9f && tint.green > 0.9f && tint.blue > 0.9f && tint.alpha < 0.5f)
        Color.Black.copy(alpha = (tint.alpha * 1.3f).coerceAtMost(0.45f)) else tint
    val liquid = LocalLiquid.current && Build.VERSION.SDK_INT >= 33 &&
        wall?.sharp != null && wall.soft != null && wall.blurred != null
    var pos by remember { mutableStateOf(Offset.Zero) }
    val rs = remember(liquid) { if (liquid && Build.VERSION.SDK_INT >= 33) RuntimeShader(LIQUID_GLASS_SRC) else null }
    this
        .onGloballyPositioned { pos = it.positionInRoot() }
        .clip(shape)
        .drawBehind {
            if (rs != null && Build.VERSION.SDK_INT >= 33 && wall != null) {
                Backdrop.update(wall, screen)
                rs.setInputShader("img", Backdrop.img)
                rs.setInputShader("soft", Backdrop.soft)
                rs.setInputShader("blur", Backdrop.blur)
                val minSide = min(size.width, size.height)
                val band = min(minSide * 0.5f, 24.dp.toPx()).coerceAtLeast(2f)
                val t = tint ?: if (isDark) Color(0x3D000000) else Color(0x12FFFFFF)
                rs.setFloatUniform("size", size.width, size.height)
                rs.setFloatUniform("origin", pos.x, pos.y)
                rs.setFloatUniform("radius", cornerPx(shape, size, this))
                rs.setFloatUniform("band", band)
                rs.setFloatUniform("amount", band * 0.75f)
                rs.setFloatUniform("frost", (frost ?: if (minSide < 110.dp.toPx()) 0.42f else 0.78f).coerceIn(0f, 1f))
                rs.setFloatUniform("dim", dim)
                rs.setFloatUniform("tint", t.red, t.green, t.blue, t.alpha)
                rs.setFloatUniform("darkness", if (isDark) 1f else 0f)
                drawRect(ShaderBrush(rs))
            } else {
                val b = wall?.blurred
                if (b != null) {
                    drawWallpaperCrop(b, screen, -pos)
                    if (dim > 0f) drawRect(Color.Black.copy(alpha = dim))
                    drawRect(tint ?: if (isDark) Color(0x59000000) else Color(0x40FFFFFF))
                } else {
                    drawRect(if (isDark) Color(0x8C1C1C1E) else Color(0x66FFFFFF))
                }
            }
        }
}
