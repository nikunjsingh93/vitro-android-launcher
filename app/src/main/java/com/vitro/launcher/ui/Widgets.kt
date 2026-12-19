package com.vitro.launcher.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vitro.launcher.WidgetSize
import com.vitro.launcher.WidgetType
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
fun rememberNow(periodMs: Long = 1000): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(periodMs) {
        while (true) {
            now = System.currentTimeMillis()
            delay(periodMs - now % periodMs)
        }
    }
    return now
}

data class BatteryInfo(val level: Int, val charging: Boolean)

@Composable
fun rememberBattery(): BatteryInfo {
    val ctx = LocalContext.current
    var info by remember { mutableStateOf(BatteryInfo(100, false)) }
    DisposableEffect(Unit) {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val lvl = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100)
                val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0)
                info = BatteryInfo(lvl * 100 / scale.coerceAtLeast(1), st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL)
            }
        }
        ctx.registerReceiver(r, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        onDispose { ctx.unregisterReceiver(r) }
    }
    return info
}

val WidgetShapeFor: (Dp) -> RoundedCornerShape = { w -> RoundedCornerShape((w.value * 0.14f).coerceIn(18f, 30f).dp) }

/**
 * Widget colours follow the icon style, like iPadOS 26: light, dark, clear (see-through Liquid
 * Glass with white content) or tinted (dark glass with content in the wallpaper's accent colour).
 */
class WidgetPal(val mode: Int, val ink: Color, val dim: Color, val accent: Color) {
    val glassy get() = mode >= 2
    /** Background for widgets that are light in light mode. */
    fun panel(light: Color, dark: Color): Color = when (mode) { 0 -> light; 1 -> dark; else -> Color.Transparent }
    /** Text/glyph colour for widgets whose solid design is dark (clock, battery…). */
    val onDark get() = if (glassy) ink else Color.White
    val onDarkDim get() = if (glassy) dim else IOS.Gray
}

val LocalWidgetPal = compositionLocalOf { WidgetPal(0, Color.Black, IOS.Gray, IOS.Red) }

@Composable
fun rememberWidgetPal(): WidgetPal {
    val style = LocalIconStyle.current
    val accent = tintColor()
    return remember(style, accent) {
        when (style) {
            1 -> WidgetPal(1, Color.White, Color(0xFF8E8E93), IOS.Red)
            2 -> WidgetPal(2, Color.White, Color.White.copy(alpha = 0.62f), Color.White)
            3 -> WidgetPal(3, accent, accent.copy(alpha = 0.62f), accent)
            else -> WidgetPal(0, Color.Black, IOS.Gray, IOS.Red)
        }
    }
}

@Composable
fun WidgetView(type: WidgetType, size: WidgetSize, modifier: Modifier = Modifier, onLaunchSuggestion: ((String) -> Unit)? = null) {
    val pal = rememberWidgetPal()
    val liquid = LocalLiquid.current
    val dark = LocalDarkMode.current
    BoxWithConstraints(modifier) {
        val shape = RoundedCornerShape((min(maxWidth.value, maxHeight.value) * 0.13f).coerceIn(16f, 30f).dp)
        val unit = (min(maxWidth.value / size.spanX, maxHeight.value / size.spanY) / 80f)
        val bg = when (pal.mode) {
            2 -> Modifier.glass(shape, tint = if (dark) ClearDarkTint else ClearLightTint, frost = 0.85f, dark = dark)
            3 -> Modifier.glass(shape, tint = Color(0x8C000000), frost = 0.6f, dark = true)
            else -> Modifier.clip(shape)
        }
        Box(Modifier.fillMaxSize().then(bg).iconRim(liquid, if (pal.glassy) 1.1f else 0.6f, shape)) {
          CompositionLocalProvider(LocalWidgetPal provides pal) {
            when (type) {
                WidgetType.CALENDAR -> CalendarWidget(size, unit)
                WidgetType.CLOCK -> ClockWidget(unit)
                WidgetType.WORLD_CLOCK -> WorldClockWidget(unit)
                WidgetType.DIGITAL -> DigitalWidget(size, unit)
                WidgetType.BATTERY -> BatteryWidget(size, unit)
                WidgetType.SUGGESTIONS -> SuggestionsWidget(unit, onLaunchSuggestion)
                WidgetType.WEATHER -> WeatherWidget(size, unit, interactive = onLaunchSuggestion != null)
            }
          }
        }
    }
}

