package com.example.ui.screens

import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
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
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.lyrics.LrcParser
import com.example.lyrics.OnlineLyricsClient.LyricSearchResult
import com.example.model.LyricLine
import com.example.ui.components.FormatBadge
import com.example.ui.components.TrackArtwork
import com.example.ui.components.formatTimeMs
import com.example.ui.theme.LocalToneColors
import com.example.viewmodel.ToneDeskUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Fullscreen BitChord-style synced lyrics sheet:
 * - Ambient heavily blurred cover art background with soft dark gradient matching artwork mood
 * - Minimalist header with swipe-down drag handle, album thumbnail, title/artist, Search, Favorite & Share actions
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
    onAdjustLyricsOffset: (Long) -> Unit = {},
    onResetLyricsOffset: () -> Unit = {},
    onOpenLyricsSearch: () -> Unit = {},
    onDismissLyricsSearch: () -> Unit = {},
    onLyricsSearchQueryChange: (String) -> Unit = {},
    onSubmitLyricsSearch: () -> Unit = {},
    onApplySearchedLyric: (LyricSearchResult) -> Unit = {},
    onToggleRomanization: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler {
        if (state.isLyricsSearchVisible) {
            onDismissLyricsSearch()
        } else {
            onDismiss()
        }
    }

    val context = LocalContext.current
    val toneColors = LocalToneColors.current
    val track = state.currentTrack
    val lyrics = state.lyrics
    val isFavorite = track != null && track.id in state.preferences.favoriteTrackIds
    val scale = state.preferences.lyricsScalePercent
    val offsetMs = state.preferences.lyricsOffsetMs

    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val animatedOffsetY by animateFloatAsState(
        targetValue = dragOffsetY,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "full_lyrics_drag",
    )

    // High-frequency 60fps interpolated position between playback polls for fluid karaoke sweep
    var smoothPositionMs by remember(track?.id) { mutableLongStateOf(state.positionMs) }
    var anchorPositionMs by remember(track?.id) { mutableLongStateOf(state.positionMs) }
    var anchorSystemNanos by remember(track?.id) { mutableLongStateOf(System.nanoTime()) }

    LaunchedEffect(state.positionMs, state.isPlaying, track?.id) {
        val jumped = abs(state.positionMs - smoothPositionMs) > 220L || state.positionMs < anchorPositionMs
        anchorPositionMs = state.positionMs
        anchorSystemNanos = System.nanoTime()
        if (!state.isPlaying || jumped) {
            smoothPositionMs = state.positionMs
        }
    }

    LaunchedEffect(state.isPlaying, lyrics.isSynced, track?.id) {
        if (!state.isPlaying || !lyrics.isSynced) return@LaunchedEffect
        while (true) {
            withFrameNanos {
                val elapsedMs = ((System.nanoTime() - anchorSystemNanos) / 1_000_000L).coerceAtLeast(0L)
                val maxDuration = if (state.durationMs > 0L) state.durationMs else Long.MAX_VALUE
                val target = (anchorPositionMs + elapsedMs).coerceAtMost(maxDuration)
                smoothPositionMs = if (abs(target - smoothPositionMs) > 220L) target else maxOf(smoothPositionMs, target)
            }
        }
    }

    // Use derivedStateOf so 60fps frame ticks only recompose when activeIndex actually changes
    val activeIndex by remember(lyrics, offsetMs) {
        derivedStateOf {
            LrcParser.findActiveIndex(lyrics, (smoothPositionMs + offsetMs).coerceAtLeast(0L))
        }
    }
    val listState = rememberLazyListState()
    val isUserDragging by listState.interactionSource.collectIsDraggedAsState()
    var pauseAutoScroll by remember { mutableStateOf(false) }

    // Pause auto-scroll only on manual user drags (not programmatic auto-scrolls),
    // then wait for fling momentum + 3.5s grace period before resuming follow mode.
    LaunchedEffect(isUserDragging) {
        if (isUserDragging) {
            pauseAutoScroll = true
        } else if (pauseAutoScroll) {
            snapshotFlow { listState.isScrollInProgress }.first { !it }
            delay(3500L)
            pauseAutoScroll = false
        }
    }

    val density = LocalDensity.current

    // Show immediate Toast whenever a Firebase AI / Romaji error occurs while reading Full Lyrics
    LaunchedEffect(state.statusBannerSeq) {
        val msg = state.statusBannerMessage
        if (state.statusBannerSeq > 0L && state.statusBannerIsError && !msg.isNullOrBlank()) {
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .offset { IntOffset(0, animatedOffsetY.roundToInt().coerceAtLeast(0)) }
            .background(Color(0xFF0A0A0D))
            .testTag("full_lyrics_screen"),
    ) {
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
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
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
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 6.dp),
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
                                    text = when {
                                        lyrics.sourceLabel.contains("SAVED", ignoreCase = true) && lyrics.isSynced -> "SAVED · LRC"
                                        lyrics.sourceLabel.contains("SAVED", ignoreCase = true) -> stringResource(R.string.lyrics_search_saved_badge)
                                        lyrics.isSynced -> "SYNCED"
                                        else -> "PLAIN"
                                    },
                                    accent = lyrics.isSynced,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    // In-App Lyrics Search action
                    IconButton(
                        onClick = onOpenLyricsSearch,
                        modifier = Modifier.testTag("full_lyrics_search_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = stringResource(R.string.cd_search_lyrics),
                            tint = Color.White.copy(alpha = 0.82f),
                            modifier = Modifier.size(22.dp),
                        )
                    }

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

            // 3) Full Scrolling Synced Lyrics List centered in viewport with smooth alpha fade edges & Tap-to-Seek
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val lyricsViewportHeight = maxHeight
                val halfViewport = lyricsViewportHeight / 2
                val viewportHeightPx = with(density) { lyricsViewportHeight.roundToPx() }
                val estimatedItemHeightPx = with(density) { (46.dp * scale).roundToPx() }
                var hasCenteredOnce by remember(track?.id, lyrics.lines.size) { mutableStateOf(false) }

                // Keep active lyric centered around 45%–50% of the actual LazyColumn viewport
                LaunchedEffect(activeIndex, pauseAutoScroll, lyrics.lines.size, viewportHeightPx) {
                    if (pauseAutoScroll || !lyrics.isSynced || activeIndex !in lyrics.lines.indices || viewportHeightPx <= 0) {
                        return@LaunchedEffect
                    }
                    // Slight upward bias (~10% of viewport) places active line comfortably at ~40% height (35%–45% zone)
                    val visualBiasPx = (viewportHeightPx * 0.10f).roundToInt()
                    val layoutInfo = listState.layoutInfo
                    val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
                    val targetCenter = viewportCenter - visualBiasPx
                    val visibleItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIndex }

                    if (!hasCenteredOnce) {
                        hasCenteredOnce = true
                        val initialScrollOffset = (estimatedItemHeightPx / 2) + visualBiasPx
                        listState.scrollToItem(
                            index = activeIndex,
                            scrollOffset = initialScrollOffset.coerceAtLeast(0),
                        )
                        // Refine after layout settles so tall/wrapped lines sit precisely centered
                        snapshotFlow {
                            listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIndex }
                        }.first { it != null }?.let { settled ->
                            val refinedLayout = listState.layoutInfo
                            val refinedCenter = (refinedLayout.viewportStartOffset + refinedLayout.viewportEndOffset) / 2 - visualBiasPx
                            val delta = (settled.offset + settled.size / 2 - refinedCenter).toFloat()
                            if (abs(delta) > 2f) {
                                listState.animateScrollBy(
                                    value = delta,
                                    animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
                                )
                            }
                        }
                    } else if (visibleItem != null) {
                        val itemCenter = visibleItem.offset + (visibleItem.size / 2)
                        val delta = (itemCenter - targetCenter).toFloat()
                        if (abs(delta) > 2f) {
                            listState.animateScrollBy(
                                value = delta,
                                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                            )
                        }
                    } else {
                        // With top/bottom contentPadding = halfViewport, scrollOffset = 0 places item top at 50%;
                        // positive offset shifts upward so the item's center lands near ~40% of the viewport.
                        val scrollOffset = (estimatedItemHeightPx / 2) + visualBiasPx
                        listState.animateScrollToItem(
                            index = activeIndex,
                            scrollOffset = scrollOffset.coerceAtLeast(0),
                        )
                    }
                }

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
                        Spacer(modifier = Modifier.height(16.dp))
                        Surface(
                            onClick = onOpenLyricsSearch,
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.14f),
                            contentColor = Color(0xFFFAF7F2),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("full_lyrics_empty_search_button"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.lyrics_search_open_empty),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(
                            start = 24.dp,
                            end = 24.dp,
                            top = halfViewport,
                            bottom = halfViewport,
                        ),
                        verticalArrangement = Arrangement.spacedBy(22.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                            .drawWithContent {
                                drawContent()
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0.0f to Color.Transparent,
                                        0.14f to Color.Black,
                                        0.86f to Color.Black,
                                        1.0f to Color.Transparent,
                                    ),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                            .testTag("full_lyrics_list"),
                    ) {
                        itemsIndexed(
                            items = lyrics.lines,
                            key = { index, line -> "${line.timestampMs}_$index" },
                        ) { index, line ->
                            val distance = abs(index - activeIndex)
                            val lineStartMs = line.timestampMs
                            val nextLineStartMs = when {
                                index + 1 < lyrics.lines.size -> lyrics.lines[index + 1].timestampMs
                                state.durationMs > lineStartMs -> state.durationMs
                                else -> lineStartMs + 4_000L
                            }
                            val lineDurationMs = (nextLineStartMs - lineStartMs).coerceAtLeast(350L)
                            FullLyricLineRow(
                                line = line,
                                distanceFromActive = distance,
                                isSynced = lyrics.isSynced,
                                scale = scale,
                                karaokeProgressProvider = if (lyrics.isSynced && distance == 0) {
                                    {
                                        val adjustedPos = (smoothPositionMs + offsetMs).coerceAtLeast(0L)
                                        ((adjustedPos - lineStartMs).toFloat() / lineDurationMs.toFloat())
                                            .coerceIn(0f, 1f)
                                    }
                                } else null,
                                onClick = if (lyrics.isSynced) {
                                    {
                                        pauseAutoScroll = false
                                        onSeekTo((line.timestampMs - offsetMs).coerceAtLeast(0L))
                                    }
                                } else null,
                            )
                        }
                    }
                }
            }

            // Floating status / error Snackbar directly above bottom A/あ row so Firebase AI errors are immediately visible
            AnimatedVisibility(
                visible = !state.statusBannerMessage.isNullOrBlank(),
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
            ) {
                val bannerText = state.statusBannerMessage.orEmpty()
                val isErr = state.statusBannerIsError
                Surface(
                    color = if (isErr) Color(0xE63D1719) else Color(0xDC1C1C22),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .border(
                            width = 0.8.dp,
                            color = if (isErr) Color(0xFFFF6B6B).copy(alpha = 0.72f)
                            else Color.White.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(12.dp),
                        )
                        .testTag("full_lyrics_status_snackbar"),
                ) {
                    Text(
                        text = bannerText,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = if (isErr) Color(0xFFFFD6D6) else Color(0xFFFAF7F2),
                        textAlign = TextAlign.Start,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }

            // Inline compact loading pill right above the bottom A/あ button while Romaji/translation AI is processing
            AnimatedVisibility(
                visible = state.isEnhancingLyrics,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
            ) {
                Row(
                    modifier = Modifier
                        .padding(start = 16.dp, bottom = 2.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(0.6.dp, toneColors.activeAccent.copy(alpha = 0.55f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .testTag("full_lyrics_enhancing_indicator"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        color = toneColors.activeAccent,
                        strokeWidth = 1.6.dp,
                        modifier = Modifier.size(12.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (state.preferences.enableRomanization && state.preferences.enableTranslationId) {
                            stringResource(R.string.lyrics_ai_processing_both)
                        } else if (state.preferences.enableRomanization) {
                            stringResource(R.string.lyrics_ai_processing_romaji)
                        } else {
                            stringResource(R.string.lyrics_ai_processing_translation)
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = Color(0xFFFAF7F2).copy(alpha = 0.90f),
                    )
                }
            }

            // Bottom utility row: Romaji ("A/あ") toggle pill aligned with Lyrics Offset (-0.5s / 0.0s / +0.5s) above seekbar
            val isRomajiEnabled = state.preferences.enableRomanization
            val isEnhancing = state.isEnhancingLyrics
            val romajiContentDesc = stringResource(R.string.cd_toggle_romaji)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = if (lyrics.isSynced) Arrangement.SpaceBetween else Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Thumb-reachable Romaji toggle pill ("A/あ") synced with Settings
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .semantics {
                            contentDescription = romajiContentDesc
                            role = Role.Switch
                        }
                        .clickable(onClick = onToggleRomanization)
                        .testTag("full_lyrics_romaji_toggle"),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isRomajiEnabled) toneColors.activeAccent.copy(alpha = 0.22f)
                                else Color.White.copy(alpha = 0.08f),
                            )
                            .border(
                                width = 0.8.dp,
                                color = if (isRomajiEnabled) toneColors.activeAccent.copy(alpha = 0.72f)
                                else Color.White.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(10.dp),
                            )
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isEnhancing && isRomajiEnabled) {
                            CircularProgressIndicator(
                                color = toneColors.activeAccent,
                                strokeWidth = 1.6.dp,
                                modifier = Modifier.size(12.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text(
                            text = stringResource(R.string.lyrics_romaji_pill),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.2.sp,
                            ),
                            color = if (isRomajiEnabled) toneColors.activeAccent
                            else Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                        )
                    }
                }

                // Compact manual Lyrics Offset (-0.5s / reset / +0.5s) cluster for synced lyrics
                if (lyrics.isSynced) {
                    Spacer(modifier = Modifier.width(8.dp))
                    val offsetSeconds = offsetMs / 1000.0
                    val offsetLabel = when {
                        offsetMs == 0L -> "0.0s"
                        offsetMs > 0L -> "+%.1fs".format(offsetSeconds)
                        else -> "%.1fs".format(offsetSeconds)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_lyrics_offset).uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                letterSpacing = 0.7.sp,
                            ),
                            color = Color.White.copy(alpha = 0.50f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable { onAdjustLyricsOffset(-500L) }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("full_lyrics_offset_minus"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "−0.5s",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = Color.White.copy(alpha = 0.82f),
                                maxLines = 1,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onResetLyricsOffset)
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                                .testTag("full_lyrics_offset_value"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = offsetLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = if (offsetMs != 0L) toneColors.activeAccent else Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable { onAdjustLyricsOffset(500L) }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("full_lyrics_offset_plus"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "+0.5s",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = Color.White.copy(alpha = 0.82f),
                                maxLines = 1,
                            )
                        }
                    }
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

        // Translucent In-App Lyrics Search Overlay (keeps underlying synced lyrics & karaoke sweep intact)
        AnimatedVisibility(
            visible = state.isLyricsSearchVisible,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(180)),
        ) {
            LyricsSearchOverlay(
                query = state.lyricsSearchQuery,
                isSearching = state.isLyricsSearching,
                results = state.lyricsSearchResults,
                errorMessage = state.lyricsSearchError,
                onQueryChange = onLyricsSearchQueryChange,
                onSubmitSearch = onSubmitLyricsSearch,
                onApplyResult = onApplySearchedLyric,
                onDismiss = onDismissLyricsSearch,
            )
        }
    }
}

@Composable
private fun FullLyricLineRow(
    line: LyricLine,
    distanceFromActive: Int,
    isSynced: Boolean,
    scale: Float,
    karaokeProgressProvider: (() -> Float)?,
    onClick: (() -> Unit)?,
) {
    val isActive = isSynced && distanceFromActive == 0
    val targetAlpha = when {
        !isSynced -> 0.85f
        isActive -> 1.0f
        distanceFromActive == 1 -> 0.36f
        else -> 0.32f
    }
    val animatedAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "full_lyric_alpha",
    )
    val animatedScale by animateFloatAsState(
        targetValue = when {
            !isSynced -> 1.0f
            isActive -> 1.05f
            distanceFromActive == 1 -> 0.98f
            else -> 0.95f
        },
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessLow,
        ),
        label = "full_lyric_scale",
    )
    val targetInactiveColor by animateColorAsState(
        targetValue = if (isSynced) Color(0xFFE6E1DC) else Color(0xFFFAF7F2),
        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
        label = "full_lyric_color",
    )
    val textStyle = MaterialTheme.typography.headlineMedium.copy(
        fontSize = 23f.times(scale).sp,
        lineHeight = 30f.times(scale).sp,
        fontWeight = when {
            isActive -> FontWeight.Bold
            distanceFromActive == 1 -> FontWeight.SemiBold
            else -> FontWeight.Medium
        },
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = animatedScale
                scaleY = animatedScale
                alpha = animatedAlpha
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .clip(RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = 2.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
    ) {
        if (isActive && karaokeProgressProvider != null) {
            KaraokeSweepText(
                text = line.text,
                style = textStyle,
                baseColor = Color(0xFFE6E1DC).copy(alpha = 0.35f),
                highlightColor = Color(0xFFFFFFFF),
                progressProvider = karaokeProgressProvider,
            )
        } else {
            Text(
                text = line.text,
                style = textStyle,
                color = targetInactiveColor,
            )
        }
        if (!line.secondaryText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = line.secondaryText,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14f.times(scale).sp,
                    lineHeight = 19f.times(scale).sp,
                    fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                ),
                color = if (isActive) Color(0xFFFFFFFF).copy(alpha = 0.80f) else targetInactiveColor.copy(alpha = 0.80f),
            )
        }
    }
}

