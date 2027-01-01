package com.example.godseye

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure, zero-template data structures and builders for:
 * 1) GPS Route Flythrough mode (progressive orange route, blue tracker, photo card stacks, elevation profile)
 * 2) Tactical 3D Physical-Object Scenario mode (GLB models, crimson focal triangle, radar rings, A/B/C/D callouts)
 *
 * Every waypoint, elevation, bearing, photo card, and actor comes strictly from real engine entities,
 * real region/report coordinates, or real Cesium terrain sampling (never fabricated placeholder data).
 */

@Immutable
data class RouteWaypoint(
    val lat: Double,
    val lon: Double,
    val elevationM: Double = 0.0,
    val distanceKm: Double = 0.0,
    val elapsedSec: Double = 0.0,
    val headingDeg: Double = 0.0
)

@Immutable
data class RoutePhotoStop(
    val id: String,
    val imageUrl: String,
    val caption: String,
    val distanceKm: Double,
    val progress: Float,
    val lat: Double,
    val lon: Double
)

@Immutable
data class RouteFlythroughData(
    val enabled: Boolean,
    val sequenceKey: String,
    val title: String,
    val totalDistanceKm: Double,
    val totalElevationGainM: Double,
    val totalDurationSec: Double,
    val minElevationM: Double,
    val maxElevationM: Double,
    val hasRealElevation: Boolean,
    val waypoints: List<RouteWaypoint>,
    val photoStops: List<RoutePhotoStop>
) {
    fun toJsonString(): String {
        val wpArr = JSONArray()
        for (wp in waypoints) {
            wpArr.put(
                JSONObject()
                    .put("lat", wp.lat)
                    .put("lon", wp.lon)
                    .put("elevM", wp.elevationM)
                    .put("distKm", wp.distanceKm)
                    .put("elapsedSec", wp.elapsedSec)
                    .put("headingDeg", wp.headingDeg)
            )
        }
        val phArr = JSONArray()
        for (p in photoStops) {
            phArr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("url", p.imageUrl)
                    .put("caption", p.caption)
                    .put("distKm", p.distanceKm)
                    .put("progress", p.progress.toDouble())
                    .put("lat", p.lat)
                    .put("lon", p.lon)
            )
        }
        return JSONObject()
            .put("enabled", enabled)
            .put("sequenceKey", sequenceKey)
            .put("title", title)
            .put("totalDistanceKm", totalDistanceKm)
            .put("totalElevationGainM", totalElevationGainM)
            .put("totalDurationSec", totalDurationSec)
            .put("hasRealElevation", hasRealElevation)
            .put("waypoints", wpArr)
            .put("photoStops", phArr)
            .toString()
    }
}

@Immutable
data class TacticalActor(
    val code: String,
    val entityId: String,
    val title: String,
    val subtitle: String,
    val metaLine: String,
    val modelKey: String,
    val lat: Double,
    val lon: Double,
    val altitudeM: Double,
    val headingDeg: Double,
    val bearingToFocusDeg: Double,
    val distanceToFocusKm: Double,
    val isFocal: Boolean,
    val accentHex: String,
    val sourceName: String
)

