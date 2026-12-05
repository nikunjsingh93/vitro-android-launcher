package com.vitro.launcher.weather.data

import com.vitro.launcher.R
import java.time.Duration
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.roundToInt

enum class Sky { ClearDay, CloudyDay, RainDay, RainNight, ClearNight, CloudyNight, Golden, Snow, Storm }

object Codes {
    fun text(code: Int, isDay: Boolean = true): String = when (code) {
        0 -> if (isDay) "Sunny" else "Clear"
        1 -> if (isDay) "Mostly sunny" else "Mostly clear"
        2 -> "Partly cloudy"
        3 -> "Cloudy"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        56, 57 -> "Freezing drizzle"
        61 -> "Light rain"
        63 -> "Rain"
        65 -> "Heavy rain"
        66, 67 -> "Freezing rain"
        71 -> "Light snow"
        73 -> "Snow"
        75 -> "Heavy snow"
        77 -> "Snow grains"
        80 -> "Showers in the vicinity"
        81 -> "Showers"
        82 -> "Heavy showers"
        85, 86 -> "Snow showers"
        95 -> "Thunderstorms"
        96, 99 -> "Thunderstorms with hail"
        else -> "-"
    }

    fun icon(code: Int, isDay: Boolean = true): Int = when (code) {
        0 -> if (isDay) R.drawable.ic_wx_sun else R.drawable.ic_wx_moon
        1, 2 -> if (isDay) R.drawable.ic_wx_partly_day else R.drawable.ic_wx_partly_night
        3 -> R.drawable.ic_wx_cloudy
        45, 48 -> R.drawable.ic_wx_fog
        51, 53, 55 -> R.drawable.ic_wx_drizzle
        56, 57, 66, 67 -> R.drawable.ic_wx_sleet
        61, 63 -> R.drawable.ic_wx_rain
        65, 82 -> R.drawable.ic_wx_heavy_rain
        80, 81 -> if (isDay) R.drawable.ic_wx_showers_day else R.drawable.ic_wx_rain
        71, 73, 75, 77, 85, 86 -> R.drawable.ic_wx_snow
        95, 96, 99 -> R.drawable.ic_wx_thunder
        else -> R.drawable.ic_wx_cloudy
    }

    fun isRain(code: Int) = code in 51..67 || code in 80..82 || code >= 95
    fun isSnow(code: Int) = code in 71..77 || code in 85..86

    fun sky(w: Weather): Sky {
        val c = w.current.code
        val now = w.now()
        val t = w.today
        val golden = listOfNotNull(t.sunrise, t.sunset).any { s -> abs(Duration.between(s, now).toMinutes()) <= 50 }
        return when {
            c >= 95 -> Sky.Storm
            isSnow(c) -> Sky.Snow
            isRain(c) -> if (w.current.isDay) Sky.RainDay else Sky.RainNight
            c in 45..48 -> if (w.current.isDay) Sky.CloudyDay else Sky.CloudyNight
            golden && c <= 2 -> Sky.Golden
            !w.current.isDay -> if (c >= 3) Sky.CloudyNight else Sky.ClearNight
            c >= 3 -> Sky.CloudyDay
            else -> Sky.ClearDay
        }
    }

    /** "low 80s" style phrasing. */
    fun range(t: Int): String {
        val decade = Math.floorDiv(t, 10) * 10
        val part = when (Math.floorMod(t, 10)) { in 0..3 -> "low"; in 4..6 -> "mid"; else -> "upper" }
        return if (decade < 0) "around $t°" else "in the $part ${decade}s"
    }

    fun summary(w: Weather, useF: Boolean): String {
        val t = w.today
        val hi = temp(t.maxC, useF)
        val lo = temp(t.minC, useF)
        val upcoming = w.upcomingHours(12)
        val windy = upcoming.any { it.windKmh >= 35 }
        val cond = when {
            t.code >= 95 -> "Strong thunderstorms"
            isSnow(t.code) -> "Snow"
            isRain(t.code) && t.pop >= 60 -> if (t.code in 80..82) "Showers" else "Cloudy with rain"
            isRain(t.code) -> "Chance of showers"
            t.code == 3 -> "Cloudy"
            t.code == 2 -> "Times of sun and clouds"
            t.code in 45..48 -> "Foggy"
            else -> if (w.current.isDay) "Sunny" else "Clear"
        }
        val lead = if (windy) "Windy with ${cond.lowercase()}" else cond
        return if (w.now().hour >= 17) "$lead. Lows overnight ${range(lo)}."
        else "$lead. Highs ${range(hi)} and lows ${range(lo)}."
    }

    fun temp(c: Double, useF: Boolean): Int = (if (useF) c * 9 / 5 + 32 else c).roundToInt()

    fun windDir(deg: Int): String =
        listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[Math.floorMod(((deg + 22.5) / 45).toInt(), 8)]

    fun aqiLabel(a: Int) = when {
        a <= 50 -> "Good"
        a <= 100 -> "Moderate"
        a <= 150 -> "Unhealthy for sensitive groups"
        a <= 200 -> "Unhealthy"
        a <= 300 -> "Very unhealthy"
        else -> "Hazardous"
    }

    fun uvLabel(u: Double) = when {
        u < 3 -> "Low"; u < 6 -> "Moderate"; u < 8 -> "High"; u < 11 -> "Very high"; else -> "Extreme"
    }

    /** Next sunrise (first = true) or sunset (first = false). */
    fun nextSunEvent(w: Weather): Pair<Boolean, LocalDateTime>? {
        val now = w.now()
        return w.days.flatMap { listOfNotNull(it.sunrise?.let { s -> true to s }, it.sunset?.let { s -> false to s }) }
            .filter { it.second.isAfter(now) }.minByOrNull { it.second }
    }
}
