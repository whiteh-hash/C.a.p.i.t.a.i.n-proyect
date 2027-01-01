package com.example.godseye

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot

/**
 * Pure, data-driven builder for the God's Eye tactical documentary animation payload.
 * Derives every hotspot, focal marker, and callout strictly from live state (region,
 * tracked/selected entity, active visible layers, and headline) with zero hardcoded
 * geopolitical templates or fixed prefixes.
 */
data class TacticalHotspot(
    val id: String,
    val lat: Double,
    val lon: Double,
    val weight: Double,
    val label: String,
    val layer: String
)

data class TacticalSequenceConfig(
    val enabled: Boolean,
    val sequenceKey: String,
    val mode: String,
    val focusLat: Double,
    val focusLon: Double,
    val regionCode: String,
    val regionName: String,
    val badgeText: String,
    val innerLabel: String,
    val outerLabel: String,
    val zoomLevel: String,
    val showEncirclement: Boolean,
    val showFocalBadge: Boolean,
    val accentFillHex: String,
    val accentBorderHex: String,
    val hotspotHex: String,
    val hotspots: List<TacticalHotspot>
) {
    fun toJsonString(): String {
        val hsArr = JSONArray()
        for (h in hotspots) {
            hsArr.put(
                JSONObject()
                    .put("id", h.id)
                    .put("lat", h.lat)
                    .put("lon", h.lon)
                    .put("weight", h.weight)
                    .put("label", h.label)
                    .put("layer", h.layer)
            )
        }
        return JSONObject()
            .put("enabled", enabled)
            .put("sequenceKey", sequenceKey)
            .put("mode", mode)
            .put("focusLat", focusLat)
            .put("focusLon", focusLon)
            .put("regionCode", regionCode)
            .put("regionName", regionName)
            .put("badgeText", badgeText)
            .put("innerLabel", innerLabel)
            .put("outerLabel", outerLabel)
            .put("zoomLevel", zoomLevel)
            .put("showEncirclement", showEncirclement)
            .put("showFocalBadge", showFocalBadge)
            .put("accentFillHex", accentFillHex)
            .put("accentBorderHex", accentBorderHex)
            .put("hotspotHex", hotspotHex)
            .put("hotspots", hsArr)
            .toString()
    }
}

object TacticalSequenceBuilder {
    const val EMERALD_TERRITORY_HEX = "#147D5D"
    const val LUMINOUS_BORDER_HEX = "#F1F5F9"
    const val CRIMSON_HOTSPOT_HEX = "#DF4926"

    private const val MAX_HOTSPOTS = 5
    private const val MAX_BADGE_CHARS = 22
    private const val MAX_INNER_CHARS = 28
    private const val MAX_OUTER_CHARS = 44

