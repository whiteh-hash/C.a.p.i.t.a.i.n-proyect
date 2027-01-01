package com.example.system

import android.content.Context
import android.os.StrictMode
import android.util.Log
import com.example.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lightweight local crash recorder and debug StrictMode configurator.
 * Stores only the latest uncaught exception stacktrace inside private app storage
 * (capped at 64 KB) with no network upload or secret exposure.
 */
object CrashLogRecorder {
    private const val FILE_NAME = "last_crash.txt"
    private const val MAX_BYTES = 64 * 1024
    private const val TAG = "CapitainCrash"
    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            record(appContext, thread.name, throwable)
            previous?.uncaughtException(thread, throwable)
        }
        if (BuildConfig.DEBUG) {
            enableDebugStrictMode()
        }
    }

    fun record(context: Context, threadName: String, throwable: Throwable) {
        runCatching {
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
            val raw = "time=$ts\nthread=$threadName\n$sw"
            val capped = if (raw.length > MAX_BYTES) raw.take(MAX_BYTES) else raw
            crashFile(context).writeText(capped, Charsets.UTF_8)
        }
    }

    fun readLastCrash(context: Context): String? {
        val file = crashFile(context)
        if (!file.exists()) return null
        return runCatching { file.readText(Charsets.UTF_8) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun clearLastCrash(context: Context) {
        runCatching { crashFile(context).delete() }
    }

    private fun crashFile(context: Context): File = File(context.filesDir, FILE_NAME)

    private fun enableDebugStrictMode() {
        runCatching {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()
                    .penaltyLog()
                    .build()
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedClosableObjects()
                    .detectActivityLeaks()
                    .penaltyLog()
                    .build()
            )
            Log.d(TAG, "StrictMode enabled for debug build")
        }
    }
}
