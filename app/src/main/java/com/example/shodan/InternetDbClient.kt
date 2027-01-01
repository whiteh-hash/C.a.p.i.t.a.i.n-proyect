package com.example.shodan

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Client for Shodan InternetDB (https://internetdb.shodan.io), the free, keyless
 * endpoint that returns open ports, CPEs, hostnames, tags and CVEs for ONE IPv4.
 * Data is refreshed roughly weekly. Read-only: no scanning, no banners.
 */
class InternetDbClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
) {
    companion object {
        const val MAX_IPS_PER_CALL = 10
        private const val BASE = "https://internetdb.shodan.io/"
        private val IPV4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")

        /** Returns the normalized IPv4 if it is a syntactically valid, routable public address; null otherwise. */
        fun normalizePublicIpv4(raw: String): String? {
            val m = IPV4.matchEntire(raw.trim()) ?: return null
            val o = m.groupValues.drop(1).map { it.toIntOrNull() ?: return null }
            if (o.any { it !in 0..255 }) return null
            val (a, b) = o[0] to o[1]
            val isPrivateOrSpecial = a == 0 || a == 10 || a == 127 || a >= 224 ||
                (a == 100 && b in 64..127) ||
                (a == 169 && b == 254) ||
                (a == 172 && b in 16..31) ||
                (a == 192 && b == 168) ||
                (a == 192 && b == 0) ||
                (a == 198 && b in 18..19)
            return if (isPrivateOrSpecial) null else o.joinToString(".")
        }
    }

    /**
     * Looks up a batch of public IPv4 addresses. Each result is returned as-is
     * (found/ports/cpes/hostnames/tags/vulns), so the model can compose its own answer.
     */
    suspend fun lookupMany(ips: List<String>): JSONObject = withContext(Dispatchers.IO) {
        val results = JSONArray()
        for (ip in ips.take(MAX_IPS_PER_CALL)) {
            results.put(lookupOne(ip))
        }
        JSONObject()
            .put("source", "Shodan InternetDB (gratuito, sin clave)")
            .put("update_frequency", "semanal")
            .put("limits", "Solo puertos, CPE, hostnames, tags y CVE. Sin banners ni capturas.")
            .put("results", results)
    }

    private fun lookupOne(ip: String): JSONObject {
        val normalized = normalizePublicIpv4(ip)
            ?: return JSONObject().put("ip", ip).put("found", false).put("error", "IP no válida o no pública")
        return runCatching {
            val request = Request.Builder().url(BASE + normalized).get().build()
            client.newCall(request).execute().use { resp ->
                when {
                    resp.code == 404 -> JSONObject().put("ip", normalized).put("found", false)
                        .put("note", "Sin datos en InternetDB para esta IP")
                    !resp.isSuccessful -> JSONObject().put("ip", normalized).put("found", false)
                        .put("error", "InternetDB respondió HTTP ${resp.code}")
                    else -> {
                        val body = JSONObject(resp.body?.string().orEmpty())
                        JSONObject()
                            .put("ip", normalized)
                            .put("found", true)
                            .put("ports", body.optJSONArray("ports") ?: JSONArray())
                            .put("cpes", body.optJSONArray("cpes") ?: JSONArray())
                            .put("hostnames", body.optJSONArray("hostnames") ?: JSONArray())
                            .put("tags", body.optJSONArray("tags") ?: JSONArray())
                            .put("vulns", body.optJSONArray("vulns") ?: JSONArray())
                    }
                }
            }
        }.getOrElse { e ->
            JSONObject().put("ip", normalized).put("found", false)
                .put("error", "Fallo de red: ${e.message?.take(120) ?: "desconocido"}")
        }
    }

    /** Returns the device's current public IPv4 via a plain-text echo service, or null. */
    suspend fun devicePublicIpv4(): String? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url("https://api.ipify.org").get().build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) null else normalizePublicIpv4(resp.body?.string().orEmpty())
            }
        }.getOrNull()
    }
}
