package com.vitro.launcher.weather.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vitro.launcher.R
import com.vitro.launcher.weather.data.Codes
import com.vitro.launcher.weather.data.HourPoint
import com.vitro.launcher.weather.data.Units
import com.vitro.launcher.weather.data.Weather
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

val White = Color.White
val Dim = Color.White.copy(alpha = 0.78f)
private val hourFmt = DateTimeFormatter.ofPattern("h a", Locale.US)
private val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
fun LocalDateTime.hourLabel(): String = format(hourFmt)
fun LocalDateTime.timeLabel(): String = format(timeFmt)

@Composable
fun WxCard(pal: Palette, modifier: Modifier = Modifier, padding: Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(pal.card)
            .padding(padding),
        content = content,
    )
}

@Composable
fun Icon48(res: Int, size: Dp = 28.dp, modifier: Modifier = Modifier) =
    Image(painterResource(res), null, modifier.size(size))

@Composable
fun Drop(pop: Int, filled: Boolean = pop >= 50) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            painterResource(if (filled) R.drawable.ic_drop else R.drawable.ic_drop_outline), null,
            Modifier.size(12.dp), colorFilter = ColorFilter.tint(Dim),
        )
        Spacer(Modifier.width(2.dp))
        Text("$pop%", color = Dim, fontSize = 12.sp)
    }
}

// ---------- Hourly ----------

private sealed interface HourItem
private data class HItem(val h: HourPoint) : HourItem
private data class SunItem(val time: LocalDateTime, val rise: Boolean) : HourItem

