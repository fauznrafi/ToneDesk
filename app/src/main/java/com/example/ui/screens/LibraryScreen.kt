package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.AlbumGroup
import com.example.model.ArtistGroup
import com.example.model.AudioFormatType
import com.example.model.LibrarySubTab
import com.example.model.PlaylistItem
import com.example.model.TrackItem
import com.example.model.TrackSortOption
import com.example.ui.components.FormatBadge
import com.example.ui.components.TrackArtwork
import com.example.ui.theme.LocalToneColors
import com.example.viewmodel.ToneDeskUiState
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    state: ToneDeskUiState,
    onBack: () -> Unit,
    onRequestPermission: () -> Unit,
    onRescan: () -> Unit,
    onPickAudioFile: () -> Unit,
    onAttachLrcForTrack: (String?) -> Unit,
    onSubTabChange: (LibrarySubTab) -> Unit,
    onToggleSearchVisible: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSortChange: (TrackSortOption) -> Unit,
    onFilterChange: (AudioFormatType) -> Unit,
    onShuffleAll: (List<TrackItem>) -> Unit,
    onTrackClick: (TrackItem) -> Unit,
    onPlayNext: (TrackItem) -> Unit,
    onCreatePlaylist: (String, String?) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onAddTrackToPlaylist: (String, String) -> Unit,
    onRemoveTrackFromPlaylist: (String, String) -> Unit,
    onOpenLibraryFolders: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val toneColors = LocalToneColors.current
    var selectedAlbumKey by remember { mutableStateOf<String?>(null) }
    var selectedArtistKey by remember { mutableStateOf<String?>(null) }
    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }

    var showOverflowMenu by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var pendingPlaylistTrack by remember { mutableStateOf<TrackItem?>(null) }
    var pendingPlaylistInitialTrackId by remember { mutableStateOf<String?>(null) }

    val activeAlbum = remember(selectedAlbumKey, state.albumGroups) {
        state.albumGroups.firstOrNull { it.key == selectedAlbumKey }
    }
    val activeArtist = remember(selectedArtistKey, state.artistGroups) {
        state.artistGroups.firstOrNull { it.key == selectedArtistKey }
    }
    val activePlaylist = remember(selectedPlaylistId, state.playlists) {
        state.playlists.firstOrNull { it.id == selectedPlaylistId }
    }

    val insideDetail = activeAlbum != null || activeArtist != null || activePlaylist != null

    BackHandler {
        when {
            activeAlbum != null -> selectedAlbumKey = null
            activeArtist != null -> selectedArtistKey = null
            activePlaylist != null -> selectedPlaylistId = null
            else -> onBack()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // 1) Top Header: Back, Title, Search, Sort/Filter, Overflow Menu (⋮)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 6.dp, top = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = {
                    when {
                        activeAlbum != null -> selectedAlbumKey = null
                        activeArtist != null -> selectedArtistKey = null
                        activePlaylist != null -> selectedPlaylistId = null
                        else -> onBack()
                    }
                },
                modifier = Modifier.testTag("library_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back_to_player),
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when {
                        activeAlbum != null -> activeAlbum.album
                        activeArtist != null -> activeArtist.artist
                        activePlaylist != null -> activePlaylist.name
                        else -> stringResource(R.string.library_title)
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val wlCount = state.preferences.whitelistFolderUris.size +
                    state.preferences.whitelistFolderPaths.size
                val subtitle = when {
                    activeAlbum != null -> "${activeAlbum.artist} · ${activeAlbum.tracks.size} tracks"
                    activeArtist != null -> "${activeArtist.albumCount} albums · ${activeArtist.tracks.size} tracks"
                    activePlaylist != null -> "${activePlaylist.trackIds.size} tracks"
                    state.selectedFormatFilter != AudioFormatType.ALL -> "Filter: ${state.selectedFormatFilter.label} · ${state.displayedLibrary.size} tracks"
                    wlCount > 0 -> "Whitelist ($wlCount) · ${state.displayedLibrary.size} tracks"
                    state.usingDemoFallback -> "Sample Reference · ${state.displayedLibrary.size} tracks"
                    else -> "${state.displayedLibrary.size} tracks"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (state.selectedFormatFilter != AudioFormatType.ALL) toneColors.activeAccent
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!insideDetail) {
                IconButton(
                    onClick = onToggleSearchVisible,
                    modifier = Modifier.testTag("library_search_toggle"),
                ) {
                    Icon(
                        imageVector = if (state.isLibrarySearchVisible) Icons.Rounded.Close else Icons.Rounded.Search,
                        contentDescription = stringResource(R.string.cd_search_library),
                        tint = if (state.isLibrarySearchVisible) toneColors.activeAccent
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp),
                    )
                }

                IconButton(
                    onClick = { showSortSheet = true },
                    modifier = Modifier.testTag("library_sort_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                        contentDescription = stringResource(R.string.cd_sort_library),
                        tint = if (state.selectedFormatFilter != AudioFormatType.ALL ||
                            state.trackSortOption != TrackSortOption.TITLE
                        ) toneColors.activeAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { showOverflowMenu = true },
                    modifier = Modifier.testTag("library_overflow_button"),
                ) {
                    if (state.isScanningLibrary) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 1.5.dp,
                            color = toneColors.activeAccent,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.cd_more_options),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }

                DropdownMenu(
                    expanded = showOverflowMenu,
                    onDismissRequest = { showOverflowMenu = false },
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.library_rescan)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        onClick = {
                            showOverflowMenu = false
                            onRescan()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.folders_dialog_title)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        onClick = {
                            showOverflowMenu = false
                            onOpenLibraryFolders()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.library_load_lrc)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Lyrics, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        onClick = {
                            showOverflowMenu = false
                            onAttachLrcForTrack(state.currentTrack?.id)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.library_pick_file)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        onClick = {
                            showOverflowMenu = false
                            onPickAudioFile()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.library_new_playlist)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        onClick = {
                            showOverflowMenu = false
                            pendingPlaylistInitialTrackId = null
                            showCreatePlaylistDialog = true
                        },
                    )
                    if (activePlaylist != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.library_delete_playlist)) },
                            leadingIcon = {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showOverflowMenu = false
                                onDeletePlaylist(activePlaylist.id)
                                selectedPlaylistId = null
                            },
                        )
                    }
                }
            }
        }

        // Collapsible inline Search input
        AnimatedVisibility(
            visible = state.isLibrarySearchVisible && !insideDetail,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            OutlinedTextField(
                value = state.librarySearchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = {
                    Text(
                        text = stringResource(R.string.library_search_hint),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                trailingIcon = {
                    if (state.librarySearchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = toneColors.activeAccent,
                    unfocusedBorderColor = toneColors.hairline,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("library_search_input"),
            )
        }

        // Detail view OR 4 Category Sub-Tabs
        if (insideDetail) {
            val detailTracks = when {
                activeAlbum != null -> activeAlbum.tracks
                activeArtist != null -> activeArtist.tracks
                activePlaylist != null -> state.tracksForPlaylist(activePlaylist)
                else -> emptyList()
            }
            TracksWithFastScroller(
                tracks = detailTracks,
                currentTrackId = state.currentTrack?.id,
                isPlaying = state.isPlaying,
                showPermissionBanner = false,
                onRequestPermission = onRequestPermission,
                showShuffleHeader = detailTracks.isNotEmpty(),
                onShuffleAll = { onShuffleAll(detailTracks) },
                onTrackClick = onTrackClick,
                onPlayNext = onPlayNext,
                onAddToPlaylist = { pendingPlaylistTrack = it },
                onAttachLrc = { onAttachLrcForTrack(it.id) },
                onRemoveFromPlaylist = activePlaylist?.let { pl ->
                    { track -> onRemoveTrackFromPlaylist(pl.id, track.id) }
                },
                modifier = Modifier.weight(1f),
            )
        } else {
            // 2) Sub-Tab Bar: ALBUMS | ARTISTS | TRACKS | PLAYLISTS with active underline indicator
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LibrarySubTab.entries.forEach { tab ->
                    val selected = state.librarySubTab == tab
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clickable { onSubTabChange(tab) }
                            .testTag("library_subtab_${tab.name.lowercase()}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                letterSpacing = 1.0.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = if (selected) MaterialTheme.colorScheme.onBackground
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            maxLines = 1,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.76f)
                                .height(2.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(
                                    if (selected) toneColors.activeAccent else Color.Transparent,
                                ),
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = toneColors.hairline)

            // Subtle feedback banner when user hits Play Next / Attach .lrc / Shuffle / Create Playlist
            if (!state.statusBannerMessage.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(toneColors.activeAccent.copy(alpha = 0.12f))
                        .padding(horizontal = 18.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = state.statusBannerMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = toneColors.activeAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            when (state.librarySubTab) {
                LibrarySubTab.TRACKS -> TracksWithFastScroller(
                    tracks = state.displayedLibrary,
                    currentTrackId = state.currentTrack?.id,
                    isPlaying = state.isPlaying,
                    showPermissionBanner = !state.hasAudioPermission,
                    onRequestPermission = onRequestPermission,
                    showShuffleHeader = true,
                    onShuffleAll = { onShuffleAll(state.displayedLibrary) },
                    onTrackClick = onTrackClick,
                    onPlayNext = onPlayNext,
                    onAddToPlaylist = { pendingPlaylistTrack = it },
                    onAttachLrc = { onAttachLrcForTrack(it.id) },
                    modifier = Modifier.weight(1f),
                )

                LibrarySubTab.ALBUMS -> AlbumsGrid(
                    albums = state.albumGroups,
                    onAlbumClick = { selectedAlbumKey = it.key },
                    modifier = Modifier.weight(1f),
                )

                LibrarySubTab.ARTISTS -> ArtistsList(
                    artists = state.artistGroups,
                    onArtistClick = { selectedArtistKey = it.key },
                    modifier = Modifier.weight(1f),
                )

                LibrarySubTab.PLAYLISTS -> PlaylistsList(
                    playlists = state.displayedPlaylists,
                    onCreatePlaylistClick = {
                        pendingPlaylistInitialTrackId = null
                        showCreatePlaylistDialog = true
                    },
                    onPlaylistClick = { selectedPlaylistId = it.id },
                    onDeletePlaylist = onDeletePlaylist,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    if (showSortSheet) {
        SortFilterSheet(
            currentSort = state.trackSortOption,
            ascending = state.trackSortAscending,
            currentFormat = state.selectedFormatFilter,
            onSelectSort = onSortChange,
            onSelectFormat = onFilterChange,
            onDismiss = { showSortSheet = false },
        )
    }

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onConfirm = { name ->
                onCreatePlaylist(name, pendingPlaylistInitialTrackId)
                pendingPlaylistInitialTrackId = null
            },
            onDismiss = { showCreatePlaylistDialog = false },
        )
    }

    pendingPlaylistTrack?.let { targetTrack ->
        AddToPlaylistDialog(
            track = targetTrack,
            playlists = state.playlists,
            onSelectPlaylist = { playlistId -> onAddTrackToPlaylist(playlistId, targetTrack.id) },
            onCreateNew = {
                pendingPlaylistInitialTrackId = targetTrack.id
                pendingPlaylistTrack = null
                showCreatePlaylistDialog = true
            },
            onDismiss = { pendingPlaylistTrack = null },
        )
    }
}

@Composable
private fun TracksWithFastScroller(
    tracks: List<TrackItem>,
    currentTrackId: String?,
    isPlaying: Boolean,
    showPermissionBanner: Boolean,
    onRequestPermission: () -> Unit,
    showShuffleHeader: Boolean,
    onShuffleAll: () -> Unit,
    onTrackClick: (TrackItem) -> Unit,
    onPlayNext: (TrackItem) -> Unit,
    onAddToPlaylist: (TrackItem) -> Unit,
    onAttachLrc: (TrackItem) -> Unit,
    onRemoveFromPlaylist: ((TrackItem) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val toneColors = LocalToneColors.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var activeBubbleLetter by remember { mutableStateOf<String?>(null) }

    val bucketIndexMap = remember(tracks) {
        buildMap<String, Int> {
            tracks.forEachIndexed { idx, track ->
                val bucket = indexBucketFor(track.title)
                if (bucket !in this) put(bucket, idx)
            }
        }
    }

    val headerOffset = (if (showPermissionBanner) 1 else 0) + (if (showShuffleHeader) 1 else 0)

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(end = 24.dp, bottom = 18.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (showPermissionBanner) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 4.dp)
                            .border(0.75.dp, toneColors.activeAccent.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AudioFile,
                                contentDescription = null,
                                tint = toneColors.activeAccent,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Device Audio Access",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                                Text(
                                    text = "Scan FLAC, WAV, MP3 & ALAC files",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = onRequestPermission,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = toneColors.activeAccent,
                                    contentColor = MaterialTheme.colorScheme.background,
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("library_grant_permission_button"),
                            ) {
                                Text("GRANT", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            // 3) Dedicated "Shuffle all • N tracks" row
            if (showShuffleHeader && tracks.isNotEmpty()) {
                item {
                    val countWord = if (tracks.size == 1) "track" else "tracks"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clickable(onClick = onShuffleAll)
                            .padding(horizontal = 16.dp)
                            .testTag("library_shuffle_all_button"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(toneColors.activeAccent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = null,
                                tint = toneColors.activeAccent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "${stringResource(R.string.library_shuffle_all)}  •  ${tracks.size} $countWord",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = toneColors.hairline.copy(alpha = 0.65f),
                        modifier = Modifier.padding(start = 16.dp),
                    )
                }
            }

            if (tracks.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AudioFile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.48f),
                            modifier = Modifier.size(36.dp),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.library_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.library_empty_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(tracks, key = { it.id }) { track ->
                    val isCurrent = track.id == currentTrackId
                    LibraryTrackRow(
                        track = track,
                        isCurrent = isCurrent,
                        isPlaying = isCurrent && isPlaying,
                        onClick = { onTrackClick(track) },
                        onPlayNext = { onPlayNext(track) },
                        onAddToPlaylist = { onAddToPlaylist(track) },
                        onAttachLrc = { onAttachLrc(track) },
                        onRemoveFromPlaylist = onRemoveFromPlaylist?.let { fn -> { fn(track) } },
                    )
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = toneColors.hairline.copy(alpha = 0.42f),
                        modifier = Modifier.padding(start = 74.dp),
                    )
                }
            }
        }

        // Right-edge Alphabetical Fast Scrollbar (#, A–Z, ※)
        if (tracks.isNotEmpty()) {
            AlphabetFastScroller(
                availableBuckets = bucketIndexMap.keys,
                onBucketSelected = { letter ->
                    val idx = bucketIndexMap[letter] ?: return@AlphabetFastScroller
                    scope.launch {
                        listState.scrollToItem(index = (idx + headerOffset).coerceAtLeast(0))
                    }
                },
                onActiveLetterChanged = { activeBubbleLetter = it },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }

        // Floating scrub indicator bubble
        activeBubbleLetter?.let { letter ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(64.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.94f))
                    .border(1.dp, toneColors.activeAccent.copy(alpha = 0.6f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = letter,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = toneColors.activeAccent,
                )
            }
        }
    }
}

@Composable
private fun AlbumsGrid(
    albums: List<AlbumGroup>,
    onAlbumClick: (AlbumGroup) -> Unit,
    modifier: Modifier = Modifier,
) {
    val toneColors = LocalToneColors.current
    if (albums.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No albums found", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 152.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        items(albums, key = { it.key }) { group ->
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onAlbumClick(group) }
                    .padding(bottom = 4.dp)
                    .testTag("album_card_${group.key}"),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .border(0.5.dp, toneColors.hairline, RoundedCornerShape(12.dp)),
                ) {
                    TrackArtwork(
                        track = group.representativeTrack,
                        modifier = Modifier.matchParentSize(),
                    )
                    FormatBadge(
                        text = group.representativeTrack.format.label,
                        accent = group.representativeTrack.format == AudioFormatType.FLAC,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = group.album,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${group.artist} · ${group.tracks.size}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ArtistsList(
    artists: List<ArtistGroup>,
    onArtistClick: (ArtistGroup) -> Unit,
    modifier: Modifier = Modifier,
) {
    val toneColors = LocalToneColors.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var bubble by remember { mutableStateOf<String?>(null) }

    if (artists.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No artists found", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    val bucketMap = remember(artists) {
        buildMap<String, Int> {
            artists.forEachIndexed { idx, group ->
                val b = indexBucketFor(group.artist)
                if (b !in this) put(b, idx)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(end = 24.dp, top = 6.dp, bottom = 18.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(artists, key = { it.key }) { group ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onArtistClick(group) }
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("artist_row_${group.key}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(0.5.dp, toneColors.hairline, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = toneColors.activeAccent.copy(alpha = 0.85f),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = group.artist,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp,
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${group.albumCount} album · ${group.tracks.size} tracks",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = toneColors.hairline.copy(alpha = 0.45f),
                    modifier = Modifier.padding(start = 74.dp),
                )
            }
        }

        AlphabetFastScroller(
            availableBuckets = bucketMap.keys,
            onBucketSelected = { letter ->
                val idx = bucketMap[letter] ?: return@AlphabetFastScroller
                scope.launch { listState.scrollToItem(idx) }
            },
            onActiveLetterChanged = { bubble = it },
            modifier = Modifier.align(Alignment.CenterEnd),
        )

        bubble?.let { letter ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(64.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.94f))
                    .border(1.dp, toneColors.activeAccent.copy(alpha = 0.6f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = letter,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = toneColors.activeAccent,
                )
            }
        }
    }
}

@Composable
private fun PlaylistsList(
    playlists: List<PlaylistItem>,
    onCreatePlaylistClick: () -> Unit,
    onPlaylistClick: (PlaylistItem) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val toneColors = LocalToneColors.current
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(0.75.dp, toneColors.activeAccent.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .clickable(onClick = onCreatePlaylistClick)
                    .padding(horizontal = 16.dp)
                    .testTag("playlists_create_button"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = toneColors.activeAccent,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.library_new_playlist),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = toneColors.activeAccent,
                )
            }
        }

        if (playlists.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 44.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QueueMusic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "No playlists yet",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Create one or use ⋮ on any track to add songs.",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(playlists, key = { it.id }) { pl ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(0.5.dp, toneColors.hairline, RoundedCornerShape(12.dp))
                        .clickable { onPlaylistClick(pl) }
                        .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp)
                        .testTag("playlist_row_${pl.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QueueMusic,
                        contentDescription = null,
                        tint = toneColors.activeAccent,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pl.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${pl.trackIds.size} tracks",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onDeletePlaylist(pl.id) }) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.library_delete_playlist),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
