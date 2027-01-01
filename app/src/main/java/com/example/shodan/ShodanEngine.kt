package com.example.shodan

import com.example.godseye.GeoRegion
import com.example.godseye.GodsEyeEntity
import com.example.godseye.GodsEyeLayer
import com.example.godseye.LayerStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class ShodanApiInfo(
    val plan: String,
    val queryCredits: Int,
    val scanCredits: Int,
    val unlocked: Boolean,
    val rateLimit: Int
) {
    val summary: String
        get() = "Plan $plan · créditos de consulta: $queryCredits · desbloqueado: $unlocked"
}

/**
 * Defensive, read-only Shodan API client.
 *
 * Safety contract:
 *  - Uses the user's own API key from [SecureTokenStore] (never bundled in the APK).
 *  - Only queries public index endpoints; never invokes /shodan/scan or any active probing.
 *  - Rejects credential-harvesting and exploit-oriented queries.
 *  - Redacts secrets from banners before any text reaches the model or the 3D globe.
 *  - Never logs or returns the API key, and never fabricates results on failure.
 */
class ShodanEngine(
    private val apiKeyProvider: () -> String
) {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private data class CacheEntry(val fetchedAtMs: Long, val json: JSONObject)
    private val cache = ConcurrentHashMap<String, CacheEntry>()

    private val blockedQueryRegex = Regex(
        """(?i)\b(passw(or)?d|pwd|secret|token|api[_-]?key|credential|exploit|0day|zero.?day|ransom|brute|metasploit|reverse.?shell|dump|leak|sql.?inj|shellshock|default.?login)\b"""
    )
    private val safeIpRegex = Regex("^[a-zA-Z0-9.:-]{3,80}$")

    private val credentialAssignmentRegex = Regex(
        """(?i)(\b(?:pass(?:word|wd)?|pwd|secret|api[_-]?key|token|authorization|cookie|set-cookie)\s*[:=]\s*)[^\r\n;, ]+"""
    )
    private val authHeaderRegex = Regex("""(?i)\b(Bearer|Basic)\s+[A-Za-z0-9._~+/=-]+""")
    private val privateKeyRegex = Regex(
        """(?i)-----BEGIN [A-Z ]*PRIVATE KEY-----[\s\S]*?-----END [A-Z ]*PRIVATE KEY-----"""
    )

    suspend fun apiInfo(forceRefresh: Boolean = false): Result<ShodanApiInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val json = getJson("/api-info", emptyMap(), cacheKey = "api-info", ttlMs = 60_000L, forceRefresh = forceRefresh)
            ShodanApiInfo(
                plan = json.optString("plan", "desconocido"),
                queryCredits = json.optInt("query_credits", -1),
                scanCredits = json.optInt("scan_credits", -1),
                unlocked = json.optBoolean("unlocked", false),
                rateLimit = json.optInt("usage_rate_limit", -1)
            )
        }
    }

    suspend fun search(query: String, page: Int = 1, maxResults: Int = 10): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val safe = safeQuery(query)
            val limit = maxResults.coerceIn(1, 25)
            val safePage = page.coerceIn(1, 20)
            val raw = getJson(
                path = "/shodan/host/search",
                params = mapOf("query" to safe, "page" to safePage.toString()),
                cacheKey = "search:$safe:$safePage"
            )
            val matches = matchesArray(raw)
            val out = JSONArray()
            for (i in 0 until minOf(limit, matches.length())) {
                val item = matches.optJSONObject(i) ?: continue
                out.put(redactedHostSummary(item))
            }
            JSONObject()
                .put("total", raw.optInt("total", -1))
                .put("query", safe)
                .put("page", safePage)
                .put("matches", out)
                .put("credits_note", creditNote(safe, safePage))
                .toString()
        }
    }

    suspend fun host(ip: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val safe = safeIp(ip)
            val raw = getJson("/shodan/host/$safe", emptyMap(), cacheKey = "host:$safe")
            val location = raw.optJSONObject("location")
            val lat = location?.optDouble("latitude", Double.NaN)?.takeIf { it.isFinite() }
                ?: raw.optDouble("latitude", Double.NaN).takeIf { it.isFinite() }
            val lon = location?.optDouble("longitude", Double.NaN)?.takeIf { it.isFinite() }
                ?: raw.optDouble("longitude", Double.NaN).takeIf { it.isFinite() }
            JSONObject()
                .put("ip", ipString(raw, safe))
                .put("country", location?.optString("country_name", "")?.ifBlank { raw.optString("country_name", raw.optString("country", "")) } ?: raw.optString("country_name", ""))
                .put("city", location?.optString("city", "")?.ifBlank { raw.optString("city", "") } ?: raw.optString("city", ""))
                .apply {
                    if (lat != null) put("latitude", lat)
                    if (lon != null) put("longitude", lon)
                }
                .put("isp", redactSecrets(raw.optString("isp", "")))
                .put("org", redactSecrets(raw.optString("org", "")))
                .put("os", raw.optString("os", ""))
                .put("last_update", raw.optString("last_update", ""))
                .put("hostnames", raw.optJSONArray("hostnames") ?: JSONArray())
                .put("domains", raw.optJSONArray("domains") ?: JSONArray())
                .put("ports", raw.optJSONArray("ports") ?: JSONArray())
                .toString()
        }
    }

    suspend fun count(query: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val safe = safeQuery(query)
            val raw = getJson("/shodan/host/count", mapOf("query" to safe), cacheKey = "count:$safe")
            JSONObject()
                .put("total", raw.optInt("total", -1))
                .put("query", safe)
                .put("credits_note", "El conteo con /shodan/host/count no consume créditos de consulta.")
                .toString()
        }
    }

    suspend fun reverseDns(ip: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val safe = safeIp(ip)
            val raw = getJson("/dns/reverse", mapOf("ips" to safe), cacheKey = "dns:$safe")
            val names = raw.optJSONArray(safe) ?: JSONArray()
            JSONObject().put("ip", safe).put("hostnames", names).toString()
        }
    }

    /** Feeds the God's Eye SHODAN layer with real, geolocated public exposure records. */
    suspend fun fetchGlobeEntities(
        region: GeoRegion,
        query: String,
        maxResults: Int = 20
    ): Pair<List<GodsEyeEntity>, LayerStatus> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val status = LayerStatus(layer = GodsEyeLayer.SHODAN)
        if (apiKeyProvider().isBlank()) {
            return@withContext emptyList<GodsEyeEntity>() to status.copy(
                ok = false,
                note = "Configura tu clave Shodan en Ajustes → Sistema."
            )
        }
        val baseQuery = safeQuery(query)
        val geoFilter = if ("geo:" in baseQuery) null else regionalGeoFilter(region)
        val scopedQuery = if (geoFilter.isNullOrBlank()) baseQuery else "$baseQuery $geoFilter"
        runCatching {
            val raw = getJson(
                path = "/shodan/host/search",
                params = mapOf("query" to scopedQuery, "page" to "1"),
                cacheKey = "globe:$scopedQuery"
            )
            val matches = matchesArray(raw)
            val entities = mutableListOf<GodsEyeEntity>()
            for (i in 0 until minOf(maxResults.coerceIn(1, 40), matches.length())) {
                val item = matches.optJSONObject(i) ?: continue
                val ip = ipString(item, "")
                val location = item.optJSONObject("location")
                val lat = location?.optDouble("latitude", Double.NaN)?.takeIf { it.isFinite() }
                    ?: item.optDouble("latitude", Double.NaN).takeIf { it.isFinite() }
                val lon = location?.optDouble("longitude", Double.NaN)?.takeIf { it.isFinite() }
                    ?: item.optDouble("longitude", Double.NaN).takeIf { it.isFinite() }
                if (ip.isBlank() || lat == null || lon == null) continue
                if (lat !in -85.0..85.0 || lon !in -180.0..180.0) continue
                if (lat == 0.0 && lon == 0.0) continue
                val port = item.optInt("port", 0)
                val product = redactSecrets(item.optString("product", ""))
                val city = location?.optString("city", "")?.ifBlank { item.optString("city", "") } ?: item.optString("city", "")
                val country = location?.optString("country_name", "")?.ifBlank { item.optString("country_name", item.optString("country", "")) }
                    ?: item.optString("country_name", item.optString("country", ""))
                val isp = redactSecrets(item.optString("isp", ""))
                val detail = buildString {
                    append("Registro público Shodan")
                    if (port in 1..65535) append(" · puerto $port")
                    if (product.isNotBlank()) append(" · $product")
                    if (city.isNotBlank() || country.isNotBlank()) append(" · ${listOf(city, country).filter { it.isNotBlank() }.joinToString(", ")}")
                    if (isp.isNotBlank()) append(" · ISP $isp")
                }
                entities.add(
                    GodsEyeEntity(
                        id = "shodan_${ip}_$port",
                        layer = GodsEyeLayer.SHODAN,
                        label = ip,
                        detail = detail.take(220),
                        lat = lat,
                        lon = lon,
                        sourceName = "Shodan",
                        sourceUrl = "https://www.shodan.io/host/$ip",
                        magnitudeOrSpeed = if (port in 1..65535) "puerto $port" else "",
                        timestampMs = item.optString("timestamp", "").let { parseTimestamp(it) }
                    )
                )
            }
            entities to status.copy(
                ok = true,
                count = entities.size,
                latencyMs = System.currentTimeMillis() - start,
                note = "Índice público Shodan · $scopedQuery · ${creditNote(scopedQuery, 1)}"
            )
        }.getOrElse { err ->
            emptyList<GodsEyeEntity>() to status.copy(
                ok = false,
                latencyMs = System.currentTimeMillis() - start,
                note = err.message?.take(120) ?: "Sin datos de Shodan"
            )
        }
    }

    private fun parseTimestamp(raw: String): Long {
        if (raw.isBlank()) return 0L
        val formats = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'"
        )
        for (pattern in formats) {
            val fmt = java.text.SimpleDateFormat(pattern, Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
                isLenient = false
            }
            runCatching { return fmt.parse(raw)?.time ?: 0L }.onFailure { /* try next */ }
        }
        return 0L
    }

    /** Shodan's /shodan/host/search returns "matches" (not "results"). */
    private fun matchesArray(raw: JSONObject): JSONArray =
        raw.optJSONArray("matches") ?: raw.optJSONArray("results") ?: JSONArray()

    /** Shodan returns the dotted address in "ip_str"; "ip" is a 32-bit integer. */
    private fun ipString(item: JSONObject, fallback: String): String {
        val dotted = item.optString("ip_str", "").trim()
        if (dotted.isNotBlank()) return dotted
        val alt = item.opt("ip")
        return (alt as? String)?.trim()?.takeIf { it.isNotBlank() } ?: fallback
    }

    private fun creditNote(query: String, page: Int): String = when {
        page > 1 -> "Acceder a páginas > 1 consume 1 crédito de consulta de Shodan."
        ":" in query -> "Las búsquedas con filtros (por ejemplo port: o geo:) consumen 1 crédito de consulta de Shodan."
        else -> "Búsqueda sin filtros en la primera página: sin consumo de crédito de consulta."
    }

    /**
     * Converts GeoRegion.bbox [minLon, minLat, maxLon, maxLat] into Shodan's
     * 4-value `geo:` bounding box: top-left (maxLat,minLon), bottom-right (minLat,maxLon).
     * Returns null if the bbox is missing/invalid, so we never send an inverted filter.
     */
    internal fun regionalGeoFilter(region: GeoRegion): String? {
        if (region.code == "WORLD" || region.bbox.size < 4) return null
        val minLon = region.bbox[0]
        val minLat = region.bbox[1]
        val maxLon = region.bbox[2]
        val maxLat = region.bbox[3]
        if (minLat !in -85.0..85.0 || maxLat !in -85.0..85.0 ||
            minLon !in -180.0..180.0 || maxLon !in -180.0..180.0 ||
            minLat > maxLat || minLon > maxLon
        ) return null
        val f = java.util.Locale.US
        return "geo:${"%.3f".format(f, maxLat)},${"%.3f".format(f, minLon)},${"%.3f".format(f, minLat)},${"%.3f".format(f, maxLon)}"
    }

    private fun redactedHostSummary(item: JSONObject): JSONObject {
        val location = item.optJSONObject("location")
        val lat = location?.optDouble("latitude", Double.NaN)?.takeIf { it.isFinite() }
            ?: item.optDouble("latitude", Double.NaN).takeIf { it.isFinite() }
        val lon = location?.optDouble("longitude", Double.NaN)?.takeIf { it.isFinite() }
            ?: item.optDouble("longitude", Double.NaN).takeIf { it.isFinite() }
        return JSONObject()
            .put("ip", ipString(item, ""))
            .put("port", item.optInt("port", 0))
            .put("transport", item.optString("transport", ""))
            .put("product", redactSecrets(item.optString("product", "")))
            .put("country", location?.optString("country_name", "")?.ifBlank { item.optString("country_name", item.optString("country", "")) }
                ?: item.optString("country_name", item.optString("country", "")))
            .put("city", location?.optString("city", "")?.ifBlank { item.optString("city", "") } ?: item.optString("city", ""))
            .put("isp", redactSecrets(item.optString("isp", "")))
            .put("org", redactSecrets(item.optString("org", "")))
            .put("hostnames", item.optJSONArray("hostnames") ?: JSONArray())
            .put("timestamp", item.optString("timestamp", ""))
            .put("detail", redactSecrets(item.optString("data", "")))
            .apply {
                if (lat != null) put("latitude", lat)
                if (lon != null) put("longitude", lon)
            }
    }

    /** Removes credentials, tokens and private keys from arbitrary banner text. */
    internal fun redactSecrets(raw: String): String {
        var text = raw.trim()
        text = authHeaderRegex.replace(text) { match -> "${match.groupValues[1]} [REDACTADO]" }
        text = credentialAssignmentRegex.replace(text) { match -> "${match.groupValues[1]}[REDACTADO]" }
        text = privateKeyRegex.replace(text, "[CLAVE PRIVADA REDACTADA]")
        return text.take(320)
    }

    private fun safeQuery(raw: String): String {
        val query = raw.trim()
        require(query.length in 3..200) { "La consulta Shodan debe tener entre 3 y 200 caracteres." }
        require(!blockedQueryRegex.containsMatchIn(query)) {
            "Consulta bloqueada por política: Shodan solo se usa para auditoría defensiva de exposición pública, sin búsqueda de credenciales ni exploits."
        }
        return query
    }

    private fun safeIp(raw: String): String {
        val ip = raw.trim()
        require(safeIpRegex.matches(ip)) { "IP u host Shodan inválido." }
        return ip
    }

    private suspend fun getJson(
        path: String,
        params: Map<String, String>,
        cacheKey: String? = null,
        ttlMs: Long = 5 * 60_000L,
        forceRefresh: Boolean = false
    ): JSONObject {
        val key = apiKeyProvider().trim()
        if (key.isBlank()) {
            throw IllegalStateException("Configura tu clave API de Shodan en Ajustes → Sistema.")
        }
        val now = System.currentTimeMillis()
        if (!forceRefresh && cacheKey != null) {
            val cached = cache[cacheKey]
            if (cached != null && now - cached.fetchedAtMs < ttlMs) return cached.json
        }
        val base = ("https://api.shodan.io$path").toHttpUrlOrNull()
            ?: throw IllegalStateException("Endpoint Shodan inválido: $path")
        val url = base.newBuilder()
            .addQueryParameter("key", key)
            .apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }
            .build()
        val request = Request.Builder().url(url).header("Accept", "application/json").get().build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val apiError = runCatching { JSONObject(body).optString("error", "") }.getOrDefault("")
                throw when (response.code) {
                    401 -> SecurityException("Clave API de Shodan inválida o revocada.")
                    402 -> IllegalStateException("Créditos de consulta Shodan agotados para este mes.")
                    429 -> IllegalStateException("Límite de peticiones de Shodan alcanzado; reintenta más tarde.")
                    else -> IllegalStateException("Shodan respondió HTTP ${response.code}: ${apiError.take(100)}")
                }
            }
            val json = runCatching { JSONObject(body) }
                .getOrElse { throw IllegalStateException("Respuesta JSON inválida de Shodan.") }
            if (json.has("error")) {
                throw IllegalStateException("Shodan: ${json.optString("error").take(120)}")
            }
            if (cacheKey != null) cache[cacheKey] = CacheEntry(now, json)
            return json
        }
    }
}