@Composable
fun HourlyCard(w: Weather, pal: Palette, useF: Boolean) {
    val hours = w.upcomingHours(25)
    if (hours.isEmpty()) return
    val end = hours.last().time
    val now = w.now()
    val suns = w.days.flatMap { listOfNotNull(it.sunrise?.let { s -> SunItem(s, true) }, it.sunset?.let { s -> SunItem(s, false) }) }
        .filter { it.time.isAfter(now) && it.time.isBefore(end) }
    val items: List<HourItem> = (hours.map { HItem(it) } + suns).sortedBy {
        when (it) { is HItem -> it.h.time; is SunItem -> it.time }
    }
    val colW = 62.dp
    val temps = hours.map { Codes.temp(it.tempC, useF) }
    val lo = temps.min(); val hi = temps.max()

    WxCard(pal, padding = 0.dp) {
        Text(
            Codes.summary(w, useF), color = White, fontSize = 15.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 14.dp),
        )
        Box(Modifier.padding(horizontal = 14.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.18f)))
        Column(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 14.dp, horizontal = 6.dp)) {
            Row {
                items.forEachIndexed { i, it ->
                    Column(Modifier.width(colW), horizontalAlignment = Alignment.CenterHorizontally) {
                        when (it) {
                            is HItem -> {
                                Text(if (i == 0) "Now" else it.h.time.hourLabel(), color = Dim, fontSize = 13.sp)
                                Spacer(Modifier.height(10.dp))
                                Icon48(Codes.icon(it.h.code, it.h.isDay), 30.dp)
                                Spacer(Modifier.height(8.dp))
                                Text("${Codes.temp(it.h.tempC, useF)}°", color = White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                            }
                            is SunItem -> {
                                Text(it.time.timeLabel(), color = Dim, fontSize = 13.sp, maxLines = 1)
                                Spacer(Modifier.height(10.dp))
                                Icon48(if (it.rise) R.drawable.ic_sunrise else R.drawable.ic_sunset, 30.dp)
                                Spacer(Modifier.height(8.dp))
                                Text(if (it.rise) "Sunrise" else "Sunset", color = White, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
                            }
                        }
                    }
                }
            }
            // temperature line spanning the columns
            Canvas(Modifier.width(colW * items.size).height(40.dp)) {
                val cw = size.width / items.size
                val pts = items.mapIndexedNotNull { i, it ->
                    if (it !is HItem) null else {
                        val t = Codes.temp(it.h.tempC, useF)
                        val f = if (hi == lo) 0.5f else (t - lo).toFloat() / (hi - lo)
                        Offset(cw * i + cw / 2, size.height * (0.82f - 0.64f * f))
                    }
                }
                val path = Path().apply {
                    pts.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
                }
                drawPath(path, Color.White.copy(alpha = 0.7f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                pts.forEach { drawCircle(White, 3.5.dp.toPx(), it) }
            }
            Row {
                items.forEach {
                    Box(Modifier.width(colW), contentAlignment = Alignment.Center) {
                        if (it is HItem) Drop(it.h.pop)
                    }
                }
            }
        }
    }
}

// ---------- Precipitation chart ----------

@Composable
fun PrecipCard(w: Weather, pal: Palette, units: Units) {
    val hours = w.upcomingHours(12)
    if (hours.sumOf { it.precipMm } <= 0.0) return
    val vals = hours.map { units.precip.convert(it.precipMm) }
    val maxV = max(vals.max(), units.precip.convert(3.0))
    WxCard(pal) {
        Text("Precipitation", color = White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            hours.forEachIndexed { i, h ->
                Column(Modifier.width(58.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (i == 0) "Now" else h.time.hourLabel(), color = Dim, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                    Canvas(Modifier.width(42.dp).height(110.dp)) {
                        val f = (vals[i] / maxV).toFloat().coerceIn(0f, 1f)
                        val bh = max(f * size.height, if (vals[i] > 0) 4f else 1.5f)
                        drawRoundRect(
                            Brush.verticalGradient(listOf(Color(0xFFB8E4F5), Color(0x66B8E4F5)), startY = size.height - bh, endY = size.height),
                            Offset(0f, size.height - bh), Size(size.width, bh), CornerRadius(5f),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(units.precip.format(h.precipMm), color = White, fontSize = 12.sp)
                }
            }
        }
        Text(units.precip.label, color = Dim, fontSize = 11.sp)
    }
}

// ---------- Insights (rain coming, storms...) ----------

data class Insight(val title: String, val body: String, val badge: String? = null, val warm: Boolean = false)

fun insights(w: Weather): List<Insight> {
    val out = mutableListOf<Insight>()
    val today = w.today
    if (w.upcomingHours(18).any { it.code >= 95 } || today.code >= 95) {
        out += Insight("Severe weather outlook", "Severe storms likely today", "2/3\nLikely", warm = true)
    }
    val rainHour = w.upcomingHours(48).firstOrNull { it.pop >= 50 && Codes.isRain(it.code) }
    if (rainHour != null && !Codes.isRain(w.current.code)) {
        val d = rainHour.time.toLocalDate()
        val dayName = when (d) {
            w.now().toLocalDate() -> "today"
            w.now().toLocalDate().plusDays(1) -> "tomorrow"
            else -> d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US)
        }
        val part = when (rainHour.time.hour) { in 5..11 -> "morning"; in 12..16 -> "afternoon"; in 17..20 -> "evening"; else -> "night" }
        out += Insight("Rain coming", "Rain possible ${if (dayName == "today") "this" else dayName} $part".replace("this night", "tonight"))
    }
    val y = w.yesterday
    if (y != null) {
        val diff = today.maxC - y.maxC
        if (diff >= 4) out += Insight("Warmer today", "Highs warmer than yesterday")
        if (diff <= -4) out += Insight("Cooler today", "Highs cooler than yesterday")
    }
    if (today.uvMax >= 6) out += Insight("High UV", "Protect your skin from the sun around midday")
    return out
}

@Composable
fun InsightsCard(w: Weather, pal: Palette) {
    val list = insights(w)
    if (list.isEmpty()) return
    val pager = rememberPagerState { list.size }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(
                if (list[pager.currentPage].warm) Brush.horizontalGradient(listOf(Color(0xFFE88B45), Color(0xFFEFA35C)))
                else Brush.horizontalGradient(listOf(pal.card, pal.card))
            )
            .padding(vertical = 16.dp),
    ) {
        HorizontalPager(pager) { i ->
            val it = list[i]
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(it.title, color = White, fontSize = if (it.warm) 13.sp else 16.sp, fontWeight = if (it.warm) FontWeight.Normal else FontWeight.SemiBold)
                    Spacer(Modifier.height(if (it.warm) 14.dp else 4.dp))
                    Text(it.body, color = if (it.warm) White else Dim, fontSize = if (it.warm) 16.sp else 14.sp,
                        fontWeight = if (it.warm) FontWeight.Medium else FontWeight.Normal)
                }
                if (it.badge != null) Text(it.badge, color = White, fontSize = 22.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, lineHeight = 22.sp)
            }
        }
        if (list.size > 1) Dots(list.size, pager.currentPage, Modifier.padding(top = 10.dp).align(Alignment.CenterHorizontally))
    }
}

@Composable
fun Dots(n: Int, current: Int, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(n) { i ->
            Box(Modifier.size(6.dp).clip(CircleShape).background(if (i == current) White else Color.White.copy(alpha = 0.4f)))
        }
    }
}

