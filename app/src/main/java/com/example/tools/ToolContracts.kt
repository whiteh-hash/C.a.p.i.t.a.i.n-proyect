package com.example.tools

import java.util.Locale

/**
 * Single source of truth for the enumerations shared by:
 *  - the model-facing OpenRouter tool schemas (ToolSchemas),
 *  - the system prompt (PersonaContract),
 *  - the runtime argument validators and handlers (ToolBus, PersonalityEngine, CapitainViewModel).
 *
 * Every token listed here MUST be accepted by the corresponding handler. Keep this file
 * free of Android dependencies so plain JVM unit tests can validate the contracts.
 */
object ToolContracts {
    const val AUTO_MOOD = "AUTO"

    /** Canonical mood tokens accepted by `set_mood` (uppercase). */
    val canonicalMoods: List<String> = listOf(
        "NEUTRAL", "FOCUSED", "ENTHUSIASTIC", "WITTY", "CONCERNED", "PROUD", "CALM"
    )

    /** Full set of `set_mood` tokens: canonical moods plus AUTO. */
    val moodTokens: List<String> = canonicalMoods + AUTO_MOOD

    /** Spanish aliases accepted by `set_mood`, mapped to their canonical mood token. */
    val moodAliases: Map<String, String> = linkedMapOf(
        "SERENO" to "NEUTRAL",
        "CALMA" to "CALM",
        "CONCENTRADO" to "FOCUSED",
        "ENFOQUE" to "FOCUSED",
        "PENSATIVO" to "FOCUSED",
        "ANIMADO" to "ENTHUSIASTIC",
        "FELIZ" to "ENTHUSIASTIC",
        "INGENIOSO" to "WITTY",
        "ALERTA" to "CONCERNED",
        "SATISFECHO" to "PROUD",
        "NOCTURNO" to "CALM",
        "DESCANSO" to "CALM"
    )

    /** Description of the `mood` parameter, generated from the accepted tokens. */
    val setMoodSchemaDescription: String = buildString {
        append("Estados válidos: ")
        append(moodTokens.joinToString(", "))
        append(" (o equivalentes en español: ")
        append(moodAliases.keys.joinToString(", ") { it.lowercase(Locale.ROOT) })
        append(").")
    }

    /** Resolves any canonical token, Spanish alias or AUTO to its canonical token. */
    fun canonicalMoodToken(raw: String): String? {
        val upper = raw.trim().uppercase(Locale.ROOT)
        if (upper in moodTokens) return upper
        return moodAliases[upper]
    }

    /** All `mode` values implemented by CapitainViewModel.onControlGlobeCamera. */
    val globeCameraModes: List<String> = listOf(
        "focus", "open", "country_orbit", "flights_traffic", "cockpit",
        "track_iss", "follow_satellite", "zoom", "style", "shader", "reset"
    )

    val globeCameraModesDescription: String = globeCameraModes.joinToString(", ")

    /** Accepted parameter aliases for `control_globe_camera`. */
    const val GLOBE_TARGET_PARAM = "target"
    const val GLOBE_TARGET_ALIAS = "target_query"
    const val GLOBE_STYLE_PARAM = "style"
    const val GLOBE_STYLE_ALIAS = "shader"

    /** Accepted parameter aliases for `select_country`. */
    const val COUNTRY_REGION_PARAM = "region"
    const val COUNTRY_REGION_ALIAS = "country_code"
}
