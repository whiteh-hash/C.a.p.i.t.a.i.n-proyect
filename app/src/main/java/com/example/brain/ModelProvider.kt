package com.example.brain

/**
 * Proveedores de modelo seleccionables por el usuario. Todos hablan la API de chat
 * compatible con OpenAI (/chat/completions con Bearer). Solo OpenRouter tiene catálogo
 * dinámico de modelos gratuitos y failover entre ellos; el resto usa el modelo elegido.
 */
enum class ModelProvider(
    val id: String,
    val label: String,
    val baseUrl: String,
    val defaultModel: String,
    val suggestedModels: List<String>,
    val note: String
) {
    OPENROUTER(
        id = "openrouter",
        label = "OpenRouter",
        baseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "openrouter/free",
        suggestedModels = emptyList(), // usa OpenRouterClient.TOOL_MODEL_FAILOVER_POOL
        note = "Agregador. Modo «Auto failover» rota entre modelos :free y puede pasar a modelos de pago si eliges uno."
    ),
    XAI(
        id = "xai",
        label = "Grok (xAI)",
        baseUrl = "https://api.x.ai/v1",
        defaultModel = "grok-4.3",
        suggestedModels = listOf("grok-4.3", "grok-4.7"),
        note = "Sin nivel gratuito: requiere crédito prepagado en console.x.ai. grok-4.3 es la opción más barata (≈ $1.25 / $2.50 por millón de tokens, entrada/salida)."
    ),
    NVIDIA(
        id = "nvidia",
        label = "NVIDIA NIM",
        baseUrl = "https://integrate.api.nvidia.com/v1",
        defaultModel = "meta/llama-3.3-70b-instruct",
        suggestedModels = listOf("meta/llama-3.3-70b-instruct"),
        note = "Gratis solo para prototipado, con límite de tasa no publicado. Sus términos prohíben producción y NVIDIA registra entradas y salidas para mejorar sus productos: no uses datos personales reales."
    ),
    MISTRAL(
        id = "mistral",
        label = "Mistral",
        baseUrl = "https://api.mistral.ai/v1",
        defaultModel = "mistral-small-latest",
        suggestedModels = listOf("mistral-small-latest", "mistral-large-latest"),
        note = "Desde noviembre de 2026 las fuentes indican que el modo gratuito no incluye API (HTTP 402 hasta activar pago). Verifica tu cupo en la consola de Mistral antes de depender de él."
    );

    val isOpenRouter: Boolean get() = this == OPENROUTER
    val chatUrl: String get() = "$baseUrl/chat/completions"
    val modelsUrl: String get() = "$baseUrl/models"

    companion object {
        fun fromId(raw: String?): ModelProvider =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: OPENROUTER
    }
}
