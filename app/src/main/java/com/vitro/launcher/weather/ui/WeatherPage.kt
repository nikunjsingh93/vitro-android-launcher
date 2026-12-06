package com.vitro.launcher.weather.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vitro.launcher.R
import com.vitro.launcher.weather.data.Codes
import com.vitro.launcher.weather.data.Place
import com.vitro.launcher.weather.data.Weather
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateFmt = DateTimeFormatter.ofPattern("EEE, h:mm a", Locale.US)

private fun LazyListState.scrollPx(headerPx: Float): Float =
    if (firstVisibleItemIndex == 0) firstVisibleItemScrollOffset.toFloat() else headerPx * 2

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeatherPage(place: Place, w: Weather?, units: com.vitro.launcher.weather.data.Units, refreshing: Boolean, onRefresh: () -> Unit) {
    val useF = units.useF
    if (w == null) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF3B7FDB), Color(0xFF7DB5EE)))), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(place.name, color = White, fontSize = 26.sp)
                Spacer(Modifier.height(16.dp))
                CircularProgressIndicator(color = White)
            }
        }
        return
    }
    val sky = Codes.sky(w)
    val pal = paletteFor(sky)
    val list = rememberLazyListState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val headerH = maxHeight * 0.5f
        val headerPx = with(LocalDensity.current) { headerH.toPx() }
        val scroll by remember { derivedStateOf { list.scrollPx(headerPx) } }
        SkyScene(sky, scroll)

        PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                contentPadding = PaddingValues(bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { Header(w, useF, headerH) }
                val card = Modifier.widthIn(max = 640.dp).padding(horizontal = 14.dp)
                item { Box(card) { InsightsCard(w, pal) } }
                item { Box(card) { HourlyCard(w, pal, useF) } }
                item { Box(card) { PrecipCard(w, pal, units) } }
                item { Box(card) { DailyCard(w, pal, useF) } }
                item { Box(card) { ActivityCard(w, pal) } }
                item { Box(card) { AqiCard(w, pal) } }
                item { Box(card) { TileRow { m -> UvTile(w, pal, m); HumidityTile(w, pal, m) } } }
                item { Box(card) { TileRow { m -> WindTile(w, pal, units, m); DewTile(w, pal, useF, m) } } }
                item { Box(card) { TileRow { m -> PressureTile(w, pal, units, m); VisibilityTile(w, pal, units, m) } } }
                item { Box(card) { SunCard(w, pal) } }
                item {
                    androidx.compose.foundation.layout.Column {
                        Text("Weather data by Open-Meteo.com", color = Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                        w.station?.let { Text("Current temperature corrected with NWS station $it", color = Dim, fontSize = 12.sp) }
                    }
                }
            }
        }

        // Pinned title bar: city name stays visible, bar tints in as the header scrolls away.
        val tint = (scroll / (headerPx * 0.6f)).coerceIn(0f, 1f)
        Row(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(pal.top.copy(alpha = tint), pal.top.copy(alpha = tint))))
                .statusBarsPadding()
                .padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (place.isCurrent) {
                Image(painterResource(R.drawable.ic_pin), null, Modifier.size(20.dp), colorFilter = ColorFilter.tint(White))
                Spacer(Modifier.size(6.dp))
            }
            Text(place.name, color = White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (tint > 0.6f) {
                Spacer(Modifier.weight(1f))
                Text("${Codes.temp(w.current.tempC, useF)}°", color = White, fontSize = 20.sp)
            }
        }
    }
}

@Composable
private fun Header(w: Weather, useF: Boolean, height: androidx.compose.ui.unit.Dp) {
    Box(Modifier.fillMaxWidth().height(height)) {
        Column(
            Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(start = 28.dp, top = 60.dp),
        ) {
            Text(
                "${Codes.temp(w.current.tempC, useF)}°", color = White, fontSize = 92.sp,
                fontWeight = FontWeight.Light, lineHeight = 96.sp,
            )
            Text(Codes.text(w.current.code, w.current.isDay), color = White, fontSize = 24.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(18.dp))
            Text(
                "↑ ${Codes.temp(w.today.maxC, useF)}° / ↓ ${Codes.temp(w.today.minC, useF)}°",
                color = White, fontSize = 16.sp,
            )
            Text("Feels like ${Codes.temp(w.current.feelsC, useF)}°", color = White, fontSize = 16.sp)
            Text(w.now().format(dateFmt), color = White, fontSize = 16.sp)
        }
    }
}
