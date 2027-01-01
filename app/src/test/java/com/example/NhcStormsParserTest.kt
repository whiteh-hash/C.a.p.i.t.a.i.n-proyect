package com.example

import com.example.godseye.GodsEyeLayer
import com.example.godseye.parseNhcActiveStorms
import com.example.godseye.parseNhcCoordinate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NhcStormsParserTest {

    @Test
    fun emptyActiveListYieldsNoEntities() {
        assertTrue(parseNhcActiveStorms("{\"activeStorms\": []}").isEmpty())
    }

    @Test
    fun missingArrayYieldsNoEntities() {
        assertTrue(parseNhcActiveStorms("{}").isEmpty())
    }

    @Test
    fun numericCoordinatesAreKept() {
        val storms = parseNhcActiveStorms(
            "{\"activeStorms\":[{\"id\":\"al012026\",\"name\":\"Ana\",\"classification\":\"HU\",\"lat\":18.5,\"lon\":-70.1,\"intensity\":\"90\"}]}"
        )
        assertEquals(1, storms.size)
        val s = storms.single()
        assertEquals(18.5, s.lat, 1e-9)
        assertEquals(-70.1, s.lon, 1e-9)
        assertEquals(GodsEyeLayer.HAZARDS, s.layer)
        assertEquals("nhc_al012026", s.id)
        assertEquals("Ana · 90 kt", s.detail)
        assertEquals("NHC (NOAA)", s.sourceName)
    }

    @Test
    fun hemisphereSuffixesAreApplied() {
        assertEquals(18.5, parseNhcCoordinate("18.5N", 90.0)!!, 1e-9)
        assertEquals(-70.1, parseNhcCoordinate("70.1W", 180.0)!!, 1e-9)
        assertEquals(-33.0, parseNhcCoordinate("33.0S", 90.0)!!, 1e-9)
    }

    @Test
    fun invalidCoordinatesAreDropped() {
        assertNull(parseNhcCoordinate("abc", 90.0))
        assertNull(parseNhcCoordinate(95.0, 90.0))
        assertNull(parseNhcCoordinate(null, 90.0))
        val storms = parseNhcActiveStorms(
            "{\"activeStorms\":[{\"id\":\"x\",\"lat\":95,\"lon\":-70},{\"id\":\"y\",\"lat\":10,\"lon\":null}]}"
        )
        assertTrue(storms.isEmpty())
    }

    @Test
    fun malformedBodyThrowsSoCallerCanFallBack() {
        try {
            parseNhcActiveStorms("<html>")
            throw AssertionError("expected exception")
        } catch (_: org.json.JSONException) {
        }
    }
}
