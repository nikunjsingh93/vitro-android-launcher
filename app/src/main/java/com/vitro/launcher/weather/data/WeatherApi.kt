package com.vitro.launcher.weather.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalDateTime

/** Thin client for the free, key-less Open-Meteo APIs. All calls block; run them off the main thread. */
object WeatherApi {
    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "SkiesWeather/1.0 (Android)")
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    fun fetchForecast(lat: Double, lon: Double): String = get(
        "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,surface_pressure,wind_speed_10m,wind_direction_10m" +
            "&hourly=temperature_2m,weather_code,precipitation_probability,precipitation,is_day,uv_index,relative_humidity_2m,wind_speed_10m,visibility,dew_point_2m" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,precipitation_probability_max,uv_index_max,precipitation_sum" +
            "&timezone=auto&past_days=1&forecast_days=10"
    )

    /** Hourly 2 m temperature around now, times in UTC (for the station correction, see [Nws]). */
    fun fetchHourlyUtc(lat: Double, lon: Double): String = get(
        "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&hourly=temperature_2m&timezone=GMT&past_days=1&forecast_days=1"
    )

    fun fetchAir(lat: Double, lon: Double): String? = runCatching {
        get("https://air-quality-api.open-meteo.com/v1/air-quality?latitude=$lat&longitude=$lon&current=us_aqi,pm2_5&timezone=auto")
    }.getOrNull()

    fun search(q: String): List<Place> {
        val s = get(
            "https://geocoding-api.open-meteo.com/v1/search?count=15&language=en&format=json&name=" +
                URLEncoder.encode(q, "UTF-8")
        )
        val arr = JSONObject(s).optJSONArray("results") ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val region = listOf(o.optString("admin1"), o.optString("country")).filter { it.isNotBlank() }.joinToString(", ")
            Place("g" + o.optLong("id"), o.getString("name"), region, o.getDouble("latitude"), o.getDouble("longitude"))
        }
    }

    private fun JSONArray.d(i: Int, def: Double = 0.0): Double = optDouble(i, def).let { if (it.isNaN()) def else it }
    private fun JSONArray.n(i: Int, def: Int = 0): Int = optInt(i, def)
    private fun dt(s: String?): LocalDateTime? =
        s?.takeIf { it.isNotBlank() && it != "null" }?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }

    fun parse(forecast: String, air: String?, fetchedAt: Long): Weather {
        val root = JSONObject(forecast)
        val c = root.getJSONObject("current")
        val current = CurrentWx(
            c.optDouble("temperature_2m"), c.optDouble("apparent_temperature"), c.optInt("weather_code"),
            c.optInt("is_day", 1) == 1, c.optInt("relative_humidity_2m"), c.optDouble("wind_speed_10m"),
            c.optInt("wind_direction_10m"), c.optDouble("surface_pressure"),
        )
        val h = root.getJSONObject("hourly")
        val ht = h.getJSONArray("time")
        val hTemp = h.getJSONArray("temperature_2m")
        val hCode = h.getJSONArray("weather_code")
        val hDay = h.getJSONArray("is_day")
        val hPop = h.getJSONArray("precipitation_probability")
        val hPr = h.getJSONArray("precipitation")
        val hUv = h.getJSONArray("uv_index")
        val hHum = h.getJSONArray("relative_humidity_2m")
        val hWind = h.getJSONArray("wind_speed_10m")
        val hVis = h.getJSONArray("visibility")
        val hDew = h.getJSONArray("dew_point_2m")
        val hours = (0 until ht.length()).map { i ->
            HourPoint(
                LocalDateTime.parse(ht.getString(i)), hTemp.d(i), hCode.n(i), hDay.n(i, 1) == 1,
                hPop.n(i), hPr.d(i), hUv.d(i), hHum.n(i), hWind.d(i), hVis.d(i, 10000.0), hDew.d(i),
            )
        }
        val d = root.getJSONObject("daily")
        val dTime = d.getJSONArray("time")
        val dMax = d.getJSONArray("temperature_2m_max")
        val dMin = d.getJSONArray("temperature_2m_min")
        val dCode = d.getJSONArray("weather_code")
        val dPop = d.getJSONArray("precipitation_probability_max")
        val dRise = d.getJSONArray("sunrise")
        val dSet = d.getJSONArray("sunset")
        val dUv = d.getJSONArray("uv_index_max")
        val dPr = d.getJSONArray("precipitation_sum")
        val days = (0 until dTime.length()).map { i ->
            DayPoint(
                LocalDate.parse(dTime.getString(i)), dMax.d(i), dMin.d(i), dCode.n(i), dPop.n(i),
                dt(dRise.optString(i)), dt(dSet.optString(i)), dUv.d(i), dPr.d(i),
            )
        }
        var aqi: Int? = null
        var pm: Double? = null
        if (air != null) runCatching {
            val ac = JSONObject(air).getJSONObject("current")
            if (!ac.isNull("us_aqi")) aqi = ac.getInt("us_aqi")
            if (!ac.isNull("pm2_5")) pm = ac.getDouble("pm2_5")
        }
        return Weather(current, hours, days, root.optInt("utc_offset_seconds"), aqi, pm, fetchedAt)
    }
}
