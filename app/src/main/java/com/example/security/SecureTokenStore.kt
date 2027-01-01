package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.brain.ModelProvider
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

enum class CapitainAccentTheme(val id: String, val label: String) {
    CYAN("cyan", "Cian"),
    EMERALD("emerald", "Esmeralda"),
    AMBER("amber", "Ámbar"),
    TITANIUM("titanium", "Titanio");

    companion object {
        fun fromId(raw: String?): CapitainAccentTheme {
            return entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: CYAN
        }
    }
}

class SecureTokenStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveToken(rawToken: String) {
        encryptAndStore(KEY_TOKEN_DATA, KEY_TOKEN_IV, rawToken.trim())
        prefs.edit().putLong(KEY_UPDATED_AT, System.currentTimeMillis()).apply()
    }

    fun getToken(): String? = decryptFromStore(KEY_TOKEN_DATA, KEY_TOKEN_IV)

    fun hasToken(): Boolean = prefs.contains(KEY_TOKEN_DATA) && prefs.contains(KEY_TOKEN_IV)

    fun clearToken() {
        prefs.edit()
            .remove(KEY_TOKEN_DATA)
            .remove(KEY_TOKEN_IV)
            .remove(KEY_ACTIVE_MODEL)
            .remove(KEY_LAST_LATENCY)
            .remove(KEY_UPDATED_AT)
            .apply()
    }

    fun maskedTokenPreview(): String {
        val token = getToken() ?: return ""
        if (token.length <= 12) return "••••••••"
        return "${token.take(8)}••••${token.takeLast(4)}"
    }

    /** Proveedor de modelo elegido por el usuario (OpenRouter por defecto). */
    fun getActiveProvider(): ModelProvider = ModelProvider.fromId(prefs.getString(KEY_ACTIVE_PROVIDER, null))

    fun setActiveProvider(provider: ModelProvider) {
        prefs.edit().putString(KEY_ACTIVE_PROVIDER, provider.id).apply()
    }

    /** Clave guardada para un proveedor. OpenRouter usa el almacén histórico `token_*`. */
    fun getProviderKey(provider: ModelProvider): String? =
        if (provider.isOpenRouter) getToken()
        else decryptFromStore(providerDataKey(provider), providerIvKey(provider))

    fun hasProviderKey(provider: ModelProvider): Boolean =
        if (provider.isOpenRouter) hasToken()
        else prefs.contains(providerDataKey(provider)) && prefs.contains(providerIvKey(provider))

    fun saveProviderKey(provider: ModelProvider, rawKey: String) {
        if (provider.isOpenRouter) {
            saveToken(rawKey)
            return
        }
        encryptAndStore(providerDataKey(provider), providerIvKey(provider), rawKey.trim())
        prefs.edit().putLong(KEY_UPDATED_AT, System.currentTimeMillis()).apply()
    }

    fun clearProviderKey(provider: ModelProvider) {
        if (provider.isOpenRouter) {
            clearToken()
            return
        }
        prefs.edit().remove(providerDataKey(provider)).remove(providerIvKey(provider)).apply()
    }

    fun getActiveKey(): String? = getProviderKey(getActiveProvider())

    fun hasActiveKey(): Boolean = hasProviderKey(getActiveProvider())

    fun maskedActiveKeyPreview(): String {
        val key = getActiveKey() ?: return ""
        if (key.length <= 12) return "••••••••"
        return "${key.take(8)}••••${key.takeLast(4)}"
    }

    fun saveValidationMeta(modelId: String, latencyMs: Long) {
        prefs.edit()
            .putString(KEY_ACTIVE_MODEL, modelId)
            .putLong(KEY_LAST_LATENCY, latencyMs)
            .putLong(KEY_CALL_COUNT, prefs.getLong(KEY_CALL_COUNT, 0L) + 1L)
            .apply()
    }

    fun getActiveModel(): String = prefs.getString(KEY_ACTIVE_MODEL, DEFAULT_MODEL) ?: DEFAULT_MODEL
    fun getPreferredModelOverride(): String = prefs.getString(KEY_PREFERRED_MODEL, "").orEmpty()
    fun setPreferredModelOverride(model: String) {
        prefs.edit().putString(KEY_PREFERRED_MODEL, model.trim()).apply()
    }

    fun getLastLatencyMs(): Long = prefs.getLong(KEY_LAST_LATENCY, 0L)
    fun getCallCount(): Long = prefs.getLong(KEY_CALL_COUNT, 0L)
    fun incrementCallCount() {
        prefs.edit().putLong(KEY_CALL_COUNT, getCallCount() + 1L).apply()
    }

    fun setReducedMotion(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_REDUCED_MOTION, enabled).apply()
    }
    fun isReducedMotion(): Boolean = prefs.getBoolean(KEY_REDUCED_MOTION, false)

    fun setOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDED, completed).apply()
    }
    fun isOnboardingCompleted(): Boolean = prefs.getBoolean(KEY_ONBOARDED, false)

    fun getSpeechRate(): Float = prefs.getFloat(KEY_SPEECH_RATE, 1.04f).coerceIn(0.65f, 1.6f)
    fun setSpeechRate(rate: Float) {
        prefs.edit().putFloat(KEY_SPEECH_RATE, rate.coerceIn(0.65f, 1.6f)).apply()
    }

    fun getSpeechPitch(): Float = prefs.getFloat(KEY_SPEECH_PITCH, 1.0f).coerceIn(0.7f, 1.35f)
    fun setSpeechPitch(pitch: Float) {
        prefs.edit().putFloat(KEY_SPEECH_PITCH, pitch.coerceIn(0.7f, 1.35f)).apply()
    }

    fun getSelectedVoiceName(): String = prefs.getString(KEY_VOICE_NAME, "").orEmpty()
    fun setSelectedVoiceName(name: String) {
        prefs.edit().putString(KEY_VOICE_NAME, name.trim()).apply()
    }

    fun isPreferOfflineStt(): Boolean = prefs.getBoolean(KEY_PREFER_OFFLINE_STT, false)
    fun setPreferOfflineStt(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PREFER_OFFLINE_STT, enabled).apply()
    }

    fun isContinuousLoop(): Boolean = prefs.getBoolean(KEY_CONTINUOUS_LOOP, false)
    fun setContinuousLoop(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CONTINUOUS_LOOP, enabled).apply()
    }

    fun isCarMode(): Boolean = prefs.getBoolean(KEY_CAR_MODE, false)
    fun setCarMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CAR_MODE, enabled).apply()
    }

    fun isQuietHoursEnabled(): Boolean = prefs.getBoolean(KEY_QUIET_HOURS, false)
    fun setQuietHoursEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_QUIET_HOURS, enabled).apply()
    }

    fun getQuietStartHour(): Int = prefs.getInt(KEY_QUIET_START, 23).coerceIn(0, 23)
    fun getQuietEndHour(): Int = prefs.getInt(KEY_QUIET_END, 7).coerceIn(0, 23)
    fun setQuietHoursRange(startHour: Int, endHour: Int) {
        prefs.edit()
            .putInt(KEY_QUIET_START, startHour.coerceIn(0, 23))
            .putInt(KEY_QUIET_END, endHour.coerceIn(0, 23))
            .apply()
    }

    fun isShakeToTalkEnabled(): Boolean = prefs.getBoolean(KEY_SHAKE_TO_TALK, false)
    fun setShakeToTalkEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHAKE_TO_TALK, enabled).apply()
    }

    fun isStrictLocalOnly(): Boolean = prefs.getBoolean(KEY_STRICT_LOCAL_ONLY, false)
    fun setStrictLocalOnly(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_STRICT_LOCAL_ONLY, enabled).apply()
    }

    fun getAccentTheme(): CapitainAccentTheme = CapitainAccentTheme.fromId(prefs.getString(KEY_ACCENT_THEME, "cyan"))
    fun setAccentTheme(theme: CapitainAccentTheme) {
        prefs.edit().putString(KEY_ACCENT_THEME, theme.id).apply()
    }

    fun isHighContrast(): Boolean = prefs.getBoolean(KEY_HIGH_CONTRAST, false)
    fun setHighContrast(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HIGH_CONTRAST, enabled).apply()
    }

    fun getFontScaleBoost(): Float = prefs.getFloat(KEY_FONT_SCALE, 1.0f).coerceIn(0.9f, 1.35f)
    fun setFontScaleBoost(scale: Float) {
        prefs.edit().putFloat(KEY_FONT_SCALE, scale.coerceIn(0.9f, 1.35f)).apply()
    }

    fun getVoiceFontPreset(): String = prefs.getString(KEY_VOICE_FONT_PRESET, "mixed_artistic") ?: "mixed_artistic"
    fun setVoiceFontPreset(presetId: String) {
        prefs.edit().putString(KEY_VOICE_FONT_PRESET, presetId.trim()).apply()
    }

    fun isKokoroEnabled(): Boolean = prefs.getBoolean(KEY_KOKORO_ENABLED, true)
    fun setKokoroEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KOKORO_ENABLED, enabled).apply()
    }

    fun getKokoroVoiceId(): String = prefs.getString(KEY_KOKORO_VOICE_ID, "ef_dora") ?: "ef_dora"
    fun setKokoroVoiceId(voiceId: String) {
        prefs.edit().putString(KEY_KOKORO_VOICE_ID, voiceId.trim().ifBlank { "ef_dora" }).apply()
    }

    fun getKokoroEndpoint(): String = prefs.getString(KEY_KOKORO_ENDPOINT, "https://api.deepinfra.com/v1/openai")
        ?: "https://api.deepinfra.com/v1/openai"
    fun setKokoroEndpoint(url: String) {
        prefs.edit().putString(KEY_KOKORO_ENDPOINT, url.trim().ifBlank { "https://api.deepinfra.com/v1/openai" }).apply()
    }

    fun getKokoroModel(): String = prefs.getString(KEY_KOKORO_MODEL, "hexgrad/Kokoro-82M") ?: "hexgrad/Kokoro-82M"
    fun setKokoroModel(model: String) {
        prefs.edit().putString(KEY_KOKORO_MODEL, model.trim().ifBlank { "hexgrad/Kokoro-82M" }).apply()
    }

    fun saveKokoroApiKey(rawKey: String) {
        encryptAndStore(KEY_KOKORO_KEY_DATA, KEY_KOKORO_KEY_IV, rawKey.trim())
    }

    fun getKokoroApiKey(): String = decryptFromStore(KEY_KOKORO_KEY_DATA, KEY_KOKORO_KEY_IV).orEmpty()

    fun hasKokoroApiKey(): Boolean = prefs.contains(KEY_KOKORO_KEY_DATA) && prefs.contains(KEY_KOKORO_KEY_IV)

    fun maskedKokoroKeyPreview(): String {
        val key = getKokoroApiKey()
        if (key.isBlank()) return ""
        if (key.length <= 10) return "••••••"
        return "${key.take(5)}••••${key.takeLast(4)}"
    }

    fun saveCesiumIonToken(rawToken: String) {
        encryptAndStore(KEY_CESIUM_TOKEN_DATA, KEY_CESIUM_TOKEN_IV, rawToken.trim())
    }

    fun getCesiumIonToken(): String = decryptFromStore(KEY_CESIUM_TOKEN_DATA, KEY_CESIUM_TOKEN_IV).orEmpty()

    fun hasCesiumIonToken(): Boolean =
        prefs.contains(KEY_CESIUM_TOKEN_DATA) && prefs.contains(KEY_CESIUM_TOKEN_IV)

    fun maskedCesiumTokenPreview(): String {
        val token = getCesiumIonToken()
        if (token.isBlank()) return ""
        if (token.length <= 10) return "••••••"
        return "${token.take(5)}••••${token.takeLast(4)}"
    }

    fun saveShodanApiKey(rawKey: String) {
        encryptAndStore(KEY_SHODAN_KEY_DATA, KEY_SHODAN_KEY_IV, rawKey.trim())
    }

    fun getShodanApiKey(): String = decryptFromStore(KEY_SHODAN_KEY_DATA, KEY_SHODAN_KEY_IV).orEmpty()

    fun hasShodanApiKey(): Boolean =
        prefs.contains(KEY_SHODAN_KEY_DATA) && prefs.contains(KEY_SHODAN_KEY_IV)

    fun maskedShodanKeyPreview(): String {
        val key = getShodanApiKey()
        if (key.isBlank()) return ""
        if (key.length <= 10) return "••••••"
        return "${key.take(5)}••••${key.takeLast(4)}"
    }

    /** User-selectable service filter for the SHODAN God's Eye layer (not a secret). */
    fun getShodanQueryFilter(): String =
        prefs.getString(KEY_SHODAN_QUERY_FILTER, DEFAULT_SHODAN_QUERY_FILTER)
            ?.trim()?.takeIf { it.isNotBlank() } ?: DEFAULT_SHODAN_QUERY_FILTER

    fun saveShodanQueryFilter(raw: String) {
        prefs.edit().putString(KEY_SHODAN_QUERY_FILTER, raw.trim().take(200)).apply()
    }

    fun isAdBlockEnabled(): Boolean = prefs.getBoolean(KEY_AD_BLOCK, true)
    fun setAdBlockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AD_BLOCK, enabled).apply()
    }

    fun isReadNotificationsAloud(): Boolean = prefs.getBoolean(KEY_READ_NOTIFS, false)
    fun setReadNotificationsAloud(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_READ_NOTIFS, enabled).apply()
    }

    fun getDefaultCity(): String = prefs.getString(KEY_DEFAULT_CITY, "").orEmpty()
    fun setDefaultCity(city: String) {
        prefs.edit().putString(KEY_DEFAULT_CITY, city.trim()).apply()
    }

    fun getGithubRepo(): String = prefs.getString(KEY_GITHUB_REPO, "").orEmpty()
    fun setGithubRepo(repo: String) {
        prefs.edit().putString(KEY_GITHUB_REPO, repo.trim()).apply()
    }

    fun getCustomBlocklist(): Set<String> {
        val raw = prefs.getString(KEY_NOTIF_BLOCKLIST, "").orEmpty()
        return raw.split(",").map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
    }
    fun setCustomBlocklist(packages: Set<String>) {
        prefs.edit().putString(KEY_NOTIF_BLOCKLIST, packages.joinToString(",")).apply()
    }

    fun encryptWithPassphrase(plainText: String, passphrase: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        val ivB64 = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val dataB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        return "CAPITAIN_ENC_V1:$saltB64:$ivB64:$dataB64"
    }

    fun decryptWithPassphrase(payload: String, passphrase: String): Result<String> {
        return runCatching {
            val parts = payload.trim().split(":")
            require(parts.size == 4 && parts[0] == "CAPITAIN_ENC_V1") { "Formato de respaldo inválido" }
            val salt = Base64.decode(parts[1], Base64.NO_WRAP)
            val iv = Base64.decode(parts[2], Base64.NO_WRAP)
            val data = Base64.decode(parts[3], Base64.NO_WRAP)
            val key = deriveKey(passphrase, salt)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        }
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKey {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, 65_536, 256)
        val encoded = factory.generateSecret(spec).encoded
        return SecretKeySpec(encoded, KeyProperties.KEY_ALGORITHM_AES)
    }

    private fun providerDataKey(provider: ModelProvider) = "key_${provider.id}_data"
    private fun providerIvKey(provider: ModelProvider) = "key_${provider.id}_iv"

    private fun encryptAndStore(dataKey: String, ivKey: String, value: String) {
        if (value.isEmpty()) {
            prefs.edit().remove(dataKey).remove(ivKey).apply()
            return
        }
        val cipher = try {
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            }
        } catch (_: KeyPermanentlyInvalidatedException) {
            recreateSecretKey()
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            }
        }
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        prefs.edit()
            .putString(dataKey, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(ivKey, Base64.encodeToString(iv, Base64.NO_WRAP))
            .apply()
    }

    private fun decryptFromStore(dataKey: String, ivKey: String): String? {
        val dataB64 = prefs.getString(dataKey, null) ?: return null
        val ivB64 = prefs.getString(ivKey, null) ?: return null
        return try {
            val encrypted = Base64.decode(dataB64, Base64.NO_WRAP)
            val iv = Base64.decode(ivB64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8).trim().takeIf { it.isNotBlank() }
        } catch (_: KeyPermanentlyInvalidatedException) {
            recreateSecretKey()
            prefs.edit().remove(dataKey).remove(ivKey).apply()
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun recreateSecretKey() {
        runCatching {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            if (keyStore.containsAlias(KEY_ALIAS)) {
                keyStore.deleteEntry(KEY_ALIAS)
            }
        }
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "capitain_openrouter_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128
        private const val PREFS_NAME = "capitain_secure_store"
        private const val KEY_TOKEN_DATA = "token_data"
        private const val KEY_TOKEN_IV = "token_iv"
        private const val KEY_ACTIVE_PROVIDER = "active_provider"
        private const val KEY_UPDATED_AT = "updated_at"
        private const val KEY_ACTIVE_MODEL = "active_model"
        private const val KEY_PREFERRED_MODEL = "preferred_model"
        private const val KEY_LAST_LATENCY = "last_latency"
        private const val KEY_CALL_COUNT = "call_count"
        private const val KEY_REDUCED_MOTION = "reduced_motion"
        private const val KEY_ONBOARDED = "onboarded"
        private const val KEY_SPEECH_RATE = "speech_rate"
        private const val KEY_SPEECH_PITCH = "speech_pitch"
        private const val KEY_VOICE_NAME = "voice_name"
        private const val KEY_PREFER_OFFLINE_STT = "prefer_offline_stt"
        private const val KEY_CONTINUOUS_LOOP = "continuous_loop"
        private const val KEY_CAR_MODE = "car_mode"
        private const val KEY_QUIET_HOURS = "quiet_hours"
        private const val KEY_QUIET_START = "quiet_start"
        private const val KEY_QUIET_END = "quiet_end"
        private const val KEY_SHAKE_TO_TALK = "shake_to_talk"
        private const val KEY_STRICT_LOCAL_ONLY = "strict_local_only"
        private const val KEY_ACCENT_THEME = "accent_theme"
        private const val KEY_HIGH_CONTRAST = "high_contrast"
        private const val KEY_FONT_SCALE = "font_scale"
        private const val KEY_VOICE_FONT_PRESET = "voice_font_preset"
        private const val KEY_KOKORO_ENABLED = "kokoro_enabled"
        private const val KEY_KOKORO_VOICE_ID = "kokoro_voice_id"
        private const val KEY_KOKORO_ENDPOINT = "kokoro_endpoint"
        private const val KEY_KOKORO_MODEL = "kokoro_model"
        private const val KEY_KOKORO_KEY_DATA = "kokoro_key_data"
        private const val KEY_KOKORO_KEY_IV = "kokoro_key_iv"
        private const val KEY_CESIUM_TOKEN_DATA = "cesium_token_data"
        private const val KEY_CESIUM_TOKEN_IV = "cesium_token_iv"
        private const val KEY_SHODAN_KEY_DATA = "shodan_key_data"
        private const val KEY_SHODAN_KEY_IV = "shodan_key_iv"
        private const val KEY_SHODAN_QUERY_FILTER = "shodan_query_filter"
        /** Default defensive service scope for the SHODAN globe layer; configurable in Ajustes → Sistema. */
        const val DEFAULT_SHODAN_QUERY_FILTER = "port:80 OR port:443"

        /** One-tap query for publicly exposed cameras (screenshots available) used by the Shodan globe layer. */
        const val SHODAN_PUBLIC_CAMERAS_QUERY = "has_screenshot:true"
        private const val KEY_AD_BLOCK = "ad_block"
        private const val KEY_READ_NOTIFS = "read_notifs"
        private const val KEY_DEFAULT_CITY = "default_city"
        private const val KEY_GITHUB_REPO = "github_repo"
        private const val KEY_NOTIF_BLOCKLIST = "notif_blocklist"
        const val DEFAULT_MODEL = "openrouter/free"

        fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
