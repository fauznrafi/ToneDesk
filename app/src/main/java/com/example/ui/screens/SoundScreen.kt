package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ReplayGainMode
import com.example.ui.components.FormatBadge
import com.example.ui.theme.LocalToneColors
import com.example.viewmodel.ToneDeskUiState

@Composable
fun SoundScreen(
    state: ToneDeskUiState,
    onBack: () -> Unit,
    onToggleSilentDap: () -> Unit,
    onGrantDndPolicy: () -> Unit,
    onToggleUsbDirect: (Boolean) -> Unit,
    onToggleBitPerfect: (Boolean) -> Unit,
    onMaxSafeVolumeChange: (Int) -> Unit,
    onToggleSoftRampIn: (Boolean) -> Unit,
    onToggleAllowSpeaker: (Boolean) -> Unit,
    onToggleDirectOutput: (Boolean) -> Unit,
    onToggleInternalResampling: (Boolean) -> Unit,
    onReplayGainChange: (ReplayGainMode) -> Unit,
    onEqBandChange: (Int, Float) -> Unit,
    onResetEq: () -> Unit,
    onOpenAndroidSoundSettings: () -> Unit,
    onOpenSystemAudioEffects: () -> Unit,
    onOpenSignalPathDetail: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }

    val toneColors = LocalToneColors.current
    val signal = state.signalPath
    val prefs = state.preferences

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("sound_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back_to_player),
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.sound_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.sound_subtitle),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Subtle status toast banner for Speaker Guard / Direct Output / Volume feedback
        if (!state.statusBannerMessage.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(toneColors.activeAccent.copy(alpha = 0.14f))
                    .padding(horizontal = 20.dp, vertical = 7.dp),
            ) {
                Text(
                    text = state.statusBannerMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = toneColors.activeAccent,
                    maxLines = 1,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1) Live Technical Signal Path Readout Card (preserved + live engine badges; tap to inspect node graph)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 0.75.dp,
                        color = if (signal.isUsbDac || prefs.directOutputEnabled || prefs.bitPerfectModeEnabled) {
                            toneColors.signalOk.copy(alpha = 0.55f)
                        } else toneColors.hairline,
                        shape = RoundedCornerShape(16.dp),
                    )
                    .clickable(onClick = onOpenSignalPathDetail)
                    .testTag("sound_signal_path_card"),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.sound_signal_path).uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (state.isSafeVolumeActive) {
                                FormatBadge(text = stringResource(R.string.sound_safe_vol_badge), accent = true)
                            }
                            if (prefs.replayGainMode != ReplayGainMode.OFF && !prefs.bitPerfectModeEnabled) {
                                FormatBadge(text = "RG:${prefs.replayGainMode.label.uppercase()}", accent = true)
                            }
                            FormatBadge(
                                text = when {
                                    prefs.bitPerfectModeEnabled -> "BIT-PERFECT"
                                    signal.isUsbDac -> "USB DAC"
                                    prefs.directOutputEnabled -> "DIRECT"
                                    else -> "PCM OUTPUT"
                                },
                                accent = prefs.bitPerfectModeEnabled || signal.isUsbDac || prefs.directOutputEnabled,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (signal.isUsbDac || prefs.directOutputEnabled) toneColors.signalOk
                                    else toneColors.activeAccent,
                                ),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = signal.formatLine(state.currentTrack),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(thickness = 0.5.dp, color = toneColors.hairline)
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = when {
                                    signal.isUsbDac -> Icons.Rounded.Usb
                                    signal.isWired || signal.isBluetooth -> Icons.Rounded.Headphones
                                    else -> Icons.Rounded.Speaker
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.sound_output_device),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = signal.activeDeviceLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                            }
                        }
                        Text(
                            text = "${signal.outputSampleRateHz / 1000.0} kHz",
                            style = MaterialTheme.typography.labelLarge,
                            color = toneColors.activeAccent,
                        )
                    }
                }
            }

            // 1.5) Bit-Perfect Mode & Safety Volume Guard (Hearing Protection)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 0.75.dp,
                        color = if (prefs.bitPerfectModeEnabled || state.isSafeVolumeActive) {
                            toneColors.signalOk.copy(alpha = 0.6f)
                        } else toneColors.hairline,
                        shape = RoundedCornerShape(16.dp),
                    ),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Security,
                                contentDescription = null,
                                tint = if (prefs.bitPerfectModeEnabled || state.isSafeVolumeActive) {
                                    toneColors.signalOk
                                } else toneColors.activeAccent,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.sound_safe_vol_title).uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (state.isSafeVolumeActive) {
                            FormatBadge(text = stringResource(R.string.sound_safe_vol_badge), accent = true)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    SoundToggleRow(
                        icon = Icons.Rounded.HighQuality,
                        title = stringResource(R.string.sound_bit_perfect_title),
                        subtitle = stringResource(R.string.sound_bit_perfect_desc),
                        checked = prefs.bitPerfectModeEnabled,
                        accentColor = toneColors.signalOk,
                        testTag = "sound_bit_perfect_switch",
                        onCheckedChange = onToggleBitPerfect,
                    )

                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = toneColors.hairline,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.sound_safe_vol_slider),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "${prefs.bitPerfectMaxSafeVolumePercent}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = toneColors.activeAccent,
                        )
                    }
                    Slider(
                        value = prefs.bitPerfectMaxSafeVolumePercent.toFloat(),
                        onValueChange = { onMaxSafeVolumeChange(it.toInt()) },
                        valueRange = 10f..100f,
                        steps = 17, // 5% increments (10, 15, 20, ... 100)
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.onBackground,
                            activeTrackColor = toneColors.signalOk,
                            inactiveTrackColor = toneColors.hairline,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sound_max_safe_vol_slider"),
                    )
                    Text(
                        text = stringResource(R.string.sound_safe_vol_helper),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    SoundToggleRow(
                        icon = Icons.Rounded.Tune,
                        title = stringResource(R.string.sound_soft_ramp_title),
                        subtitle = stringResource(R.string.sound_soft_ramp_desc),
                        checked = prefs.softRampInEnabled,
                        accentColor = toneColors.activeAccent,
                        testTag = "sound_soft_ramp_switch",
                        onCheckedChange = onToggleSoftRampIn,
                    )
                }
            }

            // 2) Silent DAP Mode (clearly states muting ringtones, notifications, alarms, and touch sounds)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        0.75.dp,
                        if (state.isSilentDapActive) toneColors.activeAccent.copy(alpha = 0.55f)
                        else toneColors.hairline,
                        RoundedCornerShape(16.dp),
                    ),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsOff,
                                contentDescription = null,
                                tint = if (state.isSilentDapActive) toneColors.activeAccent
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.sound_silent_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                                Text(
                                    text = stringResource(R.string.sound_silent_desc),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = state.isSilentDapActive,
                            onCheckedChange = { onToggleSilentDap() },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.background,
                                checkedTrackColor = toneColors.activeAccent,
                            ),
                            modifier = Modifier.testTag("sound_silent_dap_switch"),
                        )
                    }
                    if (!state.isDndPolicyGranted) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onGrantDndPolicy,
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onBackground,
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("sound_grant_dnd_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.sound_dnd_grant),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }

            // 3) Audiophile Output & Resampling Engine Card
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.75.dp, toneColors.hairline, RoundedCornerShape(16.dp)),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = stringResource(R.string.sound_engine_section),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    // Allow Speaker Playback toggle
                    SoundToggleRow(
                        icon = Icons.Rounded.VolumeOff,
                        title = stringResource(R.string.sound_allow_speaker),
                        subtitle = stringResource(R.string.sound_allow_speaker_desc),
                        checked = prefs.allowSpeakerPlayback,
                        accentColor = toneColors.activeAccent,
                        testTag = "sound_allow_speaker_switch",
                        onCheckedChange = onToggleAllowSpeaker,
                    )

                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = toneColors.hairline,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )

                    // Direct Output toggle
                    SoundToggleRow(
                        icon = Icons.Rounded.Memory,
                        title = stringResource(R.string.sound_direct_output),
                        subtitle = stringResource(R.string.sound_direct_output_desc),
                        checked = prefs.directOutputEnabled,
                        accentColor = toneColors.signalOk,
                        testTag = "sound_direct_output_switch",
                        onCheckedChange = onToggleDirectOutput,
                    )

                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = toneColors.hairline,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )

                    // Internal Resampling toggle (dimmed when Bit-Perfect bypasses resampling)
                    Box(modifier = Modifier.alpha(if (prefs.bitPerfectModeEnabled) 0.48f else 1f)) {
                        SoundToggleRow(
                            icon = Icons.Rounded.Tune,
                            title = stringResource(R.string.sound_internal_resampling),
                            subtitle = if (prefs.bitPerfectModeEnabled) {
                                "Bypassed while Bit-Perfect Mode is active."
                            } else stringResource(R.string.sound_internal_resampling_desc),
                            checked = prefs.internalResamplingEnabled && !prefs.bitPerfectModeEnabled,
                            accentColor = toneColors.signalOk,
                            testTag = "sound_internal_resampling_switch",
                            onCheckedChange = {
                                if (!prefs.bitPerfectModeEnabled) onToggleInternalResampling(it)
                            },
                        )
                    }

                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = toneColors.hairline,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )

                    // Direct USB DAC preference (preserved)
                    SoundToggleRow(
                        icon = Icons.Rounded.Usb,
                        title = stringResource(R.string.sound_usb_direct),
                        subtitle = "Prioritize external USB DAC route labeling and headroom preservation.",
                        checked = prefs.usbDirectPreferred,
                        accentColor = toneColors.signalOk,
                        testTag = "sound_usb_direct_switch",
                        onCheckedChange = onToggleUsbDirect,
                    )

                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = toneColors.hairline,
                        modifier = Modifier.padding(vertical = 14.dp),
                    )

                    // ReplayGain (Off / Track / Album)
                    Text(
                        text = stringResource(R.string.sound_replay_gain),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.sound_replay_gain_desc),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ReplayGainMode.entries.forEach { mode ->
                            val selected = prefs.replayGainMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceVariant,
                                    )
                                    .border(
                                        0.75.dp,
                                        if (selected) MaterialTheme.colorScheme.primary else toneColors.hairline,
                                        RoundedCornerShape(10.dp),
                                    )
                                    .clickable { onReplayGainChange(mode) }
                                    .testTag("replay_gain_${mode.name.lowercase()}"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // 4) 5-Band Hardware Equalizer (preserved; gracefully shows BYPASSED state when Direct Output or Bit-Perfect is ON)
            val eqBypassed = prefs.directOutputEnabled || prefs.bitPerfectModeEnabled
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.75.dp, toneColors.hairline, RoundedCornerShape(16.dp))
                    .alpha(if (eqBypassed) 0.56f else 1f),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.sound_eq_title).uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (eqBypassed) {
                                FormatBadge(text = stringResource(R.string.sound_eq_bypassed), accent = true)
                            }
                        }
                        TextButton(
                            onClick = onResetEq,
                            enabled = !eqBypassed,
                            modifier = Modifier.testTag("sound_eq_reset_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.sound_eq_reset),
                                style = MaterialTheme.typography.labelMedium,
                                color = toneColors.activeAccent,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    state.eqBands.forEach { band ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${band.label}Hz",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(52.dp),
                            )
                            Slider(
                                value = band.levelDb,
                                onValueChange = { onEqBandChange(band.index, it) },
                                enabled = !eqBypassed,
                                valueRange = band.minDb..band.maxDb,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.onBackground,
                                    activeTrackColor = toneColors.activeAccent,
                                    inactiveTrackColor = toneColors.hairline,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("eq_band_${band.index}"),
                            )
                            val sign = if (band.levelDb > 0.05f) "+" else ""
                            Text(
                                text = "$sign${"%.1f".format(band.levelDb)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.width(42.dp),
                            )
                        }
                    }
                }
            }

            // 5) Android Sound Settings & System Equalizer Shortcuts
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.75.dp, toneColors.hairline, RoundedCornerShape(16.dp)),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            tint = toneColors.activeAccent,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.sound_system_audio),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = stringResource(R.string.sound_system_audio_desc),
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = onOpenAndroidSoundSettings,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("sound_open_android_settings"),
                        ) {
                            Text(
                                text = "System Sound",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenSystemAudioEffects,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("sound_open_audio_effects"),
                        ) {
                            Text(
                                text = stringResource(R.string.sound_system_effects),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SoundToggleRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    accentColor: androidx.compose.ui.graphics.Color,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (checked) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.background,
                checkedTrackColor = accentColor,
            ),
            modifier = Modifier.testTag(testTag),
        )
    }
}
