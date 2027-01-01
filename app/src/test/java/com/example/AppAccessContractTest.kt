package com.example

import com.example.tools.ConsentCategory
import com.example.tools.ToolSchemas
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
        val names = ToolSchemas.allToolNames()
        assertFalse(names.any { it.contains("grant") && it.startsWith("app_") })
        assertFalse(names.contains("app_set_grant"))
        assertFalse(names.contains("app_set_level"))
    }

    @Test
    fun appTools_areAdvertisedOnlyWithAppAccessConsent() {
        val withoutConsent = ToolSchemas.getActiveToolNames(emptySet(), shizukuConnected = true, shodanEnabled = false)
        assertTrue(withoutConsent.none { it in appTools })

        val withConsent = ToolSchemas.getActiveToolNames(setOf(ConsentCategory.APP_ACCESS.id), shizukuConnected = false, shodanEnabled = false)
        assertTrue(appTools.all { it in withConsent })
    }
}
