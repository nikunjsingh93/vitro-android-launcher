package com.vitro.launcher.weather.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vitro.launcher.weather.data.Locator
import com.vitro.launcher.weather.data.Place
import com.vitro.launcher.weather.data.Store
import com.vitro.launcher.weather.data.Units
import com.vitro.launcher.weather.data.Weather
import com.vitro.launcher.weather.WeatherHub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class WeatherViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)

    var places by mutableStateOf(store.places())
        private set
    val weather = mutableStateMapOf<String, Weather>()
    var refreshing by mutableStateOf(false)
        private set
    var locating by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    var units by mutableStateOf(store.units)
        private set
    val useF: Boolean get() = units.useF

    fun updateUnits(u: Units) {
        units = u
        store.units = u
        WeatherHub.reload(getApplication())
    }

    /** Pushes the latest cached data to home screen widgets. */
    fun syncWidgets() = WeatherHub.reload(getApplication())
    var askedLocation: Boolean
        get() = store.askedLocation
        set(v) { store.askedLocation = v }

    init {
        places.forEach { p -> store.cached(p)?.let { weather[p.id] = it } }
        refreshAll()
    }

    /**
     * Called each time the screen comes back (it lives in its own task, so reopening it from the
     * widget or app list resumes this same instance). Picks up places and data the widget fetched
     * meanwhile, then refreshes if anything is older than [RESUME_STALE_MS].
     */
    fun onResume() {
        places = store.places()
        places.forEach { p ->
            store.cached(p)?.let { c -> if (c.fetchedAt > (weather[p.id]?.fetchedAt ?: 0)) weather[p.id] = c }
        }
        val oldest = places.minOfOrNull { weather[it.id]?.fetchedAt ?: 0L } ?: return
        if (System.currentTimeMillis() - oldest > RESUME_STALE_MS) refreshAll()
    }

    fun refreshAll() {
        if (refreshing) return
        refreshing = true
        viewModelScope.launch {
            if (Locator.hasPermission(getApplication())) updateCurrentLocation()
            val list = places
            withContext(Dispatchers.IO) {
                list.map { p -> async { p to runCatching { store.load(p) } } }.awaitAll()
            }.forEach { (p, r) ->
                r.onSuccess { weather[p.id] = it }.onFailure { error = "Couldn't update weather. Check your connection." }
            }
            refreshing = false
            WeatherHub.reload(getApplication())
        }
    }

    private suspend fun updateCurrentLocation() {
        locating = true
        val cur = runCatching { Locator.currentPlace(getApplication()) }.getOrNull()
        locating = false
        if (cur != null) {
            val rest = places.filterNot { it.isCurrent }
            updatePlaces(listOf(cur) + rest)
        }
    }

    fun onLocationGranted() {
        viewModelScope.launch {
            updateCurrentLocation()
            places.firstOrNull { it.isCurrent }?.let { load(it) }
        }
    }

    private fun load(p: Place) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { store.load(p) } }
                .onSuccess { weather[p.id] = it; WeatherHub.reload(getApplication()) }
                .onFailure { error = "Couldn't load weather for ${p.name}." }
        }
    }

    /** Adds a place (or returns the index of an existing one) and loads it. */
    fun addPlace(p: Place): Int {
        val existing = places.indexOfFirst { it.id == p.id || (Math.abs(it.lat - p.lat) < 0.01 && Math.abs(it.lon - p.lon) < 0.01) }
        if (existing >= 0) return existing
        updatePlaces(places + p)
        load(p)
        return places.lastIndex
    }

    fun removePlace(id: String) {
        updatePlaces(places.filterNot { it.id == id })
        weather.remove(id)
        store.forget(id)
        WeatherHub.reload(getApplication())
    }

    fun moveToTop(id: String) {
        val p = places.firstOrNull { it.id == id } ?: return
        updatePlaces(listOf(p) + places.filterNot { it.id == id })
        WeatherHub.reload(getApplication())
    }


    private fun updatePlaces(list: List<Place>) {
        places = list
        store.savePlaces(list)
    }

    private companion object { const val RESUME_STALE_MS = 10 * 60_000L }
}
