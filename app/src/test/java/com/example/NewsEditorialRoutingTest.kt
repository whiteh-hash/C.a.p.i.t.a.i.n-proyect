package com.example

import com.example.ui.state.ReportPanel
import com.example.ui.state.ReportPanelKind
import com.example.ui.state.ReportPresentationMode
import com.example.ui.theater.NewsEditorialHelpers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsEditorialRoutingTest {

    private fun sampleNewsPanels() = listOf(
        ReportPanel(
            id = "n1",
            kind = ReportPanelKind.SOURCE,
            eyebrow = "news_rss",
            headline = "Nuevo descubrimiento astronómico redefine galaxias lejanas",
            body = "Astrónomos confirman datos recientes obtenidos por telescopios espaciales.",
            referenceUrl = "https://www.reuters.com/science/discovery",
            imageUrl = "https://upload.wikimedia.org/example.jpg",
            publishedAt = "Tue, 12 May 2026 14:20:00 GMT"
        )
    )

    @Test
    fun newsQueriesRouteStrictlyToEditorialSlideshowNotGodsEye() {
        val mode = NewsEditorialHelpers.resolvePresentationMode(
            queryOrTitle = "Qué está pasando hoy con las noticias de tecnología",
            panels = sampleNewsPanels(),
            explicitGodsEye = false
        )
        assertEquals(ReportPresentationMode.NEWS_EDITORIAL, mode)
    }

    @Test
    fun newsMentioningCountryStillRoutesToEditorialSlideshow() {
        val mode = NewsEditorialHelpers.resolvePresentationMode(
            queryOrTitle = "Últimas noticias de España sobre economía",
            panels = sampleNewsPanels(),
            explicitGodsEye = false
        )
        assertEquals(ReportPresentationMode.NEWS_EDITORIAL, mode)
        assertFalse(NewsEditorialHelpers.isStrictGeographicRequest("Últimas noticias de España sobre economía"))
    }

    @Test
    fun geographicAndHazardQueriesRouteToGodsEye() {
        assertTrue(NewsEditorialHelpers.isStrictGeographicRequest("sismos en Japón"))
        assertTrue(NewsEditorialHelpers.isStrictGeographicRequest("vuelos sobre Santo Domingo"))
        assertTrue(NewsEditorialHelpers.isStrictGeographicRequest("abre God's Eye en Brasil"))
        val mode = NewsEditorialHelpers.resolvePresentationMode(
            queryOrTitle = "Mapa de incendios en California",
            panels = emptyList(),
            explicitGodsEye = false
        )
        assertEquals(ReportPresentationMode.GEO_GODSEYE, mode)
    }

    @Test
    fun systemAndPersonalReportsRouteToStandard() {
        val mode = NewsEditorialHelpers.resolvePresentationMode(
            queryOrTitle = "Reporte de entorno",
            panels = emptyList(),
            explicitGodsEye = false,
            isSystemOrPersonal = true
        )
        assertEquals(ReportPresentationMode.STANDARD, mode)
    }

    @Test
    fun formatsEditorialDatesRibbonsAndWatermarkWithoutTemplates() {
        val formatted = NewsEditorialHelpers.formatEditorialDate("Tue, 12 May 2026 14:20:00 GMT", 0L)
        assertTrue(formatted.contains("2026"))
        assertTrue(formatted.contains("12"))
        assertEquals("ACTUALIDAD", NewsEditorialHelpers.formatSourceRibbon("duckduckgo_html", "fallback"))
        assertEquals("BBC MUNDO", NewsEditorialHelpers.formatSourceRibbon("BBC Mundo", "fallback"))
        val watermark = NewsEditorialHelpers.extractWatermarkWord(
            "Nuevo telescopio captura imagen histórica de nebulosa",
            "Ciencia"
        )
        assertTrue(watermark.length >= 4)
        assertFalse(watermark.equals("history", ignoreCase = true))
        assertEquals("reuters.com", NewsEditorialHelpers.extractDomainLabel("https://www.reuters.com/world/item"))
    }
}
