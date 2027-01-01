package com.example.system

import android.content.Intent
import android.net.Uri
import android.os.Build

sealed class IncomingAction {
    data class PromptText(val text: String) : IncomingAction()
    data class VisionImage(val uri: Uri) : IncomingAction()
    data class NavigateTo(val destinationName: String) : IncomingAction()
    data object ToggleBubble : IncomingAction()
}

/**
 * Parses ACTION_SEND, ACTION_PROCESS_TEXT, and launcher shortcut intents
 * into typed actions for MainActivity.
 */
object ShareIntentHandler {
    const val EXTRA_OPEN_DEST = "com.example.EXTRA_OPEN_DEST"
    const val EXTRA_TOGGLE_BUBBLE = "com.example.EXTRA_TOGGLE_BUBBLE"

    fun parse(intent: Intent?): IncomingAction? {
        if (intent == null) return null

        if (intent.getBooleanExtra(EXTRA_TOGGLE_BUBBLE, false)) {
            return IncomingAction.ToggleBubble
        }

        val dest = intent.getStringExtra(EXTRA_OPEN_DEST)?.trim()
        if (!dest.isNullOrBlank()) {
            return IncomingAction.NavigateTo(dest)
        }

        return when (intent.action) {
            Intent.ACTION_PROCESS_TEXT -> {
                val selected = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim()
                if (!selected.isNullOrBlank()) IncomingAction.PromptText(selected) else null
            }

            Intent.ACTION_SEND -> {
                val mime = intent.type.orEmpty().lowercase()
                if (mime.startsWith("image/")) {
                    val uri = extractStreamUri(intent)
                    if (uri != null) return IncomingAction.VisionImage(uri)
                }
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
                val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim()
                val combined = when {
                    !subject.isNullOrBlank() && !sharedText.isNullOrBlank() -> "$subject\n$sharedText"
                    !sharedText.isNullOrBlank() -> sharedText
                    !subject.isNullOrBlank() -> subject
                    else -> ""
                }
                if (combined.isNotBlank()) IncomingAction.PromptText(combined) else null
            }

            else -> null
        }
    }

    private fun extractStreamUri(intent: Intent): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
        }
    }
}
