package com.example.assist

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat

/**
 * Functional RecognitionService for C.A.P.I.T.A.I.N. as default voice assistant.
 * Only opens the microphone when explicitly invoked via onStartListening, verifies
 * RECORD_AUDIO first, and delegates to a non-self external RecognitionService to
 * avoid infinite self-binding recursion when Capitán is set as the default assistant.
 */
class CapitainRecognitionService : RecognitionService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var delegate: SpeechRecognizer? = null
    private var activeCallback: Callback? = null

    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        val cb = listener ?: return
        val micGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!micGranted) {
            runCatching { cb.error(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) }
            return
        }

        mainHandler.post {
            activeCallback = cb
            val component = findExternalRecognitionComponent()
            if (component == null) {
                runCatching { cb.error(SpeechRecognizer.ERROR_CLIENT) }
                activeCallback = null
                return@post
            }

            destroyDelegate()
            val recognizer = runCatching {
                SpeechRecognizer.createSpeechRecognizer(this, component)
            }.getOrNull()

            if (recognizer == null) {
                runCatching { cb.error(SpeechRecognizer.ERROR_CLIENT) }
                activeCallback = null
                return@post
            }

            delegate = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    runCatching { activeCallback?.readyForSpeech(params ?: Bundle()) }
                }

                override fun onBeginningOfSpeech() {
                    runCatching { activeCallback?.beginningOfSpeech() }
                }

                override fun onRmsChanged(rmsdB: Float) {
                    runCatching { activeCallback?.rmsChanged(rmsdB) }
                }

                override fun onBufferReceived(buffer: ByteArray?) {
                    if (buffer != null) {
                        runCatching { activeCallback?.bufferReceived(buffer) }
                    }
                }

                override fun onEndOfSpeech() {
                    runCatching { activeCallback?.endOfSpeech() }
                }

                override fun onError(error: Int) {
                    val current = activeCallback
                    activeCallback = null
                    runCatching { current?.error(error) }
                }

                override fun onResults(results: Bundle?) {
                    val current = activeCallback
                    activeCallback = null
                    runCatching { current?.results(results ?: Bundle()) }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    runCatching { activeCallback?.partialResults(partialResults ?: Bundle()) }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = recognizerIntent ?: Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            runCatching { recognizer.startListening(intent) }.onFailure {
                val current = activeCallback
                activeCallback = null
                destroyDelegate()
                runCatching { current?.error(SpeechRecognizer.ERROR_CLIENT) }
            }
        }
    }

    override fun onStopListening(listener: Callback?) {
        mainHandler.post {
            runCatching { delegate?.stopListening() }
        }
    }

    override fun onCancel(listener: Callback?) {
        mainHandler.post {
            runCatching { delegate?.cancel() }
            if (activeCallback == listener) {
                activeCallback = null
            }
            destroyDelegate()
        }
    }

    override fun onDestroy() {
        mainHandler.post {
            activeCallback = null
            destroyDelegate()
        }
        super.onDestroy()
    }

    private fun destroyDelegate() {
        val current = delegate ?: return
        delegate = null
        runCatching { current.destroy() }
    }

    private fun findExternalRecognitionComponent(): ComponentName? {
        val services = packageManager.queryIntentServices(Intent(SERVICE_INTERFACE), 0)
        val external = services.firstOrNull { resolve ->
            resolve.serviceInfo != null && resolve.serviceInfo.packageName != packageName
        } ?: return null
        val info = external.serviceInfo
        return ComponentName(info.packageName, info.name)
    }
}
