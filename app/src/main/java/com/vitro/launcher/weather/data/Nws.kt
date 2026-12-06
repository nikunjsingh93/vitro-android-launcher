package com.vitro.launcher.weather.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Corrects Open-Meteo's current temperature with a nearby official US weather station
 * (api.weather.gov: free, no key, US only).
 *
 * The station reading is not copied: the model is asked for its own temperature at the station
 * at the time of the reading, and that difference (the model's error right now) is added to the
 * model value for the place. The place keeps its own geography (hills, coast) from the model and
 * gets the real thermometer's correction. Anything doubtful means no correction: no station within
 * [MAX_KM], a large elevation difference, a reading older than [MAX_AGE_MIN] or flagged bad.
 */
object Nws {
    private const val UA = "VitroLauncher (github.com/nikunjsingh93/vitro-android-launcher)"
    const val MAX_KM = 25.0
    const val MAX_ELEV_DIFF_M = 150.0
    const val MAX_AGE_MIN = 90L
    const val MAX_DELTA_C = 3.0

    data class Station(val id: String, val lat: Double, val lon: Double, val elevM: Double?)
    data class Correction(val deltaC: Double, val station: String)

    /** Body, or null for 404 (outside NWS coverage). Throws on other failures. Blocking. */
    private fun get(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept", "application/geo+json")
        try {
            if (c.responseCode == 404) return null
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    fun km(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = Math::toRadians
        val a = sin(r(lat2 - lat1) / 2).let { it * it } +
            cos(r(lat1)) * cos(r(lat2)) * sin(r(lon2 - lon1) / 2).let { it * it }
        return 6371 * 2 * asin(sqrt(a))
    }

    /** Up to three stations within [MAX_KM], nearest first. Empty outside the US. */
    fun stations(lat: Double, lon: Double): List<Station> {
        val pts = get(String.format(Locale.US, "https://api.weather.gov/points/%.4f,%.4f", lat, lon)) ?: return emptyList()
        val url = JSONObject(pts).getJSONObject("properties").optString("observationStations")
        if (url.isBlank()) return emptyList()
        val fs = JSONObject(get(url) ?: return emptyList()).optJSONArray("features") ?: return emptyList()
        return (0 until fs.length()).mapNotNull { i ->
            val f = fs.getJSONObject(i)
            val c = f.optJSONObject("geometry")?.optJSONArray("coordinates") ?: return@mapNotNull null
            val pr = f.getJSONObject("properties")
            val el = pr.optJSONObject("elevation")?.takeUnless { it.isNull("value") }?.getDouble("value")
            Station(pr.getString("stationIdentifier"), c.getDouble(1), c.getDouble(0), el)
        }.map { it to km(lat, lon, it.lat, it.lon) }
            .filter { it.second <= MAX_KM }.sortedBy { it.second }.take(3).map { it.first }
    }

    fun encode(list: List<Station>): String = JSONArray().apply {
        list.forEach { put(JSONObject().put("id", it.id).put("lat", it.lat).put("lon", it.lon).put("el", it.elevM ?: JSONObject.NULL)) }
    }.toString()

    fun decode(s: String): List<Station> = JSONArray(s).let { a ->
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Station(o.getString("id"), o.getDouble("lat"), o.getDouble("lon"), if (o.isNull("el")) null else o.getDouble("el"))
        }
    }

    private class Obs(val tempC: Double, val at: Instant)

    private fun latest(id: String): Obs? {
        val p = JSONObject(get("https://api.weather.gov/stations/$id/observations/latest") ?: return null).getJSONObject("properties")
        val t = p.optJSONObject("temperature") ?: return null
        if (t.isNull("value") || t.optString("qualityControl") == "X") return null
        val at = OffsetDateTime.parse(p.getString("timestamp")).toInstant()
        if (Duration.between(at, Instant.now()).toMinutes() > MAX_AGE_MIN) return null
        return Obs(t.getDouble("value"), at)
    }

    /** The model's temperature at the station at [at], interpolated between its hourly values. */
    private fun modelAt(s: Station, at: Instant): Double? {
        val h = JSONObject(WeatherApi.fetchHourlyUtc(s.lat, s.lon)).getJSONObject("hourly")
        val time = h.getJSONArray("time"); val temp = h.getJSONArray("temperature_2m")
        val ts = (0 until time.length()).map { LocalDateTime.parse(time.getString(it)).toInstant(ZoneOffset.UTC) }
        val i = ts.indexOfLast { !it.isAfter(at) }
        if (i < 0 || i + 1 >= ts.size || temp.isNull(i) || temp.isNull(i + 1)) return null
        val f = Duration.between(ts[i], at).seconds / 3600.0
        return temp.getDouble(i) * (1 - f) + temp.getDouble(i + 1) * f
    }

    /** Correction for a place at [placeElevM] from the first usable station, or null. Blocking. */
    fun correction(stations: List<Station>, placeElevM: Double?): Correction? {
        for (s in stations) {
            if (placeElevM != null && s.elevM != null && kotlin.math.abs(placeElevM - s.elevM) > MAX_ELEV_DIFF_M) continue
            val obs = runCatching { latest(s.id) }.getOrNull() ?: continue
            val model = runCatching { modelAt(s, obs.at) }.getOrNull() ?: continue
            return Correction((obs.tempC - model).coerceIn(-MAX_DELTA_C, MAX_DELTA_C), s.id)
        }
        return null
    }
}
