package com.vitro.launcher.ui

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.foundation.clickable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vitro.launcher.IconFactory
import com.vitro.launcher.LauncherState
import com.vitro.launcher.Prefs
import com.vitro.launcher.Wall
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

object IOS {
    val Blue = Color(0xFF0A84FF)
    val BlueLight = Color(0xFF007AFF)
    val Red = Color(0xFFFF3B30)
    val Gray = Color(0xFF8E8E93)
    val GroupedBg = Color(0xFFF2F2F7)
    val Separator = Color(0x4D3C3C43)
    val LabelShadow = Shadow(Color(0x66000000), Offset(0f, 1f), 3f)
}

enum class FormFactor { PHONE, SMALL_TABLET, LARGE_TABLET }

data class DeviceProfile(
    val form: FormFactor,
    val landscape: Boolean,
    val cols: Int,
    val rows: Int,
    val icon: Dp,
    val labelSize: TextUnit,
    val dockCapacity: Int,
    val gridPadH: Dp,
    val widthDp: Dp,
    val heightDp: Dp,
) {
    val isTablet get() = form != FormFactor.PHONE
    val labelHeight: Dp get() = (labelSize.value * 1.5f + 4).dp
}

fun diagonalInches(ctx: Context): Double {
    val dm = ctx.resources.displayMetrics
    val wm = ctx.getSystemService(android.view.WindowManager::class.java)
    val b = wm.maximumWindowMetrics.bounds
    val xdpi = if (dm.xdpi > 50) dm.xdpi else dm.densityDpi.toFloat()
    val ydpi = if (dm.ydpi > 50) dm.ydpi else dm.densityDpi.toFloat()
    return hypot(b.width() / xdpi.toDouble(), b.height() / ydpi.toDouble())
}

fun formFactorOf(ctx: Context, override: Int = 0): FormFactor {
    when (override) {
        1 -> return FormFactor.PHONE
        2 -> return FormFactor.SMALL_TABLET
        3 -> return FormFactor.LARGE_TABLET
    }
    val sw = ctx.resources.configuration.smallestScreenWidthDp
    val inches = diagonalInches(ctx)
    return when {
        sw < 560 && inches < 7.2 -> FormFactor.PHONE
        inches < 9.6 -> FormFactor.SMALL_TABLET
        else -> FormFactor.LARGE_TABLET
    }
}

@Composable
fun rememberProfile(prefs: Prefs): DeviceProfile {
    val ctx = LocalContext.current
    val conf = LocalConfiguration.current
    val form = remember(prefs.layoutMode) { formFactorOf(ctx, prefs.layoutMode) }
    val w = conf.screenWidthDp
    val h = conf.screenHeightDp
    val landscape = w > h
    val sw = minOf(w, h)
    val scale = prefs.iconScale / 100f
    return when (form) {
        FormFactor.PHONE -> {
            val c = if (prefs.cols > 0) prefs.cols else 4
            // From the upright shape: a phone briefly drawn sideways (after a landscape game) must not
            // get a different grid, or the Home Screen reflows.
            val r = if (prefs.rows > 0) prefs.rows else if (maxOf(w, h) / minOf(w, h).toFloat() > 2.0f) 6 else 5
            DeviceProfile(form, landscape, c, r, (sw * 0.158f * 4f / c).coerceIn(48f, 72f).dp * scale, 11.5.sp, 4,
                (sw * 0.055f).dp, w.dp, h.dp)
        }
        else -> {
            val pc = if (prefs.cols > 0) prefs.cols else 5
            val pr = if (prefs.rows > 0) prefs.rows else 6
            // iPad proportions: 64pt icons on an 834pt-wide 11" iPad, 60pt on a 744pt iPad mini.
            val factor = if (form == FormFactor.LARGE_TABLET) 0.077f else 0.082f
            DeviceProfile(
                form, landscape,
                cols = if (landscape) pr else pc,
                rows = if (landscape) pc else pr,
                icon = (sw * factor).coerceIn(44f, 84f).dp * scale,
                labelSize = (if (form == FormFactor.LARGE_TABLET) 12f else 11.5f).let { (it * (0.85f + 0.15f * scale)).sp },
                dockCapacity = if (form == FormFactor.LARGE_TABLET) 9 else 7,
                gridPadH = (if (landscape) w * 0.07f else w * 0.065f).dp,
                widthDp = w.dp, heightDp = h.dp,
            )
        }
    }
}

