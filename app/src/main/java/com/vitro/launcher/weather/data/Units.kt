package com.vitro.launcher.weather.data

import kotlin.math.roundToInt

enum class WindUnit(val label: String) {
    KMH("km/h"), MPH("mph"), MS("m/s"), KN("knots");
    fun format(kmh: Double): String = when (this) {
        KMH -> "${kmh.roundToInt()} km/h"
        MPH -> "${(kmh / 1.609344).roundToInt()} mph"
        MS -> "%.1f m/s".format(kmh / 3.6)
        KN -> "${(kmh / 1.852).roundToInt()} kn"
    }
}

enum class PressureUnit(val label: String) {
    HPA("hPa"), INHG("inHg"), MMHG("mmHg");
    fun format(hpa: Double): String = when (this) {
        HPA -> "${hpa.roundToInt()} hPa"
        INHG -> "%.2f inHg".format(hpa / 33.8639)
        MMHG -> "${(hpa * 0.750062).roundToInt()} mmHg"
    }
}

enum class PrecipUnit(val label: String) {
    MM("mm"), IN("in");
    fun convert(mm: Double) = if (this == IN) mm / 25.4 else mm
    fun format(mm: Double): String = if (this == IN) "%.2f".format(mm / 25.4) else "%.1f".format(mm)
}

enum class DistUnit(val label: String) {
    KM("km"), MI("mi");
    fun format(m: Double): String = if (this == MI) "${(m / 1609.34).roundToInt()} mi" else "${(m / 1000).roundToInt()} km"
}

data class Units(
    val useF: Boolean,
    val wind: WindUnit,
    val pressure: PressureUnit,
    val precip: PrecipUnit,
    val dist: DistUnit,
)