    fun build(
        state: GodsEyeState,
        headline: String = "",
        maxHotspots: Int = MAX_HOTSPOTS
    ): TacticalSequenceConfig {
        val mode = state.cameraMode
        val tracked = state.trackedEntity
        val isCockpit = mode == GodsEyeCameraMode.COCKPIT
        val isWorld = state.region.code == "WORLD"

        val focusLat = when {
            tracked != null && (mode == GodsEyeCameraMode.FOLLOW_SATELLITE || mode == GodsEyeCameraMode.COCKPIT || state.selectedEntity?.id == tracked.id) -> tracked.lat
            else -> state.region.lat
        }.coerceIn(-85.0, 85.0)

        val focusLon = when {
            tracked != null && (mode == GodsEyeCameraMode.FOLLOW_SATELLITE || mode == GodsEyeCameraMode.COCKPIT || state.selectedEntity?.id == tracked.id) -> tracked.lon
            else -> state.region.lon
        }.coerceIn(-180.0, 180.0)

        val visible = state.visibleEntities
        val hotspots = selectDynamicHotspots(
            state = state,
            focusLat = focusLat,
            focusLon = focusLon,
            candidates = visible,
            limit = maxHotspots
        )

        val rawTarget = state.activeTargetLabel.trim()
        val rawRegion = state.region.name.trim()
        val rawHeadline = headline.trim()

        val badgeText = compactLabel(
            when {
                tracked != null && (mode == GodsEyeCameraMode.FOLLOW_SATELLITE || state.selectedEntity?.id == tracked.id) ->
                    tracked.label.ifBlank { tracked.layer.label }
                mode == GodsEyeCameraMode.FLIGHTS_TRAFFIC ->
                    rawTarget.ifBlank { rawRegion.ifBlank { GodsEyeLayer.FLIGHTS.label } }
                rawTarget.isNotBlank() -> rawTarget
                rawRegion.isNotBlank() -> rawRegion
                else -> state.region.code
            },
            MAX_BADGE_CHARS
        )

        val innerLabel = compactLabel(
            when {
                tracked != null && (mode == GodsEyeCameraMode.FOLLOW_SATELLITE || state.selectedEntity?.id == tracked.id) -> {
                    val metric = tracked.magnitudeOrSpeed.trim()
                    if (metric.isNotBlank()) "${tracked.layer.label} · $metric" else tracked.sourceName.ifBlank { tracked.layer.label }
                }
                !isWorld && state.region.code.isNotBlank() && !badgeText.equals(rawRegion, ignoreCase = true) && rawRegion.isNotBlank() ->
                    rawRegion
                !isWorld && state.region.code.isNotBlank() ->
                    state.region.code
                visible.isNotEmpty() -> {
                    val topLayer = visible.groupingBy { it.layer }.eachCount().maxByOrNull { it.value }
                    if (topLayer != null) "${topLayer.key.label} · ${topLayer.value}" else ""
                }
                else -> rawRegion
            },
            MAX_INNER_CHARS
        )

        val outerLabel = compactLabel(
            when {
                rawHeadline.isNotBlank() && !rawHeadline.equals(badgeText, ignoreCase = true) -> rawHeadline
                tracked != null && tracked.detail.isNotBlank() -> tracked.detail
                hotspots.isNotEmpty() -> {
                    val primary = hotspots.first()
                    if (primary.label.isNotBlank() && !primary.label.equals(badgeText, ignoreCase = true)) {
                        primary.label
                    } else {
                        "${hotspots.size} ${if (hotspots.size == 1) "PUNTO" else "PUNTOS"}"
                    }
                }
                visible.isNotEmpty() -> "${visible.size} EVENTOS"
                else -> ""
            },
            MAX_OUTER_CHARS
        )

        // Include targetRevision + focus anchor + mode so any focus jump replays cleanly.
        val seqKey = buildString {
            append(state.region.code)
            append('|')
            append(mode.name)
            append('|')
            append(state.targetRevision)
            append('|')
            append(tracked?.id ?: "")
            append('|')
            append("%.2f,%.2f".format(java.util.Locale.US, focusLat, focusLon))
        }

        return TacticalSequenceConfig(
            enabled = !isCockpit,
            sequenceKey = seqKey,
            mode = mode.name,
            focusLat = focusLat,
            focusLon = focusLon,
            regionCode = state.region.code,
            regionName = rawRegion,
            badgeText = badgeText,
            innerLabel = innerLabel,
            outerLabel = outerLabel,
            zoomLevel = state.zoomLevel.name,
            showEncirclement = !isCockpit,
            showFocalBadge = !isCockpit,
            accentFillHex = EMERALD_TERRITORY_HEX,
            accentBorderHex = LUMINOUS_BORDER_HEX,
            hotspotHex = CRIMSON_HOTSPOT_HEX,
            hotspots = hotspots
        )
    }

