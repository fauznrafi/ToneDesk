package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.DapPreferences
import com.example.model.LyricsDisplayBehavior
import com.example.model.LyricsProvider
import com.example.model.LyricsProviderSelectionMode
import com.example.ui.components.FormatBadge
import com.example.ui.theme.LocalToneColors

/**
 * Modular Lyrics & Plugins controls inside Settings:
 * - 4-mode Lyrics Display Behavior selector
 * - Multi-provider selection mode (Auto fallback vs Manual) and provider toggles
 * - Optional Romanization (CJK/JP/KR) & Indonesian Translation powered by Firebase AI Logic (no API key needed)
 */
@Composable
fun LyricsPluginsSection(
    prefs: DapPreferences,
    onLyricsDisplayBehaviorChange: (LyricsDisplayBehavior) -> Unit,
    onLyricsProviderModeChange: (LyricsProviderSelectionMode) -> Unit,
    onToggleLyricsProvider: (LyricsProvider) -> Unit,
    onManualLyricsProviderChange: (LyricsProvider) -> Unit,
    onEnableRomanizationChange: (Boolean) -> Unit,
    onEnableTranslationIdChange: (Boolean) -> Unit,
) {
    val toneColors = LocalToneColors.current

    Column(modifier = Modifier.fillMaxWidth()) {
        // Section label
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.Extension,
                contentDescription = null,
                tint = toneColors.activeAccent,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.settings_lyrics_section),
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 1) Lyrics Display Behavior (4 modes)
        Text(
            text = stringResource(R.string.settings_lyrics_behavior),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = stringResource(R.string.settings_lyrics_behavior_desc),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LyricsDisplayBehavior.entries.forEach { behavior ->
                val selected = prefs.lyricsDisplayBehavior == behavior
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.surfaceVariant
                            else MaterialTheme.colorScheme.surface,
                        )
                        .border(
                            width = 0.75.dp,
                            color = if (selected) toneColors.activeAccent.copy(alpha = 0.65f)
                            else toneColors.hairline,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .clickable { onLyricsDisplayBehaviorChange(behavior) }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("settings_lyrics_behavior_${behavior.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = behavior.label,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (selected) toneColors.activeAccent
                            else MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = behavior.subtitle,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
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

        // 2) Multi-Provider Lyrics Fetching & Auto/Manual mode
        Text(
            text = stringResource(R.string.settings_lyrics_providers),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = stringResource(R.string.settings_lyrics_providers_desc),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LyricsProviderSelectionMode.entries.forEach { mode ->
                val selected = prefs.lyricsProviderMode == mode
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
                            color = if (selected) MaterialTheme.colorScheme.primary else toneColors.hairline,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .clickable { onLyricsProviderModeChange(mode) }
                        .testTag("settings_lyrics_mode_${mode.name.lowercase()}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (mode == LyricsProviderSelectionMode.AUTO) "Auto Fallback" else "Manual Provider",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LyricsProvider.entries.forEach { provider ->
                val isAuto = prefs.lyricsProviderMode == LyricsProviderSelectionMode.AUTO
                val isEnabled = provider in prefs.enabledLyricsProviders
                val isManualSelected = prefs.manualLyricsProvider == provider
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if ((isAuto && isEnabled) || (!isAuto && isManualSelected)) 0.75f else 0.35f))
                        .border(
                            width = 0.75.dp,
                            color = if (!isAuto && isManualSelected) toneColors.activeAccent.copy(alpha = 0.65f)
                            else toneColors.hairline,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .clickable {
                            if (isAuto) onToggleLyricsProvider(provider)
                            else onManualLyricsProviderChange(provider)
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .testTag("settings_lyrics_provider_${provider.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = provider.label,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (!isAuto && isManualSelected) toneColors.activeAccent
                            else MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = provider.subtitle,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (isAuto) {
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { onToggleLyricsProvider(provider) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.background,
                                checkedTrackColor = toneColors.activeAccent,
                            ),
                            modifier = Modifier.testTag("settings_lyrics_provider_switch_${provider.name.lowercase()}"),
                        )
                    } else if (isManualSelected) {
                        FormatBadge(text = "SELECTED", accent = true)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(thickness = 0.5.dp, color = toneColors.hairline)
        Spacer(modifier = Modifier.height(12.dp))

        // 3) Optional Romanization & Indonesian Translation
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = toneColors.activeAccent,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.settings_lyrics_ai_section),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = stringResource(R.string.settings_lyrics_romanize),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.settings_lyrics_romanize_desc),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = prefs.enableRomanization,
                onCheckedChange = onEnableRomanizationChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.background,
                    checkedTrackColor = toneColors.activeAccent,
                ),
                modifier = Modifier.testTag("settings_lyrics_romanize_toggle"),
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = stringResource(R.string.settings_lyrics_translate_id),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.settings_lyrics_translate_id_desc),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = prefs.enableTranslationId,
                onCheckedChange = onEnableTranslationIdChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.background,
                    checkedTrackColor = toneColors.activeAccent,
                ),
                modifier = Modifier.testTag("settings_lyrics_translate_id_toggle"),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Keyless Gemini AI Logic status note
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                .border(0.75.dp, toneColors.hairline, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag("settings_gemini_ai_status"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = stringResource(R.string.settings_gemini_ai_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.settings_gemini_ai_helper),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FormatBadge(text = "GEMINI", accent = true)
        }
    }
}
