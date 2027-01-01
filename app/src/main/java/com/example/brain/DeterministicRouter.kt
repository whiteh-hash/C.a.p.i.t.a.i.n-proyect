package com.example.brain

import java.util.Locale

/**
 * Result of matching an instant, unambiguous local control command.
 * All other intent (search, reports, maps, layers, country, camera, apps,
 * media search, Ubuntu/shell, notes, tasks, mood, etc.) MUST go to the model.
 */
sealed interface DeterministicMatch {
    /** Stop ongoing speech, listening, active jobs, and media playback. */
    data object StopAll : DeterministicMatch

    /** Immediately silence voice/TTS output without closing content. */
    data object SilenceVoice : DeterministicMatch

    /** Adjust media volume immediately (percent 0..100, or relative delta step). */
    data class SetVolume(val percent: Int? = null, val deltaStep: Int = 0) : DeterministicMatch

    /** Close active report/overlay/window immediately. */
    data class Close(val scope: CloseScope = CloseScope.ALL) : DeterministicMatch
}

enum class CloseScope {
    ALL,
    REPORT,
    WINDOW
}

/**
 * Intentionally minimal router that ONLY intercepts instant, crystal-clear
 * control orders: parar (stop), silencio (mute), volumen (volume), cerrar (close).
 * Everything else returns null so the model decides tools, wording, layers,
 * country, camera, briefing order, and mood.
 */
object DeterministicRouter {
    private val wakePrefixRegex = Regex(
        """^(?:oye\s+)?(?:capit[aá]n|capitaine)[,:\s]+""",
        RegexOption.IGNORE_CASE
    )
    private val trailingPoliteRegex = Regex(
        """[,:\s]+(?:por\s+favor|porfa|ya|ahora|gracias)\s*[.!?]*$""",
        RegexOption.IGNORE_CASE
    )
    private val punctuationTrimRegex = Regex("""^[¡!¿?,.\s]+|[¡!¿?,.\s]+$""")

    private val exactStop = setOf(
        "parar", "para", "alto", "stop", "detener", "deten", "detén",
        "detente", "basta", "para todo", "deten todo", "detén todo",
        "cancela", "cancelar", "cancela todo", "abortar", "aborta"
    )

    private val exactSilence = setOf(
        "silencio", "silencia", "silenciar", "silenciate", "silénciate",
        "callate", "cállate", "calla", "mute", "mutear", "mutea",
        "sin sonido", "quita el sonido", "apaga la voz", "deja de hablar",
        "shh", "shhh"
    )

    private val volumeAbsoluteRegex = Regex(
        """^(?:pon(?:er)?\s+)?(?:el\s+)?volumen\s+(?:al?\s+|en\s+)?(\d{1,3})\s*(?:%|por\s*ciento)?$""",
        RegexOption.IGNORE_CASE
    )
    private val volumeShortAbsoluteRegex = Regex(
        """^(\d{1,3})\s*(?:%|por\s*ciento)\s+(?:de\s+)?volumen$""",
        RegexOption.IGNORE_CASE
    )
    private val volumeUpRegex = Regex(
        """^(?:sube|subir|aumenta|más|mas)\s+(?:el\s+)?volumen(?:\s+un\s+poco)?$""",
        RegexOption.IGNORE_CASE
    )
    private val volumeDownRegex = Regex(
        """^(?:baja|bajar|reduce|menos)\s+(?:el\s+)?volumen(?:\s+un\s+poco)?$""",
        RegexOption.IGNORE_CASE
    )
    private val volumeMaxRegex = Regex(
        """^(?:volumen\s+(?:al\s+)?m[aá]ximo|m[aá]ximo\s+volumen|todo\s+el\s+volumen)$""",
        RegexOption.IGNORE_CASE
    )
    private val volumeMinRegex = Regex(
        """^(?:volumen\s+(?:al\s+)?m[ií]nimo|m[ií]nimo\s+volumen|volumen\s+(?:en\s+)?cero|sin\s+volumen)$""",
        RegexOption.IGNORE_CASE
    )

    private val exactCloseAll = setOf(
        "cerrar", "cierra", "salir", "sal", "cerrar todo", "cierra todo",
        "oculta todo", "ocultar todo", "limpia la pantalla", "limpiar pantalla"
    )
    private val exactCloseReport = setOf(
        "cierra el informe", "cerrar informe", "cerrar el informe",
        "cierra el reporte", "cerrar reporte", "cerrar el reporte",
        "cierra el mapa", "cerrar mapa", "cerrar el mapa",
        "cierra el globo", "cerrar globo"
    )
    private val exactCloseWindow = setOf(
        "cierra la ventana", "cerrar ventana", "cerrar la ventana",
        "cierra ventanas", "cierra las ventanas", "cierra todas las ventanas",
        "cerrar todas las ventanas"
    )

    fun tryMatch(rawInput: String): DeterministicMatch? {
        val cleaned = rawInput
            .trim()
            .replace(wakePrefixRegex, "")
            .replace(trailingPoliteRegex, "")
            .replace(punctuationTrimRegex, "")
            .replace(Regex("""\s+"""), " ")
            .lowercase(Locale.ROOT)
            .trim()

        if (cleaned.isEmpty()) return null

        // 1. Parar / Stop
        if (cleaned in exactStop) {
            return DeterministicMatch.StopAll
        }

        // 2. Silencio / Mute
        if (cleaned in exactSilence) {
            return DeterministicMatch.SilenceVoice
        }

        // 3. Volumen / Volume
        volumeMaxRegex.matchEntire(cleaned)?.let {
            return DeterministicMatch.SetVolume(percent = 100)
        }
        volumeMinRegex.matchEntire(cleaned)?.let {
            return DeterministicMatch.SetVolume(percent = 0)
        }
        volumeAbsoluteRegex.matchEntire(cleaned)?.let { m ->
            val pct = m.groupValues[1].toIntOrNull()?.coerceIn(0, 100) ?: return null
            return DeterministicMatch.SetVolume(percent = pct)
        }
        volumeShortAbsoluteRegex.matchEntire(cleaned)?.let { m ->
            val pct = m.groupValues[1].toIntOrNull()?.coerceIn(0, 100) ?: return null
            return DeterministicMatch.SetVolume(percent = pct)
        }
        if (volumeUpRegex.matches(cleaned)) {
            return DeterministicMatch.SetVolume(deltaStep = 15)
        }
        if (volumeDownRegex.matches(cleaned)) {
            return DeterministicMatch.SetVolume(deltaStep = -15)
        }

        // 4. Cerrar / Close
        if (cleaned in exactCloseAll) {
            return DeterministicMatch.Close(CloseScope.ALL)
        }
        if (cleaned in exactCloseReport) {
            return DeterministicMatch.Close(CloseScope.REPORT)
        }
        if (cleaned in exactCloseWindow) {
            return DeterministicMatch.Close(CloseScope.WINDOW)
        }

        // Everything else MUST be decided by the model.
        return null
    }
}
