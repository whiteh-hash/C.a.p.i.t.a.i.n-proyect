package com.example

import com.example.godseye.GeoRegion
import com.example.godseye.GodsEyeCameraMode
import com.example.godseye.GodsEyeEntity
import com.example.godseye.GodsEyeLayer
import com.example.godseye.GodsEyeState
import com.example.godseye.TacticalSequenceBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TacticalSequenceBuilderTest {

    private val domRegion = GeoRegion(
        code = "DOM",
        name = "República Dominicana",
        aliases = listOf("dominicana"),
        lat = 18.7357,
        lon = -70.1627,
        zoom = 6.8f,
        bbox = listOf(-72.0, 17.4, -68.3, 20.0),
        outline = emptyList()
    )

    @Test
    fun buildsDynamicPayloadForAnyRegionWithoutHardcodedTemplates() {
        val state = GodsEyeState(
            active = true,
            region = domRegion,
            activeTargetLabel = "Santo Domingo",
            targetRevision = 3
        )
        val cfg = TacticalSequenceBuilder.build(state, headline = "Alerta sísmica regional")
        assertTrue(cfg.enabled)
        assertTrue(cfg.showFocalBadge)
        assertTrue(cfg.showEncirclement)
        assertEquals("Santo Domingo", cfg.badgeText)
        assertEquals("República Dominicana", cfg.innerLabel)
        assertEquals("Alerta sísmica regional", cfg.outerLabel)
        assertEquals(TacticalSequenceBuilder.EMERALD_TERRITORY_HEX, cfg.accentFillHex)
        assertEquals(TacticalSequenceBuilder.LUMINOUS_BORDER_HEX, cfg.accentBorderHex)
        val json = cfg.toJsonString()
        assertFalse(json.contains("RED ARMY", ignoreCase = true))
        assertFalse(json.contains("Hubei", ignoreCase = true))
    }

    @Test
    fun prioritizesSelectedAndNearbyHighSeverityLiveEntities() {
        val quakeNear = GodsEyeEntity(
            id = "q_1",
            layer = GodsEyeLayer.QUAKES,
            label = "M4.5 Sur",
            detail = "Profundidad 12 km",
            lat = 18.4,
            lon = -70.2,
            sourceName = "USGS"
        )
        val fireNear = GodsEyeEntity(
            id = "f_1",
            layer = GodsEyeLayer.FIRES,
            label = "Foco térmico",
            detail = "Alta confianza",
            lat = 19.6,
            lon = -71.5,
            sourceName = "NASA FIRMS"
        )
        val flightFar = GodsEyeEntity(
            id = "fl_far",
            layer = GodsEyeLayer.FLIGHTS,
            label = "CMP101",
            detail = "En ruta",
            lat = 40.7,
            lon = -74.0,
            sourceName = "OpenSky"
        )
        val state = GodsEyeState(
            active = true,
            region = domRegion,
            activeLayers = setOf(GodsEyeLayer.QUAKES, GodsEyeLayer.FIRES, GodsEyeLayer.FLIGHTS),
            entities = listOf(flightFar, fireNear, quakeNear),
            selectedEntity = fireNear,
            trackedEntityId = fireNear.id
        )

        val cfg = TacticalSequenceBuilder.build(state, headline = "Monitoreo activo")
        assertTrue(cfg.hotspots.isNotEmpty())
        assertEquals("f_1", cfg.hotspots.first().id)
        assertTrue(cfg.hotspots.none { it.id == "fl_far" })
        assertEquals(fireNear.lat, cfg.focusLat, 0.001)
        assertEquals(fireNear.lon, cfg.focusLon, 0.001)
    }

    @Test
    fun disablesCenterBadgeAndEncirclementInCockpitMode() {
        val aircraft = GodsEyeEntity(
            id = "ac_1",
            layer = GodsEyeLayer.FLIGHTS,
            label = "IBE6501",
            detail = "Crucero 35000 ft",
            lat = 19.0,
            lon = -69.5,
            sourceName = "adsb.lol"
        )
        val state = GodsEyeState(
            active = true,
            region = domRegion,
            cameraMode = GodsEyeCameraMode.COCKPIT,
            trackedEntityId = aircraft.id,
            entities = listOf(aircraft)
        )
        val cfg = TacticalSequenceBuilder.build(state, headline = "Cabina")
        assertFalse(cfg.enabled)
        assertFalse(cfg.showFocalBadge)
        assertFalse(cfg.showEncirclement)
    }

    @Test
    fun satelliteModeUsesTrackedSatelliteLabelAndTelemetry() {
        val iss = GodsEyeEntity(
            id = "cel_25544",
            layer = GodsEyeLayer.SATELLITES,
            label = "ISS (ZARYA)",
            detail = "Orbita terrestre baja",
            lat = 25.1,
            lon = -60.3,
            altitudeKm = 418.0,
            magnitudeOrSpeed = "7.66 km/s",
            sourceName = "CelesTrak"
        )
        val state = GodsEyeState(
            active = true,
            region = domRegion,
            cameraMode = GodsEyeCameraMode.FOLLOW_SATELLITE,
            activeLayers = setOf(GodsEyeLayer.SATELLITES),
            trackedEntityId = iss.id,
            entities = listOf(iss)
        )
        val cfg = TacticalSequenceBuilder.build(state)
        assertTrue(cfg.enabled)
        assertEquals("ISS (ZARYA)", cfg.badgeText)
        assertTrue(cfg.innerLabel.contains("7.66 km/s"))
        assertEquals(25.1, cfg.focusLat, 0.001)
    }

    @Test
    fun sequenceKeyChangesOnRevisionAndCompactLabelTruncatesCleanly() {
        val s1 = GodsEyeState(active = true, region = domRegion, targetRevision = 1)
        val s2 = s1.copy(targetRevision = 2)
        val c1 = TacticalSequenceBuilder.build(s1)
        val c2 = TacticalSequenceBuilder.build(s2)
        assertTrue(c1.sequenceKey != c2.sequenceKey)

        val short = TacticalSequenceBuilder.compactLabel("Titular muy extenso para mostrar en la etiqueta táctica del globo", 24)
        assertTrue(short.length <= 24)
        assertTrue(short.endsWith("…"))
    }
}
