package com.example.media

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import com.example.model.SignalPathInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Monitors real Android audio output routing (USB DAC, Wired 3.5mm, Bluetooth, Built-in Speaker)
 * and native output sample rate via AudioManager + AudioDeviceCallback.
 */
class SignalPathMonitor(context: Context) {

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val _signalPath = MutableStateFlow(SignalPathInfo())
    val signalPath: StateFlow<SignalPathInfo> = _signalPath.asStateFlow()

    private var bitPerfectPreferred: Boolean = false
    private var directOutputEnabled: Boolean = false
    private var internalResamplingEnabled: Boolean = false
    private var replayGainMode: com.example.model.ReplayGainMode = com.example.model.ReplayGainMode.OFF
    private var safeVolumeActive: Boolean = false

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refresh()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refresh()
        }
    }

    fun start() {
        refresh()
        audioManager?.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
    }

    fun stop() {
        runCatching { audioManager?.unregisterAudioDeviceCallback(deviceCallback) }
    }

    fun setBitPerfectPreferred(enabled: Boolean) {
        bitPerfectPreferred = enabled
        refresh()
    }

    fun updateAudioEngineFlags(
        directOutput: Boolean,
        internalResampling: Boolean,
        replayGain: com.example.model.ReplayGainMode,
        bitPerfect: Boolean = bitPerfectPreferred,
        safeVolActive: Boolean = safeVolumeActive,
    ) {
        bitPerfectPreferred = bitPerfect
        directOutputEnabled = directOutput
        internalResamplingEnabled = internalResampling
        replayGainMode = replayGain
        safeVolumeActive = safeVolActive
        refresh()
    }

    fun refresh() {
        val manager = audioManager ?: return
        val outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val propRate = manager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 48000

        val usbDevice = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        }
        val wiredDevice = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_LINE_ANALOG ||
                it.type == AudioDeviceInfo.TYPE_LINE_DIGITAL
        }
        val btDevice = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
        }

        val active = usbDevice ?: wiredDevice ?: btDevice
        val productName = active?.productName?.toString()?.takeIf { it.isNotBlank() }

        val info = when {
            usbDevice != null -> SignalPathInfo(
                outputName = "USB DAC",
                outputSampleRateHz = usbDevice.sampleRates.maxOrNull() ?: propRate,
                isUsbDac = true,
                bitPerfectMode = bitPerfectPreferred,
                directOutputEnabled = directOutputEnabled,
                internalResamplingEnabled = internalResamplingEnabled,
                replayGainMode = replayGainMode,
                safeVolumeActive = safeVolumeActive,
                activeDeviceLabel = productName ?: "USB Audio Device",
            )
            wiredDevice != null -> SignalPathInfo(
                outputName = "3.5MM",
                outputSampleRateHz = propRate,
                isWired = true,
                bitPerfectMode = bitPerfectPreferred,
                directOutputEnabled = directOutputEnabled,
                internalResamplingEnabled = internalResamplingEnabled,
                replayGainMode = replayGainMode,
                safeVolumeActive = safeVolumeActive,
                activeDeviceLabel = productName ?: "Wired Headphones",
            )
            btDevice != null -> SignalPathInfo(
                outputName = "BT AUDIO",
                outputSampleRateHz = btDevice.sampleRates.maxOrNull() ?: propRate,
                isBluetooth = true,
                bitPerfectMode = bitPerfectPreferred,
                directOutputEnabled = directOutputEnabled,
                internalResamplingEnabled = internalResamplingEnabled,
                replayGainMode = replayGainMode,
                safeVolumeActive = safeVolumeActive,
                activeDeviceLabel = productName ?: "Bluetooth Output",
            )
            else -> SignalPathInfo(
                outputName = "SPEAKER",
                outputSampleRateHz = propRate,
                bitPerfectMode = bitPerfectPreferred,
                directOutputEnabled = directOutputEnabled,
                internalResamplingEnabled = internalResamplingEnabled,
                replayGainMode = replayGainMode,
                safeVolumeActive = safeVolumeActive,
                activeDeviceLabel = "Built-in Speaker",
            )
        }
        _signalPath.value = info
    }
}
