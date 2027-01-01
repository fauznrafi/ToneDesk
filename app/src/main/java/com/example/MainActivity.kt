package com.example

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.firebase.ToneDeskCloudRepository
import com.example.media.LocalLibraryRepository
import com.example.model.DapTab
import com.example.model.PlaylistItem
import com.example.model.TrackClickBehavior
import com.example.system.LockScreenController
import com.example.system.configureAppCheck
import com.example.ui.components.DapBottomDock
import com.example.ui.components.DapStatusBar
import com.example.ui.components.LibraryFoldersDialog
import com.example.ui.components.MiniPlayerBar
import com.example.ui.screens.CloudAccountCard
import com.example.ui.screens.CloudSignInCard
import com.example.ui.screens.FullLyricsScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.LockScreenOverlay
import com.example.ui.screens.MainPlayerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SignalPathScreen
import com.example.ui.screens.SoundScreen
import com.example.ui.screens.StreamScreen
import com.example.ui.screens.onGoogleSignInClicked
import com.example.ui.screens.signOutWithCredentialManager
import com.example.ui.theme.ToneDeskTheme
import com.example.viewmodel.CloudStreamState
import com.example.viewmodel.ToneDeskCloudSyncViewModel
import com.example.viewmodel.ToneDeskViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {

    private val viewModel: ToneDeskViewModel by viewModels()
    private var screenReceiver: BroadcastReceiver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }

        screenReceiver = LockScreenController.registerScreenStateReceiver(this)
        handleLockScreenIntent(intent)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            val lockScreenShowing = state.isLockScreenVisible && state.preferences.lockScreenModeEnabled
            LaunchedEffect(state.preferences.fullScreenImmersive, lockScreenShowing) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                when {
                    state.preferences.fullScreenImmersive -> {
                        controller.hide(WindowInsetsCompat.Type.systemBars())
                    }
                    lockScreenShowing -> {
                        controller.hide(WindowInsetsCompat.Type.statusBars())
                        controller.show(WindowInsetsCompat.Type.navigationBars())
                    }
                    else -> {
                        controller.show(WindowInsetsCompat.Type.systemBars())
                    }
                }
            }

            LaunchedEffect(state.preferences.lockScreenModeEnabled) {
                val enabled = state.preferences.lockScreenModeEnabled
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    setShowWhenLocked(enabled)
                } else {
                    @Suppress("DEPRECATION")
                    if (enabled) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
                    }
                }
            }

            val audioPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
            ) { granted ->
                viewModel.refreshPermissionsAndState()
                if (granted) viewModel.scanLibrary()
            }

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
            ) { /* User decision respected; media controls show once granted */ }

            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val granted = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }

            val openAudioFileLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
            ) { uri ->
                uri?.let { viewModel.importAudioFile(it) }
            }

            val attachLrcLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
            ) { uri ->
                uri?.let { viewModel.attachLrcFile(it) }
            }

            val openFolderTreeLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree(),
            ) { uri ->
                uri?.let { viewModel.addSafWhitelistFolder(it) }
            }

            var showLibraryFoldersDialog by remember { mutableStateOf(false) }

            val auth = remember { Firebase.auth }
            var currentUser by remember { mutableStateOf(auth.currentUser) }
            DisposableEffect(auth) {
                val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                    currentUser = firebaseAuth.currentUser
                }
                auth.addAuthStateListener(listener)
                onDispose { auth.removeAuthStateListener(listener) }
            }

            ToneDeskTheme(mode = state.preferences.themeMode) {
                val credentialManager = remember(this@MainActivity) {
                    CredentialManager.create(this@MainActivity)
                }
                val authScope = rememberCoroutineScope()
                var isSigningIn by remember { mutableStateOf(false) }
                var signInError by remember { mutableStateOf<String?>(null) }

                val activeUser = currentUser
                if (activeUser == null) {
                    ToneDeskRoot(
                        state = state,
                        viewModel = viewModel,
                        onRequestAudioPermission = {
                            audioPermissionLauncher.launch(LocalLibraryRepository.requiredAudioPermission())
                        },
                        onPickAudioFile = {
                            openAudioFileLauncher.launch(arrayOf("audio/*"))
                        },
                        onAttachLrcFile = {
                            attachLrcLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
                        },
                        onOpenLibraryFolders = { showLibraryFoldersDialog = true },
                        onDismissLockScreen = {
                            LockScreenController.dismissKeyguardAndRun(
                                activity = this@MainActivity,
                                onUnlocked = { viewModel.dismissLockScreen() },
                            )
                        },
                        onLaunchExternalApp = { packageName ->
                            LockScreenController.dismissKeyguardAndRun(
                                activity = this@MainActivity,
                                onUnlocked = { viewModel.launchExternalApp(packageName) },
                            )
                        },
                        onDeletePlaylistSynced = viewModel::deletePlaylist,
                        onApplySearchedLyricSynced = viewModel::applySearchedLyric,
                        cloudAccountCard = {
                            CloudSignInCard(
                                isLoading = isSigningIn,
                                errorMessage = signInError,
                                onSignInClick = {
                                    signInError = null
                                    isSigningIn = true
                                    onGoogleSignInClicked(
                                        context = this@MainActivity,
                                        credentialManager = credentialManager,
                                        onAuthSuccess = {
                                            isSigningIn = false
                                            signInError = null
                                            currentUser = auth.currentUser
                                        },
                                        onAuthError = { msg ->
                                            isSigningIn = false
                                            signInError = msg
                                        },
                                        scope = authScope,
                                        onAuthCancelled = {
                                            isSigningIn = false
                                        },
                                    )
                                },
                            )
                        },
                    )
                } else {
                    val uid = activeUser.uid
                    key(uid) {
                        val databaseId = remember {
                            applicationContext.getString(R.string.firestore_database_id)
                        }
                        val cloudSyncViewModel: ToneDeskCloudSyncViewModel = viewModel(
                            key = uid,
                            factory = viewModelFactory {
                                initializer {
                                    val db = FirebaseFirestore.getInstance(databaseId)
                                    ToneDeskCloudSyncViewModel(
                                        repository = ToneDeskCloudRepository(db = db, auth = auth),
                                        currentUserId = uid,
                                    )
                                }
                            },
                        )

                        val profileState by cloudSyncViewModel.profileState.collectAsStateWithLifecycle()
                        val playlistsState by cloudSyncViewModel.playlistsState.collectAsStateWithLifecycle()
                        val isSyncing by cloudSyncViewModel.isSyncing.collectAsStateWithLifecycle()
                        val lastSyncLabel by cloudSyncViewModel.lastSyncLabel.collectAsStateWithLifecycle()

                        var hasLoadedCloudProfile by remember { mutableStateOf(false) }
                        var lastSyncedProfileKey by remember { mutableStateOf<Any?>(null) }

                        LaunchedEffect(profileState) {
                            val resolved = profileState as? CloudStreamState.Success ?: return@LaunchedEffect
                            val remote = resolved.data
                            if (remote != null) {
                                val behavior = ToneDeskCloudRepository.parseDisplayBehavior(remote.lyricsDisplayBehavior)
                                val mode = ToneDeskCloudRepository.parseProviderMode(remote.lyricsProviderMode)
                                val provider = ToneDeskCloudRepository.parseProvider(remote.manualLyricsProvider)
                                val remoteKey = listOf(
                                    state.preferences.favoriteTrackIds + remote.favoriteTrackIds.toSet(),
                                    behavior,
                                    mode,
                                    provider,
                                    remote.romanizationEnabled,
                                    remote.translationIdEnabled,
                                    remote.lyricsOffsetMs.coerceIn(-10_000L, 10_000L),
                                )
                                lastSyncedProfileKey = remoteKey
                                viewModel.applyCloudProfilePreferences(
                                    favoriteIds = remote.favoriteTrackIds.toSet(),
                                    lyricsDisplayBehavior = behavior,
                                    lyricsProviderMode = mode,
                                    manualLyricsProvider = provider,
                                    enableRomanization = remote.romanizationEnabled,
                                    enableTranslationId = remote.translationIdEnabled,
                                    lyricsOffsetMs = remote.lyricsOffsetMs,
                                )
                            }
                            hasLoadedCloudProfile = true
                        }

                        var hasLoadedCloudPlaylists by remember { mutableStateOf(false) }
                        var syncedPlaylistSnapshot by remember { mutableStateOf<Map<String, Pair<String, List<String>>>>(emptyMap()) }
                        LaunchedEffect(playlistsState) {
                            val resolved = playlistsState as? CloudStreamState.Success ?: return@LaunchedEffect
                            val mapped = resolved.data.map { cloud ->
                                PlaylistItem(
                                    id = cloud.id,
                                    name = cloud.name,
                                    trackIds = cloud.trackIds,
                                    createdAtMs = cloud.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                                )
                            }
                            if (mapped.isNotEmpty()) {
                                syncedPlaylistSnapshot = syncedPlaylistSnapshot + mapped.associate {
                                    it.id to (it.name to it.trackIds)
                                }
                                viewModel.applyCloudPlaylists(mapped)
                            }
                            hasLoadedCloudPlaylists = true
                        }

                        val prefs = state.preferences
                        val currentProfileKey = remember(
                            prefs.favoriteTrackIds,
                            prefs.lyricsDisplayBehavior,
                            prefs.lyricsProviderMode,
                            prefs.manualLyricsProvider,
                            prefs.enableRomanization,
                            prefs.enableTranslationId,
                            prefs.lyricsOffsetMs,
                        ) {
                            listOf(
                                prefs.favoriteTrackIds,
                                prefs.lyricsDisplayBehavior,
                                prefs.lyricsProviderMode,
                                prefs.manualLyricsProvider,
                                prefs.enableRomanization,
                                prefs.enableTranslationId,
                                prefs.lyricsOffsetMs,
                            )
                        }

                        LaunchedEffect(hasLoadedCloudProfile, currentProfileKey, prefs.networkFeaturesEnabled) {
                            if (!hasLoadedCloudProfile || !prefs.networkFeaturesEnabled) return@LaunchedEffect
                            if (currentProfileKey == lastSyncedProfileKey) return@LaunchedEffect
                            lastSyncedProfileKey = currentProfileKey
                            cloudSyncViewModel.syncProfileQuietly(
                                displayName = activeUser.displayName.orEmpty(),
                                prefs = prefs,
                            )
                        }

                        LaunchedEffect(hasLoadedCloudPlaylists, state.playlists, prefs.networkFeaturesEnabled) {
                            if (!hasLoadedCloudPlaylists || !prefs.networkFeaturesEnabled) return@LaunchedEffect
                            val currentMap = state.playlists.associate { it.id to (it.name to it.trackIds) }
                            state.playlists.forEach { playlist ->
                                val prev = syncedPlaylistSnapshot[playlist.id]
                                if (prev == null || prev != (playlist.name to playlist.trackIds)) {
                                    cloudSyncViewModel.syncPlaylistQuietly(playlist)
                                }
                            }
                            syncedPlaylistSnapshot = currentMap
                        }

                        ToneDeskRoot(
                            state = state,
                            viewModel = viewModel,
                            onRequestAudioPermission = {
                                audioPermissionLauncher.launch(LocalLibraryRepository.requiredAudioPermission())
                            },
                            onPickAudioFile = {
                                openAudioFileLauncher.launch(arrayOf("audio/*"))
                            },
                            onAttachLrcFile = {
                                attachLrcLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
                            },
                            onOpenLibraryFolders = { showLibraryFoldersDialog = true },
                            onDismissLockScreen = {
                                LockScreenController.dismissKeyguardAndRun(
                                    activity = this@MainActivity,
                                    onUnlocked = { viewModel.dismissLockScreen() },
                                )
                            },
                            onLaunchExternalApp = { packageName ->
                                LockScreenController.dismissKeyguardAndRun(
                                    activity = this@MainActivity,
                                    onUnlocked = { viewModel.launchExternalApp(packageName) },
                                )
                            },
                            onDeletePlaylistSynced = { playlistId ->
                                viewModel.deletePlaylist(playlistId)
                                if (state.preferences.networkFeaturesEnabled) {
                                    cloudSyncViewModel.deleteCloudPlaylist(playlistId)
                                }
                            },
                            onApplySearchedLyricSynced = { result ->
                                viewModel.applySearchedLyric(result)
                                if (state.preferences.networkFeaturesEnabled) {
                                    cloudSyncViewModel.syncSavedLyric(result)
                                }
                            },
                            cloudAccountCard = {
                                CloudAccountCard(
                                    userDisplayName = activeUser.displayName,
                                    userEmail = activeUser.email,
                                    isSyncing = isSyncing,
                                    lastSyncLabel = lastSyncLabel,
                                    onSyncNow = {
                                        cloudSyncViewModel.syncAll(
                                            displayName = activeUser.displayName.orEmpty(),
                                            prefs = state.preferences,
                                            playlists = state.playlists,
                                        )
                                    },
                                    onSignOut = {
                                        signOutWithCredentialManager(
                                            credentialManager = credentialManager,
                                            scope = authScope,
                                        )
                                    },
                                )
                            },
                        )
                    }
                }

                if (showLibraryFoldersDialog) {
                    LibraryFoldersDialog(
                        state = state,
                        onAddFolderClick = { openFolderTreeLauncher.launch(null) },
                        onRemoveSafFolder = viewModel::removeSafWhitelistFolder,
                        onToggleMediaStoreFolder = viewModel::toggleWhitelistFolderPath,
                        onRescanLibrary = viewModel::scanLibrary,
                        onClearAll = viewModel::clearWhitelistFolders,
                        onDismiss = { showLibraryFoldersDialog = false },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLockScreenIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissionsAndState()
        viewModel.loadInstalledApps()
        if (LockScreenController.isLockScreenModeEnabled(this) &&
            (LockScreenController.lockScreenRequested.value ||
                LockScreenController.isDeviceKeyguardLocked(this))
        ) {
            viewModel.openLockScreen()
        }
    }

    override fun onPause() {
        viewModel.savePlaybackSnapshot()
        super.onPause()
    }

    override fun onStop() {
        viewModel.savePlaybackSnapshot()
        super.onStop()
    }

    override fun onDestroy() {
        LockScreenController.unregisterScreenStateReceiver(this, screenReceiver)
        screenReceiver = null
        super.onDestroy()
    }

    private fun handleLockScreenIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(LockScreenController.EXTRA_OPEN_LOCK_SCREEN, false) == true &&
            LockScreenController.isLockScreenModeEnabled(this)
        ) {
            LockScreenController.requestLockScreen()
            viewModel.openLockScreen()
        }
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        val prefs = viewModel.uiState.value.preferences
        if (keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN
        ) {
            val direction = if (keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP) 1 else -1
            if (prefs.screenOffVolumeBehavior == com.example.model.ScreenOffVolumeBehavior.SKIP_TRACK &&
                event != null && event.repeatCount >= 4
            ) {
                if (direction > 0) viewModel.playNext() else viewModel.playPrevious()
                return true
            }
            if (prefs.screenOffVolumeBehavior == com.example.model.ScreenOffVolumeBehavior.FINE_VOLUME &&
                prefs.volumeSteps > 15
            ) {
                viewModel.adjustFineVolume(direction)
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}

@Composable
private fun ToneDeskRoot(
    state: com.example.viewmodel.ToneDeskUiState,
    viewModel: ToneDeskViewModel,
    onRequestAudioPermission: () -> Unit,
    onPickAudioFile: () -> Unit,
    onAttachLrcFile: () -> Unit,
    onOpenLibraryFolders: () -> Unit,
    onDismissLockScreen: () -> Unit,
    onLaunchExternalApp: (String) -> Unit,
    onDeletePlaylistSynced: (String) -> Unit,
    onApplySearchedLyricSynced: (com.example.lyrics.OnlineLyricsClient.LyricSearchResult) -> Unit,
    cloudAccountCard: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Custom minimalist top status bar (brand left, clock & battery right)
            DapStatusBar(
                status = state.systemStatus,
                showQuickActions = state.activeTab == null,
                isSilentDapActive = state.isSilentDapActive,
                onToggleSilentDap = { viewModel.toggleSilentDapMode() },
                onOpenLockScreen = if (state.preferences.lockScreenModeEnabled) {
                    { viewModel.openLockScreen() }
                } else null,
            )

            // Main content switcher (Home Player Dashboard <-> Signal Path Detail <-> 4 Tabs)
            Box(modifier = Modifier.weight(1f)) {
                val contentKey = if (state.isSignalPathVisible) "signal_path" else state.activeTab?.name ?: "home"
                AnimatedContent(
                    targetState = contentKey,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(200)) togetherWith fadeOut(animationSpec = tween(150))
                    },
                    label = "dap_tab_transition",
                ) { key ->
                    when (key) {
                        "signal_path" -> SignalPathScreen(
                            state = state,
                            onBack = viewModel::dismissSignalPath,
                            onOpenSoundSettings = {
                                viewModel.dismissSignalPath()
                                viewModel.selectTab(DapTab.SOUND)
                            },
                        )

                        "home" -> MainPlayerScreen(
                            state = state,
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onNext = viewModel::playNext,
                            onPrevious = viewModel::playPrevious,
                            onSeekTo = viewModel::seekTo,
                            onToggleShuffle = viewModel::toggleShuffle,
                            onCycleRepeat = viewModel::cycleRepeatMode,
                            onOpenSoundTab = viewModel::openSignalPath,
                            onOpenLockScreen = viewModel::openLockScreen,
                            onOpenFullLyrics = viewModel::openFullLyrics,
                            onDisconnectExternal = viewModel::disconnectExternalSession,
                        )

                        DapTab.LIBRARY.name -> LibraryScreen(
                            state = state,
                            onBack = viewModel::showPlayerHome,
                            onRequestPermission = onRequestAudioPermission,
                            onRescan = viewModel::scanLibrary,
                            onPickAudioFile = onPickAudioFile,
                            onAttachLrcForTrack = { trackId ->
                                viewModel.prepareLrcAttachment(trackId)
                                onAttachLrcFile()
                            },
                            onSubTabChange = viewModel::setLibrarySubTab,
                            onToggleSearchVisible = viewModel::toggleLibrarySearchVisible,
                            onSearchQueryChange = viewModel::updateLibrarySearchQuery,
                            onSortChange = viewModel::setTrackSort,
                            onFilterChange = viewModel::setFormatFilter,
                            onShuffleAll = viewModel::shuffleAll,
                            onTrackClick = { track ->
                                viewModel.selectTrack(
                                    track = track,
                                    autoPlay = true,
                                    stayOnCurrentTab = state.preferences.trackClickBehavior == TrackClickBehavior.STAY_IN_LIBRARY,
                                )
                            },
                            onPlayNext = viewModel::playTrackNext,
                            onCreatePlaylist = viewModel::createPlaylist,
                            onDeletePlaylist = onDeletePlaylistSynced,
                            onAddTrackToPlaylist = viewModel::addTrackToPlaylist,
                            onRemoveTrackFromPlaylist = viewModel::removeTrackFromPlaylist,
                            onOpenLibraryFolders = onOpenLibraryFolders,
                        )

                        DapTab.STREAM.name -> StreamScreen(
                            state = state,
                            onBack = viewModel::showPlayerHome,
                            onOpenMediaListenerSettings = viewModel::openNotificationListenerSettings,
                            onSearchChange = viewModel::updateAppSearchQuery,
                            onLaunchApp = onLaunchExternalApp,
                            onDisconnectExternal = viewModel::disconnectExternalSession,
                            onReconnectExternal = viewModel::reconnectExternalSession,
                        )

                        DapTab.SOUND.name -> SoundScreen(
                            state = state,
                            onBack = viewModel::showPlayerHome,
                            onToggleSilentDap = viewModel::toggleSilentDapMode,
                            onGrantDndPolicy = viewModel::openDndPolicySettings,
                            onToggleUsbDirect = viewModel::setUsbDirectPreferred,
                            onToggleBitPerfect = viewModel::setBitPerfectModeEnabled,
                            onMaxSafeVolumeChange = viewModel::setBitPerfectMaxSafeVolumePercent,
                            onToggleSoftRampIn = viewModel::setSoftRampInEnabled,
                            onToggleAllowSpeaker = viewModel::setAllowSpeakerPlayback,
                            onToggleDirectOutput = viewModel::setDirectOutputEnabled,
                            onToggleInternalResampling = viewModel::setInternalResamplingEnabled,
                            onReplayGainChange = viewModel::setReplayGainMode,
                            onEqBandChange = viewModel::updateEqBand,
                            onResetEq = viewModel::resetEq,
                            onOpenAndroidSoundSettings = viewModel::openAndroidSoundSettings,
                            onOpenSystemAudioEffects = viewModel::openSystemAudioEffects,
                            onOpenSignalPathDetail = viewModel::openSignalPath,
                        )

                        DapTab.SETTINGS.name -> SettingsScreen(
                            state = state,
                            onBack = viewModel::showPlayerHome,
                            onOpenHomePicker = viewModel::openHomeLauncherPicker,
                            onOpenMediaListenerSettings = viewModel::openNotificationListenerSettings,
                            onRequestAudioPermission = onRequestAudioPermission,
                            onOpenDndSettings = viewModel::openDndPolicySettings,
                            onVolumeStepsChange = viewModel::setVolumeSteps,
                            onScreenOffVolumeBehaviorChange = viewModel::setScreenOffVolumeBehavior,
                            onOpenAndroidSoundSettings = viewModel::openAndroidSoundSettings,
                            onThemeModeChange = viewModel::setThemeMode,
                            onAlwaysShowLyricsChange = viewModel::setAlwaysShowLyrics,
                            onAutoFetchLyricsOnlineChange = viewModel::setAutoFetchLyricsOnline,
                            onLyricsDisplayBehaviorChange = viewModel::setLyricsDisplayBehavior,
                            onLyricsProviderModeChange = viewModel::setLyricsProviderMode,
                            onToggleLyricsProvider = viewModel::toggleLyricsProvider,
                            onManualLyricsProviderChange = viewModel::setManualLyricsProvider,
                            onEnableRomanizationChange = viewModel::setEnableRomanization,
                            onEnableTranslationIdChange = viewModel::setEnableTranslationId,
                            onLyricsScaleChange = viewModel::setLyricsScale,
                            onAdjustLyricsOffset = viewModel::adjustLyricsOffset,
                            onResetLyricsOffset = viewModel::resetLyricsOffset,
                            onLockBlurChange = viewModel::setLockScreenBlur,
                            onPreviewLockScreen = viewModel::openLockScreen,
                            onFullScreenChange = viewModel::setFullScreenImmersive,
                            onTrackClickBehaviorChange = viewModel::setTrackClickBehavior,
                            onQueueEndBehaviorChange = viewModel::setQueueEndBehavior,
                            onLockScreenModeChange = viewModel::setLockScreenModeEnabled,
                            onOpenLibraryFolders = onOpenLibraryFolders,
                            onOpenSignalPath = viewModel::openSignalPath,
                            onOpenAndroidMainSettings = viewModel::openAndroidMainSettings,
                            onNetworkFeaturesChange = viewModel::setNetworkFeaturesEnabled,
                            cloudAccountCard = cloudAccountCard,
                        )
                    }
                }
            }

            // Sticky Mini Player Bar directly above bottom navigation dock (shown on LIBRARY, STREAM, SOUND, SETTINGS, and Signal Path)
            val miniTrack = state.currentTrack
            if ((state.activeTab != null || state.isSignalPathVisible) && miniTrack != null) {
                MiniPlayerBar(
                    track = miniTrack,
                    isPlaying = state.isPlaying,
                    positionMs = state.positionMs,
                    durationMs = state.durationMs,
                    onOpenPlayer = viewModel::showPlayerHome,
                    onPrevious = viewModel::playPrevious,
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onNext = viewModel::playNext,
                    isExternalSession = state.isExternalSessionActive,
                    onDisconnect = viewModel::disconnectExternalSession,
                )
            }

            // Minimalist 4-tab Bottom Navigation Dock
            DapBottomDock(
                activeTab = state.activeTab,
                onSelectTab = { tab -> viewModel.selectTab(tab) },
            )
        }

        // Fullscreen BitChord-style Synced Lyrics Modal Sheet
        AnimatedVisibility(
            visible = state.isFullLyricsVisible,
            enter = fadeIn(tween(240)) + slideInVertically(tween(300)) { it / 5 },
            exit = fadeOut(tween(200)) + slideOutVertically(tween(260)) { it / 4 },
        ) {
            FullLyricsScreen(
                state = state,
                onDismiss = viewModel::dismissFullLyrics,
                onSeekTo = viewModel::seekTo,
                onToggleFavorite = viewModel::toggleFavoriteTrack,
                onTogglePlayPause = viewModel::togglePlayPause,
                onPrevious = viewModel::playPrevious,
                onNext = viewModel::playNext,
                onAdjustLyricsOffset = viewModel::adjustLyricsOffset,
                onResetLyricsOffset = viewModel::resetLyricsOffset,
                onOpenLyricsSearch = viewModel::openLyricsSearch,
                onDismissLyricsSearch = viewModel::dismissLyricsSearch,
                onLyricsSearchQueryChange = viewModel::updateLyricsSearchQuery,
                onSubmitLyricsSearch = viewModel::submitLyricsSearch,
                onApplySearchedLyric = onApplySearchedLyricSynced,
                onToggleRomanization = viewModel::toggleRomanizationFromLyrics,
            )
        }

        // Full-bleed Lock Screen Replacement Overlay
        AnimatedVisibility(
            visible = state.isLockScreenVisible && state.preferences.lockScreenModeEnabled,
            enter = fadeIn(tween(240)) + slideInVertically(tween(280)) { -it / 10 },
            exit = fadeOut(tween(220)) + slideOutVertically(tween(260)) { -it },
        ) {
            LockScreenOverlay(
                state = state,
                onDismiss = onDismissLockScreen,
                onTogglePlayPause = viewModel::togglePlayPause,
                onNext = viewModel::playNext,
                onPrevious = viewModel::playPrevious,
            )
        }

        // Hearing Protection Dialog shown whenever Bit-Perfect Mode activates or a USB DAC connects
        state.safeVolumeWarningMessage?.let { warning ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = viewModel::dismissSafeVolumeWarning,
                containerColor = MaterialTheme.colorScheme.surface,
                title = {
                    androidx.compose.material3.Text(
                        text = "Safety Volume Guard",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                },
                text = {
                    androidx.compose.material3.Text(
                        text = warning,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(
                        onClick = viewModel::dismissSafeVolumeWarning,
                    ) {
                        androidx.compose.material3.Text(
                            text = "OK",
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(
                        onClick = {
                            viewModel.dismissSafeVolumeWarning()
                            viewModel.selectTab(DapTab.SOUND)
                        },
                    ) {
                        androidx.compose.material3.Text(
                            text = "ADJUST",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        }
    }
}
