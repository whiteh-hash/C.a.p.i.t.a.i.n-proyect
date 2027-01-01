package com.example.ui.theater

import com.example.godseye.GeoCatalog
import com.example.ui.state.ReportPanel
import com.example.ui.state.ReportPanelKind
import com.example.ui.state.ReportPresentationMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure helpers separating geographic God's Eye reports from editorial news slideshows,
 * plus date/watermark/source formatters for the archival news template.
 */
object NewsEditorialHelpers {

    private val SPANISH_STOP_WORDS = setOf(
        "para", "como", "entre", "sobre", "desde", "hasta", "tras", "pero", "donde",
        "cuando", "quien", "este", "esta", "estos", "estas", "todo", "toda", "todos",
        "todas", "tiene", "tienen", "hace", "hacen", "sera", "será", "sido", "puede",
        "pueden", "contra", "hacia", "bajo", "ante", "segun", "según", "aqui", "aquí",
        "informe", "noticia", "noticias", "ultima", "última", "hora", "nuevo", "nueva",
        "nuevos", "nuevas", "mundo", "pais", "país", "anos", "años", "dice", "dijo",
        "mas", "más", "menos", "muy", "solo", "sólo", "also", "with", "from", "that",
        "this", "into", "over", "after", "about", "news", "report", "source", "google",
        "duckduckgo_html", "news_rss", "wikipedia_api", "feed_rss"
    )

    private val RSS_DATE_PATTERNS = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm:ss zzz",
        "dd MMM yyyy HH:mm:ss Z",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd"
    )

    /**
     * Enforces strict routing:
     * - `GEO_GODSEYE` ONLY when explicitly requested or when the request itself is clearly geographic/spatial.
     * - `NEWS_EDITORIAL` for news, current events ("qué está pasando"), web search, or reports containing images/sources.
     * - `STANDARD` for local device, system, or personal reports.
     */
    fun resolvePresentationMode(
        queryOrTitle: String,
        panels: List<ReportPanel>,
        explicitGodsEye: Boolean,
        isSystemOrPersonal: Boolean = false
    ): ReportPresentationMode {
        if (explicitGodsEye) return ReportPresentationMode.GEO_GODSEYE
        if (isSystemOrPersonal || GeoCatalog.isPersonalOrDeviceScopeQuery(queryOrTitle)) {
            return ReportPresentationMode.STANDARD
        }

        val combined = buildString {
            append(queryOrTitle).append(' ')
            panels.take(4).forEach { append(it.eyebrow).append(' ').append(it.headline).append(' ') }
        }

        if (GeoCatalog.isExplicitGodsEyeRequest(queryOrTitle)) {
            return ReportPresentationMode.GEO_GODSEYE
        }

        val isNewsLike = GeoCatalog.isNewsOrReportQuery(queryOrTitle) ||
            panels.any { it.kind == ReportPanelKind.SOURCE || it.imageUrl.startsWith("https://") }

        val isStrictlyGeo = isStrictGeographicRequest(queryOrTitle)
        if (isStrictlyGeo) {
            return ReportPresentationMode.GEO_GODSEYE
        }
        if (isNewsLike || GeoCatalog.isNewsOrReportQuery(combined)) {
            return ReportPresentationMode.NEWS_EDITORIAL
        }
        return ReportPresentationMode.STANDARD
    }

    /**
     * Returns true ONLY when the user's request itself focuses on maps, spatial hazards,
     * air/orbital tracking, coordinates, or explicit geographic inspection — NOT simply
     * because a general news article happens to mention a country name.
     */
    fun isStrictGeographicRequest(raw: String): Boolean {
        if (raw.isBlank()) return false
        if (GeoCatalog.isExplicitGodsEyeRequest(raw)) return true
        if (GeoCatalog.isPersonalOrDeviceScopeQuery(raw)) return false

        val norm = GeoCatalog.normalize(raw)
        val strongSpatialTerms = listOf(
            "mapa", "globo", "satelite", "satelites", "orbita", "iss", "radar",
            "vuelo", "vuelos", "avion", "aviones", "trafico aereo", "cabina",
            "sismo", "sismos", "terremoto", "terremotos", "earthquake",
            "incendio", "incendios", "firms", "volcan", "huracan", "tormenta",
            "lanzamiento", "cohete", "spacex", "coordenada", "coordenadas",
            "frontera", "fronteras", "geopolit", "geografic", "donde queda",
            "donde esta", "ubicacion de", "territorio"
        )
        if (strongSpatialTerms.any { norm.contains(it) }) return true

        val hasNewsSignal = GeoCatalog.isNewsOrReportQuery(raw)
        val hasRegion = GeoCatalog.findRegionInText(raw) != null
        // A bare geographic briefing mentioning a region WITHOUT asking for generic news stays on God's Eye
        return hasRegion && !hasNewsSignal
    }

    fun formatEditorialDate(rawPublishedAt: String, fallbackEpochMs: Long): String {
        val outFmt = SimpleDateFormat("MMMM d yyyy", Locale("es", "ES"))
        val clean = rawPublishedAt.trim()
        if (clean.isNotEmpty()) {
            for (pattern in RSS_DATE_PATTERNS) {
                val parsed = runCatching {
                    SimpleDateFormat(pattern, Locale.ENGLISH).parse(clean)
                }.getOrNull()
                if (parsed != null) {
                    return outFmt.format(parsed).replaceFirstChar { it.titlecase(Locale("es", "ES")) }
                }
            }
        }
        return outFmt.format(Date(fallbackEpochMs)).replaceFirstChar { it.titlecase(Locale("es", "ES")) }
    }

    fun formatSourceRibbon(eyebrow: String, fallbackTitle: String): String {
        val clean = eyebrow.trim()
        val mapped = when (clean.lowercase(Locale.ROOT)) {
            "duckduckgo_html" -> "ACTUALIDAD"
            "news_rss", "feed_rss" -> "NOTICIAS"
            "wikipedia_api" -> "ARCHIVO"
            "informe cine" -> "CRÓNICA"
            "god's eye cine" -> "GEOGRÁFICO"
            "extract" -> "ARTÍCULO"
            else -> clean.ifBlank { fallbackTitle }
        }
        return mapped
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(22)
            .uppercase(Locale("es", "ES"))
    }

    /** Picks a bold single watermark word from the active slide headline/title. */
    fun extractWatermarkWord(headline: String, fallbackEyebrow: String): String {
        val tokens = headline
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .split(Regex("\\s+"))
            .map { it.trim() }
            .filter { it.length >= 4 && it.lowercase(Locale.ROOT) !in SPANISH_STOP_WORDS }
        val chosen = tokens.maxByOrNull { it.length.coerceAtMost(11) }
            ?: fallbackEyebrow.replace(Regex("[^\\p{L}\\p{N}]"), "").takeIf { it.length >= 3 }
            ?: "Crónica"
        return chosen.lowercase(Locale("es", "ES")).take(12)
    }

    /** Finds a clean source domain for the subtle archival citation pill. */
    fun extractDomainLabel(url: String): String {
        if (!url.startsWith("https://")) return ""
        return url.removePrefix("https://")
            .substringBefore('/')
            .removePrefix("www.")
            .take(26)
    }
}
