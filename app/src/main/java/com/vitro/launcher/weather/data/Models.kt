package com.vitro.launcher.weather.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

data class Place(
    val id: String,
    val name: String,
    val region: String,
    val lat: Double,
    val lon: Double,
    val isCurrent: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("region", region)
        .put("lat", lat).put("lon", lon).put("cur", isCurrent)

    companion object {
        const val CURRENT_ID = "current"
        fun fromJson(o: JSONObject) = Place(
            o.getString("id"), o.getString("name"), o.optString("region"),
            o.getDouble("lat"), o.getDouble("lon"), o.optBoolean("cur"),
        )
        fun listToJson(list: List<Place>) = JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()
        fun listFromJson(s: String?): List<Place> = if (s.isNullOrBlank()) emptyList() else
            JSONArray(s).let { a -> (0 until a.length()).map { fromJson(a.getJSONObject(it)) } }
    }
}

data class CurrentWx(
    val tempC: Double, val feelsC: Double, val code: Int, val isDay: Boolean,
    val humidity: Int, val windKmh: Double, val windDir: Int, val pressureHpa: Double,
)

data class HourPoint(
    val time: LocalDateTime, val tempC: Double, val code: Int, val isDay: Boolean,
    val pop: Int, val precipMm: Double, val uv: Double, val humidity: Int, val windKmh: Double,
    val visibilityM: Double, val dewC: Double,
)

data class DayPoint(
    val date: LocalDate, val maxC: Double, val minC: Double, val code: Int, val pop: Int,
    val sunrise: LocalDateTime?, val sunset: LocalDateTime?, val uvMax: Double, val precipMm: Double,
)

data class Weather(
    val current: CurrentWx,
    val hours: List<HourPoint>,
    val days: List<DayPoint>,
    val utcOffsetSec: Int,
    val aqi: Int?,
    val pm25: Double?,
    val fetchedAt: Long,
    /** Official station whose reading corrected the current temperature (see [Nws]), if any. */
    val station: String? = null,
) {
    /** Shifts the current temperature, feels-like and the current hour by the station correction. */
    fun corrected(deltaC: Double, station: String): Weather {
        val h = now().truncatedTo(ChronoUnit.HOURS)
        return copy(
            current = current.copy(tempC = current.tempC + deltaC, feelsC = current.feelsC + deltaC),
            hours = hours.map { if (it.time == h) it.copy(tempC = it.tempC + deltaC) else it },
            station = station,
        )
    }

    fun now(): LocalDateTime = LocalDateTime.now(ZoneOffset.ofTotalSeconds(utcOffsetSec))
    val today: DayPoint get() = days.firstOrNull { it.date == now().toLocalDate() } ?: days.first()
    val yesterday: DayPoint? get() = days.firstOrNull { it.date == now().toLocalDate().minusDays(1) }
    val upcomingDays: List<DayPoint> get() = days.filter { !it.date.isBefore(now().toLocalDate()) }

    fun upcomingHours(n: Int): List<HourPoint> {
        val h = now().truncatedTo(ChronoUnit.HOURS)
        return hours.filter { !it.time.isBefore(h) }.take(n)
    }
    val nowHour: HourPoint get() = upcomingHours(1).firstOrNull() ?: hours.last()
    val sameHourYesterday: HourPoint?
        get() {
            val t = now().truncatedTo(ChronoUnit.HOURS).minusDays(1)
            return hours.firstOrNull { it.time == t }
        }
}
