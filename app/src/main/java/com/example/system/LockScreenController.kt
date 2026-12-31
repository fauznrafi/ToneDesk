package com.example.system

import android.app.Activity
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.view.WindowManager
import com.example.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Coordinates automatic Lock Screen activation across ToneNotificationListenerService,
 * MainActivity, and ToneDeskViewModel whenever the device screen turns off or wakes up locked.
 */
object LockScreenController {

    const val EXTRA_OPEN_LOCK_SCREEN = "com.example.EXTRA_OPEN_LOCK_SCREEN"
    private const val PREFS_NAME = "tonedesk_lock_bridge"
    private const val KEY_LOCK_MODE_ENABLED = "lock_mode_enabled"

    private val _lockScreenRequested = MutableStateFlow(false)
    val lockScreenRequested: StateFlow<Boolean> = _lockScreenRequested.asStateFlow()

    @Volatile
    private var lockScreenModeEnabledCached: Boolean = true

    @Volatile
    private var isAudioActiveCached: Boolean = false

    fun syncModeAndPlayback(
        context: Context,
        lockScreenModeEnabled: Boolean,
        isAudioActive: Boolean,
    ) {
        val modeChanged = lockScreenModeEnabledCached != lockScreenModeEnabled
        lockScreenModeEnabledCached = lockScreenModeEnabled
        isAudioActiveCached = isAudioActive
        if (modeChanged) {
            runCatching {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_LOCK_MODE_ENABLED, lockScreenModeEnabled)
                    .apply()
            }
        }
    }

    fun isLockScreenModeEnabled(context: Context): Boolean {
        return runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_LOCK_MODE_ENABLED, lockScreenModeEnabledCached)
        }.getOrDefault(lockScreenModeEnabledCached)
    }

    fun isDeviceKeyguardLocked(context: Context): Boolean {
        val km = context.getSystemService(KeyguardManager::class.java) ?: return false
        return km.isKeyguardLocked
    }

    fun requestLockScreen() {
        _lockScreenRequested.value = true
    }

    fun clearLockScreenRequest() {
        _lockScreenRequested.value = false
    }

    /**
     * Dismisses the Android system keyguard before running [onUnlocked].
     * On API 26+, uses KeyguardManager.requestDismissKeyguard so the user unlocks cleanly
     * in a single swipe and does not encounter a second lock screen when opening other apps.
     */
    fun dismissKeyguardAndRun(
        activity: Activity?,
        onUnlocked: () -> Unit,
        onCancelled: (() -> Unit)? = null,
    ) {
        if (activity == null) {
            onUnlocked()
            return
        }
        val km = activity.getSystemService(KeyguardManager::class.java)
        if (km == null || !km.isKeyguardLocked) {
            onUnlocked()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            km.requestDismissKeyguard(
                activity,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        activity.runOnUiThread { onUnlocked() }
                    }

                    override fun onDismissCancelled() {
                        activity.runOnUiThread { onCancelled?.invoke() }
                    }

                    override fun onDismissError() {
                        activity.runOnUiThread { onCancelled?.invoke() }
                    }
                },
            )
        } else {
            @Suppress("DEPRECATION")
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD)
            onUnlocked()
        }
    }

    /**
     * Brings MainActivity straight to the front on top of the system lock screen
     * with EXTRA_OPEN_LOCK_SCREEN so the dedicated Lock Screen UI is already showing
     * the instant the screen illuminates.
     */
    fun launchLockScreenActivity(context: Context) {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
            )
            putExtra(EXTRA_OPEN_LOCK_SCREEN, true)
        }
        runCatching { context.startActivity(intent) }
    }

    fun registerScreenStateReceiver(context: Context): BroadcastReceiver {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val safeCtx = ctx ?: context
                val action = intent?.action ?: return
                if (!isLockScreenModeEnabled(safeCtx)) return

                when (action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        // Arm ToneDesk Lock Screen UI state silently WITHOUT waking or turning the screen on.
                        // The transparent Lock Screen appears only when the user manually turns the screen on.
                        requestLockScreen()
                    }

                    Intent.ACTION_SCREEN_ON -> {
                        // User pressed Power to wake the screen: show ToneDesk Lock Screen over keyguard if locked.
                        if (isDeviceKeyguardLocked(safeCtx)) {
                            requestLockScreen()
                            launchLockScreenActivity(safeCtx)
                        }
                    }
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        return receiver
    }

    fun unregisterScreenStateReceiver(context: Context, receiver: BroadcastReceiver?) {
        if (receiver == null) return
        runCatching { context.unregisterReceiver(receiver) }
    }
}
