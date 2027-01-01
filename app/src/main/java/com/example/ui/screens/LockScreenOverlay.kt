package com.example.ui.screens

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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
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
import com.example.ui.components.TrackArtwork
import com.example.ui.theme.ChampagneAmber
import com.example.viewmodel.ToneDeskUiState
import kotlin.math.roundToInt

/**
 * Clean, cardless reTONE-inspired Lock Screen Replacement:
 * - Full-bleed edge-to-edge album artwork unobstructed by any frosted card or border
 * - Smooth vertical gradient from fully transparent center to rich dark scrim (70–85%) at bottom
 * - Custom top header ("TONEDESK", clock, battery %) shown alone with system status bar hidden
 * - Shadowed floating typography: synced lyrics (active bright + next dimmed), Title, Artist, "TAP FOR CONTROLS"
 * - Thin warm gold seekbar with dot thumb, "SWIPE UP TO OPEN", and thin warm gold indicator bar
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
    // Consume Back presses so Lock Screen stays active until the user performs "SWIPE UP TO OPEN"
    BackHandler { }

    var showControls by remember { mutableStateOf(false) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val animatedOffsetY by animateFloatAsState(
        targetValue = dragOffsetY,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "lock_drag_offset",
    )

    val softShadow = remember {
        Shadow(
            color = Color.Black.copy(alpha = 0.78f),
            offset = Offset(0f, 2f),
            blurRadius = 8f,
        )
    }
    val titleShadow = remember {
        Shadow(
            color = Color.Black.copy(alpha = 0.85f),
            offset = Offset(0f, 2f),
            blurRadius = 12f,
        )
    }

    val track = state.currentTrack
    val adjustedPosMs = (state.positionMs + state.preferences.lyricsOffsetMs).coerceAtLeast(0L)
    val activeIdx = remember(state.lyrics, adjustedPosMs) {
        LrcParser.findActiveIndex(state.lyrics, adjustedPosMs)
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
                        dragOffsetY = (dragOffsetY + dragAmount).coerceAtMost(0f)
                    },
                )
            }
            .background(Color(0xFF060608))
            .testTag("lock_screen_overlay"),
    ) {
        // 1) Full-bleed edge-to-edge album artwork
        TrackArtwork(
            track = track,
            modifier = Modifier.fillMaxSize(),
        )

        // 2) Smooth vertical gradient: subtle top vignette, clear transparent middle, deep bottom fade (70–85%)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.52f),
                        0.16f to Color.Transparent,
                        0.48f to Color.Transparent,
                        0.64f to Color.Black.copy(alpha = 0.30f),
                        0.79f to Color.Black.copy(alpha = 0.66f),
                        0.92f to Color.Black.copy(alpha = 0.78f),
                        1.0f to Color.Black.copy(alpha = 0.85f),
                    ),
                ),
        )

        // 3) Minimalist custom top header alone (system status bar is hidden while Lock Screen is visible)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.launcher_brand),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 15.sp,
                    letterSpacing = 2.0.sp,
                    fontWeight = FontWeight.Medium,
                    shadow = softShadow,
                ),
                color = Color(0xFFF6F3ED),
                maxLines = 1,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = state.systemStatus.timeFormatted,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 13.5.sp,
                        letterSpacing = 0.6.sp,
                        fontWeight = FontWeight.Medium,
                        shadow = softShadow,
                    ),
                    color = Color(0xFFF6F3ED),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "${state.systemStatus.batteryPercent}%",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 13.5.sp,
                        letterSpacing = 0.4.sp,
                        fontWeight = FontWeight.Normal,
                        shadow = softShadow,
                    ),
                    color = Color(0xFFF6F3ED).copy(alpha = 0.90f),
                )
            }
        }

        // 4) Floating lyrics, title, artist, expandable controls, gold seekbar & swipe-up indicator
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 28.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Floating inline synced lyrics (active bright + next dimmed) directly over gradient
            if (state.lyrics.isEmpty) {
                Text(
                    text = stringResource(R.string.no_lyrics_available),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.sp,
                        shadow = softShadow,
                    ),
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
                            fontSize = 17.5.sp,
                            lineHeight = 23.sp,
                            fontWeight = FontWeight.SemiBold,
                            shadow = titleShadow,
                        ),
                        color = Color(0xFFF9F6F0),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (nextLine.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = nextLine,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.5.sp,
                            lineHeight = 18.sp,
                            shadow = softShadow,
                        ),
                        color = Color.White.copy(alpha = 0.62f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Track Title & Artist floating cleanly without any container box
            Text(
                text = track?.title ?: "Ready to Listen",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Medium,
                    shadow = titleShadow,
                ),
                color = Color(0xFFF9F6F0),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = track?.artist.orEmpty(),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.sp,
                    shadow = softShadow,
                ),
                color = Color.White.copy(alpha = 0.84f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            // Expandable inline playback controls (revealed via "TAP FOR CONTROLS")
            AnimatedVisibility(
                visible = showControls,
                enter = fadeIn(tween(200)) + slideInVertically { it / 3 },
                exit = fadeOut(tween(160)) + slideOutVertically { it / 3 },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 18.dp),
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
                            tint = Color(0xFFF9F6F0),
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(20.dp))
                    Surface(
                        onClick = onTogglePlayPause,
                        shape = CircleShape,
                        color = Color(0xFFF6F3ED),
                        contentColor = Color(0xFF0A0A0C),
                        modifier = Modifier
                            .size(54.dp)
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
                    Spacer(modifier = Modifier.width(20.dp))
                    IconButton(
                        onClick = onNext,
                        modifier = Modifier.testTag("lock_next_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = stringResource(R.string.cd_next),
                            tint = Color(0xFFF9F6F0),
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // "TAP FOR CONTROLS" floating action text
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { showControls = !showControls }
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag("lock_tap_for_controls"),
            ) {
                Text(
                    text = if (showControls) "HIDE CONTROLS"
                    else stringResource(R.string.tap_for_controls),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        letterSpacing = 1.6.sp,
                        fontWeight = FontWeight.Normal,
                        shadow = softShadow,
                    ),
                    color = Color.White.copy(alpha = 0.72f),
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Thin warm gold seekbar with subtle dot indicator (no box container)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                val trackWidth = maxWidth
                val thumbSize = 8.dp
                val thumbOffsetX = ((trackWidth - thumbSize) * progressFraction).coerceAtLeast(0.dp)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.30f)),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressFraction)
                        .height(2.dp)
                        .clip(CircleShape)
                        .background(ChampagneAmber),
                )
                Box(
                    modifier = Modifier
                        .offset(x = thumbOffsetX)
                        .size(thumbSize)
                        .clip(CircleShape)
                        .background(ChampagneAmber),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // "SWIPE UP TO OPEN" label + thin warm gold indicator bar below
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 18.dp, vertical = 6.dp)
                    .testTag("lock_swipe_up_open"),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.swipe_up_to_open),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.5.sp,
                        letterSpacing = 1.8.sp,
                        shadow = softShadow,
                    ),
                    color = Color.White.copy(alpha = 0.64f),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(2.dp)
                        .clip(CircleShape)
                        .background(ChampagneAmber.copy(alpha = 0.72f)),
                )
            }
        }
    }
}
