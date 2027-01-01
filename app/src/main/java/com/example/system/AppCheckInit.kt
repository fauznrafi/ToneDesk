package com.example.system

import android.content.Context
import android.content.Intent
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

private val appCheckLock = Any()

@Volatile
private var appCheckConfigured = false

@Volatile
private var appCheckWarning: String? = null

private val appCheckReadyDeferred = CompletableDeferred<String?>()

/**
 * Configures Firebase App Check safely and idempotently. Designed to run on [Dispatchers.IO]
 * so initial Library UI rendering is never blocked by Firebase/SharedPreferences setup.
 *
 * Returns a short diagnostic message if initialization failed, or null on success.
 * Catches Throwable so missing configs, linkage errors, or OEM quirks never force-close startup.
 */
fun configureAppCheck(context: Context, intent: Intent?): String? {
    val appContext = context.applicationContext
    val result = synchronized(appCheckLock) {
        if (appCheckConfigured) {
            return@synchronized appCheckWarning
        }
        val appReady = AppLogger.ensureFirebaseInitialized(appContext, TAG)
        if (!appReady) {
            val msg = "FirebaseApp unavailable (offline mode)"
            appCheckWarning = msg
            appCheckConfigured = true
            return@synchronized msg
        }

        val outcome = try {
            if (BuildConfig.DEBUG) {
                val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
                if (!debugToken.isNullOrEmpty()) {
                    try {
                        val persistenceKey = FirebaseApp.getInstance().persistenceKey
                        val prefs = appContext.getSharedPreferences(
                            "$DEBUG_STORE_PREFIX$persistenceKey",
                            Context.MODE_PRIVATE,
                        )
                        // CRITICAL: Synchronous commit() required before DebugAppCheckProviderFactory reads it.
                        prefs.edit()
                            .putString(DEBUG_SECRET_KEY, debugToken)
                            .commit()
                        AppLogger.info(TAG, "App Check debug secret configured successfully.")
                    } catch (t: Throwable) {
                        AppLogger.warn(TAG, "Could not persist App Check debug secret", t)
                    }
                } else {
                    AppLogger.warn(TAG, "No debug token found in Intent extra.")
                }

                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance(),
                )
                AppLogger.info(TAG, "DebugAppCheckProviderFactory installed.")
                logDebugAppCheckSecret(appContext)
                null
            } else {
                val resId = appContext.resources.getIdentifier(
                    RECAPTCHA_SITE_KEY_RES,
                    "string",
                    appContext.packageName,
                )
                if (resId != 0) {
                    val siteKey = appContext.getString(resId)
                    if (siteKey.isNotBlank()) {
                        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                            RecaptchaAppCheckProviderFactory.getInstance(siteKey),
                        )
                        AppLogger.info(TAG, "RecaptchaAppCheckProviderFactory installed (release build).")
                        null
                    } else {
                        val msg = "App Check key blank (AI terbatas)"
                        AppLogger.error(TAG, msg)
                        msg
                    }
                } else {
                    val msg = "App Check key missing (offline mode)"
                    AppLogger.error(TAG, msg)
                    msg
                }
            }
        } catch (t: Throwable) {
            AppLogger.error(TAG, "Failed to initialize Firebase App Check", t)
            "App Check error: ${t.localizedMessage ?: t.javaClass.simpleName}"
        }
        appCheckWarning = outcome
        appCheckConfigured = true
        outcome
    }
    if (!appCheckReadyDeferred.isCompleted) {
        appCheckReadyDeferred.complete(result)
    }
    return result
}

/**
 * Ensures FirebaseApp and App Check are initialized on [Dispatchers.IO].
 * Callers like [com.example.lyrics.LyricsAiEnhancer] or Firebase Auth init can suspend on this
 * without blocking initial UI rendering.
 */
suspend fun ensureAppCheckReadyAsync(context: Context, intent: Intent? = null): String? =
    withContext(Dispatchers.IO) {
        if (appCheckConfigured) {
            return@withContext appCheckWarning
        }
        configureAppCheck(context.applicationContext, intent)
    }

/**
 * Waits for background App Check configuration if already started, or runs it on [Dispatchers.IO].
 */
suspend fun awaitOrConfigureAppCheck(context: Context): String? =
    if (appCheckReadyDeferred.isCompleted) {
        appCheckWarning
    } else {
        ensureAppCheckReadyAsync(context.applicationContext, null)
    }

private fun readStoredDebugSecret(context: Context): String? = try {
    val persistenceKey = FirebaseApp.getInstance().persistenceKey
    val prefs = context.getSharedPreferences(
        "$DEBUG_STORE_PREFIX$persistenceKey",
        Context.MODE_PRIVATE,
    )
    prefs.getString(DEBUG_SECRET_KEY, null)?.takeIf { it.isNotBlank() }
} catch (t: Throwable) {
    AppLogger.warn(TAG, "Failed to read App Check debug secret from preferences", t)
    null
}

/**
 * Prints the App Check debug secret UUID (used in Firebase Console allow-list) to AppLogger.
 * Also requests a debug token once so the SDK generates and persists the secret if absent.
 */
private fun logDebugAppCheckSecret(context: Context) {
    try {
        val appContext = context.applicationContext
        var loggedSecret = readStoredDebugSecret(appContext)
        if (loggedSecret != null) {
            AppLogger.info(
                TAG,
                "App Check Debug Token (daftarkan di Firebase Console): $loggedSecret",
            )
        }

        FirebaseAppCheck.getInstance()
            .getAppCheckToken(false)
            .addOnCompleteListener { task ->
                try {
                    val afterSecret = readStoredDebugSecret(appContext)
                    if (afterSecret != null && afterSecret != loggedSecret) {
                        loggedSecret = afterSecret
                        AppLogger.info(
                            TAG,
                            "App Check Debug Token (daftarkan di Firebase Console): $afterSecret",
                        )
                    } else if (loggedSecret == null) {
                        AppLogger.warn(
                            TAG,
                            "App Check debug secret belum ditemukan di SharedPreferences.",
                        )
                    }

                    if (task.isSuccessful) {
                        AppLogger.info(TAG, "App Check debug token verified successfully.")
                    } else {
                        val err = task.exception
                        AppLogger.warn(
                            TAG,
                            "App Check token exchange gagal (pastikan debug token sudah terdaftar di Firebase Console): ${err?.localizedMessage ?: err?.javaClass?.simpleName}",
                            err,
                        )
                    }
                } catch (t: Throwable) {
                    AppLogger.warn(TAG, "Error handling App Check token callback", t)
                }
            }
    } catch (t: Throwable) {
        AppLogger.warn(TAG, "Could not retrieve App Check debug token", t)
    }
}


