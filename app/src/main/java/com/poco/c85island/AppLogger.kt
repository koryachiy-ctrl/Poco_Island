package com.poco.c85island

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AppLogger {
    private const val LOG_FILE = "c85_logs.txt"
    private const val MAX_BYTES = 48 * 1024
    private val dateFormat = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val lock = Any()

    fun log(context: Context, tag: String, message: String) {
        synchronized(lock) {
            try {
                val time = dateFormat.format(Date())
                val line = "[$time] [$tag] $message\n"
                val file = File(context.filesDir, LOG_FILE)
                if (file.exists() && file.length() > MAX_BYTES) {
                    val tail = file.readLines().takeLast(120).joinToString("\n") + "\n"
                    file.writeText(tail)
                }
                file.appendText(line)
            } catch (_: Exception) {}
        }
    }

    fun error(context: Context, tag: String, message: String, tr: Throwable? = null) {
        val suffix = if (tr != null) " | ${tr.javaClass.simpleName}: ${tr.message}" else ""
        log(context, "ERR/$tag", "$message$suffix")
    }

    fun readAll(context: Context): String {
        synchronized(lock) {
            return try {
                val file = File(context.filesDir, LOG_FILE)
                if (!file.exists()) "Логов пока нет."
                else file.readText().ifBlank { "Логов пока нет." }
            } catch (e: Exception) {
                "Ошибка чтения логов: ${e.message}"
            }
        }
    }

    fun clear(context: Context) {
        synchronized(lock) {
            try {
                File(context.filesDir, LOG_FILE).writeText("")
            } catch (_: Exception) {}
        }
    }

    fun installCrashHandler(context: Context) {
        val appCtx = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            error(appCtx, "CRASH", "Thread ${thread.name}", throwable)
            previous?.uncaughtException(thread, throwable)
        }
    }
}
