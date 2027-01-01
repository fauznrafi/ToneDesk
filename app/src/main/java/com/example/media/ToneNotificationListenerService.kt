package com.example.media

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.example.model.ExternalSessionState
import com.example.system.LockScreenController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Real NotificationListenerService enabling universal MediaSessionManager access
 * so ToneDesk can display metadata and control Spotify, Apple Music, Tidal, Qobuz, VLC, etc.
 */
class ToneNotificationListenerService : NotificationListenerService() {

    private var sessionManager: MediaSessionManager? = null
    private var screenReceiver: BroadcastReceiver? = null
    private var isSessionsListenerRegistered: Boolean = false
    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        MediaSessionBridge.onControllersUpdated(this, controllers.orEmpty())
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        MediaSessionBridge.attachService(this)
        MediaSessionBridge.setListenerConnected(true)
        if (screenReceiver == null) {
            screenReceiver = LockScreenController.registerScreenStateReceiver(this)
        }
        sessionManager = getSystemService(MediaSessionManager::class.java)
        if (!MediaSessionBridge.isManuallyDisconnected.value) {
            resumeSessionsListener()
        }
    }

    override fun onListenerDisconnected() {
        pauseSessionsListener()
        MediaSessionBridge.detachService(this)
        LockScreenController.unregisterScreenStateReceiver(this, screenReceiver)
        screenReceiver = null
        MediaSessionBridge.setListenerConnected(false)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (MediaSessionBridge.isManuallyDisconnected.value) return
        // Trigger lightweight refresh when media notifications update
        refreshActiveSessions()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (MediaSessionBridge.isManuallyDisconnected.value) return
        refreshActiveSessions()
    }

    internal fun pauseSessionsListener() {
        if (isSessionsListenerRegistered) {
            runCatching {
                sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
            }
            isSessionsListenerRegistered = false
        }
    }

    internal fun resumeSessionsListener() {
        val manager = sessionManager ?: getSystemService(MediaSessionManager::class.java).also {
            sessionManager = it
        }
        val component = ComponentName(this, ToneNotificationListenerService::class.java)
        runCatching {
            if (!isSessionsListenerRegistered) {
                manager?.addOnActiveSessionsChangedListener(sessionsListener, component)
                isSessionsListenerRegistered = true
            }
            val current = manager?.getActiveSessions(component).orEmpty()
            MediaSessionBridge.onControllersUpdated(this, current)
        }
    }

    private fun refreshActiveSessions() {
        if (MediaSessionBridge.isManuallyDisconnected.value) return
        val component = ComponentName(this, ToneNotificationListenerService::class.java)
        runCatching {
            val current = sessionManager?.getActiveSessions(component).orEmpty()
            MediaSessionBridge.onControllersUpdated(this, current)
        }
    }
}

object MediaSessionBridge {

    private val _isPermissionGranted = MutableStateFlow(false)
    val isPermissionGranted: StateFlow<Boolean> = _isPermissionGranted.asStateFlow()

    private val _isManuallyDisconnected = MutableStateFlow(false)
    val isManuallyDisconnected: StateFlow<Boolean> = _isManuallyDisconnected.asStateFlow()

    private val _sessionState = MutableStateFlow(ExternalSessionState())
    val sessionState: StateFlow<ExternalSessionState> = _sessionState.asStateFlow()

