package com.example

import android.app.Application
import com.example.brain.NetworkStatus
import com.example.brain.OpenRouterClient
import com.example.data.ActionUndoManager
import com.example.data.CapitainDatabase
import com.example.data.CapitainRepository
import com.example.godseye.GodsEyeDataEngine
import com.example.godseye.GodsEyeEntity
import com.example.godseye.GodsEyeLayer
import com.example.godseye.LayerStatus
import com.example.scraper.WebScraperEngine
import com.example.security.AppPreferencesDataStore
import com.example.security.SecureTokenStore
import com.example.shizuku.ShizukuGateway
import com.example.shodan.ShodanEngine
import com.example.shell.WorkspaceShellEngine
import com.example.system.CapitainMaintenanceWorker
import com.example.system.CrashLogRecorder
import com.example.system.DeviceSensorsEngine
import com.example.system.EnvironmentReportEngine
import com.example.system.MediaControlEngine
import com.example.system.WeatherEngine
import com.example.tools.ConsentCategory
import com.example.tools.DeviceToolHandlers
import com.example.tools.FeatureToggles
import com.example.tools.ToolBus
import com.example.voice.VoiceEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

class CapitainApp : Application() {
    val tokenStore: SecureTokenStore by lazy { SecureTokenStore(this) }
    val preferencesDataStore: AppPreferencesDataStore by lazy { AppPreferencesDataStore(this) }
    val database: CapitainDatabase by lazy { CapitainDatabase.getInstance(this) }
    val repository: CapitainRepository by lazy { CapitainRepository(database) }
    val undoManager: ActionUndoManager by lazy { ActionUndoManager() }
    val shizukuGateway: ShizukuGateway by lazy { ShizukuGateway(this) }
    val shellEngine: WorkspaceShellEngine by lazy { WorkspaceShellEngine(this, shizukuGateway) }
    val scraperEngine: WebScraperEngine by lazy { WebScraperEngine(this, repository) }
    val openRouterClient: OpenRouterClient by lazy { OpenRouterClient { tokenStore.getActiveProvider() } }
    val shodanEngine: ShodanEngine by lazy { ShodanEngine { tokenStore.getShodanApiKey() } }
    val godsEyeEngine: GodsEyeDataEngine by lazy {
        GodsEyeDataEngine(File(cacheDir, "spatial_cache")) { region ->
            if (!FeatureToggles.SHODAN_MODULE_ENABLED) {
                emptyList<GodsEyeEntity>() to LayerStatus(
                    layer = GodsEyeLayer.SHODAN,
                    ok = false,
                    note = "Módulo Shodan desactivado en esta versión."
                )
            } else if (!repository.isConsentAccepted(ConsentCategory.THREAT_INTEL.id)) {
                emptyList<GodsEyeEntity>() to LayerStatus(
                    layer = GodsEyeLayer.SHODAN,
                    ok = false,
                    note = "Requiere aceptar el consentimiento de Shodan en Privilegios."
                )
            } else {
                shodanEngine.fetchGlobeEntities(
                    region = region,
                    query = tokenStore.getShodanQueryFilter()
                )
            }
        }
    }
    val sensorsEngine: DeviceSensorsEngine by lazy { DeviceSensorsEngine(this) }
    val weatherEngine: WeatherEngine by lazy { WeatherEngine(this) }
    val mediaEngine: MediaControlEngine by lazy { MediaControlEngine(this) }
    val deviceToolHandlers: DeviceToolHandlers by lazy {
        DeviceToolHandlers(
            context = this,
            repository = repository,
            sensors = sensorsEngine,
            weather = weatherEngine,
            media = mediaEngine,
            tokenStore = tokenStore
        )
    }
    val environmentEngine: EnvironmentReportEngine by lazy { EnvironmentReportEngine(this, shellEngine) }
    val voiceEngine: VoiceEngine by lazy {
        VoiceEngine(this).also { engine ->
            engine.applyPreferences(
                voiceName = tokenStore.getSelectedVoiceName(),
                rate = tokenStore.getSpeechRate(),
                pitch = tokenStore.getSpeechPitch(),
                preferOfflineStt = tokenStore.isPreferOfflineStt(),
                kokoro = com.example.voice.KokoroConfig(
                    enabled = tokenStore.isKokoroEnabled(),
                    endpointBaseUrl = tokenStore.getKokoroEndpoint(),
                    modelId = tokenStore.getKokoroModel(),
                    voiceId = tokenStore.getKokoroVoiceId(),
                    apiKey = tokenStore.getKokoroApiKey()
                )
            )
        }
    }
    val toolBus: ToolBus by lazy {
        ToolBus(
            context = this,
            shizuku = shizukuGateway,
            shell = shellEngine,
            scraper = scraperEngine,
            repository = repository,
            deviceHandlers = deviceToolHandlers,
            undoManager = undoManager,
            environmentEngine = environmentEngine,
            voiceEngine = voiceEngine,
            openRouterPoolProvider = { openRouterClient.getPoolSnapshot() },
            godsEyeEngine = godsEyeEngine,
            sensorsEngine = sensorsEngine,
            shodanEngine = shodanEngine,
            shodanEnabledProvider = { FeatureToggles.SHODAN_MODULE_ENABLED && tokenStore.hasShodanApiKey() }
        )
    }

    private val _isInternetConnected = MutableStateFlow(false)
    val isInternetConnected: StateFlow<Boolean> = _isInternetConnected.asStateFlow()

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        CrashLogRecorder.install(this)
        CapitainMaintenanceWorker.schedule(this)
        appScope.launch {
            repository.seedDefaultRoutinesIfEmpty()
            preferencesDataStore.syncFromSnapshot(
                accentTheme = tokenStore.getAccentTheme(),
                reducedMotion = tokenStore.isReducedMotion(),
                speechRate = tokenStore.getSpeechRate(),
                highContrast = tokenStore.isHighContrast()
            )
        }
        appScope.launch {
            NetworkStatus.observeInternetAvailability(this@CapitainApp).collect { connected ->
                _isInternetConnected.value = connected
            }
        }
    }
}