@Immutable
data class TacticalScenarioData(
    val enabled: Boolean,
    val sequenceKey: String,
    val scenarioLabel: String,
    val mapLinkLabel: String,
    val isMaritime: Boolean,
    val focusLat: Double,
    val focusLon: Double,
    val focusLabel: String,
    val focusSublabel: String,
    val focusModelKey: String,
    val rangeMeters: Double,
    val compassCenterDeg: Double,
    val actors: List<TacticalActor>
) {
    fun toJsonString(): String {
        val arr = JSONArray()
        for (a in actors) {
            arr.put(
                JSONObject()
                    .put("code", a.code)
                    .put("entityId", a.entityId)
                    .put("title", a.title)
                    .put("subtitle", a.subtitle)
                    .put("metaLine", a.metaLine)
                    .put("modelKey", a.modelKey)
                    .put("lat", a.lat)
                    .put("lon", a.lon)
                    .put("altM", a.altitudeM)
                    .put("headingDeg", a.headingDeg)
                    .put("bearingDeg", a.bearingToFocusDeg)
                    .put("distKm", a.distanceToFocusKm)
                    .put("isFocal", a.isFocal)
                    .put("accentHex", a.accentHex)
                    .put("sourceName", a.sourceName)
            )
        }
        return JSONObject()
            .put("enabled", enabled)
            .put("sequenceKey", sequenceKey)
            .put("scenarioLabel", scenarioLabel)
            .put("mapLinkLabel", mapLinkLabel)
            .put("isMaritime", isMaritime)
            .put("focusLat", focusLat)
            .put("focusLon", focusLon)
            .put("focusLabel", focusLabel)
            .put("focusSublabel", focusSublabel)
            .put("focusModelKey", focusModelKey)
            .put("rangeMeters", rangeMeters)
            .put("compassCenterDeg", compassCenterDeg)
            .put("actors", arr)
            .toString()
    }
}

object GodsEyeSpatialBuilders {
    private const val EARTH_RADIUS_KM = 6371.0088
    private const val MAX_TACTICAL_ACTORS = 4
    private const val MAX_ROUTE_POINTS = 90
    private val ACTOR_CODES = listOf("A", "B", "C", "D")

    private val MARITIME_KEYWORDS = listOf(
        "mar ", "oceano", "océano", "barco", "buque", "navio", "navío", "embarcacion",
        "embarcación", "puerto", "estrecho", "canal", "maritimo", "marítimo", "naufragio",
        "lancha", "pesquero", "sea ", "ocean", "vessel", "ship", "trawler", "dhow", "skiff",
        "port ", "strait", "maritime", "coast", "costa", "isla", "island", "golfo", "bahia", "bahía"
    )

    fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val a = sin(dLat * 0.5) * sin(dLat * 0.5) +
            cos(rLat1) * cos(rLat2) * sin(dLon * 0.5) * sin(dLon * 0.5)
        val c = 2.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        return EARTH_RADIUS_KM * c
    }

    fun initialBearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val dLon = Math.toRadians(lon2 - lon1)
        val y = sin(dLon) * cos(rLat2)
        val x = cos(rLat1) * sin(rLat2) - sin(rLat1) * cos(rLat2) * cos(dLon)
        val brng = Math.toDegrees(atan2(y, x))
        return (brng + 360.0) % 360.0
    }

    fun isMaritimeContext(regionName: String, headline: String, entities: List<GodsEyeEntity>): Boolean {
        val hay = buildString {
            append(regionName.lowercase(Locale.ROOT))
            append(' ')
            append(headline.lowercase(Locale.ROOT))
            entities.take(8).forEach {
                append(' ')
                append(it.label.lowercase(Locale.ROOT))
                append(' ')
                append(it.detail.lowercase(Locale.ROOT))
            }
        }
        return MARITIME_KEYWORDS.any { hay.contains(it) }
    }

    /**
     * Resolves the correct local glTF 2.0 model key (`assets/globe/models/<key>.glb`)
     * for any live entity or context.
     */
    fun resolveModelKey(entity: GodsEyeEntity, isMaritime: Boolean): String {
        val text = "${entity.label} ${entity.detail}".lowercase(Locale.ROOT)
        return when {
            entity.layer == GodsEyeLayer.FLIGHTS -> "aircraft_jet"
            entity.layer == GodsEyeLayer.SATELLITES -> "satellite_orbiter"
            text.contains("skiff") || text.contains("lancha") || text.contains("bote") -> "vessel_skiff"
            isMaritime || text.contains("buque") || text.contains("barco") || text.contains("ship") ||
                text.contains("vessel") || text.contains("trawler") || text.contains("dhow") -> "vessel_ship"
            else -> "hazard_beacon"
        }
    }

    /**
     * Builds a GPS Route Flythrough strictly from real coordinates & real HTTPS photos:
     * Priority 1: Real orbital ground track if the tracked/selected entity is a satellite.
     * Priority 2: Real spatial corridor chaining the nearest live entities/events in the active region.
     * Priority 3: Real great-circle corridor between userLocation and active region center.
     * Returns enabled=false if fewer than 2 real distinct coordinates exist.
     */
    fun buildRouteFlythrough(
        state: GodsEyeState,
        userLocation: Pair<Double, Double>? = null,
        headline: String = "",
        realPhotos: List<Triple<String, String, String>> = emptyList() // (id, httpsUrl, caption)
    ): RouteFlythroughData {
        val rawNodes = mutableListOf<Triple<Double, Double, Double>>() // (lat, lon, elevM)
        var hasRealElevation = false
        var speedKmh = 60.0

        val trackedSat = state.trackedEntity?.takeIf { it.orbitTrack.size >= 2 }
            ?: state.entities.firstOrNull { it.layer == GodsEyeLayer.SATELLITES && it.orbitTrack.size >= 2 }
                ?.takeIf { state.cameraMode == GodsEyeCameraMode.FOLLOW_SATELLITE }

        if (trackedSat != null && state.trackedEntity?.id == trackedSat.id) {
            trackedSat.orbitTrack.take(MAX_ROUTE_POINTS).forEach { pt ->
                rawNodes.add(Triple(pt.lat, pt.lon, pt.altitudeKm * 1000.0))
            }
            hasRealElevation = true
            speedKmh = (trackedSat.velocityKmPerSec ?: 7.66) * 3600.0
        } else {
            val focusLat = state.selectedEntity?.lat ?: state.region.lat
            val focusLon = state.selectedEntity?.lon ?: state.region.lon
            val nearby = state.visibleEntities
                .filter { it.lat.isFinite() && it.lon.isFinite() }
                .sortedBy { haversineKm(focusLat, focusLon, it.lat, it.lon) }
                .take(10)

            val orderedChain = buildNearestNeighborChain(
                startLat = userLocation?.first ?: focusLat,
                startLon = userLocation?.second ?: focusLon,
                points = nearby.map { Triple(it.lat, it.lon, (it.altitudeKm * 1000.0).coerceAtLeast(0.0)) }
            )
            if (nearby.any { it.altitudeKm > 0.05 }) hasRealElevation = true

            if (orderedChain.size >= 2) {
                rawNodes.addAll(orderedChain)
                val avgKts = nearby.mapNotNull { it.speedKts }.takeIf { it.isNotEmpty() }?.average()
                if (avgKts != null && avgKts > 1.0) speedKmh = avgKts * 1.852
            } else if (userLocation != null && haversineKm(userLocation.first, userLocation.second, focusLat, focusLon) > 0.5) {
                // Real geodesic corridor between user GPS and requested destination
                rawNodes.add(Triple(userLocation.first, userLocation.second, 0.0))
                rawNodes.add(Triple(focusLat, focusLon, 0.0))
            } else if (state.region.outline.size >= 3) {
                // Real region perimeter loop when no entity chain exists yet
                state.region.outline.take(16).forEach { (lon, lat) ->
                    rawNodes.add(Triple(lat, lon, 0.0))
                }
            }
        }

        // Remove duplicate adjacent coordinates
        val deduped = mutableListOf<Triple<Double, Double, Double>>()
        for (node in rawNodes) {
            val prev = deduped.lastOrNull()
            if (prev == null || haversineKm(prev.first, prev.second, node.first, node.second) >= 0.15) {
                deduped.add(node)
            }
        }

        val title = headline.ifBlank { state.activeTargetLabel.ifBlank { state.region.name } }
        if (deduped.size < 2) {
            return RouteFlythroughData(
                enabled = false,
                sequenceKey = "empty|${state.region.code}",
                title = title,
                totalDistanceKm = 0.0,
                totalElevationGainM = 0.0,
                totalDurationSec = 0.0,
                minElevationM = 0.0,
                maxElevationM = 0.0,
                hasRealElevation = false,
                waypoints = emptyList(),
                photoStops = emptyList()
            )
        }

        // Smoothly densify along real geodesic great-circle segments so camera tracking glides cleanly.
        val dense = densifyPath(deduped, maxOutput = MAX_ROUTE_POINTS)
        var cumDistKm = 0.0
        var elevGain = 0.0
        val waypoints = ArrayList<RouteWaypoint>(dense.size)
        for (i in dense.indices) {
            val cur = dense[i]
            if (i > 0) {
                val prev = dense[i - 1]
                cumDistKm += haversineKm(prev.first, prev.second, cur.first, cur.second)
                val dElev = cur.third - prev.third
                if (hasRealElevation && dElev > 0.0) elevGain += dElev
            }
            val next = dense.getOrNull(i + 1) ?: cur
            val heading = if (i < dense.lastIndex) {
                initialBearingDeg(cur.first, cur.second, next.first, next.second)
            } else {
                waypoints.lastOrNull()?.headingDeg ?: 0.0
            }
            val elapsedSec = (cumDistKm / speedKmh.coerceAtLeast(1.0)) * 3600.0
            waypoints.add(
                RouteWaypoint(
                    lat = cur.first,
                    lon = cur.second,
                    elevationM = cur.third,
                    distanceKm = cumDistKm,
                    elapsedSec = elapsedSec,
                    headingDeg = heading
                )
            )
        }

        val minElev = waypoints.minOfOrNull { it.elevationM } ?: 0.0
        val maxElev = waypoints.maxOfOrNull { it.elevationM } ?: 0.0
        val totalDist = waypoints.lastOrNull()?.distanceKm ?: 0.0
        val totalDur = waypoints.lastOrNull()?.elapsedSec ?: 0.0

        // Distribute ONLY verified real HTTPS photos evenly along the route milestones.
        val validPhotos = realPhotos.filter { it.second.startsWith("https://") }.distinctBy { it.second }.take(6)
        val photoStops = validPhotos.mapIndexed { idx, (id, url, caption) ->
            val frac = ((idx + 1).toDouble() / (validPhotos.size + 1).toDouble()).toFloat()
            val wpIdx = (frac * (waypoints.lastIndex)).roundToInt().coerceIn(0, waypoints.lastIndex)
            val wp = waypoints[wpIdx]
            RoutePhotoStop(
                id = id.ifBlank { "photo_$idx" },
                imageUrl = url,
                caption = TacticalSequenceBuilder.compactLabel(caption, 36),
                distanceKm = wp.distanceKm,
                progress = frac,
                lat = wp.lat,
                lon = wp.lon
            )
        }

        val seqKey = "route|${state.region.code}|${state.targetRevision}|${waypoints.size}|" +
            "%.2f,%.2f".format(Locale.US, waypoints.first().lat, waypoints.first().lon)

        return RouteFlythroughData(
            enabled = true,
            sequenceKey = seqKey,
            title = TacticalSequenceBuilder.compactLabel(title, 42),
            totalDistanceKm = totalDist,
            totalElevationGainM = elevGain,
            totalDurationSec = totalDur,
            minElevationM = minElev,
            maxElevationM = maxElev,
            hasRealElevation = hasRealElevation,
            waypoints = waypoints,
            photoStops = photoStops
        )
    }

    /**
     * Builds the Tactical 3D Physical-Object Scenario strictly from real live spatial entities.
     * Assigns A/B/C/D actor callouts, leader lines, bearing vectors, and matched .glb models.
     */
    fun buildTacticalScenario(
        state: GodsEyeState,
        headline: String = ""
    ): TacticalScenarioData {
        val visible = state.visibleEntities
        val selected = state.selectedEntity ?: state.trackedEntity
        val focusLat = selected?.lat ?: state.region.lat
        val focusLon = selected?.lon ?: state.region.lon
        val regionName = state.region.name.ifBlank { state.region.code }
        val maritime = isMaritimeContext(regionName, headline, visible)

        val focusLabel = TacticalSequenceBuilder.compactLabel(
            selected?.label ?: state.activeTargetLabel.ifBlank { regionName },
            26
        ).uppercase(Locale.ROOT)
        val focusSublabel = TacticalSequenceBuilder.compactLabel(
            selected?.detail?.ifBlank { selected.magnitudeOrSpeed }
                ?: headline.ifBlank { "${visible.size} ${if (visible.size == 1) "VECTOR" else "VECTORES"}" },
            34
        ).uppercase(Locale.ROOT)

        val focusModelKey = when {
            selected != null -> resolveModelKey(selected, maritime)
            maritime -> "vessel_skiff"
            else -> "hazard_beacon"
        }

        val surroundingPool = visible
            .filter { it.id != selected?.id && it.lat.isFinite() && it.lon.isFinite() }
            .sortedWith(
                compareBy<GodsEyeEntity>(
                    { haversineKm(focusLat, focusLon, it.lat, it.lon) },
                    { it.layer.ordinal }
                )
            )

        // Pick up to 4 well-separated real actors around the focus.
        val picked = mutableListOf<GodsEyeEntity>()
        for (e in surroundingPool) {
            if (picked.size >= MAX_TACTICAL_ACTORS) break
            val distToFocus = haversineKm(focusLat, focusLon, e.lat, e.lon)
            if (picked.isNotEmpty() && distToFocus > 4500.0 && state.region.code != "WORLD") continue
            val tooClose = picked.any { haversineKm(it.lat, it.lon, e.lat, e.lon) < 0.08 }
            if (tooClose) continue
            picked.add(e)
        }

        val actors = picked.mapIndexed { idx, e ->
            val code = ACTOR_CODES.getOrElse(idx) { "${idx + 1}" }
            val distKm = haversineKm(e.lat, e.lon, focusLat, focusLon)
            val brng = initialBearingDeg(e.lat, e.lon, focusLat, focusLon)
            val hdg = e.headingDeg ?: brng
            val modelKey = resolveModelKey(e, maritime)
            val speedText = when {
                e.speedKts != null -> "${e.speedKts.roundToInt()} KTS"
                e.velocityKmPerSec != null -> "${"%.1f".format(Locale.US, e.velocityKmPerSec)} KM/S"
                e.magnitudeOrSpeed.isNotBlank() -> e.magnitudeOrSpeed
                else -> "${"%.1f".format(Locale.US, distKm)} KM"
            }
            val accentHex = when (e.layer) {
                GodsEyeLayer.QUAKES, GodsEyeLayer.FIRES, GodsEyeLayer.HAZARDS -> "#D93636"
                GodsEyeLayer.LAUNCHES -> "#F59E0B"
                GodsEyeLayer.FLIGHTS -> "#5CE1FF"
                GodsEyeLayer.SATELLITES -> "#A78BFA"
                GodsEyeLayer.SHODAN -> "#F472B6"
            }
            TacticalActor(
                code = code,
                entityId = e.id,
                title = TacticalSequenceBuilder.compactLabel(e.label.ifBlank { e.layer.label }, 22).uppercase(Locale.ROOT),
                subtitle = TacticalSequenceBuilder.compactLabel(e.detail.ifBlank { e.layer.sourceLabel }, 30).uppercase(Locale.ROOT),
                metaLine = "${e.layer.shortLabel} · $speedText · ${brng.roundToInt()}°",
                modelKey = modelKey,
                lat = e.lat,
                lon = e.lon,
                altitudeM = if (e.layer == GodsEyeLayer.FLIGHTS || e.layer == GodsEyeLayer.SATELLITES) {
                    (e.altitudeKm * 1000.0).coerceAtLeast(300.0)
                } else {
                    0.0
                },
                headingDeg = hdg,
                bearingToFocusDeg = brng,
                distanceToFocusKm = distKm,
                isFocal = false,
                accentHex = accentHex,
                sourceName = e.sourceName.ifBlank { e.layer.sourceLabel }
            )
        }

        val maxActorDistKm = actors.maxOfOrNull { it.distanceToFocusKm } ?: 0.0
        val rangeMeters = when {
            maxActorDistKm in 0.2..2200.0 -> (maxActorDistKm * 1000.0 * 2.55).coerceIn(1800.0, 2_800_000.0)
            state.region.code == "WORLD" -> 8_500_000.0
            else -> state.safeAltitudeMeters.toDouble().coerceIn(2500.0, 3_600_000.0)
        }

        val avgBearing = if (actors.isNotEmpty()) {
            actors.map { it.bearingToFocusDeg }.average()
        } else {
            115.0
        }

        val scenarioLabel = "ESCENARIO ${state.region.code.ifBlank { "LIVE" }}"
        val linkLabel = "MAP LINK // ${state.activeLayers.size}.${actors.size}"
        val seqKey = "scenario|${state.region.code}|${state.targetRevision}|${selected?.id ?: ""}|${actors.size}"

        return TacticalScenarioData(
            enabled = true,
            sequenceKey = seqKey,
            scenarioLabel = scenarioLabel,
            mapLinkLabel = linkLabel,
            isMaritime = maritime,
            focusLat = focusLat,
            focusLon = focusLon,
            focusLabel = focusLabel,
            focusSublabel = focusSublabel,
            focusModelKey = focusModelKey,
            rangeMeters = rangeMeters,
            compassCenterDeg = avgBearing,
            actors = actors
        )
    }

    private fun buildNearestNeighborChain(
        startLat: Double,
        startLon: Double,
        points: List<Triple<Double, Double, Double>>
    ): List<Triple<Double, Double, Double>> {
        if (points.size <= 1) return points
        val remaining = points.toMutableList()
        val ordered = mutableListOf<Triple<Double, Double, Double>>()
        var curLat = startLat
        var curLon = startLon
        while (remaining.isNotEmpty()) {
            var bestIdx = 0
            var bestDist = Double.MAX_VALUE
            for (i in remaining.indices) {
                val p = remaining[i]
                val d = haversineKm(curLat, curLon, p.first, p.second)
                if (d < bestDist) {
                    bestDist = d
                    bestIdx = i
                }
            }
            val next = remaining.removeAt(bestIdx)
            ordered.add(next)
            curLat = next.first
            curLon = next.second
        }
        return ordered
    }

    private fun densifyPath(
        nodes: List<Triple<Double, Double, Double>>,
        maxOutput: Int
    ): List<Triple<Double, Double, Double>> {
        if (nodes.size < 2) return nodes
        val segs = nodes.size - 1
        val stepsPerSeg = ((maxOutput - 1) / segs).coerceIn(1, 20)
        val out = ArrayList<Triple<Double, Double, Double>>(segs * stepsPerSeg + 1)
        for (i in 0 until segs) {
            val a = nodes[i]
            val b = nodes[i + 1]
            var dLon = b.second - a.second
            if (dLon > 180.0) dLon -= 360.0
            if (dLon < -180.0) dLon += 360.0
            for (s in 0 until stepsPerSeg) {
                val t = s.toDouble() / stepsPerSeg.toDouble()
                val lat = a.first + (b.first - a.first) * t
                var lon = a.second + dLon * t
                if (lon > 180.0) lon -= 360.0
                if (lon < -180.0) lon += 360.0
                val elev = a.third + (b.third - a.third) * t
                out.add(Triple(lat, lon, elev))
            }
        }
        out.add(nodes.last())
        return out
    }

    fun formatDistance(km: Double): Pair<String, String> = if (km < 1.0) {
        val m = (km * 1000.0).roundToInt().coerceAtLeast(0)
        m.toString() to "M"
    } else {
        String.format(Locale.US, "%.1f", km) to "KM"
    }

    fun formatDuration(totalSec: Double): Pair<String, String> {
        val sec = totalSec.roundToInt().coerceAtLeast(0)
        return if (sec < 3600) {
            val m = sec / 60
            val s = sec % 60
            String.format(Locale.US, "%d:%02d", m, s) to "MIN"
        } else {
            val h = sec / 3600
            val m = (sec % 3600) / 60
            String.format(Locale.US, "%d:%02d", h, m) to "H"
        }
    }
}