val LocalState = staticCompositionLocalOf<LauncherState> { error("no state") }
val LocalPrefs = staticCompositionLocalOf<Prefs> { error("no prefs") }
val LocalWall = compositionLocalOf<Wall?> { null }
val LocalProfile = compositionLocalOf<DeviceProfile> { error("no profile") }
val LocalScreenPx = compositionLocalOf { Size(1f, 1f) }
val LocalDarkGlass = compositionLocalOf { false }
/** True when the launcher is in dark appearance (system dark mode or forced in settings). */
val LocalDarkMode = compositionLocalOf { false }
/** True for the Liquid Glass material, false for classic frosted glass. */
val LocalLiquid = compositionLocalOf { true }
/** Resolved icon style: 0 light, 1 dark, 2 clear, 3 tinted. */
val LocalIconStyle = compositionLocalOf { 0 }
/** Black overlay drawn over the wallpaper (and inside glass) in dark appearance. */
val LocalWallDim = compositionLocalOf { 0f }

object SquircleShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val p = android.graphics.Path(IconFactory.squircle(256f))
        val m = android.graphics.Matrix().apply { setScale(size.width / 256f, size.height / 256f) }
        p.transform(m)
        return Outline.Generic(p.asComposePath())
    }
}

/** Draws [img] the way a full-screen ContentScale.Crop would, shifted by [shift]. */
fun DrawScope.drawWallpaperCrop(img: ImageBitmap, screen: Size, shift: Offset, alpha: Float = 1f) {
    val s = max(screen.width / img.width, screen.height / img.height)
    val dw = img.width * s; val dh = img.height * s
    val ox = (screen.width - dw) / 2 + shift.x
    val oy = (screen.height - dh) / 2 + shift.y
    drawImage(
        img,
        srcOffset = IntOffset.Zero, srcSize = IntSize(img.width, img.height),
        dstOffset = IntOffset(ox.roundToInt(), oy.roundToInt()), dstSize = IntSize(dw.roundToInt(), dh.roundToInt()),
        alpha = alpha, filterQuality = FilterQuality.Low,
    )
}

fun labelStyle(size: TextUnit) = TextStyle(color = Color.White, fontSize = size, shadow = IOS.LabelShadow, letterSpacing = 0.sp)

fun Activity.setWindowBlur(radius: Int) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) runCatching { window.setBackgroundBlurRadius(radius) }
}

fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier = composed {
    this.clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClick = onClick)
}

/** Colour for a user-picked tint: [hue] in degrees, [tone] 0 (white) .. 50 (pure) .. 100 (dark). */
fun tintColorOf(hue: Int, tone: Int): Color {
    val base = Color.hsv(hue.coerceIn(0, 359).toFloat(), 1f, 1f)
    val t = tone.coerceIn(0, 100) / 100f
    return if (t <= 0.5f) androidx.compose.ui.graphics.lerp(Color.White, base, t * 2f)
    else androidx.compose.ui.graphics.lerp(base, Color.Black, (t - 0.5f) * 2f * 0.8f)
}

/** The colour Tinted icons and widgets use: the user's pick, else the wallpaper's accent. */
@androidx.compose.runtime.Composable
fun tintColor(): Color {
    val p = LocalPrefs.current
    if (p.tintHue >= 0) return tintColorOf(p.tintHue, p.tintTone)
    return LocalWall.current?.accent?.let { Color(it) } ?: Color(0xFF8AB4FF)
}
