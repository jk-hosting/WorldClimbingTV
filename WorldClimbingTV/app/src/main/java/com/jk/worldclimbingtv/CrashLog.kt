package com.jk.worldclimbingtv

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Records any uncaught exception to a file before the process dies, so the next launch can show
 * it on the TV (MainActivity) — no adb or logcat needed. Installed in attachBaseContext so it also
 * covers crashes in content providers and Application.onCreate.
 */
object CrashLog {
    private const val FILE = "last_crash.txt"

    fun file(context: Context) = File(context.filesDir, FILE)

    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(context, "Uncaught on thread \"${thread.name}\"", error) }
            previous?.uncaughtException(thread, error)
        }
    }

    fun write(context: Context, title: String, error: Throwable) {
        val text = buildString {
            appendLine(title)
            appendLine(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
            appendLine("App ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.SUPPORTED_ABIS.joinToString()}")
            appendLine()
            append(Log.getStackTraceString(error))
        }
        Log.e("WorldClimbingTV", text)
        file(context).writeText(text)
    }
}