    private var activeController: MediaController? = null
    private var appContext: Context? = null
    @Volatile private var activeService: ToneNotificationListenerService? = null

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            if (_isManuallyDisconnected.value) return
            pushStateFromController(activeController)
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            if (_isManuallyDisconnected.value) return
            pushStateFromController(activeController)
        }

        override fun onSessionDestroyed() {
            activeController = null
            _sessionState.value = ExternalSessionState()
        }
    }

    internal fun attachService(service: ToneNotificationListenerService) {
        activeService = service
    }

    internal fun detachService(service: ToneNotificationListenerService) {
        if (activeService === service) {
            activeService = null
        }
    }

    fun checkPermission(context: Context): Boolean {
        val granted = NotificationManagerCompat.getEnabledListenerPackages(context)
            .contains(context.packageName)
        _isPermissionGranted.value = granted
        if (granted && !_isManuallyDisconnected.value) {
            runCatching {
                val manager = context.getSystemService(MediaSessionManager::class.java)
                val component = ComponentName(context, ToneNotificationListenerService::class.java)
                onControllersUpdated(context, manager?.getActiveSessions(component).orEmpty())
            }
        }
        return granted
    }

    fun openNotificationListenerSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun setListenerConnected(connected: Boolean) {
        _isPermissionGranted.value = connected
        if (!connected) {
            detachController()
            _sessionState.value = ExternalSessionState()
        }
    }

    /**
     * Pauses the active external player first (preventing double playback in the background),
     * then releases the MediaController, pauses active-session listener callbacks,
     * and clears external session state so ToneDesk's local player regains media priority.
     */
    fun disconnect() {
        _isManuallyDisconnected.value = true
        activeController?.let { controller ->
            val pbState = controller.playbackState?.state
            if (pbState == null ||
                pbState == PlaybackState.STATE_PLAYING ||
                pbState == PlaybackState.STATE_BUFFERING ||
                pbState == PlaybackState.STATE_CONNECTING
            ) {
                runCatching { controller.transportControls.pause() }
            }
        }
        detachController()
        activeService?.pauseSessionsListener()
        _sessionState.value = ExternalSessionState()
    }

    /**
     * Resumes listening to external media sessions after a manual disconnect.
     */
    fun reconnect(context: Context) {
        appContext = context.applicationContext
        _isManuallyDisconnected.value = false
        val service = activeService
        if (service != null) {
            service.resumeSessionsListener()
        } else {
            checkPermission(context)
        }
    }

    fun onControllersUpdated(context: Context, controllers: List<MediaController>) {
        appContext = context.applicationContext
        if (_isManuallyDisconnected.value) return
        val external = controllers.filterNot { it.packageName == context.packageName }
        val preferred = external.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: external.firstOrNull()

        if (preferred?.sessionToken != activeController?.sessionToken) {
            detachController()
            activeController = preferred
            activeController?.registerCallback(controllerCallback)
        }
        pushStateFromController(activeController)
    }

    private fun detachController() {
        runCatching { activeController?.unregisterCallback(controllerCallback) }
        activeController = null
    }

    private fun pushStateFromController(controller: MediaController?) {
        if (controller == null) {
            _sessionState.value = ExternalSessionState()
            return
        }
        val meta = controller.metadata
        val state = controller.playbackState
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: ""
        if (title.isBlank() && state == null) {
            _sessionState.value = ExternalSessionState()
            return
        }
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: ""
        val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val art: Bitmap? = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val artUriStr: String? = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ART_URI)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
        val artUri: Uri? = artUriStr?.takeIf { it.isNotBlank() }?.let {
            runCatching { Uri.parse(it) }.getOrNull()
        }
        val playing = state?.state == PlaybackState.STATE_PLAYING ||
            state?.state == PlaybackState.STATE_BUFFERING
        val rawPosition = state?.position?.coerceAtLeast(0L) ?: 0L
        val updateTime = state?.lastPositionUpdateTime?.takeIf { it > 0L }
            ?: SystemClock.elapsedRealtime()
        val speed = state?.playbackSpeed?.takeIf { it > 0f } ?: 1.0f
        val appLabel = appContext?.let { ctx ->
            runCatching {
                val pm = ctx.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(controller.packageName, 0)).toString()
            }.getOrNull()
        }

        _sessionState.value = ExternalSessionState(
            isActive = true,
            packageName = controller.packageName,
            appLabel = appLabel,
            title = title,
            artist = artist,
            album = album,
            durationMs = duration,
            positionMs = rawPosition,
            lastPositionUpdateElapsedMs = updateTime,
            playbackSpeed = speed,
            isPlaying = playing,
            artwork = art,
            artworkUri = artUri,
        )
    }

    /**
     * Computes live extrapolated position from PlaybackState.position so synced lyrics
     * stay tightly aligned even when external apps throttle state updates.
     */
    fun getCurrentPositionMs(): Long {
        val controller = activeController
        val ps = controller?.playbackState
        if (ps != null) {
            val base = ps.position.coerceAtLeast(0L)
            return if (ps.state == PlaybackState.STATE_PLAYING && ps.lastPositionUpdateTime > 0L) {
                val elapsed = (SystemClock.elapsedRealtime() - ps.lastPositionUpdateTime).coerceAtLeast(0L)
                val speed = if (ps.playbackSpeed > 0f) ps.playbackSpeed else 1.0f
                val maxDur = _sessionState.value.durationMs
                val computed = base + (elapsed * speed).toLong()
                if (maxDur > 0L) computed.coerceAtMost(maxDur) else computed
            } else {
                base
            }
        }
        val cached = _sessionState.value
        return if (cached.isPlaying && cached.lastPositionUpdateElapsedMs > 0L) {
            val elapsed = (SystemClock.elapsedRealtime() - cached.lastPositionUpdateElapsedMs).coerceAtLeast(0L)
            val computed = cached.positionMs + (elapsed * cached.playbackSpeed).toLong()
            if (cached.durationMs > 0L) computed.coerceAtMost(cached.durationMs) else computed
        } else {
            cached.positionMs
        }
    }

    fun playPause() {
        val controller = activeController ?: return
        val state = controller.playbackState?.state
        if (state == PlaybackState.STATE_PLAYING) {
            controller.transportControls.pause()
        } else {
            controller.transportControls.play()
        }
    }

    fun skipNext() {
        activeController?.transportControls?.skipToNext()
    }

    fun skipPrevious() {
        activeController?.transportControls?.skipToPrevious()
    }

    fun seekTo(positionMs: Long) {
        activeController?.transportControls?.seekTo(positionMs)
    }
}
