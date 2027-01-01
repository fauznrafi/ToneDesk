package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.lyrics.LrcParser
import com.example.lyrics.OnlineLyricsClient.LyricSearchResult
import com.example.ui.components.FormatBadge
import com.example.ui.components.formatTimeMs
import com.example.ui.theme.LocalToneColors

/**
 * Translucent dark-glass In-App Lyrics Search overlay hosted inside FullLyricsScreen.
 * Preserves the underlying ambient cover art, playback state, and synced lyrics list.
 * Tapping any search result card opens a full scrollable Preview Lirik modal before applying.
 */
@Composable
fun LyricsSearchOverlay(
    query: String,
    isSearching: Boolean,
    results: List<LyricSearchResult>,
    errorMessage: String?,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onApplyResult: (LyricSearchResult) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val toneColors = LocalToneColors.current
    val focusManager = LocalFocusManager.current
    var previewResult by remember { mutableStateOf<LyricSearchResult?>(null) }

    BackHandler {
        if (previewResult != null) {
            previewResult = null
        } else {
            onDismiss()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xEB09090D))
            .clickable(enabled = true, onClick = {}) // Prevent taps leaking to lyrics behind
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .imePadding()
            .testTag("lyrics_search_overlay"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
        ) {
            Spacer(modifier = Modifier.height(10.dp))

            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = toneColors.activeAccent,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.lyrics_search_title),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Color(0xFFFAF7F2),
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("lyrics_search_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = Color.White.copy(alpha = 0.80f),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Minimalist Search Bar Pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                    .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.lyrics_search_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.42f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = Color(0xFFFAF7F2),
                        ),
                        cursorBrush = SolidColor(toneColors.activeAccent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                focusManager.clearFocus()
                                onSubmitSearch()
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .testTag("lyrics_search_input"),
                    )
                }

                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = { onQueryChange("") },
                        modifier = Modifier.testTag("lyrics_search_clear_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_clear),
                            tint = Color.White.copy(alpha = 0.56f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Surface(
                    onClick = {
                        focusManager.clearFocus()
                        onSubmitSearch()
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = toneColors.activeAccent,
                    contentColor = Color(0xFF0A0A0D),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("lyrics_search_submit_button"),
                ) {
                    Text(
                        text = stringResource(R.string.lyrics_search_action),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                        ),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Offline cache hint
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 2.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.OfflinePin,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.lyrics_search_offline_notice),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = Color.White.copy(alpha = 0.48f),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Body: Loading / Error Fallback / Results
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when {
                    isSearching -> {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CircularProgressIndicator(
                                color = toneColors.activeAccent,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(30.dp),
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.lyrics_search_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.70f),
                            )
                        }
                    }

                    !errorMessage.isNullOrBlank() -> {
                        val isNetworkIssue = errorMessage.contains("server", ignoreCase = true) ||
                            errorMessage.contains("koneksi", ignoreCase = true) ||
                            errorMessage.contains("jaringan", ignoreCase = true)
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = if (isNetworkIssue) Icons.Rounded.CloudOff else Icons.Rounded.SearchOff,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.42f),
                                modifier = Modifier.size(40.dp),
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.74f),
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Surface(
                                onClick = {
                                    focusManager.clearFocus()
                                    onSubmitSearch()
                                },
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.12f),
                                contentColor = Color(0xFFFAF7F2),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("lyrics_search_retry_button"),
                            ) {
                                Text(
                                    text = stringResource(R.string.lyrics_search_retry),
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }

                    results.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lyrics,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.36f),
                                modifier = Modifier.size(38.dp),
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.lyrics_search_placeholder),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.56f),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("lyrics_search_results_list"),
                        ) {
                            itemsIndexed(
                                items = results,
                                key = { index, item -> "${item.id}_$index" },
                            ) { index, item ->
                                SearchResultCard(
                                    item = item,
                                    index = index,
                                    accentColor = toneColors.activeAccent,
                                    onPreview = {
                                        focusManager.clearFocus()
                                        previewResult = item
                                    },
                                    onApply = { onApplyResult(item) },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Full Scrollable Lyrics Preview Modal Sheet
        AnimatedVisibility(
            visible = previewResult != null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xA6000000))
                    .clickable(onClick = { previewResult = null }),
            )
        }

        AnimatedVisibility(
            visible = previewResult != null,
            enter = slideInVertically(tween(240)) { it } + fadeIn(tween(180)),
            exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            previewResult?.let { selected ->
                LyricsPreviewSheet(
                    item = selected,
                    accentColor = toneColors.activeAccent,
                    onDismiss = { previewResult = null },
                    onApply = {
                        previewResult = null
                        onApplyResult(selected)
                    },
                )
            }
        }
    }
}

