package com.example.voice

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Monitors active audio output routes (Bluetooth LE/SCO/A2DP, wired headset, speaker)
 * using AudioDeviceCallback without requiring runtime Bluetooth permissions.
 */
class AudioRouteMonitor(context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val _activeRoute = MutableStateFlow(ROUTE_SPEAKER)
    val activeRoute: StateFlow<String> = _activeRoute.asStateFlow()

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshRoute()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshRoute()
        }
    }

    @Volatile
    private var registered = false

    fun start() {
        val am = audioManager ?: return
        if (registered) return
        registered = runCatching {
            am.registerAudioDeviceCallback(callback, mainHandler)
            true
        }.getOrDefault(false)
        refreshRoute()
    }

    fun stop() {
        val am = audioManager ?: return
        if (!registered) return
        registered = false
        runCatching { am.unregisterAudioDeviceCallback(callback) }
    }

    fun refreshRoute() {
        val am = audioManager ?: run {
            _activeRoute.value = ROUTE_SPEAKER
            return
        }
        val outputs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }
            .getOrDefault(emptyArray())
        _activeRoute.value = resolveRouteLabel(outputs)
    }

    private fun resolveRouteLabel(devices: Array<AudioDeviceInfo>): String {
        val hasBleHeadset = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            devices.any { it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER }
        if (hasBleHeadset) return ROUTE_BLUETOOTH_LE

        if (devices.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }) {
            return ROUTE_BLUETOOTH
        }

        if (devices.any {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            }
        ) {
            return ROUTE_WIRED
        }

        return ROUTE_SPEAKER
    }

    companion object {
        const val ROUTE_SPEAKER = "Altavoz"
        const val ROUTE_WIRED = "Auriculares"
        const val ROUTE_BLUETOOTH = "Bluetooth"
        const val ROUTE_BLUETOOTH_LE = "Bluetooth LE"
    }
}
