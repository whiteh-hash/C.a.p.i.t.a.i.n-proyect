package com.example

import com.example.godseye.GeoCatalog
import com.example.godseye.GodsEyeCameraMode
import com.example.godseye.GodsEyeEntity
import com.example.godseye.GodsEyeLayer
import com.example.godseye.GodsEyeSpatialBuilders
import com.example.godseye.GodsEyeState
import com.example.godseye.OrbitPoint
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GodsEyeSpatialBuildersTest {

    @Test
    fun haversineAndBearing_computeRealGeography() {
        // Miami (25.76, -80.19) to Nassau (~25.04, -77.35) ≈ ~296 km east-southeast
        val dist = GodsEyeSpatialBuilders.haversineKm(25.76, -80.19, 25.04, -77.35)
        assertTrue("Expected ~296km, got $dist", dist in 285.0..310.0)

        val brng = GodsEyeSpatialBuilders.initialBearingDeg(25.76, -80.19, 25.04, -77.35)
        assertTrue("Expected ESE bearing ~105deg, got $brng", brng in 95.0..118.0)
    }

    @Test
    fun buildRouteFlythrough_returnsDisabledWhenNoRealPoints() {
        val state = GodsEyeState(
            active = true,
            region = GeoCatalog.GLOBAL,
            entities = emptyList()
        )
        val route = GodsEyeSpatialBuilders.buildRouteFlythrough(state)
        assertFalse(route.enabled)
        assertTrue(route.waypoints.isEmpty())
    }

    @Test
    fun buildRouteFlythrough_usesRealOrbitTrackAndFiltersHttpsPhotos() {
        val iss = GodsEyeEntity(
            id = "cel_25544",
            layer = GodsEyeLayer.SATELLITES,
            label = "ISS (ZARYA)",
            detail = "408 km",
            lat = 10.0,
            lon = -60.0,
            altitudeKm = 408.0,
            sourceName = "CelesTrak",
            velocityKmPerSec = 7.66,
            orbitTrack = listOf(
                OrbitPoint(10.0, -60.0, 408.0),
                OrbitPoint(14.0, -56.0, 410.0),
                OrbitPoint(18.0, -52.0, 412.0)
            )
        )
        val state = GodsEyeState(
            active = true,
            region = GeoCatalog.GLOBAL,
            activeLayers = setOf(GodsEyeLayer.SATELLITES),
            cameraMode = GodsEyeCameraMode.FOLLOW_SATELLITE,
            trackedEntityId = iss.id,
            entities = listOf(iss)
        )
        val photos = listOf(
            Triple("p1", "http://insecure.example/a.jpg", "Insegura"),
            Triple("p2", "https://upload.wikimedia.org/a.jpg", "Órbita Caribe"),
            Triple("p3", "https://upload.wikimedia.org/b.jpg", "Atlántico Norte")
        )
        val route = GodsEyeSpatialBuilders.buildRouteFlythrough(
            state = state,
            realPhotos = photos
        )
        assertTrue(route.enabled)
        assertTrue(route.hasRealElevation)
        assertTrue(route.totalDistanceKm > 500.0)
        assertTrue(route.totalElevationGainM >= 3900.0)
        assertEquals(2, route.photoStops.size)
        assertTrue(route.photoStops.all { it.imageUrl.startsWith("https://") })

        val json = JSONObject(route.toJsonString())
        assertTrue(json.getBoolean("enabled"))
        assertEquals(2, json.getJSONArray("photoStops").length())
    }

    @Test
    fun buildTacticalScenario_assignsActorCodesAndCorrectGlbModels() {
        val entities = listOf(
            GodsEyeEntity(
                id = "flt_1",
                layer = GodsEyeLayer.FLIGHTS,
                label = "AVA123",
                detail = "Boeing 787",
                lat = 18.8,
                lon = -72.1,
                altitudeKm = 10.2,
                sourceName = "adsb.lol",
                headingDeg = 95.0,
                speedKts = 460.0
            ),
            GodsEyeEntity(
                id = "haz_1",
                layer = GodsEyeLayer.HAZARDS,
                label = "Buque cisterna",
                detail = "Alerta marítima",
                lat = 19.1,
                lon = -72.4,
                sourceName = "EONET"
            ),
            GodsEyeEntity(
                id = "sat_1",
                layer = GodsEyeLayer.SATELLITES,
                label = "ISS",
                detail = "Órbita baja",
                lat = 19.4,
                lon = -71.9,
                altitudeKm = 408.0,
                sourceName = "CelesTrak"
            )
        )
        val state = GodsEyeState(
            active = true,
            region = GeoCatalog.REGIONS.firstOrNull { it.code == "HTI" } ?: GeoCatalog.GLOBAL,
            activeLayers = setOf(GodsEyeLayer.FLIGHTS, GodsEyeLayer.HAZARDS, GodsEyeLayer.SATELLITES),
            entities = entities
        )
        val scenario = GodsEyeSpatialBuilders.buildTacticalScenario(
            state = state,
            headline = "Seguimiento marítimo en la costa"
        )
        assertTrue(scenario.isMaritime)
        assertEquals(3, scenario.actors.size)
        assertEquals(listOf("A", "B", "C"), scenario.actors.map { it.code })

        val byId = scenario.actors.associateBy { it.entityId }
        assertEquals("aircraft_jet", byId["flt_1"]?.modelKey)
        assertEquals("vessel_ship", byId["haz_1"]?.modelKey)
        assertEquals("satellite_orbiter", byId["sat_1"]?.modelKey)

        val json = JSONObject(scenario.toJsonString())
        assertEquals(3, json.getJSONArray("actors").length())
    }

    @Test
    fun formatters_produceCleanUnits() {
        assertEquals("772" to "M", GodsEyeSpatialBuilders.formatDistance(0.772))
        assertEquals("2.4" to "KM", GodsEyeSpatialBuilders.formatDistance(2.41))
        assertEquals("2:34" to "MIN", GodsEyeSpatialBuilders.formatDuration(154.0))
        assertEquals("1:09" to "H", GodsEyeSpatialBuilders.formatDuration(4140.0))
    }
}
