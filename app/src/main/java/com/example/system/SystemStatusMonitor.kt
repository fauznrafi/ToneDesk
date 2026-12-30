package com.example.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.example.model.SystemStatus
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Provides real live clock (HH:mm) and BatteryManager percentage for the custom minimalist status bar.
 */
object SystemStatusMonitor {

    fun observe(context: Context): Flow<SystemStatus> {
        val timeFlow = flow {
            val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
            while (true) {
                emit(formatter.format(Date()))
                delay(15_000L)
            }
        }

        val batteryFlow = callbackFlow {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    trySend(readBattery(intent))
                }
            }
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val sticky = context.registerReceiver(receiver, filter)
            trySend(readBattery(sticky))

            awaitClose {
                runCatching { context.unregisterReceiver(receiver) }
            }
        }

        return combine(timeFlow, batteryFlow) { time, (pct, charging) ->
            SystemStatus(
                timeFormatted = time,
                batteryPercent = pct,
                isCharging = charging,
            )
        }
    }

    private fun readBattery(intent: Intent?): Pair<Int, Boolean> {
        if (intent == null) return 100 to false
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 100
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return pct to charging
    }
}
