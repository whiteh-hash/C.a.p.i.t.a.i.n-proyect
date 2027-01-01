package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertTrue("Expected non-blank app_name", appName.isNotBlank())
  }

  @Test
  fun `toolSchemas buildOpenRouter includes launch_app without shizuku`() {
    val schemaArr = com.example.tools.ToolSchemas.buildOpenRouterToolsSchema(
      consentedCategories = emptySet(),
      shizukuConnected = false
    )
    val names = (0 until schemaArr.length()).map {
      schemaArr.getJSONObject(it).getJSONObject("function").getString("name")
    }
    assertTrue("Expected open_in_app_window in schema: $names", names.contains("open_in_app_window"))
    assertTrue("Expected launch_app in schema: $names", names.contains("launch_app"))
  }

  @Test
  fun `systemPrompt tool guidance matches schemas and runtime`() {
    val prompt = com.example.brain.PersonaContract.buildSystemPrompt(
      shizukuSnapshot = com.example.shizuku.ShizukuSnapshot(),
      consentedCategoryIds = emptySet(),
      activeToolNames = com.example.tools.ToolSchemas.getActiveToolNames(emptySet(), false),
      facts = emptyList(),
      deviceModel = "Test Device",
      androidSdk = 35
    )
    for (mode in com.example.tools.ToolContracts.globeCameraModes) {
      assertTrue("Prompt missing implemented globe camera mode $mode", prompt.contains(mode))
    }
    for (token in com.example.tools.ToolContracts.moodTokens) {
      assertTrue("Prompt missing mood token $token", prompt.contains(token))
    }
    val selectCountryLine = prompt.lineSequence().first { it.contains("select_country (") }
    assertFalse("Prompt still advertises removed country_code parameter", selectCountryLine.contains("country_code"))
    assertTrue(selectCountryLine.contains("region"))
  }

  @Test
  fun `systemPrompt active tools list matches schemas with all consents`() {
    val allConsents = com.example.tools.ConsentCategory.entries.map { it.id }.toSet()
    for (shizukuConnected in listOf(false, true)) {
      val active = com.example.tools.ToolSchemas.getActiveToolNames(allConsents, shizukuConnected)
      val snapshot = com.example.shizuku.ShizukuSnapshot(
        status = if (shizukuConnected) {
          com.example.shizuku.ShizukuBridgeStatus.CONNECTED_USERSERVICE
        } else {
          com.example.shizuku.ShizukuBridgeStatus.NOT_RUNNING
        }
      )
      val prompt = com.example.brain.PersonaContract.buildSystemPrompt(
        shizukuSnapshot = snapshot,
        consentedCategoryIds = allConsents,
        activeToolNames = active,
        facts = emptyList(),
        deviceModel = "Test Device",
        androidSdk = 35
      )
      assertTrue(prompt.contains("- Herramientas disponibles ahora: ${active.joinToString(", ")}"))
    }
  }

  @Test
  fun `shodanEngine redacts secrets from banners`() {
    val engine = com.example.shodan.ShodanEngine { "test-key" }
    val clean = engine.redactSecrets(
      "HTTP/1.1 200 OK\r\npassword: supersecret\r\nAuthorization: Bearer abc.def123\r\n"
    )
    assertFalse(clean.contains("supersecret"))
    assertFalse(clean.contains("abc.def123"))
    assertTrue(clean.contains("[REDACTADO]"))
  }

  @Test
  fun `shodanEngine blocks credential harvesting queries`() {
    val engine = com.example.shodan.ShodanEngine { "test-key" }
    val result = kotlinx.coroutines.runBlocking { engine.search("password admin") }
    assertTrue(result.isFailure)
    assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("política"))
  }

  @Test
  fun `shodanEngine builds top-left bottom-right geo bbox for regions`() {
    val engine = com.example.shodan.ShodanEngine { "test-key" }
    val emptyOutline = emptyList<Pair<Double, Double>>()
    fun region(code: String, bbox: List<Double>) = com.example.godseye.GeoRegion(
      code = code,
      name = code,
      aliases = emptyList(),
      lat = 0.0,
      lon = 0.0,
      zoom = 1f,
      bbox = bbox,
      outline = emptyOutline
    )
    assertEquals(
      "geo:19.900,-74.500,17.500,-68.300",
      engine.regionalGeoFilter(region("DO", listOf(-74.5, 17.5, -68.3, 19.9)))
    )
    assertEquals(null, engine.regionalGeoFilter(region("WORLD", listOf(-180.0, -85.0, 180.0, 85.0))))
    assertEquals(null, engine.regionalGeoFilter(region("BAD", listOf(10.0, 20.0, 0.0, 5.0))))
  }
}
