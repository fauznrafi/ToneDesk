package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.lyrics.LrcParser
import com.example.model.LyricsDisplayBehavior
import com.example.model.LyricsDocument
import com.example.model.RepeatMode
import com.example.model.TrackSource
import com.example.ui.components.FormatBadge
import com.example.ui.components.TrackArtwork
import com.example.ui.components.formatTimeMs
import com.example.ui.theme.LocalToneColors
import com.example.viewmodel.ToneDeskUiState

/**
 * Main Menu (Home Screen) matching the minimalist DAP architecture:
 * 1) Hero square album art (sized proportionally so lyrics always have generous breathing room)
 * 2) Song Title & Artist right below cover art
 * 3) Inline Synced Lyrics (2-3 lines, active line bright, surrounding lines dimmed) ALWAYS visible with cover art
 * 4) Minimalist seekbar with timestamps + Shuffle, Prev, Large Circular Play/Pause, Next, Repeat
 * 5) Technical Signal Path readout right below transport controls
 */
@Composable
fun MainPlayerScreen(
    state: ToneDeskUiState,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenSoundTab: () -> Unit,
    onOpenLockScreen: () -> Unit,
    onOpenFullLyrics: () -> Unit,
    onDisconnectExternal: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val track = state.currentTrack
    val toneColors = LocalToneColors.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.45f),
                        MaterialTheme.colorScheme.background,
                    ),
                ),
            ),
    ) {
        val isWide = maxWidth >= 680.dp

        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 36.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(36.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    HeroAlbumArt(
                        track = track,
                        onClick = onOpenLockScreen,
                        modifier = Modifier
                            .widthIn(max = 320.dp)
                            .fillMaxWidth(0.86f)
                            .aspectRatio(1f),
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1.1f)
                        .widthIn(max = 460.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    TrackTitleBlock(
                        state = state,
                        onDisconnectExternal = onDisconnectExternal,
                    )
                    val behaviorWide = state.preferences.lyricsDisplayBehavior
                    when {
                        behaviorWide == LyricsDisplayBehavior.ALWAYS_SHOW ||
                            (behaviorWide == LyricsDisplayBehavior.SHOW_WHEN_AVAILABLE && !state.lyrics.isEmpty) -> {
                            Spacer(modifier = Modifier.height(18.dp))
                            InlineSyncedLyrics(
                                lyrics = state.lyrics,
                                positionMs = state.positionMs,
                                offsetMs = state.preferences.lyricsOffsetMs,
                                scale = state.preferences.lyricsScalePercent,
                                onOpenFullLyrics = onOpenFullLyrics,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(108.dp),
                            )
                        }
                        behaviorWide == LyricsDisplayBehavior.LEAVE_MANUAL -> {
                            Spacer(modifier = Modifier.height(14.dp))
                            Surface(
                                onClick = onOpenFullLyrics,
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                                contentColor = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("main_manual_lyrics_button_wide"),
                            ) {
                                Text(
                                    text = stringResource(R.string.main_show_lyrics_manual),
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(22.dp))
                    PlayerTransportSection(
                        state = state,
                        onTogglePlayPause = onTogglePlayPause,
                        onNext = onNext,
                        onPrevious = onPrevious,
                        onSeekTo = onSeekTo,
                        onToggleShuffle = onToggleShuffle,
                        onCycleRepeat = onCycleRepeat,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    SignalPathFooter(
                        text = state.signalPath.formatLine(track),
                        isHighlighted = state.signalPath.isUsbDac || state.preferences.bitPerfectModeEnabled,
                        isSafeVolume = state.isSafeVolumeActive,
                        isSilentDap = state.isSilentDapActive,
                        onClick = onOpenSoundTab,
                    )
                }
            }
        } else {
            val compactHeight = maxHeight < 660.dp
            val useScroll = maxHeight < 600.dp
            val widthBasedArt = (maxWidth - 52.dp).coerceAtMost(maxWidth * if (compactHeight) 0.76f else 0.81f)
            val heightBasedArt = maxHeight * if (compactHeight) 0.38f else 0.45f
            val artSize = minOf(widthBasedArt, heightBasedArt).coerceAtLeast(180.dp)
            val lyricHeight = if (compactHeight) 96.dp else 108.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (useScroll) Modifier.verticalScroll(rememberScrollState())
                        else Modifier,
                    )
                    .padding(horizontal = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.height(if (compactHeight) 6.dp else 10.dp))

                // Dominant square cover art (~76–81% screen width with ~26dp side margin)
                HeroAlbumArt(
                    track = track,
                    onClick = onOpenLockScreen,
                    modifier = Modifier.size(artSize),
                )

                Spacer(modifier = if (useScroll) Modifier.height(14.dp) else Modifier.weight(0.9f))

                TrackTitleBlock(
                    state = state,
                    onDisconnectExternal = onDisconnectExternal,
                )

                val behaviorCompact = state.preferences.lyricsDisplayBehavior
                when {
                    behaviorCompact == LyricsDisplayBehavior.ALWAYS_SHOW ||
                        (behaviorCompact == LyricsDisplayBehavior.SHOW_WHEN_AVAILABLE && !state.lyrics.isEmpty) -> {
                        Spacer(modifier = if (useScroll) Modifier.height(10.dp) else Modifier.weight(0.65f))
                        InlineSyncedLyrics(
                            lyrics = state.lyrics,
                            positionMs = state.positionMs,
                            offsetMs = state.preferences.lyricsOffsetMs,
                            scale = state.preferences.lyricsScalePercent,
                            onOpenFullLyrics = onOpenFullLyrics,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(lyricHeight),
                        )
                    }
                    behaviorCompact == LyricsDisplayBehavior.LEAVE_MANUAL -> {
                        Spacer(modifier = if (useScroll) Modifier.height(10.dp) else Modifier.weight(0.65f))
                        Surface(
                            onClick = onOpenFullLyrics,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                            contentColor = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("main_manual_lyrics_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.main_show_lyrics_manual),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = if (useScroll) Modifier.height(10.dp) else Modifier.weight(0.65f))

                PlayerTransportSection(
                    state = state,
                    onTogglePlayPause = onTogglePlayPause,
                    onNext = onNext,
                    onPrevious = onPrevious,
                    onSeekTo = onSeekTo,
                    onToggleShuffle = onToggleShuffle,
                    onCycleRepeat = onCycleRepeat,
                )

                Spacer(modifier = Modifier.height(if (compactHeight) 6.dp else 10.dp))

                SignalPathFooter(
                    text = state.signalPath.formatLine(track),
                    isHighlighted = state.signalPath.isUsbDac || state.preferences.bitPerfectModeEnabled,
                    isSafeVolume = state.isSafeVolumeActive,
                    isSilentDap = state.isSilentDapActive,
                    onClick = onOpenSoundTab,
                )

                if (!state.statusBannerMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = state.statusBannerMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = toneColors.activeAccent,
                        maxLines = 1,
                    )
                }

                Spacer(modifier = Modifier.height(if (compactHeight) 8.dp else 12.dp))
            }
        }
    }
}

@Composable
private fun HeroAlbumArt(
    track: com.example.model.TrackItem?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val toneColors = LocalToneColors.current
    Box(
        modifier = modifier
            .shadow(
                elevation = 22.dp,
                shape = RoundedCornerShape(14.dp),
                ambientColor = Color.Black.copy(alpha = 0.7f),
                spotColor = Color.Black.copy(alpha = 0.8f),
            )
            .clip(RoundedCornerShape(14.dp))
            .border(
                width = 0.75.dp,
                color = toneColors.hairline.copy(alpha = 0.9f),
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .testTag("hero_album_art"),
    ) {
        TrackArtwork(
            track = track,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun TrackTitleBlock(
    state: ToneDeskUiState,
    onDisconnectExternal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = state.currentTrack
    val toneColors = LocalToneColors.current
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = track?.title ?: "Ready to Listen",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = track?.artist ?: "Select a local track or start playback",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = if (state.isExternalSessionActive) 180.dp else 260.dp),
            )
            if (track != null) {
                Spacer(modifier = Modifier.width(8.dp))
                FormatBadge(
                    text = if (state.isExternalSessionActive) {
                        (state.externalAppLabel ?: "STREAM").uppercase().take(8)
                    } else {
                        track.source.badge
                    },
                    accent = track.source == TrackSource.DEMO || state.isExternalSessionActive,
                )
            }
        }
        if (state.isExternalSessionActive) {
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(14.dp))
                    .border(
                        width = 0.6.dp,
                        color = toneColors.activeAccent.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(14.dp),
                    )
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f))
                    .clickable(onClick = onDisconnectExternal)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("main_player_disconnect_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.LinkOff,
                    contentDescription = stringResource(R.string.cd_disconnect_external),
                    tint = toneColors.activeAccent,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.stream_disconnect).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        letterSpacing = 1.1.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = toneColors.activeAccent,
                )
            }
        }
    }
}