// ---------- Daily ----------

@Composable
fun DailyCard(w: Weather, pal: Palette, useF: Boolean) {
    WxCard(pal, padding = 0.dp) {
        Column(Modifier.padding(vertical = 8.dp)) {
            w.yesterday?.let { y ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Yesterday", color = Dim, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Text("${Codes.temp(y.maxC, useF)}°", color = Dim, fontSize = 16.sp)
                    Text("${Codes.temp(y.minC, useF)}°", color = Dim, fontSize = 16.sp, textAlign = TextAlign.End, modifier = Modifier.width(44.dp))
                }
                Box(Modifier.padding(horizontal = 14.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.15f)))
            }
            w.upcomingDays.forEachIndexed { i, d ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (i == 0) "Today" else d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US),
                        color = White, fontSize = 16.sp, modifier = Modifier.weight(1f),
                    )
                    Box(Modifier.width(56.dp), contentAlignment = Alignment.CenterEnd) { Drop(d.pop) }
                    Spacer(Modifier.width(14.dp))
                    Icon48(Codes.icon(d.code, true), 28.dp)
                    Spacer(Modifier.width(6.dp))
                    Icon48(Codes.icon(if (d.code <= 1) 0 else d.code, false), 28.dp)
                    Text("${Codes.temp(d.maxC, useF)}°", color = White, fontSize = 16.sp, textAlign = TextAlign.End, modifier = Modifier.width(48.dp))
                    Text("${Codes.temp(d.minC, useF)}°", color = Dim, fontSize = 16.sp, textAlign = TextAlign.End, modifier = Modifier.width(44.dp))
                }
            }
        }
    }
}

// ---------- Activity suitability ----------

enum class Rating(val label: String, val color: Color) {
    Good("Good", Color(0xFF6BCB5A)), Fair("Fair", Color(0xFFF7C44A)), Poor("Poor", Color(0xFFF2684A))
}

fun rate(h: HourPoint, aqi: Int?, idealLo: Double, idealHi: Double, windLimit: Double): Rating {
    var s = 100.0
    if (h.tempC < idealLo) s -= (idealLo - h.tempC) * 4
    if (h.tempC > idealHi) s -= (h.tempC - idealHi) * 5
    s -= h.pop * 0.5
    if (h.windKmh > windLimit) s -= (h.windKmh - windLimit) * 1.5
    if (h.uv > 6) s -= (h.uv - 6) * 6
    if (aqi != null && aqi > 100) s -= (aqi - 100) * 0.5
    if (Codes.isRain(h.code) || Codes.isSnow(h.code)) s -= 30
    return when { s >= 70 -> Rating.Good; s >= 40 -> Rating.Fair; else -> Rating.Poor }
}

@Composable
private fun Face(r: Rating, size: Dp = 26.dp) {
    Canvas(Modifier.size(size)) {
        val c = center
        drawCircle(r.color)
        val e = this.size.width
        drawCircle(Color(0xFF5A3A1A), e * 0.06f, Offset(c.x - e * 0.17f, c.y - e * 0.08f))
        drawCircle(Color(0xFF5A3A1A), e * 0.06f, Offset(c.x + e * 0.17f, c.y - e * 0.08f))
        val st = Stroke(e * 0.07f, cap = StrokeCap.Round)
        when (r) {
            Rating.Good -> drawArc(Color(0xFF5A3A1A), 20f, 140f, false, Offset(c.x - e * 0.22f, c.y - e * 0.12f), Size(e * 0.44f, e * 0.38f), style = st)
            Rating.Fair -> drawLine(Color(0xFF5A3A1A), Offset(c.x - e * 0.16f, c.y + e * 0.18f), Offset(c.x + e * 0.16f, c.y + e * 0.18f), e * 0.07f, StrokeCap.Round)
            Rating.Poor -> drawArc(Color(0xFF5A3A1A), 200f, 140f, false, Offset(c.x - e * 0.2f, c.y + e * 0.12f), Size(e * 0.4f, e * 0.3f), style = st)
        }
    }
}

