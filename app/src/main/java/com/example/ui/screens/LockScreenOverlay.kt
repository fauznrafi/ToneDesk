package com.example.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.lyrics.LrcParser
import com.example.ui.components.DapStatusBar
import com.example.ui.components.TrackArtwork
import com.example.ui.theme.LocalToneColors
import com.example.viewmodel.ToneDeskUiState
import kotlin.math.roundToInt

/**
 * Full-bleed Lock Screen Replacement:
 * - Edge-to-edge full-screen album art with smooth dark gradient from center to bottom
 * - Frosted / subtle blurred translucent card directly behind lyrics & track info for maximum readability
 * - Top status bar (Launcher brand on left, clock & battery on right)
 * - 1-2 active synced lyric lines right above Song Title & Artist
 * - "TAP FOR CONTROLS" revealing inline playback controls
 * - Thin seekbar at the bottom + "SWIPE UP TO OPEN" unlock drag gesture
 */
@Composable
fun LockScreenOverlay(
    state: ToneDeskUiState,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onDismiss() }

    val toneColors = LocalToneColors.current
    var showControls by remember { mutableStateOf(false) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val animatedOffsetY by animateFloatAsState(
        targetValue = dragOffsetY,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "lock_drag_offset",
    )

    val track = state.currentTrack
    val activeIdx = remember(state.lyrics, state.positionMs) {
        LrcParser.findActiveIndex(state.lyrics, state.positionMs)
    }
    val currLine = if (activeIdx in state.lyrics.lines.indices) state.lyrics.lines[activeIdx].text else ""
    val nextLine = if (activeIdx + 1 in state.lyrics.lines.indices) state.lyrics.lines[activeIdx + 1].text else ""
    val progressFraction = (state.positionMs.toFloat() / state.durationMs.coerceAtLeast(1L).toFloat())
        .coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .offset { IntOffset(0, animatedOffsetY.roundToInt().coerceAtMost(0)) }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (dragOffsetY < -180f) {
                            onDismiss()
                        }
                        dragOffsetY = 0f
                    },
                    onDragCancel = { dragOffsetY = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        val next = (dragOffsetY + dragAmount).coerceAtMost(0f)
                        dragOffsetY = next
                    },
                )
            }
            .background(Color(0xFF060608))
            .testTag("lock_screen_overlay"),
    ) {
        // 1) Full-bleed album artwork background
        TrackArtwork(
            track = track,
            modifier = Modifier.fillMaxSize(),
        )

        // 2) Top subtle vignette + smooth dark gradient from center to bottom
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.56f),
                        0.22f to Color.Black.copy(alpha = 0.14f),
                        0.48f to Color.Black.copy(alpha = 0.18f),
                        0.72f to Color.Black.copy(alpha = 0.68f),
                        1.0f to Color.Black.copy(alpha = 0.90f),
                    ),
                ),
        )

        // 3) Top custom minimalist status bar
        DapStatusBar(
            status = state.systemStatus,
            lightOnDarkOverlay = true,
            isSilentDapActive = state.isSilentDapActive,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        // 4) Bottom frosted/blurred lyrics + track info + controls + unlock indicator
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Frosted Glass Container strictly behind lyrics & track info so artwork colors never clash with text
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .border(
                        width = 0.75.dp,
                        color = Color.White.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(22.dp),
                    ),
            ) {
                // Real blurred backdrop layer behind lyrics on API 31+; deep frosted scrim on older versions
                if (state.preferences.lockScreenFrostedBlur) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .then(
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    Modifier.blur(28.dp)
                                } else Modifier,
                            ),
                    ) {
                        TrackArtwork(
                            track = track,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0x9E101014),
                                        Color(0xCC0A0A0E),
                                    ),
                                ),
                            ),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(Color(0xB80A0A0E)),
                    )
                }

                // Crisp unblurred foreground text inside frosted card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // 1-2 lines of active synced lyrics right above Track Title & Artist
                    if (state.lyrics.isEmpty) {
                        Text(
                            text = stringResource(R.string.no_lyrics_available),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.56f),
                            textAlign = TextAlign.Center,
                        )
                    } else {
                        AnimatedContent(
                            targetState = currLine,
                            transitionSpec = {
                                fadeIn(tween(260)) togetherWith fadeOut(tween(180))
                            },
                            label = "lock_lyric_primary",
                        ) { activeText ->
                            Text(
                                text = activeText,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = 18.sp,
                                    lineHeight = 24.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = Color(0xFFF9F6F0),
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (nextLine.isNotBlank()) {
                            Spacer(modifier = Modifier.height(5.dp))
                            Text(
                                text = nextLine,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 13.5.sp,
                                    lineHeight = 18.sp,
                                ),
                                color = Color.White.copy(alpha = 0.56f),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Subtle hairline divider separating lyrics from track info
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.24f)),
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = track?.title ?: "Ready to Listen",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Color(0xFFF6F3ED),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = track?.artist.orEmpty(),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.5.sp,
                        ),
                        color = Color.White.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    // Inline expandable playback controls
                    AnimatedVisibility(
                        visible = showControls,
                        enter = fadeIn(tween(200)) + slideInVertically { it / 3 },
                        exit = fadeOut(tween(160)) + slideOutVertically { it / 3 },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            IconButton(
                                onClick = onPrevious,
                                modifier = Modifier.testTag("lock_prev_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipPrevious,
                                    contentDescription = stringResource(R.string.cd_previous),
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(18.dp))
                            Surface(
                                onClick = onTogglePlayPause,
                                shape = CircleShape,
                                color = Color(0xFFF6F3ED),
                                contentColor = Color(0xFF0A0A0C),
                                modifier = Modifier
                                    .size(56.dp)
                                    .testTag("lock_play_pause_button"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (state.isPlaying) Icons.Rounded.Pause
                                        else Icons.Rounded.PlayArrow,
                                        contentDescription = stringResource(R.string.cd_play_pause),
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(18.dp))
                            IconButton(
                                onClick = onNext,
                                modifier = Modifier.testTag("lock_next_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipNext,
                                    contentDescription = stringResource(R.string.cd_next),
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // "TAP FOR CONTROLS" trigger
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { showControls = !showControls }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("lock_tap_for_controls"),
                    ) {
                        Text(
                            text = if (showControls) "HIDE CONTROLS"
                            else stringResource(R.string.tap_for_controls),
                            style = MaterialTheme.typography.labelSmall.copy(
                                letterSpacing = 1.8.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = toneColors.activeAccent.copy(alpha = 0.92f),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Thin seekbar line at bottom
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.22f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressFraction)
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF6F3ED)),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // "SWIPE UP TO OPEN" unlock indicator (also clickable for convenience)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("lock_swipe_up_open"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.swipe_up_to_open),
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 2.0.sp,
                    ),
                    color = Color.White.copy(alpha = 0.78f),
                )
            }
        }
    }
}