// ---------------------------------------------------------------- calendar

@Composable
private fun CalendarWidget(size: WidgetSize, u: Float) {
    val now = rememberNow(60_000)
    val cal = Calendar.getInstance().apply { timeInMillis = now }
    val dayName = SimpleDateFormat("EEEE", Locale.getDefault()).format(cal.time).uppercase()
    val month = SimpleDateFormat("MMMM", Locale.getDefault()).format(cal.time).uppercase()
    val pal = LocalWidgetPal.current
    val ink = pal.ink
    Box(Modifier.fillMaxSize().background(pal.panel(Color.White, Color(0xFF1C1C1E)))) {
        when (size) {
            WidgetSize.SMALL -> Column(Modifier.fillMaxSize().padding((14 * u).dp)) {
                Text(dayName, color = pal.accent, fontSize = (12 * u).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text("${cal.get(Calendar.DAY_OF_MONTH)}", color = ink, fontSize = (44 * u).sp, fontWeight = FontWeight.Light, lineHeight = (46 * u).sp)
                Spacer(Modifier.weight(1f))
                Text("No events today", color = pal.dim, fontSize = (12 * u).sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            WidgetSize.MEDIUM -> Row(Modifier.fillMaxSize().padding((14 * u).dp)) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Text(dayName, color = pal.accent, fontSize = (12 * u).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text("${cal.get(Calendar.DAY_OF_MONTH)}", color = ink, fontSize = (44 * u).sp, fontWeight = FontWeight.Light, lineHeight = (46 * u).sp)
                    Spacer(Modifier.weight(1f))
                    Text("No more events today", color = pal.dim, fontSize = (12 * u).sp, fontWeight = FontWeight.Medium, maxLines = 2)
                }
                Spacer(Modifier.width((10 * u).dp))
                Column(Modifier.weight(1.25f)) {
                    Text(month, color = pal.accent, fontSize = (10 * u).sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height((4 * u).dp))
                    MonthGrid(cal, u * 0.82f, Modifier.weight(1f), ink)
                }
            }
            WidgetSize.LARGE -> Column(Modifier.fillMaxSize().padding((16 * u).dp)) {
                Text(month, color = pal.accent, fontSize = (15 * u).sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height((8 * u).dp))
                MonthGrid(cal, u * 1.25f, Modifier.weight(1f), ink)
            }
        }
    }
}

@Composable
private fun MonthGrid(today: Calendar, u: Float, modifier: Modifier, ink: Color) {
    val c = (today.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
    val firstDow = c.firstDayOfWeek
    val lead = (c.get(Calendar.DAY_OF_WEEK) - firstDow + 7) % 7
    val days = c.getActualMaximum(Calendar.DAY_OF_MONTH)
    val todayNum = today.get(Calendar.DAY_OF_MONTH)
    val names = (0 until 7).map { i ->
        val d = Calendar.getInstance().apply { set(Calendar.DAY_OF_WEEK, (firstDow - 1 + i) % 7 + 1) }
        SimpleDateFormat("EEEEE", Locale.getDefault()).format(d.time)
    }
    val cells = lead + days
    val weeks = (cells + 6) / 7
    val pal = LocalWidgetPal.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.SpaceEvenly) {
        Row(Modifier.fillMaxWidth()) {
            names.forEach { Text(it, Modifier.weight(1f), color = pal.dim, fontSize = (9 * u).sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) }
        }
        for (w in 0 until weeks) Row(Modifier.fillMaxWidth()) {
            for (d in 0 until 7) {
                val n = w * 7 + d - lead + 1
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (n in 1..days) {
                        val isToday = n == todayNum
                        Box(
                            Modifier.size((17 * u).dp).clip(CircleShape).background(if (isToday) pal.accent else Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("$n", color = if (isToday) (if (pal.glassy) Color.Black else Color.White) else ink, fontSize = (9.5f * u).sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- clocks

private fun DrawScope.clockFace(cal: Calendar, center: Offset, r: Float, light: Boolean, numbers: Boolean, pal: WidgetPal? = null) {
    val glassy = pal?.glassy == true
    val face = if (glassy) pal!!.ink.copy(alpha = 0.12f) else if (light) Color.White else Color(0xFF1C1C1E)
    val ink = if (glassy) pal!!.ink else if (light) Color.Black else Color.White
    val hand = if (glassy) pal!!.ink else Color(0xFFFF9500)
    drawCircle(face, r, center)
    for (i in 0 until 60) {
        val a = Math.toRadians(i * 6.0 - 90)
        val major = i % 5 == 0
        if (numbers && major) continue
        val r1 = r * 0.93f; val r0 = r * (if (major) 0.84f else 0.89f)
        drawLine(
            if (major) ink else ink.copy(alpha = 0.35f),
            Offset(center.x + (cos(a) * r0).toFloat(), center.y + (sin(a) * r0).toFloat()),
            Offset(center.x + (cos(a) * r1).toFloat(), center.y + (sin(a) * r1).toFloat()),
            strokeWidth = if (major) r * 0.03f else r * 0.012f,
        )
    }
    val h = cal.get(Calendar.HOUR) + cal.get(Calendar.MINUTE) / 60f
    val m = cal.get(Calendar.MINUTE) + cal.get(Calendar.SECOND) / 60f
    val s = cal.get(Calendar.SECOND)
    rotate(h * 30f, center) { drawLine(ink, center, Offset(center.x, center.y - r * 0.5f), strokeWidth = r * 0.075f, cap = StrokeCap.Round) }
    rotate(m * 6f, center) { drawLine(ink, center, Offset(center.x, center.y - r * 0.78f), strokeWidth = r * 0.05f, cap = StrokeCap.Round) }
    rotate(s * 6f, center) {
        drawLine(hand, Offset(center.x, center.y + r * 0.15f), Offset(center.x, center.y - r * 0.86f), strokeWidth = r * 0.02f, cap = StrokeCap.Round)
    }
    drawCircle(ink, r * 0.06f, center)
    drawCircle(hand, r * 0.035f, center)
}

@Composable
private fun ClockWidget(u: Float) {
    val now = rememberNow(1000)
    val cal = Calendar.getInstance().apply { timeInMillis = now }
    val pal = LocalWidgetPal.current
    val light = pal.mode == 0
    BoxWithConstraints(Modifier.fillMaxSize().background(pal.panel(Color(0xFF1C1C1E), Color.Black)), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight) - (18 * u).dp
        Box(Modifier.size(side), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) { clockFace(cal, center, size.minDimension / 2, light, numbers = true, pal = pal) }
            val r = side.value / 2
            for (n in 1..12) {
                val a = Math.toRadians(n * 30.0 - 90)
                val rr = r * 0.75f
                Text(
                    "$n", color = if (pal.glassy) pal.ink else if (light) Color.Black else Color.White, fontSize = (r * 0.2f).sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.align(Alignment.Center).offset((cos(a) * rr).toFloat().dp, (sin(a) * rr).toFloat().dp),
                )
            }
        }
    }
}

@Composable
private fun WorldClockWidget(u: Float) {
    val now = rememberNow(1000)
    val zones = listOf(TimeZone.getDefault().id to "Local", "Europe/London" to "London", "America/New_York" to "New York", "Asia/Tokyo" to "Tokyo")
    val local = TimeZone.getDefault().getOffset(now)
    val pal = LocalWidgetPal.current
    Row(
        Modifier.fillMaxSize().background(pal.panel(Color(0xFF1C1C1E), Color.Black)).padding((12 * u).dp),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
    ) {
        for ((id, city) in zones) {
            val tz = TimeZone.getTimeZone(id)
            val cal = Calendar.getInstance(tz).apply { timeInMillis = now }
            val diff = (tz.getOffset(now) - local) / 3_600_000f
            val isDay = cal.get(Calendar.HOUR_OF_DAY) in 6..17
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.fillMaxWidth(0.86f).aspectRatio(1f)) { clockFace(cal, center, size.minDimension / 2, isDay, false, pal) }
                Spacer(Modifier.height((6 * u).dp))
                Text(city, color = pal.onDark, fontSize = (11 * u).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (diff == 0f) "Today" else (if (diff > 0) "+" else "") + (if (diff % 1f == 0f) "${diff.toInt()}" else "%.1f".format(diff)) + "HRS",
                    color = pal.onDarkDim, fontSize = (10 * u).sp, maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun DigitalWidget(size: WidgetSize, u: Float) {
    val now = rememberNow(1000)
    val time = android.text.format.DateFormat.getTimeFormat(LocalContext.current).format(now).replace(" AM", "").replace(" PM", "").replace(" am", "").replace(" pm", "")
    val date = SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(now)
    val pal = LocalWidgetPal.current
    Box(
        Modifier.fillMaxSize().then(
            when (pal.mode) {
                0 -> Modifier.background(Brush.linearGradient(listOf(Color(0xFF2B2E83), Color(0xFF8E3FB5), Color(0xFFE76F8F))))
                1 -> Modifier.background(Brush.linearGradient(listOf(Color(0xFF15173F), Color(0xFF3E1C55), Color(0xFF5E2A3E))))
                else -> Modifier
            },
        ),
    ) {
        Column(Modifier.fillMaxSize().padding((16 * u).dp), verticalArrangement = Arrangement.Bottom) {
            Text(date, color = pal.onDark.copy(alpha = 0.85f), fontSize = (13 * u).sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
            Text(time, color = pal.onDark, fontSize = ((if (size == WidgetSize.SMALL) 40 else 58) * u).sp, fontWeight = FontWeight.Medium, lineHeight = ((if (size == WidgetSize.SMALL) 44 else 62) * u).sp, maxLines = 1)
        }
    }
}

// ---------------------------------------------------------------- battery

@Composable
private fun BatteryRing(level: Int?, charging: Boolean, tablet: Boolean, modifier: Modifier) {
    val pal = LocalWidgetPal.current
    val green = if (pal.glassy) pal.ink else Color(0xFF34C759)
    val color = if (level != null && level <= 20 && !charging) IOS.Red else green
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = size.minDimension * 0.1f
            val inset = sw / 2
            drawArc(pal.onDark.copy(alpha = 0.18f), 0f, 360f, false, Offset(inset, inset), Size(size.width - sw, size.height - sw), style = Stroke(sw))
            if (level != null) drawArc(color, -90f, 360f * level / 100f, false, Offset(inset, inset), Size(size.width - sw, size.height - sw), style = Stroke(sw, cap = StrokeCap.Round))
        }
        if (level != null) {
            Icon(if (tablet) Icons.Default.TabletAndroid else Icons.Default.PhoneAndroid, null, tint = pal.onDark, modifier = Modifier.fillMaxSize(0.42f))
            if (charging) Icon(Icons.Default.Bolt, null, tint = green, modifier = Modifier.align(Alignment.TopCenter).fillMaxSize(0.22f))
        }
    }
}

@Composable
private fun BatteryWidget(size: WidgetSize, u: Float) {
    val b = rememberBattery()
    val tablet = LocalProfile.current.isTablet
    val pal = LocalWidgetPal.current
    Box(Modifier.fillMaxSize().background(pal.panel(Color(0xFF1C1C1E), Color.Black)).padding((14 * u).dp)) {
        if (size == WidgetSize.SMALL) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                BatteryRing(b.level, b.charging, tablet, Modifier.weight(1f))
                Spacer(Modifier.height((6 * u).dp))
                Text("${b.level}%", color = pal.onDark, fontSize = (22 * u).sp, fontWeight = FontWeight.SemiBold)
            }
        } else {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                for (i in 0 until 4) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    BatteryRing(if (i == 0) b.level else null, b.charging, tablet, Modifier.fillMaxWidth(0.82f))
                    Spacer(Modifier.height((8 * u).dp))
                    Text(if (i == 0) "${b.level}%" else "", color = pal.onDark, fontSize = (15 * u).sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- suggestions

@Composable
private fun SuggestionsWidget(u: Float, onLaunch: ((String) -> Unit)?) {
    val app = com.vitro.launcher.LauncherApp.instance
    val all = app.apps.byKey.filterValues { !it.isShortcut }
    val keys = (app.prefs.suggestions().filter { it in all } + all.values.filter { !it.isSystem }.map { it.key }).distinct().take(8)
    Column(
        Modifier.fillMaxSize().then(if (LocalWidgetPal.current.glassy) Modifier else Modifier.glass(RoundedCornerShape(0.dp))).padding((10 * u).dp),
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        for (row in keys.chunked(4)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            for (k in row) Column(
                Modifier.weight(1f).then(if (onLaunch != null) Modifier.clickableNoRipple { onLaunch(k) } else Modifier),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                IconImage(k, (40 * u).dp)
                Spacer(Modifier.height((3 * u).dp))
                Text(all[k]?.label ?: "", style = labelStyle((10 * u).sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
