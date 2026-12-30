package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.AudioFormatType
import com.example.model.ReplayGainMode
import com.example.model.TrackItem
import com.example.ui.components.FormatBadge
import com.example.ui.theme.LocalToneColors
import com.example.viewmodel.ToneDeskUiState

private data class SignalNode(
    val stageTitle: String,
    val detail: String,
    val subDetail: String? = null,
    val isChanged: Boolean,
)

/**
 * Full vertical-node Signal Path inspector screen inspired by reTONE / Roon.
 * Displays:
 * - Header ("Signal path"), active track title & artist
 * - Prominent sample-rate conversion summary ("44.1 kHz / 16 bit → 48 kHz")
 * - Clear status badge: "BIT-PERFECT" or "CONVERTED - Converted to match the output"
 * - 5 vertical timeline nodes: File, Decode, Sample rate, Volume, Output
 * - Hollow ring (○) for unchanged, filled circle (●) for changed + legend at bottom
 */
@Composable
fun SignalPathScreen(
    state: ToneDeskUiState,
    onBack: () -> Unit,
    onOpenSoundSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }

    val toneColors = LocalToneColors.current
    val track = state.currentTrack
    val signal = state.signalPath
    val prefs = state.preferences

    val inputRateHz = track?.sampleRateHz ?: 44100
    val outputRateHz = signal.outputSampleRateHz
    val bitDepth = track?.bitDepth ?: 16

    val inKhzLabel = formatKhz(inputRateHz)
    val outKhzLabel = formatKhz(outputRateHz)

    val isSampleRateChanged = !prefs.bitPerfectModeEnabled &&
        (inputRateHz != outputRateHz || prefs.internalResamplingEnabled)

    val isBitPerfectPath = prefs.bitPerfectModeEnabled &&
        !prefs.internalResamplingEnabled &&
        !state.isSafeVolumeActive

    val isPureBitPerfectMode = prefs.bitPerfectModeEnabled

    val nodes = buildSignalNodes(
        state = state,
        track = track,
        inKhzLabel = inKhzLabel,
        outKhzLabel = outKhzLabel,
        isSampleRateChanged = isSampleRateChanged,
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("signal_path_screen"),
    ) {
        // Header row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("signal_path_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back_to_player),
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }

            Text(
                text = stringResource(R.string.signal_path_screen_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )

            IconButton(
                onClick = onOpenSoundSettings,
                modifier = Modifier.testTag("signal_path_open_sound_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = stringResource(R.string.nav_sound),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 6.dp),
        ) {
            // Active track info
            Text(
                text = track?.title ?: "No Active Track",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = track?.artist ?: "Select audio to inspect the signal path",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Hero Sample Rate Summary Card
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 0.75.dp,
                        color = if (isPureBitPerfectMode) toneColors.signalOk.copy(alpha = 0.55f)
                        else toneColors.activeAccent.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(16.dp),
                    ),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = if (isPureBitPerfectMode) {
                            "$inKhzLabel kHz / $bitDepth bit → $inKhzLabel kHz"
                        } else {
                            "$inKhzLabel kHz / $bitDepth bit → $outKhzLabel kHz"
                        },
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 21.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp,
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isPureBitPerfectMode) toneColors.signalOk
                                    else toneColors.activeAccent,
                                ),
                        )
                        Text(
                            text = if (isPureBitPerfectMode) {
                                stringResource(R.string.signal_path_status_bit_perfect)
                            } else {
                                stringResource(R.string.signal_path_status_converted)
                            },
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.0.sp,
                            ),
                            color = if (isPureBitPerfectMode) toneColors.signalOk
                            else toneColors.activeAccent,
                        )
                        if (state.isSafeVolumeActive) {
                            FormatBadge(text = "SAFE VOL", accent = true)
                        }
                    }

                    if (!isPureBitPerfectMode && !isBitPerfectPath) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.signal_path_converted_subtitle),
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.signal_path_bit_perfect_subtitle),
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(26.dp))

            // 5-Stage Vertical Node Timeline
            nodes.forEachIndexed { index, node ->
                val isLast = index == nodes.lastIndex
                SignalTimelineRow(
                    node = node,
                    isLast = isLast,
                )
            }

            Spacer(modifier = Modifier.height(18.dp))
            HorizontalDivider(thickness = 0.5.dp, color = toneColors.hairline)
            Spacer(modifier = Modifier.height(14.dp))

            // Legend: ○ unchanged  ● changed
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 18.dp)
                    .testTag("signal_path_legend"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .border(
                            width = 1.5.dp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            shape = CircleShape,
                        ),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.signal_path_legend_unchanged),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(modifier = Modifier.width(22.dp))

                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(toneColors.activeAccent),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.signal_path_legend_changed),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SignalTimelineRow(
    node: SignalNode,
    isLast: Boolean,
) {
    val toneColors = LocalToneColors.current
    val nodeColor = if (node.isChanged) toneColors.activeAccent else MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("signal_node_${node.stageTitle.lowercase().replace(" ", "_")}"),
        verticalAlignment = Alignment.Top,
    ) {
        // Left timeline track + circle node
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(24.dp),
        ) {
            Spacer(modifier = Modifier.height(5.dp))
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .then(
                        if (node.isChanged) {
                            Modifier
                                .clip(CircleShape)
                                .background(nodeColor)
                        } else {
                            Modifier
                                .clip(CircleShape)
                                .background(Color.Transparent)
                                .border(width = 1.8.dp, color = nodeColor, shape = CircleShape)
                        },
                    ),
            )
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(1.2.dp)
                        .height(52.dp)
                        .background(toneColors.hairline),
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        // Right node copy
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = if (isLast) 4.dp else 20.dp),
        ) {
            Text(
                text = node.stageTitle.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(
                    letterSpacing = 1.4.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = if (node.isChanged) toneColors.activeAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = node.detail,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (!node.subDetail.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = node.subDetail,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun buildSignalNodes(
    state: ToneDeskUiState,
    track: TrackItem?,
    inKhzLabel: String,
    outKhzLabel: String,
    isSampleRateChanged: Boolean,
): List<SignalNode> {
    val signal = state.signalPath
    val prefs = state.preferences

    // 1. File
    val formatLabel = track?.format?.label ?: "IDLE"
    val approxBitrate = estimateBitrateKbps(track)
    val fileDetail = if (track != null) {
        "$formatLabel • 2ch • $approxBitrate kbps average"
    } else {
        "No file loaded"
    }
    val fileSub = track?.let { "$inKhzLabel kHz / ${it.bitDepth}-bit source container" }

    // 2. Decode
    val decodeDetail = if (state.isExternalSessionActive) {
        state.externalAppLabel ?: "External Media Session"
    } else {
        "ToneDesk"
    }
    val decodeSub = if (state.isExternalSessionActive) {
        "Controlled via MediaSessionManager"
    } else {
        "Native PCM decoder pipeline"
    }

    // 3. Sample rate
    val sampleRateDetail: String
    val sampleRateSub: String?
    val sampleRateChanged: Boolean
    when {
        prefs.bitPerfectModeEnabled -> {
            sampleRateDetail = "Native $inKhzLabel kHz"
            sampleRateSub = "Resampling bypassed (bit-exact)"
            sampleRateChanged = false
        }
        prefs.internalResamplingEnabled -> {
            sampleRateDetail = "Resampled $inKhzLabel kHz → $outKhzLabel kHz"
            sampleRateSub = "ToneDesk internal resampling engine"
            sampleRateChanged = true
        }
        isSampleRateChanged -> {
            sampleRateDetail = "$inKhzLabel kHz → $outKhzLabel kHz"
            sampleRateSub = "Converted by Android mixer to match output"
            sampleRateChanged = true
        }
        else -> {
            sampleRateDetail = "Native $inKhzLabel kHz"
            sampleRateSub = "Matched to output clock"
            sampleRateChanged = false
        }
    }

    // 4. Volume
    val eqActive = !prefs.directOutputEnabled &&
        !prefs.bitPerfectModeEnabled &&
        state.eqBands.any { kotlin.math.abs(it.levelDb) > 0.1f }

    val volumeDetail: String
    val volumeSub: String?
    val volumeChanged: Boolean
    when {
        (prefs.bitPerfectModeEnabled || signal.isUsbDac) && state.isSafeVolumeActive -> {
            volumeDetail = "Direct USB / Safe Vol Active"
            volumeSub = "Capped to ${prefs.bitPerfectMaxSafeVolumePercent}%" +
                if (prefs.softRampInEnabled) " • Soft Ramp-In armed" else ""
            volumeChanged = true
        }
        prefs.bitPerfectModeEnabled -> {
            volumeDetail = "Direct USB / Hardware"
            volumeSub = "No software mixer attenuation"
            volumeChanged = false
        }
        prefs.replayGainMode != ReplayGainMode.OFF -> {
            volumeDetail = "Android mixer"
            volumeSub = "ReplayGain (${prefs.replayGainMode.label})" +
                if (eqActive) " • 5-Band EQ active" else ""
            volumeChanged = true
        }
        else -> {
            volumeDetail = "Android mixer"
            volumeSub = when {
                prefs.directOutputEnabled -> "System effects bypassed"
                eqActive -> "5-Band EQ active • ${prefs.volumeSteps} steps"
                else -> "${prefs.volumeSteps} volume steps"
            }
            volumeChanged = !prefs.directOutputEnabled
        }
    }

    // 5. Output
    val outputDetail = when {
        signal.isUsbDac -> signal.activeDeviceLabel.ifBlank { "USB DAC" }
        signal.isBluetooth -> "BLUETOOTH"
        signal.isWired -> signal.activeDeviceLabel.ifBlank { "WIRED 3.5MM" }
        else -> "SPEAKER"
    }
    val outputSub = if (prefs.bitPerfectModeEnabled && signal.isUsbDac) {
        "$inKhzLabel kHz direct stream"
    } else {
        "${signal.activeDeviceLabel} • $outKhzLabel kHz"
    }

    return listOf(
        SignalNode(stageTitle = "File", detail = fileDetail, subDetail = fileSub, isChanged = false),
        SignalNode(stageTitle = "Decode", detail = decodeDetail, subDetail = decodeSub, isChanged = false),
        SignalNode(stageTitle = "Sample rate", detail = sampleRateDetail, subDetail = sampleRateSub, isChanged = sampleRateChanged),
        SignalNode(stageTitle = "Volume", detail = volumeDetail, subDetail = volumeSub, isChanged = volumeChanged),
        SignalNode(stageTitle = "Output", detail = outputDetail, subDetail = outputSub, isChanged = false),
    )
}

private fun formatKhz(hz: Int): String {
    val khz = hz / 1000.0
    return if (khz % 1.0 == 0.0) "${khz.toInt()}" else "%.1f".format(khz)
}

private fun estimateBitrateKbps(track: TrackItem?): Int {
    if (track == null) return 0
    if (track.bitrateKbps > 0) return track.bitrateKbps
    val rawPcmKbps = (track.sampleRateHz * track.bitDepth * 2) / 1000
    return when (track.format) {
        AudioFormatType.WAV -> rawPcmKbps
        AudioFormatType.FLAC -> (rawPcmKbps * 0.65).toInt().coerceAtLeast(650)
        AudioFormatType.ALAC -> (rawPcmKbps * 0.68).toInt().coerceAtLeast(680)
        AudioFormatType.MP3 -> 320
        AudioFormatType.STREAM -> 320
        AudioFormatType.ALL -> 0
    }
}
