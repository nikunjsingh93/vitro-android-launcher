package com.vitro.launcher.weather.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume

object Locator {
    fun hasPermission(ctx: Context) =
        ctx.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun locate(ctx: Context): Location? {
        if (!hasPermission(ctx)) return null
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        val providers = lm.getProviders(true)
        val last = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        if (last != null && System.currentTimeMillis() - last.time < 30 * 60_000) return last
        val provider = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull { it in providers } ?: return last
        val fresh = withTimeoutOrNull(12_000) {
            suspendCancellableCoroutine<Location?> { cont ->
                if (Build.VERSION.SDK_INT >= 30) {
                    lm.getCurrentLocation(provider, null, ctx.mainExecutor) { if (cont.isActive) cont.resume(it) }
                } else {
                    val l = LocationListener { loc -> if (cont.isActive) cont.resume(loc) }
                    @Suppress("DEPRECATION")
                    lm.requestSingleUpdate(provider, l, Looper.getMainLooper())
                    cont.invokeOnCancellation { lm.removeUpdates(l) }
                }
            }
        }
        return fresh ?: last
    }

    suspend fun currentPlace(ctx: Context): Place? {
        val loc = locate(ctx) ?: return null
        val (name, region) = withContext(Dispatchers.IO) { reverse(ctx, loc.latitude, loc.longitude) }
        return Place(Place.CURRENT_ID, name, region, loc.latitude, loc.longitude, isCurrent = true)
    }

    private fun reverse(ctx: Context, lat: Double, lon: Double): Pair<String, String> {
        runCatching {
            @Suppress("DEPRECATION")
            val a = Geocoder(ctx, Locale.getDefault()).getFromLocation(lat, lon, 1)?.firstOrNull()
            val name = a?.locality ?: a?.subAdminArea ?: a?.adminArea
            if (a != null && name != null) return name to listOfNotNull(a.adminArea, a.countryName).joinToString(", ")
        }
        runCatching {
            val s = URL("https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=$lat&longitude=$lon&localityLanguage=en").readText()
            val o = JSONObject(s)
            val name = o.optString("city").ifBlank { o.optString("locality") }
            if (name.isNotBlank()) return name to listOf(o.optString("principalSubdivision"), o.optString("countryName"))
                .filter { it.isNotBlank() }.joinToString(", ")
        }
        return "Current location" to ""
    }
}
