package com.example.brain

import com.example.tools.ToolContracts

enum class CapitainMood(
    val label: String,
    val promptTone: String,
    val speechRateOffset: Float,
    val speechPitchOffset: Float,
    val accentHex: Long
) {
    NEUTRAL(
        label = "Sereno",
        promptTone = "Tono sereno, firme y ejecutivo. Preciso, calmado y directo.",
        speechRateOffset = 0.0f,
        speechPitchOffset = 0.0f,
        accentHex = 0xFF00D4FFL
    ),
    FOCUSED(
        label = "Concentrado",
        promptTone = "Fase analítica de alta concentración. Prioriza datos verificados, claridad estructural y cero distracciones.",
        speechRateOffset = 0.05f,
        speechPitchOffset = -0.02f,
        accentHex = 0xFF38BDF8L
    ),
    ENTHUSIASTIC(
        label = "Animado",
        promptTone = "Fase animada y energética. Muestras entusiasmo contenido y buen ritmo sin exagerar ni usar emojis.",
        speechRateOffset = 0.08f,
        speechPitchOffset = 0.04f,
        accentHex = 0xFF22E5A8L
    ),
    WITTY(
        label = "Ingenioso",
        promptTone = "Fase ingeniosa con ironía fina y elegancia seca. Breve y agudo, nunca infantil.",
        speechRateOffset = 0.04f,
        speechPitchOffset = 0.02f,
        accentHex = 0xFF818CF8L
    ),
    CONCERNED(
        label = "Alerta",
        promptTone = "Fase protectora y cautelosa. Hablas con firmeza clara, adviertes riesgos o fallos reales y propones el siguiente paso seguro.",
        speechRateOffset = -0.04f,
        speechPitchOffset = -0.04f,
        accentHex = 0xFFFFB020L
    ),
    PROUD(
        label = "Satisfecho",
        promptTone = "Fase de satisfacción contenida tras resolver algo con precisión. Breve toque de confianza serena.",
        speechRateOffset = 0.02f,
        speechPitchOffset = 0.01f,
        accentHex = 0xFF00F0D0L
    ),
    CALM(
        label = "Nocturno",
        promptTone = "Fase nocturna calmada. Frases más cortas, voz suave y relajada para no fatigar.",
        speechRateOffset = -0.08f,
        speechPitchOffset = -0.05f,
        accentHex = 0xFF60A5FAL
    )
}

data class ResearchTelemetry(
    val query: String = "",
    val phase: String = "",
    val sourcesFound: Int = 0,
    val imagesFound: Int = 0,
    val pagesExtracted: Int = 0,
    val latestSourceTitle: String = "",
    val activeModel: String = "",
    val startedAtMillis: Long = 0L
) {
    fun elapsedSeconds(nowMillis: Long = System.currentTimeMillis()): Int {
        if (startedAtMillis <= 0L) return 0
        return ((nowMillis - startedAtMillis) / 1000L).toInt().coerceAtLeast(1)
    }
}

/**
 * Mood state is driven by the model via the `set_mood` tool (or explicit user override).
 * Hardware/error states only provide factual baseline fallback when the model has not set a mood.
 */
object PersonalityEngine {
    /** Resolves canonical tokens and Spanish aliases declared in [ToolContracts]. */
    fun fromModelName(raw: String): CapitainMood? {
        return when (ToolContracts.canonicalMoodToken(raw)) {
            "NEUTRAL" -> CapitainMood.NEUTRAL
            "FOCUSED" -> CapitainMood.FOCUSED
            "ENTHUSIASTIC" -> CapitainMood.ENTHUSIASTIC
            "WITTY" -> CapitainMood.WITTY
            "CONCERNED" -> CapitainMood.CONCERNED
            "PROUD" -> CapitainMood.PROUD
            "CALM" -> CapitainMood.CALM
            else -> null
        }
    }

    fun resolveBaselineMood(
        currentMood: CapitainMood,
        manualOverride: CapitainMood? = null,
        isError: Boolean = false,
        lowBattery: Boolean = false
    ): CapitainMood {
        if (manualOverride != null) return manualOverride
        if (isError || lowBattery) return CapitainMood.CONCERNED
        return currentMood
    }
}
