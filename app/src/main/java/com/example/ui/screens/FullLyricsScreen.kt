package com.example.ui.screens

import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import com.example.model.LyricLine
import com.example.ui.components.FormatBadge
import com.example.ui.components.TrackArtwork
import com.example.ui.components.formatTimeMs
import com.example.ui.theme.LocalToneColors
import com.example.viewmodel.ToneDeskUiState
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Fullscreen BitChord-style synced lyrics sheet:
 * - Ambient heavily blurred cover art background with soft dark gradient matching artwork mood
 * - Minimalist header with swipe-down drag handle, album thumbnail, title/artist, Favorite & Share actions
 * - Smoothly auto-scrolling synced lyrics list with progressive depth/fade opacity hierarchy
 * - Dual-line rendering for bilingual / romaji / translated LRC entries
 * - Tap-to-Seek on any lyric line
 */
@Composable
fun FullLyricsScreen(
    state: ToneDeskUiState,
    onDismiss: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onDismiss() }

    val context = LocalContext.current
    val toneColors = LocalToneColors.current
    val track = state.currentTrack
    val lyrics = state.lyrics
    val isFavorite = track != null && track.id in state.preferences.favoriteTrackIds
    val scale = state.preferences.lyricsScalePercent

    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val animatedOffsetY by animateFloatAsState(
        targetValue = dragOffsetY,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "full_lyrics_drag",
    )

    val activeIndex = remember(lyrics, state.positionMs) {
        LrcParser.findActiveIndex(lyrics, state.positionMs)
    }
    val listState = rememberLazyListState()
    var pauseAutoScroll by remember { mutableStateOf(false) }

    // Pause auto-scroll temporarily while the user manually browses the lyrics
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            pauseAutoScroll = true
        } else if (pauseAutoScroll) {
            delay(3200L)
            pauseAutoScroll = false
        }
    }

    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .offset { IntOffset(0, animatedOffsetY.roundToInt().coerceAtLeast(0)) }
            .background(Color(0xFF0A0A0D))
            .testTag("full_lyrics_screen"),
    ) {
        val viewportHeight = maxHeight
        val centerOffsetPx = remember(viewportHeight, density) {
            with(density) { (viewportHeight * 0.24f).roundToPx() }
        }

        // Smoothly keep the active lyric line positioned in the upper-middle sweet spot
        LaunchedEffect(activeIndex, pauseAutoScroll, lyrics.lines.size) {
            if (!pauseAutoScroll && lyrics.isSynced && activeIndex in lyrics.lines.indices) {
                listState.animateScrollToItem(
                    index = activeIndex,
                    scrollOffset = -centerOffsetPx,
                )
            }
        }

        // 1) Dynamic Ambient Background: strongly blurred current cover art scaled past viewport edges
        Box(
            modifier = Modifier
                .fillMaxSize()
                .scale(1.18f)
                .then(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Modifier.blur(58.dp)
                    } else Modifier,
                ),
        ) {
            TrackArtwork(
                track = track,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Layered dark translucent tint so ambient cover hues glow through softly while text stays sharp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0xBD0A0A0E),
                        0.32f to Color(0x9E0B0B10),
                        0.68f to Color(0xB309090D),
                        1.0f to Color(0xDF07070A),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            // 2) Minimalist Header with drag handle (swipe down to dismiss)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dragOffsetY > 140f) {
                                    onDismiss()
                                }
                                dragOffsetY = 0f
                            },
                            onDragCancel = { dragOffsetY = 0f },
                            onVerticalDrag = { _, dragAmount ->
                                dragOffsetY = (dragOffsetY + dragAmount).coerceAtLeast(0f)
                            },
                        )
                    }
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Drag handle pill (also tappable to close)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 28.dp, vertical = 10.dp)
                        .testTag("full_lyrics_drag_handle"),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.36f)),
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Small rounded album art thumbnail
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(0.6.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(10.dp)),
                    ) {
                        TrackArtwork(
                            track = track,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track?.title ?: "Ready to Listen",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = Color(0xFFFAF7F2),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = track?.artist.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.68f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (lyrics.sourceLabel.isNotBlank() && !lyrics.isEmpty) {
                                Spacer(modifier = Modifier.width(8.dp))
                                FormatBadge(
                                    text = if (lyrics.isSynced) "SYNCED" else "PLAIN",
                                    accent = lyrics.isSynced,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    // Favorite / Star action
                    IconButton(
                        onClick = { track?.let { onToggleFavorite(it.id) } },
                        modifier = Modifier.testTag("full_lyrics_favorite_button"),
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                            contentDescription = stringResource(R.string.cd_favorite_track),
                            tint = if (isFavorite) toneColors.activeAccent else Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    // Share / Options action
                    IconButton(
                        onClick = {
                            val activeText = if (activeIndex in lyrics.lines.indices) {
                                "\n\"${lyrics.lines[activeIndex].text}\""
                            } else ""
                            val shareText = "${track?.title ?: "Now Playing"} — ${track?.artist.orEmpty()}$activeText"
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(intent, null))
                            }
                        },
                        modifier = Modifier.testTag("full_lyrics_share_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.cd_share_lyrics),
                            tint = Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 3) Full Scrolling Synced Lyrics List with top/bottom mist fade & Tap-to-Seek
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (lyrics.isEmpty) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lyrics,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.35f),
                            modifier = Modifier.size(40.dp),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.no_lyrics_available),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White.copy(alpha = 0.65f),
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(
                            start = 24.dp,
                            end = 24.dp,
                            top = 120.dp,
                            bottom = 260.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("full_lyrics_list"),
                    ) {
                        itemsIndexed(
                            items = lyrics.lines,
                            key = { index, line -> "${line.timestampMs}_$index" },
                        ) { index, line ->
                            val distance = abs(index - activeIndex)
                            FullLyricLineRow(
                                line = line,
                                distanceFromActive = distance,
                                isSynced = lyrics.isSynced,
                                scale = scale,
                                onClick = if (lyrics.isSynced) {
                                    {
                                        pauseAutoScroll = false
                                        onSeekTo(line.timestampMs)
                                    }
                                } else null,
                            )
                        }
                    }

                    // Subtle top edge gradient fade mask
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xD80A0A0E),
                                        Color.Transparent,
                                    ),
                                ),
                            ),
                    )

                    // Subtle bottom edge gradient fade mask
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color(0xE808080C),
                                    ),
                                ),
                            ),
                    )
                }
            }

            // 4) Minimalist Bottom Playback Progress & Quick Transport Strip
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 10.dp),
            ) {
                val progress = (state.positionMs.toFloat() / state.durationMs.coerceAtLeast(1L).toFloat())
                    .coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.18f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFAF7F2)),
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatTimeMs(state.positionMs),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.58f),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onPrevious,
                            modifier = Modifier.testTag("full_lyrics_prev_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = stringResource(R.string.cd_previous),
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Surface(
                            onClick = onTogglePlayPause,
                            shape = CircleShape,
                            color = Color(0xFFFAF7F2),
                            contentColor = Color(0xFF0A0A0D),
                            modifier = Modifier
                                .size(50.dp)
                                .testTag("full_lyrics_play_pause_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (state.isPlaying) Icons.Rounded.Pause
                                    else Icons.Rounded.PlayArrow,
                                    contentDescription = stringResource(R.string.cd_play_pause),
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        IconButton(
                            onClick = onNext,
                            modifier = Modifier.testTag("full_lyrics_next_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = stringResource(R.string.cd_next),
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                    Text(
                        text = formatTimeMs(state.durationMs),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.58f),
                    )
                }
            }
        }
    }
}