/**
 * Always-visible 3-line inline synced lyrics block on Main Menu:
 * - Row 1 (top): previous line (dimmed/translucent)
 * - Row 2 (middle): active line (bold, bright white/alabaster)
 * - Row 3 (bottom): next line (dimmed/translucent)
 * Tapping anywhere on the 3-line lyrics area opens the fullscreen BitChord-style Full Lyrics sheet.
 */
@Composable
private fun InlineSyncedLyrics(
    lyrics: LyricsDocument,
    positionMs: Long,
    offsetMs: Long,
    scale: Float,
    onOpenFullLyrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val toneColors = LocalToneColors.current

    if (lyrics.isEmpty) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onOpenFullLyrics)
                .testTag("inline_synced_lyrics"),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.no_lyrics_available),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = (13f * scale).sp,
                ),
                color = toneColors.lyricsInactive.copy(alpha = 0.65f),
                textAlign = TextAlign.Center,
            )
        }
        return
    }

    val adjustedPos = (positionMs + offsetMs).coerceAtLeast(0L)
    val activeIndex = remember(lyrics, adjustedPos) {
        LrcParser.findActiveIndex(lyrics, adjustedPos)
    }

    val prevLine = if (activeIndex > 0) lyrics.lines[activeIndex - 1] else null
    val currLine = if (activeIndex in lyrics.lines.indices) lyrics.lines[activeIndex] else null
    val nextLine = if (activeIndex + 1 in lyrics.lines.indices) lyrics.lines[activeIndex + 1] else null

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpenFullLyrics)
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .testTag("inline_synced_lyrics"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        // Row 1 (top): previous lyric line (dimmed/translucent)
        LyricRow(
            text = prevLine?.text.orEmpty(),
            isActive = false,
            scale = scale,
            alpha = 0.36f,
        )

        // Row 2 (middle): active lyric line (bold, bright white)
        AnimatedContent(
            targetState = currLine?.text.orEmpty(),
            transitionSpec = {
                fadeIn(animationSpec = tween(240)) togetherWith fadeOut(animationSpec = tween(160))
            },
            label = "active_lyric_line",
        ) { lineText ->
            LyricRow(
                text = lineText,
                isActive = true,
                scale = scale,
                alpha = 1f,
            )
        }

        // Row 3 (bottom): next lyric line (dimmed/translucent)
        LyricRow(
            text = nextLine?.text.orEmpty(),
            isActive = false,
            scale = scale,
            alpha = 0.42f,
        )
    }
}

