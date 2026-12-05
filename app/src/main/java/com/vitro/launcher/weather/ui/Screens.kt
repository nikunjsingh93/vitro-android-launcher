package com.vitro.launcher.weather.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import com.vitro.launcher.weather.data.DistUnit
import com.vitro.launcher.weather.data.PrecipUnit
import com.vitro.launcher.weather.data.PressureUnit
import com.vitro.launcher.weather.data.WindUnit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vitro.launcher.R
import com.vitro.launcher.weather.data.Codes
import com.vitro.launcher.weather.data.Place
import com.vitro.launcher.weather.data.WeatherApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val screenBg = Brush.verticalGradient(listOf(Color(0xFF1E3E6E), Color(0xFF2F5C96)))

@Composable
private fun TopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = White) }
        Text(title, color = White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 4.dp))
        actions()
    }
}

@Composable
fun LocationsScreen(vm: WeatherViewModel, onBack: () -> Unit, onAdd: () -> Unit, onSettings: () -> Unit, onOpen: (Int) -> Unit) {
    Column(Modifier.fillMaxSize().background(screenBg)) {
        TopBar("Manage locations", onBack) {
            IconButton(onClick = onAdd) { Icon(Icons.Filled.Add, "Add", tint = White) }
            IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "Settings", tint = White) }
        }
        LazyColumn(
            Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(vm.places, key = { _, p -> p.id }) { i, p ->
                val w = vm.weather[p.id]
                val pal = if (w != null) paletteFor(Codes.sky(w)) else paletteFor(com.vitro.launcher.weather.data.Sky.ClearDay)
                Row(
                    Modifier.widthIn(max = 640.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
                        .background(Brush.horizontalGradient(listOf(pal.top, pal.bottom)))
                        .clickable { onOpen(i) }.padding(start = 20.dp, end = 8.dp, top = 16.dp, bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (p.isCurrent) {
                                Image(painterResource(R.drawable.ic_pin), null, Modifier.size(16.dp), colorFilter = ColorFilter.tint(White))
                                Spacer(Modifier.width(4.dp))
                            }
                            Text(p.name, color = White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        Text(p.region, color = Dim, fontSize = 13.sp, maxLines = 1)
                        if (w != null) Text(
                            "${Codes.text(w.current.code, w.current.isDay)}  ↑${Codes.temp(w.today.maxC, vm.useF)}° ↓${Codes.temp(w.today.minC, vm.useF)}°",
                            color = Dim, fontSize = 13.sp,
                        )
                    }
                    if (w != null) {
                        Image(painterResource(Codes.icon(w.current.code, w.current.isDay)), null, Modifier.size(40.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("${Codes.temp(w.current.tempC, vm.useF)}°", color = White, fontSize = 32.sp, fontWeight = FontWeight.Light)
                    }
                    Column {
                        if (i > 0) IconButton(onClick = { vm.moveToTop(p.id) }, Modifier.size(36.dp)) {
                            Icon(Icons.Filled.KeyboardArrowUp, "Make main location", tint = Dim)
                        }
                        if (!p.isCurrent) IconButton(onClick = { vm.removePlace(p.id) }, Modifier.size(36.dp)) {
                            Icon(Icons.Filled.Delete, "Remove", tint = Dim)
                        }
                    }
                }
            }
            item {
                Text(
                    "The first location is shown on home screen widgets.", color = Dim, fontSize = 12.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
fun SettingsScreen(vm: WeatherViewModel, onBack: () -> Unit) {
    val u = vm.units
    Column(Modifier.fillMaxSize().background(screenBg)) {
        TopBar("Settings", onBack)
        LazyColumn(
            Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SectionLabel("Units") }
            item {
                SettingCard {
                    Choice("Temperature", listOf("°C" to false, "°F" to true), u.useF) { vm.updateUnits(u.copy(useF = it)) }
                    Divider()
                    Choice("Wind speed", WindUnit.entries.map { it.label to it }, u.wind) { vm.updateUnits(u.copy(wind = it)) }
                    Divider()
                    Choice("Pressure", PressureUnit.entries.map { it.label to it }, u.pressure) { vm.updateUnits(u.copy(pressure = it)) }
                    Divider()
                    Choice("Precipitation", PrecipUnit.entries.map { it.label to it }, u.precip) { vm.updateUnits(u.copy(precip = it)) }
                    Divider()
                    Choice("Visibility", DistUnit.entries.map { it.label to it }, u.dist) { vm.updateUnits(u.copy(dist = it)) }
                }
            }
            item { SectionLabel("About") }
            item {
                SettingCard {
                    Text("Weather data", color = White, fontSize = 16.sp)
                    Text("Forecasts, air quality and city search by Open-Meteo.com (CC BY 4.0).", color = Dim, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) =
    Text(text, color = Dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(start = 8.dp, top = 8.dp))

@Composable
private fun SettingCard(content: @Composable () -> Unit) {
    Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Color.White.copy(alpha = 0.1f)).padding(horizontal = 18.dp, vertical = 14.dp),
    ) { content() }
}

@Composable
private fun Divider() = Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp).background(Color.White.copy(alpha = 0.12f)))

@Composable
private fun <T> Choice(title: String, options: List<Pair<String, T>>, selected: T, onSelect: (T) -> Unit) {
    Column {
        Text(title, color = White, fontSize = 16.sp)
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.1f)).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            options.forEach { (label, value) ->
                val on = value == selected
                Text(
                    label, color = if (on) Color(0xFF1E3E6E) else White, fontSize = 14.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.clip(RoundedCornerShape(18.dp))
                        .background(if (on) Color.White else Color.Transparent)
                        .clickable { onSelect(value) }.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
fun SearchScreen(onBack: () -> Unit, onPick: (Place) -> Unit) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) {
        if (query.trim().length < 2) { results = emptyList(); return@LaunchedEffect }
        delay(300)
        loading = true
        val r = runCatching { withContext(Dispatchers.IO) { WeatherApi.search(query.trim()) } }
        failed = r.isFailure
        results = r.getOrDefault(emptyList())
        loading = false
    }
    Column(Modifier.fillMaxSize().background(screenBg).imePadding()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = White) }
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(26.dp)).background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, null, tint = Dim, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Search", color = Dim, fontSize = 17.sp)
                    BasicTextField(
                        query, { query = it }, singleLine = true,
                        textStyle = TextStyle(color = White, fontSize = 17.sp), cursorBrush = SolidColor(White),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                if (query.isNotEmpty()) Icon(Icons.Filled.Close, "Clear", tint = Dim, modifier = Modifier.size(22.dp).clickable { query = "" })
            }
            Spacer(Modifier.width(8.dp))
        }
        if (loading) CircularProgressIndicator(color = White, modifier = Modifier.align(Alignment.CenterHorizontally).padding(20.dp))
        if (failed) Text("Couldn't search. Check your connection.", color = Dim, modifier = Modifier.padding(24.dp))
        LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(), contentPadding = PaddingValues(horizontal = 12.dp)) {
            itemsIndexed(results) { _, p ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onPick(p) }.padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Text(p.name, color = White, fontSize = 18.sp)
                    if (p.region.isNotBlank()) Text(p.region, color = Dim, fontSize = 13.sp)
                }
            }
        }
    }
}