@Composable
private fun FullLyricLineRow(
    line: LyricLine,
    distanceFromActive: Int,
    isSynced: Boolean,
    scale: Float,
    onClick: (() -> Unit)?,
) {
    val isActive = isSynced && distanceFromActive == 0
    val targetAlpha = when {
        !isSynced -> 0.84f
        distanceFromActive == 0 -> 1.0f
        distanceFromActive == 1 -> 0.44f
        distanceFromActive == 2 -> 0.25f
        else -> 0.14f
    }
    val targetColor by animateColorAsState(
        targetValue = Color(0xFFFAF7F2).copy(alpha = targetAlpha),
        animationSpec = tween(280),
        label = "full_lyric_color",
    )
    val animatedScale by animateFloatAsState(
        targetValue = if (isActive) 1.0f else 0.96f,
        animationSpec = tween(260),
        label = "full_lyric_scale",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = animatedScale
                scaleY = animatedScale
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
            }
            .clip(RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 4.dp, horizontal = 2.dp),
    ) {
        Text(
            text = line.text,
            style = MaterialTheme.typography.headlineMedium.copy(
                fontSize = (if (isActive) 25f else 21f).times(scale).sp,
                lineHeight = (if (isActive) 32f else 27f).times(scale).sp,
                fontWeight = when {
                    isActive -> FontWeight.Bold
                    distanceFromActive == 1 -> FontWeight.SemiBold
                    else -> FontWeight.Medium
                },
            ),
            color = targetColor,
        )
        if (!line.secondaryText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = line.secondaryText,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = (if (isActive) 14.5f else 13f).times(scale).sp,
                    lineHeight = (if (isActive) 19f else 17f).times(scale).sp,
                    fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                ),
                color = targetColor.copy(alpha = (targetAlpha * 0.78f).coerceAtLeast(0.10f)),
            )
        }
    }
}