@Composable
private fun LyricRow(
    text: String,
    isActive: Boolean,
    scale: Float,
    alpha: Float,
) {
    val toneColors = LocalToneColors.current
    val targetColor = if (isActive) toneColors.lyricsActive else toneColors.lyricsInactive.copy(alpha = alpha)
    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(240),
        label = "lyric_color",
    )
    Text(
        text = text.ifEmpty { " " },
        style = if (isActive) {
            MaterialTheme.typography.titleMedium.copy(
                fontSize = (15.5f * scale).sp,
                lineHeight = (20f * scale).sp,
                fontWeight = FontWeight.Bold,
            )
        } else {
            MaterialTheme.typography.bodyMedium.copy(
                fontSize = (13f * scale).sp,
                lineHeight = (17f * scale).sp,
                fontWeight = FontWeight.Normal,
            )
        },
        color = animatedColor,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
private fun PlayerTransportSection(
    state: ToneDeskUiState,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
) {
    val toneColors = LocalToneColors.current
    val duration = state.durationMs.coerceAtLeast(1L)
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val progressFraction = if (isDragging) {
        dragFraction
    } else {
        (state.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    }

    val displayedMs = if (isDragging) {
        (dragFraction * duration).toLong()
    } else {
        state.positionMs
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Slider(
            value = progressFraction,
            onValueChange = { fraction ->
                isDragging = true
                dragFraction = fraction
            },
            onValueChangeFinished = {
                onSeekTo((dragFraction * duration).toLong())
                isDragging = false
            },
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.onBackground,
                activeTrackColor = MaterialTheme.colorScheme.onBackground,
                inactiveTrackColor = toneColors.hairline.copy(alpha = 0.85f),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .testTag("player_seekbar"),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatTimeMs(displayedMs),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = formatTimeMs(state.durationMs),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            IconButton(
                onClick = onToggleShuffle,
                modifier = Modifier.testTag("shuffle_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = stringResource(R.string.cd_shuffle),
                    tint = if (state.shuffleEnabled) toneColors.activeAccent
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.size(21.dp),
                )
            }

            IconButton(
                onClick = onPrevious,
                modifier = Modifier.testTag("prev_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = stringResource(R.string.cd_previous),
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(30.dp),
                )
            }

            // Large circular Play/Pause control
            Surface(
                onClick = onTogglePlayPause,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .size(68.dp)
                    .testTag("play_pause_button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.cd_play_pause),
                        modifier = Modifier.size(34.dp),
                    )
                }
            }

            IconButton(
                onClick = onNext,
                modifier = Modifier.testTag("next_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = stringResource(R.string.cd_next),
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(30.dp),
                )
            }

            IconButton(
                onClick = onCycleRepeat,
                modifier = Modifier.testTag("repeat_button"),
            ) {
                val repeatIcon = if (state.repeatMode == RepeatMode.ONE) {
                    Icons.Rounded.RepeatOne
                } else {
                    Icons.Rounded.Repeat
                }
                Icon(
                    imageVector = repeatIcon,
                    contentDescription = stringResource(R.string.cd_repeat),
                    tint = if (state.repeatMode != RepeatMode.OFF) toneColors.activeAccent
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.size(21.dp),
                )
            }
        }
    }
}

@Composable
private fun SignalPathFooter(
    text: String,
    isHighlighted: Boolean,
    isSafeVolume: Boolean,
    isSilentDap: Boolean,
    onClick: () -> Unit,
) {
    val toneColors = LocalToneColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("signal_path_indicator"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(
                    when {
                        isHighlighted -> toneColors.signalOk
                        isSilentDap -> toneColors.activeAccent
                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                    },
                ),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.9.sp),
            color = if (isHighlighted) toneColors.signalOk else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (isSafeVolume) {
            Spacer(modifier = Modifier.width(8.dp))
            FormatBadge(text = "SAFE VOL", accent = true)
        }
    }
}
