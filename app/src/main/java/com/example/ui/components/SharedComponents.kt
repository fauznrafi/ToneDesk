package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.DapTab
import com.example.model.SystemStatus
import com.example.model.TrackItem
import com.example.ui.theme.LocalToneColors

fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%02d:%02d".format(min, sec)
}

/**
 * Custom minimalist DAP status bar: Launcher brand on left, clock & battery percentage on right.
 * Optionally includes quick Silent DAP Mode and Lock Screen toggles on the Home Player.
 */
@Composable
fun DapStatusBar(
    status: SystemStatus,
    modifier: Modifier = Modifier,
    lightOnDarkOverlay: Boolean = false,
    showQuickActions: Boolean = false,
    isSilentDapActive: Boolean = false,
    onToggleSilentDap: (() -> Unit)? = null,
    onOpenLockScreen: (() -> Unit)? = null,
) {
    val toneColors = LocalToneColors.current
    val fgColor = if (lightOnDarkOverlay) Color(0xFFF6F3ED) else MaterialTheme.colorScheme.onBackground
    val mutedColor = if (lightOnDarkOverlay) Color(0xB8F6F3ED) else MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (isSilentDapActive) toneColors.activeAccent else fgColor.copy(alpha = 0.6f)),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.launcher_brand),
                style = MaterialTheme.typography.labelLarge.copy(
                    letterSpacing = 2.4.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = fgColor,
                maxLines = 1,
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            if (showQuickActions) {
                if (onToggleSilentDap != null) {
                    IconButton(
                        onClick = onToggleSilentDap,
                        modifier = Modifier.testTag("status_silent_dap_button"),
                    ) {
                        Icon(
                            imageVector = if (isSilentDapActive) Icons.Outlined.NotificationsOff
                            else Icons.Outlined.NotificationsActive,
                            contentDescription = stringResource(R.string.cd_silent_dap),
                            tint = if (isSilentDapActive) toneColors.activeAccent else mutedColor,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (onOpenLockScreen != null) {
                    IconButton(
                        onClick = onOpenLockScreen,
                        modifier = Modifier.testTag("status_lock_screen_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = stringResource(R.string.cd_lock_screen),
                            tint = mutedColor,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
            }

            Text(
                text = status.timeFormatted,
                style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 0.6.sp),
                color = fgColor,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Icon(
                imageVector = if (status.isCharging) Icons.Rounded.BatteryChargingFull
                else Icons.Rounded.BatteryFull,
                contentDescription = stringResource(R.string.cd_battery),
                tint = mutedColor,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(2.dp))
            Text(
                text = "${status.batteryPercent}%",
                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.4.sp),
                color = mutedColor,
            )
        }
    }
}

/**
 * Shared album artwork loader supporting external MediaSession bitmaps,
 * MediaStore album art URIs, and bundled reference artwork via Coil.
 */
@Composable
fun TrackArtwork(
    track: TrackItem?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val fallbackRes = track?.fallbackArtRes ?: R.drawable.img_cover_midnight
    val validBitmap = track?.artworkBitmap?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
    val model: Any = validBitmap ?: track?.albumArtUri ?: fallbackRes
    val isPreview = LocalInspectionMode.current
    val previewPainter = if (isPreview) painterResource(fallbackRes) else null

    AsyncImage(
        model = model,
        contentDescription = stringResource(R.string.cd_album_art),
        placeholder = previewPainter,
        error = if (isPreview) previewPainter else painterResource(fallbackRes),
        contentScale = contentScale,
        modifier = modifier,
    )
}

/**
 * Minimalist 4-tab Bottom Navigation Dock (LIBRARY, STREAM, SOUND, SETTINGS).
 * Properly respects WindowInsets.navigationBars.
 */
@Composable
fun DapBottomDock(
    activeTab: DapTab?,
    onSelectTab: (DapTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val toneColors = LocalToneColors.current
    val items = listOf(
        Triple(DapTab.LIBRARY, stringResource(R.string.nav_library), Icons.Outlined.LibraryMusic to Icons.Rounded.LibraryMusic),
        Triple(DapTab.STREAM, stringResource(R.string.nav_stream), Icons.Outlined.Radio to Icons.Rounded.Radio),
        Triple(DapTab.SOUND, stringResource(R.string.nav_sound), Icons.Outlined.GraphicEq to Icons.Rounded.GraphicEq),
        Triple(DapTab.SETTINGS, stringResource(R.string.nav_settings), Icons.Outlined.Tune to Icons.Rounded.Tune),
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = toneColors.hairline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            items.forEach { (tab, label, icons) ->
                val selected = activeTab == tab
                val icon: ImageVector = if (selected) icons.second else icons.first
                val tint = if (selected) MaterialTheme.colorScheme.onBackground
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectTab(tab) }
                        .testTag("dock_tab_${tab.name.lowercase()}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(26.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.surfaceVariant
                                else Color.Transparent,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = label,
                            tint = tint,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            letterSpacing = 1.0.sp,
                        ),
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun FormatBadge(
    text: String,
    accent: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val toneColors = LocalToneColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(
                if (accent) toneColors.activeAccent.copy(alpha = 0.16f)
                else MaterialTheme.colorScheme.surfaceVariant,
            )
            .border(
                width = 0.5.dp,
                color = if (accent) toneColors.activeAccent.copy(alpha = 0.45f)
                else toneColors.hairline,
                shape = RoundedCornerShape(4.dp),
            )
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
            color = if (accent) toneColors.activeAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
