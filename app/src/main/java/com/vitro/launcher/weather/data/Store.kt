package com.vitro.launcher.weather.data

import android.content.Context
import java.util.Locale

class Store(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("skies", Context.MODE_PRIVATE)

    fun places(): List<Place> = Place.listFromJson(p.getString("places", null))
    fun savePlaces(list: List<Place>) = p.edit().putString("places", Place.listToJson(list)).apply()

    private val imperial = Locale.getDefault().country in setOf("US", "LR", "MM", "BS", "BZ", "KY", "PW")

    var useF: Boolean
        get() = p.getBoolean("useF", imperial)
        set(v) = p.edit().putBoolean("useF", v).apply()

    var units: Units
        get() = Units(
            useF,
            enumOr(p.getString("wind", null), if (imperial) WindUnit.MPH else WindUnit.KMH),
            enumOr(p.getString("pressure", null), if (imperial) PressureUnit.INHG else PressureUnit.HPA),
            enumOr(p.getString("precip", null), if (imperial) PrecipUnit.IN else PrecipUnit.MM),
            enumOr(p.getString("dist", null), if (imperial) DistUnit.MI else DistUnit.KM),
        )
        set(u) {
            p.edit().putBoolean("useF", u.useF).putString("wind", u.wind.name).putString("pressure", u.pressure.name)
                .putString("precip", u.precip.name).putString("dist", u.dist.name).apply()
        }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, def: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: def

    var askedLocation: Boolean
        get() = p.getBoolean("askedLoc", false)
        set(v) = p.edit().putBoolean("askedLoc", v).apply()

    fun cached(place: Place): Weather? {
        val f = p.getString("f_" + place.id, null) ?: return null
        return runCatching {
            WeatherApi.parse(f, p.getString("a_" + place.id, null), p.getLong("t_" + place.id, 0))
        }.getOrNull()
    }

    /** Fetches fresh data, caches the raw responses and returns the parsed result. Blocking. */
    fun load(place: Place): Weather {
        val f = WeatherApi.fetchForecast(place.lat, place.lon)
        val a = WeatherApi.fetchAir(place.lat, place.lon)
        val now = System.currentTimeMillis()
        p.edit().putString("f_" + place.id, f).putString("a_" + place.id, a).putLong("t_" + place.id, now).commit()
        return WeatherApi.parse(f, a, now)
    }

    fun forget(id: String) = p.edit().remove("f_$id").remove("a_$id").remove("t_$id").apply()
}