@Composable
private fun SearchResultCard(
    item: LyricSearchResult,
    index: Int,
    accentColor: Color,
    onPreview: () -> Unit,
    onApply: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(
                width = 0.7.dp,
                color = if (item.isSynced) accentColor.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.10f),
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onPreview)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("lyrics_search_card_$index"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.trackName,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color(0xFFFAF7F2),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                val subtitle = buildString {
                    append(item.artistName)
                    if (item.albumName.isNotBlank()) {
                        append(" · ")
                        append(item.albumName)
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.62f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FormatBadge(
                        text = if (item.isSynced) "SYNCED" else "PLAIN",
                        accent = item.isSynced,
                    )
                    FormatBadge(
                        text = item.provider.label.uppercase(),
                        accent = false,
                    )
                    if (item.durationSec > 0L) {
                        Text(
                            text = formatTimeMs(item.durationSec * 1000L),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.50f),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Surface(
                onClick = onApply,
                shape = RoundedCornerShape(10.dp),
                color = if (item.isSynced) accentColor else Color.White.copy(alpha = 0.16f),
                contentColor = if (item.isSynced) Color(0xFF0A0A0D) else Color(0xFFFAF7F2),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("lyrics_search_apply_$index"),
            ) {
                Text(
                    text = stringResource(R.string.lyrics_search_apply),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
        }

        val previewLines = item.previewLines
        if (previewLines.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "\"${previewLines.first()}\"",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.44f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Visibility,
                    contentDescription = null,
                    tint = accentColor.copy(alpha = 0.68f),
                    modifier = Modifier.size(12.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.lyrics_search_preview_hint),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = accentColor.copy(alpha = 0.72f),
                )
            }
        }
    }
}

@Composable
private fun LyricsPreviewSheet(
    item: LyricSearchResult,
    accentColor: Color,
    onDismiss: () -> Unit,
    onApply: () -> Unit,
) {
    val parsedDocument = remember(item.id, item.bestPayload) {
        LrcParser.parse(item.bestPayload, sourceLabel = item.provider.label)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.86f)
            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .background(Color(0xFF121218))
            .border(
                width = 0.8.dp,
                color = Color.White.copy(alpha = 0.14f),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            )
            .clickable(enabled = true, onClick = {}) // Absorb clicks inside sheet
            .testTag("lyrics_preview_sheet"),
    ) {
        // Drag handle pill
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f)),
            )
        }

        // Top Sheet Label + Close Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.lyrics_preview_title).uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(
                    letterSpacing = 1.4.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = accentColor,
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("lyrics_preview_top_close_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.cd_close),
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // Track Metadata Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            Text(
                text = item.trackName,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                ),
                color = Color(0xFFFAF7F2),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(3.dp))
            val artistAlbum = buildString {
                append(item.artistName)
                if (item.albumName.isNotBlank()) {
                    append(" · ")
                    append(item.albumName)
                }
            }
            Text(
                text = artistAlbum,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.68f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FormatBadge(
                    text = if (item.isSynced) "SYNCED" else "PLAIN",
                    accent = item.isSynced,
                )
                FormatBadge(
                    text = item.provider.label.uppercase(),
                    accent = false,
                )
                if (item.durationSec > 0L) {
                    Text(
                        text = formatTimeMs(item.durationSec * 1000L),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.56f),
                    )
                }
                if (!parsedDocument.isEmpty) {
                    Text(
                        text = "· ${parsedDocument.lines.size} baris",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.46f),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(thickness = 0.6.dp, color = Color.White.copy(alpha = 0.10f))

        // Full Scrollable Lyrics Body
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (parsedDocument.isEmpty) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lyrics,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.35f),
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.lyrics_preview_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.58f),
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("lyrics_preview_list"),
                ) {
                    itemsIndexed(
                        items = parsedDocument.lines,
                        key = { index, line -> "preview_${line.timestampMs}_$index" },
                    ) { _, line ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                        ) {
                            if (parsedDocument.isSynced) {
                                Text(
                                    text = formatTimeMs(line.timestampMs),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                    ),
                                    color = Color.White.copy(alpha = 0.38f),
                                    modifier = Modifier
                                        .width(44.dp)
                                        .padding(top = 3.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = line.text,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 15.sp,
                                        lineHeight = 22.sp,
                                    ),
                                    color = Color(0xFFFAF7F2).copy(alpha = 0.90f),
                                )
                                if (!line.secondaryText.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = line.secondaryText,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 12.5.sp,
                                            lineHeight = 17.sp,
                                        ),
                                        color = Color.White.copy(alpha = 0.58f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(thickness = 0.6.dp, color = Color.White.copy(alpha = 0.10f))

        // Pinned Action Footer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                color = Color.White.copy(alpha = 0.10f),
                contentColor = Color(0xFFFAF7F2),
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .height(48.dp)
                    .testTag("lyrics_preview_close_button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.lyrics_preview_close),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                }
            }

            Surface(
                onClick = onApply,
                shape = RoundedCornerShape(12.dp),
                color = accentColor,
                contentColor = Color(0xFF0A0A0D),
                modifier = Modifier
                    .weight(1.4f)
                    .minimumInteractiveComponentSize()
                    .height(48.dp)
                    .testTag("lyrics_preview_apply_button"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.lyrics_preview_apply),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                }
            }
        }
    }
}