private data class Activity(val name: String, val verb: String, val glyph: String, val lo: Double, val hi: Double, val wind: Double)
private val activities = listOf(
    Activity("Running", "running", "run", 6.0, 20.0, 25.0),
    Activity("Cycling", "cycling", "bike", 10.0, 25.0, 20.0),
    Activity("Hiking", "hiking", "hike", 8.0, 24.0, 30.0),
    Activity("Stargazing", "stargazing", "star", -5.0, 30.0, 40.0),
)

@Composable
private fun ActivityGlyph(kind: String) {
    Canvas(Modifier.size(54.dp)) {
        val s = size.width
        val st = Stroke(s * 0.07f, cap = StrokeCap.Round)
        val col = White
        when (kind) {
            "bike" -> {
                drawCircle(col, s * 0.17f, Offset(s * 0.24f, s * 0.68f), style = st)
                drawCircle(col, s * 0.17f, Offset(s * 0.76f, s * 0.68f), style = st)
                val p = Path().apply {
                    moveTo(s * 0.24f, s * 0.68f); lineTo(s * 0.42f, s * 0.4f); lineTo(s * 0.66f, s * 0.4f)
                    lineTo(s * 0.76f, s * 0.68f); moveTo(s * 0.42f, s * 0.4f); lineTo(s * 0.52f, s * 0.68f); lineTo(s * 0.66f, s * 0.4f)
                    moveTo(s * 0.38f, s * 0.3f); lineTo(s * 0.48f, s * 0.3f); moveTo(s * 0.62f, s * 0.26f); lineTo(s * 0.7f, s * 0.26f)
                }
                drawPath(p, col, style = st)
            }
            "star" -> {
                val p = Path()
                for (i in 0 until 10) {
                    val r = if (i % 2 == 0) s * 0.42f else s * 0.18f
                    val a = Math.toRadians(-90.0 + i * 36.0)
                    val x = s / 2 + (r * Math.cos(a)).toFloat(); val y = s / 2 + (r * Math.sin(a)).toFloat()
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close(); drawPath(p, col)
            }
            "hike" -> {
                val p = Path().apply { moveTo(s * 0.05f, s * 0.85f); lineTo(s * 0.38f, s * 0.3f); lineTo(s * 0.55f, s * 0.55f); lineTo(s * 0.7f, s * 0.38f); lineTo(s * 0.95f, s * 0.85f); close() }
                drawPath(p, col)
            }
            else -> { // runner
                drawCircle(col, s * 0.09f, Offset(s * 0.62f, s * 0.14f))
                val p = Path().apply {
                    moveTo(s * 0.56f, s * 0.3f); lineTo(s * 0.44f, s * 0.58f)          // torso
                    moveTo(s * 0.44f, s * 0.58f); lineTo(s * 0.62f, s * 0.72f); lineTo(s * 0.56f, s * 0.92f) // front leg
                    moveTo(s * 0.44f, s * 0.58f); lineTo(s * 0.3f, s * 0.74f); lineTo(s * 0.1f, s * 0.72f)   // back leg
                    moveTo(s * 0.54f, s * 0.34f); lineTo(s * 0.78f, s * 0.46f)          // front arm
                    moveTo(s * 0.54f, s * 0.34f); lineTo(s * 0.32f, s * 0.36f); lineTo(s * 0.22f, s * 0.5f) // back arm
                }
                drawPath(p, col, style = Stroke(s * 0.1f, cap = StrokeCap.Round))
            }
        }
    }
}

@Composable
fun ActivityCard(w: Weather, pal: Palette) {
    val pager = rememberPagerState { activities.size }
    val hours = w.upcomingHours(4)
    if (hours.size < 4) return
    WxCard(pal, padding = 0.dp) {
        HorizontalPager(pager, Modifier.padding(top = 16.dp)) { i ->
            val a = activities[i]
            val nowRating = rate(hours[0], w.aqi, a.lo, a.hi, a.wind)
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text(a.name, color = White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        ActivityGlyph(a.glyph)
                        Spacer(Modifier.height(8.dp))
                        Text(nowRating.label, color = White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                    hours.drop(1).forEach { h ->
                        val r = rate(h, w.aqi, a.lo, a.hi, a.wind)
                        Column(Modifier.width(62.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(h.time.hourLabel(), color = Dim, fontSize = 12.sp)
                            Spacer(Modifier.height(6.dp))
                            Face(r)
                            Spacer(Modifier.height(4.dp))
                            Text(r.label, color = Dim, fontSize = 12.sp)
                        }
                    }
                }
                Text("${nowRating.label} weather for ${a.verb} right now", color = Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Dots(activities.size, pager.currentPage, Modifier.padding(vertical = 14.dp).align(Alignment.CenterHorizontally))
    }
}

// ---------- Detail tiles ----------

@Composable
fun AqiCard(w: Weather, pal: Palette) {
    val a = w.aqi ?: return
    WxCard(pal) {
        Text("AQI", color = White, fontSize = 14.sp)
        Spacer(Modifier.height(6.dp))
        Text("${Codes.aqiLabel(a)} ($a)", color = White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        Meter((a / 300f).coerceIn(0.03f, 1f), Brush.horizontalGradient(listOf(Color(0xFF2BD43A), Color(0xFF7BE04A))).takeIf { a <= 50 }
            ?: Brush.horizontalGradient(listOf(Color(0xFFF7D046), Color(0xFFF08A3C), Color(0xFFE5484D))))
    }
}

@Composable
private fun Meter(fraction: Float, brush: Brush) {
    Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.25f))) {
        Box(Modifier.fillMaxWidth(fraction).height(12.dp).clip(RoundedCornerShape(6.dp)).background(brush))
    }
}

@Composable
fun Tile(pal: Palette, glyph: String, title: String, subtitle: String, value: String, modifier: Modifier, footer: @Composable () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(26.dp))
            .background(pal.card)
            .heightIn(min = 190.dp)
            .padding(16.dp),
    ) {
        Text("$glyph  $title", color = Dim, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, color = White, fontSize = 15.sp, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        Text(value, color = White, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        footer()
    }
}

@Composable
fun TileRow(content: @Composable (Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) { content(Modifier.weight(1f)) }
}

private val uvBrush = Brush.horizontalGradient(listOf(Color(0xFF7BD14A), Color(0xFFF5D33A), Color(0xFFF28C38), Color(0xFFE5484D), Color(0xFFA35CDB)))

@Composable
fun UvTile(w: Weather, pal: Palette, modifier: Modifier) {
    val uv = w.nowHour.uv
    val rest = w.upcomingHours(12).filter { it.isDay }.maxOfOrNull { it.uv } ?: uv
    val sub = if (!w.current.isDay) "Low rest of day" else if (rest > uv + 1) "${Codes.uvLabel(rest)} later today" else "${Codes.uvLabel(uv)} right now"
    Tile(pal, "☀", "UV index", sub, Codes.uvLabel(uv), modifier) {
        Box(Modifier.fillMaxWidth().height(14.dp)) {
            Box(Modifier.fillMaxWidth().height(8.dp).align(Alignment.Center).clip(RoundedCornerShape(4.dp)).background(uvBrush))
            Canvas(Modifier.fillMaxWidth().height(14.dp)) {
                val x = (uv / 11.0).toFloat().coerceIn(0f, 1f) * size.width
                drawCircle(Color.White, size.height / 2 + 2f, Offset(x.coerceIn(size.height / 2, size.width - size.height / 2), size.height / 2))
                drawCircle(Color(0xFFF5C33A), size.height / 2 - 2f, Offset(x.coerceIn(size.height / 2, size.width - size.height / 2), size.height / 2), style = Stroke(3f))
            }
        }
    }
}

@Composable
fun HumidityTile(w: Weather, pal: Palette, modifier: Modifier) {
    val now = w.current.humidity
    val y = w.sameHourYesterday?.humidity
    val sub = when {
        y == null -> "Dew point ${w.nowHour.dewC.roundToInt()}°"
        now - y >= 8 -> "Higher than yesterday"
        y - now >= 8 -> "Lower than yesterday"
        else -> "Similar to yesterday"
    }
    Tile(pal, "💧", "Humidity", sub, "$now%", modifier) {
        Meter(now / 100f, Brush.horizontalGradient(listOf(Color(0xFFD8F1FF), Color(0xFF9FD6F5))))
    }
}

@Composable
fun WindTile(w: Weather, pal: Palette, units: Units, modifier: Modifier) {
    val v = w.current.windKmh
    val speed = units.wind.format(v)
    val desc = when { v < 6 -> "Calm"; v < 20 -> "Light breeze"; v < 39 -> "Breezy"; v < 62 -> "Strong wind"; else -> "Gale" }
    Tile(pal, "≈", "Wind", "$desc from the ${Codes.windDir(w.current.windDir)}", speed, modifier) {
        Canvas(Modifier.size(24.dp)) {
            val ang = Math.toRadians(w.current.windDir + 90.0) // arrow points where the wind blows to
            val r = size.width / 2
            val tip = Offset(center.x + (r * Math.cos(ang)).toFloat(), center.y + (r * Math.sin(ang)).toFloat())
            val tail = Offset(center.x - (r * Math.cos(ang)).toFloat(), center.y - (r * Math.sin(ang)).toFloat())
            drawLine(Color.White, tail, tip, 4f, StrokeCap.Round)
            drawCircle(Color.White, 5f, tip)
        }
    }
}

@Composable
fun PressureTile(w: Weather, pal: Palette, units: Units, modifier: Modifier) {
    val p = w.current.pressureHpa
    val v = units.pressure.format(p)
    Tile(pal, "◎", "Pressure", if (p > 1016) "Higher than normal" else if (p < 1009) "Lower than normal" else "Normal", v, modifier) {
        Meter(((p - 970) / 70).toFloat().coerceIn(0.05f, 1f), Brush.horizontalGradient(listOf(Color(0xFFD8F1FF), Color(0xFFB0C4FF))))
    }
}

@Composable
fun VisibilityTile(w: Weather, pal: Palette, units: Units, modifier: Modifier) {
    val m = w.nowHour.visibilityM
    val v = units.dist.format(m)
    Tile(pal, "◉", "Visibility", if (m >= 10000) "Clear view" else if (m >= 4000) "Slightly hazy" else "Poor visibility", v, modifier) {
        Meter((m / 24000).toFloat().coerceIn(0.05f, 1f), Brush.horizontalGradient(listOf(Color(0xFFE6EEF6), Color(0xFFFFFFFF))))
    }
}

@Composable
fun DewTile(w: Weather, pal: Palette, useF: Boolean, modifier: Modifier) {
    val d = w.nowHour.dewC
    Tile(pal, "∴", "Dew point", if (d > 18) "Feels humid" else if (d > 10) "Comfortable" else "Dry air", "${Codes.temp(d, useF)}°", modifier) {
        Meter(((d + 10) / 40).toFloat().coerceIn(0.05f, 1f), Brush.horizontalGradient(listOf(Color(0xFFD8F1FF), Color(0xFF7FC9F2))))
    }
}

@Composable
fun SunCard(w: Weather, pal: Palette) {
    val t = w.today
    val rise = t.sunrise ?: return
    val set = t.sunset ?: return
    val now = w.now()
    val total = Duration.between(rise, set).seconds.toFloat()
    val frac = (Duration.between(rise, now).seconds / total).coerceIn(0f, 1f)
    WxCard(pal) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Sunrise", color = Dim, fontSize = 13.sp)
                Text(rise.timeLabel(), color = White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Sunset", color = Dim, fontSize = 13.sp)
                Text(set.timeLabel(), color = White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Canvas(Modifier.fillMaxWidth().height(90.dp).padding(top = 8.dp)) {
            val l = size.width * 0.08f; val r = size.width * 0.92f; val base = size.height * 0.92f
            val arcH = size.height * 0.85f
            drawLine(Color.White.copy(alpha = 0.35f), Offset(0f, base), Offset(size.width, base), 2f)
            val path = Path().apply { moveTo(l, base); quadraticBezierTo(size.width / 2, base - arcH * 2, r, base) }
            drawPath(path, Color.White.copy(alpha = 0.55f), style = Stroke(3f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 10f))))
            if (now.isAfter(rise) && now.isBefore(set)) {
                val x = l + (r - l) * frac
                val tt = frac
                val y = (1 - tt) * (1 - tt) * base + 2 * (1 - tt) * tt * (base - arcH * 2) + tt * tt * base
                drawCircle(Color(0x55FFE08A), 22f, Offset(x, y))
                drawCircle(Color(0xFFFFD24A), 12f, Offset(x, y))
            }
        }
        val len = Duration.between(rise, set)
        Text("Daylight ${len.toHours()} hr ${len.toMinutesPart()} min", color = Dim, fontSize = 13.sp)
    }
}
