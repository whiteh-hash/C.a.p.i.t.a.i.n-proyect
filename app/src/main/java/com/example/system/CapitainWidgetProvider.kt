package com.example.system

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.assist.CapitainBubbleService
import com.example.brain.NetworkStatus
import com.example.data.CapitainDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class CapitainWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val pendingTasks = runCatching {
                    CapitainDatabase.getInstance(context).taskDao().getAll().count { !it.done }
                }.getOrDefault(0)
                val statusLine = buildStatusLine(context, pendingTasks)
                appWidgetIds.forEach { appWidgetId ->
                    appWidgetManager.updateAppWidget(
                        appWidgetId,
                        buildRemoteViews(context, appWidgetId, statusLine)
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun buildStatusLine(context: Context, pendingTasks: Int): String {
        val online = NetworkStatus.isInternetAvailable(context)
        val bubble = CapitainBubbleService.isRunning.value
        val state = when {
            bubble -> context.getString(R.string.widget_state_bubble)
            online -> context.getString(R.string.widget_state_online)
            else -> context.getString(R.string.widget_state_offline)
        }
        return if (pendingTasks > 0) {
            "$state · $pendingTasks tareas"
        } else {
            "$state · Toca para hablar"
        }
    }

    private fun buildRemoteViews(
        context: Context,
        appWidgetId: Int,
        statusLine: String
    ): RemoteViews {
        val voiceIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(CapitainTileService.EXTRA_START_VOICE, true)
        }
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val voicePi = PendingIntent.getActivity(
            context,
            appWidgetId * 2,
            voiceIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openPi = PendingIntent.getActivity(
            context,
            appWidgetId * 2 + 1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return RemoteViews(context.packageName, R.layout.widget_capitain).apply {
            setTextViewText(R.id.widget_status_text, statusLine)
            setOnClickPendingIntent(R.id.widget_voice_button, voicePi)
            setOnClickPendingIntent(R.id.widget_root, openPi)
        }
    }

    companion object {
        fun refreshAll(context: Context) {
            runCatching {
                val manager = AppWidgetManager.getInstance(context)
                val component = ComponentName(context, CapitainWidgetProvider::class.java)
                val ids = manager.getAppWidgetIds(component)
                if (ids.isEmpty()) return
                val intent = Intent(context, CapitainWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                context.sendBroadcast(intent)
            }
        }
    }
}
