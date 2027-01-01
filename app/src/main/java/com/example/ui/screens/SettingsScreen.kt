package com.example.ui.screens

import android.os.Build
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PermMedia
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.LyricsDisplayBehavior
import com.example.model.LyricsProvider
import com.example.model.LyricsProviderSelectionMode
import com.example.model.QueueEndBehavior
import com.example.model.ScreenOffVolumeBehavior
import com.example.model.TrackClickBehavior
import com.example.system.AppLogger
import com.example.ui.components.DebugLogsDialog
import com.example.ui.components.FormatBadge
import com.example.ui.theme.DapThemeMode
import com.example.ui.theme.LocalToneColors
import com.example.viewmodel.ToneDeskUiState

@Composable
fun SettingsScreen(
    state: ToneDeskUiState,
    onBack: () -> Unit,
    onOpenHomePicker: () -> Unit,
    onOpenMediaListenerSettings: () -> Unit,
    onRequestAudioPermission: () -> Unit,
    onOpenDndSettings: () -> Unit,
    onVolumeStepsChange: (Int) -> Unit,
    onScreenOffVolumeBehaviorChange: (ScreenOffVolumeBehavior) -> Unit,
    onOpenAndroidSoundSettings: () -> Unit,
    onThemeModeChange: (DapThemeMode) -> Unit,
    onAlwaysShowLyricsChange: (Boolean) -> Unit,
    onAutoFetchLyricsOnlineChange: (Boolean) -> Unit,
    onLyricsDisplayBehaviorChange: (LyricsDisplayBehavior) -> Unit = {},
    onLyricsProviderModeChange: (LyricsProviderSelectionMode) -> Unit = {},
    onToggleLyricsProvider: (LyricsProvider) -> Unit = {},
    onManualLyricsProviderChange: (LyricsProvider) -> Unit = {},
    onEnableRomanizationChange: (Boolean) -> Unit = {},
    onEnableTranslationIdChange: (Boolean) -> Unit = {},
    onLyricsScaleChange: (Float) -> Unit,
    onAdjustLyricsOffset: (Long) -> Unit = {},
    onResetLyricsOffset: () -> Unit = {},
    onLockBlurChange: (Boolean) -> Unit,
    onPreviewLockScreen: () -> Unit,
    onFullScreenChange: (Boolean) -> Unit,
    onTrackClickBehaviorChange: (TrackClickBehavior) -> Unit,
    onQueueEndBehaviorChange: (QueueEndBehavior) -> Unit,
    onLockScreenModeChange: (Boolean) -> Unit,
    onOpenLibraryFolders: () -> Unit,
    onOpenSignalPath: () -> Unit,
    onOpenAndroidMainSettings: () -> Unit,
    onNetworkFeaturesChange: (Boolean) -> Unit,
    cloudAccountCard: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    BackHandler { onBack() }

    val toneColors = LocalToneColors.current
    val prefs = state.preferences
    val stepPresets = listOf(15, 30, 50, 100)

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
                modifier = Modifier.testTag("settings_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back_to_player),
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.settings_subtitle),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            cloudAccountCard?.invoke()

            // 1) Volume Control Card (Volume Steps + Screen-off volume behavior)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.75.dp, toneColors.hairline, RoundedCornerShape(16.dp)),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            tint = toneColors.activeAccent,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.settings_volume_section),
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.settings_volume_steps),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.settings_volume_steps_desc),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        stepPresets.forEach { step ->
                            val selected = prefs.volumeSteps == step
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
                                    .clickable { onVolumeStepsChange(step) }
                                    .testTag("volume_steps_$step"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "$step",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(thickness = 0.5.dp, color = toneColors.hairline)
                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = stringResource(R.string.settings_screen_off_volume),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ScreenOffVolumeBehavior.entries.forEach { behavior ->
                            val selected = prefs.screenOffVolumeBehavior == behavior
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.surfaceVariant
                                        else MaterialTheme.colorScheme.surface,
                                    )
                                    .border(
                                        0.75.dp,
                                        if (selected) toneColors.activeAccent.copy(alpha = 0.65f)
                                        else toneColors.hairline,
                                        RoundedCornerShape(10.dp),
                                    )
                                    .clickable { onScreenOffVolumeBehaviorChange(behavior) }
                                    .padding(horizontal = 14.dp, vertical = 11.dp)
                                    .testTag("screen_off_vol_${behavior.name.lowercase()}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = behavior.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (selected) toneColors.activeAccent
                                        else MaterialTheme.colorScheme.onBackground,
                                    )
                                    Text(
                                        text = behavior.subtitle,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (selected) {
                                    FormatBadge(text = "ACTIVE", accent = true)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(thickness = 0.5.dp, color = toneColors.hairline)
                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = stringResource(R.string.sound_safe_vol_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.sound_safe_vol_helper),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = stringResource(R.string.sound_soft_ramp_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.sound_soft_ramp_desc),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 2) Launcher & Permissions Group
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.75.dp, toneColors.hairline, RoundedCornerShape(16.dp)),
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    SettingsActionRow(
                        icon = Icons.Rounded.Home,
                        title = stringResource(R.string.settings_home_role),
                        subtitle = stringResource(R.string.settings_home_desc),
                        badgeText = stringResource(R.string.settings_set_home),
                        isPositive = false,
                        testTag = "settings_home_picker_row",
                        onClick = onOpenHomePicker,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = toneColors.hairline)
                    SettingsActionRow(
                        icon = Icons.Rounded.NotificationsActive,
                        title = stringResource(R.string.settings_media_access),
                        subtitle = stringResource(R.string.settings_media_desc),
                        badgeText = if (state.isMediaListenerGranted) stringResource(R.string.settings_status_active)
                        else stringResource(R.string.settings_status_needed),
                        isPositive = state.isMediaListenerGranted,
                        testTag = "settings_media_access_row",
                        onClick = onOpenMediaListenerSettings,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = toneColors.hairline)
                    SettingsActionRow(
                        icon = Icons.Rounded.PermMedia,
                        title = stringResource(R.string.settings_audio_perm),
                        subtitle = stringResource(R.string.settings_audio_desc),
                        badgeText = if (state.hasAudioPermission) stringResource(R.string.settings_status_active)
                        else stringResource(R.string.settings_status_needed),
                        isPositive = state.hasAudioPermission,
                        testTag = "settings_audio_perm_row",
                        onClick = onRequestAudioPermission,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = toneColors.hairline)
                    SettingsActionRow(
                        icon = Icons.Rounded.NotificationsOff,
                        title = stringResource(R.string.settings_dnd_perm),
                        subtitle = stringResource(R.string.settings_dnd_desc),
                        badgeText = if (state.isDndPolicyGranted) stringResource(R.string.settings_status_active)
                        else stringResource(R.string.settings_status_needed),
                        isPositive = state.isDndPolicyGranted,
                        testTag = "settings_dnd_perm_row",
                        onClick = onOpenDndSettings,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = toneColors.hairline)
                    SettingsActionRow(
                        icon = Icons.Rounded.Settings,
                        title = stringResource(R.string.sound_system_audio),
                        subtitle = stringResource(R.string.sound_system_audio_desc),
                        badgeText = stringResource(R.string.settings_open),
                        isPositive = false,
                        testTag = "settings_android_sound_row",
                        onClick = onOpenAndroidSoundSettings,
                    )
                }
            }

            // 3) Surface Theme Picker
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.75.dp, toneColors.hairline, RoundedCornerShape(16.dp)),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.settings_theme).uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DapThemeMode.entries.forEach { mode ->
                            val selected = prefs.themeMode == mode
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
                                        width = 0.75.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary
                                        else toneColors.hairline,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable { onThemeModeChange(mode) }
                                    .testTag("settings_theme_${mode.name.lowercase()}"),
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

            // 4) Lyrics & Lock Screen Display Options
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.75.dp, toneColors.hairline, RoundedCornerShape(16.dp)),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    LyricsPluginsSection(
                        prefs = prefs,
                        onLyricsDisplayBehaviorChange = onLyricsDisplayBehaviorChange,
                        onLyricsProviderModeChange = onLyricsProviderModeChange,
                        onToggleLyricsProvider = onToggleLyricsProvider,
                        onManualLyricsProviderChange = onManualLyricsProviderChange,
                        onEnableRomanizationChange = onEnableRomanizationChange,
                        onEnableTranslationIdChange = onEnableTranslationIdChange,
                    )

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(thickness = 0.5.dp, color = toneColors.hairline)
                    Spacer(modifier = Modifier.height(10.dp))

                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_auto_fetch_lyrics),
                        subtitle = if (prefs.networkFeaturesEnabled) {
                            stringResource(R.string.settings_auto_fetch_lyrics_desc)
                        } else {
                            stringResource(R.string.settings_auto_fetch_offline_hint)
                        },
                        checked = prefs.autoFetchLyricsOnline && prefs.networkFeaturesEnabled,
                        testTag = "settings_auto_fetch_lyrics_toggle",
                        onCheckedChange = onAutoFetchLyricsOnlineChange,
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "${stringResource(R.string.settings_lyrics_size)}  ${(prefs.lyricsScalePercent * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        value = prefs.lyricsScalePercent,
                        onValueChange = onLyricsScaleChange,
                        valueRange = 0.85f..1.30f,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.onBackground,
                            activeTrackColor = toneColors.activeAccent,
                            inactiveTrackColor = toneColors.hairline,
                        ),
                        modifier = Modifier.testTag("settings_lyrics_scale_slider"),
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.settings_lyrics_offset),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.settings_lyrics_offset_desc),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val offsetSec = prefs.lyricsOffsetMs / 1000.0
                    val offsetText = when {
                        prefs.lyricsOffsetMs == 0L -> "0.0s"
                        prefs.lyricsOffsetMs > 0L -> "+%.1fs".format(offsetSec)
                        else -> "%.1fs".format(offsetSec)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(0.75.dp, toneColors.hairline, RoundedCornerShape(10.dp))
                                .clickable { onAdjustLyricsOffset(-500L) }
                                .testTag("settings_lyrics_offset_minus"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "−0.5s",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(
                                    0.75.dp,
                                    if (prefs.lyricsOffsetMs != 0L) toneColors.activeAccent else toneColors.hairline,
                                    RoundedCornerShape(10.dp),
                                )
                                .clickable(onClick = onResetLyricsOffset)
                                .testTag("settings_lyrics_offset_reset"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = offsetText,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (prefs.lyricsOffsetMs != 0L) toneColors.activeAccent
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(0.75.dp, toneColors.hairline, RoundedCornerShape(10.dp))
                                .clickable { onAdjustLyricsOffset(500L) }
                                .testTag("settings_lyrics_offset_plus"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "+0.5s",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(thickness = 0.5.dp, color = toneColors.hairline)
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_lock_blur),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Switch(
                            checked = prefs.lockScreenFrostedBlur,
                            onCheckedChange = onLockBlurChange,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.background,
                                checkedTrackColor = toneColors.activeAccent,
                            ),
                            modifier = Modifier.testTag("settings_lock_blur_toggle"),
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onPreviewLockScreen,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_preview_lock_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.settings_auto_lock_hint),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }

            // 5) DISPLAY & PLAYBACK
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.75.dp, toneColors.hairline, RoundedCornerShape(16.dp)),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Fullscreen,
                            contentDescription = null,
                            tint = toneColors.activeAccent,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.settings_display_playback_section),
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_full_screen),
                        subtitle = stringResource(R.string.settings_full_screen_desc),
                        checked = prefs.fullScreenImmersive,
                        testTag = "settings_full_screen_toggle",
                        onCheckedChange = onFullScreenChange,
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(thickness = 0.5.dp, color = toneColors.hairline)
                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = stringResource(R.string.settings_when_pick_track),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TrackClickBehavior.entries.forEach { behavior ->
                            val selected = prefs.trackClickBehavior == behavior
                            SettingsChoiceChip(
                                label = behavior.label,
                                selected = selected,
                                testTag = "settings_track_click_${behavior.name.lowercase()}",
                                modifier = Modifier.weight(1f),
                                onClick = { onTrackClickBehaviorChange(behavior) },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.settings_when_list_ends),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        QueueEndBehavior.entries.forEach { behavior ->
                            val selected = prefs.queueEndBehavior == behavior
                            SettingsChoiceChip(
                                label = behavior.label,
                                selected = selected,
                                testTag = "settings_queue_end_${behavior.name.lowercase()}",
                                modifier = Modifier.weight(1f),
                                onClick = { onQueueEndBehaviorChange(behavior) },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(thickness = 0.5.dp, color = toneColors.hairline)
                    Spacer(modifier = Modifier.height(10.dp))

                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_lock_screen_mode),
                        subtitle = stringResource(R.string.settings_lock_screen_mode_desc),
                        checked = prefs.lockScreenModeEnabled,
                        testTag = "settings_lock_screen_mode_toggle",
                        onCheckedChange = onLockScreenModeChange,
                    )
                }
            }

            // 6) DEVICE & LIBRARY
            val deviceModel = remember {
                listOf(Build.MANUFACTURER, Build.MODEL)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                    .replaceFirstChar { it.uppercase() }
            }
            val outKhz = state.signalPath.outputSampleRateHz / 1000.0
            val outKhzLabel = if (outKhz % 1.0 == 0.0) "${outKhz.toInt()} kHz" else "%.1f kHz".format(outKhz)
            val deviceAudioSummary = "$deviceModel · ${state.signalPath.activeDeviceLabel} • $outKhzLabel"
            val whitelistCount = prefs.whitelistFolderUris.size + prefs.whitelistFolderPaths.size
            val foldersBadge = if (whitelistCount > 0) "$whitelistCount SEL" else "ALL"

            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.75.dp, toneColors.hairline, RoundedCornerShape(16.dp)),
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = toneColors.activeAccent,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.settings_device_library_section),
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    SettingsActionRow(
                        icon = Icons.Rounded.Folder,
                        title = stringResource(R.string.settings_library_folders),
                        subtitle = stringResource(R.string.settings_library_folders_desc),
                        badgeText = foldersBadge,
                        isPositive = whitelistCount > 0,
                        testTag = "settings_library_folders_row",
                        onClick = onOpenLibraryFolders,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = toneColors.hairline)
                    SettingsActionRow(
                        icon = Icons.Rounded.Speaker,
                        title = stringResource(R.string.settings_device_audio),
                        subtitle = deviceAudioSummary,
                        badgeText = if (state.signalPath.bitPerfectMode) "BIT-PERF" else outKhzLabel,
                        isPositive = state.signalPath.isExternalOutput || state.signalPath.bitPerfectMode,
                        testTag = "settings_device_audio_row",
                        onClick = onOpenSignalPath,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = toneColors.hairline)
                    SettingsActionRow(
                        icon = Icons.Rounded.Settings,
                        title = stringResource(R.string.settings_android_settings),
                        subtitle = stringResource(R.string.settings_android_settings_desc),
                        badgeText = stringResource(R.string.settings_open),
                        isPositive = false,
                        testTag = "settings_android_main_row",
                        onClick = onOpenAndroidMainSettings,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = toneColors.hairline)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (prefs.networkFeaturesEnabled) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                            contentDescription = null,
                            tint = if (prefs.networkFeaturesEnabled) toneColors.activeAccent
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_network_features),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = stringResource(R.string.settings_network_features_desc),
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = prefs.networkFeaturesEnabled,
                            onCheckedChange = onNetworkFeaturesChange,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.background,
                                checkedTrackColor = toneColors.activeAccent,
                            ),
                            modifier = Modifier.testTag("settings_network_features_toggle"),
                        )
                    }
                    HorizontalDivider(color = toneColors.hairline)
                    val debugLogs by AppLogger.entries.collectAsStateWithLifecycle()
                    val errorCount = debugLogs.count {
                        it.level == AppLogger.Level.ERROR || it.level == AppLogger.Level.FATAL
                    }
                    var showDebugLogs by remember { mutableStateOf(false) }
                    SettingsActionRow(
                        icon = Icons.Rounded.BugReport,
                        title = stringResource(R.string.settings_debug_logs_title),
                        subtitle = stringResource(R.string.settings_debug_logs_desc),
                        badgeText = if (errorCount > 0) "$errorCount ERR" else "${debugLogs.size} LOG",
                        isPositive = errorCount == 0,
                        testTag = "settings_debug_logs_row",
                        onClick = { showDebugLogs = true },
                    )
                    if (showDebugLogs) {
                        DebugLogsDialog(onDismiss = { showDebugLogs = false })
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    val toneColors = LocalToneColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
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
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.background,
                checkedTrackColor = toneColors.activeAccent,
            ),
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun SettingsChoiceChip(
    label: String,
    selected: Boolean,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val toneColors = LocalToneColors.current
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant,
            )
            .border(
                width = 0.75.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else toneColors.hairline,
                shape = RoundedCornerShape(10.dp),
            )
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
            color = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badgeText: String,
    isPositive: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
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
        Spacer(modifier = Modifier.width(8.dp))
        FormatBadge(text = badgeText, accent = isPositive)
    }
}
