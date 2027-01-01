package com.example.godseye

/** Estado visible de una capa, derivado de su último intento de carga. */
enum class LayerHealth(val label: String) {
    AVAILABLE("Disponible"),
    LOADING("Cargando"),
    UPDATED("Actualizado"),
    STALE("Desactualizado"),
    OFFLINE("Sin conexión"),
    PROVIDER_ERROR("Error de proveedor"),
    NO_DATA("Sin datos para la región")
}

object LayerHealthPolicy {
    /**
     * Regla pura: no declara "Actualizado" sin una fecha de obtención conocida, y
     * distingue fallo de red (sin conexión) de fallo del proveedor.
     */
    fun classify(
        status: LayerStatus?,
        loading: Boolean,
        networkAvailable: Boolean,
        nowMs: Long,
        ttlMs: Long
    ): LayerHealth {
        if (loading) return LayerHealth.LOADING
        if (status == null) return LayerHealth.AVAILABLE
        if (!status.ok) {
            return if (!networkAvailable) LayerHealth.OFFLINE else LayerHealth.PROVIDER_ERROR
        }
        if (status.count == 0) return LayerHealth.NO_DATA
        if (status.fetchedAtMs <= 0L) return LayerHealth.AVAILABLE
        return if (nowMs - status.fetchedAtMs > ttlMs) LayerHealth.STALE else LayerHealth.UPDATED
    }
}

/**
 * La marca "Datos actualizados" solo avanza si al menos una capa obtuvo datos nuevos.
 * Evita mostrar como actualizado un refresco en el que todas las fuentes fallaron.
 */
fun lastSuccessfulUpdate(
    statuses: Map<GodsEyeLayer, LayerStatus>,
    nowMs: Long,
    previousMs: Long
): Long = if (statuses.values.any { it.ok }) nowMs else previousMs
