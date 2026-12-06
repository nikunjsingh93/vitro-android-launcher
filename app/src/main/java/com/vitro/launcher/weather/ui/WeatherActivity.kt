package com.vitro.launcher.weather.ui

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vitro.launcher.R
import com.vitro.launcher.weather.data.Locator
import kotlinx.coroutines.launch

enum class Screen { Main, Locations, Search, Settings }

class WeatherActivity : ComponentActivity() {
    private val vm: WeatherViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF3E83DE))) { App(vm) }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.onResume()
    }

    override fun onStop() {
        super.onStop()
        vm.syncWidgets()
    }
}

@Composable
fun App(vm: WeatherViewModel) {
    var screen by remember { mutableStateOf(Screen.Main) }
    var page by remember { mutableIntStateOf(0) }
    val ctx = androidx.compose.ui.platform.LocalContext.current

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.onLocationGranted() else if (vm.places.isEmpty()) screen = Screen.Search
    }
    LaunchedEffect(Unit) {
        if (!vm.askedLocation && !Locator.hasPermission(ctx)) {
            vm.askedLocation = true
            permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
    }

    BackHandler(screen != Screen.Main) { screen = if (screen == Screen.Settings) Screen.Locations else Screen.Main }

    when (screen) {
        Screen.Main -> MainScreen(vm, page, onPage = { page = it },
            onLocations = { screen = Screen.Locations }, onSearch = { screen = Screen.Search },
            onUseLocation = { permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION) })
        Screen.Settings -> SettingsScreen(vm, onBack = { screen = Screen.Locations })
        Screen.Locations -> LocationsScreen(vm, onBack = { screen = Screen.Main }, onAdd = { screen = Screen.Search }, onSettings = { screen = Screen.Settings },
            onOpen = { page = it; screen = Screen.Main })
        Screen.Search -> SearchScreen(onBack = { screen = Screen.Main }, onPick = { p ->
            page = vm.addPlace(p); screen = Screen.Main
        })
    }
}

@Composable
fun MainScreen(
    vm: WeatherViewModel, startPage: Int, onPage: (Int) -> Unit,
    onLocations: () -> Unit, onSearch: () -> Unit, onUseLocation: () -> Unit,
) {
    val places = vm.places
    if (places.isEmpty()) {
        EmptyState(vm.locating, onSearch, onUseLocation)
        return
    }
    val pager = rememberPagerState(initialPage = startPage.coerceIn(0, places.lastIndex)) { places.size }
    LaunchedEffect(pager.currentPage) { onPage(pager.currentPage) }
    LaunchedEffect(startPage, places.size) {
        if (startPage in places.indices && startPage != pager.currentPage) pager.scrollToPage(startPage)
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF3B7FDB))) {
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { places[it].id }) { i ->
            val p = places[i]
            WeatherPage(p, vm.weather[p.id], vm.units, vm.refreshing) { vm.refreshAll() }
        }
        // bottom bar
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x33000000))))
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onLocations) {
                Image(painterResource(R.drawable.ic_locations), "Locations", Modifier.size(26.dp), colorFilter = ColorFilter.tint(White))
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                places.forEachIndexed { i, p ->
                    val a = if (i == pager.currentPage) 1f else 0.45f
                    if (p.isCurrent) Image(painterResource(R.drawable.ic_pin_filled), null, Modifier.padding(horizontal = 3.dp).size(11.dp),
                        colorFilter = ColorFilter.tint(Color.White.copy(alpha = a)))
                    else Box(Modifier.padding(horizontal = 4.dp).size(7.dp).clip(CircleShape).background(Color.White.copy(alpha = a)))
                }
            }
            IconButton(onClick = onSearch) {
                androidx.compose.material3.Icon(Icons.Filled.Search, "Search", tint = White, modifier = Modifier.size(28.dp))
            }
        }
        vm.error?.let { msg ->
            LaunchedEffect(msg) { kotlinx.coroutines.delay(3500); vm.error = null }
            Text(msg, color = White, fontSize = 13.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 90.dp)
                .clip(RoundedCornerShape(20.dp)).background(Color(0xCC222222)).padding(horizontal = 16.dp, vertical = 10.dp))
        }
    }
}

@Composable
private fun EmptyState(locating: Boolean, onSearch: () -> Unit, onUseLocation: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF3B7FDB), Color(0xFF7DB5EE)))), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            Image(painterResource(R.drawable.ic_wx_partly_day), null, Modifier.size(120.dp))
            Spacer(Modifier.height(20.dp))
            Text("Weather", color = White, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(if (locating) "Finding your location..." else "Add a location to see the forecast", color = Dim, fontSize = 16.sp)
            Spacer(Modifier.height(28.dp))
            Pill("Use current location", onUseLocation)
            Spacer(Modifier.height(12.dp))
            Pill("Search for a city", onSearch)
        }
    }
}

@Composable
fun Pill(text: String, onClick: () -> Unit) {
    Text(
        text, color = White, fontSize = 16.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(26.dp)).background(Color.White.copy(alpha = 0.2f))
            .clickable(onClick = onClick).padding(horizontal = 28.dp, vertical = 14.dp),
    )
}
