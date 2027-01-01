package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.lyrics.EmbeddedLyricsExtractor
import com.example.lyrics.LyricsAiEnhancer
import com.example.lyrics.OnlineLyricsClient
import com.example.lyrics.OnlineLyricsClient.LyricSearchOutcome
import com.example.lyrics.OnlineLyricsClient.LyricSearchResult
import com.example.media.LocalAudioEngine
import com.example.media.LocalLibraryRepository
import com.example.media.MediaSessionBridge
import com.example.media.PlaybackServiceBridge
import com.example.media.SignalPathMonitor
import com.example.model.AlbumGroup
import com.example.model.ArtistGroup
import com.example.model.AudioFormatType
import com.example.model.DapPreferences
import com.example.model.DapTab
import com.example.model.EqBand
import com.example.model.InstalledAppInfo
import com.example.model.LibraryFolderInfo
import com.example.model.LibrarySubTab
import com.example.model.LyricsDisplayBehavior
import com.example.model.LyricsDocument
import com.example.model.LyricsProvider
import com.example.model.LyricsProviderSelectionMode
import com.example.model.PlaylistItem
import com.example.model.QueueEndBehavior
import com.example.model.RepeatMode
import com.example.model.ReplayGainMode
import com.example.model.ScreenOffVolumeBehavior
import com.example.model.SignalPathInfo
import com.example.model.SystemStatus
import com.example.model.TrackClickBehavior
import com.example.model.TrackItem
import com.example.model.TrackSortOption
import com.example.model.TrackSource
import com.example.system.AppLauncherRepository
import com.example.system.DapPreferencesStore
import com.example.system.LastPlaybackState
import com.example.system.LockScreenController
import com.example.system.SilentDapManager
import com.example.system.SystemStatusMonitor
import com.example.ui.theme.DapThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class ToneDeskUiState(
    val activeTab: DapTab? = null, // null = Main Menu (Home Player Dashboard)
    val isLockScreenVisible: Boolean = false,
    val isFullLyricsVisible: Boolean = false,
    val isSignalPathVisible: Boolean = false,
    val systemStatus: SystemStatus = SystemStatus(),
    val preferences: DapPreferences = DapPreferences(),
    val libraryTracks: List<TrackItem> = emptyList(),
    val safTracks: List<TrackItem> = emptyList(),
    val demoTracks: List<TrackItem> = emptyList(),
    val selectedFormatFilter: AudioFormatType = AudioFormatType.ALL,
    val librarySubTab: LibrarySubTab = LibrarySubTab.TRACKS,
    val librarySearchQuery: String = "",
    val isLibrarySearchVisible: Boolean = false,
    val trackSortOption: TrackSortOption = TrackSortOption.TITLE,
    val trackSortAscending: Boolean = true,
    val playlists: List<PlaylistItem> = emptyList(),
    val customLrcUris: Map<String, String> = emptyMap(),
    val upNextQueue: List<TrackItem> = emptyList(),
    val hasAudioPermission: Boolean = false,
    val isMediaListenerGranted: Boolean = false,
    val isDndPolicyGranted: Boolean = false,
    val isSilentDapActive: Boolean = false,
    val isExternalSessionActive: Boolean = false,
    val isExternalBridgeDisconnected: Boolean = false,
    val externalAppLabel: String? = null,
    val isScanningLibrary: Boolean = false,
    val currentTrack: TrackItem? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.ALL,
    val lyrics: LyricsDocument = LyricsDocument.Empty,
    val signalPath: SignalPathInfo = SignalPathInfo(),
    val eqBands: List<EqBand> = emptyList(),
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val appSearchQuery: String = "",
    val statusBannerMessage: String? = null,
    val statusBannerIsError: Boolean = false,
    val statusBannerSeq: Long = 0L,
    val isSafeVolumeActive: Boolean = false,
    val safeVolumeWarningMessage: String? = null,
    val isLyricsSearchVisible: Boolean = false,
    val lyricsSearchQuery: String = "",
    val isLyricsSearching: Boolean = false,
    val lyricsSearchResults: List<LyricSearchResult> = emptyList(),
    val lyricsSearchError: String? = null,
    val isEnhancingLyrics: Boolean = false,
) {
    val availableFolders: List<LibraryFolderInfo>
        get() = libraryTracks
            .mapNotNull { track ->
                val parent = track.filePath?.let { File(it).parentFile } ?: return@mapNotNull null
                parent.absolutePath to parent.name.ifBlank { parent.absolutePath }
            }
            .groupBy { it.first }
            .map { (path, items) ->
                LibraryFolderInfo(
                    path = path,
                    displayName = items.first().second,
                    trackCount = items.size,
                )
            }
            .sortedBy { it.displayName.lowercase() }

    val allAvailableTracks: List<TrackItem>
        get() {
            if (preferences.hasWhitelistFolders) {
                val allowedMediaStore = if (preferences.whitelistFolderPaths.isEmpty()) {
                    emptyList()
                } else {
                    libraryTracks.filter { track ->
                        LocalLibraryRepository.isInsideAnyFolder(
                            filePath = track.filePath,
                            allowedFolders = preferences.whitelistFolderPaths,
                        )
                    }
                }
                val combined = (safTracks + allowedMediaStore).distinctBy {
                    "${it.title.lowercase()}|${it.artist.lowercase()}|${it.durationMs / 1000L}"
                }
                return combined
            }
            return libraryTracks.ifEmpty { demoTracks }
        }

    val displayedLibrary: List<TrackItem>
        get() {
            val base = allAvailableTracks
            val formatFiltered = if (selectedFormatFilter == AudioFormatType.ALL) {
                base
            } else {
                base.filter { it.format == selectedFormatFilter }
            }
            val query = librarySearchQuery.trim().lowercase()
            val searched = if (query.isEmpty()) {
                formatFiltered
            } else {
                formatFiltered.filter {
                    it.title.lowercase().contains(query) ||
                        it.artist.lowercase().contains(query) ||
                        it.album.lowercase().contains(query)
                }
            }
            val sorted = when (trackSortOption) {
                TrackSortOption.TITLE -> searched.sortedBy { it.title.lowercase() }
                TrackSortOption.ARTIST -> searched.sortedWith(
                    compareBy<TrackItem> { it.artist.lowercase() }.thenBy { it.title.lowercase() },
                )
                TrackSortOption.DURATION -> searched.sortedBy { it.durationMs }
                TrackSortOption.RECENT -> searched.sortedBy { it.dateAddedSec }
            }
            return if (trackSortAscending) sorted else sorted.reversed()
        }

    val albumGroups: List<AlbumGroup>
        get() = displayedLibrary
            .groupBy { "${it.album.lowercase()}__${it.artist.lowercase()}" }
            .map { (key, tracks) ->
                val rep = tracks.first()
                AlbumGroup(
                    key = key,
                    album = rep.album,
                    artist = rep.artist,
                    tracks = tracks,
                    representativeTrack = rep,
                )
            }
            .sortedBy { it.album.lowercase() }

    val artistGroups: List<ArtistGroup>
        get() = displayedLibrary
            .groupBy { it.artist.lowercase() }
            .map { (key, tracks) ->
                val rep = tracks.first()
                ArtistGroup(
                    key = key,
                    artist = rep.artist,
                    albumCount = tracks.map { it.album.lowercase() }.distinct().size,
                    tracks = tracks,
                    representativeTrack = rep,
                )
            }
            .sortedBy { it.artist.lowercase() }

    val displayedPlaylists: List<PlaylistItem>
        get() {
            val q = librarySearchQuery.trim().lowercase()
            return if (q.isEmpty()) playlists
            else playlists.filter { it.name.lowercase().contains(q) }
        }

    fun tracksForPlaylist(playlist: PlaylistItem): List<TrackItem> {
        val lookup = allAvailableTracks.associateBy { it.id }
        return playlist.trackIds.mapNotNull { lookup[it] }
    }

    val usingDemoFallback: Boolean
        get() = !preferences.hasWhitelistFolders && libraryTracks.isEmpty()

    val filteredApps: List<InstalledAppInfo>
        get() {
            val q = appSearchQuery.trim().lowercase()
            return if (q.isEmpty()) installedApps
            else installedApps.filter {
                it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }
}

class ToneDeskViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx = application.applicationContext
    private val preferencesStore = DapPreferencesStore(ctx)
    private val signalMonitor = SignalPathMonitor(ctx)
    private val audioEngine: LocalAudioEngine = LocalAudioEngine(
        context = ctx,
        onCompletion = {
            viewModelScope.launch { onTrackCompleted() }
        },
        onAudioFocusLost = {
            viewModelScope.launch {
                if (_uiState.value.isPlaying && !_uiState.value.isExternalSessionActive) {
                    val pos = audioEngine.getPositionMs()
                    _uiState.update { it.copy(isPlaying = false, positionMs = pos) }
                    savePlaybackSnapshot()
                    syncMediaNotification(startServiceIfStopped = false)
                }
            }
        },
    )

    private val _uiState = MutableStateFlow(ToneDeskUiState())
    val uiState: StateFlow<ToneDeskUiState> = _uiState.asStateFlow()

    private var lastLoadedLyricsTrackId: String? = null
    private var pendingLrcTargetTrackId: String? = null
    private var bannerClearJob: kotlinx.coroutines.Job? = null
    private var scanLibraryJob: kotlinx.coroutines.Job? = null
    private var artworkEnrichJob: kotlinx.coroutines.Job? = null
    private var wasUsbDacConnected: Boolean = false
    private var lastScannedSafUris: Set<String> = emptySet()
    private var hasInitializedSafUris: Boolean = false
    private var hasLoadedInitialCacheAndPrefs: Boolean = false
    private var hasCompletedLibraryScan: Boolean = false
    private var lastAudioPermissionState: Boolean = LocalLibraryRepository.hasAudioPermission(ctx)

    // Cold-start playback restoration state
    private var savedPlaybackToRestore: LastPlaybackState? = null
    private var hasLoadedSavedPlayback: Boolean = false
    private var hasRestoredTrackFromLibrary: Boolean = false
    private var hasUserInteractedWithPlayback: Boolean = false
    private var lastObservedQueueEndBehavior: QueueEndBehavior? = null

    // Notification artwork & throttle caches
    private var cachedNotifTrackId: String? = null
    private var cachedNotifArtwork: Bitmap? = null
    private var lastNotifSyncMs: Long = 0L
    private var lastSnapshotSaveMs: Long = 0L

    init {
        val demos = LocalLibraryRepository.createDemoTracks()
        _uiState.update {
            it.copy(
                demoTracks = demos,
                currentTrack = demos.firstOrNull(),
                durationMs = demos.firstOrNull()?.durationMs ?: 0L,
                eqBands = audioEngine.getEqBands(),
            )
        }

        registerPlaybackServiceCallbacks()
        signalMonitor.start()
        observeSystemStatus()
        observePreferences()
        observePlaylists()
        observeCustomLrcUris()
        observeSignalPath()
        observeExternalSession()
        observeLockScreenRequests()
        startPlaybackPositionTicker()

        viewModelScope.launch {
            val saved = preferencesStore.lastPlaybackState.first()
            savedPlaybackToRestore = saved
            hasLoadedSavedPlayback = true
            _uiState.update {
                it.copy(
                    shuffleEnabled = saved.shuffleEnabled,
                    repeatMode = saved.repeatMode,
                )
            }
            val savedIsDemo = saved.trackId.startsWith("demo_")
            val savedIsEmpty = saved.trackId.isBlank() && saved.trackUri.isBlank()
            val canScanLocal = LocalLibraryRepository.hasAudioPermission(ctx)
            val prefs = preferencesStore.preferences.first()
            val hasSafFolders = prefs.whitelistFolderUris.isNotEmpty()
            lastScannedSafUris = prefs.whitelistFolderUris
            hasInitializedSafUris = true
            lastAudioPermissionState = canScanLocal

            // Phase 1: Restore cached library snapshot immediately on IO so songs appear at once
            val cached = LocalLibraryRepository.loadLibraryCache(ctx)
            if (cached.mediaTracks.isNotEmpty() || cached.safTracks.isNotEmpty()) {
                val visibleMedia = if (canScanLocal) cached.mediaTracks else emptyList()
                val visibleSaf = cached.safTracks.filter { it.sourceFolderKey in prefs.whitelistFolderUris }
                if (visibleMedia.isNotEmpty() || visibleSaf.isNotEmpty()) {
                    _uiState.update { state ->
                        if (state.libraryTracks.isEmpty() && state.safTracks.isEmpty()) {
                            state.copy(
                                libraryTracks = visibleMedia,
                                safTracks = visibleSaf,
                            )
                        } else {
                            state
                        }
                    }
                    if (!hasUserInteractedWithPlayback && !savedIsDemo && !savedIsEmpty && !_uiState.value.isExternalSessionActive) {
                        val candidates = _uiState.value.allAvailableTracks
                        val matched = candidates.firstOrNull { it.id == saved.trackId }
                            ?: saved.trackUri.takeIf { it.isNotBlank() }?.let { uriStr ->
                                candidates.firstOrNull { it.contentUri?.toString() == uriStr }
                            }
                        if (matched != null) {
                            hasRestoredTrackFromLibrary = true
                            selectTrack(
                                track = matched,
                                autoPlay = false,
                                stayOnCurrentTab = true,
                                initialPositionMs = saved.positionMs,
                                persistSnapshot = false,
                            )
                        }
                    }
                }
            }

            if (!hasUserInteractedWithPlayback) {
                when {
                    savedIsDemo -> {
                        val target = demos.firstOrNull { it.id == saved.trackId } ?: demos.firstOrNull()
                        hasRestoredTrackFromLibrary = true
                        target?.let {
                            selectTrack(
                                track = it,
                                autoPlay = false,
                                stayOnCurrentTab = true,
                                initialPositionMs = saved.positionMs,
                                persistSnapshot = false,
                            )
                        }
                    }
                    savedIsEmpty && !canScanLocal && !hasSafFolders -> {
                        demos.firstOrNull()?.let {
                            selectTrack(
                                track = it,
                                autoPlay = false,
                                stayOnCurrentTab = true,
                                initialPositionMs = 0L,
                                persistSnapshot = false,
                            )
                        }
                    }
                    !savedIsEmpty && !canScanLocal && !hasSafFolders -> {
                        // Local audio permission missing; fall back cleanly to demo until granted
                        demos.firstOrNull()?.let {
                            selectTrack(
                                track = it,
                                autoPlay = false,
                                stayOnCurrentTab = true,
                                initialPositionMs = 0L,
                                persistSnapshot = false,
                            )
                        }
                    }
                }
            }

            hasLoadedInitialCacheAndPrefs = true

            // Phase 2: Refresh library metadata progressively in the background on IO
            if (canScanLocal || hasSafFolders) {
                scanLibrary(forceRescan = false, silentBanner = true)
            }
        }

        refreshPermissionsAndState()
        loadInstalledApps()
    }

    private fun registerPlaybackServiceCallbacks() {
        PlaybackServiceBridge.onPlay = {
            viewModelScope.launch {
                if (!_uiState.value.isPlaying) togglePlayPause()
            }
        }
        PlaybackServiceBridge.onPause = {
            viewModelScope.launch {
                if (_uiState.value.isPlaying) togglePlayPause()
            }
        }
        PlaybackServiceBridge.onTogglePlayPause = {
            viewModelScope.launch { togglePlayPause() }
        }
        PlaybackServiceBridge.onNext = {
            viewModelScope.launch { playNext() }
        }
        PlaybackServiceBridge.onPrevious = {
            viewModelScope.launch { playPrevious() }
        }
        PlaybackServiceBridge.onSeekTo = { positionMs ->
            viewModelScope.launch { seekTo(positionMs) }
        }
    }

    private fun observeLockScreenRequests() {
        viewModelScope.launch {
            LockScreenController.lockScreenRequested.collect { requested ->
                if (requested && _uiState.value.preferences.lockScreenModeEnabled) {
                    _uiState.update { it.copy(isLockScreenVisible = true) }
                }
            }
        }
    }

    fun refreshPermissionsAndState() {
        val audioGranted = LocalLibraryRepository.hasAudioPermission(ctx)
        val listenerGranted = MediaSessionBridge.checkPermission(ctx)
        val dndGranted = SilentDapManager.isPolicyAccessGranted(ctx)
        val dndActive = if (dndGranted) SilentDapManager.isSilentDapActive(ctx) else false

        val permissionJustGranted = audioGranted && !lastAudioPermissionState
        lastAudioPermissionState = audioGranted

        _uiState.update {
            it.copy(
                hasAudioPermission = audioGranted,
                isMediaListenerGranted = listenerGranted,
                isDndPolicyGranted = dndGranted,
                isSilentDapActive = dndActive,
            )
        }
        // Only trigger an automatic scan after initial cache restore finishes,
        // on permission grant transitions, or if un-scanned with no active scan job.
        if (hasLoadedInitialCacheAndPrefs &&
            (permissionJustGranted || (audioGranted && !hasCompletedLibraryScan && scanLibraryJob?.isActive != true))
        ) {
            scanLibrary(forceRescan = permissionJustGranted, silentBanner = !permissionJustGranted)
        }
        signalMonitor.refresh()
    }

    fun scanLibrary(forceRescan: Boolean = false, silentBanner: Boolean = false) {
        val audioGranted = LocalLibraryRepository.hasAudioPermission(ctx)
        val currentSafUris = _uiState.value.preferences.whitelistFolderUris

        if (!forceRescan) {
            if (scanLibraryJob?.isActive == true) return
            if (hasCompletedLibraryScan &&
                currentSafUris == lastScannedSafUris &&
                audioGranted == lastAudioPermissionState
            ) {
                return
            }
        }

        scanLibraryJob?.cancel()
        artworkEnrichJob?.cancel()

        scanLibraryJob = viewModelScope.launch {
            val hasExistingVisible = _uiState.value.libraryTracks.isNotEmpty() || _uiState.value.safTracks.isNotEmpty()
            _uiState.update { it.copy(isScanningLibrary = !hasExistingVisible || forceRescan) }

            if (!hasLoadedSavedPlayback) {
                savedPlaybackToRestore = preferencesStore.lastPlaybackState.first()
                hasLoadedSavedPlayback = true
                savedPlaybackToRestore?.let { saved ->
                    _uiState.update {
                        it.copy(
                            shuffleEnabled = saved.shuffleEnabled,
                            repeatMode = saved.repeatMode,
                        )
                    }
                }
            }
            val safUris = _uiState.value.preferences.whitelistFolderUris
            val cachedSafById = _uiState.value.safTracks.associateBy { it.id }
            lastScannedSafUris = safUris
            lastAudioPermissionState = audioGranted

            val mediaTracks = if (audioGranted) {
                LocalLibraryRepository.scanDeviceLibrary(ctx) { batch ->
                    _uiState.update { state ->
                        if (state.libraryTracks.isEmpty() || batch.size >= state.libraryTracks.size || forceRescan) {
                            state.copy(
                                libraryTracks = batch,
                                hasAudioPermission = audioGranted,
                            )
                        } else {
                            state
                        }
                    }
                }
            } else {
                emptyList()
            }

            val safScanned = if (safUris.isNotEmpty()) {
                LocalLibraryRepository.scanSafTreeFolders(
                    context = ctx,
                    treeUris = safUris,
                    cachedById = cachedSafById,
                ) { batch ->
                    _uiState.update { state ->
                        state.copy(safTracks = batch)
                    }
                }
            } else {
                emptyList()
            }

            hasCompletedLibraryScan = true
            var trackToSelect: TrackItem? = null
            var restorePosMs = 0L
            val saved = savedPlaybackToRestore

            _uiState.update { state ->
                val updated = state.copy(
                    libraryTracks = mediaTracks,
                    safTracks = safScanned,
                    isScanningLibrary = false,
                    hasAudioPermission = audioGranted,
                )

                val shouldRestore = !hasRestoredTrackFromLibrary &&
                    !hasUserInteractedWithPlayback &&
                    !state.isExternalSessionActive

                if (shouldRestore) {
                    val candidates = updated.allAvailableTracks
                    val matched = if (saved != null && (saved.trackId.isNotBlank() || saved.trackUri.isNotBlank())) {
                        candidates.firstOrNull { it.id == saved.trackId }
                            ?: saved.trackUri.takeIf { it.isNotBlank() }?.let { uriStr ->
                                candidates.firstOrNull { it.contentUri?.toString() == uriStr }
                            }
                    } else {
                        null
                    }

                    if (matched != null) {
                        hasRestoredTrackFromLibrary = true
                        trackToSelect = matched
                        restorePosMs = saved?.positionMs ?: 0L
                    } else if (candidates.isNotEmpty()) {
                        val safExpectedAndEmpty = safUris.isNotEmpty() && safScanned.isEmpty()
                        if (!safExpectedAndEmpty || mediaTracks.isNotEmpty()) {
                            hasRestoredTrackFromLibrary = true
                            val fallback = candidates.first()
                            if (state.currentTrack?.id != fallback.id || state.currentTrack?.source == TrackSource.DEMO) {
                                trackToSelect = fallback
                                restorePosMs = 0L
                            }
                        }
                    }
                } else if (state.libraryTracks.isEmpty() &&
                    state.safTracks.isEmpty() &&
                    (mediaTracks.isNotEmpty() || safScanned.isNotEmpty()) &&
                    !state.isExternalSessionActive &&
                    state.currentTrack?.source == TrackSource.DEMO &&
                    !hasUserInteractedWithPlayback
                ) {
                    val first = updated.allAvailableTracks.firstOrNull()
                    if (first != null && first.source != TrackSource.DEMO) {
                        trackToSelect = first
                        restorePosMs = 0L
                    }
                }
                updated
            }

            // Persist fast metadata snapshot for instant warm launches
            LocalLibraryRepository.saveLibraryCache(ctx, mediaTracks, safScanned)

            trackToSelect?.let { chosen ->
                selectTrack(
                    track = chosen,
                    autoPlay = false,
                    stayOnCurrentTab = true,
                    initialPositionMs = restorePosMs,
                    persistSnapshot = false,
                )
            }
            if (!silentBanner) {
                val visibleCount = _uiState.value.allAvailableTracks.size
                if (_uiState.value.preferences.hasWhitelistFolders) {
                    showBanner("$visibleCount whitelisted tracks indexed")
                } else if (mediaTracks.isNotEmpty()) {
                    showBanner("${mediaTracks.size} local tracks indexed")
                } else {
                    showBanner("No local audio files found")
                }
            }

            // Lazily extract embedded artwork and any missing SAF tags in the background on IO
            startBackgroundTrackEnrichment(mediaTracks + safScanned)
        }
    }

    private fun startBackgroundTrackEnrichment(tracks: List<TrackItem>) {
        if (tracks.isEmpty()) return
        artworkEnrichJob?.cancel()
        artworkEnrichJob = viewModelScope.launch(Dispatchers.IO) {
            var anyUpdated = false
            LocalLibraryRepository.enrichTracksInBackground(ctx, tracks) { updatedMap ->
                anyUpdated = true
                _uiState.update { state ->
                    val newMedia = state.libraryTracks.map { updatedMap[it.id] ?: it }
                    val newSaf = state.safTracks.map { updatedMap[it.id] ?: it }
                    val newCurrent = state.currentTrack?.let { cur -> updatedMap[cur.id] ?: cur }
                    state.copy(
                        libraryTracks = newMedia,
                        safTracks = newSaf,
                        currentTrack = newCurrent,
                    )
                }
            }
            if (anyUpdated) {
                val finalState = _uiState.value
                LocalLibraryRepository.saveLibraryCache(ctx, finalState.libraryTracks, finalState.safTracks)
            }
        }
    }

    fun importAudioFile(uri: Uri) {
        viewModelScope.launch {
            val track = LocalLibraryRepository.loadTrackFromUri(ctx, uri) ?: return@launch
            _uiState.update { state ->
                val merged = listOf(track) + state.libraryTracks.filterNot { it.id == track.id }
                state.copy(libraryTracks = merged)
            }
            selectTrack(track, autoPlay = true, stayOnCurrentTab = false)
        }
    }

    fun prepareLrcAttachment(trackId: String?) {
        pendingLrcTargetTrackId = trackId ?: _uiState.value.currentTrack?.id
    }

    fun attachLrcFile(uri: Uri) {
        val targetId = pendingLrcTargetTrackId ?: _uiState.value.currentTrack?.id
        pendingLrcTargetTrackId = null

        viewModelScope.launch {
            val doc = EmbeddedLyricsExtractor.loadFromLrcUri(ctx, uri)
            if (!doc.isEmpty) {
                if (!targetId.isNullOrBlank()) {
                    val updatedMap = _uiState.value.customLrcUris.toMutableMap()
                    updatedMap[targetId] = uri.toString()
                    preferencesStore.saveCustomLrcUris(updatedMap)
                }
                if (targetId == null || _uiState.value.currentTrack?.id == targetId) {
                    _uiState.update { it.copy(lyrics = doc) }
                }
                showBanner("Attached ${doc.lines.size} lyric lines")
            } else {
                showBanner("No valid LRC lines found")
            }
        }
    }

    fun setLibrarySubTab(subTab: LibrarySubTab) {
        _uiState.update { it.copy(librarySubTab = subTab) }
    }

    fun toggleLibrarySearchVisible() {
        _uiState.update {
            val nextVisible = !it.isLibrarySearchVisible
            it.copy(
                isLibrarySearchVisible = nextVisible,
                librarySearchQuery = if (!nextVisible) "" else it.librarySearchQuery,
            )
        }
    }

    fun updateLibrarySearchQuery(query: String) {
        _uiState.update { it.copy(librarySearchQuery = query) }
    }

    fun setTrackSort(option: TrackSortOption) {
        _uiState.update { state ->
            if (state.trackSortOption == option) {
                state.copy(trackSortAscending = !state.trackSortAscending)
            } else {
                val defaultAsc = option != TrackSortOption.RECENT
                state.copy(trackSortOption = option, trackSortAscending = defaultAsc)
            }
        }
    }

    fun shuffleAll(tracks: List<TrackItem> = _uiState.value.displayedLibrary) {
        if (tracks.isEmpty()) return
        val shuffled = tracks.shuffled()
        val first = shuffled.first()
        _uiState.update {
            it.copy(
                shuffleEnabled = true,
                upNextQueue = shuffled.drop(1),
            )
        }
        selectTrack(first, autoPlay = true, stayOnCurrentTab = true)
        showBanner("Shuffling ${tracks.size} tracks")
    }

    fun playTrackNext(track: TrackItem) {
        _uiState.update { state ->
            val cleaned = state.upNextQueue.filterNot { it.id == track.id }
            state.copy(upNextQueue = listOf(track) + cleaned)
        }
        showBanner("Playing next: ${track.title}")
    }

    fun createPlaylist(name: String, initialTrackId: String? = null) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val newPlaylist = PlaylistItem(
            id = "pl_${UUID.randomUUID().toString().take(8)}",
            name = trimmed,
            trackIds = if (initialTrackId != null) listOf(initialTrackId) else emptyList(),
        )
        val updated = _uiState.value.playlists + newPlaylist
        viewModelScope.launch { preferencesStore.savePlaylists(updated) }
        showBanner("Created playlist \"$trimmed\"")
    }

    fun deletePlaylist(playlistId: String) {
        val updated = _uiState.value.playlists.filterNot { it.id == playlistId }
        viewModelScope.launch { preferencesStore.savePlaylists(updated) }
    }

    fun addTrackToPlaylist(playlistId: String, trackId: String) {
        var playlistName = ""
        val updated = _uiState.value.playlists.map { pl ->
            if (pl.id == playlistId) {
                playlistName = pl.name
                val ids = if (trackId in pl.trackIds) pl.trackIds else pl.trackIds + trackId
                pl.copy(trackIds = ids)
            } else pl
        }
        viewModelScope.launch { preferencesStore.savePlaylists(updated) }
        if (playlistName.isNotEmpty()) showBanner("Added to \"$playlistName\"")
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        val updated = _uiState.value.playlists.map { pl ->
            if (pl.id == playlistId) pl.copy(trackIds = pl.trackIds.filterNot { it == trackId })
            else pl
        }
        viewModelScope.launch { preferencesStore.savePlaylists(updated) }
    }

    fun loadInstalledApps() {
        viewModelScope.launch {
            val apps = AppLauncherRepository.loadInstalledApps(ctx)
            _uiState.update { it.copy(installedApps = apps) }
        }
    }

    fun updateAppSearchQuery(query: String) {
        _uiState.update { it.copy(appSearchQuery = query) }
    }

    fun launchExternalApp(packageName: String) {
        AppLauncherRepository.launchApp(ctx, packageName)
    }

    fun selectTab(tab: DapTab?) {
        _uiState.update { state ->
            val next = if (tab != null && state.activeTab == tab && !state.isSignalPathVisible) null else tab
            state.copy(activeTab = next, isSignalPathVisible = false)
        }
    }

    fun showPlayerHome() {
        _uiState.update { it.copy(activeTab = null, isSignalPathVisible = false) }
    }

    fun openSignalPath() {
        _uiState.update { it.copy(isSignalPathVisible = true) }
    }

    fun dismissSignalPath() {
        _uiState.update { it.copy(isSignalPathVisible = false) }
    }

    fun openLockScreen() {
        if (!_uiState.value.preferences.lockScreenModeEnabled) return
        LockScreenController.requestLockScreen()
        _uiState.update { it.copy(isLockScreenVisible = true) }
    }

    fun dismissLockScreen() {
        LockScreenController.clearLockScreenRequest()
        _uiState.update { it.copy(isLockScreenVisible = false) }
    }

    private var lyricsSearchJob: kotlinx.coroutines.Job? = null
    private var enhanceLyricsJob: kotlinx.coroutines.Job? = null
    private var enhanceRequestId: Long = 0L

    fun openFullLyrics() {
        _uiState.update { it.copy(isFullLyricsVisible = true) }
        val latest = _uiState.value
        val track = latest.currentTrack
        val prefs = latest.preferences
        val needsEnhancement = track != null &&
            !latest.lyrics.isEmpty &&
            !latest.isEnhancingLyrics &&
            (prefs.enableRomanization || prefs.enableTranslationId) &&
            latest.lyrics.lines.none { !it.secondaryText.isNullOrBlank() }
        if (needsEnhancement && track != null) {
            launchLyricsEnhancement(
                trackId = track.id,
                document = latest.lyrics,
                enableRomanization = prefs.enableRomanization,
                enableTranslationId = prefs.enableTranslationId,
                allowNetwork = prefs.networkFeaturesEnabled,
                notifyIfNonCjk = false,
            )
        }
    }

    fun dismissFullLyrics() {
        lyricsSearchJob?.cancel()
        _uiState.update {
            it.copy(
                isFullLyricsVisible = false,
                isLyricsSearchVisible = false,
                isLyricsSearching = false,
            )
        }
    }

    fun openLyricsSearch() {
        val track = _uiState.value.currentTrack
        val defaultArtist = track?.artist.orEmpty().takeUnless {
            it.equals("Unknown Artist", ignoreCase = true) ||
                it.equals("External Player", ignoreCase = true)
        }.orEmpty()
        val prefill = listOfNotNull(
            track?.title?.trim()?.takeIf { it.isNotEmpty() },
            defaultArtist.trim().takeIf { it.isNotEmpty() },
        ).joinToString(" ")
        _uiState.update {
            it.copy(
                isLyricsSearchVisible = true,
                lyricsSearchQuery = it.lyricsSearchQuery.ifBlank { prefill }.let { existing ->
                    if (existing.isBlank() || track == null) prefill else prefill.ifBlank { existing }
                },
                lyricsSearchError = null,
            )
        }
        if (prefill.isNotBlank()) {
            submitLyricsSearch()
        }
    }

    fun dismissLyricsSearch() {
        lyricsSearchJob?.cancel()
        _uiState.update {
            it.copy(
                isLyricsSearchVisible = false,
                isLyricsSearching = false,
            )
        }
    }

    fun updateLyricsSearchQuery(query: String) {
        _uiState.update { it.copy(lyricsSearchQuery = query, lyricsSearchError = null) }
    }

    fun submitLyricsSearch() {
        val state = _uiState.value
        val query = state.lyricsSearchQuery.trim()
        if (query.isEmpty()) {
            _uiState.update {
                it.copy(
                    isLyricsSearching = false,
                    lyricsSearchResults = emptyList(),
                    lyricsSearchError = "Masukkan judul lagu atau nama artis untuk mencari lirik.",
                )
            }
            return
        }
        if (!state.preferences.networkFeaturesEnabled) {
            _uiState.update {
                it.copy(
                    isLyricsSearching = false,
                    lyricsSearchResults = emptyList(),
                    lyricsSearchError = "Fitur jaringan sedang nonaktif di Settings. Aktifkan Network features untuk mencari lirik online.",
                )
            }
            return
        }

        lyricsSearchJob?.cancel()
        _uiState.update {
            it.copy(
                isLyricsSearching = true,
                lyricsSearchError = null,
            )
        }
        val targetDurationMs = state.currentTrack?.durationMs ?: 0L
        val prefs = state.preferences
        lyricsSearchJob = viewModelScope.launch {
            when (
                val outcome = OnlineLyricsClient.searchLyrics(
                    query = query,
                    preferredDurationMs = targetDurationMs,
                    providerMode = prefs.lyricsProviderMode,
                    enabledProviders = prefs.enabledLyricsProviders,
                    manualProvider = prefs.manualLyricsProvider,
                )
            ) {
                is LyricSearchOutcome.Success -> {
                    _uiState.update {
                        it.copy(
                            isLyricsSearching = false,
                            lyricsSearchResults = outcome.results,
                            lyricsSearchError = null,
                        )
                    }
                }
                LyricSearchOutcome.NotFound -> {
                    _uiState.update {
                        it.copy(
                            isLyricsSearching = false,
                            lyricsSearchResults = emptyList(),
                            lyricsSearchError = "Lirik tidak ditemukan untuk \"$query\". Coba gunakan kata kunci judul atau artis yang lebih singkat.",
                        )
                    }
                }
                LyricSearchOutcome.NetworkError -> {
                    _uiState.update {
                        it.copy(
                            isLyricsSearching = false,
                            lyricsSearchResults = emptyList(),
                            lyricsSearchError = "Gagal terhubung ke server lirik. Periksa koneksi internet Anda lalu coba lagi.",
                        )
                    }
                }
                LyricSearchOutcome.EmptyQuery -> {
                    _uiState.update {
                        it.copy(
                            isLyricsSearching = false,
                            lyricsSearchResults = emptyList(),
                            lyricsSearchError = "Masukkan judul lagu atau nama artis untuk mencari lirik.",
                        )
                    }
                }
            }
        }
    }

    fun applySearchedLyric(result: LyricSearchResult) {
        val track = _uiState.value.currentTrack ?: return
        viewModelScope.launch {
            val savedDoc = OnlineLyricsClient.saveManualLyrics(
                context = ctx,
                trackId = track.id,
                title = track.title,
                artist = track.artist,
                durationMs = track.durationMs,
                result = result,
            )
            if (!savedDoc.isEmpty) {
                if (lastLoadedLyricsTrackId == track.id || _uiState.value.currentTrack?.id == track.id) {
                    _uiState.update {
                        it.copy(
                            lyrics = savedDoc,
                            isLyricsSearchVisible = false,
                            lyricsSearchError = null,
                        )
                    }
                }
                showBanner(
                    if (savedDoc.isSynced) "Lirik tersinkronisasi disimpan offline"
                    else "Lirik disimpan untuk diputar offline",
                )
                val prefs = _uiState.value.preferences
                if (prefs.enableRomanization || prefs.enableTranslationId) {
                    enhanceLyricsDocument(
                        trackId = track.id,
                        document = savedDoc,
                        enableRomanization = prefs.enableRomanization,
                        enableTranslationId = prefs.enableTranslationId,
                        allowNetwork = prefs.networkFeaturesEnabled,
                    )
                }
            } else {
                showBanner("Format lirik tidak valid, silakan pilih hasil lain.")
            }
        }
    }

    fun toggleFavoriteTrack(trackId: String) {
        val current = _uiState.value.preferences.favoriteTrackIds
        val updated = if (trackId in current) current - trackId else current + trackId
        _uiState.update { it.copy(preferences = it.preferences.copy(favoriteTrackIds = updated)) }
        viewModelScope.launch { preferencesStore.setFavoriteTrackIds(updated) }
        showBanner(if (trackId in updated) "Added to favorites" else "Removed from favorites")
    }

    fun setFormatFilter(format: AudioFormatType) {
        _uiState.update { it.copy(selectedFormatFilter = format) }
    }

    fun selectTrack(
        track: TrackItem,
        autoPlay: Boolean = true,
        stayOnCurrentTab: Boolean = false,
        initialPositionMs: Long = 0L,
        persistSnapshot: Boolean = true,
    ) {
        if (autoPlay || persistSnapshot) {
            hasUserInteractedWithPlayback = true
        }
        val blockedBySpeakerGuard = autoPlay &&
            !_uiState.value.preferences.allowSpeakerPlayback &&
            !_uiState.value.signalPath.isExternalOutput

        val effectiveAutoPlay = if (blockedBySpeakerGuard) false else autoPlay
        if (blockedBySpeakerGuard) {
            showBanner("Speaker playback blocked · Connect IEM, BT, or USB DAC")
        }

        val clampedInitial = if (track.durationMs > 0L) {
            initialPositionMs.coerceIn(0L, track.durationMs)
        } else {
            initialPositionMs.coerceAtLeast(0L)
        }

        _uiState.update {
            it.copy(
                currentTrack = track,
                isExternalSessionActive = false,
                externalAppLabel = null,
                durationMs = track.durationMs,
                positionMs = clampedInitial,
                isPlaying = effectiveAutoPlay,
                activeTab = if (stayOnCurrentTab) it.activeTab else null,
            )
        }
        audioEngine.loadAndPlay(track, autoPlay = effectiveAutoPlay, initialPositionMs = clampedInitial)
        loadLyricsFor(track)
        syncMediaNotification(startServiceIfStopped = effectiveAutoPlay)
        if (persistSnapshot) {
            savePlaybackSnapshot()
        }

        if (track.source == TrackSource.LOCAL && track.contentUri != null) {
            viewModelScope.launch {
                val inspected = LocalLibraryRepository.inspectTrackTechnicalSpec(ctx, track)
                _uiState.update { state ->
                    if (state.currentTrack?.id == inspected.id) {
                        state.copy(currentTrack = inspected)
                    } else state
                }
                if (_uiState.value.currentTrack?.id == inspected.id) {
                    if (inspected.albumArtUri != track.albumArtUri) {
                        cachedNotifTrackId = null
                    }
                    syncMediaNotification(startServiceIfStopped = false)
                }
            }
        }
    }

    fun togglePlayPause() {
        hasUserInteractedWithPlayback = true
        if (_uiState.value.isExternalSessionActive) {
            MediaSessionBridge.playPause()
            return
        }
        val currentlyPlaying = audioEngine.isPlaying()
        if (currentlyPlaying) {
            audioEngine.pause()
            val pos = audioEngine.getPositionMs()
            _uiState.update { it.copy(isPlaying = false, positionMs = pos) }
            savePlaybackSnapshot()
            syncMediaNotification(startServiceIfStopped = false)
        } else {
            if (!_uiState.value.preferences.allowSpeakerPlayback &&
                !_uiState.value.signalPath.isExternalOutput
            ) {
                showBanner("Speaker playback blocked · Connect IEM, BT, or USB DAC")
                return
            }
            val current = _uiState.value.currentTrack
            if (current != null) {
                val started = audioEngine.play()
                if (started) {
                    _uiState.update { it.copy(isPlaying = true) }
                    syncMediaNotification(startServiceIfStopped = true)
                } else {
                    _uiState.update { it.copy(isPlaying = false) }
                    syncMediaNotification(startServiceIfStopped = false)
                }
            }
        }
    }

    fun playNext() {
        hasUserInteractedWithPlayback = true
        if (_uiState.value.isExternalSessionActive) {
            MediaSessionBridge.skipNext()
            return
        }
        val state = _uiState.value
        if (state.upNextQueue.isNotEmpty()) {
            val next = state.upNextQueue.first()
            _uiState.update { it.copy(upNextQueue = it.upNextQueue.drop(1)) }
            selectTrack(next, autoPlay = true, stayOnCurrentTab = state.activeTab != null)
            return
        }
        val queue = activeQueue()
        if (queue.isEmpty()) return
        val currentIdx = queue.indexOfFirst { it.id == state.currentTrack?.id }
        val nextTrack = if (state.shuffleEnabled && queue.size > 1) {
            val candidates = queue.filterNot { it.id == state.currentTrack?.id }
            candidates.random()
        } else {
            val nextIdx = if (currentIdx >= 0) (currentIdx + 1) % queue.size else 0
            queue[nextIdx]
        }
        selectTrack(nextTrack, autoPlay = true, stayOnCurrentTab = state.activeTab != null)
    }

    fun playPrevious() {
        hasUserInteractedWithPlayback = true
        if (_uiState.value.isExternalSessionActive) {
            MediaSessionBridge.skipPrevious()
            return
        }
        if (_uiState.value.positionMs > 4_000L) {
            seekTo(0L)
            return
        }
        val state = _uiState.value
        val queue = activeQueue()
        if (queue.isEmpty()) return
        val currentIdx = queue.indexOfFirst { it.id == state.currentTrack?.id }
        val prevIdx = if (currentIdx > 0) currentIdx - 1 else queue.lastIndex
        selectTrack(queue[prevIdx], autoPlay = true, stayOnCurrentTab = state.activeTab != null)
    }

    fun seekTo(positionMs: Long) {
        hasUserInteractedWithPlayback = true
        val clamped = positionMs.coerceIn(0L, _uiState.value.durationMs.coerceAtLeast(1L))
        if (_uiState.value.isExternalSessionActive) {
            MediaSessionBridge.seekTo(clamped)
            _uiState.update { it.copy(positionMs = clamped) }
            return
        }
        audioEngine.seekTo(clamped)
        _uiState.update { it.copy(positionMs = clamped) }
        savePlaybackSnapshot()
        syncMediaNotification(startServiceIfStopped = false)
    }

    fun toggleShuffle() {
        hasUserInteractedWithPlayback = true
        _uiState.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
        savePlaybackSnapshot()
    }

    fun cycleRepeatMode() {
        hasUserInteractedWithPlayback = true
        _uiState.update { state ->
            val next = when (state.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            state.copy(repeatMode = next)
        }
        savePlaybackSnapshot()
    }

    fun savePlaybackSnapshot() {
        val state = _uiState.value
        if (state.isExternalSessionActive) return
        val track = state.currentTrack ?: return
        val pos = if (state.isPlaying) {
            audioEngine.getPositionMs().takeIf { it >= 0L } ?: state.positionMs
        } else {
            state.positionMs
        }
        val snapshot = LastPlaybackState(
            trackId = track.id,
            trackUri = track.contentUri?.toString().orEmpty(),
            positionMs = pos.coerceAtLeast(0L),
            shuffleEnabled = state.shuffleEnabled,
            repeatMode = state.repeatMode,
        )
        savedPlaybackToRestore = snapshot
        viewModelScope.launch {
            preferencesStore.saveLastPlaybackState(snapshot)
        }
    }

    private fun syncMediaNotification(startServiceIfStopped: Boolean = false) {
        val state = _uiState.value
        if (state.isExternalSessionActive) return
        val track = state.currentTrack ?: return
        val isPlaying = state.isPlaying
        val posMs = if (isPlaying) audioEngine.getPositionMs() else state.positionMs
        val durMs = state.durationMs.coerceAtLeast(track.durationMs)
        lastNotifSyncMs = System.currentTimeMillis()

        if (cachedNotifTrackId == track.id && cachedNotifArtwork?.isRecycled != true) {
            PlaybackServiceBridge.update(
                context = ctx,
                track = track,
                isPlaying = isPlaying,
                positionMs = posMs,
                durationMs = durMs,
                artwork = cachedNotifArtwork,
                startServiceIfStopped = startServiceIfStopped,
            )
            return
        }

        val targetId = track.id
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                PlaybackServiceBridge.loadScaledArtwork(ctx, track)
            }
            val latest = _uiState.value
            if (!latest.isExternalSessionActive && latest.currentTrack?.id == targetId) {
                cachedNotifTrackId = targetId
                cachedNotifArtwork = bitmap
                PlaybackServiceBridge.update(
                    context = ctx,
                    track = latest.currentTrack,
                    isPlaying = latest.isPlaying,
                    positionMs = if (latest.isPlaying) audioEngine.getPositionMs() else latest.positionMs,
                    durationMs = latest.durationMs.coerceAtLeast(track.durationMs),
                    artwork = bitmap,
                    startServiceIfStopped = startServiceIfStopped || latest.isPlaying,
                )
            }
        }
    }

    fun toggleSilentDapMode() {
        val nowActive = SilentDapManager.toggleSilentDap(ctx)
        _uiState.update {
            it.copy(
                isDndPolicyGranted = SilentDapManager.isPolicyAccessGranted(ctx),
                isSilentDapActive = nowActive,
            )
        }
    }

    fun openNotificationListenerSettings() {
        MediaSessionBridge.openNotificationListenerSettings(ctx)
    }

    fun openDndPolicySettings() {
        SilentDapManager.openPolicySettings(ctx)
    }

    fun openHomeLauncherPicker() {
        SilentDapManager.openHomeLauncherSettings(ctx)
    }

    fun setThemeMode(mode: DapThemeMode) {
        viewModelScope.launch { preferencesStore.setThemeMode(mode) }
    }

    fun setAlwaysShowLyrics(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setLyricsDisplayBehavior(
                if (enabled) LyricsDisplayBehavior.ALWAYS_SHOW else LyricsDisplayBehavior.NEVER_SHOW,
            )
        }
    }

    fun setLyricsDisplayBehavior(behavior: LyricsDisplayBehavior) {
        _uiState.update {
            it.copy(
                preferences = it.preferences.copy(
                    lyricsDisplayBehavior = behavior,
                    alwaysShowLyrics = behavior == LyricsDisplayBehavior.ALWAYS_SHOW ||
                        behavior == LyricsDisplayBehavior.SHOW_WHEN_AVAILABLE,
                ),
            )
        }
        viewModelScope.launch { preferencesStore.setLyricsDisplayBehavior(behavior) }
    }

    fun setLyricsProviderMode(mode: LyricsProviderSelectionMode) {
        _uiState.update { it.copy(preferences = it.preferences.copy(lyricsProviderMode = mode)) }
        viewModelScope.launch { preferencesStore.setLyricsProviderMode(mode) }
    }

    fun toggleLyricsProvider(provider: LyricsProvider) {
        val current = _uiState.value.preferences.enabledLyricsProviders
        val updated = if (provider in current) {
            if (current.size <= 1) {
                showBanner("Minimal 1 provider lirik harus tetap aktif.")
                return
            }
            current - provider
        } else {
            current + provider
        }
        _uiState.update { it.copy(preferences = it.preferences.copy(enabledLyricsProviders = updated)) }
        viewModelScope.launch { preferencesStore.setEnabledLyricsProviders(updated) }
    }

    fun setManualLyricsProvider(provider: LyricsProvider) {
        _uiState.update { it.copy(preferences = it.preferences.copy(manualLyricsProvider = provider)) }
        viewModelScope.launch { preferencesStore.setManualLyricsProvider(provider) }
        showBanner("Provider manual: ${provider.label}")
    }

    fun setEnableRomanization(enabled: Boolean) {
        _uiState.update { it.copy(preferences = it.preferences.copy(enableRomanization = enabled)) }
        viewModelScope.launch {
            preferencesStore.setEnableRomanization(enabled)
            val state = _uiState.value
            val track = state.currentTrack
            if (track != null) {
                if (enabled && !state.lyrics.isEmpty) {
                    launchLyricsEnhancement(
                        trackId = track.id,
                        document = state.lyrics,
                        enableRomanization = true,
                        enableTranslationId = state.preferences.enableTranslationId,
                        allowNetwork = state.preferences.networkFeaturesEnabled,
                        notifyIfNonCjk = false,
                    )
                } else {
                    loadLyricsFor(track)
                }
            }
        }
    }

    fun toggleRomanizationFromLyrics() {
        val currentState = _uiState.value
        val nextEnabled = !currentState.preferences.enableRomanization
        _uiState.update { it.copy(preferences = it.preferences.copy(enableRomanization = nextEnabled)) }
        viewModelScope.launch {
            preferencesStore.setEnableRomanization(nextEnabled)
            val latest = _uiState.value
            val track = latest.currentTrack
            if (nextEnabled) {
                if (track == null || latest.lyrics.isEmpty) {
                    showBanner("Romaji aktif. Akan otomatis tampil saat lirik CJK/JP/KR tersedia.")
                } else {
                    launchLyricsEnhancement(
                        trackId = track.id,
                        document = latest.lyrics,
                        enableRomanization = true,
                        enableTranslationId = latest.preferences.enableTranslationId,
                        allowNetwork = latest.preferences.networkFeaturesEnabled,
                        notifyIfNonCjk = true,
                    )
                }
            } else {
                enhanceLyricsJob?.cancel()
                enhanceRequestId++
                _uiState.update { it.copy(isEnhancingLyrics = false) }
                if (track != null) {
                    loadLyricsFor(track)
                }
                showBanner("Romaji dinonaktifkan.")
            }
        }
    }

    private fun launchLyricsEnhancement(
        trackId: String,
        document: LyricsDocument,
        enableRomanization: Boolean,
        enableTranslationId: Boolean,
        allowNetwork: Boolean,
        notifyIfNonCjk: Boolean = false,
    ) {
        enhanceLyricsJob?.cancel()
        enhanceLyricsJob = viewModelScope.launch {
            enhanceLyricsDocument(
                trackId = trackId,
                document = document,
                enableRomanization = enableRomanization,
                enableTranslationId = enableTranslationId,
                allowNetwork = allowNetwork,
                notifyIfNonCjk = notifyIfNonCjk,
            )
        }
    }

    private suspend fun enhanceLyricsDocument(
        trackId: String,
        document: LyricsDocument,
        enableRomanization: Boolean,
        enableTranslationId: Boolean,
        allowNetwork: Boolean,
        notifyIfNonCjk: Boolean = false,
    ) {
        if (document.isEmpty) return
        val hasCjk = document.lines.any { LyricsAiEnhancer.containsCjkKanaOrHangul(it.text) }
        val willRunRoman = enableRomanization && hasCjk
        if (!willRunRoman && !enableTranslationId) {
            if (notifyIfNonCjk && enableRomanization && !hasCjk) {
                showBanner(
                    "Tidak ada karakter Jepang, Korea, atau Mandarin pada lirik ini.",
                    durationMs = 3500L,
                    isError = false,
                )
            }
            return
        }
        val reqId = ++enhanceRequestId
        _uiState.update { it.copy(isEnhancingLyrics = true) }
        try {
            when (
                val enhanced = LyricsAiEnhancer.enhanceIfRequested(
                    context = ctx,
                    document = document,
                    enableRomanization = enableRomanization,
                    enableTranslationId = enableTranslationId,
                    allowNetwork = allowNetwork,
                )
            ) {
                is LyricsAiEnhancer.EnhanceOutcome.Enhanced -> {
                    if (reqId == enhanceRequestId &&
                        (lastLoadedLyricsTrackId == trackId || _uiState.value.currentTrack?.id == trackId)
                    ) {
                        _uiState.update { it.copy(lyrics = enhanced.document) }
                    }
                }
                is LyricsAiEnhancer.EnhanceOutcome.Failed -> {
                    if (reqId == enhanceRequestId &&
                        (lastLoadedLyricsTrackId == trackId || _uiState.value.currentTrack?.id == trackId)
                    ) {
                        showBanner(enhanced.message, durationMs = 5500L, isError = true)
                    }
                }
                LyricsAiEnhancer.EnhanceOutcome.Skipped -> Unit
            }
        } finally {
            if (reqId == enhanceRequestId) {
                _uiState.update { it.copy(isEnhancingLyrics = false) }
            }
        }
    }

    fun setEnableTranslationId(enabled: Boolean) {
        _uiState.update { it.copy(preferences = it.preferences.copy(enableTranslationId = enabled)) }
        viewModelScope.launch {
            preferencesStore.setEnableTranslationId(enabled)
            _uiState.value.currentTrack?.let { loadLyricsFor(it) }
        }
    }

    fun saveGeminiApiKey(apiKey: String) {
        val cleaned = apiKey.trim()
        _uiState.update { it.copy(preferences = it.preferences.copy(geminiApiKey = cleaned)) }
        viewModelScope.launch {
            preferencesStore.setGeminiApiKey(cleaned)
            if (cleaned.isNotBlank()) {
                showBanner("Gemini API Key disimpan lokal di perangkat.")
                val prefs = _uiState.value.preferences
                if (prefs.enableRomanization || prefs.enableTranslationId) {
                    _uiState.value.currentTrack?.let { loadLyricsFor(it) }
                }
            } else {
                showBanner("Gemini API Key dihapus.")
            }
        }
    }

    fun setLyricsScale(scale: Float) {
        viewModelScope.launch { preferencesStore.setLyricsScale(scale) }
    }

    fun adjustLyricsOffset(deltaMs: Long) {
        val next = (_uiState.value.preferences.lyricsOffsetMs + deltaMs).coerceIn(-10_000L, 10_000L)
        _uiState.update { it.copy(preferences = it.preferences.copy(lyricsOffsetMs = next)) }
        viewModelScope.launch { preferencesStore.setLyricsOffsetMs(next) }
    }

    fun resetLyricsOffset() {
        _uiState.update { it.copy(preferences = it.preferences.copy(lyricsOffsetMs = 0L)) }
        viewModelScope.launch { preferencesStore.setLyricsOffsetMs(0L) }
    }

    fun setLockScreenBlur(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setLockScreenBlur(enabled) }
    }

    fun setUsbDirectPreferred(enabled: Boolean) {
        signalMonitor.setBitPerfectPreferred(enabled || _uiState.value.preferences.bitPerfectModeEnabled)
        viewModelScope.launch { preferencesStore.setUsbDirectPreferred(enabled) }
    }

    fun setBitPerfectModeEnabled(enabled: Boolean) {
        val prefs = _uiState.value.preferences
        val bypassEq = enabled || prefs.directOutputEnabled
        audioEngine.setDirectOutputBypass(bypassEq)
        viewModelScope.launch { preferencesStore.setBitPerfectModeEnabled(enabled) }

        if (enabled) {
            enforceSafetyVolumeGuard(reason = "Bit-Perfect Mode enabled")
        } else {
            audioEngine.setSafetyCapMultiplier(1.0f)
            _uiState.update { it.copy(isSafeVolumeActive = false) }
            signalMonitor.updateAudioEngineFlags(
                directOutput = prefs.directOutputEnabled,
                internalResampling = prefs.internalResamplingEnabled,
                replayGain = prefs.replayGainMode,
                bitPerfect = false,
                safeVolActive = false,
            )
            showBanner("Bit-Perfect Mode off")
        }
    }

    fun setBitPerfectMaxSafeVolumePercent(percent: Int) {
        val clamped = percent.coerceIn(10, 100)
        viewModelScope.launch { preferencesStore.setBitPerfectMaxSafeVolumePercent(clamped) }
        if (_uiState.value.isSafeVolumeActive || _uiState.value.preferences.bitPerfectModeEnabled) {
            val fraction = clamped / 100f
            audioEngine.setSafetyCapMultiplier(fraction)
        }
    }

    fun setSoftRampInEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setSoftRampInEnabled(enabled) }
    }

    fun dismissSafeVolumeWarning() {
        _uiState.update { it.copy(safeVolumeWarningMessage = null) }
    }

    private fun enforceSafetyVolumeGuard(reason: String) {
        val prefs = _uiState.value.preferences
        val safePercent = prefs.bitPerfectMaxSafeVolumePercent.coerceIn(10, 100)
        val audioManager = ctx.getSystemService(android.media.AudioManager::class.java)
        var cappedSystemVol = false
        if (audioManager != null) {
            val maxVol = audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val currentVol = audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
            val safeSysVol = kotlin.math.floor((safePercent / 100f) * maxVol).toInt().coerceAtLeast(1)
            if (currentVol > safeSysVol) {
                audioManager.setStreamVolume(
                    android.media.AudioManager.STREAM_MUSIC,
                    safeSysVol,
                    android.media.AudioManager.FLAG_SHOW_UI,
                )
                cappedSystemVol = true
            }
        }
        // Always enforce software headroom safety ceiling & reset fine volume step cache
        fineVolumeStepIndex = -1
        audioEngine.setSafetyCapMultiplier((safePercent / 100f).coerceIn(0.10f, 1.0f))
        if (prefs.softRampInEnabled) {
            audioEngine.armSoftRampIn()
        }
        _uiState.update {
            it.copy(
                isSafeVolumeActive = true,
                safeVolumeWarningMessage = "$reason. Volume automatically capped to $safePercent%" +
                    (if (cappedSystemVol) " (hardware + software)" else " (safe limit)") +
                    (if (prefs.softRampInEnabled) " with Soft Ramp-In active." else " to protect your hearing."),
            )
        }
        signalMonitor.updateAudioEngineFlags(
            directOutput = prefs.directOutputEnabled || prefs.bitPerfectModeEnabled,
            internalResampling = prefs.internalResamplingEnabled,
            replayGain = prefs.replayGainMode,
            bitPerfect = prefs.bitPerfectModeEnabled || reason.startsWith("Bit-Perfect"),
            safeVolActive = true,
        )
        showBanner("SAFE VOL ACTIVE · Capped to $safePercent%")
    }

    fun setAllowSpeakerPlayback(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setAllowSpeakerPlayback(enabled) }
        if (!enabled && !_uiState.value.signalPath.isExternalOutput && _uiState.value.isPlaying) {
            if (_uiState.value.isExternalSessionActive) {
                MediaSessionBridge.playPause()
            } else {
                audioEngine.pause()
                _uiState.update { it.copy(isPlaying = false) }
                savePlaybackSnapshot()
                syncMediaNotification(startServiceIfStopped = false)
            }
            showBanner("Paused · Speaker playback disabled")
        }
    }

    fun setDirectOutputEnabled(enabled: Boolean) {
        val prefs = _uiState.value.preferences
        audioEngine.setDirectOutputBypass(enabled || prefs.bitPerfectModeEnabled)
        signalMonitor.updateAudioEngineFlags(
            directOutput = enabled,
            internalResampling = prefs.internalResamplingEnabled,
            replayGain = prefs.replayGainMode,
            bitPerfect = prefs.bitPerfectModeEnabled,
            safeVolActive = _uiState.value.isSafeVolumeActive,
        )
        viewModelScope.launch { preferencesStore.setDirectOutputEnabled(enabled) }
        if (enabled) showBanner("Direct Output enabled · EQ bypassed")
    }

    fun setInternalResamplingEnabled(enabled: Boolean) {
        val prefs = _uiState.value.preferences
        signalMonitor.updateAudioEngineFlags(
            directOutput = prefs.directOutputEnabled,
            internalResampling = enabled,
            replayGain = prefs.replayGainMode,
            bitPerfect = prefs.bitPerfectModeEnabled,
            safeVolActive = _uiState.value.isSafeVolumeActive,
        )
        viewModelScope.launch { preferencesStore.setInternalResamplingEnabled(enabled) }
    }

    fun setReplayGainMode(mode: ReplayGainMode) {
        val prefs = _uiState.value.preferences
        audioEngine.setReplayGainMode(mode)
        signalMonitor.updateAudioEngineFlags(
            directOutput = prefs.directOutputEnabled,
            internalResampling = prefs.internalResamplingEnabled,
            replayGain = mode,
            bitPerfect = prefs.bitPerfectModeEnabled,
            safeVolActive = _uiState.value.isSafeVolumeActive,
        )
        viewModelScope.launch { preferencesStore.setReplayGainMode(mode) }
    }

    private var fineVolumeStepIndex: Int = -1

    fun setVolumeSteps(steps: Int) {
        fineVolumeStepIndex = -1
        viewModelScope.launch { preferencesStore.setVolumeSteps(steps) }
        showBanner("Volume steps set to $steps")
    }

    fun adjustFineVolume(direction: Int) {
        val steps = _uiState.value.preferences.volumeSteps.coerceIn(15, 100)
        val audioManager = ctx.getSystemService(android.media.AudioManager::class.java) ?: return
        val maxSys = audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curSys = audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)

        if (fineVolumeStepIndex < 0) {
            fineVolumeStepIndex = ((curSys.toFloat() / maxSys.toFloat()) * steps).toInt().coerceIn(0, steps)
        }
        fineVolumeStepIndex = (fineVolumeStepIndex + direction).coerceIn(0, steps)
        val fraction = fineVolumeStepIndex.toFloat() / steps.toFloat()
        val targetSys = kotlin.math.ceil(fraction * maxSys).toInt().coerceIn(0, maxSys)
        audioManager.setStreamVolume(
            android.media.AudioManager.STREAM_MUSIC,
            targetSys,
            android.media.AudioManager.FLAG_SHOW_UI,
        )
        val subStepTrim = if (targetSys > 0) {
            val sysFrac = targetSys.toFloat() / maxSys.toFloat()
            (fraction / sysFrac).coerceIn(0.1f, 1.0f)
        } else 0f
        audioEngine.setFineTrimVolume(subStepTrim)
    }

    fun setScreenOffVolumeBehavior(behavior: ScreenOffVolumeBehavior) {
        viewModelScope.launch { preferencesStore.setScreenOffVolumeBehavior(behavior) }
    }

    fun openAndroidSoundSettings() {
        SilentDapManager.openAndroidSoundSettings(ctx)
    }

    fun openSystemAudioEffects() {
        SilentDapManager.openSystemAudioEffectsPanel(ctx, audioEngine.getAudioSessionId())
    }

    fun setFullScreenImmersive(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setFullScreenImmersive(enabled) }
    }

    fun setLockScreenModeEnabled(enabled: Boolean) {
        if (!enabled) {
            _uiState.update { it.copy(isLockScreenVisible = false) }
        }
        viewModelScope.launch { preferencesStore.setLockScreenModeEnabled(enabled) }
    }

    fun setTrackClickBehavior(behavior: TrackClickBehavior) {
        viewModelScope.launch { preferencesStore.setTrackClickBehavior(behavior) }
    }

    fun setQueueEndBehavior(behavior: QueueEndBehavior) {
        val syncedRepeat = when (behavior) {
            QueueEndBehavior.STOP -> RepeatMode.OFF
            QueueEndBehavior.REPEAT_LIST -> RepeatMode.ALL
        }
        lastObservedQueueEndBehavior = behavior
        _uiState.update { it.copy(repeatMode = syncedRepeat) }
        savePlaybackSnapshot()
        viewModelScope.launch { preferencesStore.setQueueEndBehavior(behavior) }
    }

    fun addSafWhitelistFolder(uri: Uri) {
        runCatching {
            ctx.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        val uriStr = uri.toString()
        val updated = _uiState.value.preferences.whitelistFolderUris + uriStr
        _uiState.update { it.copy(preferences = it.preferences.copy(whitelistFolderUris = updated)) }
        viewModelScope.launch {
            preferencesStore.setWhitelistFolderUris(updated)
            val name = LocalLibraryRepository.resolveSafFolderDisplayName(uriStr)
            showBanner("Added folder \"$name\"")
            scanLibrary(forceRescan = true)
        }
    }

    fun removeSafWhitelistFolder(uriStr: String) {
        runCatching {
            ctx.contentResolver.releasePersistableUriPermission(
                Uri.parse(uriStr),
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        val updated = _uiState.value.preferences.whitelistFolderUris - uriStr
        _uiState.update { state ->
            state.copy(
                preferences = state.preferences.copy(whitelistFolderUris = updated),
                safTracks = state.safTracks.filterNot { it.sourceFolderKey == uriStr },
            )
        }
        viewModelScope.launch {
            preferencesStore.setWhitelistFolderUris(updated)
            val snapshot = _uiState.value
            LocalLibraryRepository.saveLibraryCache(ctx, snapshot.libraryTracks, snapshot.safTracks)
            val name = LocalLibraryRepository.resolveSafFolderDisplayName(uriStr)
            showBanner("Removed folder \"$name\"")
        }
    }

    fun toggleWhitelistFolderPath(folderPath: String) {
        val current = _uiState.value.preferences.whitelistFolderPaths
        val updated = if (folderPath in current) current - folderPath else current + folderPath
        _uiState.update { it.copy(preferences = it.preferences.copy(whitelistFolderPaths = updated)) }
        viewModelScope.launch { preferencesStore.setWhitelistFolderPaths(updated) }
        val folderName = File(folderPath).name.ifBlank { folderPath }
        showBanner(if (folderPath in updated) "Whitelisted \"$folderName\"" else "Removed \"$folderName\"")
    }

    fun clearWhitelistFolders() {
        val oldUris = _uiState.value.preferences.whitelistFolderUris
        oldUris.forEach { uriStr ->
            runCatching {
                ctx.contentResolver.releasePersistableUriPermission(
                    Uri.parse(uriStr),
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
        lastScannedSafUris = emptySet()
        _uiState.update {
            it.copy(
                preferences = it.preferences.copy(
                    whitelistFolderUris = emptySet(),
                    whitelistFolderPaths = emptySet(),
                ),
                safTracks = emptyList(),
            )
        }
        viewModelScope.launch {
            preferencesStore.setWhitelistFolderUris(emptySet())
            preferencesStore.setWhitelistFolderPaths(emptySet())
            showBanner("Showing all standard audio folders")
        }
    }

    fun toggleLibraryFolderExcluded(folderPath: String) {
        toggleWhitelistFolderPath(folderPath)
    }

    fun setNetworkFeaturesEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setNetworkFeaturesEnabled(enabled) }
        showBanner(if (enabled) "Network features enabled" else "Offline mode active")
        if (enabled && _uiState.value.preferences.autoFetchLyricsOnline &&
            _uiState.value.isExternalSessionActive &&
            _uiState.value.lyrics.isEmpty
        ) {
            _uiState.value.currentTrack?.let { loadLyricsFor(it) }
        }
    }

    fun setAutoFetchLyricsOnline(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setAutoFetchLyricsOnline(enabled) }
        if (enabled) {
            if (_uiState.value.preferences.networkFeaturesEnabled) {
                if (_uiState.value.isExternalSessionActive && _uiState.value.lyrics.isEmpty) {
                    _uiState.value.currentTrack?.let { loadLyricsFor(it) }
                }
                showBanner("Auto-fetch lyrics online enabled")
            } else {
                showBanner("Enable Network features to fetch online lyrics")
            }
        } else {
            showBanner("Auto-fetch lyrics online off")
        }
    }

    fun openAndroidMainSettings() {
        SilentDapManager.openAndroidMainSettings(ctx)
    }

    fun updateEqBand(index: Int, levelDb: Float) {
        audioEngine.setEqBand(index, levelDb)
        val bands = audioEngine.getEqBands()
        _uiState.update { it.copy(eqBands = bands) }
        viewModelScope.launch {
            preferencesStore.setEqBands(bands.map { it.levelDb })
        }
    }

    fun resetEq() {
        val flat = listOf(0f, 0f, 0f, 0f, 0f)
        audioEngine.applyAllBands(flat)
        _uiState.update { it.copy(eqBands = audioEngine.getEqBands()) }
        viewModelScope.launch { preferencesStore.setEqBands(flat) }
    }

    private fun showBanner(
        message: String,
        durationMs: Long = 2500L,
        isError: Boolean = false,
    ) {
        bannerClearJob?.cancel()
        _uiState.update {
            it.copy(
                statusBannerMessage = message,
                statusBannerIsError = isError,
                statusBannerSeq = it.statusBannerSeq + 1L,
            )
        }
        bannerClearJob = viewModelScope.launch {
            delay(durationMs)
            _uiState.update { it.copy(statusBannerMessage = null, statusBannerIsError = false) }
        }
    }

    private fun onTrackCompleted() {
        when (_uiState.value.repeatMode) {
            RepeatMode.ONE -> {
                _uiState.value.currentTrack?.let {
                    selectTrack(it, autoPlay = true, stayOnCurrentTab = _uiState.value.activeTab != null)
                }
            }
            RepeatMode.ALL -> playNext()
            RepeatMode.OFF -> {
                val queue = activeQueue()
                val idx = queue.indexOfFirst { it.id == _uiState.value.currentTrack?.id }
                if (_uiState.value.upNextQueue.isNotEmpty() || idx in 0 until queue.lastIndex) {
                    playNext()
                } else {
                    _uiState.update { it.copy(isPlaying = false, positionMs = 0L) }
                }
            }
        }
    }

    private fun activeQueue(): List<TrackItem> =
        _uiState.value.displayedLibrary.ifEmpty { _uiState.value.allAvailableTracks }

    private fun loadLyricsFor(track: TrackItem) {
        lastLoadedLyricsTrackId = track.id
        viewModelScope.launch {
            val customUriStr = _uiState.value.customLrcUris[track.id]
            // 1) Explicit user-picked local .lrc file URI
            var doc = if (!customUriStr.isNullOrBlank()) {
                EmbeddedLyricsExtractor.loadFromLrcUri(ctx, Uri.parse(customUriStr))
            } else {
                LyricsDocument.Empty
            }

            // 2) User-selected lyrics saved via In-App Lyrics Search (always works offline)
            if (doc.isEmpty) {
                doc = OnlineLyricsClient.loadSavedManualLyrics(
                    context = ctx,
                    trackId = track.id,
                    title = track.title,
                    artist = track.artist,
                )
            }

            // 3) Embedded tags or sidecar .lrc next to local audio file
            if (doc.isEmpty) {
                doc = EmbeddedLyricsExtractor.loadLyricsForTrack(
                    context = ctx,
                    filePath = track.filePath,
                    contentUri = track.contentUri,
                    embeddedLrcFallback = track.embeddedLrc,
                )
            }

            // 4) If playing from an external app and no local .lrc was attached, check matching local track
            if (doc.isEmpty && track.source == TrackSource.SESSION) {
                val matchingLocal = _uiState.value.libraryTracks.firstOrNull { local ->
                    local.title.equals(track.title, ignoreCase = true) &&
                        local.artist.equals(track.artist, ignoreCase = true)
                }
                if (matchingLocal != null) {
                    val localDoc = EmbeddedLyricsExtractor.loadLyricsForTrack(
                        context = ctx,
                        filePath = matchingLocal.filePath,
                        contentUri = matchingLocal.contentUri,
                        embeddedLrcFallback = matchingLocal.embeddedLrc,
                    )
                    if (!localDoc.isEmpty) doc = localDoc
                }
            }

            // 5) Check previously cached auto-fetched lyrics (works offline even with Network off)
            if (doc.isEmpty) {
                doc = OnlineLyricsClient.loadCachedAutoLyrics(
                    context = ctx,
                    title = track.title,
                    artist = track.artist,
                    durationMs = track.durationMs,
                )
            }

            // 6) Multi-provider online auto-fallback (LRCLIB -> Netease -> KuGou) for local & streaming tracks
            val prefs = _uiState.value.preferences
            if (doc.isEmpty &&
                prefs.autoFetchLyricsOnline &&
                prefs.networkFeaturesEnabled
            ) {
                doc = OnlineLyricsClient.fetchLyrics(
                    context = ctx,
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    durationMs = track.durationMs,
                    providerMode = prefs.lyricsProviderMode,
                    enabledProviders = prefs.enabledLyricsProviders,
                    manualProvider = prefs.manualLyricsProvider,
                )
            }

            if (lastLoadedLyricsTrackId == track.id) {
                _uiState.update { it.copy(lyrics = doc) }
            }

            // 7) Optional Gemini romanization / Indonesian translation via Firebase AI Logic (no API key needed)
            if (!doc.isEmpty && (prefs.enableRomanization || prefs.enableTranslationId)) {
                enhanceLyricsDocument(
                    trackId = track.id,
                    document = doc,
                    enableRomanization = prefs.enableRomanization,
                    enableTranslationId = prefs.enableTranslationId,
                    allowNetwork = prefs.networkFeaturesEnabled,
                )
            }
        }
    }

    private fun observeSystemStatus() {
        viewModelScope.launch {
            SystemStatusMonitor.observe(ctx).collect { status ->
                _uiState.update { it.copy(systemStatus = status) }
            }
        }
    }

    private fun observePreferences() {
        viewModelScope.launch {
            preferencesStore.preferences.collect { prefs ->
                signalMonitor.updateAudioEngineFlags(
                    directOutput = prefs.directOutputEnabled,
                    internalResampling = prefs.internalResamplingEnabled,
                    replayGain = prefs.replayGainMode,
                    bitPerfect = prefs.bitPerfectModeEnabled,
                    safeVolActive = _uiState.value.isSafeVolumeActive || prefs.bitPerfectModeEnabled,
                )
                audioEngine.setDirectOutputBypass(prefs.directOutputEnabled || prefs.bitPerfectModeEnabled)
                audioEngine.setReplayGainMode(prefs.replayGainMode)
                if (prefs.bitPerfectModeEnabled) {
                    audioEngine.setSafetyCapMultiplier(prefs.bitPerfectMaxSafeVolumePercent / 100f)
                }
                audioEngine.applyAllBands(prefs.eqBandsDb)
                val queueBehaviorChanged = lastObservedQueueEndBehavior != null &&
                    lastObservedQueueEndBehavior != prefs.queueEndBehavior
                lastObservedQueueEndBehavior = prefs.queueEndBehavior
                _uiState.update {
                    val syncedRepeat = if (queueBehaviorChanged) {
                        when {
                            it.repeatMode == RepeatMode.ONE -> RepeatMode.ONE
                            prefs.queueEndBehavior == QueueEndBehavior.STOP -> RepeatMode.OFF
                            else -> RepeatMode.ALL
                        }
                    } else {
                        it.repeatMode
                    }
                    it.copy(
                        preferences = prefs,
                        repeatMode = syncedRepeat,
                        isSafeVolumeActive = it.isSafeVolumeActive || prefs.bitPerfectModeEnabled,
                        eqBands = audioEngine.getEqBands(),
                    )
                }
                if (!hasInitializedSafUris) {
                    hasInitializedSafUris = true
                    lastScannedSafUris = prefs.whitelistFolderUris
                } else if (prefs.whitelistFolderUris != lastScannedSafUris && prefs.whitelistFolderUris.isNotEmpty()) {
                    scanLibrary(forceRescan = true)
                }
                val latestState = _uiState.value
                val activeTrack = latestState.currentTrack
                if (activeTrack != null &&
                    !latestState.lyrics.isEmpty &&
                    !latestState.isEnhancingLyrics &&
                    (prefs.enableRomanization || prefs.enableTranslationId) &&
                    latestState.lyrics.lines.none { !it.secondaryText.isNullOrBlank() } &&
                    latestState.lyrics.lines.any { LyricsAiEnhancer.containsCjkKanaOrHangul(it.text) }
                ) {
                    launchLyricsEnhancement(
                        trackId = activeTrack.id,
                        document = latestState.lyrics,
                        enableRomanization = prefs.enableRomanization,
                        enableTranslationId = prefs.enableTranslationId,
                        allowNetwork = prefs.networkFeaturesEnabled,
                        notifyIfNonCjk = false,
                    )
                }
            }
        }
    }

    private fun observePlaylists() {
        viewModelScope.launch {
            preferencesStore.playlists.collect { list ->
                _uiState.update { it.copy(playlists = list) }
            }
        }
    }

    private fun observeCustomLrcUris() {
        viewModelScope.launch {
            preferencesStore.customLrcUris.collect { map ->
                _uiState.update { it.copy(customLrcUris = map) }
            }
        }
    }

    private fun observeSignalPath() {
        viewModelScope.launch {
            signalMonitor.signalPath.collect { info ->
                val justPluggedUsbDac = info.isUsbDac && !wasUsbDacConnected
                wasUsbDacConnected = info.isUsbDac

                _uiState.update { it.copy(signalPath = info) }

                // Safety Volume Guard: automatically cap volume whenever a new USB DAC is plugged in!
                if (justPluggedUsbDac) {
                    enforceSafetyVolumeGuard(reason = "USB DAC connected (${info.activeDeviceLabel})")
                }

                // Automatically pause if user unplugs headphones/DAC while Allow Speaker Playback is OFF
                val state = _uiState.value
                if (!state.preferences.allowSpeakerPlayback &&
                    !info.isExternalOutput &&
                    state.isPlaying
                ) {
                    if (state.isExternalSessionActive) {
                        MediaSessionBridge.playPause()
                    } else {
                        audioEngine.pause()
                        _uiState.update { it.copy(isPlaying = false) }
                        savePlaybackSnapshot()
                        syncMediaNotification(startServiceIfStopped = false)
                    }
                    showBanner("Paused · External audio output disconnected")
                }
            }
        }
    }

    fun disconnectExternalSession() {
        MediaSessionBridge.disconnect()
        _uiState.update {
            it.copy(
                isExternalBridgeDisconnected = true,
                isExternalSessionActive = false,
                externalAppLabel = null,
                isPlaying = false,
            )
        }
        restoreLastLocalTrackPaused(announce = "Switched back to local player")
    }

    fun reconnectExternalSession() {
        MediaSessionBridge.reconnect(ctx)
        _uiState.update { it.copy(isExternalBridgeDisconnected = false) }
        showBanner("Media bridge reconnected")
    }

    private fun restoreLastLocalTrackPaused(announce: String? = null) {
        viewModelScope.launch {
            val saved = savedPlaybackToRestore ?: preferencesStore.lastPlaybackState.first()
            val candidates = _uiState.value.allAvailableTracks
            val matched = if (saved.trackId.isNotBlank() || saved.trackUri.isNotBlank()) {
                candidates.firstOrNull { it.id == saved.trackId }
                    ?: saved.trackUri.takeIf { it.isNotBlank() }?.let { uriStr ->
                        candidates.firstOrNull { it.contentUri?.toString() == uriStr }
                    }
            } else {
                null
            }
            val target = matched ?: candidates.firstOrNull() ?: _uiState.value.demoTracks.firstOrNull()
            val restorePosMs = if (matched != null) saved.positionMs else 0L

            if (target != null) {
                selectTrack(
                    track = target,
                    autoPlay = false,
                    stayOnCurrentTab = true,
                    initialPositionMs = restorePosMs,
                    persistSnapshot = false,
                )
                // Re-promote ToneDesk's own MediaSession so Android treats local player as primary again
                syncMediaNotification(startServiceIfStopped = true)
            } else {
                _uiState.update {
                    it.copy(
                        isExternalSessionActive = false,
                        externalAppLabel = null,
                        currentTrack = null,
                        durationMs = 0L,
                        positionMs = 0L,
                        isPlaying = false,
                    )
                }
            }
            if (!announce.isNullOrBlank()) {
                showBanner(announce)
            }
        }
    }

    private fun observeExternalSession() {
        viewModelScope.launch {
            MediaSessionBridge.isPermissionGranted.collect { granted ->
                _uiState.update { it.copy(isMediaListenerGranted = granted) }
            }
        }
        viewModelScope.launch {
            MediaSessionBridge.isManuallyDisconnected.collect { disconnected ->
                _uiState.update { it.copy(isExternalBridgeDisconnected = disconnected) }
            }
        }
        viewModelScope.launch {
            MediaSessionBridge.sessionState.collect { ext ->
                if (ext.isActive && ext.title.isNotBlank()) {
                    if (!_uiState.value.isExternalSessionActive) {
                        // Preserve exact local track & position before external app takes over
                        savePlaybackSnapshot()
                    }
                    if (ext.isPlaying && audioEngine.isPlaying()) {
                        audioEngine.pause()
                    }
                    val streamTrack = TrackItem(
                        id = "ext_${ext.packageName}_${ext.title.hashCode()}",
                        title = ext.title,
                        artist = ext.artist.ifBlank { ext.appLabel ?: "External Player" },
                        album = ext.album,
                        durationMs = ext.durationMs,
                        format = AudioFormatType.STREAM,
                        source = TrackSource.SESSION,
                        albumArtUri = ext.artworkUri,
                        artworkBitmap = ext.artwork,
                        packageName = ext.packageName,
                    )
                    val trackChanged = lastLoadedLyricsTrackId != streamTrack.id
                    _uiState.update { state ->
                        state.copy(
                            isExternalSessionActive = true,
                            externalAppLabel = ext.appLabel,
                            currentTrack = streamTrack,
                            isPlaying = ext.isPlaying,
                            durationMs = ext.durationMs,
                            positionMs = MediaSessionBridge.getCurrentPositionMs(),
                            lyrics = if (trackChanged) LyricsDocument.Empty else state.lyrics,
                        )
                    }
                    if (trackChanged) {
                        loadLyricsFor(streamTrack)
                    }
                } else if (_uiState.value.isExternalSessionActive) {
                    _uiState.update {
                        it.copy(
                            isExternalSessionActive = false,
                            externalAppLabel = null,
                            isPlaying = false,
                        )
                    }
                    restoreLastLocalTrackPaused()
                }
            }
        }
    }

    private fun startPlaybackPositionTicker() {
        viewModelScope.launch {
            while (isActive) {
                val state = _uiState.value
                val now = System.currentTimeMillis()
                if (!state.isExternalSessionActive && state.isPlaying) {
                    val pos = audioEngine.getPositionMs()
                    if (pos != state.positionMs) {
                        _uiState.update { it.copy(positionMs = pos) }
                    }
                    if (now - lastNotifSyncMs >= 1000L) {
                        syncMediaNotification(startServiceIfStopped = false)
                    }
                    if (now - lastSnapshotSaveMs >= 3000L) {
                        lastSnapshotSaveMs = now
                        savePlaybackSnapshot()
                    }
                } else if (state.isExternalSessionActive && state.isPlaying) {
                    val livePos = MediaSessionBridge.getCurrentPositionMs()
                    if (livePos != state.positionMs) {
                        _uiState.update { it.copy(positionMs = livePos) }
                    }
                }
                LockScreenController.syncModeAndPlayback(
                    context = ctx,
                    lockScreenModeEnabled = state.preferences.lockScreenModeEnabled,
                    isAudioActive = state.isPlaying,
                )
                delay(if (state.isFullLyricsVisible && state.isPlaying) 40L else 100L)
            }
        }
    }

    fun applyCloudProfilePreferences(
        favoriteIds: Set<String>,
        lyricsDisplayBehavior: LyricsDisplayBehavior,
        lyricsProviderMode: LyricsProviderSelectionMode,
        manualLyricsProvider: LyricsProvider,
        enableRomanization: Boolean,
        enableTranslationId: Boolean,
        lyricsOffsetMs: Long,
    ) {
        val current = _uiState.value.preferences
        val mergedFavorites = current.favoriteTrackIds + favoriteIds
        val updated = current.copy(
            favoriteTrackIds = mergedFavorites,
            lyricsDisplayBehavior = lyricsDisplayBehavior,
            lyricsProviderMode = lyricsProviderMode,
            manualLyricsProvider = manualLyricsProvider,
            enableRomanization = enableRomanization,
            enableTranslationId = enableTranslationId,
            lyricsOffsetMs = lyricsOffsetMs.coerceIn(-10_000L, 10_000L),
        )
        if (updated == current) return
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch {
            preferencesStore.setFavoriteTrackIds(mergedFavorites)
            preferencesStore.setLyricsDisplayBehavior(lyricsDisplayBehavior)
            preferencesStore.setLyricsProviderMode(lyricsProviderMode)
            preferencesStore.setManualLyricsProvider(manualLyricsProvider)
            preferencesStore.setEnableRomanization(enableRomanization)
            preferencesStore.setEnableTranslationId(enableTranslationId)
            preferencesStore.setLyricsOffsetMs(lyricsOffsetMs.coerceIn(-10_000L, 10_000L))
        }
    }

    fun applyCloudPlaylists(cloudPlaylists: List<PlaylistItem>) {
        if (cloudPlaylists.isEmpty()) return
        val localById = _uiState.value.playlists.associateBy { it.id }.toMutableMap()
        var changed = false
        cloudPlaylists.forEach { remote ->
            val existing = localById[remote.id]
            if (existing == null || existing.name != remote.name || existing.trackIds != remote.trackIds) {
                localById[remote.id] = remote
                changed = true
            }
        }
        if (changed) {
            val merged = localById.values.sortedBy { it.name.lowercase() }
            _uiState.update { it.copy(playlists = merged) }
            viewModelScope.launch { preferencesStore.savePlaylists(merged) }
        }
    }

    override fun onCleared() {
        PlaybackServiceBridge.onPlay = null
        PlaybackServiceBridge.onPause = null
        PlaybackServiceBridge.onTogglePlayPause = null
        PlaybackServiceBridge.onNext = null
        PlaybackServiceBridge.onPrevious = null
        PlaybackServiceBridge.onSeekTo = null
        signalMonitor.stop()
        audioEngine.release()
        super.onCleared()
    }
}
