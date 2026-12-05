package com.vitro.launcher.ui

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vitro.launcher.R
import com.vitro.launcher.WidgetSize
import com.vitro.launcher.weather.WeatherHub
import com.vitro.launcher.weather.data.Codes
import com.vitro.launcher.weather.data.Weather
import com.vitro.launcher.weather.ui.WeatherActivity
import com.vitro.launcher.weather.ui.hourLabel
import com.vitro.launcher.weather.ui.paletteFor
import java.time.format.TextStyle
import java.util.Locale

/**
 * Weather widget (data from the built-in Weather screen, see [WeatherHub]). Light and Dark icon
 * styles show the sky colour of the current conditions, like iOS; Clear and Tinted put the same
 * content on glass in the widget ink, with the weather symbols recoloured to match.
 */
@Composable
fun WeatherWidget(size: WidgetSize, u: Float, interactive: Boolean = true) {
    val ctx = LocalContext.current
    val state = LocalState.current
    val pal = LocalWidgetPal.current
    LaunchedEffect(Unit) { WeatherHub.refreshIfStale(ctx) }
    val snap = WeatherHub.snapshot
    val w = snap?.weather
    val useF = snap?.units?.useF ?: false
    val sky = w?.let { paletteFor(Codes.sky(it)) }
    val ink = if (pal.glassy) pal.ink else Color.White
    val dim = if (pal.glassy) pal.dim else Color.White.copy(alpha = 0.78f)
    val tint = if (pal.glassy) ColorFilter.tint(pal.ink) else null
    val bg = when {
        pal.glassy -> Modifier
        sky != null -> Modifier.background(Brush.verticalGradient(listOf(sky.top, sky.bottom)))
        else -> Modifier.background(Brush.verticalGradient(listOf(Color(0xFF3B7FDB), Color(0xFF7DB5EE))))
    }
    // Not in the widget gallery, where a tap adds the widget instead.
    val open = if (!interactive) Modifier else Modifier.clickableNoRipple {
        if (!state.editMode) ctx.startActivity(Intent(ctx, WeatherActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    Box(Modifier.fillMaxSize().then(bg).then(open).padding((14 * u).dp)) {
        if (snap == null || w == null) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                Image(painterResource(R.drawable.ic_wx_partly_day), null, Modifier.size((40 * u).dp), colorFilter = tint)
                Spacer(Modifier.height((8 * u).dp))
                Text(if (snap == null) "Weather" else snap.place.name, color = ink, fontSize = (15 * u).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(if (snap == null) "Tap to set up" else "Updating…", color = dim, fontSize = (12 * u).sp, maxLines = 2)
            }
            return@Box
        }
        when (size) {
            WidgetSize.SMALL -> Current(snap.place.name, snap.place.isCurrent, w, useF, u, ink, dim, tint, Modifier.fillMaxSize())
            WidgetSize.MEDIUM -> Column(Modifier.fillMaxSize()) {
                Current(snap.place.name, snap.place.isCurrent, w, useF, u, ink, dim, tint, Modifier.fillMaxWidth().weight(1f), compact = true)
                Hours(w, useF, u, ink, dim, tint)
            }
            WidgetSize.LARGE -> Column(Modifier.fillMaxSize()) {
                Current(snap.place.name, snap.place.isCurrent, w, useF, u, ink, dim, tint, Modifier.fillMaxWidth(), compact = true)
                Spacer(Modifier.height((10 * u).dp))
                Hours(w, useF, u, ink, dim, tint)
                Spacer(Modifier.height((10 * u).dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(dim.copy(alpha = 0.3f)))
                Days(w, useF, u, ink, dim, tint, Modifier.fillMaxWidth().weight(1f))
            }
        }
    }
}

@Composable
private fun Current(
    name: String, here: Boolean, w: Weather, useF: Boolean, u: Float, ink: Color, dim: Color, tint: ColorFilter?,
    modifier: Modifier, compact: Boolean = false,
) {
    val t = w.today
    if (compact) Row(modifier) {
        Column(Modifier.weight(1f)) {
            Place(name, here, u, ink, tint)
            Text("${Codes.temp(w.current.tempC, useF)}°", color = ink, fontSize = (40 * u).sp, fontWeight = FontWeight.Light, lineHeight = (42 * u).sp)
        }
        Column(horizontalAlignment = Alignment.End) {
            Image(painterResource(Codes.icon(w.current.code, w.current.isDay)), null, Modifier.size((26 * u).dp), colorFilter = tint)
            Spacer(Modifier.height((4 * u).dp))
            Text(Codes.text(w.current.code, w.current.isDay), color = ink, fontSize = (12 * u).sp, fontWeight = FontWeight.Medium, maxLines = 1)
            Text("H:${Codes.temp(t.maxC, useF)}°  L:${Codes.temp(t.minC, useF)}°", color = ink, fontSize = (12 * u).sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    } else Column(modifier) {
        Place(name, here, u, ink, tint)
        Text("${Codes.temp(w.current.tempC, useF)}°", color = ink, fontSize = (42 * u).sp, fontWeight = FontWeight.Light, lineHeight = (44 * u).sp)
        Spacer(Modifier.weight(1f))
        Image(painterResource(Codes.icon(w.current.code, w.current.isDay)), null, Modifier.size((20 * u).dp), colorFilter = tint)
        Spacer(Modifier.height((3 * u).dp))
        Text(Codes.text(w.current.code, w.current.isDay), color = ink, fontSize = (12 * u).sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("H:${Codes.temp(t.maxC, useF)}°  L:${Codes.temp(t.minC, useF)}°", color = ink, fontSize = (12 * u).sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun Place(name: String, here: Boolean, u: Float, ink: Color, tint: ColorFilter?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(name, color = ink, fontSize = (14 * u).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (here) {
            Spacer(Modifier.width((3 * u).dp))
            Image(painterResource(R.drawable.ic_pin_filled), null, Modifier.size((10 * u).dp), colorFilter = tint ?: ColorFilter.tint(ink))
        }
    }
}

@Composable
private fun Hours(w: Weather, useF: Boolean, u: Float, ink: Color, dim: Color, tint: ColorFilter?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        w.upcomingHours(6).forEachIndexed { i, h ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (i == 0) "Now" else h.time.hourLabel(), color = dim, fontSize = (11 * u).sp, fontWeight = FontWeight.Medium, maxLines = 1)
                Spacer(Modifier.height((4 * u).dp))
                Image(painterResource(Codes.icon(h.code, h.isDay)), null, Modifier.size((20 * u).dp), colorFilter = tint)
                Spacer(Modifier.height((4 * u).dp))
                Text("${Codes.temp(h.tempC, useF)}°", color = ink, fontSize = (13 * u).sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun Days(w: Weather, useF: Boolean, u: Float, ink: Color, dim: Color, tint: ColorFilter?, modifier: Modifier) {
    val days = w.upcomingDays.take(5)
    if (days.isEmpty()) return
    val lo = days.minOf { it.minC }; val hi = days.maxOf { it.maxC }
    val span = (hi - lo).coerceAtLeast(1.0)
    Column(modifier.padding(top = (6 * u).dp), verticalArrangement = Arrangement.SpaceEvenly) {
        days.forEachIndexed { i, d ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (i == 0) "Today" else d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    color = ink, fontSize = (13 * u).sp, fontWeight = FontWeight.Medium, modifier = Modifier.width((48 * u).dp), maxLines = 1,
                )
                Image(painterResource(Codes.icon(d.code)), null, Modifier.size((20 * u).dp), colorFilter = tint)
                Spacer(Modifier.width((10 * u).dp))
                Text("${Codes.temp(d.minC, useF)}°", color = dim, fontSize = (13 * u).sp, modifier = Modifier.width((32 * u).dp), maxLines = 1)
                // Temperature range bar across the five days, as in iOS.
                BoxWithConstraints(Modifier.weight(1f).height((5 * u).dp).clip(CircleShape).background(dim.copy(alpha = 0.25f))) {
                    val start = ((d.minC - lo) / span).toFloat(); val end = ((d.maxC - lo) / span).toFloat()
                    Box(
                        Modifier.padding(start = maxWidth * start).width(maxWidth * (end - start).coerceAtLeast(0.06f)).fillMaxHeight()
                            .clip(CircleShape).background(ink.copy(alpha = 0.85f)),
                    )
                }
                Text("${Codes.temp(d.maxC, useF)}°", color = ink, fontSize = (13 * u).sp, modifier = Modifier.padding(start = (8 * u).dp).width((30 * u).dp), maxLines = 1)
            }
        }
    }
}
