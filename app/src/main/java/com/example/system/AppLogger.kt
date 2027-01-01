package com.example.system

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Thread-safe in-memory debug & error ring buffer (max 100 entries) plus last-crash
 * persistence so runtime diagnostics from Firebase, App Check, Lyrics AI, online search,
 * and uncaught exceptions can be inspected and copied right inside Settings.
 */
object AppLogger {

    private const val MAX_ENTRIES = 100
    private const val PREFS_NAME = "tonedesk_debug_logs"
    private const val KEY_LAST_CRASH = "last_uncaught_crash"

    enum class Level { INFO, WARN, ERROR, FATAL }

    data class LogEntry(
        val id: Long,
        val timestamp: String,
        val level: Level,
        val tag: String,
        val message: String,
        val details: String? = null,
    )

    private val lock = Any()
    private val buffer = ArrayDeque<LogEntry>(MAX_ENTRIES)
    private var nextId = 1L
    private var handlerInstalled = false

    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    private fun nowFormatted(): String =
        SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())

    private fun throwableSummary(t: Throwable?): String? {
        if (t == null) return null
        val sw = StringWriter()
        t.printStackTrace(PrintWriter(sw))
        return sw.toString().lines().take(18).joinToString("\n").take(1400)
    }

    fun info(tag: String, message: String) {
        Log.i(tag, message)
        record(Level.INFO, tag, message, null)
    }

    fun warn(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) Log.w(tag, message, throwable) else Log.w(tag, message)
        record(Level.WARN, tag, message, throwableSummary(throwable))
    }

    fun error(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) Log.e(tag, message, throwable) else Log.e(tag, message)
        record(Level.ERROR, tag, message, throwableSummary(throwable))
    }

    fun fatal(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) Log.e(tag, message, throwable) else Log.e(tag, message)
        record(Level.FATAL, tag, message, throwableSummary(throwable))
    }

    private fun record(level: Level, tag: String, message: String, details: String?) {
        synchronized(lock) {
            if (buffer.size >= MAX_ENTRIES) {
                buffer.removeFirst()
            }
            buffer.addLast(
                LogEntry(
                    id = nextId++,
                    timestamp = nowFormatted(),
                    level = level,
                    tag = tag,
                    message = message.trim(),
                    details = details?.takeIf { it.isNotBlank() },
                ),
            )
            // Expose newest entries first for easy scanning in the viewer
            _entries.value = buffer.toList().asReversed()
        }
    }

    fun clear(context: Context? = null) {
        synchronized(lock) {
            buffer.clear()
            _entries.value = emptyList()
        }
        context?.let {
            runCatching {
                it.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .remove(KEY_LAST_CRASH)
                    .apply()
            }
        }
    }

    fun formatAll(): String {
        val snapshot = _entries.value
        if (snapshot.isEmpty()) return "ToneDesk Debug Logs: (empty)"
        return buildString {
            appendLine("=== ToneDesk Debug / Error Logs (${snapshot.size} entries) ===")
            snapshot.forEach { entry ->
                append("[${entry.timestamp}] [${entry.level.name}] [${entry.tag}] ${entry.message}")
                if (!entry.details.isNullOrBlank()) {
                    append('\n')
                    append(entry.details)
                }
                append("\n---\n")
            }
        }.trim()
    }

    fun installUncaughtExceptionHandler(context: Context) {
        val appContext = context.applicationContext
        synchronized(lock) {
            if (handlerInstalled) return
            handlerInstalled = true
        }
        // Restore any crash saved from the previous run
        runCatching {
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val savedCrash = prefs.getString(KEY_LAST_CRASH, null)
            if (!savedCrash.isNullOrBlank()) {
                record(Level.FATAL, "LastCrash", "Previous session uncaught exception", savedCrash)
            }
        }

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val summary = "Thread=${thread.name}: ${throwable.javaClass.name}: ${throwable.message}\n" +
                    throwableSummary(throwable).orEmpty()
                fatal("Uncaught", "Crash on thread ${thread.name}", throwable)
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_LAST_CRASH, summary.take(1800))
                    .commit()
            } catch (_: Throwable) {
                // Never mask the original crash
            } finally {
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
        info("AppLogger", "UncaughtExceptionHandler installed")
    }

    private val firebaseInitLock = Any()

    /**
     * Safely ensures FirebaseApp is initialized on [context] without ever throwing.
     * Logs exact resource availability (without logging secret values) so missing
     * google-services.json configs in CI builds are immediately visible in Debug Logs.
     */
    fun ensureFirebaseInitialized(context: Context, callerTag: String): Boolean {
        val appContext = context.applicationContext
        return synchronized(firebaseInitLock) {
            try {
                if (FirebaseApp.getApps(appContext).isNotEmpty()) {
                    return@synchronized true
                }
                val pkg = appContext.packageName
                val res = appContext.resources
                val hasAppId = res.getIdentifier("google_app_id", "string", pkg) != 0
                val hasApiKey = res.getIdentifier("google_api_key", "string", pkg) != 0
                val hasProjectId = res.getIdentifier("project_id", "string", pkg) != 0

                val initialized = FirebaseApp.initializeApp(appContext)
                if (initialized != null || FirebaseApp.getApps(appContext).isNotEmpty()) {
                    info(
                        callerTag,
                        "FirebaseApp initialized for $pkg (appId=$hasAppId, apiKey=$hasApiKey, projectId=$hasProjectId)",
                    )
                    true
                } else {
                    error(
                        callerTag,
                        "FirebaseApp.initializeApp returned null for $pkg (appId=$hasAppId, apiKey=$hasApiKey, projectId=$hasProjectId). Check google-services.json in APK build.",
                    )
                    false
                }
            } catch (t: Throwable) {
                error(
                    callerTag,
                    "FirebaseApp.initializeApp failed: ${t.javaClass.simpleName}: ${t.localizedMessage}",
                    t,
                )
                false
            }
        }
    }
}
