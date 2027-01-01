package com.example

import com.example.tools.ConsentCategory
import com.example.tools.ToolSchemas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The model must never be able to change app profiles, and the app tools need APP_ACCESS consent. */
class AppAccessContractTest {

    private val appTools = setOf(
        "app_list", "app_get_grant", "app_open", "app_read_screen",
        "app_click", "app_type", "app_scroll", "app_back"
    )

    @Test
    fun noToolCanWriteAppProfiles() {
        // Exact allow-list of app_* tools: any new write-capable tool must be a deliberate change here.
        val names = ToolSchemas.allToolNames()
        assertEquals(appTools, names.filter { it.startsWith("app_") }.toSet())
        assertFalse(names.any { it.startsWith("app_") && (it.contains("set") || it.startsWith("app_grant") || it.startsWith("app_revoke")) })
    }

    @Test
    fun appTools_areAdvertisedOnlyWithAppAccessConsent() {
        val withoutConsent = ToolSchemas.getActiveToolNames(emptySet(), shizukuConnected = true, shodanEnabled = false)
        assertTrue(withoutConsent.none { it in appTools })

        val withConsent = ToolSchemas.getActiveToolNames(setOf(ConsentCategory.APP_ACCESS.id), shizukuConnected = false, shodanEnabled = false)
        assertTrue(appTools.all { it in withConsent })
    }
}
