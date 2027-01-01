package com.example

import com.example.brain.DeterministicMatch
import com.example.brain.DeterministicRouter
import com.example.godseye.GeoCatalog
import com.example.godseye.GodsEyeCameraPipeline
import com.example.godseye.GodsEyeState
import com.example.godseye.GodsEyeZoomLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GodsEyeAndRouterTest {

    @Test
    fun findAllRegionsInText_preservesNarrationOrderAndDeduplicates() {
        val text = "Última hora: actividad sísmica en Japón, seguimiento aéreo en México, cumbre en Italia y nuevo reporte desde Japón."
        val regions = GeoCatalog.findAllRegionsInText(text)
        assertEquals(listOf("JPN", "MEX", "ITA"), regions.map { it.code })
    }

    @Test
    fun findAllRegionsInText_handlesAccentsAndExtendedCatalog() {
        val text = "Noticias de Panama, Turquia, Corea del Sur y Sudafrica hoy."
        val regions = GeoCatalog.findAllRegionsInText(text)
        assertEquals(listOf("PAN", "TUR", "KOR", "ZAF"), regions.map { it.code })
    }

    @Test
    fun officialHashFragment_hidesExternalHudAndClampsSafeAltitude() {
        val japan = GeoCatalog.REGIONS.first { it.code == "JPN" }
        val wide = GodsEyeState(active = true, region = japan, styleUrlName = "flir", zoomLevel = GodsEyeZoomLevel.WIDE)
        val context = wide.copy(zoomLevel = GodsEyeZoomLevel.CONTEXT)
        val detail = wide.copy(zoomLevel = GodsEyeZoomLevel.DETAIL)

        assertTrue(detail.officialHashFragment.startsWith("#lat=36.2000&lon=138.2500"))
        assertTrue(detail.officialHashFragment.contains("style=flir"))
        assertTrue(detail.officialHashFragment.contains("hv=0"))
        assertTrue(detail.officialHashFragment.contains("hud=clean"))
        assertTrue(wide.safeAltitudeMeters > context.safeAltitudeMeters)
        assertTrue(context.safeAltitudeMeters > detail.safeAltitudeMeters)
        assertTrue(detail.safeAltitudeMeters >= GodsEyeState.MIN_SAFE_ALTITUDE_METERS)
        assertEquals("https://app.godseyeview.ai/${detail.officialHashFragment}", detail.officialUrl)
    }

    @Test
    fun cameraPipeline_choreographsAllFourLevelsSafely() {
        val world = GeoCatalog.GLOBAL
        val japan = GeoCatalog.REGIONS.first { it.code == "JPN" }

        val worldIntro = GodsEyeCameraPipeline.buildPlan(world, "Panorama global de hoy", isCoverIntro = true)
        assertEquals(listOf(GodsEyeZoomLevel.GLOBAL, GodsEyeZoomLevel.WIDE), worldIntro.map { it.level })

        val detailArrival = GodsEyeCameraPipeline.buildPlan(
            region = japan,
            text = "Sismo fuerte con epicentro cerca de la ciudad de Tokio hoy.",
            previousRegionCode = "WORLD",
            isCoverIntro = false
        )
        assertEquals(
            listOf(GodsEyeZoomLevel.WIDE, GodsEyeZoomLevel.CONTEXT, GodsEyeZoomLevel.DETAIL),
            detailArrival.map { it.level }
        )

        val countryCoverEvent = GodsEyeCameraPipeline.buildPlan(
            region = japan,
            text = "Reporte sobre el volcán y zonas afectadas en Japón.",
            previousRegionCode = "WORLD",
            isCoverIntro = true
        )
        assertEquals(
            listOf(
                GodsEyeZoomLevel.GLOBAL,
                GodsEyeZoomLevel.WIDE,
                GodsEyeZoomLevel.CONTEXT,
                GodsEyeZoomLevel.DETAIL
            ),
            countryCoverEvent.map { it.level }
        )

        val explicitSameRegion = GodsEyeCameraPipeline.buildPlan(
            region = japan,
            text = "acércate un poco más",
            previousRegionCode = "JPN"
        )
        assertEquals(listOf(GodsEyeZoomLevel.DETAIL), explicitSameRegion.map { it.level })
    }

    @Test
    fun router_onlyMatchesInstantOrdersAndRoutesEverythingElseToModel() {
        // Instant orders handled directly
        assertTrue(DeterministicRouter.tryMatch("parar") is DeterministicMatch.StopAll)
        assertTrue(DeterministicRouter.tryMatch("silencio") is DeterministicMatch.SilenceVoice)
        val vol = DeterministicRouter.tryMatch("volumen al 40%")
        assertTrue(vol is DeterministicMatch.SetVolume)
        assertEquals(40, (vol as DeterministicMatch.SetVolume).percent)

        val volUp = DeterministicRouter.tryMatch("sube el volumen")
        assertTrue(volUp is DeterministicMatch.SetVolume)
        assertTrue((volUp as DeterministicMatch.SetVolume).deltaStep > 0)

        val closeReport = DeterministicRouter.tryMatch("cierra el informe")
        assertTrue(closeReport is DeterministicMatch.Close)
        assertEquals(com.example.brain.CloseScope.REPORT, (closeReport as DeterministicMatch.Close).scope)

        val closeAll = DeterministicRouter.tryMatch("cerrar")
        assertTrue(closeAll is DeterministicMatch.Close)
        assertEquals(com.example.brain.CloseScope.ALL, (closeAll as DeterministicMatch.Close).scope)

        // Everything else MUST return null so the model decides tools, wording, layers, country, camera, and mood
        val modelRoutedPhrases = listOf(
            "dame las noticias de hoy",
            "hazme un informe sobre México y Japón",
            "qué pasa en Oriente Medio ahora",
            "acércate un poco más",
            "aléjate para vista amplia",
            "dame un resumen de mi cuenta bancaria",
            "enciende el televisor",
            "hazme un informe de mis correos",
            "dame un resumen de mis notas",
            "abre YouTube",
            "por favor abre YouTube",
            "abre youtube y busca noticias de santo domingo",
            "abre YOUTUBE Bad Bunny"
        )
        for (phrase in modelRoutedPhrases) {
            val match = DeterministicRouter.tryMatch(phrase)
            assertEquals("Expected null (route to model) for '$phrase'", null, match)
        }
    }

    @Test
    fun toolSchemas_exposesModelControlsAndConfirmationGatedTools() {
        val active = com.example.tools.ToolSchemas.getActiveToolNames(emptySet(), shizukuConnected = false)
        assertTrue(active.contains("open_in_app_window"))
        assertTrue(active.contains("launch_app"))
        assertTrue(active.contains("set_map_layers"))
        assertTrue(active.contains("select_country"))
        assertTrue(active.contains("control_globe_camera"))
        assertTrue(active.contains("configure_report_order"))
        assertTrue(active.contains("set_mood"))
        assertTrue(active.contains("send_message"))
        assertTrue(active.contains("place_call"))
        assertTrue(active.contains("delete_item"))
        assertTrue(active.contains("execute_command"))
    }
}
