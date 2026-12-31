package com.example.system

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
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
                        // Immediately arm ToneDesk Lock Screen before the display wakes again
                        requestLockScreen()
                        if (isAudioActiveCached) {
                            launchLockScreenActivity(safeCtx)
                        }
                    }

                    Intent.ACTION_SCREEN_ON -> {
                        // When waking up locked or with audio playing, keep Lock Screen pinned on top
                        if (isDeviceKeyguardLocked(safeCtx) || isAudioActiveCached || _lockScreenRequested.value) {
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