/**
 * Draws active lyric text with a smooth left-to-right karaoke fill sweep across
 * both single-line and multi-line wrapped text. Progress is sampled strictly inside
 * drawWithContent so 60fps updates never trigger Compose relayout or recomposition.
 */
@Composable
private fun KaraokeSweepText(
    text: String,
    style: TextStyle,
    baseColor: Color,
    highlightColor: Color,
    progressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    var layoutResult by remember(text, style) { mutableStateOf<TextLayoutResult?>(null) }

    Box(modifier = modifier) {
        // Base dim layer (~0.35 alpha)
        Text(
            text = text,
            style = style,
            color = baseColor,
            onTextLayout = { layoutResult = it },
        )

        // Bright highlight sweep layer clipped sequentially per wrapped line with a soft feathered edge
        Text(
            text = text,
            style = style.copy(
                shadow = Shadow(
                    color = highlightColor.copy(alpha = 0.28f),
                    offset = Offset.Zero,
                    blurRadius = 18f,
                ),
            ),
            color = highlightColor,
            modifier = Modifier
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    val layout = layoutResult ?: return@drawWithContent
                    val progress = progressProvider().coerceIn(0f, 1f)
                    if (progress <= 0f || layout.lineCount == 0) {
                        return@drawWithContent
                    }
                    drawContent()
                    if (progress >= 0.999f) {
                        return@drawWithContent
                    }
                    var totalWidth = 0f
                    for (i in 0 until layout.lineCount) {
                        totalWidth += (layout.getLineRight(i) - layout.getLineLeft(i)).coerceAtLeast(0f)
                    }
                    var remaining = totalWidth * progress
                    val featherPx = 28f
                    for (i in 0 until layout.lineCount) {
                        val lineLeft = layout.getLineLeft(i)
                        val lineRight = layout.getLineRight(i)
                        val lineWidth = (lineRight - lineLeft).coerceAtLeast(1f)
                        val top = if (i == 0) 0f else layout.getLineTop(i)
                        val bottom = if (i == layout.lineCount - 1) size.height else layout.getLineBottom(i)
                        when {
                            remaining >= lineWidth -> {
                                remaining -= lineWidth
                            }
                            remaining <= 0f -> {
                                drawRect(
                                    color = Color.Transparent,
                                    topLeft = Offset(0f, top),
                                    size = Size(size.width, (bottom - top).coerceAtLeast(0f)),
                                    blendMode = BlendMode.Clear,
                                )
                            }
                            else -> {
                                val edgeX = (lineLeft + remaining).coerceIn(lineLeft, lineRight)
                                val startFade = (edgeX - featherPx).coerceAtLeast(lineLeft)
                                val endFade = (edgeX + featherPx * 0.65f).coerceAtLeast(startFade + 1f)
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(Color.Black, Color.Transparent),
                                        startX = startFade,
                                        endX = endFade,
                                    ),
                                    topLeft = Offset(0f, top),
                                    size = Size(size.width, (bottom - top).coerceAtLeast(0f)),
                                    blendMode = BlendMode.DstIn,
                                )
                                remaining = 0f
                            }
                        }
                    }
                },
        )
    }
}
