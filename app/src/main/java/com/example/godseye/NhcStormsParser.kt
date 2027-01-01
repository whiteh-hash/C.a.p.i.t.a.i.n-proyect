package com.example.godseye

import org.json.JSONObject

/**
 * Lee https://www.nhc.noaa.gov/CurrentStorms.json (sistemas tropicales activos del NHC).
 * El esquema no está verificado con un sistema activo: se acepta lat/lon numéricos o con
 * sufijo de hemisferio ("18.5N", "70.1W") y se descartan registros sin coordenadas válidas.
 */
internal fun parseNhcActiveStorms(body: String): List<GodsEyeEntity> {
    val storms = JSONObject(body).optJSONArray("activeStorms") ?: return emptyList()
    val out = mutableListOf<GodsEyeEntity>()
    for (i in 0 until storms.length()) {
        val storm = storms.optJSONObject(i) ?: continue
        val lat = parseNhcCoordinate(storm.opt("lat"), maxAbs = 90.0) ?: continue
        val lon = parseNhcCoordinate(storm.opt("lon"), maxAbs = 180.0) ?: continue
        val name = storm.optString("name").trim().ifBlank { "Sin nombre" }
        val classification = storm.optString("classification").trim().ifBlank { "Sistema tropical" }
        val id = storm.optString("id").trim().ifBlank { "nhc_$i" }
        val intensity = storm.opt("intensity")?.toString()?.trim()?.takeIf { it.isNotBlank() && it != "null" }
        out += GodsEyeEntity(
            id = "nhc_$id",
            layer = GodsEyeLayer.HAZARDS,
            label = classification.take(18),
            detail = name + (intensity?.let { " · $it kt" } ?: ""),
            lat = lat,
            lon = lon,
            sourceName = "NHC (NOAA)",
            sourceUrl = "https://www.nhc.noaa.gov/",
            magnitudeOrSpeed = classification
        )
    }
    return out
}

private val COORDINATE_PATTERN = Regex("""^\s*(-?\d+(?:\.\d+)?)\s*([NSEWnsew]?)\s*$""")

internal fun parseNhcCoordinate(raw: Any?, maxAbs: Double): Double? {
    val value: Double
    when (raw) {
        is Number -> value = raw.toDouble()
        is String -> {
            val match = COORDINATE_PATTERN.matchEntire(raw) ?: return null
            val number = match.groupValues[1].toDoubleOrNull() ?: return null
            val hemisphere = match.groupValues[2].uppercase()
            value = if (hemisphere == "S" || hemisphere == "W") -number else number
        }
        else -> return null
    }
    if (value.isNaN() || value.isInfinite() || kotlin.math.abs(value) > maxAbs) return null
    return value
}
