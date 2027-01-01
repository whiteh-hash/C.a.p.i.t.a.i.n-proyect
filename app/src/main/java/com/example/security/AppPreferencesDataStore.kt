package com.example.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.capitainPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "capitain_ui_prefs"
)

/**
 * Asynchronous Jetpack DataStore backing non-sensitive UI/voice preferences.
 * Complements SecureTokenStore (which retains encrypted secrets in AndroidKeyStore).
 */
class AppPreferencesDataStore(private val context: Context) {

    val accentThemeFlow: Flow<CapitainAccentTheme> = context.capitainPrefsDataStore.data.map { prefs ->
        CapitainAccentTheme.fromId(prefs[KEY_ACCENT_THEME])
    }

    val reducedMotionFlow: Flow<Boolean> = context.capitainPrefsDataStore.data.map { prefs ->
        prefs[KEY_REDUCED_MOTION] ?: false
    }

    val speechRateFlow: Flow<Float> = context.capitainPrefsDataStore.data.map { prefs ->
        (prefs[KEY_SPEECH_RATE] ?: 1.04f).coerceIn(0.65f, 1.6f)
    }

    val highContrastFlow: Flow<Boolean> = context.capitainPrefsDataStore.data.map { prefs ->
        prefs[KEY_HIGH_CONTRAST] ?: false
    }

    suspend fun syncFromSnapshot(
        accentTheme: CapitainAccentTheme,
        reducedMotion: Boolean,
        speechRate: Float,
        highContrast: Boolean
    ) {
        context.capitainPrefsDataStore.edit { prefs ->
            prefs[KEY_ACCENT_THEME] = accentTheme.id
            prefs[KEY_REDUCED_MOTION] = reducedMotion
            prefs[KEY_SPEECH_RATE] = speechRate.coerceIn(0.65f, 1.6f)
            prefs[KEY_HIGH_CONTRAST] = highContrast
        }
    }

    companion object {
        private val KEY_ACCENT_THEME = stringPreferencesKey("accent_theme")
        private val KEY_REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        private val KEY_SPEECH_RATE = floatPreferencesKey("speech_rate")
        private val KEY_HIGH_CONTRAST = booleanPreferencesKey("high_contrast")
    }
}
