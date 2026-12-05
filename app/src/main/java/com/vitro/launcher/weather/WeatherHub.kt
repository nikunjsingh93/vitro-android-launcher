package com.vitro.launcher.weather

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vitro.launcher.weather.data.Locator
import com.vitro.launcher.weather.data.Place
import com.vitro.launcher.weather.data.Store
import com.vitro.launcher.weather.data.Units
import com.vitro.launcher.weather.data.Weather
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Weather for the launcher's widgets: the first place in the Weather app's list (the current
 * location when allowed) and its cached forecast. The Weather screen ([ui.WeatherActivity]) and
 * the widgets share [Store]; widgets refresh it when it is older than [STALE_MS].
 */
object WeatherHub {
    data class Snapshot(val place: Place, val weather: Weather?, val units: Units)

    /** Null until a place exists (location allowed, or one added in the Weather screen). */
    var snapshot by mutableStateOf<Snapshot?>(null)
        private set

    private const val STALE_MS = 30 * 60_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var loading = false

    /** Re-reads the cache (after the Weather screen changed places, units or data). */
    fun reload(ctx: Context) {
        val store = Store(ctx)
        val p = store.places().firstOrNull()
        snapshot = p?.let { Snapshot(it, store.cached(it), store.units) }
    }

    /** Loads the cache, then fetches fresh data in the background if it is old or missing. */
    fun refreshIfStale(ctx: Context) {
        val app = ctx.applicationContext
        reload(app)
        val s = snapshot
        val fresh = s?.weather != null && System.currentTimeMillis() - s.weather.fetchedAt < STALE_MS
        if (fresh || loading) return
        if (s == null && !Locator.hasPermission(app)) return
        loading = true
        scope.launch {
            runCatching {
                val store = Store(app)
                if (Locator.hasPermission(app)) Locator.currentPlace(app)?.let { cur ->
                    store.savePlaces(listOf(cur) + store.places().filterNot { it.isCurrent })
                }
                store.places().firstOrNull()?.let { p -> withContext(Dispatchers.IO) { store.load(p) } }
            }
            loading = false
            reload(app)
        }
    }
}
