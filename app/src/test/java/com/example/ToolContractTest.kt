package com.example

import com.example.brain.PersonalityEngine
import com.example.tools.ConsentCategory
import com.example.tools.ToolContracts
import com.example.tools.ToolSchemas
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Contract tests ensuring the model-facing tool catalog is coherent and executable. */
class ToolContractTest {

    private fun schemaNames(consents: Set<String>, shizuku: Boolean): List<String> {
        val array = ToolSchemas.buildOpenRouterToolsSchema(consents, shizuku)
        return (0 until array.length()).map {
            array.getJSONObject(it).getJSONObject("function").getString("name")
        }
    }

    private fun schemaFor(name: String, consents: Set<String>, shizuku: Boolean): JSONObject {
        val array = ToolSchemas.buildOpenRouterToolsSchema(consents, shizuku)
        for (i in 0 until array.length()) {
            val fn = array.getJSONObject(i).getJSONObject("function")
            if (fn.getString("name") == name) return fn
        }
        throw AssertionError("Schema not found: $name")
    }

    private fun allConsents(): Set<String> = ConsentCategory.entries.map { it.id }.toSet()

    @Test
    fun activeToolNames_alwaysMatchOpenRouterSchemas() {
        val consentSets = listOf(emptySet<String>()) + ConsentCategory.entries.map { setOf(it.id) } + listOf(allConsents())
        for (consents in consentSets) {
            for (shizuku in listOf(false, true)) {
                assertEquals(
                    "Mismatch for consents=$consents shizuku=$shizuku",
                    schemaNames(consents, shizuku),
                    ToolSchemas.getActiveToolNames(consents, shizuku)
                )
            }
        }
    }

    @Test
    fun shizukuDisconnected_neverExposesPrivilegedTools() {
        val allGranted = allConsents()
        val offline = schemaNames(allGranted, shizukuConnected = false)
        val online = schemaNames(allGranted, shizukuConnected = true)

        assertEquals(57, offline.size)
        assertEquals(95, online.size)
        assertTrue(online.containsAll(offline))
        assertEquals(online - offline.toSet(), setOf(
            "set_brightness", "set_dnd", "get_system_setting", "set_system_setting",
            "toggle_dark_mode", "set_animation_speed", "set_screen_timeout",
            "set_auto_rotate", "set_font_scale",
            "toggle_wifi", "toggle_bluetooth", "set_mobile_data", "set_nfc",
            "set_low_power", "set_stay_awake", "set_airplane_mode",
            "battery_whitelist", "set_standby_bucket",
            "stop_app", "kill_background_app", "set_app_enabled", "get_app_info",
            "get_foreground_app", "get_battery_info", "get_system_telemetry",
            "list_running_tasks", "get_ui_dump", "capture_screen_meta",
            "input_tap", "input_swipe", "input_keyevent", "input_text",
            "type_text_smart", "press_nav_key",
            "grant_permission", "revoke_permission", "set_appops", "get_app_permissions"
        ))
        assertEquals(95, ToolSchemas.allToolNames().size)
    }

    @Test
    fun everyToolSchema_hasValidJsonSchemaShape() {
        val array = ToolSchemas.buildOpenRouterToolsSchema(allConsents(), shizukuConnected = true)
        val seen = mutableSetOf<String>()
        for (i in 0 until array.length()) {
            val fn = array.getJSONObject(i).getJSONObject("function")
            assertEquals("function", array.getJSONObject(i).getString("type"))
            val name = fn.getString("name")
            assertTrue("Duplicate tool name: $name", seen.add(name))
            assertTrue(fn.getString("description").isNotBlank())
            val params = fn.getJSONObject("parameters")
            assertEquals("object", params.getString("type"))
            val props = params.getJSONObject("properties")
            val required = params.getJSONArray("required")
            for (r in 0 until required.length()) {
                val key = required.getString(r)
                assertTrue("required '$key' missing from properties of '$name'", props.has(key))
                assertEquals("object", params.getString("type"))
                assertTrue(props.getJSONObject(key).getString("type") in setOf("string", "integer", "boolean"))
            }
        }
    }

    @Test
    fun setMood_schemaValuesAreAcceptedByRuntime() {
        val description = schemaFor("set_mood", emptySet(), false)
            .getJSONObject("parameters").getJSONObject("properties")
            .getJSONObject("mood").getString("description")

        for (token in ToolContracts.moodTokens) {
            assertTrue("Missing canonical mood $token in schema", description.contains(token))
            assertNotNull("Runtime rejects canonical mood $token", ToolContracts.canonicalMoodToken(token))
        }
        for (alias in ToolContracts.moodAliases.keys) {
            assertTrue("Missing alias $alias in schema", description.contains(alias.lowercase()))
            assertNotNull("Runtime rejects alias $alias", ToolContracts.canonicalMoodToken(alias))
        }
        for (oldSchemaValue in listOf("calma", "feliz", "alerta", "pensativo", "enfoque", "descanso")) {
            assertTrue("Regression: old schema value $oldSchemaValue rejected", ToolContracts.canonicalMoodToken(oldSchemaValue) != null)
        }
        for (canonical in ToolContracts.canonicalMoods) {
            assertNotNull("PersonalityEngine rejects $canonical", PersonalityEngine.fromModelName(canonical))
        }
        assertFalse("AUTO must not be mapped to a CapitainMood", PersonalityEngine.fromModelName(ToolContracts.AUTO_MOOD) != null)
    }

    @Test
    fun globeCamera_schemaModesMatchImplementedModes() {
        val params = schemaFor("control_globe_camera", emptySet(), false).getJSONObject("parameters")
        val properties = params.getJSONObject("properties")
        val modeDescription = properties.getJSONObject("mode").getString("description")
        val documentedModes = modeDescription.split(", ").map { it.trim() }.toSet()
        assertEquals(ToolContracts.globeCameraModes.toSet(), documentedModes)
        assertTrue(properties.getJSONObject("target").getString("description").contains(ToolContracts.GLOBE_TARGET_ALIAS))
        assertTrue(properties.getJSONObject("style").getString("description").contains(ToolContracts.GLOBE_STYLE_ALIAS))
    }

    @Test
    fun selectCountry_schemaDeclaresOnlyImplementedParameters() {
        val properties = schemaFor("select_country", emptySet(), false)
            .getJSONObject("parameters").getJSONObject("properties")
        assertEquals(
            setOf("region", "lock_region", "zoom_level"),
            (0 until properties.length()).map { properties.names().getString(it) }.toSet()
        )
    }
}
