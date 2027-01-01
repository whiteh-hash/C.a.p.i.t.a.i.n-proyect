package com.example.assist

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

enum class BubbleStartResult {
    STARTED,
    REDIRECTED_OVERLAY_SETTINGS,
    REDIRECTED_NOTIFICATION_SETTINGS
}

object AssistPermissionNavigator {

    fun canDrawOverlays(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun hasRecordAudio(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    fun hasPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun openOverlayPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure {
            openAppDetailsSettings(context)
        }
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun openAppNotificationSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }.onFailure {
            openAppDetailsSettings(context)
        }
    }

    fun openDefaultAssistantSettings(context: Context) {
        val intent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun startBubbleOrRedirect(context: Context): BubbleStartResult {
        if (!canDrawOverlays(context)) {
            openOverlayPermissionSettings(context)
            return BubbleStartResult.REDIRECTED_OVERLAY_SETTINGS
        }
        if (!hasPostNotifications(context)) {
            openAppNotificationSettings(context)
            return BubbleStartResult.REDIRECTED_NOTIFICATION_SETTINGS
        }
        val intent = Intent(context, CapitainBubbleService::class.java)
        runCatching { ContextCompat.startForegroundService(context, intent) }
        return BubbleStartResult.STARTED
    }

    fun stopBubble(context: Context) {
        val intent = Intent(context, CapitainBubbleService::class.java).apply {
            action = CapitainBubbleService.ACTION_STOP
        }
        runCatching { context.startService(intent) }.onFailure {
            runCatching { context.stopService(Intent(context, CapitainBubbleService::class.java)) }
        }
    }
}