    private fun selectDynamicHotspots(
        state: GodsEyeState,
        focusLat: Double,
        focusLon: Double,
        candidates: List<GodsEyeEntity>,
        limit: Int
    ): List<TacticalHotspot> {
        if (candidates.isEmpty() || limit <= 0) return emptyList()
        val hasBbox = state.region.bbox.size == 4 && state.region.code != "WORLD"
        val minLon = if (hasBbox) state.region.bbox[0] - 4.0 else -180.0
        val minLat = if (hasBbox) state.region.bbox[1] - 4.0 else -90.0
        val maxLon = if (hasBbox) state.region.bbox[2] + 4.0 else 180.0
        val maxLat = if (hasBbox) state.region.bbox[3] + 4.0 else 90.0

        val cosLat = cos(Math.toRadians(focusLat)).coerceAtLeast(0.2)

        val insideOrNear = candidates.filter { e ->
            if (!hasBbox) true
            else e.lat in minLat..maxLat && e.lon in minLon..maxLon
        }
        val pool = if (insideOrNear.isNotEmpty()) insideOrNear else candidates

        val ranked = pool.sortedWith(
            compareBy<GodsEyeEntity>(
                { if (it.id == state.selectedEntity?.id || it.id == state.trackedEntityId) 0 else 1 },
                { layerPriority(it.layer) },
                {
                    val dLon = wrapDeltaLon(it.lon - focusLon) * cosLat
                    val dLat = it.lat - focusLat
                    hypot(dLon, dLat)
                }
            )
        )

        val maxRadiusDeg = when {
            state.region.code == "WORLD" -> 180.0
            hasBbox -> hypot(maxLon - minLon, maxLat - minLat).coerceIn(10.0, 65.0)
            else -> 40.0
        }

        val picked = mutableListOf<TacticalHotspot>()
        for (entity in ranked) {
            if (picked.size >= limit) break
            val dist = hypot(wrapDeltaLon(entity.lon - focusLon) * cosLat, entity.lat - focusLat)
            if (dist > maxRadiusDeg && picked.isNotEmpty()) continue

            // Avoid stacking identical blotches directly on top of one another.
            val minSep = (maxRadiusDeg * 0.08).coerceIn(0.4, 8.0)
            val tooClose = picked.any {
                hypot(wrapDeltaLon(entity.lon - it.lon) * cosLat, entity.lat - it.lat) < minSep
            }
            if (tooClose) continue

            val weight = when {
                entity.id == state.selectedEntity?.id || entity.id == state.trackedEntityId -> 1.0
                entity.layer == GodsEyeLayer.QUAKES || entity.layer == GodsEyeLayer.FIRES || entity.layer == GodsEyeLayer.HAZARDS -> 0.92
                else -> 0.78
            }
            picked.add(
                TacticalHotspot(
                    id = entity.id,
                    lat = entity.lat,
                    lon = entity.lon,
                    weight = weight,
                    label = compactLabel(entity.label, 24),
                    layer = entity.layer.name
                )
            )
        }
        return picked
    }

    private fun layerPriority(layer: GodsEyeLayer): Int = when (layer) {
        GodsEyeLayer.QUAKES -> 0
        GodsEyeLayer.FIRES -> 1
        GodsEyeLayer.HAZARDS -> 2
        GodsEyeLayer.LAUNCHES -> 3
        GodsEyeLayer.FLIGHTS -> 4
        GodsEyeLayer.SATELLITES -> 5
        GodsEyeLayer.SHODAN -> 6
    }

    private fun wrapDeltaLon(delta: Double): Double {
        var d = delta
        while (d > 180.0) d -= 360.0
        while (d < -180.0) d += 360.0
        return d
    }

    internal fun compactLabel(raw: String, maxChars: Int): String {
        val cleaned = raw
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('·', '-', '|', ':', ',')
        if (cleaned.isEmpty()) return ""
        if (cleaned.length <= maxChars) return cleaned
        val slice = cleaned.substring(0, maxChars - 1)
        val lastSpace = slice.lastIndexOf(' ')
        val cut = if (lastSpace >= maxChars / 2) slice.substring(0, lastSpace) else slice
        return cut.trimEnd(' ', ',', '.', '-', ':') + "…"
    }

    /** Ensures any user-visible color override stays a safe `#RRGGBB` string. */
    fun sanitizeHexColor(raw: String?, fallback: String): String {
        val clean = raw?.trim().orEmpty()
        return if (Regex("^#[0-9A-Fa-f]{6}$").matches(clean)) clean else fallback
    }

    /** Exposed helper for deterministic distance calculation inside tests. */
    fun approxDegreesDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val cosLat = cos(Math.toRadians((lat1 + lat2) * 0.5)).coerceAtLeast(0.2)
        return hypot(abs(wrapDeltaLon(lon2 - lon1)) * cosLat, lat2 - lat1)
    }
}
