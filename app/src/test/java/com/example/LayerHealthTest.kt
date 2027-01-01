package com.example

import com.example.godseye.GodsEyeLayer
import com.example.godseye.LayerHealth
import com.example.godseye.LayerHealthPolicy
import com.example.godseye.LayerStatus
import com.example.godseye.lastSuccessfulUpdate
import org.junit.Assert.assertEquals
import org.junit.Test

class LayerHealthTest {

    private val now = 1_000_000L
    private val ttl = 10_000L

    private fun ok(count: Int = 3, fetchedAt: Long = now - 1_000L) = LayerStatus(
        layer = GodsEyeLayer.QUAKES, count = count, ok = true, fetchedAtMs = fetchedAt
    )

    private fun failed() = LayerStatus(layer = GodsEyeLayer.QUAKES, ok = false, note = "HTTP 500")

    @Test
    fun loadingWinsOverEverything() {
        assertEquals(LayerHealth.LOADING, LayerHealthPolicy.classify(ok(), true, true, now, ttl))
    }

    @Test
    fun missingStatusIsAvailableNotUpdated() {
        assertEquals(LayerHealth.AVAILABLE, LayerHealthPolicy.classify(null, false, true, now, ttl))
    }

    @Test
    fun freshSuccessIsUpdated() {
        assertEquals(LayerHealth.UPDATED, LayerHealthPolicy.classify(ok(), false, true, now, ttl))
    }

    @Test
    fun oldSuccessIsStale() {
        assertEquals(LayerHealth.STALE, LayerHealthPolicy.classify(ok(fetchedAt = now - ttl - 1), false, true, now, ttl))
    }

    @Test
    fun successWithoutKnownTimeIsNotClaimedAsUpdated() {
        assertEquals(LayerHealth.AVAILABLE, LayerHealthPolicy.classify(ok(fetchedAt = 0L), false, true, now, ttl))
    }

    @Test
    fun zeroItemsIsNoDataInRegion() {
        assertEquals(LayerHealth.NO_DATA, LayerHealthPolicy.classify(ok(count = 0), false, true, now, ttl))
    }

    @Test
    fun failureWithoutNetworkIsOffline() {
        assertEquals(LayerHealth.OFFLINE, LayerHealthPolicy.classify(failed(), false, false, now, ttl))
    }

    @Test
    fun failureWithNetworkIsProviderError() {
        assertEquals(LayerHealth.PROVIDER_ERROR, LayerHealthPolicy.classify(failed(), false, true, now, ttl))
    }

    @Test
    fun updateMarkAdvancesOnlyWhenSomeLayerSucceeded() {
        val allFailed = mapOf(GodsEyeLayer.QUAKES to failed())
        assertEquals(500L, lastSuccessfulUpdate(allFailed, nowMs = 900L, previousMs = 500L))
        val mixed = allFailed + (GodsEyeLayer.FIRES to ok())
        assertEquals(900L, lastSuccessfulUpdate(mixed, nowMs = 900L, previousMs = 500L))
    }
}
